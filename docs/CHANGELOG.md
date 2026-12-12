# Changelog Anda POS Android

Semua perubahan signifikan pada proyek ini dicatat dalam berkas ini. Format mengikuti [Keep a Changelog](https://keepachangelog.com/id-ID/1.1.0/) dan [Semantic Versioning](https://semver.org/).

## [Unreleased]

- Perbaikan temuan audit tingkat *Medium*:
  - Pembatasan `FileProvider` pada [file_paths.xml](../android/app/src/main/res/xml/file_paths.xml) hanya ke `cache-path` (`exports`), penghapusan fitur `cli` `uniffi` di `anda-pos-core/Cargo.toml`, serta penghapusan path lokal *hardcoded* pada `parity_tests.rs`.
  - Pemulihan salinan cadangan dan rekoneksi SQLite pada kegagalan `restore_from` (`db.rs`), propagasi error `rust_xlsxwriter` tanpa `.ok()` (`excel.rs`), pencegahan bentrok ID pada `parse_andamenu_json` (`logic.rs`), `add_miscellaneous_item`, dan `save_role`, sinkronisasi edit menu ke `split_bills`, validasi `is_finite()` pada input numerik FFI (`lib.rs`), serta batas panjang kolom `format_receipt_row` (`escpos.rs`).
  - Perbaikan Android pada ekstraksi pesan `PosCoreException` tanpa awalan `msg=` (`PosRepository`), rendering bitmap struk di `Dispatchers.Default` (`PrinterManager`), decoding logo berbasis stream dua tahap (`FileExportHelper`), validasi port eksplisit `TcpPrinterClient`, delay korutin yang dapat dibatalkan di `BluetoothPrinterClient`, pemeriksaan hasil `setOrderContext` pada `onSelectTableToPos` (`MainActivity`), tampilan meja kustom di picker `PosScreen`, `verticalScroll` dialog 360 dp (`PosScreen`, `ReportsScreen`, `UsersRolesScreen`), serta `Modifier.weight(1f)` pada baris judul/label layar sempit.
- Perbaikan temuan audit keamanan & keandalan tingkat *High*:
  - Penegakan hak akses RBAC (`can_access`) langsung di `PosEngine` (`lib.rs`) untuk endpoint laporan, ekspor Excel, kategori, produk/stok, meja, pengguna/role, pengaturan, backup/restore, serta ekspor menu.
  - Transaksi SQLite atomik tunggal untuk `complete_payment` dan `void_transaction` (`persist_transaction_and_state`) dengan *rollback* memori otomatis, validasi `is_finite()` pada nominal tunai (`logic.rs`), serta penundaan pembaruan cache `known_transactions`/`known_shifts` hingga `tx.commit()` berhasil (`db.rs`).
  - Perbaikan pencarian kueri SQL pada ID bertanda hubung (`INV-...`, `SHF-...`), pembatasan indeks tanggal yang aman terhadap UTF-8 (`db.rs`), serialisasi `Mutex` dan propagasi `CancellationException` di `PosRepository`, perlindungan koneksi awal pada `SunmiPrinterClient.sendRawEscPos`, serta perbaikan sinkronisasi/validasi state di UI `InventoryScreen`, `PaymentScreen`, `SettingsScreen`, `SplitBillScreen`, dan `UsersRolesScreen`.
- Penambahan informasi tanggal, bulan, dan tahun periode data (`Periode data` / `Data period`) pada kartu `Ringkasan Akuntansi & Pajak` / `Accounting & Tax Summary`, didukung kolom `minDate`/`maxDate` dari kueri ringkasan SQLite di `db.rs`.
- Lokalisasi penuh seluruh label struk/bill pada `build_native_receipt` dan `build_provisional_unpaid_bill` (`CLOSED BILL`/`UNPAID BILL`, `RESTAURANT COPY`, `Person`, `Taxable amount`, `Cash tendered`, `Change`, `Cashier`, `Thank you`, serta label pembayaran dinamis) agar mengikuti bahasa Inggris saat aplikasi diset ke `en`.
- Penambahan 5 kategori Breakfast (`Breakfast - Pancake`, `Breakfast - Jaffle`, `Breakfast - Omelet`, `Breakfast - Fresh Fruit`, `Breakfast - Coffee & Tea`) beserta 16 item menu breakfast ke `anda-pos-menu-2026-11-15.andamenu` (total 25 kategori, 118 produk) dengan pembaruan `BUNDLED_MENU_VERSION` agar sinkron otomatis ke database aktif.
- Validasi duplikat kategori (case-insensitive) saat membuat/mengubah kategori, daftar kategori tersusun di dialog & strip filter `MenuManagementScreen`, serta umpan balik sukses/gagal langsung di dialog kategori dan Snackbar.
- Penghapusan seluruh ikon/emoji dekoratif di antarmuka Android sesuai panduan `antislop-ui` dan `antislop-copywriting`, termasuk penghilangan kolom input ikon pada form menu.
- Tampilan pengurangan sisa porsi pada pesanan utama secara langsung (*live*) selama alokasi di layar Split Bill.
- Penurunan default jarak feed kertas akhir sebelum potong (`cut_feed_lines`) dari 8 baris menjadi 3 baris (termasuk migrasi satu kali untuk database aktif serta rentang `2..=12` baris di `escpos.rs` dan pilihan `2/3/4/6` baris di layar Pengaturan).
- Sinkronisasi fitur pindah meja antara Kasir dan Menu Meja: dukungan pindah ke meja tujuan kustom (mis. `M22`), perbaikan ubah kode meja pada `save_table`, serta akses tombol `Pindah Meja` dan pengingat di modal `Pilih Meja`.
- Penggantian menu bawaan default (`seed_state`) serta migrasi satu kali database aktif dengan `anda-pos-menu-2026-11-15.andamenu` (20 kategori, 102 produk).
- Penyelarasan route `"shift"` dan `"menuManagement"` di navigation drawer, top bar, dan akses role agar layar Shift Kasir serta Kelola Menu tampil sesuai hak akses Rust Core.
- Perbaikan payload `buildTestReceiptModel` / `buildTestEscposBytes`, penyetelan dot-budget ESC/POS 58 mm (`ESC SP 0` agar 32 kolom muat dalam 384 dot pada SUNMI V2 tanpa membungkus ke bawah), serta pemakaian `SunmiPrinterService.printBitmap` + chunk sequential 1 KB pada `SunmiPrinterClient`.
- Penggantian font variabel ke TTF statis (`eb_garamond_*`, `manrope_*`) dengan `noCompress` untuk kompatibilitas Android 7.1.1 (API 25).

## [1.14.1] - 2026-11-14

### Ditambahkan
- Workspace Rust `rust/anda-pos-core` dan `rust/uniffi-bindgen` yang mengimplementasikan paritas logika POS `resto-pos-electron` v1.14.1.
- Dukungan penuh skema SQLite kompatibel (`app_state`, `transactions`, `shifts`) dalam mode WAL dengan kueri terpaginasi serta API backup/restore.
- Generator ESC/POS 58 mm / 80 mm, konverter raster RGBA ke `GS v 0`, dan pembuat laporan Excel `.xlsx` 3 lembar kerja di Rust.
- Proyek Android Jetpack Compose (`android/app`) bertema Warm Editorial Hospitality (EB Garamond + Manrope tabular) dengan dukungan adaptif 360 dp SUNMI V2 dan tablet lanskap.
- Klien printer terpadu (`PrinterManager`) untuk printer internal SUNMI V2 via AIDL (`com.sunmi:printerlibrary:1.0.24`), Bluetooth Classic SPP, dan Wi-Fi/LAN TCP 9100.
- Dokumentasi awal `README.md`, `docs/FEATURES.md`, dan `docs/ARCHITECTURE.md`.
