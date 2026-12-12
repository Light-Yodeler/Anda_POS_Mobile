pub mod db;
pub mod escpos;
pub mod excel;
pub mod logic;
pub mod models;
pub mod seed;

use crate::db::PosDatabase;
use crate::escpos::{build_escpos_receipt, rgba_to_escpos_raster_receipt};
use crate::excel::{export_excel_report_to_path, ExcelExportMeta};
use crate::logic::{
    all_open_items, allowed_views, build_native_receipt, build_provisional_unpaid_bill,
    calculate_totals, can_access, cart_key, clock_time_now, ensure_order_id, export_andamenu_json,
    finalize_payment, hash_pin, migrate_table_data, next_document_id, parse_andamenu_json,
    reserved_quantity, resolve_table_id, return_bill_item, return_whole_bill, save_split_bill,
    suggested_shift_name, sync_table_statuses, transfer_table, PosError,
};
use crate::models::*;
use crate::seed::{ensure_roles, normalize_loaded_state};
use chrono::Local;
use serde::{Deserialize, Serialize};
use serde_json::Map;
use std::sync::Mutex;

uniffi::setup_scaffolding!();

#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum PosCoreError {
    #[error("{msg}")]
    Validation { msg: String },
    #[error("{msg}")]
    Unauthorized { msg: String },
    #[error("{msg}")]
    Database { msg: String },
    #[error("{msg}")]
    Io { msg: String },
}

impl From<PosError> for PosCoreError {
    fn from(err: PosError) -> Self {
        match err {
            PosError::Validation(msg) | PosError::Serialization(msg) => {
                PosCoreError::Validation { msg }
            }
            PosError::Unauthorized(msg) => PosCoreError::Unauthorized { msg },
            PosError::Database(msg) => PosCoreError::Database { msg },
            PosError::Io(msg) => PosCoreError::Io { msg },
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LiveShiftDashboard {
    pub today_sales: f64,
    pub today_count: i64,
    pub today_void_count: i64,
    pub active_shift_sales: f64,
    pub active_shift_count: i64,
    pub active_shift_payments: PaymentTotals,
    pub expected_cash: f64,
    pub suggested_shift_name: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ResetResult {
    pub deleted_transactions: usize,
    pub deleted_shifts: usize,
}

struct EngineInner {
    db: PosDatabase,
    state: AppState,
}

fn require_finite_number(value: f64, label: &str) -> Result<f64, PosCoreError> {
    if value.is_finite() {
        Ok(value)
    } else {
        Err(PosCoreError::Validation {
            msg: format!("{label} tidak valid."),
        })
    }
}

fn apply_product_to_cart_items(items: &mut [CartItem], incoming: &ProductRecord) {
    for item in items.iter_mut() {
        if item.id == incoming.id {
            item.name = incoming.name.clone();
            item.en = incoming.en.clone();
            item.category = incoming.category.clone();
            item.icon = incoming.icon.clone();
            item.price = incoming.price;
            item.taxable = incoming.taxable;
            item.unlimited_stock = incoming.unlimited_stock;
        }
    }
}

fn require_any_permission(state: &mut AppState, permissions: &[&str]) -> Result<(), PosCoreError> {
    if permissions.iter().any(|perm| can_access(state, perm)) {
        return Ok(());
    }
    let msg = if state.language == "en" {
        "Your role does not have permission for this action."
    } else {
        "Role Anda tidak memiliki izin untuk tindakan ini."
    };
    Err(PosCoreError::Unauthorized {
        msg: msg.to_string(),
    })
}

impl EngineInner {
    fn persist(&mut self) -> Result<(), PosCoreError> {
        sync_table_statuses(&mut self.state);
        self.db.write_state(&self.state, false)?;
        Ok(())
    }

    fn persist_with_transaction(
        &mut self,
        trx: &TransactionRecord,
        must_exist: bool,
        mut next_state: AppState,
    ) -> Result<(), PosCoreError> {
        sync_table_statuses(&mut next_state);
        self.db
            .persist_transaction_and_state(trx, must_exist, &next_state)?;
        self.state = next_state;
        Ok(())
    }

    fn reload_from_db(&mut self) -> Result<(), PosCoreError> {
        if let Some(loaded) = self.db.read_state()? {
            self.state = loaded;
        }
        Ok(())
    }
}

#[derive(uniffi::Object)]
pub struct PosEngine {
    inner: Mutex<EngineInner>,
}

#[uniffi::export]
pub fn core_version() -> String {
    env!("CARGO_PKG_VERSION").to_string()
}

#[uniffi::export]
pub fn hash_pin_sha256(pin: String) -> String {
    hash_pin(&pin)
}

#[uniffi::export]
pub fn format_rupiah(amount: f64) -> String {
    logic::format_idr(amount)
}

#[uniffi::export]
impl PosEngine {
    #[uniffi::constructor]
    pub fn open(db_path: String) -> Result<Self, PosCoreError> {
        let mut db = PosDatabase::open(&db_path)?;
        let mut state = db.read_state()?.unwrap_or_else(seed::seed_state);
        if seed::apply_bundled_menu_if_needed(&mut state) {
            sync_table_statuses(&mut state);
            db.write_state(&state, false)?;
        }
        Ok(Self {
            inner: Mutex::new(EngineInner { db, state }),
        })
    }

    pub fn get_state_json(&self) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        ensure_roles(&mut guard.state);
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn get_allowed_views(&self) -> Result<Vec<String>, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        Ok(allowed_views(&mut guard.state))
    }

    pub fn login_with_pin(&self, user_id: i64, pin: String) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let pin_hash = hash_pin(&pin);
        let user = guard
            .state
            .users
            .iter()
            .find(|u| u.id == user_id && u.active)
            .cloned()
            .ok_or_else(|| PosCoreError::Unauthorized {
                msg: "Pengguna tidak ditemukan atau nonaktif.".to_string(),
            })?;
        if user.pin_hash != pin_hash {
            return Err(PosCoreError::Unauthorized {
                msg: if guard.state.language == "en" {
                    "Incorrect PIN. Try again.".to_string()
                } else {
                    "PIN salah. Coba kembali.".to_string()
                },
            });
        }
        guard.state.user = ActiveUser {
            id: user.id,
            name: user.name,
            role: user.role,
        };
        let views = allowed_views(&mut guard.state);
        guard.state.active_view = views.first().cloned().unwrap_or_else(|| "pos".to_string());
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn set_language(&self, language: String) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        guard.state.language = if language == "en" {
            "en".to_string()
        } else {
            "id".to_string()
        };
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn set_order_context(
        &self,
        order_type: String,
        table_id: String,
    ) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        guard.state.order_type = if order_type == "takeaway" {
            "takeaway".to_string()
        } else {
            "dineIn".to_string()
        };
        let resolved_table = resolve_table_id(&guard.state, &table_id);
        if !resolved_table.is_empty() {
            guard.state.table = resolved_table;
        }
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn set_order_waiter(&self, waiter: String) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let trimmed = waiter.trim().to_string();
        if trimmed.is_empty() {
            return Err(PosCoreError::Validation {
                msg: "Nama waiter wajib diisi.".to_string(),
            });
        }
        let key = cart_key(&guard.state.order_type, &guard.state.table);
        let meta = guard.state.order_meta.entry(key).or_default();
        meta.waiter = trimmed;
        if meta.created_at.is_empty() {
            meta.created_at = Local::now().to_rfc3339();
        }
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn add_product_to_cart(&self, product_id: i64) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        if !guard.state.shift.open {
            return Err(PosCoreError::Validation {
                msg: "Mulai shift kasir sebelum membuat pesanan.".to_string(),
            });
        }
        let product = guard
            .state
            .products
            .iter()
            .find(|p| p.id == product_id && p.active)
            .cloned()
            .ok_or_else(|| PosCoreError::Validation {
                msg: "Menu tidak ditemukan.".to_string(),
            })?;
        if !product.unlimited_stock && reserved_quantity(&guard.state, product_id) >= product.stock
        {
            return Err(PosCoreError::Validation {
                msg: format!("Stok {} tidak mencukupi.", product.name),
            });
        }
        let key = cart_key(&guard.state.order_type, &guard.state.table);
        ensure_order_id(&mut guard.state, &key);
        let cart = guard.state.carts.entry(key).or_default();
        if let Some(existing) = cart.iter_mut().find(|item| item.id == product_id) {
            existing.qty += 1;
        } else {
            cart.push(CartItem {
                id: product.id,
                name: product.name,
                en: product.en,
                category: product.category,
                icon: product.icon,
                price: product.price,
                qty: 1,
                taxable: product.taxable,
                unlimited_stock: product.unlimited_stock,
                miscellaneous: false,
                item_discount: None,
                extra: Map::new(),
            });
        }
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn change_cart_qty(&self, product_id: i64, delta: i64) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        if delta > 0 {
            if let Some(product) = guard.state.products.iter().find(|p| p.id == product_id) {
                if !product.unlimited_stock
                    && reserved_quantity(&guard.state, product_id) + delta > product.stock
                {
                    return Err(PosCoreError::Validation {
                        msg: format!("Stok {} tidak mencukupi.", product.name),
                    });
                }
            }
        }
        let key = cart_key(&guard.state.order_type, &guard.state.table);
        if let Some(cart) = guard.state.carts.get_mut(&key) {
            if let Some(idx) = cart.iter().position(|item| item.id == product_id) {
                cart[idx].qty += delta;
                if cart[idx].qty <= 0 {
                    cart.remove(idx);
                }
            }
        }
        if all_open_items(&guard.state, &key).is_empty() {
            guard.state.carts.remove(&key);
            guard.state.order_ids.remove(&key);
            guard.state.order_meta.remove(&key);
        }
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn clear_current_cart(&self) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let key = cart_key(&guard.state.order_type, &guard.state.table);
        guard.state.carts.remove(&key);
        let has_splits = guard
            .state
            .split_bills
            .get(&key)
            .map(|b| !b.is_empty())
            .unwrap_or(false);
        if !has_splits {
            guard.state.order_ids.remove(&key);
            guard.state.order_meta.remove(&key);
        }
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn add_miscellaneous_item(
        &self,
        name: String,
        price: f64,
        qty: i64,
        taxable: bool,
    ) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        if !guard.state.shift.open {
            return Err(PosCoreError::Validation {
                msg: "Mulai shift kasir sebelum membuat pesanan.".to_string(),
            });
        }
        let trimmed = name.trim().to_string();
        if trimmed.is_empty() {
            return Err(PosCoreError::Validation {
                msg: "Nama item wajib diisi.".to_string(),
            });
        }
        let clean_price = require_finite_number(price, "Harga item")?.max(0.0);
        let key = cart_key(&guard.state.order_type, &guard.state.table);
        ensure_order_id(&mut guard.state, &key);
        let min_existing = guard
            .state
            .carts
            .values()
            .flatten()
            .chain(
                guard
                    .state
                    .split_bills
                    .values()
                    .flatten()
                    .flat_map(|b| &b.items),
            )
            .map(|i| i.id)
            .min()
            .unwrap_or(0);
        let candidate = -Local::now().timestamp_millis();
        let misc_id = if candidate >= min_existing {
            min_existing - 1
        } else {
            candidate
        };
        let item = CartItem {
            id: misc_id,
            name: trimmed.clone(),
            en: trimmed,
            category: "Miscellaneous".to_string(),
            icon: String::new(),
            price: clean_price,
            qty: qty.max(1),
            taxable,
            unlimited_stock: true,
            miscellaneous: true,
            item_discount: None,
            extra: Map::new(),
        };
        guard.state.carts.entry(key).or_default().push(item);
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn set_order_discount(&self, discount_id: Option<String>) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let key = cart_key(&guard.state.order_type, &guard.state.table);
        let meta = guard.state.order_meta.entry(key).or_default();
        if meta.waiter.is_empty() {
            meta.waiter = "—".to_string();
        }
        if meta.created_at.is_empty() {
            meta.created_at = Local::now().to_rfc3339();
        }
        meta.discount_id = discount_id.filter(|s| !s.is_empty());
        meta.discount_used = 0.0;
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn set_item_discount(
        &self,
        product_id: i64,
        discount_option_id: Option<String>,
    ) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let key = cart_key(&guard.state.order_type, &guard.state.table);
        let selected_opt = discount_option_id.and_then(|id| {
            guard
                .state
                .settings
                .discount_options
                .iter()
                .find(|o| o.id == id)
                .cloned()
        });
        if let Some(cart) = guard.state.carts.get_mut(&key) {
            if let Some(item) = cart.iter_mut().find(|i| i.id == product_id) {
                item.item_discount = selected_opt.map(|o| ItemDiscount {
                    id: Some(o.id),
                    label: o.label,
                    discount_type: o.discount_type,
                    value: o.value,
                    per_unit: Some(true),
                });
            }
        }
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn get_current_totals_json(&self) -> Result<String, PosCoreError> {
        let guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let key = cart_key(&guard.state.order_type, &guard.state.table);
        let items = guard.state.carts.get(&key).cloned().unwrap_or_default();
        let open = all_open_items(&guard.state, &key);
        let meta = guard.state.order_meta.get(&key);
        let totals = calculate_totals(
            &items,
            meta,
            &guard.state.settings,
            &guard.state.language,
            &open,
            None,
        );
        serde_json::to_string(&totals).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn calculate_items_totals_json(&self, items_json: String) -> Result<String, PosCoreError> {
        let guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let items: Vec<CartItem> =
            serde_json::from_str(&items_json).map_err(|e| PosCoreError::Validation {
                msg: e.to_string(),
            })?;
        let key = cart_key(&guard.state.order_type, &guard.state.table);
        let open = all_open_items(&guard.state, &key);
        let meta = guard.state.order_meta.get(&key);
        let totals = calculate_totals(
            &items,
            meta,
            &guard.state.settings,
            &guard.state.language,
            &open,
            None,
        );
        serde_json::to_string(&totals).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn transfer_table_order(
        &self,
        source_table: String,
        target_table: String,
    ) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        transfer_table(&mut guard.state, &source_table, &target_table)?;
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn save_split_bill_allocations(
        &self,
        bill_id: Option<String>,
        custom_label: Option<String>,
        allocations_json: String,
    ) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        #[derive(Deserialize)]
        struct Alloc {
            id: i64,
            qty: i64,
        }
        let parsed: Vec<Alloc> =
            serde_json::from_str(&allocations_json).map_err(|e| PosCoreError::Validation {
                msg: e.to_string(),
            })?;
        let pairs: Vec<(i64, i64)> = parsed.into_iter().map(|a| (a.id, a.qty)).collect();
        let key = cart_key(&guard.state.order_type, &guard.state.table);
        save_split_bill(
            &mut guard.state,
            &key,
            bill_id.as_deref(),
            custom_label.as_deref(),
            &pairs,
        )?;
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn return_split_bill_item(
        &self,
        bill_id: String,
        product_id: i64,
    ) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let key = cart_key(&guard.state.order_type, &guard.state.table);
        return_bill_item(&mut guard.state, &key, &bill_id, product_id)?;
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn return_split_bill_whole(&self, bill_id: String) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let key = cart_key(&guard.state.order_type, &guard.state.table);
        return_whole_bill(&mut guard.state, &key, &bill_id)?;
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn complete_payment(
        &self,
        bill_id: Option<String>,
        method: String,
        tendered: Option<f64>,
        card_ref: Option<String>,
    ) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let mut next_state = guard.state.clone();
        let trx = finalize_payment(
            &mut next_state,
            bill_id.as_deref(),
            &method,
            tendered,
            card_ref,
        )?;
        guard.persist_with_transaction(&trx, false, next_state)?;
        serde_json::to_string(&trx).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn build_unpaid_bill_json(
        &self,
        bill_id: Option<String>,
    ) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let key = cart_key(&guard.state.order_type, &guard.state.table);
        let (items, person) = if let Some(bid) = bill_id.as_deref() {
            let bill = guard
                .state
                .split_bills
                .get(&key)
                .and_then(|bills| bills.iter().find(|b| b.id == bid))
                .cloned()
                .ok_or_else(|| PosCoreError::Validation {
                    msg: "Split bill tidak ditemukan.".to_string(),
                })?;
            (bill.items, Some(bill.person_number))
        } else {
            (
                guard.state.carts.get(&key).cloned().unwrap_or_default(),
                None,
            )
        };
        let bill = build_provisional_unpaid_bill(&mut guard.state, &items, person)?;
        guard.persist()?;
        serde_json::to_string(&bill).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn advance_kitchen_ticket(&self, ticket_id: String) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        if let Some(pos) = guard.state.tickets.iter().position(|t| t.id == ticket_id) {
            if guard.state.tickets[pos].status == "ready" {
                guard.state.tickets.remove(pos);
            } else {
                guard.state.tickets[pos].status = "ready".to_string();
            }
        }
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn start_shift(&self, name: String, opening_cash: f64) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        if guard.state.shift.open {
            return Err(PosCoreError::Validation {
                msg: "Masih ada shift aktif.".to_string(),
            });
        }
        let today = logic::business_date_now();
        let shift_id = next_document_id("SFT", &mut guard.state.next_shift_number, &today);
        let clean_opening = require_finite_number(opening_cash, "Modal awal kas")?.max(0.0);
        let shift_name = if name.trim().is_empty() {
            suggested_shift_name()
        } else {
            name.trim().to_string()
        };
        guard.state.shift = ShiftState {
            open: true,
            id: Some(shift_id),
            name: Some(shift_name),
            cashier_id: Some(guard.state.user.id),
            cashier_name: Some(guard.state.user.name.clone()),
            opened_at: Some(Local::now().to_rfc3339()),
            opening_cash: Some(clean_opening),
            last_closed_at: None,
            last_shift_id: None,
        };
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn end_shift(&self, closing_cash: f64) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let actual_cash = require_finite_number(closing_cash, "Kas akhir")?.max(0.0);
        if !guard.state.shift.open {
            return Err(PosCoreError::Validation {
                msg: "Tidak ada shift aktif.".to_string(),
            });
        }
        let shift_id = guard
            .state
            .shift
            .id
            .clone()
            .unwrap_or_else(|| "SFT-0001".to_string());
        let (tx_count, sales, _collected, payments) = guard.db.shift_live_summary(&shift_id)?;
        let opening = guard.state.shift.opening_cash.unwrap_or(0.0);
        let expected_cash = opening + payments.cash;
        let closed_at = Local::now().to_rfc3339();

        let closed = ShiftRecord {
            id: shift_id.clone(),
            open: false,
            name: guard
                .state
                .shift
                .name
                .clone()
                .unwrap_or_else(suggested_shift_name),
            cashier_id: guard.state.shift.cashier_id,
            cashier_name: guard
                .state
                .shift
                .cashier_name
                .clone()
                .unwrap_or_else(|| guard.state.user.name.clone()),
            opened_at: guard.state.shift.opened_at.clone().unwrap_or_default(),
            opening_cash: opening,
            closed_at: closed_at.clone(),
            closing_cash: actual_cash,
            expected_cash,
            difference: actual_cash - expected_cash,
            transaction_count: tx_count,
            sales,
            payments: Some(payments),
            extra: Map::new(),
        };

        guard.state.shift_history.insert(0, closed);
        guard.state.shift = ShiftState {
            open: false,
            last_closed_at: Some(closed_at),
            last_shift_id: Some(shift_id),
            ..Default::default()
        };
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn get_shift_dashboard_json(&self) -> Result<String, PosCoreError> {
        let guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let today = logic::business_date_now();
        let (today_count, today_void_count, today_sales) = guard.db.today_live_summary(&today)?;
        let (active_count, active_sales, active_payments, expected_cash) =
            if guard.state.shift.open {
                let sid = guard.state.shift.id.as_deref().unwrap_or("");
                let (c, s, _col, pay) = guard.db.shift_live_summary(sid)?;
                let exp = guard.state.shift.opening_cash.unwrap_or(0.0) + pay.cash;
                (c, s, pay, exp)
            } else {
                (
                    0,
                    0.0,
                    PaymentTotals {
                        cash: 0.0,
                        card: 0.0,
                        qris: 0.0,
                    },
                    0.0,
                )
            };
        let dash = LiveShiftDashboard {
            today_sales,
            today_count,
            today_void_count,
            active_shift_sales: active_sales,
            active_shift_count: active_count,
            active_shift_payments: active_payments,
            expected_cash,
            suggested_shift_name: suggested_shift_name(),
        };
        serde_json::to_string(&dash).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn void_transaction(
        &self,
        transaction_id: String,
        authorizer_id: i64,
        pin: String,
        reason: String,
    ) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        if !can_access(&mut guard.state, "voidTransactions") {
            return Err(PosCoreError::Unauthorized {
                msg: "Role Anda tidak memiliki izin void transaksi.".to_string(),
            });
        }
        let trimmed_reason = reason.trim().to_string();
        if trimmed_reason.len() < 5 {
            return Err(PosCoreError::Validation {
                msg: "Alasan void minimal 5 karakter.".to_string(),
            });
        }
        let authorizer = guard
            .state
            .users
            .iter()
            .find(|u| u.id == authorizer_id && u.active && (u.role == "owner" || u.role == "admin"))
            .cloned()
            .ok_or_else(|| PosCoreError::Unauthorized {
                msg: "Void membutuhkan PIN Owner atau Admin yang aktif.".to_string(),
            })?;
        if authorizer.pin_hash != hash_pin(&pin) {
            return Err(PosCoreError::Unauthorized {
                msg: if guard.state.language == "en" {
                    "Incorrect PIN.".to_string()
                } else {
                    "PIN tidak sesuai.".to_string()
                },
            });
        }

        let mut trx = guard
            .db
            .find_transaction_by_id(&transaction_id)?
            .ok_or_else(|| PosCoreError::Validation {
                msg: "Transaksi tidak ditemukan.".to_string(),
            })?;
        if trx.status == "void" {
            return Err(PosCoreError::Validation {
                msg: "Transaksi sudah di-void.".to_string(),
            });
        }

        trx.status = "void".to_string();
        trx.void_reason = Some(trimmed_reason);
        trx.void_at = Some(Local::now().to_rfc3339());
        trx.void_by = Some(authorizer.name);
        trx.void_by_id = Some(authorizer.id);
        trx.void_authorized_role = Some(authorizer.role);
        trx.void_requested_by = Some(guard.state.user.name.clone());
        trx.void_requested_by_id = Some(guard.state.user.id);

        let mut next_state = guard.state.clone();
        for item in &trx.line_items {
            if let Some(product) = next_state
                .products
                .iter_mut()
                .find(|p| p.id == item.product_id)
            {
                if !product.unlimited_stock {
                    product.stock += item.qty.max(0);
                }
            }
        }
        if let Some(local) = next_state
            .transactions
            .iter_mut()
            .find(|t| t.id == trx.id)
        {
            *local = trx.clone();
        }

        guard.persist_with_transaction(&trx, true, next_state)?;
        serde_json::to_string(&trx).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn query_transactions_json(&self, options_json: String) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        require_any_permission(&mut guard.state, &["reports"])?;
        let options: TransactionQueryOptions =
            serde_json::from_str(&options_json).map_err(|e| PosCoreError::Validation {
                msg: e.to_string(),
            })?;
        let res = guard.db.query_transactions(&options)?;
        serde_json::to_string(&res).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn query_shifts_json(&self, options_json: String) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        require_any_permission(&mut guard.state, &["shift", "reports"])?;
        let options: ShiftQueryOptions =
            serde_json::from_str(&options_json).map_err(|e| PosCoreError::Validation {
                msg: e.to_string(),
            })?;
        let res = guard.db.query_shifts(&options)?;
        serde_json::to_string(&res).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn export_excel_report(
        &self,
        output_path: String,
        from: String,
        to: String,
        payment: String,
        cashier: String,
        search: String,
    ) -> Result<u64, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        require_any_permission(&mut guard.state, &["reports"])?;
        let txs = guard
            .db
            .query_all_filtered_transactions(&from, &to, &payment, &cashier, &search)?;
        let cashier_label = if cashier == "all" || cashier.is_empty() {
            if guard.state.language == "en" {
                "All".to_string()
            } else {
                "Semua".to_string()
            }
        } else {
            guard
                .state
                .users
                .iter()
                .find(|u| u.id.to_string() == cashier)
                .map(|u| u.name.clone())
                .unwrap_or_else(|| cashier.clone())
        };
        let meta = ExcelExportMeta {
            restaurant_name: &guard.state.settings.restaurant_name,
            language: &guard.state.language,
            period_from: &from,
            period_to: &to,
            payment_filter: if payment.is_empty() { "all" } else { &payment },
            cashier_filter: &cashier_label,
        };
        let count = export_excel_report_to_path(&output_path, &meta, &txs)?;
        Ok(count as u64)
    }

    pub fn save_category(&self, old_name: Option<String>, new_name: String) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        require_any_permission(&mut guard.state, &["menuManagement"])?;
        let name = new_name.trim().to_string();
        let en = guard.state.language == "en";
        if name.is_empty() {
            return Err(PosCoreError::Validation {
                msg: if en {
                    "Category name is required.".to_string()
                } else {
                    "Nama kategori wajib diisi.".to_string()
                },
            });
        }
        let old = old_name.unwrap_or_default().trim().to_string();
        if guard
            .state
            .categories
            .iter()
            .any(|c| c.eq_ignore_ascii_case(&name) && (old.is_empty() || !c.eq_ignore_ascii_case(&old)))
        {
            return Err(PosCoreError::Validation {
                msg: if en {
                    format!("Category \"{name}\" already exists.")
                } else {
                    format!("Kategori \"{name}\" sudah ada.")
                },
            });
        }
        if old.is_empty() {
            guard.state.categories.push(name);
        } else if let Some(idx) = guard
            .state
            .categories
            .iter()
            .position(|c| c.eq_ignore_ascii_case(&old))
        {
            let previous = guard.state.categories[idx].clone();
            guard.state.categories[idx] = name.clone();
            for p in &mut guard.state.products {
                if p.category.eq_ignore_ascii_case(&previous) {
                    p.category = name.clone();
                }
            }
        }
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn delete_category(&self, name: String) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        require_any_permission(&mut guard.state, &["menuManagement"])?;
        let trimmed = name.trim().to_string();
        let count = guard
            .state
            .products
            .iter()
            .filter(|p| p.category.eq_ignore_ascii_case(&trimmed))
            .count();
        if count > 0 {
            return Err(PosCoreError::Validation {
                msg: if guard.state.language == "en" {
                    format!("Category is still used by {count} items.")
                } else {
                    format!("Kategori masih digunakan oleh {count} menu.")
                },
            });
        }
        guard
            .state
            .categories
            .retain(|c| !c.eq_ignore_ascii_case(&trimmed));
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn save_product_json(&self, product_json: String) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        require_any_permission(&mut guard.state, &["menuManagement", "inventory"])?;
        let mut incoming: ProductRecord =
            serde_json::from_str(&product_json).map_err(|e| PosCoreError::Validation {
                msg: e.to_string(),
            })?;
        incoming.name = incoming.name.trim().to_string();
        if incoming.en.trim().is_empty() {
            incoming.en = incoming.name.clone();
        }
        if incoming.name.is_empty() {
            return Err(PosCoreError::Validation {
                msg: "Nama menu wajib diisi.".to_string(),
            });
        }
        incoming.price = require_finite_number(incoming.price, "Harga menu")?.max(0.0);
        incoming.stock = incoming.stock.max(0);
        if incoming.id > 0 {
            if let Some(existing) = guard
                .state
                .products
                .iter_mut()
                .find(|p| p.id == incoming.id)
            {
                *existing = incoming.clone();
            }
            for cart in guard.state.carts.values_mut() {
                apply_product_to_cart_items(cart, &incoming);
            }
            for bills in guard.state.split_bills.values_mut() {
                for bill in bills.iter_mut() {
                    apply_product_to_cart_items(&mut bill.items, &incoming);
                }
            }
        } else {
            let next_id = guard
                .state
                .products
                .iter()
                .map(|p| p.id)
                .max()
                .unwrap_or(0)
                + 1;
            incoming.id = next_id;
            guard.state.products.push(incoming);
        }
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn delete_product(&self, product_id: i64) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        require_any_permission(&mut guard.state, &["menuManagement"])?;
        if reserved_quantity(&guard.state, product_id) > 0 {
            return Err(PosCoreError::Validation {
                msg: "Menu masih ada dalam pesanan atau bill tertunda.".to_string(),
            });
        }
        guard.state.products.retain(|p| p.id != product_id);
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn save_table(
        &self,
        original_id: Option<String>,
        table_id: String,
        seats: u32,
    ) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        require_any_permission(&mut guard.state, &["tableManagement"])?;
        let clean_id = table_id.trim().to_uppercase();
        if clean_id.is_empty() {
            return Err(PosCoreError::Validation {
                msg: "ID meja wajib diisi.".to_string(),
            });
        }
        let seats_clamped = seats.clamp(1, 30);
        if let Some(orig) = original_id.map(|s| s.trim().to_string()).filter(|s| !s.is_empty()) {
            if guard
                .state
                .tables
                .iter()
                .any(|t| t.id.eq_ignore_ascii_case(&clean_id) && !t.id.eq_ignore_ascii_case(&orig))
            {
                return Err(PosCoreError::Validation {
                    msg: "ID meja sudah digunakan.".to_string(),
                });
            }
            if let Some(idx) = guard
                .state
                .tables
                .iter()
                .position(|t| t.id.eq_ignore_ascii_case(&orig))
            {
                let old_id = guard.state.tables[idx].id.clone();
                guard.state.tables[idx].id = clean_id.clone();
                guard.state.tables[idx].seats = seats_clamped;
                if old_id != clean_id {
                    migrate_table_data(&mut guard.state, &old_id, &clean_id);
                }
            }
        } else {
            if guard
                .state
                .tables
                .iter()
                .any(|t| t.id.eq_ignore_ascii_case(&clean_id))
            {
                return Err(PosCoreError::Validation {
                    msg: "ID meja sudah digunakan.".to_string(),
                });
            }
            guard.state.tables.push(TableRecord {
                id: clean_id,
                seats: seats_clamped,
                status: "available".to_string(),
            });
        }
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn delete_table(&self, table_id: String) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        require_any_permission(&mut guard.state, &["tableManagement"])?;
        let key = format!("table:{table_id}");
        if !all_open_items(&guard.state, &key).is_empty() {
            return Err(PosCoreError::Validation {
                msg: "Meja masih memiliki pesanan atau bill tertunda.".to_string(),
            });
        }
        if guard.state.tables.len() <= 1 {
            return Err(PosCoreError::Validation {
                msg: "Minimal satu meja harus tersedia.".to_string(),
            });
        }
        guard.state.tables.retain(|t| t.id != table_id);
        guard.state.carts.remove(&key);
        guard.state.split_bills.remove(&key);
        guard.state.order_ids.remove(&key);
        if guard.state.table == table_id {
            guard.state.table = guard.state.tables[0].id.clone();
        }
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn save_user(
        &self,
        id: Option<i64>,
        name: String,
        role: String,
        pin: Option<String>,
        active: bool,
    ) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        require_any_permission(&mut guard.state, &["users"])?;
        let clean_name = name.trim().to_string();
        if clean_name.is_empty() {
            return Err(PosCoreError::Validation {
                msg: "Nama pengguna wajib diisi.".to_string(),
            });
        }
        if let Some(uid) = id.filter(|v| *v > 0) {
            let active_owners = guard
                .state
                .users
                .iter()
                .filter(|u| u.role == "owner" && u.active)
                .count();
            let current_user_id = guard.state.user.id;
            let user_idx = guard
                .state
                .users
                .iter()
                .position(|u| u.id == uid)
                .ok_or_else(|| PosCoreError::Validation {
                    msg: "Pengguna tidak ditemukan.".to_string(),
                })?;

            let was_active_owner =
                guard.state.users[user_idx].role == "owner" && guard.state.users[user_idx].active;
            let new_active = if uid == current_user_id { true } else { active };
            if was_active_owner && (role != "owner" || !new_active) && active_owners <= 1 {
                return Err(PosCoreError::Validation {
                    msg: "Minimal satu Owner aktif diperlukan.".to_string(),
                });
            }

            guard.state.users[user_idx].name = clean_name.clone();
            guard.state.users[user_idx].role = role.clone();
            guard.state.users[user_idx].active = new_active;
            if let Some(p) = pin.filter(|s| !s.trim().is_empty()) {
                if p.len() < 4 || p.len() > 8 || !p.chars().all(|c| c.is_ascii_digit()) {
                    return Err(PosCoreError::Validation {
                        msg: "PIN harus 4-8 angka.".to_string(),
                    });
                }
                guard.state.users[user_idx].pin_hash = hash_pin(&p);
            }
            if uid == current_user_id {
                guard.state.user.name = clean_name;
                guard.state.user.role = role;
            }
        } else {
            let p = pin.ok_or_else(|| PosCoreError::Validation {
                msg: "PIN 4-8 angka wajib diisi.".to_string(),
            })?;
            if p.len() < 4 || p.len() > 8 || !p.chars().all(|c| c.is_ascii_digit()) {
                return Err(PosCoreError::Validation {
                    msg: "PIN harus 4-8 angka.".to_string(),
                });
            }
            let next_id = guard
                .state
                .users
                .iter()
                .map(|u| u.id)
                .max()
                .unwrap_or(0)
                + 1;
            guard.state.users.push(UserRecord {
                id: next_id,
                name: clean_name,
                role,
                pin_hash: hash_pin(&p),
                active,
            });
        }
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn toggle_user_active(&self, user_id: i64) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        require_any_permission(&mut guard.state, &["users"])?;
        if user_id == guard.state.user.id {
            return Err(PosCoreError::Validation {
                msg: "Tidak dapat menonaktifkan akun yang sedang masuk.".to_string(),
            });
        }
        let active_owners = guard
            .state
            .users
            .iter()
            .filter(|u| u.role == "owner" && u.active)
            .count();
        let idx = guard
            .state
            .users
            .iter()
            .position(|u| u.id == user_id)
            .ok_or_else(|| PosCoreError::Validation {
                msg: "Pengguna tidak ditemukan.".to_string(),
            })?;
        if guard.state.users[idx].role == "owner"
            && guard.state.users[idx].active
            && active_owners <= 1
        {
            return Err(PosCoreError::Validation {
                msg: "Minimal satu Owner aktif diperlukan.".to_string(),
            });
        }
        guard.state.users[idx].active = !guard.state.users[idx].active;
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn save_role(
        &self,
        role_id: Option<String>,
        name_id: String,
        name_en: String,
        permissions: Vec<String>,
    ) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        require_any_permission(&mut guard.state, &["users"])?;
        if role_id.as_deref() == Some("owner") {
            return Err(PosCoreError::Validation {
                msg: "Role Owner tidak dapat diubah.".to_string(),
            });
        }
        if permissions.is_empty() {
            return Err(PosCoreError::Validation {
                msg: "Pilih minimal satu hak akses.".to_string(),
            });
        }
        let mut perms = permissions;
        if role_id.as_deref() == Some("admin") && !perms.iter().any(|p| p == "voidTransactions") {
            perms.push("voidTransactions".to_string());
        }
        if let Some(id) = role_id.filter(|s| !s.is_empty()) {
            if let Some(role) = guard.state.roles.iter_mut().find(|r| r.id == id) {
                role.name_id = name_id.trim().to_string();
                role.name_en = name_en.trim().to_string();
                role.permissions = perms;
            } else {
                guard.state.roles.push(RoleRecord {
                    id,
                    name_id: name_id.trim().to_string(),
                    name_en: name_en.trim().to_string(),
                    system: false,
                    permissions: perms,
                });
            }
        } else {
            let base = format!("role-{}", Local::now().timestamp_millis());
            let mut new_id = base.clone();
            let mut suffix = 1usize;
            while guard.state.roles.iter().any(|r| r.id == new_id) {
                suffix += 1;
                new_id = format!("{base}-{suffix}");
            }
            guard.state.roles.push(RoleRecord {
                id: new_id,
                name_id: name_id.trim().to_string(),
                name_en: name_en.trim().to_string(),
                system: false,
                permissions: perms,
            });
        }
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn delete_role(&self, role_id: String) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        require_any_permission(&mut guard.state, &["users"])?;
        if guard
            .state
            .roles
            .iter()
            .find(|r| r.id == role_id)
            .map(|r| r.system)
            .unwrap_or(true)
        {
            return Err(PosCoreError::Validation {
                msg: "Role bawaan tidak dapat dihapus.".to_string(),
            });
        }
        if guard.state.users.iter().any(|u| u.role == role_id) {
            return Err(PosCoreError::Validation {
                msg: "Role masih digunakan oleh pengguna.".to_string(),
            });
        }
        guard.state.roles.retain(|r| r.id != role_id);
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn save_settings_json(&self, settings_json: String) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        require_any_permission(&mut guard.state, &["settings"])?;
        let mut parsed: AppSettings =
            serde_json::from_str(&settings_json).map_err(|e| PosCoreError::Validation {
                msg: e.to_string(),
            })?;
        if parsed.restaurant_name.trim().is_empty() {
            parsed.restaurant_name = "Restoran".to_string();
        }
        parsed.tax_rate = require_finite_number(parsed.tax_rate, "Tarif pajak")?.clamp(0.0, 100.0);
        guard.state.settings = parsed;
        normalize_loaded_state(&mut guard.state);
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn build_receipt_model_json(
        &self,
        transaction_json: String,
        copy_type: String,
    ) -> Result<String, PosCoreError> {
        let guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let trx: TransactionRecord =
            serde_json::from_str(&transaction_json).map_err(|e| PosCoreError::Validation {
                msg: e.to_string(),
            })?;
        let receipt = build_native_receipt(&guard.state, &trx, &copy_type);
        serde_json::to_string(&receipt).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn build_test_receipt_json(&self) -> Result<String, PosCoreError> {
        let guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let rate = guard.state.settings.tax_rate;
        let taxable = 100_000.0;
        let tax = (taxable * rate / 100.0).round();
        let sample = TransactionRecord {
            id: "TEST-THERMAL".to_string(),
            order_id: "ORD-TEST".to_string(),
            status: "closed".to_string(),
            date: logic::business_date_now(),
            timestamp: Local::now().to_rfc3339(),
            time: clock_time_now(),
            payment: "TEST PRINT".to_string(),
            payment_code: "cash".to_string(),
            tendered: Some(200_000.0),
            change: Some(200_000.0 - (150_000.0 + tax)),
            card_ref: None,
            cashier: guard.state.user.name.clone(),
            cashier_id: guard.state.user.id,
            shift_id: guard.state.shift.id.clone(),
            shift_name: guard.state.shift.name.clone(),
            waiter: if guard.state.language == "en" {
                "Waiter Name".to_string()
            } else {
                "Nama Waiter".to_string()
            },
            table: if guard.state.language == "en" {
                "Test Table".to_string()
            } else {
                "Meja Uji".to_string()
            },
            split_person: None,
            subtotal: 150_000.0,
            item_discounts_total: 0.0,
            order_discount_amount: 0.0,
            discount_amount: 0.0,
            discount_label: String::new(),
            taxable_subtotal: taxable,
            tax_rate: rate,
            tax,
            total: 150_000.0 + tax,
            line_items: vec![
                TransactionLineItem {
                    product_id: 1,
                    name: "Nasi Goreng Spesial".to_string(),
                    name_en: "Special Fried Rice".to_string(),
                    category: "Makanan".to_string(),
                    qty: 1,
                    price: 100_000.0,
                    taxable: true,
                    miscellaneous: false,
                    item_discount: None,
                    discount_amount: 0.0,
                    line_total: 100_000.0,
                    raw_line_total: Some(100_000.0),
                },
                TransactionLineItem {
                    product_id: 2,
                    name: "Minuman Tanpa Pajak".to_string(),
                    name_en: "Tax-exempt Drink".to_string(),
                    category: "Minuman".to_string(),
                    qty: 1,
                    price: 50_000.0,
                    taxable: false,
                    miscellaneous: false,
                    item_discount: None,
                    discount_amount: 0.0,
                    line_total: 50_000.0,
                    raw_line_total: Some(50_000.0),
                },
            ],
            items: vec![],
            void_reason: None,
            void_at: None,
            void_by: None,
            void_by_id: None,
            void_authorized_role: None,
            void_requested_by: None,
            void_requested_by_id: None,
            extra: Map::new(),
        };
        serde_json::to_string(&sample).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn build_escpos_bytes(
        &self,
        transaction_json: String,
        copy_type: String,
    ) -> Result<Vec<u8>, PosCoreError> {
        let guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let trx: TransactionRecord =
            serde_json::from_str(&transaction_json).map_err(|e| PosCoreError::Validation {
                msg: e.to_string(),
            })?;
        let receipt = build_native_receipt(&guard.state, &trx, &copy_type);
        let s = &guard.state.settings;
        let bytes = build_escpos_receipt(
            &receipt,
            &s.receipt_font_style,
            s.printer_width,
            s.direct_print_columns,
            s.auto_cut,
            s.cut_feed_lines,
        )?;
        Ok(bytes)
    }

    pub fn rgba_to_escpos_raster(
        &self,
        rgba: Vec<u8>,
        width: u32,
        height: u32,
    ) -> Result<Vec<u8>, PosCoreError> {
        let guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let s = &guard.state.settings;
        let bytes = rgba_to_escpos_raster_receipt(&rgba, width, height, 165, s.cut_feed_lines, s.auto_cut)?;
        Ok(bytes)
    }

    pub fn backup_database(&self, dest_path: String) -> Result<(), PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        require_any_permission(&mut guard.state, &["settings"])?;
        guard.db.backup_to(&dest_path)?;
        Ok(())
    }

    pub fn restore_database(
        &self,
        source_path: String,
        owner_pin: String,
    ) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        require_any_permission(&mut guard.state, &["settings"])?;
        let pin_hash = hash_pin(&owner_pin);
        let owner_ok = guard.state.users.iter().any(|u| {
            u.id == guard.state.user.id && u.role == "owner" && u.active && u.pin_hash == pin_hash
        });
        if !owner_ok {
            return Err(PosCoreError::Unauthorized {
                msg: "PIN Owner tidak sesuai.".to_string(),
            });
        }
        let safety = guard.db.restore_from(&source_path)?;
        guard.reload_from_db()?;
        Ok(safety)
    }

    pub fn export_menu_andamenu(&self, dest_path: String) -> Result<(), PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        require_any_permission(&mut guard.state, &["settings"])?;
        let json = export_andamenu_json(&guard.state)?;
        std::fs::write(&dest_path, json).map_err(|e| PosCoreError::Io {
            msg: e.to_string(),
        })?;
        Ok(())
    }

    pub fn import_menu_andamenu(
        &self,
        source_path: String,
        owner_pin: String,
    ) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        require_any_permission(&mut guard.state, &["settings"])?;
        let pin_hash = hash_pin(&owner_pin);
        let owner_ok = guard.state.users.iter().any(|u| {
            u.id == guard.state.user.id && u.role == "owner" && u.active && u.pin_hash == pin_hash
        });
        if !owner_ok {
            return Err(PosCoreError::Unauthorized {
                msg: "PIN Owner tidak sesuai.".to_string(),
            });
        }
        let raw = std::fs::read_to_string(&source_path).map_err(|e| PosCoreError::Io {
            msg: e.to_string(),
        })?;
        let parsed = parse_andamenu_json(&raw)?;
        guard.state.categories = parsed.categories;
        guard.state.products = parsed.products;
        guard.persist()?;
        serde_json::to_string(&guard.state).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn reset_transactions(&self, owner_pin: String) -> Result<String, PosCoreError> {
        let mut guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let owner_id = guard.state.user.id;
        let pin_hash = hash_pin(&owner_pin);
        let (deleted_transactions, deleted_shifts) =
            guard.db.reset_transactions(owner_id, &pin_hash)?;
        guard.reload_from_db()?;
        let res = ResetResult {
            deleted_transactions,
            deleted_shifts,
        };
        serde_json::to_string(&res).map_err(|e| PosCoreError::Validation {
            msg: e.to_string(),
        })
    }

    pub fn get_database_counts(&self) -> Result<Vec<i64>, PosCoreError> {
        let guard = self.inner.lock().map_err(|_| PosCoreError::Database {
            msg: "Engine lock poisoned".to_string(),
        })?;
        let (txs, shifts) = guard.db.total_counts()?;
        Ok(vec![txs, shifts])
    }
}
