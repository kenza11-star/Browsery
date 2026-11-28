# Desain UI (Stage 17-20)

Status: IMPLEMENTED dan lolos CI di tiap tahap (unit test, assembleDebug, lint). Bukti terakhir: Stage 19 = commit 502ea14 (run 46126443842, success); Stage 20 = commit c35f1d5 (check-run 141160277340, success). **Belum dilihat/diukur di perangkat**: kehalusan animasi, FPS, memori/RAM, dan ada/tidaknya lag belum terverifikasi.

## Ada
- `ui/Glass.kt`: latar gradien, `glassSurface()` (rata di atas halaman web), `pressScale()`, `GlassAppRoot` (transisi halaman non-web; halaman web tidak dianimasikan).
- Wallpaper lokal (Pengaturan > Tampilan dan wallpaper): foto, GIF, video senyap berulang. Salinan privat di filesDir, tidak diunggah. Cairan 25/50/75% (uji unit memeriksa luas pita). GIF/video: isi pita tanpa blur.
- Bar atas/bawah di halaman web mengikuti warna tepi halaman (dari tangkapan piksel, bukan `theme-color`); satu nilai terang-gelap dipakai untuk kedua bar.
- Tema gelap situs diminta ke Gecko (hanya berlaku di situs yang mendukungnya). Mesin pencari: Google, DuckDuckGo, Brave, Bing, Ecosia, Startpage, Qwant, Yahoo, Yandex, Mojeek, kustom.
- Layar penuh buatan pengguna (Menu > Layar penuh), keluar lewat tombol/Back.
- Ekstensi: cari dan pasang dari addons.mozilla.org (hanya host AMO), dialog izin, aktif/nonaktif/hapus. Belum ada tombol/popup ekstensi di toolbar. Alur pasang AMO belum pernah dijalankan di perangkat.
- Authenticator (Menu, di bawah Situs desktop): TOTP RFC 6238 (SHA1/256/512, 6/8 digit), diuji dengan vektor RFC. Kunci dienkripsi AES-256-GCM dengan Android Keystore, hanya lokal (tanpa server, sinkronisasi, atau backup). Layar FLAG_SECURE; kode disalin ditandai sensitif. Belum ada pindai QR; bergantung pada jam perangkat. Menghapus data aplikasi menghapus akun.
- Memori: `onTrimMemory` melepas gambar mini (>=20) dan sesi Gecko tab latar normal (>=15, dimuat ulang dari URL). Efek nyata pada RAM belum diukur.
- Pintasan beranda: ikon situs diambil dari situs itu sendiri (HTTPS saja, `<link rel=icon>` lalu `/favicon.ico`), disimpan lokal di filesDir/favicons, tidak disinkronkan; situs yang hanya punya ikon SVG, http, atau gagal memakai huruf awal. Pengambilan ikon menghubungi situs tujuan (sama seperti mengunjunginya).
- Pengaturan dan Privasi memakai kartu kaca yang seragam (`ui/SettingsKit.kt`): segmen untuk pilihan pendek, daftar radio untuk cookie, dropdown untuk mesin pencari, baris aksi.

## Belum / batas
- Blur latar sungguhan di atas halaman web TIDAK mungkin (surface native Gecko).
- Fitur Brave yang butuh server Brave (Wallet/BAT, Leo, VPN, Talk) tidak mungkin. Grup tab, mode baca, blokir banner cookie, dan pemblokir iklan setara Brave Shields belum ada (uBlock Origin bisa dipasang sebagai ekstensi).
- Akun dan dialog Info situs masih gaya lama; Unduhan, Ekstensi, Riwayat, Bookmark belum diseragamkan ke SettingsKit.
- Menu belum memakai chevron/menu ringkas seperti mock.
- Tidak ada baseline profile/R8; penyebab lag belum diukur. Tidak ada metrik FPS/RAM yang diklaim. Penulisan ulang ke Rust tidak dilakukan (mesin Gecko sudah native; Kotlin bukan bottleneck yang terbukti).
