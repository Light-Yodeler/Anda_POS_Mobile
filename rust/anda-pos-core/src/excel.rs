use crate::logic::{calculate_item_discount, PosError};
use crate::models::TransactionRecord;
use chrono::Local;
use rust_xlsxwriter::{Color, Format, FormatAlign, FormatBorder, Workbook};
use std::collections::HashMap;
use std::path::Path;

pub struct ExcelExportMeta<'a> {
    pub restaurant_name: &'a str,
    pub language: &'a str,
    pub period_from: &'a str,
    pub period_to: &'a str,
    pub payment_filter: &'a str,
    pub cashier_filter: &'a str,
}

fn payment_matches(tx: &TransactionRecord, code: &str) -> bool {
    tx.payment_code == code
        || (code == "cash" && tx.payment == "Tunai")
        || (code == "card" && tx.payment == "Kartu")
        || (code == "qris" && tx.payment == "QRIS")
}

struct ItemAgg {
    name: String,
    name_en: String,
    category: String,
    qty: i64,
    total: f64,
}

pub fn create_excel_report_bytes(
    meta: &ExcelExportMeta<'_>,
    transactions: &[TransactionRecord],
) -> Result<Vec<u8>, PosError> {
    let english = meta.language == "en";
    let restaurant = if meta.restaurant_name.trim().is_empty() {
        "Anda POS"
    } else {
        meta.restaurant_name
    };

    let valid: Vec<&TransactionRecord> = transactions.iter().filter(|t| t.status != "void").collect();

    let gross_sales: f64 = valid.iter().map(|t| t.subtotal).sum();
    let total_discounts: f64 = valid.iter().map(|t| t.discount_amount).sum();
    let net_sales = gross_sales - total_discounts;
    let taxable_sales: f64 = valid.iter().map(|t| t.taxable_subtotal).sum();
    let tax_exempt_sales = (net_sales - taxable_sales).max(0.0);
    let total_tax: f64 = valid.iter().map(|t| t.tax).sum();
    let total_collected: f64 = valid.iter().map(|t| t.total).sum();
    let paid_count = valid.len() as i64;
    let void_count = (transactions.len() - valid.len()) as i64;

    let cash_total: f64 = valid
        .iter()
        .filter(|t| payment_matches(t, "cash"))
        .map(|t| t.total)
        .sum();
    let card_total: f64 = valid
        .iter()
        .filter(|t| payment_matches(t, "card"))
        .map(|t| t.total)
        .sum();
    let qris_total: f64 = valid
        .iter()
        .filter(|t| payment_matches(t, "qris"))
        .map(|t| t.total)
        .sum();

    let mut item_map: HashMap<String, ItemAgg> = HashMap::new();
    for trx in &valid {
        for item in &trx.line_items {
            let key = if item.name.is_empty() {
                "Item".to_string()
            } else {
                item.name.clone()
            };
            let agg = item_map.entry(key).or_insert_with(|| ItemAgg {
                name: item.name.clone(),
                name_en: if item.name_en.is_empty() {
                    item.name.clone()
                } else {
                    item.name_en.clone()
                },
                category: if item.category.is_empty() {
                    "General".to_string()
                } else {
                    item.category.clone()
                },
                qty: 0,
                total: 0.0,
            });
            agg.qty += item.qty;
            let line_total = if item.line_total > 0.0 {
                item.line_total
            } else {
                (item.price * item.qty as f64 - calculate_item_discount_from_li(item)).max(0.0)
            };
            agg.total += line_total;
        }
    }
    let mut top_items: Vec<ItemAgg> = item_map.into_values().collect();
    top_items.sort_by(|a, b| b.qty.cmp(&a.qty).then_with(|| a.name.cmp(&b.name)));

    let mut workbook = Workbook::new();

    let fmt_title = Format::new()
        .set_font_name("Segoe UI")
        .set_font_size(15)
        .set_bold()
        .set_font_color(Color::RGB(0x0F172A));
    let fmt_subtitle = Format::new()
        .set_font_name("Segoe UI")
        .set_font_size(10)
        .set_italic()
        .set_font_color(Color::RGB(0x64748B));
    let fmt_section = Format::new()
        .set_font_name("Segoe UI")
        .set_font_size(11)
        .set_bold()
        .set_font_color(Color::RGB(0x1E293B))
        .set_background_color(Color::RGB(0xE2E8F0))
        .set_border(FormatBorder::Thin)
        .set_border_color(Color::RGB(0xCBD5E1));
    let fmt_header = Format::new()
        .set_font_name("Segoe UI")
        .set_font_size(10)
        .set_bold()
        .set_font_color(Color::White)
        .set_background_color(Color::RGB(0x1B3A4B))
        .set_align(FormatAlign::Center)
        .set_align(FormatAlign::VerticalCenter)
        .set_border(FormatBorder::Thin)
        .set_border_color(Color::RGB(0xCBD5E1));

    let border_color = Color::RGB(0xE2E8F0);
    let fmt_default = Format::new()
        .set_font_name("Segoe UI")
        .set_font_size(10)
        .set_font_color(Color::RGB(0x1E293B))
        .set_border(FormatBorder::Thin)
        .set_border_color(border_color);
    let fmt_bold_row = Format::new()
        .set_font_name("Segoe UI")
        .set_font_size(10)
        .set_bold()
        .set_font_color(Color::RGB(0x1E293B))
        .set_background_color(Color::RGB(0xF8FAFC))
        .set_border(FormatBorder::Thin)
        .set_border_color(border_color);
    let currency_num_fmt = "\"Rp\"#,##0;[Red](\"-Rp\"#,##0);\"Rp0\"";
    let fmt_currency = Format::new()
        .set_font_name("Segoe UI")
        .set_font_size(10)
        .set_font_color(Color::RGB(0x1E293B))
        .set_num_format(currency_num_fmt)
        .set_border(FormatBorder::Thin)
        .set_border_color(border_color);
    let fmt_currency_bold = Format::new()
        .set_font_name("Segoe UI")
        .set_font_size(10)
        .set_bold()
        .set_font_color(Color::RGB(0x1E293B))
        .set_background_color(Color::RGB(0xF8FAFC))
        .set_num_format(currency_num_fmt)
        .set_border(FormatBorder::Thin)
        .set_border_color(border_color);
    let fmt_number = Format::new()
        .set_font_name("Segoe UI")
        .set_font_size(10)
        .set_font_color(Color::RGB(0x1E293B))
        .set_num_format("#,##0")
        .set_border(FormatBorder::Thin)
        .set_border_color(border_color);
    let fmt_decimal = Format::new()
        .set_font_name("Segoe UI")
        .set_font_size(10)
        .set_font_color(Color::RGB(0x1E293B))
        .set_num_format("0.00")
        .set_border(FormatBorder::Thin)
        .set_border_color(border_color);

    let fmt_void = Format::new()
        .set_font_name("Segoe UI")
        .set_font_size(10)
        .set_font_color(Color::RGB(0xDC2626))
        .set_background_color(Color::RGB(0xFEF2F2))
        .set_border(FormatBorder::Thin)
        .set_border_color(border_color);
    let fmt_void_currency = Format::new()
        .set_font_name("Segoe UI")
        .set_font_size(10)
        .set_font_color(Color::RGB(0xDC2626))
        .set_background_color(Color::RGB(0xFEF2F2))
        .set_num_format(currency_num_fmt)
        .set_border(FormatBorder::Thin)
        .set_border_color(border_color);
    let fmt_void_decimal = Format::new()
        .set_font_name("Segoe UI")
        .set_font_size(10)
        .set_font_color(Color::RGB(0xDC2626))
        .set_background_color(Color::RGB(0xFEF2F2))
        .set_num_format("0.00")
        .set_border(FormatBorder::Thin)
        .set_border_color(border_color);
    let fmt_void_number = Format::new()
        .set_font_name("Segoe UI")
        .set_font_size(10)
        .set_font_color(Color::RGB(0xDC2626))
        .set_background_color(Color::RGB(0xFEF2F2))
        .set_num_format("#,##0")
        .set_border(FormatBorder::Thin)
        .set_border_color(border_color);

    // Sheet 1: Executive Summary
    let sheet_summary = workbook.add_worksheet();
    sheet_summary
        .set_name(if english {
            "Executive Summary"
        } else {
            "Ringkasan Eksekutif"
        })
        .map_err(|e| PosError::Io(e.to_string()))?;
    sheet_summary.set_column_width(0, 32).map_err(xlsx_err)?;
    sheet_summary.set_column_width(1, 22).map_err(xlsx_err)?;
    sheet_summary.set_column_width(2, 38).map_err(xlsx_err)?;
    sheet_summary.set_column_width(3, 20).map_err(xlsx_err)?;

    let title_text = format!(
        "{} - {}",
        restaurant.to_uppercase(),
        if english {
            "FINANCIAL & AUDIT REPORT"
        } else {
            "LAPORAN KEUANGAN & OPERASIONAL"
        }
    );
    sheet_summary
        .write_string_with_format(0, 0, &title_text, &fmt_title)
        .map_err(|e| PosError::Io(e.to_string()))?;

    let from_label = if meta.period_from.is_empty() {
        "Awal"
    } else {
        meta.period_from
    };
    let to_label = if meta.period_to.is_empty() {
        "Sekarang"
    } else {
        meta.period_to
    };
    let exported_str = Local::now().format("%d/%m/%Y %H:%M:%S").to_string();
    let sub_text = format!(
        "{}: {} s/d {} | {}: {} | {}: {} | {}: {}",
        if english { "Period" } else { "Periode" },
        from_label,
        to_label,
        if english {
            "Export Date"
        } else {
            "Dicetak pada"
        },
        exported_str,
        if english { "Payment" } else { "Pembayaran" },
        meta.payment_filter,
        if english { "Cashier" } else { "Kasir" },
        meta.cashier_filter
    );
    sheet_summary
        .write_string_with_format(1, 0, &sub_text, &fmt_subtitle)
        .map_err(|e| PosError::Io(e.to_string()))?;

    let mut r = 3u32;
    let sec1_headers = [
        if english {
            "1. ACCOUNTING & TAX FLOW"
        } else {
            "1. ALUR NILAI PENJUALAN & PAJAK"
        },
        if english { "AMOUNT" } else { "JUMLAH" },
        if english {
            "DESCRIPTION"
        } else {
            "KETERANGAN"
        },
    ];
    for (c, h) in sec1_headers.iter().enumerate() {
        sheet_summary
            .write_string_with_format(r, c as u16, *h, &fmt_section)
            .map_err(xlsx_err)?;
    }
    r += 1;

    let kpis: Vec<(&str, f64, &str, bool, bool)> = vec![
        (
            if english { "Gross Sales" } else { "Penjualan Kotor" },
            gross_sales,
            if english {
                "Before discounts, excluding tax"
            } else {
                "Sebelum diskon, tanpa pajak"
            },
            false,
            false,
        ),
        (
            if english { "Total Discounts" } else { "Total Diskon" },
            total_discounts,
            if english {
                "Order & item level discounts"
            } else {
                "Diskon nota dan diskon per item"
            },
            false,
            false,
        ),
        (
            if english { "Net Sales" } else { "Penjualan Bersih" },
            net_sales,
            if english {
                "Gross sales minus discounts"
            } else {
                "Penjualan kotor dikurangi total diskon"
            },
            true,
            false,
        ),
        (
            if english {
                "Taxable Sales Base (DPP)"
            } else {
                "Dasar Pengenaan Pajak (DPP)"
            },
            taxable_sales,
            if english {
                "Taxable portion of net sales"
            } else {
                "Bagian penjualan bersih yang dikenakan pajak"
            },
            false,
            false,
        ),
        (
            if english {
                "Tax-Exempt Sales"
            } else {
                "Penjualan Bebas Pajak"
            },
            tax_exempt_sales,
            if english {
                "Non-taxable portion of net sales"
            } else {
                "Bagian penjualan bersih bebas pajak"
            },
            false,
            false,
        ),
        (
            if english { "Tax Collected" } else { "Pajak Terkumpul" },
            total_tax,
            if english {
                "PB1 / Restaurant Tax collected"
            } else {
                "Pajak restoran yang dipungut"
            },
            false,
            false,
        ),
        (
            if english { "Total Collected" } else { "Total Pembayaran" },
            total_collected,
            if english {
                "Net sales plus tax"
            } else {
                "Penjualan bersih ditambah pajak"
            },
            true,
            false,
        ),
        (
            if english {
                "Paid Transactions"
            } else {
                "Transaksi Lunas"
            },
            paid_count as f64,
            if english {
                "Successful closed bills"
            } else {
                "Jumlah transaksi selesai"
            },
            false,
            true,
        ),
        (
            if english {
                "Void Transactions"
            } else {
                "Transaksi Void"
            },
            void_count as f64,
            if english {
                "Cancelled / voided transactions"
            } else {
                "Jumlah transaksi dibatalkan"
            },
            false,
            true,
        ),
    ];

    for (label, val, desc, is_grand, is_count) in kpis {
        let row_fmt = if is_grand { &fmt_bold_row } else { &fmt_default };
        let val_fmt = if is_count {
            &fmt_number
        } else if is_grand {
            &fmt_currency_bold
        } else {
            &fmt_currency
        };
        sheet_summary.write_string_with_format(r, 0, label, row_fmt).map_err(xlsx_err)?;
        sheet_summary.write_number_with_format(r, 1, val, val_fmt).map_err(xlsx_err)?;
        sheet_summary.write_string_with_format(r, 2, desc, row_fmt).map_err(xlsx_err)?;
        r += 1;
    }

    r += 1;
    let sec2_headers = [
        if english {
            "2. PAYMENT METHODS"
        } else {
            "2. PENERIMAAN METODE PEMBAYARAN"
        },
        if english {
            "TOTAL RECEIVED"
        } else {
            "TOTAL DITERIMA"
        },
        if english { "SHARE" } else { "PORSI" },
    ];
    for (c, h) in sec2_headers.iter().enumerate() {
        sheet_summary
            .write_string_with_format(r, c as u16, *h, &fmt_section)
            .map_err(xlsx_err)?;
    }
    r += 1;

    let methods = [
        (if english { "Cash" } else { "Tunai" }, cash_total),
        (
            if english {
                "Card (Debit / Credit)"
            } else {
                "Kartu (Debit / Kredit)"
            },
            card_total,
        ),
        ("QRIS", qris_total),
    ];
    for (name, amount) in methods {
        let share = if total_collected > 0.0 {
            format!("{:.1}%", amount / total_collected * 100.0)
        } else {
            "0%".to_string()
        };
        sheet_summary.write_string_with_format(r, 0, name, &fmt_default).map_err(xlsx_err)?;
        sheet_summary
            .write_number_with_format(r, 1, amount, &fmt_currency)
            .map_err(xlsx_err)?;
        sheet_summary
            .write_string_with_format(r, 2, &share, &fmt_default)
            .map_err(xlsx_err)?;
        r += 1;
    }

    r += 1;
    let sec3_headers = [
        if english {
            "3. TOP 10 BEST SELLERS"
        } else {
            "3. 10 MENU TERLARIS"
        },
        if english { "CATEGORY" } else { "KATEGORI" },
        if english { "QTY SOLD" } else { "PORSI TERJUAL" },
        if english { "TOTAL REVENUE" } else { "TOTAL OMZET" },
    ];
    for (c, h) in sec3_headers.iter().enumerate() {
        sheet_summary
            .write_string_with_format(r, c as u16, *h, &fmt_section)
            .map_err(xlsx_err)?;
    }
    r += 1;

    if top_items.is_empty() {
        sheet_summary
            .write_string_with_format(
                r,
                0,
                if english {
                    "No item data"
                } else {
                    "Belum ada data item"
                },
                &fmt_default,
            )
            .map_err(xlsx_err)?;
        sheet_summary.write_string_with_format(r, 1, "-", &fmt_default).map_err(xlsx_err)?;
        sheet_summary.write_number_with_format(r, 2, 0.0, &fmt_number).map_err(xlsx_err)?;
        sheet_summary
            .write_number_with_format(r, 3, 0.0, &fmt_currency)
            .map_err(xlsx_err)?;
    } else {
        for (idx, item) in top_items.iter().take(10).enumerate() {
            let label = format!(
                "{}. {}",
                idx + 1,
                if english { &item.name_en } else { &item.name }
            );
            sheet_summary
                .write_string_with_format(r, 0, &label, &fmt_default)
                .map_err(xlsx_err)?;
            sheet_summary
                .write_string_with_format(r, 1, &item.category, &fmt_default)
                .map_err(xlsx_err)?;
            sheet_summary
                .write_number_with_format(r, 2, item.qty as f64, &fmt_number)
                .map_err(xlsx_err)?;
            sheet_summary
                .write_number_with_format(r, 3, item.total, &fmt_currency)
                .map_err(xlsx_err)?;
            r += 1;
        }
    }

    // Sheet 2: Transactions Ledger
    let sheet_ledger = workbook.add_worksheet();
    sheet_ledger
        .set_name(if english {
            "Transactions Ledger"
        } else {
            "Buku Besar Transaksi"
        })
        .map_err(|e| PosError::Io(e.to_string()))?;

    let ledger_headers: [&str; 25] = if english {
        [
            "Status",
            "Void Reason",
            "Void Authorized By",
            "Void Requested By",
            "Date",
            "Time",
            "Invoice ID",
            "Order ID",
            "Table",
            "Waiter",
            "Cashier",
            "Shift ID",
            "Shift Name",
            "Payment Method",
            "Amount Tendered",
            "Change Given",
            "Gross Sales",
            "Discounts",
            "Net Sales",
            "Taxable Sales Base",
            "Tax-Exempt Sales",
            "Tax Rate (%)",
            "Tax Collected",
            "Total Collected",
            "Items Summary",
        ]
    } else {
        [
            "Status",
            "Alasan Void",
            "Otorisasi Void",
            "Permintaan Void",
            "Tanggal",
            "Waktu",
            "No Invoice",
            "No Order",
            "Meja",
            "Waiter",
            "Kasir",
            "Shift ID",
            "Nama Shift",
            "Metode Pembayaran",
            "Uang Tamu",
            "Kembalian",
            "Penjualan Kotor",
            "Diskon",
            "Penjualan Bersih",
            "Dasar Kena Pajak",
            "Penjualan Bebas Pajak",
            "Tarif Pajak (%)",
            "Pajak",
            "Total Pembayaran",
            "Ringkasan Item",
        ]
    };

    let ledger_widths = [
        12, 22, 18, 18, 13, 10, 20, 20, 12, 15, 15, 18, 14, 15, 16, 16, 16, 14, 16, 17, 17, 13, 15,
        18, 40,
    ];
    for (c, (h, w)) in ledger_headers.iter().zip(ledger_widths.iter()).enumerate() {
        sheet_ledger.set_column_width(c as u16, *w).map_err(xlsx_err)?;
        sheet_ledger
            .write_string_with_format(0, c as u16, *h, &fmt_header)
            .map_err(xlsx_err)?;
    }

    for (idx, trx) in transactions.iter().rev().enumerate() {
        let row_idx = (idx + 1) as u32;
        let is_v = trx.status == "void";
        let cell_fmt = if is_v { &fmt_void } else { &fmt_default };
        let cur_fmt = if is_v {
            &fmt_void_currency
        } else {
            &fmt_currency
        };
        let dec_fmt = if is_v {
            &fmt_void_decimal
        } else {
            &fmt_decimal
        };

        let gross = trx.subtotal;
        let disc = trx.discount_amount;
        let net = gross - disc;
        let taxable = trx.taxable_subtotal;
        let non_tax = (net - taxable).max(0.0);
        let summary_str = if !trx.line_items.is_empty() {
            trx.line_items
                .iter()
                .map(|i| {
                    if i.discount_amount > 0.0 {
                        format!("{}x {} (-{:.0})", i.qty, i.name, i.discount_amount)
                    } else {
                        format!("{}x {}", i.qty, i.name)
                    }
                })
                .collect::<Vec<_>>()
                .join("; ")
        } else {
            trx.items.join("; ")
        };

        sheet_ledger
            .write_string_with_format(row_idx, 0, if is_v { "VOID" } else { "CLOSED" }, cell_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_string_with_format(row_idx, 1, trx.void_reason.as_deref().unwrap_or(""), cell_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_string_with_format(row_idx, 2, trx.void_by.as_deref().unwrap_or(""), cell_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_string_with_format(
                row_idx,
                3,
                trx.void_requested_by.as_deref().unwrap_or(""),
                cell_fmt,
            )
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_string_with_format(row_idx, 4, &trx.date, cell_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_string_with_format(row_idx, 5, &trx.time, cell_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_string_with_format(row_idx, 6, &trx.id, cell_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_string_with_format(row_idx, 7, &trx.order_id, cell_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_string_with_format(row_idx, 8, &trx.table, cell_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_string_with_format(row_idx, 9, &trx.waiter, cell_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_string_with_format(row_idx, 10, &trx.cashier, cell_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_string_with_format(row_idx, 11, trx.shift_id.as_deref().unwrap_or(""), cell_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_string_with_format(
                row_idx,
                12,
                trx.shift_name
                    .as_deref()
                    .or(trx.shift_id.as_deref())
                    .unwrap_or(""),
                cell_fmt,
            )
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_string_with_format(row_idx, 13, &trx.payment, cell_fmt)
            .map_err(xlsx_err)?;

        if let Some(t_val) = trx.tendered {
            sheet_ledger
                .write_number_with_format(row_idx, 14, t_val, cur_fmt)
                .map_err(xlsx_err)?;
        } else {
            sheet_ledger
                .write_string_with_format(row_idx, 14, "", cell_fmt)
                .map_err(xlsx_err)?;
        }
        if let Some(c_val) = trx.change {
            sheet_ledger
                .write_number_with_format(row_idx, 15, c_val, cur_fmt)
                .map_err(xlsx_err)?;
        } else {
            sheet_ledger
                .write_string_with_format(row_idx, 15, "", cell_fmt)
                .map_err(xlsx_err)?;
        }

        sheet_ledger
            .write_number_with_format(row_idx, 16, gross, cur_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_number_with_format(row_idx, 17, disc, cur_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_number_with_format(row_idx, 18, net, cur_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_number_with_format(row_idx, 19, taxable, cur_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_number_with_format(row_idx, 20, non_tax, cur_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_number_with_format(row_idx, 21, trx.tax_rate, dec_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_number_with_format(row_idx, 22, trx.tax, cur_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_number_with_format(row_idx, 23, trx.total, cur_fmt)
            .map_err(xlsx_err)?;
        sheet_ledger
            .write_string_with_format(row_idx, 24, &summary_str, cell_fmt)
            .map_err(xlsx_err)?;
    }

    // Sheet 3: Itemized Breakdown
    let sheet_items = workbook.add_worksheet();
    sheet_items
        .set_name(if english {
            "Itemized Breakdown"
        } else {
            "Rincian Item Terjual"
        })
        .map_err(|e| PosError::Io(e.to_string()))?;

    let item_headers: [&str; 14] = if english {
        [
            "Status",
            "Date",
            "Time",
            "Invoice ID",
            "Table",
            "Waiter",
            "Cashier",
            "Menu Category",
            "Menu Item Name",
            "Quantity",
            "Unit Price",
            "Item Discount",
            "Line Total (Net)",
            "Tax Status",
        ]
    } else {
        [
            "Status",
            "Tanggal",
            "Waktu",
            "No Invoice",
            "Meja",
            "Waiter",
            "Kasir",
            "Kategori Menu",
            "Nama Menu",
            "Jumlah",
            "Harga Satuan",
            "Diskon Item",
            "Total Bersih",
            "Status Pajak",
        ]
    };

    let item_widths = [12, 13, 10, 20, 12, 15, 15, 18, 28, 10, 16, 15, 17, 15];
    for (c, (h, w)) in item_headers.iter().zip(item_widths.iter()).enumerate() {
        sheet_items.set_column_width(c as u16, *w).map_err(xlsx_err)?;
        sheet_items
            .write_string_with_format(0, c as u16, *h, &fmt_header)
            .map_err(xlsx_err)?;
    }

    let mut item_row = 1u32;
    for trx in transactions.iter().rev() {
        let is_v = trx.status == "void";
        let cell_fmt = if is_v { &fmt_void } else { &fmt_default };
        let cur_fmt = if is_v {
            &fmt_void_currency
        } else {
            &fmt_currency
        };
        let num_fmt = if is_v {
            &fmt_void_number
        } else {
            &fmt_number
        };
        for item in &trx.line_items {
            let line_net = if item.line_total > 0.0 || item.price == 0.0 {
                item.line_total
            } else {
                (item.price * item.qty as f64 - item.discount_amount).max(0.0)
            };
            let tax_status = if item.taxable {
                if english { "Taxable" } else { "Kena Pajak" }
            } else if english {
                "Tax-Exempt"
            } else {
                "Bebas Pajak"
            };
            let display_name = if english && !item.name_en.is_empty() {
                &item.name_en
            } else {
                &item.name
            };
            let cat = if item.category.is_empty() {
                "General"
            } else {
                &item.category
            };

            sheet_items
                .write_string_with_format(
                    item_row,
                    0,
                    if is_v { "VOID" } else { "CLOSED" },
                    cell_fmt,
                )
                .map_err(xlsx_err)?;
            sheet_items
                .write_string_with_format(item_row, 1, &trx.date, cell_fmt)
                .map_err(xlsx_err)?;
            sheet_items
                .write_string_with_format(item_row, 2, &trx.time, cell_fmt)
                .map_err(xlsx_err)?;
            sheet_items
                .write_string_with_format(item_row, 3, &trx.id, cell_fmt)
                .map_err(xlsx_err)?;
            sheet_items
                .write_string_with_format(item_row, 4, &trx.table, cell_fmt)
                .map_err(xlsx_err)?;
            sheet_items
                .write_string_with_format(item_row, 5, &trx.waiter, cell_fmt)
                .map_err(xlsx_err)?;
            sheet_items
                .write_string_with_format(item_row, 6, &trx.cashier, cell_fmt)
                .map_err(xlsx_err)?;
            sheet_items
                .write_string_with_format(item_row, 7, cat, cell_fmt)
                .map_err(xlsx_err)?;
            sheet_items
                .write_string_with_format(item_row, 8, display_name, cell_fmt)
                .map_err(xlsx_err)?;
            sheet_items
                .write_number_with_format(item_row, 9, item.qty as f64, num_fmt)
                .map_err(xlsx_err)?;
            sheet_items
                .write_number_with_format(item_row, 10, item.price, cur_fmt)
                .map_err(xlsx_err)?;
            sheet_items
                .write_number_with_format(item_row, 11, item.discount_amount, cur_fmt)
                .map_err(xlsx_err)?;
            sheet_items
                .write_number_with_format(item_row, 12, line_net, cur_fmt)
                .map_err(xlsx_err)?;
            sheet_items
                .write_string_with_format(item_row, 13, tax_status, cell_fmt)
                .map_err(xlsx_err)?;
            item_row += 1;
        }
    }

    workbook
        .save_to_buffer()
        .map_err(|e| PosError::Io(e.to_string()))
}

pub fn export_excel_report_to_path<P: AsRef<Path>>(
    path: P,
    meta: &ExcelExportMeta<'_>,
    transactions: &[TransactionRecord],
) -> Result<usize, PosError> {
    let bytes = create_excel_report_bytes(meta, transactions)?;
    std::fs::write(path, bytes).map_err(|e| PosError::Io(e.to_string()))?;
    Ok(transactions.len())
}

fn calculate_item_discount_from_li(item: &crate::models::TransactionLineItem) -> f64 {
    if item.discount_amount > 0.0 {
        return item.discount_amount;
    }
    let Some(disc) = &item.item_discount else {
        return 0.0;
    };
    let dummy = crate::models::CartItem {
        id: item.product_id,
        name: item.name.clone(),
        en: item.name_en.clone(),
        category: item.category.clone(),
        icon: String::new(),
        price: item.price,
        qty: item.qty,
        taxable: item.taxable,
        unlimited_stock: true,
        miscellaneous: item.miscellaneous,
        item_discount: Some(disc.clone()),
        extra: serde_json::Map::new(),
    };
    calculate_item_discount(&dummy)
}

fn xlsx_err(e: rust_xlsxwriter::XlsxError) -> PosError {
    PosError::Io(e.to_string())
}

