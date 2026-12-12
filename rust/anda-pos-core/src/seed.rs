use crate::logic::parse_andamenu_json;
use crate::models::*;
use serde_json::{Map, Value};
use std::collections::{HashMap, HashSet};

pub const BUNDLED_MENU_VERSION: &str = "2026-11-15T06:55:00.000Z";
const BUNDLED_ANDAMENU_JSON: &str =
    include_str!("../../../anda-pos-menu-2026-11-15.andamenu");

pub fn bundled_menu() -> (Vec<String>, Vec<ProductRecord>) {
    let parsed = parse_andamenu_json(BUNDLED_ANDAMENU_JSON)
        .expect("bundled anda-pos-menu-2026-11-15.andamenu must be valid");
    (parsed.categories, parsed.products)
}

pub fn apply_bundled_menu_if_needed(state: &mut AppState) -> bool {
    let already_applied = state
        .extra
        .get("bundledMenuVersion")
        .and_then(|v| v.as_str())
        == Some(BUNDLED_MENU_VERSION);
    if already_applied {
        return false;
    }

    let (categories, products) = bundled_menu();
    let new_by_id: HashMap<i64, &str> = products
        .iter()
        .map(|p| (p.id, p.name.as_str()))
        .collect();

    let has_stale_cart = state.carts.values().chain(
        state
            .split_bills
            .values()
            .flat_map(|bills| bills.iter().map(|b| &b.items)),
    ).any(|items| {
        items.iter().any(|item| {
            !item.miscellaneous
                && new_by_id
                    .get(&item.id)
                    .map(|name| *name != item.name.as_str())
                    .unwrap_or(true)
        })
    });

    if has_stale_cart {
        state.carts.clear();
        state.split_bills.clear();
        state.split_person_counters.clear();
        state.order_ids.clear();
        state.order_meta.clear();
    }

    state.categories = categories;
    state.products = products;
    state.extra.insert(
        "bundledMenuVersion".to_string(),
        Value::String(BUNDLED_MENU_VERSION.to_string()),
    );
    true
}

pub const ROLE_VIEWS: [&str; 10] = [
    "pos",
    "tables",
    "kitchen",
    "inventory",
    "menuManagement",
    "tableManagement",
    "users",
    "reports",
    "shift",
    "settings",
];

pub fn default_roles() -> Vec<RoleRecord> {
    let mut owner_perms: Vec<String> = ROLE_VIEWS.iter().map(|s| (*s).to_string()).collect();
    owner_perms.push("manageRoles".to_string());
    owner_perms.push("voidTransactions".to_string());

    let admin_perms: Vec<String> = vec![
        "pos",
        "tables",
        "kitchen",
        "inventory",
        "menuManagement",
        "tableManagement",
        "reports",
        "shift",
        "settings",
        "voidTransactions",
    ]
    .into_iter()
    .map(String::from)
    .collect();

    let cashier_perms: Vec<String> = vec!["pos", "tables", "kitchen", "shift"]
        .into_iter()
        .map(String::from)
        .collect();

    vec![
        RoleRecord {
            id: "owner".to_string(),
            name_id: "Owner".to_string(),
            name_en: "Owner".to_string(),
            system: true,
            permissions: owner_perms,
        },
        RoleRecord {
            id: "admin".to_string(),
            name_id: "Admin".to_string(),
            name_en: "Admin".to_string(),
            system: true,
            permissions: admin_perms,
        },
        RoleRecord {
            id: "cashier".to_string(),
            name_id: "Kasir".to_string(),
            name_en: "Cashier".to_string(),
            system: true,
            permissions: cashier_perms,
        },
    ]
}

pub fn ensure_roles(state: &mut AppState) {
    let defaults = default_roles();
    if state.roles.is_empty() {
        state.roles = defaults.clone();
    } else {
        for preset in defaults {
            if let Some(role) = state.roles.iter_mut().find(|r| r.id == preset.id) {
                if role.name_id.is_empty() {
                    role.name_id = preset.name_id;
                }
                if role.name_en.is_empty() {
                    role.name_en = preset.name_en;
                }
                role.system = true;
                if role.id == "owner" {
                    let mut set: HashSet<String> = role.permissions.iter().cloned().collect();
                    for perm in preset.permissions {
                        if set.insert(perm.clone()) {
                            role.permissions.push(perm);
                        }
                    }
                }
                if (role.id == "owner" || role.id == "admin")
                    && !role.permissions.iter().any(|p| p == "voidTransactions")
                {
                    role.permissions.push("voidTransactions".to_string());
                }
            } else {
                state.roles.push(preset);
            }
        }
    }
    let valid_role_ids: HashSet<String> = state.roles.iter().map(|r| r.id.clone()).collect();
    for user in &mut state.users {
        if !valid_role_ids.contains(&user.role) {
            user.role = "cashier".to_string();
        }
    }
}

pub fn seed_state() -> AppState {
    let (categories, products) = bundled_menu();

    let tables = (0..12)
        .map(|i| TableRecord {
            id: format!("M{}", i + 1),
            seats: [2, 4, 4, 6][i % 4],
            status: "available".to_string(),
        })
        .collect();

    let users = vec![
        UserRecord {
            id: 1,
            name: "Owner".to_string(),
            role: "owner".to_string(),
            // SHA-256("1234")
            pin_hash: "03ac674216f3e15c761ee1a5e255f067953623c8b388b4459e13f978d7c846f4"
                .to_string(),
            active: true,
        },
        UserRecord {
            id: 2,
            name: "Admin".to_string(),
            role: "admin".to_string(),
            // SHA-256("2345")
            pin_hash: "38083c7ee9121e17401883566a148aa5c2e2d55dc53bc4a94a026517dbff3c6b"
                .to_string(),
            active: true,
        },
        UserRecord {
            id: 3,
            name: "Kasir 01".to_string(),
            role: "cashier".to_string(),
            // SHA-256("3456")
            pin_hash: "ceaa28bba4caba687dc31b1bbe79eca3c70c33f871f1ce8f528cf9ab5cfd76dd"
                .to_string(),
            active: true,
        },
    ];

    let tickets = vec![
        KitchenTicket {
            id: "D-028".to_string(),
            order_id: None,
            table: "M6".to_string(),
            items: vec![
                "2× Sate Pincuk Mandalika".to_string(),
                "1× Nasi / Mie Goreng Nusantara".to_string(),
            ],
            status: "cooking".to_string(),
            time: "12:42".to_string(),
        },
        KitchenTicket {
            id: "D-027".to_string(),
            order_id: None,
            table: "M3".to_string(),
            items: vec!["1× Tenderloin Steak".to_string()],
            status: "ready".to_string(),
            time: "12:36".to_string(),
        },
    ];

    let mut extra = Map::new();
    extra.insert(
        "bundledMenuVersion".to_string(),
        Value::String(BUNDLED_MENU_VERSION.to_string()),
    );

    AppState {
        language: "id".to_string(),
        active_view: "pos".to_string(),
        order_type: "dineIn".to_string(),
        table: "M3".to_string(),
        carts: HashMap::new(),
        split_bills: HashMap::new(),
        split_person_counters: HashMap::new(),
        order_ids: HashMap::new(),
        order_meta: HashMap::new(),
        next_order_number: 1,
        next_invoice_number: 1,
        next_split_bill_number: 1,
        next_shift_number: 1,
        settings: AppSettings::default(),
        categories,
        users,
        roles: default_roles(),
        user: ActiveUser {
            id: 3,
            name: "Kasir 01".to_string(),
            role: "cashier".to_string(),
        },
        shift: ShiftState::default(),
        shift_history: Vec::new(),
        products,
        tables,
        tickets,
        transactions: Vec::new(),
        extra,
    }
}

pub fn normalize_loaded_state(state: &mut AppState) {
    ensure_roles(state);

    if state.next_order_number == 0 {
        state.next_order_number = 1;
    }
    if state.next_invoice_number == 0 {
        state.next_invoice_number = 1;
    }
    if state.next_split_bill_number == 0 {
        state.next_split_bill_number = 1;
    }
    if state.next_shift_number == 0 {
        state.next_shift_number = 1;
    }
    if state.categories.is_empty() && !state.products.is_empty() {
        let mut seen = HashSet::new();
        for product in &state.products {
            if seen.insert(product.category.clone()) {
                state.categories.push(product.category.clone());
            }
        }
    }
    if state.users.is_empty() {
        state.users = seed_state().users;
    }
    if state.user.id == 0 {
        if let Some(matched) = state.users.iter().find(|u| u.role == state.user.role) {
            state.user = ActiveUser {
                id: matched.id,
                name: matched.name.clone(),
                role: matched.role.clone(),
            };
        }
    }
    if state.shift.open && state.shift.id.as_deref().unwrap_or("").is_empty() {
        state.shift = ShiftState::default();
    }
    state.settings.tax_rate = state.settings.tax_rate.clamp(0.0, 100.0);
    state.settings.discount_options.retain(|opt| {
        !opt.label.is_empty() && (opt.discount_type == "percent" || opt.discount_type == "fixed")
    });
    for opt in &mut state.settings.discount_options {
        if opt.value < 0.0 {
            opt.value = 0.0;
        }
    }
    let feed_migrated = state
        .extra
        .get("compactFeedMigratedV1")
        .and_then(|v| v.as_bool())
        .unwrap_or(false);
    if !feed_migrated {
        if state.settings.cut_feed_lines >= 8 || state.settings.cut_feed_lines == 0 {
            state.settings.cut_feed_lines = 3;
        }
        state
            .extra
            .insert("compactFeedMigratedV1".to_string(), Value::Bool(true));
    }
}

