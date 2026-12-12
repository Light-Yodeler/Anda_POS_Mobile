# Katalog Fitur Anda POS Android

Dokumen ini merinci seluruh kapabilitas operasional yang diimplementasikan di inti Rust (`rust/anda-pos-core`) dan antarmuka Android (`android/app`).

## 1. Autentikasi & Kontrol Akses (RBAC)

- **Login Keypad PIN**: Pengguna aktif memilih akun staf lalu memasukkan PIN 4 hingga 8 digit. Validasi menggunakan hash SHA-256 yang kompatibel dengan seed awal (`Owner` default PIN `1234`, `Admin` default PIN `2345`, `Kasir 01` default PIN `3456`).
- **Role Bawaan & Role Kustom**: Sistem menyediakan role `owner`, `admin`, dan `cashier`, serta mendukung pembuatan/pengubahan role kustom dengan kombinasi hak akses (`pos`, `tables`, `kitchen`, `inventory`, `menu`, `tableManagement`, `users`, `shifts`, `reports`, `settings`, `voidTransactions`).
- **Aktivasi Akun & Ganti Pengguna**: Staf dapat berganti akun cepat tanpa menutup aplikasi.

## 2. Kasir POS, Keranjang, & Denah Meja

- **Mode Pesanan**: `Dine In` per meja (`table:<id>`) dan `Takeaway` (`takeaway`).
- **Pencarian & Filter Kategori**: Pencarian menu instan dwibahasa (Indonesia / Inggris), filter kategori di Kasir maupun Kelola Menu, serta validasi duplikat nama kategori disertai notifikasi status.
- **Pelacakan Stok Real-Time**: Menghitung stok gudang dikurangi porsi yang sedang dipesan di keranjang utama maupun split bill seluruh meja; mendukung produk stok tak terbatas (`unlimitedStock`).
- **Item Tambahan (Miscellaneous)**: Menambahkan item manual di luar katalog dengan nama, harga, kuantitas, dan status kena pajak.
- **Diskon & Pajak Proporsional**: Mendukung preset diskon persentase maupun nominal tetap (per item dan per pesanan) serta pemisahan item kena pajak dan bebas pajak.
- **Denah & Pindah Meja**: Menampilkan meja tersedia vs terisi, penanda meja yang sedang aktif di Kasir, serta fitur pindah meja (`transfer_table`) ke meja terdaftar maupun kode meja kustom yang memindahkan item keranjang, split bill, ID pesanan, metadata, dan tiket dapur.

## 3. Split Bill & Pembayaran

- **Alokasi Porsi Split Bill**: Kasir dapat memindahkan porsi per item ke tagihan tamu baru atau tagihan tersimpan sambil memantau sisa porsi pesanan utama secara langsung, memberi label khusus, mengembalikan item/keseluruhan bill ke keranjang utama, atau menagih tiap split bill secara terpisah.
- **Unpaid Bill Preview**: Membuat pratinjau struk resmi berstatus `UNPAID` sebelum tamu membayar.
- **Pembayaran Multi-Metode**:
  - **Tunai**: Uang Pas, tombol cepat `+100` sampai `+100.000`, serta kalkulasi kembalian otomatis.
  - **Kartu**: Pencatatan nomor referensi / EDC opsional.
  - **QRIS**: Konfirmasi lunas non-tunai.
- **Pratinjau Struk & Salinan**: Berpindah antara `Salinan Tamu` dan `Salinan Resto` sebelum mengirim cetak ke printer thermal.

## 4. Printer Thermal (SUNMI V2, Bluetooth, Wi-Fi/LAN)

- **SUNMI V2 Built-in 58 mm**: Integrasi langsung melalui `InnerPrinterManager` (`com.sunmi:printerlibrary:1.0.24`) dan `sendRAWData` dengan pengiriman bertahap 1 KB, pengaturan jarak feed akhir (`2/3/4/6` baris, default `3` baris), dan pemantauan status kertas/overheat/cover.
- **Bluetooth Classic SPP & Wi-Fi/LAN TCP 9100**: Mendukung pemindai perangkat paired Bluetooth SPP (`00001101-0000-1000-8000-00805F9B34FB`) serta printer jaringan IP:Port untuk kertas 58 mm (32/42 kolom) dan 80 mm (42/48 kolom).
- **Mode Cetak Teks & Raster**: Mendukung perintah ESC/POS native maupun rendering bitmap monokrom (`GS v 0`) lengkap dengan logo merek toko.

## 5. Dapur, Shift, Laporan, & Portabilitas Data

- **Tampilan Dapur**: Daftar tiket berstatus `cooking` dan `ready` (dapat diaktifkan/nonaktifkan dari Pengaturan).
- **Manajemen Shift**: Buka shift dengan saran nama otomatis (Shift Pagi/Siang/Malam) dan modal awal, dasbor transaksi aktif langsung, penutupan shift dengan perhitungan `expectedCash` vs `closingCash`, serta riwayat shift terpaginasi dengan pencarian ID.
- **Laporan & Audit Pajak**: Filter rentang tanggal, metode bayar, kasir, dan pencarian nomor invoice (`INV-...`); grafik batang pendapatan harian; ringkasan DPP kena pajak, bebas pajak, dan PPN; daftar transaksi terpaginasi (25/50/100 baris per halaman); **Void Transaksi** berotorisasi PIN Owner/Admin yang memulihkan stok otomatis; serta **Ekspor Excel `.xlsx` 3 lembar kerja** (`Ringkasan`, `Detail Transaksi`, `Rekap Item`).
- **Backup & Restore**: Ekspor/impor penuh database SQLite aplikasi (dengan verifikasi `PRAGMA quick_check`), ekspor/impor katalog `.andamenu` JSON, serta reset riwayat transaksi/shift khusus Owner.
