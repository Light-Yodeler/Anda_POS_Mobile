use serde::{Deserialize, Serialize};
use serde_json::{Map, Value};
use std::collections::HashMap;

fn default_true() -> bool {
    true
}

fn default_one() -> u64 {
    1
}

fn default_tax_rate() -> f64 {
    10.0
}

fn default_printer_width() -> u32 {
    58
}

fn default_receipt_content_width() -> u32 {
    64
}

fn default_receipt_font_style() -> String {
    "distinct".to_string()
}

fn default_direct_print_mode() -> String {
    "escpos".to_string()
}

fn default_direct_print_columns() -> u32 {
    32
}

fn default_cut_feed_lines() -> u32 {
    3
}

fn default_restaurant_name() -> String {
    "Anda Bungalows & Restaurant".to_string()
}

fn default_printer_transport() -> String {
    "sunmi_builtin".to_string()
}

fn default_language() -> String {
    "id".to_string()
}

fn default_active_view() -> String {
    "pos".to_string()
}

fn default_order_type() -> String {
    "dineIn".to_string()
}

fn default_table() -> String {
    "M3".to_string()
}

fn default_icon() -> String {
    "🍽️".to_string()
}

fn default_table_status() -> String {
    "available".to_string()
}

fn default_tx_status() -> String {
    "closed".to_string()
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct DiscountOption {
    pub id: String,
    pub label: String,
    #[serde(rename = "type")]
    pub discount_type: String,
    pub value: f64,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct ItemDiscount {
    pub id: Option<String>,
    pub label: String,
    #[serde(rename = "type")]
    pub discount_type: String,
    pub value: f64,
    #[serde(default)]
    pub per_unit: Option<bool>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AppSettings {
    #[serde(default = "default_true")]
    pub kitchen_enabled: bool,
    #[serde(default = "default_tax_rate")]
    pub tax_rate: f64,
    #[serde(default)]
    pub discount_options: Vec<DiscountOption>,
    #[serde(default = "default_printer_width")]
    pub printer_width: u32,
    #[serde(default = "default_receipt_content_width")]
    pub receipt_content_width: u32,
    #[serde(default = "default_receipt_font_style")]
    pub receipt_font_style: String,
    #[serde(default = "default_direct_print_mode")]
    pub direct_print_mode: String,
    #[serde(default = "default_direct_print_columns")]
    pub direct_print_columns: u32,
    #[serde(default = "default_true")]
    pub auto_cut: bool,
    #[serde(default = "default_cut_feed_lines")]
    pub cut_feed_lines: u32,
    #[serde(default)]
    pub printer_name: String,
    #[serde(default)]
    pub silent_print: bool,
    #[serde(default = "default_restaurant_name")]
    pub restaurant_name: String,
    #[serde(default)]
    pub brand_logo: String,
    #[serde(default = "default_printer_transport")]
    pub printer_transport: String,
    #[serde(default)]
    pub printer_address: String,
    #[serde(flatten)]
    pub extra: Map<String, Value>,
}

impl Default for AppSettings {
    fn default() -> Self {
        Self {
            kitchen_enabled: true,
            tax_rate: 10.0,
            discount_options: vec![DiscountOption {
                id: "disc-10".to_string(),
                label: "Diskon 10%".to_string(),
                discount_type: "percent".to_string(),
                value: 10.0,
            }],
            printer_width: 58,
            receipt_content_width: 64,
            receipt_font_style: "distinct".to_string(),
            direct_print_mode: "escpos".to_string(),
            direct_print_columns: 32,
            auto_cut: true,
            cut_feed_lines: 3,
            printer_name: String::new(),
            silent_print: false,
            restaurant_name: "Anda Bungalows & Restaurant".to_string(),
            brand_logo: String::new(),
            printer_transport: "sunmi_builtin".to_string(),
            printer_address: String::new(),
            extra: Map::new(),
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UserRecord {
    pub id: i64,
    pub name: String,
    pub role: String,
    pub pin_hash: String,
    #[serde(default = "default_true")]
    pub active: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ActiveUser {
    #[serde(default)]
    pub id: i64,
    pub name: String,
    pub role: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RoleRecord {
    pub id: String,
    pub name_id: String,
    pub name_en: String,
    #[serde(default)]
    pub system: bool,
    #[serde(default)]
    pub permissions: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProductRecord {
    pub id: i64,
    pub name: String,
    #[serde(default)]
    pub en: String,
    pub category: String,
    pub price: f64,
    #[serde(default)]
    pub stock: i64,
    #[serde(default = "default_icon")]
    pub icon: String,
    #[serde(default = "default_true")]
    pub taxable: bool,
    #[serde(default)]
    pub unlimited_stock: bool,
    #[serde(default = "default_true")]
    pub active: bool,
    #[serde(flatten)]
    pub extra: Map<String, Value>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CartItem {
    pub id: i64,
    pub name: String,
    #[serde(default)]
    pub en: String,
    #[serde(default)]
    pub category: String,
    #[serde(default = "default_icon")]
    pub icon: String,
    pub price: f64,
    pub qty: i64,
    #[serde(default = "default_true")]
    pub taxable: bool,
    #[serde(default)]
    pub unlimited_stock: bool,
    #[serde(default)]
    pub miscellaneous: bool,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub item_discount: Option<ItemDiscount>,
    #[serde(flatten)]
    pub extra: Map<String, Value>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SplitBill {
    pub id: String,
    pub person_number: u32,
    pub label: String,
    #[serde(default)]
    pub items: Vec<CartItem>,
    #[serde(default)]
    pub created_at: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct OrderMeta {
    #[serde(default)]
    pub waiter: String,
    #[serde(default)]
    pub created_at: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub discount_id: Option<String>,
    #[serde(default)]
    pub discount_used: f64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TableRecord {
    pub id: String,
    pub seats: u32,
    #[serde(default = "default_table_status")]
    pub status: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct KitchenTicket {
    pub id: String,
    #[serde(default)]
    pub order_id: Option<String>,
    pub table: String,
    #[serde(default)]
    pub items: Vec<String>,
    pub status: String,
    pub time: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct ShiftState {
    #[serde(default)]
    pub open: bool,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub id: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub name: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub cashier_id: Option<i64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub cashier_name: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub opened_at: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub opening_cash: Option<f64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub last_closed_at: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub last_shift_id: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PaymentTotals {
    #[serde(default)]
    pub cash: f64,
    #[serde(default)]
    pub card: f64,
    #[serde(default)]
    pub qris: f64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ShiftRecord {
    pub id: String,
    #[serde(default)]
    pub open: bool,
    pub name: String,
    #[serde(default)]
    pub cashier_id: Option<i64>,
    #[serde(default)]
    pub cashier_name: String,
    #[serde(default)]
    pub opened_at: String,
    #[serde(default)]
    pub opening_cash: f64,
    #[serde(default)]
    pub closed_at: String,
    #[serde(default)]
    pub closing_cash: f64,
    #[serde(default)]
    pub expected_cash: f64,
    #[serde(default)]
    pub difference: f64,
    #[serde(default)]
    pub transaction_count: i64,
    #[serde(default)]
    pub sales: f64,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub payments: Option<PaymentTotals>,
    #[serde(flatten)]
    pub extra: Map<String, Value>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TransactionLineItem {
    pub product_id: i64,
    pub name: String,
    #[serde(default)]
    pub name_en: String,
    #[serde(default)]
    pub category: String,
    pub qty: i64,
    pub price: f64,
    #[serde(default = "default_true")]
    pub taxable: bool,
    #[serde(default)]
    pub miscellaneous: bool,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub item_discount: Option<ItemDiscount>,
    #[serde(default)]
    pub discount_amount: f64,
    pub line_total: f64,
    #[serde(default)]
    pub raw_line_total: Option<f64>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TransactionRecord {
    pub id: String,
    #[serde(default)]
    pub order_id: String,
    #[serde(default = "default_tx_status")]
    pub status: String,
    #[serde(default)]
    pub date: String,
    #[serde(default)]
    pub timestamp: String,
    #[serde(default)]
    pub time: String,
    #[serde(default)]
    pub payment: String,
    #[serde(default)]
    pub payment_code: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub tendered: Option<f64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub change: Option<f64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub card_ref: Option<String>,
    #[serde(default)]
    pub cashier: String,
    #[serde(default)]
    pub cashier_id: i64,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub shift_id: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub shift_name: Option<String>,
    #[serde(default)]
    pub waiter: String,
    #[serde(default)]
    pub table: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub split_person: Option<u32>,
    #[serde(default)]
    pub subtotal: f64,
    #[serde(default)]
    pub item_discounts_total: f64,
    #[serde(default)]
    pub order_discount_amount: f64,
    #[serde(default)]
    pub discount_amount: f64,
    #[serde(default)]
    pub discount_label: String,
    #[serde(default)]
    pub taxable_subtotal: f64,
    #[serde(default = "default_tax_rate")]
    pub tax_rate: f64,
    #[serde(default)]
    pub tax: f64,
    #[serde(default)]
    pub total: f64,
    #[serde(default)]
    pub line_items: Vec<TransactionLineItem>,
    #[serde(default)]
    pub items: Vec<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub void_reason: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub void_at: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub void_by: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub void_by_id: Option<i64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub void_authorized_role: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub void_requested_by: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub void_requested_by_id: Option<i64>,
    #[serde(flatten)]
    pub extra: Map<String, Value>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AppState {
    #[serde(default = "default_language")]
    pub language: String,
    #[serde(default = "default_active_view")]
    pub active_view: String,
    #[serde(default = "default_order_type")]
    pub order_type: String,
    #[serde(default = "default_table")]
    pub table: String,
    #[serde(default)]
    pub carts: HashMap<String, Vec<CartItem>>,
    #[serde(default)]
    pub split_bills: HashMap<String, Vec<SplitBill>>,
    #[serde(default)]
    pub split_person_counters: HashMap<String, u32>,
    #[serde(default)]
    pub order_ids: HashMap<String, String>,
    #[serde(default)]
    pub order_meta: HashMap<String, OrderMeta>,
    #[serde(default = "default_one")]
    pub next_order_number: u64,
    #[serde(default = "default_one")]
    pub next_invoice_number: u64,
    #[serde(default = "default_one")]
    pub next_split_bill_number: u64,
    #[serde(default = "default_one")]
    pub next_shift_number: u64,
    #[serde(default)]
    pub settings: AppSettings,
    #[serde(default)]
    pub categories: Vec<String>,
    #[serde(default)]
    pub users: Vec<UserRecord>,
    #[serde(default)]
    pub roles: Vec<RoleRecord>,
    pub user: ActiveUser,
    #[serde(default)]
    pub shift: ShiftState,
    #[serde(default)]
    pub shift_history: Vec<ShiftRecord>,
    #[serde(default)]
    pub products: Vec<ProductRecord>,
    #[serde(default)]
    pub tables: Vec<TableRecord>,
    #[serde(default)]
    pub tickets: Vec<KitchenTicket>,
    #[serde(default)]
    pub transactions: Vec<TransactionRecord>,
    #[serde(flatten)]
    pub extra: Map<String, Value>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct CartTotals {
    pub subtotal: f64,
    pub item_discounts_total: f64,
    pub order_discount_amount: f64,
    pub discount_amount: f64,
    pub discount_label: String,
    pub taxable_subtotal: f64,
    pub tax_rate: f64,
    pub tax: f64,
    pub total: f64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TransactionQueryOptions {
    #[serde(default = "default_page")]
    pub page: i64,
    #[serde(default = "default_page_size")]
    pub page_size: i64,
    #[serde(default)]
    pub from: String,
    #[serde(default)]
    pub to: String,
    #[serde(default)]
    pub payment: String,
    #[serde(default)]
    pub cashier: String,
    #[serde(default)]
    pub search: String,
    #[serde(default)]
    pub month: String,
}

fn default_page() -> i64 {
    1
}

fn default_page_size() -> i64 {
    25
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TransactionSummary {
    pub count: i64,
    pub void_count: i64,
    pub subtotal: f64,
    pub discount: f64,
    pub tax: f64,
    pub taxable: f64,
    pub non_taxable: f64,
    pub sales: f64,
    pub collected: f64,
    pub cash: f64,
    pub card: f64,
    pub qris: f64,
    #[serde(default)]
    pub min_date: String,
    #[serde(default)]
    pub max_date: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TopItemStat {
    pub name: String,
    pub qty: i64,
    pub total: f64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DailyRevenuePoint {
    pub date: String,
    pub total: f64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TransactionQueryResult {
    pub rows: Vec<TransactionRecord>,
    pub total: i64,
    pub page: i64,
    pub page_size: i64,
    pub total_pages: i64,
    pub summary: TransactionSummary,
    pub top_items: Vec<TopItemStat>,
    pub daily: Vec<DailyRevenuePoint>,
    pub month: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ShiftQueryOptions {
    #[serde(default = "default_page")]
    pub page: i64,
    #[serde(default = "default_page_size")]
    pub page_size: i64,
    #[serde(default)]
    pub search: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ShiftQueryResult {
    pub rows: Vec<ShiftRecord>,
    pub total: i64,
    pub page: i64,
    pub page_size: i64,
    pub total_pages: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MenuBackupPayload {
    pub format: String,
    pub version: u32,
    #[serde(default)]
    pub exported_at: String,
    #[serde(default)]
    pub restaurant_name: String,
    pub categories: Vec<String>,
    pub products: Vec<ProductRecord>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ReceiptRow {
    pub left: String,
    pub right: String,
    #[serde(default)]
    pub section_start: bool,
    #[serde(default)]
    pub emphasis: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct NativeReceipt {
    #[serde(default)]
    pub logo: String,
    pub heading: String,
    #[serde(default)]
    pub meta: Vec<String>,
    pub rows: Vec<ReceiptRow>,
    #[serde(default)]
    pub notes: Vec<String>,
    #[serde(default)]
    pub footer: Vec<String>,
}

