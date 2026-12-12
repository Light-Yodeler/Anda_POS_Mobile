use crate::models::*;
use crate::seed::{ensure_roles, ROLE_VIEWS};
use chrono::{DateTime, Local, Timelike};
use serde_json::Map;
use sha2::{Digest, Sha256};

#[derive(Debug, thiserror::Error)]
pub enum PosError {
    #[error("{0}")]
    Validation(String),
    #[error("{0}")]
    Unauthorized(String),
    #[error("Database error: {0}")]
    Database(String),
    #[error("Serialization error: {0}")]
    Serialization(String),
    #[error("IO error: {0}")]
    Io(String),
}

pub fn hash_pin(pin: &str) -> String {
    let mut hasher = Sha256::new();
    hasher.update(pin.as_bytes());
    hex::encode(hasher.finalize())
}

pub fn business_date_now() -> String {
    Local::now().format("%Y-%m-%d").to_string()
}

pub fn clock_time_now() -> String {
    Local::now().format("%H:%M").to_string()
}

pub fn suggested_shift_name() -> String {
    let hour = Local::now().hour();
    let period = if hour < 11 {
        "Pagi"
    } else if hour < 17 {
        "Siang"
    } else {
        "Malam"
    };
    format!("Shift {period}")
}

pub fn cart_key(order_type: &str, table: &str) -> String {
    if order_type == "dineIn" {
        format!("table:{table}")
    } else {
        "takeaway".to_string()
    }
}

pub fn all_open_items(state: &AppState, key: &str) -> Vec<CartItem> {
    let mut out = state.carts.get(key).cloned().unwrap_or_default();
    if let Some(bills) = state.split_bills.get(key) {
        for bill in bills {
            out.extend(bill.items.iter().cloned());
        }
    }
    out
}

pub fn reserved_quantity(state: &AppState, product_id: i64) -> i64 {
    let mut total = 0i64;
    for cart in state.carts.values() {
        for item in cart {
            if item.id == product_id {
                total += item.qty;
            }
        }
    }
    for bills in state.split_bills.values() {
        for bill in bills {
            for item in &bill.items {
                if item.id == product_id {
                    total += item.qty;
                }
            }
        }
    }
    total
}

pub fn next_document_id(prefix: &str, counter: &mut u64, date_str: &str) -> String {
    let current = (*counter).max(1);
    *counter = current + 1;
    let compact_date = date_str.replace('-', "");
    format!("{prefix}-{compact_date}-{current:04}")
}

pub fn ensure_order_id(state: &mut AppState, key: &str) -> String {
    if let Some(existing) = state.order_ids.get(key) {
        if !existing.is_empty() {
            return existing.clone();
        }
    }
    let today = business_date_now();
    let id = next_document_id("ORD", &mut state.next_order_number, &today);
    state.order_ids.insert(key.to_string(), id.clone());
    id
}

pub fn calculate_item_discount(item: &CartItem) -> f64 {
    let Some(disc) = &item.item_discount else {
        return 0.0;
    };
    let qty = item.qty.max(0) as f64;
    let raw_total = item.price.max(0.0) * qty;
    if raw_total <= 0.0 {
        return 0.0;
    }
    if disc.discount_type == "percent" {
        (raw_total * disc.value.max(0.0) / 100.0)
            .round()
            .min(raw_total)
    } else {
        let multiplier = if disc.per_unit.unwrap_or(true) {
            qty
        } else {
            1.0
        };
        (disc.value.max(0.0) * multiplier).round().min(raw_total)
    }
}

pub fn calculate_totals(
    items: &[CartItem],
    order_meta: Option<&OrderMeta>,
    settings: &AppSettings,
    language: &str,
    all_open_items_for_key: &[CartItem],
    forced_discount: Option<f64>,
) -> CartTotals {
    let subtotal: f64 = items
        .iter()
        .map(|item| item.price.max(0.0) * (item.qty.max(0) as f64))
        .sum();
    let item_discounts_total: f64 = items.iter().map(calculate_item_discount).sum();
    let remaining_subtotal = (subtotal - item_discounts_total).max(0.0);

    let raw_taxable_subtotal: f64 = items
        .iter()
        .map(|item| {
            if !item.taxable {
                return 0.0;
            }
            let item_raw = item.price.max(0.0) * (item.qty.max(0) as f64);
            let item_disc = calculate_item_discount(item);
            (item_raw - item_disc).max(0.0)
        })
        .sum();

    let selected_option = order_meta
        .and_then(|meta| meta.discount_id.as_deref())
        .and_then(|id| settings.discount_options.iter().find(|opt| opt.id == id));

    let computed_order_discount = match (selected_option, remaining_subtotal > 0.0) {
        (Some(opt), true) => {
            if opt.discount_type == "percent" {
                (remaining_subtotal * opt.value / 100.0)
                    .round()
                    .min(remaining_subtotal)
            } else {
                let used = order_meta.map(|m| m.discount_used).unwrap_or(0.0);
                let remaining = (opt.value - used).max(0.0);
                let open_subtotal: f64 = all_open_items_for_key
                    .iter()
                    .map(|item| {
                        let raw = item.price.max(0.0) * (item.qty.max(0) as f64);
                        (raw - calculate_item_discount(item)).max(0.0)
                    })
                    .sum();
                let amount = if remaining_subtotal >= open_subtotal || open_subtotal <= 0.0 {
                    remaining
                } else {
                    (remaining * remaining_subtotal / open_subtotal).round()
                };
                amount.min(remaining_subtotal)
            }
        }
        _ => 0.0,
    };

    let order_discount_amount = forced_discount
        .unwrap_or(computed_order_discount)
        .max(0.0)
        .min(remaining_subtotal);

    let total_discount_amount = item_discounts_total + order_discount_amount;
    let taxable_order_discount = if remaining_subtotal > 0.0 {
        (order_discount_amount * raw_taxable_subtotal / remaining_subtotal).round()
    } else {
        0.0
    };
    let taxable_subtotal = (raw_taxable_subtotal - taxable_order_discount).max(0.0);
    let tax_rate = settings.tax_rate.clamp(0.0, 100.0);
    let tax = (taxable_subtotal * tax_rate / 100.0).round();
    let total = subtotal - total_discount_amount + tax;

    let discount_label = if let Some(opt) = selected_option {
        opt.label.clone()
    } else if item_discounts_total > 0.0 {
        if language == "en" {
            "Item discount".to_string()
        } else {
            "Diskon item".to_string()
        }
    } else {
        String::new()
    };

    CartTotals {
        subtotal,
        item_discounts_total,
        order_discount_amount,
        discount_amount: total_discount_amount,
        discount_label,
        taxable_subtotal,
        tax_rate,
        tax,
        total,
    }
}

pub fn merge_item(cart: &mut Vec<CartItem>, item: &CartItem, qty: i64) {
    if qty <= 0 {
        return;
    }
    if let Some(found) = cart.iter_mut().find(|existing| existing.id == item.id) {
        found.qty += qty;
        if found.item_discount.is_none() && item.item_discount.is_some() {
            found.item_discount = item.item_discount.clone();
        }
    } else {
        let mut cloned = item.clone();
        cloned.qty = qty;
        cart.push(cloned);
    }
}

pub fn resolve_table_id(state: &AppState, raw: &str) -> String {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return String::new();
    }
    if let Some(existing) = state
        .tables
        .iter()
        .find(|t| t.id.eq_ignore_ascii_case(trimmed))
    {
        return existing.id.clone();
    }
    trimmed.to_uppercase()
}

pub fn migrate_table_data(state: &mut AppState, source_table: &str, target_table: &str) {
    let s_key = format!("table:{source_table}");
    let t_key = format!("table:{target_table}");

    let source_cart = state.carts.remove(&s_key).unwrap_or_default();
    if !source_cart.is_empty() {
        let target_cart = state.carts.entry(t_key.clone()).or_default();
        for item in &source_cart {
            merge_item(target_cart, item, item.qty);
        }
    }

    let source_bills = state.split_bills.remove(&s_key).unwrap_or_default();
    if !source_bills.is_empty() {
        state
            .split_bills
            .entry(t_key.clone())
            .or_default()
            .extend(source_bills);
    }

    if let Some(s_order_id) = state.order_ids.remove(&s_key) {
        state.order_ids.entry(t_key.clone()).or_insert(s_order_id);
    }
    if let Some(s_meta) = state.order_meta.remove(&s_key) {
        state.order_meta.entry(t_key.clone()).or_insert(s_meta);
    }
    if let Some(s_counter) = state.split_person_counters.remove(&s_key) {
        let target_counter = state.split_person_counters.entry(t_key).or_insert(1);
        *target_counter = (*target_counter).max(s_counter);
    }

    for ticket in &mut state.tickets {
        if ticket.table.eq_ignore_ascii_case(source_table) {
            ticket.table = target_table.to_string();
        }
    }
    if state.order_type == "dineIn" && state.table.eq_ignore_ascii_case(source_table) {
        state.table = target_table.to_string();
    }
}

pub fn sync_table_statuses(state: &mut AppState) {
    let mut active_extra_tables: Vec<String> = Vec::new();
    for key in state.carts.keys().chain(state.split_bills.keys()) {
        if let Some(id) = key.strip_prefix("table:") {
            let trimmed = id.trim();
            if !trimmed.is_empty()
                && !all_open_items(state, key).is_empty()
                && !state
                    .tables
                    .iter()
                    .any(|t| t.id.eq_ignore_ascii_case(trimmed))
                && !active_extra_tables
                    .iter()
                    .any(|t| t.eq_ignore_ascii_case(trimmed))
            {
                active_extra_tables.push(trimmed.to_string());
            }
        }
    }
    for id in active_extra_tables {
        state.tables.push(TableRecord {
            id,
            seats: 4,
            status: "occupied".to_string(),
        });
    }

    for idx in 0..state.tables.len() {
        let key = format!("table:{}", state.tables[idx].id);
        let occupied = !all_open_items(state, &key).is_empty();
        state.tables[idx].status = if occupied {
            "occupied".to_string()
        } else {
            "available".to_string()
        };
    }
}

pub fn transfer_table(
    state: &mut AppState,
    source_table: &str,
    target_table: &str,
) -> Result<(), PosError> {
    let src = resolve_table_id(state, source_table);
    let dst = resolve_table_id(state, target_table);
    if src.is_empty() || dst.is_empty() || src.eq_ignore_ascii_case(&dst) {
        return Err(PosError::Validation(if state.language == "en" {
            "Source and destination tables are invalid.".to_string()
        } else {
            "Meja sumber dan tujuan tidak valid.".to_string()
        }));
    }
    let s_key = format!("table:{src}");
    if all_open_items(state, &s_key).is_empty() {
        return Err(PosError::Validation(if state.language == "en" {
            "No active orders on this table.".to_string()
        } else {
            "Tidak ada pesanan aktif di meja ini.".to_string()
        }));
    }

    if !state.tables.iter().any(|t| t.id.eq_ignore_ascii_case(&dst)) {
        state.tables.push(TableRecord {
            id: dst.clone(),
            seats: 4,
            status: "occupied".to_string(),
        });
    }

    migrate_table_data(state, &src, &dst);
    sync_table_statuses(state);
    Ok(())
}

pub fn save_split_bill(
    state: &mut AppState,
    key: &str,
    bill_id: Option<&str>,
    custom_label: Option<&str>,
    allocations: &[(i64, i64)],
) -> Result<SplitBill, PosError> {
    let cart = state.carts.get(key).cloned().unwrap_or_default();
    if cart.is_empty() {
        return Err(PosError::Validation(if state.language == "en" {
            "There are no remaining items to save.".to_string()
        } else {
            "Tidak ada sisa pesanan untuk disimpan.".to_string()
        }));
    }

    let mut moved_items: Vec<(CartItem, i64)> = Vec::new();
    for item in &cart {
        let move_qty = allocations
            .iter()
            .find(|(id, _)| *id == item.id)
            .map(|(_, q)| (*q).clamp(0, item.qty))
            .unwrap_or(0);
        if move_qty > 0 {
            moved_items.push((item.clone(), move_qty));
        }
    }
    if moved_items.is_empty() {
        return Err(PosError::Validation(if state.language == "en" {
            "Select at least one portion to save.".to_string()
        } else {
            "Pilih minimal satu porsi untuk disimpan.".to_string()
        }));
    }

    let existing_idx = bill_id.and_then(|id| {
        state
            .split_bills
            .get(key)
            .and_then(|bills| bills.iter().position(|b| b.id == id))
    });

    let target_bill = if let Some(idx) = existing_idx {
        let bills = state.split_bills.entry(key.to_string()).or_default();
        let bill = &mut bills[idx];
        if let Some(label) = custom_label {
            let trimmed = label.trim();
            if !trimmed.is_empty() {
                bill.label = trimmed.to_string();
            }
        }
        for (item, move_qty) in &moved_items {
            merge_item(&mut bill.items, item, *move_qty);
        }
        bill.clone()
    } else {
        let person = *state.split_person_counters.get(key).unwrap_or(&1);
        state
            .split_person_counters
            .insert(key.to_string(), person + 1);
        let id = format!("SB-{:04}", state.next_split_bill_number.max(1));
        state.next_split_bill_number = state.next_split_bill_number.max(1) + 1;
        let label = custom_label
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(String::from)
            .unwrap_or_else(|| format!("Orang {person}"));
        let mut new_bill = SplitBill {
            id,
            person_number: person,
            label,
            items: Vec::new(),
            created_at: Local::now().to_rfc3339(),
        };
        for (item, move_qty) in &moved_items {
            merge_item(&mut new_bill.items, item, *move_qty);
        }
        state
            .split_bills
            .entry(key.to_string())
            .or_default()
            .push(new_bill.clone());
        new_bill
    };

    let mut remaining_cart = Vec::new();
    for item in cart {
        let moved = moved_items
            .iter()
            .find(|(m, _)| m.id == item.id)
            .map(|(_, q)| *q)
            .unwrap_or(0);
        if item.qty - moved > 0 {
            let mut rem = item;
            rem.qty -= moved;
            remaining_cart.push(rem);
        }
    }
    state.carts.insert(key.to_string(), remaining_cart);
    Ok(target_bill)
}

pub fn return_bill_item(
    state: &mut AppState,
    key: &str,
    bill_id: &str,
    product_id: i64,
) -> Result<(), PosError> {
    let Some(bills) = state.split_bills.get_mut(key) else {
        return Ok(());
    };
    let Some(bill_idx) = bills.iter().position(|b| b.id == bill_id) else {
        return Ok(());
    };
    let mut returned_item: Option<CartItem> = None;
    if let Some(item_idx) = bills[bill_idx]
        .items
        .iter()
        .position(|i| i.id == product_id)
    {
        let item = &mut bills[bill_idx].items[item_idx];
        returned_item = Some(item.clone());
        item.qty -= 1;
        if item.qty <= 0 {
            bills[bill_idx].items.remove(item_idx);
        }
    }
    if bills[bill_idx].items.is_empty() {
        bills.remove(bill_idx);
    }
    if let Some(item) = returned_item {
        let cart = state.carts.entry(key.to_string()).or_default();
        merge_item(cart, &item, 1);
    }
    Ok(())
}

pub fn return_whole_bill(state: &mut AppState, key: &str, bill_id: &str) -> Result<(), PosError> {
    let Some(bills) = state.split_bills.get_mut(key) else {
        return Ok(());
    };
    let Some(bill_idx) = bills.iter().position(|b| b.id == bill_id) else {
        return Ok(());
    };
    let removed = bills.remove(bill_idx);
    let cart = state.carts.entry(key.to_string()).or_default();
    for item in &removed.items {
        merge_item(cart, item, item.qty);
    }
    Ok(())
}

fn payment_label(method: &str, language: &str) -> String {
    match (method, language) {
        ("cash", "en") => "Cash".to_string(),
        ("cash", _) => "Tunai".to_string(),
        ("card", "en") => "Card".to_string(),
        ("card", _) => "Kartu".to_string(),
        ("unpaid", "en") => "UNPAID BILL".to_string(),
        ("unpaid", _) => "BELUM DIBAYAR".to_string(),
        _ => "QRIS".to_string(),
    }
}

pub fn make_transaction(
    state: &mut AppState,
    key: &str,
    items: &[CartItem],
    method: &str,
    person: Option<u32>,
    tendered: Option<f64>,
    card_ref: Option<String>,
) -> Result<TransactionRecord, PosError> {
    if items.is_empty() {
        return Err(PosError::Validation("Keranjang kosong.".to_string()));
    }
    if !state.shift.open || state.shift.id.as_deref().unwrap_or("").is_empty() {
        return Err(PosError::Validation(
            "Mulai shift kasir sebelum memproses pembayaran.".to_string(),
        ));
    }

    let open_items = all_open_items(state, key);
    let order_meta = state.order_meta.get(key).cloned();
    let sum = calculate_totals(
        items,
        order_meta.as_ref(),
        &state.settings,
        &state.language,
        &open_items,
        None,
    );

    if method == "cash" {
        let t_val = tendered.unwrap_or(0.0);
        if !t_val.is_finite() {
            return Err(PosError::Validation(
                "Nominal uang diterima tidak valid.".to_string(),
            ));
        }
        if t_val < sum.total {
            return Err(PosError::Validation(format!(
                "Uang tamu masih kurang Rp {:.0}.",
                sum.total - t_val
            )));
        }
    }

    let now = Local::now();
    let today = now.format("%Y-%m-%d").to_string();
    let time = now.format("%H:%M").to_string();
    let timestamp = now.to_rfc3339();
    let order_id = ensure_order_id(state, key);
    let inv_id = next_document_id("INV", &mut state.next_invoice_number, &today);

    if sum.order_discount_amount > 0.0 {
        let meta = state.order_meta.entry(key.to_string()).or_default();
        meta.discount_used += sum.order_discount_amount;
    }

    let change = if method == "cash" {
        tendered.map(|t| (t - sum.total).max(0.0))
    } else {
        None
    };

    let line_items: Vec<TransactionLineItem> = items
        .iter()
        .map(|x| {
            let disc = calculate_item_discount(x);
            let raw = x.price * (x.qty as f64);
            TransactionLineItem {
                product_id: x.id,
                name: x.name.clone(),
                name_en: x.en.clone(),
                category: x.category.clone(),
                qty: x.qty,
                price: x.price,
                taxable: x.taxable,
                miscellaneous: x.miscellaneous,
                item_discount: x.item_discount.clone(),
                discount_amount: disc,
                line_total: (raw - disc).max(0.0),
                raw_line_total: Some(raw),
            }
        })
        .collect();

    let items_summary: Vec<String> = items.iter().map(|x| format!("{}× {}", x.qty, x.name)).collect();
    let table_label = if state.order_type == "dineIn" {
        state.table.clone()
    } else {
        "Takeaway".to_string()
    };

    Ok(TransactionRecord {
        id: inv_id,
        order_id,
        status: "closed".to_string(),
        date: today,
        timestamp,
        time,
        payment: payment_label(method, &state.language),
        payment_code: method.to_string(),
        tendered: if method == "cash" { tendered } else { None },
        change,
        card_ref: card_ref.filter(|s| !s.trim().is_empty()),
        cashier: state.user.name.clone(),
        cashier_id: state.user.id,
        shift_id: state.shift.id.clone(),
        shift_name: state.shift.name.clone(),
        waiter: order_meta
            .map(|m| m.waiter)
            .filter(|w| !w.trim().is_empty())
            .unwrap_or_else(|| "—".to_string()),
        table: table_label,
        split_person: person,
        subtotal: sum.subtotal,
        item_discounts_total: sum.item_discounts_total,
        order_discount_amount: sum.order_discount_amount,
        discount_amount: sum.discount_amount,
        discount_label: sum.discount_label,
        taxable_subtotal: sum.taxable_subtotal,
        tax_rate: sum.tax_rate,
        tax: sum.tax,
        total: sum.total,
        line_items,
        items: items_summary,
        void_reason: None,
        void_at: None,
        void_by: None,
        void_by_id: None,
        void_authorized_role: None,
        void_requested_by: None,
        void_requested_by_id: None,
        extra: Map::new(),
    })
}

pub fn finalize_payment(
    state: &mut AppState,
    bill_id: Option<&str>,
    method: &str,
    tendered: Option<f64>,
    card_ref: Option<String>,
) -> Result<TransactionRecord, PosError> {
    let key = cart_key(&state.order_type, &state.table);
    let (items, person) = if let Some(bid) = bill_id {
        let bill = state
            .split_bills
            .get(&key)
            .and_then(|bills| bills.iter().find(|b| b.id == bid))
            .cloned()
            .ok_or_else(|| PosError::Validation("Split bill tidak ditemukan.".to_string()))?;
        (bill.items, Some(bill.person_number))
    } else {
        let cart = state.carts.get(&key).cloned().unwrap_or_default();
        (cart, None)
    };

    let trx = make_transaction(state, &key, &items, method, person, tendered, card_ref)?;

    if state.settings.kitchen_enabled {
        let suffix = trx.id.split('-').next_back().unwrap_or("0001");
        state.tickets.insert(
            0,
            KitchenTicket {
                id: format!("D-{suffix}"),
                order_id: Some(trx.order_id.clone()),
                table: if state.order_type == "dineIn" {
                    state.table.clone()
                } else {
                    "TA".to_string()
                },
                items: items.iter().map(|x| format!("{}× {}", x.qty, x.name)).collect(),
                status: "cooking".to_string(),
                time: trx.time.clone(),
            },
        );
    }

    for item in &items {
        if let Some(product) = state.products.iter_mut().find(|p| p.id == item.id) {
            if !product.unlimited_stock {
                product.stock = (product.stock - item.qty).max(0);
            }
        }
    }

    if let Some(bid) = bill_id {
        if let Some(bills) = state.split_bills.get_mut(&key) {
            bills.retain(|b| b.id != bid);
        }
    } else {
        state.carts.insert(key.clone(), Vec::new());
    }

    if all_open_items(state, &key).is_empty() {
        state.carts.remove(&key);
        state.split_bills.remove(&key);
        state.order_ids.remove(&key);
        state.split_person_counters.remove(&key);
        state.order_meta.remove(&key);
    }

    state.transactions.push(trx.clone());
    if state.transactions.len() > 100 {
        let drain_count = state.transactions.len() - 100;
        state.transactions.drain(0..drain_count);
    }

    Ok(trx)
}

pub fn build_provisional_unpaid_bill(
    state: &mut AppState,
    items: &[CartItem],
    person: Option<u32>,
) -> Result<TransactionRecord, PosError> {
    if items.is_empty() {
        return Err(PosError::Validation("Keranjang kosong.".to_string()));
    }
    let key = cart_key(&state.order_type, &state.table);
    let open_items = all_open_items(state, &key);
    let order_meta = state.order_meta.get(&key).cloned();
    let sum = calculate_totals(
        items,
        order_meta.as_ref(),
        &state.settings,
        &state.language,
        &open_items,
        None,
    );
    let now = Local::now();
    let order_id = ensure_order_id(state, &key);
    let line_items: Vec<TransactionLineItem> = items
        .iter()
        .map(|x| {
            let disc = calculate_item_discount(x);
            let raw = x.price * (x.qty as f64);
            TransactionLineItem {
                product_id: x.id,
                name: x.name.clone(),
                name_en: x.en.clone(),
                category: x.category.clone(),
                qty: x.qty,
                price: x.price,
                taxable: x.taxable,
                miscellaneous: x.miscellaneous,
                item_discount: x.item_discount.clone(),
                discount_amount: disc,
                line_total: (raw - disc).max(0.0),
                raw_line_total: Some(raw),
            }
        })
        .collect();

    Ok(TransactionRecord {
        id: format!("UNPAID-{order_id}"),
        order_id,
        status: "unpaid".to_string(),
        date: now.format("%Y-%m-%d").to_string(),
        timestamp: now.to_rfc3339(),
        time: now.format("%H:%M").to_string(),
        payment: payment_label("unpaid", &state.language),
        payment_code: "unpaid".to_string(),
        tendered: None,
        change: None,
        card_ref: None,
        cashier: state.user.name.clone(),
        cashier_id: state.user.id,
        shift_id: state.shift.id.clone(),
        shift_name: state.shift.name.clone(),
        waiter: order_meta
            .map(|m| m.waiter)
            .filter(|w| !w.trim().is_empty())
            .unwrap_or_else(|| "—".to_string()),
        table: if state.order_type == "dineIn" {
            state.table.clone()
        } else {
            "Takeaway".to_string()
        },
        split_person: person,
        subtotal: sum.subtotal,
        item_discounts_total: sum.item_discounts_total,
        order_discount_amount: sum.order_discount_amount,
        discount_amount: sum.discount_amount,
        discount_label: sum.discount_label,
        taxable_subtotal: sum.taxable_subtotal,
        tax_rate: sum.tax_rate,
        tax: sum.tax,
        total: sum.total,
        line_items,
        items: items.iter().map(|x| format!("{}× {}", x.qty, x.name)).collect(),
        void_reason: None,
        void_at: None,
        void_by: None,
        void_by_id: None,
        void_authorized_role: None,
        void_requested_by: None,
        void_requested_by_id: None,
        extra: Map::new(),
    })
}

pub fn can_access(state: &mut AppState, permission: &str) -> bool {
    ensure_roles(state);
    state
        .roles
        .iter()
        .find(|r| r.id == state.user.role)
        .or_else(|| state.roles.iter().find(|r| r.id == "cashier"))
        .map(|r| r.permissions.iter().any(|p| p == permission))
        .unwrap_or(false)
}

pub fn allowed_views(state: &mut AppState) -> Vec<String> {
    ensure_roles(state);
    let mut views: Vec<String> = ROLE_VIEWS
        .iter()
        .filter(|v| can_access(state, v))
        .map(|v| (*v).to_string())
        .collect();
    if !state.settings.kitchen_enabled {
        views.retain(|v| v != "kitchen");
    }
    views
}

pub fn normalized_search(value: &str) -> String {
    value
        .trim()
        .to_uppercase()
        .chars()
        .filter(|c| c.is_ascii_alphanumeric())
        .collect()
}

pub fn id_matches_search(value: &str, query: &str) -> bool {
    let q = normalized_search(query);
    if q.is_empty() {
        return true;
    }
    let v = normalized_search(value);
    if q.chars().all(|c| c.is_ascii_digit()) {
        let digits: String = v.chars().filter(|c| c.is_ascii_digit()).collect();
        digits.contains(&q)
    } else {
        v.contains(&q)
    }
}

pub fn format_idr(amount: f64) -> String {
    let rounded = amount.round() as i64;
    let negative = rounded < 0;
    let digits = rounded.abs().to_string();
    let mut grouped = String::with_capacity(digits.len() + digits.len() / 3);
    for (idx, ch) in digits.chars().rev().enumerate() {
        if idx > 0 && idx % 3 == 0 {
            grouped.push('.');
        }
        grouped.push(ch);
    }
    let formatted: String = grouped.chars().rev().collect();
    if negative {
        format!("-Rp {formatted}")
    } else {
        format!("Rp {formatted}")
    }
}

pub fn localized_receipt_item_name(
    item: &TransactionLineItem,
    products: &[ProductRecord],
    language: &str,
) -> String {
    if language != "en" {
        return item.name.clone();
    }
    if !item.name_en.trim().is_empty() {
        return item.name_en.clone();
    }
    if let Some(p) = products.iter().find(|p| p.id == item.product_id) {
        if !p.en.trim().is_empty() {
            return p.en.clone();
        }
    }
    item.name.clone()
}

pub fn build_native_receipt(
    state: &AppState,
    tx: &TransactionRecord,
    copy_type: &str,
) -> NativeReceipt {
    let en = state.language == "en";
    let status = match (tx.status.as_str(), en) {
        ("unpaid", true) => "UNPAID BILL",
        ("unpaid", false) => "BELUM DIBAYAR",
        ("void", _) => "VOID",
        (_, true) => "CLOSED BILL",
        (_, false) => "LUNAS",
    };
    let mut meta = vec![status.to_string()];
    if copy_type == "restaurant" {
        meta.push(if en {
            "RESTAURANT COPY".to_string()
        } else {
            "SALINAN RESTO".to_string()
        });
    }
    meta.push(tx.id.clone());
    meta.push(format!("{} · {}", tx.order_id, tx.time));
    let mut table_line = tx.table.clone();
    if let Some(person) = tx.split_person {
        table_line.push_str(&if en {
            format!(" · Person {person}")
        } else {
            format!(" · Orang {person}")
        });
    }
    meta.push(table_line);
    meta.push(format!(
        "Waiter: {}",
        if tx.waiter.is_empty() { "—" } else { &tx.waiter }
    ));

    let mut rows = Vec::new();
    for item in &tx.line_items {
        let name = localized_receipt_item_name(item, &state.products, &state.language);
        rows.push(ReceiptRow {
            left: format!("{}x {}", item.qty, name),
            right: format_idr(item.line_total),
            section_start: false,
            emphasis: false,
        });
        if item.discount_amount > 0.0 {
            let label = item
                .item_discount
                .as_ref()
                .map(|d| d.label.as_str())
                .unwrap_or(if en { "Item discount" } else { "Diskon item" });
            rows.push(ReceiptRow {
                left: format!("  -> {label}"),
                right: format!("-{}", format_idr(item.discount_amount)),
                section_start: false,
                emphasis: false,
            });
        }
    }

    rows.push(ReceiptRow {
        left: "Subtotal".to_string(),
        right: format_idr(tx.subtotal),
        section_start: true,
        emphasis: true,
    });
    if tx.discount_amount > 0.0 {
        let label = if tx.discount_label.is_empty() {
            if en { "Discount" } else { "Diskon" }.to_string()
        } else if tx.discount_label == "Diskon item" || tx.discount_label == "Item discount" {
            if en { "Item discount" } else { "Diskon item" }.to_string()
        } else {
            tx.discount_label.clone()
        };
        rows.push(ReceiptRow {
            left: label,
            right: format!("-{}", format_idr(tx.discount_amount)),
            section_start: false,
            emphasis: false,
        });
    }
    rows.push(ReceiptRow {
        left: if en {
            "Taxable amount".to_string()
        } else {
            "Dasar kena pajak".to_string()
        },
        right: format_idr(tx.taxable_subtotal),
        section_start: false,
        emphasis: false,
    });
    let rate_display = if (tx.tax_rate - tx.tax_rate.round()).abs() < 0.001 {
        format!("{}", tx.tax_rate.round() as i64)
    } else {
        format!("{:.2}", tx.tax_rate)
    };
    rows.push(ReceiptRow {
        left: if en {
            format!("Tax ({rate_display}%)")
        } else {
            format!("Pajak ({rate_display}%)")
        },
        right: format_idr(tx.tax),
        section_start: false,
        emphasis: false,
    });
    rows.push(ReceiptRow {
        left: "Total".to_string(),
        right: format_idr(tx.total),
        section_start: false,
        emphasis: true,
    });

    if tx.payment_code == "cash" {
        if let Some(tendered) = tx.tendered {
            rows.push(ReceiptRow {
                left: if en {
                    "Cash tendered".to_string()
                } else {
                    "Uang tamu".to_string()
                },
                right: format_idr(tendered),
                section_start: false,
                emphasis: false,
            });
            rows.push(ReceiptRow {
                left: if en {
                    "Change".to_string()
                } else {
                    "Kembalian".to_string()
                },
                right: format_idr(tx.change.unwrap_or(0.0)),
                section_start: false,
                emphasis: false,
            });
        }
    }

    let payment_text = if tx.payment == "TEST PRINT" {
        tx.payment.clone()
    } else if matches!(tx.payment_code.as_str(), "cash" | "card" | "qris" | "unpaid") {
        payment_label(&tx.payment_code, &state.language)
    } else {
        tx.payment.clone()
    };
    let mut footer = vec![
        payment_text,
        if en {
            format!("Cashier: {}", tx.cashier)
        } else {
            format!("Kasir: {}", tx.cashier)
        },
        String::new(),
        if en {
            "Thank you".to_string()
        } else {
            "Terima kasih".to_string()
        },
    ];
    if let Some(card_ref) = &tx.card_ref {
        if !card_ref.trim().is_empty() {
            footer.insert(1, format!("Ref: {card_ref}"));
        }
    }

    NativeReceipt {
        logo: state.settings.brand_logo.clone(),
        heading: if state.settings.restaurant_name.trim().is_empty() {
            "Anda POS".to_string()
        } else {
            state.settings.restaurant_name.clone()
        },
        meta,
        rows,
        notes: Vec::new(),
        footer,
    }
}

pub fn parse_andamenu_json(raw: &str) -> Result<MenuBackupPayload, PosError> {
    let payload: MenuBackupPayload = serde_json::from_str(raw)
        .map_err(|e| PosError::Serialization(format!("Backup menu tidak dapat dibaca: {e}")))?;
    if payload.format != "anda-pos-menu" || payload.categories.is_empty() || payload.products.is_empty()
    {
        return Err(PosError::Validation(
            "Format backup menu tidak valid.".to_string(),
        ));
    }
    let mut valid_categories = Vec::new();
    for c in payload.categories {
        let trimmed = c.trim().to_string();
        if !trimmed.is_empty() && !valid_categories.contains(&trimmed) {
            valid_categories.push(trimmed);
        }
    }
    let raw_valid: Vec<ProductRecord> = payload
        .products
        .into_iter()
        .filter(|p| !p.name.trim().is_empty() && !p.category.trim().is_empty() && p.price.is_finite())
        .collect();
    let mut used_ids: std::collections::HashSet<i64> = raw_valid
        .iter()
        .filter(|p| p.id > 0)
        .map(|p| p.id)
        .collect();
    let mut next_fallback_id = 1i64;
    let valid_products: Vec<ProductRecord> = raw_valid
        .into_iter()
        .map(|mut p| {
            if p.id <= 0 {
                while !used_ids.insert(next_fallback_id) {
                    next_fallback_id += 1;
                }
                p.id = next_fallback_id;
                next_fallback_id += 1;
            }
            p.price = p.price.max(0.0);
            p.stock = p.stock.max(0);
            p
        })
        .collect();
    if valid_categories.is_empty() || valid_products.is_empty() {
        return Err(PosError::Validation(
            "File backup tidak berisi kategori dan menu yang valid.".to_string(),
        ));
    }
    Ok(MenuBackupPayload {
        format: payload.format,
        version: payload.version,
        exported_at: payload.exported_at,
        restaurant_name: payload.restaurant_name,
        categories: valid_categories,
        products: valid_products,
    })
}

pub fn export_andamenu_json(state: &AppState) -> Result<String, PosError> {
    let payload = MenuBackupPayload {
        format: "anda-pos-menu".to_string(),
        version: 1,
        exported_at: Local::now().to_rfc3339(),
        restaurant_name: state.settings.restaurant_name.clone(),
        categories: state.categories.clone(),
        products: state.products.clone(),
    };
    serde_json::to_string_pretty(&payload)
        .map_err(|e| PosError::Serialization(format!("Gagal membuat backup menu: {e}")))
}

pub fn is_valid_iso_timestamp(value: &str) -> bool {
    DateTime::parse_from_rfc3339(value).is_ok()
}
