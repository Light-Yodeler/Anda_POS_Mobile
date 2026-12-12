use crate::logic::{business_date_now, normalized_search, PosError};
use crate::models::*;
use crate::seed::{normalize_loaded_state, seed_state};
use chrono::Local;
use rusqlite::{params, types::Value as SqlValue, Connection, OptionalExtension};
use std::collections::{HashMap, HashSet};
use std::fs;
use std::path::{Path, PathBuf};
use std::time::Duration;

pub struct PosDatabase {
    pub path: PathBuf,
    conn: Connection,
    known_transactions: HashSet<String>,
    known_shifts: HashSet<String>,
}

const SCHEMA_SQL: &str = "
PRAGMA journal_mode=WAL;
PRAGMA synchronous=NORMAL;
PRAGMA busy_timeout=5000;
PRAGMA cache_size=-4000;
CREATE TABLE IF NOT EXISTS app_state (
    id INTEGER PRIMARY KEY CHECK(id=1),
    payload TEXT NOT NULL,
    updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE IF NOT EXISTS transactions (
    id TEXT PRIMARY KEY,
    business_date TEXT NOT NULL,
    payload TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_transactions_date ON transactions(business_date);
CREATE INDEX IF NOT EXISTS idx_transactions_shift ON transactions(json_extract(payload, '$.shiftId'));
CREATE TABLE IF NOT EXISTS shifts (
    id TEXT PRIMARY KEY,
    opened_at TEXT NOT NULL,
    payload TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_shifts_opened_at ON shifts(opened_at);
";

impl PosDatabase {
    pub fn open<P: AsRef<Path>>(db_path: P) -> Result<Self, PosError> {
        let path = db_path.as_ref().to_path_buf();
        if let Some(parent) = path.parent() {
            fs::create_dir_all(parent).map_err(|e| PosError::Io(e.to_string()))?;
        }
        let conn = Connection::open(&path).map_err(|e| PosError::Database(e.to_string()))?;
        conn.execute_batch(SCHEMA_SQL)
            .map_err(|e| PosError::Database(e.to_string()))?;

        let mut db = Self {
            path,
            conn,
            known_transactions: HashSet::new(),
            known_shifts: HashSet::new(),
        };
        db.refresh_known_ids()?;
        if db.read_state()?.is_none() {
            let initial = seed_state();
            db.write_state(&initial, true)?;
        }
        Ok(db)
    }

    fn refresh_known_ids(&mut self) -> Result<(), PosError> {
        self.known_transactions.clear();
        self.known_shifts.clear();
        {
            let mut stmt = self
                .conn
                .prepare("SELECT id FROM transactions")
                .map_err(|e| PosError::Database(e.to_string()))?;
            let rows = stmt
                .query_map([], |row| row.get::<_, String>(0))
                .map_err(|e| PosError::Database(e.to_string()))?;
            for r in rows {
                self.known_transactions
                    .insert(r.map_err(|e| PosError::Database(e.to_string()))?);
            }
        }
        {
            let mut stmt = self
                .conn
                .prepare("SELECT id FROM shifts")
                .map_err(|e| PosError::Database(e.to_string()))?;
            let rows = stmt
                .query_map([], |row| row.get::<_, String>(0))
                .map_err(|e| PosError::Database(e.to_string()))?;
            for r in rows {
                self.known_shifts
                    .insert(r.map_err(|e| PosError::Database(e.to_string()))?);
            }
        }
        Ok(())
    }

    pub fn read_state(&self) -> Result<Option<AppState>, PosError> {
        let payload_opt: Option<String> = self
            .conn
            .query_row("SELECT payload FROM app_state WHERE id=1", [], |row| {
                row.get(0)
            })
            .optional()
            .map_err(|e| PosError::Database(e.to_string()))?;

        let Some(payload) = payload_opt else {
            return Ok(None);
        };
        let mut state: AppState = serde_json::from_str(&payload)
            .map_err(|e| PosError::Serialization(e.to_string()))?;

        let mut txs = Vec::new();
        {
            let mut stmt = self
                .conn
                .prepare(
                    "SELECT payload FROM transactions ORDER BY business_date DESC, rowid DESC LIMIT 100",
                )
                .map_err(|e| PosError::Database(e.to_string()))?;
            let rows = stmt
                .query_map([], |row| row.get::<_, String>(0))
                .map_err(|e| PosError::Database(e.to_string()))?;
            for r in rows {
                let raw = r.map_err(|e| PosError::Database(e.to_string()))?;
                if let Ok(tx) = serde_json::from_str::<TransactionRecord>(&raw) {
                    txs.push(tx);
                }
            }
        }
        txs.reverse();
        state.transactions = txs;

        let mut shifts = Vec::new();
        {
            let mut stmt = self
                .conn
                .prepare("SELECT payload FROM shifts ORDER BY opened_at DESC, rowid DESC LIMIT 30")
                .map_err(|e| PosError::Database(e.to_string()))?;
            let rows = stmt
                .query_map([], |row| row.get::<_, String>(0))
                .map_err(|e| PosError::Database(e.to_string()))?;
            for r in rows {
                let raw = r.map_err(|e| PosError::Database(e.to_string()))?;
                if let Ok(shift) = serde_json::from_str::<ShiftRecord>(&raw) {
                    shifts.push(shift);
                }
            }
        }
        state.shift_history = shifts;

        normalize_loaded_state(&mut state);
        Ok(Some(state))
    }

    pub fn write_state(&mut self, state: &AppState, replace_all: bool) -> Result<(), PosError> {
        let tx = self
            .conn
            .transaction()
            .map_err(|e| PosError::Database(e.to_string()))?;
        let (inserted_txs, inserted_shifts) = write_state_in_tx(
            &tx,
            state,
            replace_all,
            &self.known_transactions,
            &self.known_shifts,
        )?;
        tx.commit().map_err(|e| PosError::Database(e.to_string()))?;

        if replace_all {
            self.known_transactions.clear();
            self.known_shifts.clear();
        }
        self.known_transactions.extend(inserted_txs);
        self.known_shifts.extend(inserted_shifts);
        Ok(())
    }

    /// Persist a created or updated transaction together with `AppState` in a single SQLite transaction.
    pub fn persist_transaction_and_state(
        &mut self,
        transaction: &TransactionRecord,
        must_exist: bool,
        state: &AppState,
    ) -> Result<(), PosError> {
        let tx = self
            .conn
            .transaction()
            .map_err(|e| PosError::Database(e.to_string()))?;
        write_transaction_in_tx(&tx, transaction, must_exist)?;
        let (inserted_txs, inserted_shifts) = write_state_in_tx(
            &tx,
            state,
            false,
            &self.known_transactions,
            &self.known_shifts,
        )?;
        tx.commit().map_err(|e| PosError::Database(e.to_string()))?;

        if !must_exist {
            self.known_transactions.insert(transaction.id.clone());
        }
        self.known_transactions.extend(inserted_txs);
        self.known_shifts.extend(inserted_shifts);
        Ok(())
    }

    pub fn upsert_transaction(&mut self, transaction: &TransactionRecord) -> Result<(), PosError> {
        write_transaction_in_tx(&self.conn, transaction, false)?;
        self.known_transactions.insert(transaction.id.clone());
        Ok(())
    }

    pub fn update_transaction(&self, transaction: &TransactionRecord) -> Result<(), PosError> {
        write_transaction_in_tx(&self.conn, transaction, true)
    }

    pub fn find_transaction_by_id(
        &self,
        transaction_id: &str,
    ) -> Result<Option<TransactionRecord>, PosError> {
        let payload: Option<String> = self
            .conn
            .query_row(
                "SELECT payload FROM transactions WHERE id=?1",
                params![transaction_id],
                |row| row.get(0),
            )
            .optional()
            .map_err(|e| PosError::Database(e.to_string()))?;
        match payload {
            Some(raw) => serde_json::from_str(&raw)
                .map(Some)
                .map_err(|e| PosError::Serialization(e.to_string())),
            None => Ok(None),
        }
    }

    pub fn query_transactions(
        &self,
        options: &TransactionQueryOptions,
    ) -> Result<TransactionQueryResult, PosError> {
        let page_size = if matches!(options.page_size, 25 | 50 | 100) {
            options.page_size
        } else {
            25
        };
        let page = options.page.max(1);
        let search = normalized_search(&options.search);

        let mut effective_from = options.from.clone();
        let mut effective_to = options.to.clone();
        let mut month = if is_valid_month(&options.month) {
            options.month.clone()
        } else {
            String::new()
        };

        if month.is_empty() {
            if !search.is_empty() {
                if let Some(m) = extract_year_month_from_search(&search) {
                    month = m;
                }
            }
            if month.is_empty() {
                if let Some(m) = prefix_month(&effective_from)
                    .or_else(|| prefix_month(&effective_to))
                    .or_else(|| prefix_month(&business_date_now()))
                {
                    month = m;
                }
            }
        }

        if effective_from.is_empty() {
            if let Some(m) = prefix_month(&effective_to) {
                effective_from = format!("{m}-01");
            }
        } else if effective_to.is_empty() {
            effective_to = effective_from.clone();
        }

        let mut where_parts: Vec<String> = Vec::new();
        let mut sql_params: Vec<SqlValue> = Vec::new();

        if !effective_from.is_empty() {
            where_parts.push("transactions.business_date >= ?".to_string());
            sql_params.push(SqlValue::Text(effective_from.clone()));
        }
        if !effective_to.is_empty() {
            where_parts.push("transactions.business_date <= ?".to_string());
            sql_params.push(SqlValue::Text(effective_to.clone()));
        }
        if effective_from.is_empty() && effective_to.is_empty() && search.is_empty() {
            where_parts.push("transactions.business_date LIKE ?".to_string());
            sql_params.push(SqlValue::Text(format!("{month}-%")));
        }
        if !options.payment.is_empty() && options.payment != "all" {
            where_parts.push("json_extract(transactions.payload, '$.paymentCode') = ?".to_string());
            sql_params.push(SqlValue::Text(options.payment.clone()));
        }
        if !options.cashier.is_empty() && options.cashier != "all" {
            where_parts.push(
                "CAST(json_extract(transactions.payload, '$.cashierId') AS TEXT) = ?".to_string(),
            );
            sql_params.push(SqlValue::Text(options.cashier.clone()));
        }
        if !search.is_empty() {
            push_id_search_filter(
                "transactions.id",
                Some("transactions.business_date"),
                &search,
                &mut where_parts,
                &mut sql_params,
            );
        }

        let clause = if where_parts.is_empty() {
            String::new()
        } else {
            format!("WHERE {}", where_parts.join(" AND "))
        };

        let total: i64 = self
            .conn
            .query_row(
                &format!("SELECT COUNT(*) FROM transactions {clause}"),
                rusqlite::params_from_iter(sql_params.iter()),
                |row| row.get(0),
            )
            .map_err(|e| PosError::Database(e.to_string()))?;

        let total_pages = ((total + page_size - 1) / page_size).max(1);
        let safe_page = page.min(total_pages);
        let offset = (safe_page - 1) * page_size;

        let mut row_params = sql_params.clone();
        row_params.push(SqlValue::Integer(page_size));
        row_params.push(SqlValue::Integer(offset));

        let mut rows = Vec::new();
        {
            let mut stmt = self
                .conn
                .prepare(&format!(
                    "SELECT payload FROM transactions {clause} ORDER BY business_date DESC, rowid DESC LIMIT ? OFFSET ?"
                ))
                .map_err(|e| PosError::Database(e.to_string()))?;
            let mapped = stmt
                .query_map(rusqlite::params_from_iter(row_params.iter()), |row| {
                    row.get::<_, String>(0)
                })
                .map_err(|e| PosError::Database(e.to_string()))?;
            for item in mapped {
                let raw = item.map_err(|e| PosError::Database(e.to_string()))?;
                let parsed: TransactionRecord = serde_json::from_str(&raw)
                    .map_err(|e| PosError::Serialization(e.to_string()))?;
                rows.push(parsed);
            }
        }

        let mut summary: TransactionSummary = self
            .conn
            .query_row(
                &format!(
                    "SELECT
                        COUNT(CASE WHEN COALESCE(json_extract(payload, '$.status'), 'closed') != 'void' THEN 1 END),
                        COUNT(CASE WHEN json_extract(payload, '$.status') = 'void' THEN 1 END),
                        COALESCE(SUM(CASE WHEN COALESCE(json_extract(payload, '$.status'), 'closed') != 'void' THEN CAST(json_extract(payload, '$.subtotal') AS REAL) ELSE 0 END), 0),
                        COALESCE(SUM(CASE WHEN COALESCE(json_extract(payload, '$.status'), 'closed') != 'void' THEN COALESCE(CAST(json_extract(payload, '$.discountAmount') AS REAL), 0) ELSE 0 END), 0),
                        COALESCE(SUM(CASE WHEN COALESCE(json_extract(payload, '$.status'), 'closed') != 'void' THEN CAST(json_extract(payload, '$.tax') AS REAL) ELSE 0 END), 0),
                        COALESCE(SUM(CASE WHEN COALESCE(json_extract(payload, '$.status'), 'closed') != 'void' THEN COALESCE(CAST(json_extract(payload, '$.taxableSubtotal') AS REAL), CASE WHEN COALESCE(CAST(json_extract(payload, '$.taxRate') AS REAL), 0) > 0 THEN CAST(json_extract(payload, '$.tax') AS REAL) * 100.0 / CAST(json_extract(payload, '$.taxRate') AS REAL) ELSE 0 END) ELSE 0 END), 0),
                        COALESCE(SUM(CASE WHEN COALESCE(json_extract(payload, '$.status'), 'closed') != 'void' THEN CAST(json_extract(payload, '$.subtotal') AS REAL) - COALESCE(CAST(json_extract(payload, '$.discountAmount') AS REAL), 0) ELSE 0 END), 0),
                        COALESCE(SUM(CASE WHEN COALESCE(json_extract(payload, '$.status'), 'closed') != 'void' THEN CAST(json_extract(payload, '$.total') AS REAL) ELSE 0 END), 0),
                        COALESCE(SUM(CASE WHEN COALESCE(json_extract(payload, '$.status'), 'closed') != 'void' AND json_extract(payload, '$.paymentCode')='cash' THEN CAST(json_extract(payload, '$.total') AS REAL) ELSE 0 END), 0),
                        COALESCE(SUM(CASE WHEN COALESCE(json_extract(payload, '$.status'), 'closed') != 'void' AND json_extract(payload, '$.paymentCode')='card' THEN CAST(json_extract(payload, '$.total') AS REAL) ELSE 0 END), 0),
                        COALESCE(SUM(CASE WHEN COALESCE(json_extract(payload, '$.status'), 'closed') != 'void' AND json_extract(payload, '$.paymentCode')='qris' THEN CAST(json_extract(payload, '$.total') AS REAL) ELSE 0 END), 0),
                        COALESCE(MIN(NULLIF(business_date, '')), ''),
                        COALESCE(MAX(NULLIF(business_date, '')), '')
                    FROM transactions {clause}"
                ),
                rusqlite::params_from_iter(sql_params.iter()),
                |row| {
                    let sales: f64 = row.get(6)?;
                    let taxable: f64 = row.get(5)?;
                    Ok(TransactionSummary {
                        count: row.get(0)?,
                        void_count: row.get(1)?,
                        subtotal: row.get(2)?,
                        discount: row.get(3)?,
                        tax: row.get(4)?,
                        taxable,
                        non_taxable: (sales - taxable).max(0.0),
                        sales,
                        collected: row.get(7)?,
                        cash: row.get(8)?,
                        card: row.get(9)?,
                        qris: row.get(10)?,
                        min_date: row.get(11)?,
                        max_date: row.get(12)?,
                    })
                },
            )
            .map_err(|e| PosError::Database(e.to_string()))?;
        summary.non_taxable = (summary.sales - summary.taxable).max(0.0);

        let mut item_where = where_parts.clone();
        item_where.push("COALESCE(json_extract(transactions.payload, '$.status'), 'closed') != 'void'".to_string());
        let item_clause = format!("WHERE {}", item_where.join(" AND "));
        let mut item_agg: HashMap<String, (i64, f64)> = HashMap::new();
        {
            let mut stmt = self
                .conn
                .prepare(&format!(
                    "SELECT payload FROM transactions {item_clause} ORDER BY business_date DESC, rowid DESC LIMIT 2000"
                ))
                .map_err(|e| PosError::Database(e.to_string()))?;
            let mapped = stmt
                .query_map(rusqlite::params_from_iter(sql_params.iter()), |row| {
                    row.get::<_, String>(0)
                })
                .map_err(|e| PosError::Database(e.to_string()))?;
            for item_json in mapped {
                let raw = item_json.map_err(|e| PosError::Database(e.to_string()))?;
                if let Ok(tx) = serde_json::from_str::<TransactionRecord>(&raw) {
                    for li in tx.line_items {
                        let entry = item_agg.entry(li.name).or_insert((0, 0.0));
                        entry.0 += li.qty;
                        entry.1 += li.line_total;
                    }
                }
            }
        }
        let mut top_items: Vec<TopItemStat> = item_agg
            .into_iter()
            .map(|(name, (qty, total))| TopItemStat { name, qty, total })
            .collect();
        top_items.sort_by(|a, b| b.qty.cmp(&a.qty).then_with(|| a.name.cmp(&b.name)));
        top_items.truncate(5);

        let mut graph_where = vec![
            "business_date LIKE ?".to_string(),
            "COALESCE(json_extract(payload, '$.status'), 'closed') != 'void'".to_string(),
        ];
        let mut graph_params: Vec<SqlValue> = vec![SqlValue::Text(format!("{month}-%"))];
        if !options.payment.is_empty() && options.payment != "all" {
            graph_where.push("json_extract(payload, '$.paymentCode') = ?".to_string());
            graph_params.push(SqlValue::Text(options.payment.clone()));
        }
        if !options.cashier.is_empty() && options.cashier != "all" {
            graph_where.push("CAST(json_extract(payload, '$.cashierId') AS TEXT) = ?".to_string());
            graph_params.push(SqlValue::Text(options.cashier.clone()));
        }
        if !search.is_empty() {
            push_id_search_filter(
                "id",
                Some("business_date"),
                &search,
                &mut graph_where,
                &mut graph_params,
            );
        }

        let mut daily = Vec::new();
        {
            let mut stmt = self
                .conn
                .prepare(&format!(
                    "SELECT business_date, COALESCE(SUM(CAST(json_extract(payload, '$.subtotal') AS REAL) - COALESCE(CAST(json_extract(payload, '$.discountAmount') AS REAL), 0)), 0)
                     FROM transactions WHERE {} GROUP BY business_date ORDER BY business_date",
                    graph_where.join(" AND ")
                ))
                .map_err(|e| PosError::Database(e.to_string()))?;
            let mapped = stmt
                .query_map(rusqlite::params_from_iter(graph_params.iter()), |row| {
                    Ok(DailyRevenuePoint {
                        date: row.get(0)?,
                        total: row.get(1)?,
                    })
                })
                .map_err(|e| PosError::Database(e.to_string()))?;
            for item in mapped {
                daily.push(item.map_err(|e| PosError::Database(e.to_string()))?);
            }
        }

        Ok(TransactionQueryResult {
            rows,
            total,
            page: safe_page,
            page_size,
            total_pages,
            summary,
            top_items,
            daily,
            month,
        })
    }

    pub fn query_all_filtered_transactions(
        &self,
        from: &str,
        to: &str,
        payment: &str,
        cashier: &str,
        search: &str,
    ) -> Result<Vec<TransactionRecord>, PosError> {
        let mut where_parts: Vec<String> = Vec::new();
        let mut sql_params: Vec<SqlValue> = Vec::new();

        let mut effective_from = from.to_string();
        let mut effective_to = to.to_string();
        if effective_from.is_empty() {
            if let Some(m) = prefix_month(&effective_to) {
                effective_from = format!("{m}-01");
            }
        } else if effective_to.is_empty() {
            effective_to = effective_from.clone();
        }

        if !effective_from.is_empty() {
            where_parts.push("business_date >= ?".to_string());
            sql_params.push(SqlValue::Text(effective_from));
        }
        if !effective_to.is_empty() {
            where_parts.push("business_date <= ?".to_string());
            sql_params.push(SqlValue::Text(effective_to));
        }
        if !payment.is_empty() && payment != "all" {
            where_parts.push("json_extract(payload, '$.paymentCode') = ?".to_string());
            sql_params.push(SqlValue::Text(payment.to_string()));
        }
        if !cashier.is_empty() && cashier != "all" {
            where_parts.push("CAST(json_extract(payload, '$.cashierId') AS TEXT) = ?".to_string());
            sql_params.push(SqlValue::Text(cashier.to_string()));
        }
        let s = normalized_search(search);
        if !s.is_empty() {
            push_id_search_filter(
                "id",
                Some("business_date"),
                &s,
                &mut where_parts,
                &mut sql_params,
            );
        }
        let clause = if where_parts.is_empty() {
            String::new()
        } else {
            format!("WHERE {}", where_parts.join(" AND "))
        };

        let mut stmt = self
            .conn
            .prepare(&format!(
                "SELECT payload FROM transactions {clause} ORDER BY business_date ASC, rowid ASC"
            ))
            .map_err(|e| PosError::Database(e.to_string()))?;
        let mapped = stmt
            .query_map(rusqlite::params_from_iter(sql_params.iter()), |row| {
                row.get::<_, String>(0)
            })
            .map_err(|e| PosError::Database(e.to_string()))?;
        let mut out = Vec::new();
        for item in mapped {
            let raw = item.map_err(|e| PosError::Database(e.to_string()))?;
            let tx: TransactionRecord = serde_json::from_str(&raw)
                .map_err(|e| PosError::Serialization(e.to_string()))?;
            out.push(tx);
        }
        Ok(out)
    }

    pub fn query_shifts(&self, options: &ShiftQueryOptions) -> Result<ShiftQueryResult, PosError> {
        let page_size = if matches!(options.page_size, 25 | 50 | 100) {
            options.page_size
        } else {
            25
        };
        let page = options.page.max(1);
        let search = normalized_search(&options.search);

        let mut shift_where_parts: Vec<String> = Vec::new();
        let mut params_vec: Vec<SqlValue> = Vec::new();
        if !search.is_empty() {
            push_id_search_filter("id", None, &search, &mut shift_where_parts, &mut params_vec);
        }
        let where_clause = if shift_where_parts.is_empty() {
            String::new()
        } else {
            format!("WHERE {}", shift_where_parts.join(" AND "))
        };

        let total: i64 = self
            .conn
            .query_row(
                &format!("SELECT COUNT(*) FROM shifts {where_clause}"),
                rusqlite::params_from_iter(params_vec.iter()),
                |row| row.get(0),
            )
            .map_err(|e| PosError::Database(e.to_string()))?;

        let total_pages = ((total + page_size - 1) / page_size).max(1);
        let safe_page = page.min(total_pages);
        let offset = (safe_page - 1) * page_size;

        let mut row_params = params_vec;
        row_params.push(SqlValue::Integer(page_size));
        row_params.push(SqlValue::Integer(offset));

        let mut rows = Vec::new();
        {
            let mut stmt = self
                .conn
                .prepare(&format!(
                    "SELECT payload FROM shifts {where_clause} ORDER BY opened_at DESC, rowid DESC LIMIT ? OFFSET ?"
                ))
                .map_err(|e| PosError::Database(e.to_string()))?;
            let mut shift_sales_stmt = self
                .conn
                .prepare(
                    "SELECT COUNT(*), COALESCE(SUM(CAST(json_extract(payload, '$.subtotal') AS REAL) - COALESCE(CAST(json_extract(payload, '$.discountAmount') AS REAL), 0)), 0)
                     FROM transactions
                     WHERE COALESCE(json_extract(payload, '$.status'), 'closed') != 'void'
                       AND json_extract(payload, '$.shiftId') = ?1",
                )
                .map_err(|e| PosError::Database(e.to_string()))?;

            let mapped = stmt
                .query_map(rusqlite::params_from_iter(row_params.iter()), |row| {
                    row.get::<_, String>(0)
                })
                .map_err(|e| PosError::Database(e.to_string()))?;
            for item in mapped {
                let raw = item.map_err(|e| PosError::Database(e.to_string()))?;
                let mut shift: ShiftRecord = serde_json::from_str(&raw)
                    .map_err(|e| PosError::Serialization(e.to_string()))?;
                let (count, sales): (i64, f64) = shift_sales_stmt
                    .query_row(params![shift.id], |r| Ok((r.get(0)?, r.get(1)?)))
                    .map_err(|e| PosError::Database(e.to_string()))?;
                shift.transaction_count = count;
                shift.sales = sales;
                rows.push(shift);
            }
        }

        Ok(ShiftQueryResult {
            rows,
            total,
            page: safe_page,
            page_size,
            total_pages,
        })
    }

    pub fn shift_live_summary(&self, shift_id: &str) -> Result<(i64, f64, f64, PaymentTotals), PosError> {
        self.conn
            .query_row(
                "SELECT
                    COUNT(*),
                    COALESCE(SUM(CAST(json_extract(payload, '$.subtotal') AS REAL) - COALESCE(CAST(json_extract(payload, '$.discountAmount') AS REAL), 0)), 0),
                    COALESCE(SUM(CAST(json_extract(payload, '$.total') AS REAL)), 0),
                    COALESCE(SUM(CASE WHEN json_extract(payload, '$.paymentCode')='cash' THEN CAST(json_extract(payload, '$.total') AS REAL) ELSE 0 END), 0),
                    COALESCE(SUM(CASE WHEN json_extract(payload, '$.paymentCode')='card' THEN CAST(json_extract(payload, '$.total') AS REAL) ELSE 0 END), 0),
                    COALESCE(SUM(CASE WHEN json_extract(payload, '$.paymentCode')='qris' THEN CAST(json_extract(payload, '$.total') AS REAL) ELSE 0 END), 0)
                 FROM transactions
                 WHERE COALESCE(json_extract(payload, '$.status'), 'closed') != 'void'
                   AND json_extract(payload, '$.shiftId') = ?1",
                params![shift_id],
                |row| {
                    Ok((
                        row.get(0)?,
                        row.get(1)?,
                        row.get(2)?,
                        PaymentTotals {
                            cash: row.get(3)?,
                            card: row.get(4)?,
                            qris: row.get(5)?,
                        },
                    ))
                },
            )
            .map_err(|e| PosError::Database(e.to_string()))
    }

    pub fn today_live_summary(&self, today: &str) -> Result<(i64, i64, f64), PosError> {
        self.conn
            .query_row(
                "SELECT
                    COUNT(CASE WHEN COALESCE(json_extract(payload, '$.status'), 'closed') != 'void' THEN 1 END),
                    COUNT(CASE WHEN json_extract(payload, '$.status') = 'void' THEN 1 END),
                    COALESCE(SUM(CASE WHEN COALESCE(json_extract(payload, '$.status'), 'closed') != 'void' THEN CAST(json_extract(payload, '$.subtotal') AS REAL) - COALESCE(CAST(json_extract(payload, '$.discountAmount') AS REAL), 0) ELSE 0 END), 0)
                 FROM transactions
                 WHERE business_date = ?1",
                params![today],
                |row| Ok((row.get(0)?, row.get(1)?, row.get(2)?)),
            )
            .map_err(|e| PosError::Database(e.to_string()))
    }

    pub fn total_counts(&self) -> Result<(i64, i64), PosError> {
        let tx_count: i64 = self
            .conn
            .query_row("SELECT COUNT(*) FROM transactions", [], |r| r.get(0))
            .map_err(|e| PosError::Database(e.to_string()))?;
        let shift_count: i64 = self
            .conn
            .query_row("SELECT COUNT(*) FROM shifts", [], |r| r.get(0))
            .map_err(|e| PosError::Database(e.to_string()))?;
        Ok((tx_count, shift_count))
    }

    pub fn validate_database_file<P: AsRef<Path>>(file_path: P) -> Result<(), PosError> {
        let candidate =
            Connection::open_with_flags(&file_path, rusqlite::OpenFlags::SQLITE_OPEN_READ_ONLY)
                .map_err(|e| PosError::Validation(format!("File SQLite tidak dapat dibuka: {e}")))?;
        let integrity: String = candidate
            .query_row("PRAGMA quick_check", [], |row| row.get(0))
            .map_err(|e| PosError::Validation(format!("Pemeriksaan integritas gagal: {e}")))?;
        if integrity != "ok" {
            return Err(PosError::Validation(
                "Pemeriksaan integritas SQLite gagal.".to_string(),
            ));
        }

        let mut tables = HashSet::new();
        {
            let mut stmt = candidate
                .prepare("SELECT name FROM sqlite_master WHERE type='table'")
                .map_err(|e| PosError::Database(e.to_string()))?;
            let rows = stmt
                .query_map([], |row| row.get::<_, String>(0))
                .map_err(|e| PosError::Database(e.to_string()))?;
            for r in rows {
                tables.insert(r.map_err(|e| PosError::Database(e.to_string()))?);
            }
        }
        if !tables.contains("app_state") || !tables.contains("transactions") {
            return Err(PosError::Validation(
                "Tabel database Anda POS tidak lengkap.".to_string(),
            ));
        }

        let payload: String = candidate
            .query_row("SELECT payload FROM app_state WHERE id=1", [], |row| {
                row.get(0)
            })
            .optional()
            .map_err(|e| PosError::Database(e.to_string()))?
            .ok_or_else(|| {
                PosError::Validation("Data utama aplikasi tidak ditemukan.".to_string())
            })?;

        serde_json::from_str::<serde_json::Value>(&payload)
            .map_err(|e| PosError::Validation(format!("Payload app_state rusak: {e}")))?;
        Ok(())
    }

    pub fn backup_to<P: AsRef<Path>>(&self, dest_path: P) -> Result<(), PosError> {
        let mut dest_conn =
            Connection::open(&dest_path).map_err(|e| PosError::Io(e.to_string()))?;
        let backup = rusqlite::backup::Backup::new(&self.conn, &mut dest_conn)
            .map_err(|e| PosError::Database(e.to_string()))?;
        backup
            .run_to_completion(100, Duration::from_millis(5), None)
            .map_err(|e| PosError::Database(e.to_string()))?;
        drop(backup);
        drop(dest_conn);
        Self::validate_database_file(&dest_path)?;
        Ok(())
    }

    pub fn restore_from<P: AsRef<Path>>(&mut self, source_path: P) -> Result<String, PosError> {
        let source = source_path.as_ref();
        let meta = fs::metadata(source).map_err(|e| PosError::Io(e.to_string()))?;
        if meta.len() > 2 * 1024 * 1024 * 1024 {
            return Err(PosError::Validation(
                "File backup melebihi 2 GB.".to_string(),
            ));
        }

        if source
            .extension()
            .and_then(|e| e.to_str())
            .map(|e| e.eq_ignore_ascii_case("db"))
            .unwrap_or(false)
        {
            let ts = Local::now().format("%Y%m%d-%H%M%S").to_string();
            let temp_path = self.path.with_extension(format!("restore-{ts}"));
            let safety_path = self.path.with_extension(format!("pre-restore-{ts}"));
            fs::copy(source, &temp_path).map_err(|e| PosError::Io(e.to_string()))?;
            if let Err(err) = Self::validate_database_file(&temp_path) {
                let _ = fs::remove_file(&temp_path);
                return Err(err);
            }

            let _ = self.conn.execute_batch("PRAGMA wal_checkpoint(TRUNCATE);");
            let dummy = Connection::open_in_memory().map_err(|e| PosError::Database(e.to_string()))?;
            let old_conn = std::mem::replace(&mut self.conn, dummy);
            drop(old_conn);

            // Clean up stale WAL/SHM files before swapping the main database file.
            let wal = PathBuf::from(format!("{}-wal", self.path.display()));
            let shm = PathBuf::from(format!("{}-shm", self.path.display()));
            let _ = fs::remove_file(&wal);
            let _ = fs::remove_file(&shm);

            if let Err(err) = fs::rename(&self.path, &safety_path) {
                let _ = fs::remove_file(&temp_path);
                if let Ok(restored) = Connection::open(&self.path) {
                    self.conn = restored;
                }
                return Err(PosError::Io(err.to_string()));
            }
            if let Err(err) = fs::rename(&temp_path, &self.path) {
                let _ = fs::rename(&safety_path, &self.path);
                let _ = fs::remove_file(&temp_path);
                if let Ok(restored) = Connection::open(&self.path) {
                    self.conn = restored;
                }
                return Err(PosError::Io(err.to_string()));
            }

            let reopen_and_prepare = || -> Result<Connection, PosError> {
                let conn =
                    Connection::open(&self.path).map_err(|e| PosError::Database(e.to_string()))?;
                conn.execute_batch(SCHEMA_SQL)
                    .map_err(|e| PosError::Database(e.to_string()))?;
                Ok(conn)
            };
            match reopen_and_prepare() {
                Ok(conn) => {
                    self.conn = conn;
                    if let Err(err) = self.refresh_known_ids() {
                        if let Ok(dummy) = Connection::open_in_memory() {
                            let old = std::mem::replace(&mut self.conn, dummy);
                            drop(old);
                        }
                        let _ = fs::remove_file(&self.path);
                        let _ = fs::rename(&safety_path, &self.path);
                        if let Ok(restored) = Connection::open(&self.path) {
                            self.conn = restored;
                            let _ = self.refresh_known_ids();
                        }
                        return Err(err);
                    }
                    return Ok(safety_path.to_string_lossy().to_string());
                }
                Err(err) => {
                    let _ = fs::remove_file(&self.path);
                    let _ = fs::rename(&safety_path, &self.path);
                    if let Ok(restored) = Connection::open(&self.path) {
                        self.conn = restored;
                        let _ = self.refresh_known_ids();
                    }
                    return Err(err);
                }
            }
        }

        let raw = fs::read_to_string(source).map_err(|e| PosError::Io(e.to_string()))?;
        let parsed: serde_json::Value =
            serde_json::from_str(&raw).map_err(|e| PosError::Validation(e.to_string()))?;
        let data_val = if parsed.get("format").and_then(|v| v.as_str()) == Some("anda-pos-backup") {
            parsed.get("data").cloned().unwrap_or(serde_json::Value::Null)
        } else {
            parsed
        };
        let mut loaded: AppState = serde_json::from_value(data_val)
            .map_err(|_| PosError::Validation("Format backup tidak valid.".to_string()))?;
        normalize_loaded_state(&mut loaded);
        self.write_state(&loaded, true)?;
        Ok(String::new())
    }

    pub fn reset_transactions(
        &mut self,
        owner_id: i64,
        pin_hash: &str,
    ) -> Result<(usize, usize), PosError> {
        let mut state = self
            .read_state()?
            .ok_or_else(|| PosError::Validation("Data utama aplikasi tidak ditemukan.".to_string()))?;

        let authorized = state.users.iter().any(|u| {
            u.id == owner_id && u.role == "owner" && u.active && !pin_hash.is_empty() && u.pin_hash == pin_hash
        });
        if !authorized {
            return Err(PosError::Unauthorized(
                "PIN Owner tidak sesuai.".to_string(),
            ));
        }

        state.carts.clear();
        state.split_bills.clear();
        state.split_person_counters.clear();
        state.order_ids.clear();
        state.order_meta.clear();
        state.tickets.clear();
        state.shift = ShiftState::default();
        state.shift_history.clear();
        state.transactions.clear();
        state.next_order_number = 1;
        state.next_invoice_number = 1;
        state.next_split_bill_number = 1;
        state.next_shift_number = 1;

        let base_json =
            serde_json::to_string(&state).map_err(|e| PosError::Serialization(e.to_string()))?;

        let tx = self
            .conn
            .transaction()
            .map_err(|e| PosError::Database(e.to_string()))?;
        let deleted_tx = tx
            .execute("DELETE FROM transactions", [])
            .map_err(|e| PosError::Database(e.to_string()))?;
        let deleted_shifts = tx
            .execute("DELETE FROM shifts", [])
            .map_err(|e| PosError::Database(e.to_string()))?;
        tx.execute(
            "UPDATE app_state SET payload=?1, updated_at=CURRENT_TIMESTAMP WHERE id=1",
            params![base_json],
        )
        .map_err(|e| PosError::Database(e.to_string()))?;
        tx.commit().map_err(|e| PosError::Database(e.to_string()))?;

        self.known_transactions.clear();
        self.known_shifts.clear();
        Ok((deleted_tx, deleted_shifts))
    }
}

fn transaction_business_date(transaction: &TransactionRecord) -> String {
    if !transaction.date.is_empty() {
        transaction.date.clone()
    } else {
        transaction.timestamp.chars().take(10).collect()
    }
}

fn write_transaction_in_tx(
    conn: &Connection,
    transaction: &TransactionRecord,
    must_exist: bool,
) -> Result<(), PosError> {
    if transaction.id.is_empty() {
        return Err(PosError::Validation("ID transaksi tidak valid.".to_string()));
    }
    let bdate = transaction_business_date(transaction);
    let json = serde_json::to_string(transaction)
        .map_err(|e| PosError::Serialization(e.to_string()))?;
    if must_exist {
        let changes = conn
            .execute(
                "UPDATE transactions SET business_date=?1, payload=?2 WHERE id=?3",
                params![bdate, json, transaction.id],
            )
            .map_err(|e| PosError::Database(e.to_string()))?;
        if changes == 0 {
            return Err(PosError::Validation(
                "Transaksi tidak ditemukan.".to_string(),
            ));
        }
    } else {
        conn.execute(
            "INSERT OR REPLACE INTO transactions (id, business_date, payload) VALUES (?1, ?2, ?3)",
            params![transaction.id, bdate, json],
        )
        .map_err(|e| PosError::Database(e.to_string()))?;
    }
    Ok(())
}

fn write_state_in_tx(
    conn: &Connection,
    state: &AppState,
    replace_all: bool,
    known_transactions: &HashSet<String>,
    known_shifts: &HashSet<String>,
) -> Result<(Vec<String>, Vec<String>), PosError> {
    let mut base = state.clone();
    let transactions = std::mem::take(&mut base.transactions);
    if base.shift_history.len() > 30 {
        base.shift_history.truncate(30);
    }
    let base_json =
        serde_json::to_string(&base).map_err(|e| PosError::Serialization(e.to_string()))?;

    conn.execute(
        "INSERT INTO app_state (id, payload, updated_at) VALUES (1, ?1, CURRENT_TIMESTAMP)
         ON CONFLICT(id) DO UPDATE SET payload=excluded.payload, updated_at=CURRENT_TIMESTAMP",
        params![base_json],
    )
    .map_err(|e| PosError::Database(e.to_string()))?;

    if replace_all {
        conn.execute("DELETE FROM transactions", [])
            .map_err(|e| PosError::Database(e.to_string()))?;
        conn.execute("DELETE FROM shifts", [])
            .map_err(|e| PosError::Database(e.to_string()))?;
    }

    let mut inserted_txs = Vec::new();
    {
        let mut insert_tx = conn
            .prepare(
                "INSERT OR REPLACE INTO transactions (id, business_date, payload) VALUES (?1, ?2, ?3)",
            )
            .map_err(|e| PosError::Database(e.to_string()))?;
        for item in &transactions {
            if item.id.is_empty() || (!replace_all && known_transactions.contains(&item.id)) {
                continue;
            }
            let bdate = transaction_business_date(item);
            let json =
                serde_json::to_string(item).map_err(|e| PosError::Serialization(e.to_string()))?;
            insert_tx
                .execute(params![item.id, bdate, json])
                .map_err(|e| PosError::Database(e.to_string()))?;
            inserted_txs.push(item.id.clone());
        }
    }

    let mut inserted_shifts = Vec::new();
    {
        let mut insert_shift = conn
            .prepare("INSERT OR REPLACE INTO shifts (id, opened_at, payload) VALUES (?1, ?2, ?3)")
            .map_err(|e| PosError::Database(e.to_string()))?;
        for shift in &state.shift_history {
            if shift.id.is_empty() || (!replace_all && known_shifts.contains(&shift.id)) {
                continue;
            }
            let json =
                serde_json::to_string(shift).map_err(|e| PosError::Serialization(e.to_string()))?;
            insert_shift
                .execute(params![shift.id, shift.opened_at, json])
                .map_err(|e| PosError::Database(e.to_string()))?;
            inserted_shifts.push(shift.id.clone());
        }
    }

    Ok((inserted_txs, inserted_shifts))
}

fn push_id_search_filter(
    id_col: &str,
    date_col: Option<&str>,
    normalized: &str,
    where_parts: &mut Vec<String>,
    params: &mut Vec<SqlValue>,
) {
    let norm_id_expr = format!("REPLACE(REPLACE(UPPER({id_col}), '-', ''), ' ', '')");
    if let Some(dcol) = date_col.filter(|_| normalized.len() == 8 && normalized.chars().all(|c| c.is_ascii_digit())) {
        let date_str = format!(
            "{}-{}-{}",
            &normalized[0..4],
            &normalized[4..6],
            &normalized[6..8]
        );
        where_parts.push(format!("({dcol} = ? OR {norm_id_expr} LIKE ?)"));
        params.push(SqlValue::Text(date_str));
        params.push(SqlValue::Text(format!("%{normalized}%")));
    } else {
        where_parts.push(format!("{norm_id_expr} LIKE ?"));
        params.push(SqlValue::Text(format!("%{normalized}%")));
    }
}

fn prefix_month(value: &str) -> Option<String> {
    value.get(..7).map(str::to_string)
}

fn is_valid_month(value: &str) -> bool {
    let bytes = value.as_bytes();
    bytes.len() == 7
        && bytes[0..4].iter().all(|b| b.is_ascii_digit())
        && bytes[4] == b'-'
        && bytes[5..7].iter().all(|b| b.is_ascii_digit())
}

fn extract_year_month_from_search(search: &str) -> Option<String> {
    let digits: String = search.chars().filter(|c| c.is_ascii_digit()).collect();
    if digits.len() >= 8 {
        Some(format!("{}-{}", &digits[0..4], &digits[4..6]))
    } else {
        None
    }
}

