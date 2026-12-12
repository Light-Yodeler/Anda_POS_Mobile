use anda_pos_core::db::PosDatabase;
use anda_pos_core::escpos::{build_escpos_receipt, rgba_to_escpos_raster_receipt};
use anda_pos_core::excel::{create_excel_report_bytes, ExcelExportMeta};
use anda_pos_core::logic::{
    allowed_views, build_native_receipt, calculate_totals, can_access, hash_pin, id_matches_search,
    parse_andamenu_json, reserved_quantity,
};
use anda_pos_core::models::{
    AppSettings, AppState, CartItem, DiscountOption, ItemDiscount, OrderMeta, ShiftQueryOptions,
    TransactionQueryOptions, TransactionRecord,
};
use anda_pos_core::seed::seed_state;
use anda_pos_core::{LiveShiftDashboard, PosEngine};
use serde_json::{json, Value};
use std::fs;
use std::path::PathBuf;
use std::time::{SystemTime, UNIX_EPOCH};

fn temp_dir(name: &str) -> PathBuf {
    let nanos = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap()
        .as_nanos();
    let dir = std::env::temp_dir().join(format!("anda_pos_test_{name}_{nanos}"));
    fs::create_dir_all(&dir).unwrap();
    dir
}

#[test]
fn sha256_pin_hashes_match_electron_seed() {
    assert_eq!(
        hash_pin("1234"),
        "03ac674216f3e15c761ee1a5e255f067953623c8b388b4459e13f978d7c846f4"
    );
    assert_eq!(
        hash_pin("2345"),
        "38083c7ee9121e17401883566a148aa5c2e2d55dc53bc4a94a026517dbff3c6b"
    );
    assert_eq!(
        hash_pin("3456"),
        "ceaa28bba4caba687dc31b1bbe79eca3c70c33f871f1ce8f528cf9ab5cfd76dd"
    );
}

#[test]
fn tax_item_discount_order_discount_and_proportional_split() {
    let mut settings = AppSettings::default();
    settings.tax_rate = 10.0;
    settings.discount_options.push(DiscountOption {
        id: "disc-14k".to_string(),
        label: "Voucher 14K".to_string(),
        discount_type: "fixed".to_string(),
        value: 14_000.0,
    });

    let items = vec![
        CartItem {
            id: 1,
            name: "Nasi Campur".to_string(),
            en: "Mixed Rice".to_string(),
            category: "Makanan".to_string(),
            icon: "🍛".to_string(),
            price: 100_000.0,
            qty: 1,
            taxable: true,
            unlimited_stock: false,
            miscellaneous: false,
            item_discount: Some(ItemDiscount {
                id: Some("item-10".to_string()),
                label: "10%".to_string(),
                discount_type: "percent".to_string(),
                value: 10.0,
                per_unit: Some(false),
            }),
            extra: Default::default(),
        },
        CartItem {
            id: 2,
            name: "Kelapa Muda".to_string(),
            en: "Young Coconut".to_string(),
            category: "Minuman".to_string(),
            icon: "🥥".to_string(),
            price: 50_000.0,
            qty: 1,
            taxable: false,
            unlimited_stock: false,
            miscellaneous: false,
            item_discount: None,
            extra: Default::default(),
        },
    ];

    let order_meta = OrderMeta {
        waiter: String::new(),
        created_at: String::new(),
        discount_id: Some("disc-14k".to_string()),
        discount_used: 0.0,
    };
    let totals = calculate_totals(&items, Some(&order_meta), &settings, "id", &items, None);
    assert_eq!(totals.subtotal, 150_000.0);
    assert_eq!(totals.item_discounts_total, 10_000.0);
    assert_eq!(totals.order_discount_amount, 14_000.0);
    assert_eq!(totals.discount_amount, 24_000.0);
    assert_eq!(totals.taxable_subtotal, 81_000.0);
    assert_eq!(totals.tax, 8_100.0);
    assert_eq!(totals.total, 134_100.0);
}

#[test]
fn id_search_handles_tokens_and_leading_zeros() {
    assert!(id_matches_search("INV-20260410-0042", "42"));
    assert!(id_matches_search("INV-20260410-0042", "0042"));
    assert!(id_matches_search("INV-20260410-0042", "20260410-0042"));
    assert!(id_matches_search("ORD-20260410-0007", "ord-20260410-0007"));
    assert!(!id_matches_search("INV-20260410-0042", "99"));
}

#[test]
fn rbac_permissions_and_custom_role() {
    let mut state = seed_state();
    state.user.role = "owner".to_string();
    assert!(can_access(&mut state, "settings"));
    assert!(allowed_views(&mut state).contains(&"reports".to_string()));

    state.user.role = "cashier".to_string();
    assert!(!can_access(&mut state, "settings"));
    assert!(can_access(&mut state, "pos"));
    assert!(!allowed_views(&mut state).contains(&"menu".to_string()));

    let dir = temp_dir("rbac");
    let db_path = dir.join("anda-pos.db");
    let engine = PosEngine::open(db_path.to_string_lossy().to_string()).unwrap();

    engine.login_with_pin(1, "1234".to_string()).unwrap();
    let state_json = engine
        .save_role(
            Some("supervisor".to_string()),
            "Supervisor".to_string(),
            "Supervisor".to_string(),
            vec![
                "pos".to_string(),
                "tables".to_string(),
                "reports".to_string(),
            ],
        )
        .unwrap();
    let mut updated: AppState = serde_json::from_str(&state_json).unwrap();
    updated.user.role = "supervisor".to_string();
    assert!(can_access(&mut updated, "reports"));
    assert!(!can_access(&mut updated, "settings"));
    assert_eq!(allowed_views(&mut updated).len(), 3);
}

#[test]
fn end_to_end_pos_split_bill_transfer_shift_void_and_excel() {
    let dir = temp_dir("e2e");
    let db_path = dir.join("anda-pos.db");
    let engine = PosEngine::open(db_path.to_string_lossy().to_string()).unwrap();

    assert!(engine.login_with_pin(1, "9999".to_string()).is_err());
    engine.login_with_pin(1, "1234".to_string()).unwrap();

    engine
        .start_shift("Shift Pagi Test".to_string(), 200_000.0)
        .unwrap();

    engine
        .set_order_context("dineIn".to_string(), "M2".to_string())
        .unwrap();
    engine.set_order_waiter("Budi".to_string()).unwrap();

    // Add a limited-stock tracked test item so stock deduction & void restore can be asserted
    let state_with_item: AppState = serde_json::from_str(
        &engine
            .save_product_json(
                json!({
                    "id": 0,
                    "name": "Menu Uji Stok",
                    "en": "Tracked Test Dish",
                    "category": "Indonesian Corner",
                    "price": 68_000.0,
                    "stock": 24,
                    "unlimitedStock": false,
                    "taxable": true,
                    "active": true
                })
                .to_string(),
            )
            .unwrap(),
    )
    .unwrap();
    assert_eq!(state_with_item.categories.len(), 25);
    assert_eq!(state_with_item.products.len(), 119);
    let tracked_id = state_with_item
        .products
        .iter()
        .find(|p| p.name == "Menu Uji Stok")
        .unwrap()
        .id;

    engine.add_product_to_cart(tracked_id).unwrap();
    engine.change_cart_qty(tracked_id, 2).unwrap();
    let state_after_add: AppState = serde_json::from_str(
        &engine
            .add_miscellaneous_item("Es Batu Extra".to_string(), 5_000.0, 2, false)
            .unwrap(),
    )
    .unwrap();
    assert_eq!(reserved_quantity(&state_after_add, tracked_id), 3);

    // Transfer table: M2 -> M5
    let state_after_transfer: AppState = serde_json::from_str(
        &engine
            .transfer_table_order("M2".to_string(), "M5".to_string())
            .unwrap(),
    )
    .unwrap();
    assert_eq!(state_after_transfer.table, "M5");
    assert_eq!(
        state_after_transfer
            .carts
            .get("table:M5")
            .map(|c| c.len())
            .unwrap_or(0),
        2
    );
    assert!(state_after_transfer
        .tables
        .iter()
        .any(|t| t.id == "M5" && t.status == "occupied"));

    // Split bill: move 1x tracked product into custom split bill "Bill Budi"
    let alloc_json = json!([{"id": tracked_id, "qty": 1}]).to_string();
    let split_state: AppState = serde_json::from_str(
        &engine
            .save_split_bill_allocations(None, Some("Bill Budi".to_string()), alloc_json)
            .unwrap(),
    )
    .unwrap();
    let split_bill = split_state
        .split_bills
        .get("table:M5")
        .unwrap()
        .first()
        .unwrap()
        .clone();
    assert_eq!(split_bill.label, "Bill Budi");
    assert_eq!(split_bill.items[0].qty, 1);
    assert_eq!(split_state.carts.get("table:M5").unwrap()[0].qty, 2);

    let unpaid_json = engine
        .build_unpaid_bill_json(Some(split_bill.id.clone()))
        .unwrap();
    let unpaid: TransactionRecord = serde_json::from_str(&unpaid_json).unwrap();
    assert_eq!(unpaid.status, "unpaid");
    assert_eq!(unpaid.table, "M5");

    let paid_split_json = engine
        .complete_payment(
            Some(split_bill.id.clone()),
            "cash".to_string(),
            Some(100_000.0),
            None,
        )
        .unwrap();
    let paid_split_tx: TransactionRecord = serde_json::from_str(&paid_split_json).unwrap();
    assert_eq!(paid_split_tx.status, "closed");
    assert_eq!(paid_split_tx.payment_code, "cash");
    assert_eq!(paid_split_tx.change, Some(25_200.0));

    let main_tx_json = engine
        .complete_payment(None, "qris".to_string(), None, None)
        .unwrap();
    let main_tx: TransactionRecord = serde_json::from_str(&main_tx_json).unwrap();
    assert_eq!(main_tx.payment_code, "qris");

    let state_after_pay: AppState = serde_json::from_str(&engine.get_state_json().unwrap()).unwrap();
    let prod1 = state_after_pay.products.iter().find(|p| p.id == tracked_id).unwrap();
    assert_eq!(prod1.stock, 21);

    let dash: LiveShiftDashboard =
        serde_json::from_str(&engine.get_shift_dashboard_json().unwrap()).unwrap();
    assert_eq!(dash.active_shift_count, 2);
    assert!(dash.active_shift_payments.cash > 0.0);
    assert!(dash.active_shift_payments.qris > 0.0);

    // Cashier PIN blocked from voiding, Owner PIN succeeds and restores stock
    assert!(engine
        .void_transaction(
            paid_split_tx.id.clone(),
            3,
            "3456".to_string(),
            "Salah input".to_string()
        )
        .is_err());
    let voided_tx: TransactionRecord = serde_json::from_str(
        &engine
            .void_transaction(
                paid_split_tx.id.clone(),
                1,
                "1234".to_string(),
                "Salah input".to_string(),
            )
            .unwrap(),
    )
    .unwrap();
    assert_eq!(voided_tx.status, "void");

    let state_after_void: AppState = serde_json::from_str(&engine.get_state_json().unwrap()).unwrap();
    assert_eq!(
        state_after_void
            .products
            .iter()
            .find(|p| p.id == tracked_id)
            .unwrap()
            .stock,
        22
    );

    engine.end_shift(200_000.0).unwrap();
    let shift_res_json = engine
        .query_shifts_json(json!({"page": 1, "pageSize": 10}).to_string())
        .unwrap();
    let shift_val: Value = serde_json::from_str(&shift_res_json).unwrap();
    assert_eq!(shift_val["total"].as_i64().unwrap(), 1);

    // Export Excel 3-sheet .xlsx
    let xlsx_path = dir.join("laporan.xlsx");
    engine
        .export_excel_report(
            xlsx_path.to_string_lossy().to_string(),
            String::new(),
            String::new(),
            String::new(),
            String::new(),
            String::new(),
        )
        .unwrap();
    let xlsx_bytes = fs::read(&xlsx_path).unwrap();
    assert!(xlsx_bytes.starts_with(b"PK"));
    assert!(xlsx_bytes
        .windows(b"xl/worksheets/sheet1.xml".len())
        .any(|w| w == b"xl/worksheets/sheet1.xml"));
    assert!(xlsx_bytes
        .windows(b"xl/worksheets/sheet2.xml".len())
        .any(|w| w == b"xl/worksheets/sheet2.xml"));
    assert!(xlsx_bytes
        .windows(b"xl/worksheets/sheet3.xml".len())
        .any(|w| w == b"xl/worksheets/sheet3.xml"));

    // ESC/POS 58mm and 80mm generation
    let escpos_58 = engine
        .build_escpos_bytes(main_tx_json.clone(), "guest".to_string())
        .unwrap();
    assert!(escpos_58.starts_with(&[0x1B, 0x40]));
    assert!(
        escpos_58.windows(3).any(|w| w == [0x1B, 0x20, 0x00]),
        "58mm ESC/POS must keep 0-dot extra spacing so 32 cols stay within 384 dots"
    );

    let receipt_80 = build_native_receipt(&state_after_void, &main_tx, "restaurant");
    let escpos_80 = build_escpos_receipt(&receipt_80, "distinct", 80, 48, true, 6).unwrap();
    assert!(escpos_80.ends_with(&[0x1D, 0x56, 0x01]));
    let text_80 = String::from_utf8_lossy(&escpos_80);
    assert!(text_80.contains("SALINAN RESTO"));

    let mut black_rgba = vec![255u8; 16 * 8 * 4];
    for px in black_rgba.chunks_exact_mut(4) {
        px[0] = 0;
        px[1] = 0;
        px[2] = 0;
        px[3] = 255;
    }
    let raster = rgba_to_escpos_raster_receipt(&black_rgba, 16, 8, 160, 8, false).unwrap();
    assert!(raster.windows(4).any(|w| w == [0x1D, 0x76, 0x30, 0x00]));

    // Database backup & restore + invalid file rejection
    let backup_db = dir.join("backup.db");
    engine
        .backup_database(backup_db.to_string_lossy().to_string())
        .unwrap();
    let bad_db = dir.join("corrupt.db");
    fs::write(&bad_db, b"not a sqlite database").unwrap();
    assert!(engine
        .restore_database(bad_db.to_string_lossy().to_string(), "1234".to_string())
        .is_err());

    // Owner reset transactions clears transactions & shifts while preserving menu
    let reset_res: Value =
        serde_json::from_str(&engine.reset_transactions("1234".to_string()).unwrap()).unwrap();
    assert_eq!(reset_res["deletedTransactions"].as_i64().unwrap(), 2);
    assert_eq!(reset_res["deletedShifts"].as_i64().unwrap(), 1);

    // Restore from backup brings back the 2 transactions
    engine
        .restore_database(backup_db.to_string_lossy().to_string(), "1234".to_string())
        .unwrap();
    assert_eq!(engine.get_database_counts().unwrap()[0], 2);
}

#[test]
fn andamenu_roundtrip_and_scale_pagination_query() {
    let dir = temp_dir("scale");
    let db_path = dir.join("scale.db");
    let mut db = PosDatabase::open(&db_path).unwrap();
    let state = seed_state();
    db.write_state(&state, true).unwrap();

    let exported_menu = anda_pos_core::logic::export_andamenu_json(&state).unwrap();
    let parsed = parse_andamenu_json(&exported_menu).unwrap();
    assert_eq!(parsed.categories.len(), state.categories.len());
    assert_eq!(parsed.products.len(), state.products.len());

    for i in 1..=2500 {
        let tx = TransactionRecord {
            id: format!("INV-20260410-{i:04}"),
            order_id: format!("ORD-20260410-{i:04}"),
            status: if i % 100 == 0 {
                "void".to_string()
            } else {
                "closed".to_string()
            },
            date: "2026-04-10".to_string(),
            timestamp: format!("2026-04-10T10:{:02}:{:02}Z", (i / 60) % 24, i % 60),
            time: "10:00".to_string(),
            payment: "Tunai".to_string(),
            payment_code: "cash".to_string(),
            tendered: Some(50_000.0),
            change: Some(10_000.0),
            card_ref: None,
            cashier: "Kasir 01".to_string(),
            cashier_id: 3,
            shift_id: Some("SHF-1".to_string()),
            shift_name: Some("Shift Pagi".to_string()),
            waiter: String::new(),
            table: "Takeaway".to_string(),
            split_person: None,
            subtotal: 36_364.0,
            item_discounts_total: 0.0,
            order_discount_amount: 0.0,
            discount_amount: 0.0,
            discount_label: String::new(),
            taxable_subtotal: 36_364.0,
            tax_rate: 10.0,
            tax: 3_636.0,
            total: 40_000.0,
            line_items: vec![],
            items: vec!["Nasi Goreng x1".to_string()],
            void_reason: None,
            void_at: None,
            void_by: None,
            void_by_id: None,
            void_authorized_role: None,
            void_requested_by: None,
            void_requested_by_id: None,
            extra: Default::default(),
        };
        db.upsert_transaction(&tx).unwrap();
    }

    let page_res = db
        .query_transactions(&TransactionQueryOptions {
            page: 2,
            page_size: 50,
            from: "2026-04-01".to_string(),
            to: "2026-04-30".to_string(),
            payment: String::new(),
            cashier: String::new(),
            search: String::new(),
            month: String::new(),
        })
        .unwrap();
    assert_eq!(page_res.total, 2500);
    assert_eq!(page_res.total_pages, 50);
    assert_eq!(page_res.rows.len(), 50);
    assert_eq!(page_res.summary.void_count, 25);
    assert_eq!(page_res.summary.count, 2475);
    assert_eq!(page_res.summary.min_date, "2026-04-10");
    assert_eq!(page_res.summary.max_date, "2026-04-10");

    let empty_res = db
        .query_transactions(&TransactionQueryOptions {
            page: 1,
            page_size: 25,
            from: "2026-05-01".to_string(),
            to: "2026-05-31".to_string(),
            payment: String::new(),
            cashier: String::new(),
            search: String::new(),
            month: String::new(),
        })
        .unwrap();
    assert_eq!(empty_res.summary.min_date, "");
    assert_eq!(empty_res.summary.max_date, "");

    let shift_q = db
        .query_shifts(&ShiftQueryOptions {
            page: 1,
            page_size: 10,
            search: String::new(),
        })
        .unwrap();
    assert_eq!(shift_q.total, 0);

    let xlsx_bytes = create_excel_report_bytes(
        &ExcelExportMeta {
            restaurant_name: &state.settings.restaurant_name,
            language: "id",
            period_from: "2026-04-01",
            period_to: "2026-04-30",
            payment_filter: "Semua",
            cashier_filter: "Semua",
        },
        &page_res.rows,
    )
    .unwrap();
    assert!(xlsx_bytes.starts_with(b"PK"));
}

#[test]
fn category_duplicate_validation_table_transfer_sync_and_compact_feed() {
    let dir = temp_dir("category_table_feed");
    let db_path = dir.join("pos.db");
    let engine = PosEngine::open(db_path.to_str().unwrap().to_string()).unwrap();

    engine.login_with_pin(1, "1234".to_string()).unwrap();

    // 1. Category creation + duplicate validation + rename
    let st_raw = engine.save_category(None, "Minuman Dingin".to_string()).unwrap();
    let st: AppState = serde_json::from_str(&st_raw).unwrap();
    assert!(st.categories.iter().any(|c| c == "Minuman Dingin"));

    let dup_err = engine.save_category(None, "minuman dingin".to_string());
    assert!(dup_err.is_err());

    let renamed_raw = engine
        .save_category(Some("Minuman Dingin".to_string()), "Minuman Segar".to_string())
        .unwrap();
    let renamed: AppState = serde_json::from_str(&renamed_raw).unwrap();
    assert!(renamed.categories.iter().any(|c| c == "Minuman Segar"));
    assert!(!renamed.categories.iter().any(|c| c == "Minuman Dingin"));

    // 2. Open shift, add order on M1, split bill decrements main cart, transfer M1 -> M22
    engine
        .start_shift("Shift Test".to_string(), 100_000.0)
        .unwrap();
    engine
        .set_order_context("dineIn".to_string(), "M1".to_string())
        .unwrap();

    let prod_id = renamed.products[0].id;
    engine.add_product_to_cart(prod_id).unwrap();
    engine.add_product_to_cart(prod_id).unwrap();
    engine.add_product_to_cart(prod_id).unwrap();

    let alloc_json = json!([{ "id": prod_id, "qty": 1 }]).to_string();
    let split_raw = engine
        .save_split_bill_allocations(None, Some("Tamu A".to_string()), alloc_json)
        .unwrap();
    let split_state: AppState = serde_json::from_str(&split_raw).unwrap();
    assert_eq!(split_state.carts.get("table:M1").unwrap()[0].qty, 2);
    assert_eq!(
        split_state.split_bills.get("table:M1").unwrap()[0].items[0].qty,
        1
    );

    let moved_raw = engine
        .transfer_table_order("M1".to_string(), "m22".to_string())
        .unwrap();
    let moved_state: AppState = serde_json::from_str(&moved_raw).unwrap();
    assert_eq!(moved_state.table, "M22");
    assert!(moved_state.carts.get("table:M1").is_none());
    assert_eq!(moved_state.carts.get("table:M22").unwrap()[0].qty, 2);
    assert_eq!(
        moved_state.split_bills.get("table:M22").unwrap()[0].items[0].qty,
        1
    );
    let m1 = moved_state.tables.iter().find(|t| t.id == "M1").unwrap();
    let m22 = moved_state.tables.iter().find(|t| t.id == "M22").unwrap();
    assert_eq!(m1.status, "available");
    assert_eq!(m22.status, "occupied");

    // 3. Compact default feed lines (3) and ESC d 3 in ESC/POS bytes
    assert_eq!(moved_state.settings.cut_feed_lines, 3);
    let test_tx_json = engine.build_test_receipt_json().unwrap();
    let escpos_raw = engine
        .build_escpos_bytes(test_tx_json, "guest".to_string())
        .unwrap();
    assert!(escpos_raw.windows(5).any(|w| w == [0x1b, 0x64, 0x03, 0x1d, 0x56]));
}

#[test]
fn bundled_menu_includes_breakfast_categories_and_items_and_upgrades_cleanly() {
    use anda_pos_core::seed::{apply_bundled_menu_if_needed, BUNDLED_MENU_VERSION};

    let mut state = seed_state();
    assert_eq!(state.categories.len(), 25);
    assert_eq!(state.products.len(), 118);

    let expected_breakfast_categories = [
        "Breakfast - Pancake",
        "Breakfast - Jaffle",
        "Breakfast - Omelet",
        "Breakfast - Fresh Fruit",
        "Breakfast - Coffee & Tea",
    ];
    for cat in expected_breakfast_categories {
        assert!(
            state.categories.contains(&cat.to_string()),
            "missing category {cat}"
        );
    }

    let expected_breakfast_items = [
        ("Breakfast - Pancake", "Banana Pancake", 30_000.0),
        ("Breakfast - Pancake", "Pineapple Pancake", 30_000.0),
        ("Breakfast - Pancake", "Plain Pancake", 25_000.0),
        ("Breakfast - Pancake", "Cheese Pancake", 30_000.0),
        ("Breakfast - Jaffle", "Egg + Cheese Jaffle", 30_000.0),
        ("Breakfast - Jaffle", "Garlic Onion Cheese Jaffle", 30_000.0),
        ("Breakfast - Jaffle", "Banana Jaffle", 25_000.0),
        ("Breakfast - Jaffle", "Pineapple Jaffle", 25_000.0),
        ("Breakfast - Omelet", "Vegetable Omelet", 30_000.0),
        ("Breakfast - Omelet", "Cheese Tomato Omelet", 30_000.0),
        ("Breakfast - Omelet", "Cheese Omelet", 25_000.0),
        ("Breakfast - Omelet", "Plain Omelet", 20_000.0),
        ("Breakfast - Omelet", "Scrambled Eggs", 35_000.0),
        ("Breakfast - Fresh Fruit", "Fresh Fruit Platter", 25_000.0),
        ("Breakfast - Coffee & Tea", "Coffee (Breakfast)", 10_000.0),
        ("Breakfast - Coffee & Tea", "Tea (Breakfast)", 10_000.0),
    ];
    for (cat, name, price) in expected_breakfast_items {
        let item = state
            .products
            .iter()
            .find(|p| p.name == name && p.category == cat)
            .unwrap_or_else(|| panic!("missing breakfast item {cat} / {name}"));
        assert_eq!(item.price, price);
        assert!(item.active);
    }

    // Upgrading from previous menu version keeps non-stale cart items intact.
    state.extra.insert(
        "bundledMenuVersion".to_string(),
        serde_json::Value::String("2026-11-15T05:21:02.518Z".to_string()),
    );
    state.carts.insert(
        "table:M1".to_string(),
        vec![CartItem {
            id: 1,
            name: "Tenderloin Steak".to_string(),
            en: "Tenderloin Steak".to_string(),
            category: "European Corner".to_string(),
            icon: String::new(),
            price: 120_000.0,
            qty: 1,
            taxable: true,
            unlimited_stock: true,
            miscellaneous: false,
            item_discount: None,
            extra: Default::default(),
        }],
    );
    assert!(apply_bundled_menu_if_needed(&mut state));
    assert_eq!(
        state
            .extra
            .get("bundledMenuVersion")
            .and_then(|v| v.as_str()),
        Some(BUNDLED_MENU_VERSION)
    );
    assert_eq!(state.carts.get("table:M1").unwrap().len(), 1);
}

#[test]
fn receipt_respects_english_and_indonesian_languages() {
    use anda_pos_core::models::TransactionLineItem;
    let mut state = seed_state();
    let tx = TransactionRecord {
        id: "INV-20261115-0001".to_string(),
        order_id: "ORD-001".to_string(),
        status: "closed".to_string(),
        date: "2026-11-15".to_string(),
        timestamp: "2026-11-15T08:00:00Z".to_string(),
        time: "08:00".to_string(),
        payment: "Tunai".to_string(),
        payment_code: "cash".to_string(),
        tendered: Some(100_000.0),
        change: Some(45_000.0),
        card_ref: None,
        cashier: "Owner".to_string(),
        cashier_id: 1,
        shift_id: Some("SHF-1".to_string()),
        shift_name: Some("Shift Pagi".to_string()),
        waiter: "Budi".to_string(),
        table: "M1".to_string(),
        split_person: Some(2),
        subtotal: 50_000.0,
        item_discounts_total: 0.0,
        order_discount_amount: 0.0,
        discount_amount: 0.0,
        discount_label: String::new(),
        taxable_subtotal: 50_000.0,
        tax_rate: 10.0,
        tax: 5_000.0,
        total: 55_000.0,
        line_items: vec![TransactionLineItem {
            product_id: 1,
            name: "Nasi Putih".to_string(),
            name_en: "Steam Rice".to_string(),
            category: "Sides".to_string(),
            qty: 1,
            price: 50_000.0,
            taxable: true,
            miscellaneous: false,
            item_discount: None,
            discount_amount: 0.0,
            line_total: 50_000.0,
            raw_line_total: Some(50_000.0),
        }],
        items: vec!["1× Nasi Putih".to_string()],
        void_reason: None,
        void_at: None,
        void_by: None,
        void_by_id: None,
        void_authorized_role: None,
        void_requested_by: None,
        void_requested_by_id: None,
        extra: Default::default(),
    };

    state.language = "en".to_string();
    let en_receipt = build_native_receipt(&state, &tx, "restaurant");
    assert!(en_receipt.meta.contains(&"CLOSED BILL".to_string()));
    assert!(en_receipt.meta.contains(&"RESTAURANT COPY".to_string()));
    assert!(en_receipt.meta.iter().any(|m| m.contains("Person 2")));
    let en_lefts: Vec<&str> = en_receipt.rows.iter().map(|r| r.left.as_str()).collect();
    assert!(en_lefts.contains(&"1x Steam Rice"));
    assert!(en_lefts.contains(&"Taxable amount"));
    assert!(en_lefts.contains(&"Tax (10%)"));
    assert!(en_lefts.contains(&"Cash tendered"));
    assert!(en_lefts.contains(&"Change"));
    assert!(!en_lefts.contains(&"Dasar kena pajak"));
    assert!(!en_lefts.contains(&"Uang tamu"));
    assert!(!en_lefts.contains(&"Kembalian"));
    assert!(en_receipt.footer.contains(&"Cash".to_string()));
    assert!(en_receipt.footer.contains(&"Cashier: Owner".to_string()));
    assert!(en_receipt.footer.contains(&"Thank you".to_string()));

    state.language = "id".to_string();
    let id_receipt = build_native_receipt(&state, &tx, "restaurant");
    assert!(id_receipt.meta.contains(&"LUNAS".to_string()));
    assert!(id_receipt.meta.contains(&"SALINAN RESTO".to_string()));
    assert!(id_receipt.meta.iter().any(|m| m.contains("Orang 2")));
    let id_lefts: Vec<&str> = id_receipt.rows.iter().map(|r| r.left.as_str()).collect();
    assert!(id_lefts.contains(&"1x Nasi Putih"));
    assert!(id_lefts.contains(&"Dasar kena pajak"));
    assert!(id_lefts.contains(&"Pajak (10%)"));
    assert!(id_lefts.contains(&"Uang tamu"));
    assert!(id_lefts.contains(&"Kembalian"));
    assert!(id_receipt.footer.contains(&"Tunai".to_string()));
    assert!(id_receipt.footer.contains(&"Kasir: Owner".to_string()));
    assert!(id_receipt.footer.contains(&"Terima kasih".to_string()));
}

#[test]
fn rbac_blocks_cashier_from_privileged_engine_methods_and_allows_inventory_role() {
    let dir = temp_dir("rbac_engine");
    let db_path = dir.join("pos.db");
    let engine = PosEngine::open(db_path.to_string_lossy().to_string()).unwrap();

    // Default user after open is Cashier (id=3, PIN 3456)
    let tmp_out = dir.join("out.bin").to_string_lossy().to_string();
    assert!(engine
        .query_transactions_json(json!({"page": 1, "pageSize": 25}).to_string())
        .is_err());
    assert!(engine
        .export_excel_report(
            tmp_out.clone(),
            String::new(),
            String::new(),
            String::new(),
            String::new(),
            String::new(),
        )
        .is_err());
    assert!(engine
        .save_category(None, "Kategori Ilegal".to_string())
        .is_err());
    assert!(engine.delete_category("Indonesian Corner".to_string()).is_err());
    assert!(engine
        .save_product_json(
            json!({
                "id": 0,
                "name": "Ilegal",
                "en": "Illegal",
                "category": "Indonesian Corner",
                "price": 10000.0,
                "stock": 5,
                "unlimitedStock": false,
                "taxable": true,
                "active": true
            })
            .to_string()
        )
        .is_err());
    assert!(engine.delete_product(1).is_err());
    assert!(engine.save_table(None, "X9".to_string(), 4).is_err());
    assert!(engine.delete_table("M1".to_string()).is_err());
    assert!(engine
        .save_user(None, "Hacker".to_string(), "owner".to_string(), Some("9999".to_string()), true)
        .is_err());
    assert!(engine.toggle_user_active(1).is_err());
    assert!(engine
        .save_role(Some("hack".to_string()), "Hack".to_string(), "Hack".to_string(), vec!["settings".to_string()])
        .is_err());
    assert!(engine.delete_role("admin".to_string()).is_err());
    assert!(engine.backup_database(tmp_out.clone()).is_err());
    assert!(engine.export_menu_andamenu(tmp_out).is_err());

    let state: AppState = serde_json::from_str(&engine.get_state_json().unwrap()).unwrap();
    assert!(engine
        .save_settings_json(serde_json::to_string(&state.settings).unwrap())
        .is_err());

    // Owner creates an Inventory Clerk user who can save_product_json (stock edit) but not delete_product or save_category
    engine.login_with_pin(1, "1234".to_string()).unwrap();
    engine
        .save_role(
            Some("inv".to_string()),
            "Stok".to_string(),
            "Inventory".to_string(),
            vec!["pos".to_string(), "inventory".to_string()],
        )
        .unwrap();
    let after_user: AppState = serde_json::from_str(
        &engine
            .save_user(None, "Staf Gudang".to_string(), "inv".to_string(), Some("7788".to_string()), true)
            .unwrap(),
    )
    .unwrap();
    let inv_uid = after_user
        .users
        .iter()
        .find(|u| u.name == "Staf Gudang")
        .unwrap()
        .id;

    engine.login_with_pin(inv_uid, "7788".to_string()).unwrap();
    let mut prod = after_user.products[0].clone();
    prod.stock += 1;
    assert!(engine
        .save_product_json(serde_json::to_string(&prod).unwrap())
        .is_ok());
    assert!(engine.delete_product(prod.id).is_err());
    assert!(engine.save_category(None, "Baru".to_string()).is_err());
}

#[test]
fn sql_search_matches_hyphenated_ids_and_non_finite_cash_fails_without_mutation() {
    let dir = temp_dir("search_and_nan");
    let db_path = dir.join("pos.db");
    let engine = PosEngine::open(db_path.to_string_lossy().to_string()).unwrap();
    engine.login_with_pin(1, "1234".to_string()).unwrap();
    engine.start_shift("Shift Cari".to_string(), 100_000.0).unwrap();

    let state: AppState = serde_json::from_str(&engine.get_state_json().unwrap()).unwrap();
    let prod_id = state.products[0].id;
    engine.add_product_to_cart(prod_id).unwrap();

    // Non-finite cash tender (NaN / Inf) must be rejected without clearing the cart
    assert!(engine
        .complete_payment(None, "cash".to_string(), Some(f64::NAN), None)
        .is_err());
    assert!(engine
        .complete_payment(None, "cash".to_string(), Some(f64::INFINITY), None)
        .is_err());
    let still_in_cart: AppState = serde_json::from_str(&engine.get_state_json().unwrap()).unwrap();
    assert!(!still_in_cart.carts.is_empty());

    // Complete valid cash payment and close shift
    let tx: TransactionRecord = serde_json::from_str(
        &engine
            .complete_payment(None, "cash".to_string(), Some(500_000.0), None)
            .unwrap(),
    )
    .unwrap();
    let closed_state: AppState =
        serde_json::from_str(&engine.end_shift(100_000.0).unwrap()).unwrap();
    let shift_id = closed_state.shift_history[0].id.clone();

    // Full hyphenated transaction ID search & lowercase hyphenated search both find the row
    let by_full_id: Value = serde_json::from_str(
        &engine
            .query_transactions_json(
                json!({"page": 1, "pageSize": 25, "search": tx.id.clone()}).to_string(),
            )
            .unwrap(),
    )
    .unwrap();
    assert_eq!(by_full_id["total"].as_i64().unwrap(), 1);

    let by_lower_id: Value = serde_json::from_str(
        &engine
            .query_transactions_json(
                json!({"page": 1, "pageSize": 25, "search": tx.id.to_lowercase()}).to_string(),
            )
            .unwrap(),
    )
    .unwrap();
    assert_eq!(by_lower_id["total"].as_i64().unwrap(), 1);

    // Full hyphenated shift ID search finds the closed shift
    let by_shift_id: Value = serde_json::from_str(
        &engine
            .query_shifts_json(
                json!({"page": 1, "pageSize": 25, "search": shift_id}).to_string(),
            )
            .unwrap(),
    )
    .unwrap();
    assert_eq!(by_shift_id["total"].as_i64().unwrap(), 1);
}

#[test]
fn medium_fixes_id_uniqueness_f64_guards_split_return_and_escpos_width() {
    use anda_pos_core::escpos::format_receipt_row;
    use std::collections::HashSet;

    // 1. parse_andamenu_json fallback IDs must not collide with positive IDs
    let menu_json = json!({
        "format": "anda-pos-menu",
        "version": 1,
        "exportedAt": "2026-11-16T00:00:00Z",
        "restaurantName": "Test",
        "categories": ["Makanan"],
        "products": [
            {"id": 0, "name": "Item A", "en": "Item A", "category": "Makanan", "price": 10000.0, "stock": 5, "taxable": true, "active": true},
            {"id": 1, "name": "Item B", "en": "Item B", "category": "Makanan", "price": 12000.0, "stock": 5, "taxable": true, "active": true},
            {"id": -5, "name": "Item C", "en": "Item C", "category": "Makanan", "price": 15000.0, "stock": 5, "taxable": true, "active": true}
        ]
    })
    .to_string();
    let parsed_menu = parse_andamenu_json(&menu_json).unwrap();
    let unique_ids: HashSet<i64> = parsed_menu.products.iter().map(|p| p.id).collect();
    assert_eq!(unique_ids.len(), 3);

    // 2. ESC/POS format_receipt_row must stay within column budget even on narrow layout
    for cols in [16usize, 20, 32] {
        for line in format_receipt_row("Menu Spesial Panjang Sekali", "Rp 12.345.678", cols) {
            assert!(
                line.len() <= cols,
                "line '{line}' ({}) exceeded columns {cols}",
                line.len()
            );
        }
    }

    // 3. Finite f64 validation, unique misc/role IDs, product sync to split_bills, and split return flows
    let dir = temp_dir("medium_engine");
    let db_path = dir.join("pos.db");
    let engine = PosEngine::open(db_path.to_string_lossy().to_string()).unwrap();
    engine.login_with_pin(1, "1234".to_string()).unwrap();

    assert!(engine.start_shift("Bad Shift".to_string(), f64::NAN).is_err());
    engine.start_shift("Valid Shift".to_string(), 100_000.0).unwrap();

    assert!(engine
        .add_miscellaneous_item("NaN Item".to_string(), f64::INFINITY, 1, false)
        .is_err());
    assert!(engine.end_shift(f64::NAN).is_err());

    engine
        .add_miscellaneous_item("Misc 1".to_string(), 5_000.0, 1, true)
        .unwrap();
    let after_misc2: AppState = serde_json::from_str(
        &engine
            .add_miscellaneous_item("Misc 2".to_string(), 6_000.0, 1, true)
            .unwrap(),
    )
    .unwrap();
    let active_key = anda_pos_core::logic::cart_key(&after_misc2.order_type, &after_misc2.table);
    let misc_ids: HashSet<i64> = after_misc2.carts[&active_key].iter().map(|i| i.id).collect();
    assert_eq!(misc_ids.len(), 2);

    // Consecutive custom roles within the same millisecond get distinct IDs
    let r1: AppState = serde_json::from_str(
        &engine
            .save_role(None, "Supervisor 1".to_string(), "Supervisor 1".to_string(), vec!["pos".to_string()])
            .unwrap(),
    )
    .unwrap();
    let r2: AppState = serde_json::from_str(
        &engine
            .save_role(None, "Supervisor 2".to_string(), "Supervisor 2".to_string(), vec!["pos".to_string()])
            .unwrap(),
    )
    .unwrap();
    assert_eq!(r2.roles.len(), r1.roles.len() + 1);

    // Non-finite product price & tax rate fail
    let mut bad_prod = r2.products[0].clone();
    bad_prod.price = f64::NAN;
    assert!(engine
        .save_product_json(serde_json::to_string(&bad_prod).unwrap())
        .is_err());
    let mut bad_settings = r2.settings.clone();
    bad_settings.tax_rate = f64::INFINITY;
    assert!(engine
        .save_settings_json(serde_json::to_string(&bad_settings).unwrap())
        .is_err());

    // Product edit propagates to split_bills, and return_bill_item / return_whole_bill restore items
    let mut prod = r2.products[0].clone();
    engine.add_product_to_cart(prod.id).unwrap();
    engine.add_product_to_cart(prod.id).unwrap();
    let alloc = json!([{"id": prod.id, "qty": 2}]).to_string();
    let with_split: AppState = serde_json::from_str(
        &engine
            .save_split_bill_allocations(None, Some("Meja Split".to_string()), alloc)
            .unwrap(),
    )
    .unwrap();
    let bill_id = with_split.split_bills[&active_key][0].id.clone();

    prod.price = 99_000.0;
    let updated_split: AppState = serde_json::from_str(
        &engine
            .save_product_json(serde_json::to_string(&prod).unwrap())
            .unwrap(),
    )
    .unwrap();
    assert_eq!(updated_split.split_bills[&active_key][0].items[0].price, 99_000.0);

    // Return single item decrements split bill (qty 2 -> 1), then return whole bill clears split bill
    let after_ret_one: AppState = serde_json::from_str(
        &engine.return_split_bill_item(bill_id.clone(), prod.id).unwrap(),
    )
    .unwrap();
    assert_eq!(after_ret_one.split_bills[&active_key][0].items[0].qty, 1);

    let after_ret_all: AppState = serde_json::from_str(
        &engine.return_split_bill_whole(bill_id).unwrap(),
    )
    .unwrap();
    assert!(after_ret_all
        .split_bills
        .get(&active_key)
        .map(|b| b.is_empty())
        .unwrap_or(true));
    assert_eq!(
        after_ret_all.carts[&active_key]
            .iter()
            .find(|i| i.id == prod.id)
            .unwrap()
            .qty,
        2
    );
}
