# Anda POS Android (Rust Core)

Aplikasi kasir (Point of Sale) Android offline untuk perangkat **SUNMI V2** (Android 7.1, 1 GB RAM, printer thermal 58 mm) dan tablet Android. Sistem ini menggabungkan UI native **Jetpack Compose** dengan inti logika bisnis, SQLite, ESC/POS, dan generator Excel `.xlsx` yang ditulis menggunakan **Rust** melalui **UniFFI**.

Seluruh alur operasional, skema SQLite (tabel `app_state`, `transactions`, `shifts` pada berkas database aplikasi), dan format ekspor menu (`.andamenu`) menjaga kompatibilitas dua arah dengan `resto-pos-electron` (v1.14.1).

## Fitur Utama

- **100% Offline & Ringan**: Tanpa ketergantungan server, tanpa layanan latar belakang berat, dan berjalan nyaman di perangkat 1 GB RAM.
- **Kasir POS & Denah Meja**: Mode Dine In dan Takeaway, pemilihan pelayan, pindah meja, item tambahan (Miscellaneous), diskon per item dan per pesanan, pajak proporsional serta item bebas pajak.
- **Split Bill Fleksibel**: Alokasi porsi per item ke beberapa tagihan tersimpan, pengembalian item/bill, pratinjau Unpaid Bill, dan pembayaran terpisah per tagihan.
- **Pembayaran Tunai, Kartu, QRIS**: Tombol pecahan Rupiah cepat (Uang Pas hingga +100.000), hitung kembalian otomatis, referensi EDC, serta pratinjau struk Salinan Tamu / Salinan Resto.
- **Printer Thermal Bawaan SUNMI V2 & Eksternal**: Mendukung printer internal SUNMI 58 mm melalui AIDL (`com.sunmi:printerlibrary`), Bluetooth Classic SPP, dan Wi-Fi/LAN TCP port 9100 dalam mode teks ESC/POS (32/42/48 kolom) maupun raster.
- **Shift, Laporan, Void, & Ekspor Excel**: Rekonsiliasi laci kas buka/tutup shift, riwayat transaksi terpaginasi berbasis SQL, pembatalan (Void) dengan otorisasi PIN Owner/Admin dan pemulihan stok, serta ekspor laporan `.xlsx` 3 lembar kerja langsung dari Rust.
- **Manajemen Menu, Inventori, Staf, & Role Kustom**: Pengaturan menu dwibahasa ID/EN, stok tak terbatas, hak akses RBAC granular, serta ekspor/impor `.db` dan `.andamenu`.

Lihat daftar lengkap fitur pada [docs/FEATURES.md](docs/FEATURES.md) dan rincian teknis pada [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Struktur Proyek

```text
anda_post_rust_android/
├── rust/
│   ├── Cargo.toml
│   ├── anda-pos-core/        # Inti bisnis, SQLite, ESC/POS, Excel, UniFFI
│   └── uniffi-bindgen/       # Generator binding Kotlin dari libanda_pos_core
├── android/
│   ├── app/src/main/java/    # UI Jetpack Compose, Repository, Printer Manager
│   └── app/src/main/jniLibs/ # Library native libanda_pos_core.so (ARM32/ARM64)
├── scripts/
│   └── build-rust-android.sh # Skrip kompilasi Rust NDK dan generasi Kotlin UniFFI
└── docs/                     # Dokumentasi fitur, arsitektur, dan changelog
```

## Cara Build dari Sumber

1. Jalankan pengujian inti Rust:
   ```bash
   cd rust && cargo test --workspace
   ```
2. Kompilasi library native Android (`armeabi-v7a` dan `arm64-v8a`) serta perbarui binding Kotlin UniFFI:
   ```bash
   ./scripts/build-rust-android.sh
   ```
3. Bangun APK Android (Debug atau Release):
   ```bash
   cd android && ./gradlew assembleDebug
   ```
