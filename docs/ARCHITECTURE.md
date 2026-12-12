# Arsitektur Anda POS Android

Sistem menggunakan pola **UI Native Tipis (Kotlin + Jetpack Compose)** dengan **Inti Bisnis & Persistensi di Rust** melalui UniFFI (`uniffi 0.28`). Pembagian ini meminimalkan konsumsi RAM dan memisahkan logika transaksi dari lapisan antarmuka sehingga hemat daya dan responsif di **SUNMI V2** (Cortex-A53 Quad-Core, 1 GB RAM, Android 7.1 API 24+).

## Diagram Aliran Data

```text
[Jetpack Compose Screens]
          │  (Aksi Pengguna & StateFlow<AppState>)
          ▼
[PosRepository.kt] ───(Dispatchers.IO)───▶ [UniFFI: PosEngine (Rust)]
          │                                       ├── logic.rs (Pajak, Diskon, Split Bill, RBAC, Struk)
          │                                       ├── db.rs (SQLite WAL, cache_size=-4000, Kueri SQL)
          │                                       ├── escpos.rs (ESC/POS 58/80mm & Raster GS v 0)
          │                                       └── excel.rs (rust_xlsxwriter 3-sheet OOXML)
          ▼
[PrinterManager.kt]
   ├── SunmiPrinterClient (AIDL InnerPrinterManager -> sendRAWData 4KB chunks)
   ├── BluetoothPrinterClient (SPP RFCOMM socket)
   └── TcpPrinterClient (Raw TCP Socket port 9100)
```

## Komponen Utama

### 1. Rust Core (`rust/anda-pos-core`)

- `models.rs`: Struktur `AppState`, `TransactionRecord`, `ShiftRecord`, `NativeReceipt`, dan DTO kueri berformat `camelCase` agar identik dengan JSON `resto-pos-electron`.
- `seed.rs`: Inisialisasi awal akun, role sistem (`owner`, `admin`, `cashier`), katalog bawaan dari `anda-pos-menu-2026-11-15.andamenu` (25 kategori, 118 produk termasuk Breakfast) beserta migrasi versi menu otomatis (`apply_bundled_menu_if_needed`), 12 meja, dan konfigurasi default printer 58 mm `sunmi_builtin`.
- `logic.rs`: Kalkulasi diskon item dan diskon pesanan, pembagian proporsional diskon nominal pada split bill, pemisahan DPP kena pajak vs bebas pajak, transfer meja, pembuatan struk (`build_native_receipt`), dan penguraian `.andamenu`.
- `db.rs`: Wrapper `rusqlite` dengan SQLite `WAL`, paginasi SQL `LIMIT/OFFSET` serta agregasi `SUM/CASE` langsung di mesin basis data agar memori tetap konstan walau transaksi mencapai puluhan ribu baris. Juga menjaga integritas backup/restore via SQLite Online Backup API dan `PRAGMA quick_check`.
- `escpos.rs`: Generator byte ESC/POS mendukung 58 mm (32/42 kolom) dan 80 mm (42/48 kolom), konversi logo & struk RGBA8888 menjadi paket raster `GS v 0` terpotong per 255 baris piksel.
- `excel.rs`: Menghasilkan file `.xlsx` 3 sheet murni di sisi native tanpa JVM POI/Apache XML bloat.
- `lib.rs`: Mengekspos `PosEngine` dengan penguncian `Mutex` yang aman ke Kotlin melalui makro `#[uniffi::export]`.

### 2. Aplikasi Android (`android/app`)

- **Target SDK & Optimasi Perangkat**: `minSdk = 24` (Android 7.1), `compileSdk = 36`, `targetSdk = 34`, menyertakan ABI `armeabi-v7a` dan `arm64-v8a`, serta mengaktifkan minifikasi R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) pada build rilis.
- **Tema Warm Editorial Hospitality** (`ui/theme/Theme.kt`): Menggunakan palet `#FCF9F0` / `#F3F1E8` (Warm Paper), `#163F31` (Brand Forest), `#F0A63B` (Sun Amber), font **EB Garamond** untuk tajuk dan **Manrope** berfitur `tnum` untuk seluruh angka Rupiah agar kolom rapi.
- **UI Adaptif**: Tata letak 1 kolom dengan dock ringkasan keranjang bawah untuk layar 360 dp SUNMI V2 dan tata letak 2 panel (katalog kiri, keranjang kanan) otomatis untuk tablet berorientasi lanskap (`>= 760 dp`).

