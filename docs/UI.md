# Desain UI (Stage 17-22)

Status: IMPLEMENTED dan lolos CI di tiap tahap (unit test, assembleDebug, lint). Bukti: Stage 19 = commit 502ea14 (run 46126443842); Stage 20 = c35f1d5; Stage 21 = 2f30f02 (run 46225034279); Stage 22 = e02980f (run 46225893037), semuanya success. **Belum dilihat/diukur di perangkat**: kehalusan animasi, FPS, memori/RAM, dan ada/tidaknya lag belum terverifikasi.

## Ada
- `ui/Glass.kt`: latar gradien, `glassSurface()` (rata di atas halaman web), `pressScale()`, `GlassAppRoot` (transisi halaman non-web; halaman web tidak dianimasikan).
- Wallpaper lokal (Pengaturan > Tampilan dan wallpaper): foto, GIF, video senyap berulang. Salinan privat di filesDir, tidak diunggah. Cairan 25/50/75% (uji unit memeriksa luas pita). GIF/video: isi pita tanpa blur.
- Bar atas/bawah di halaman web mengikuti warna tepi halaman (dari tangkapan piksel, bukan `theme-color`); satu nilai terang-gelap dipakai untuk kedua bar.
- Tema gelap situs diminta ke Gecko (hanya berlaku di situs yang mendukungnya). Mesin pencari: Google, DuckDuckGo, Brave, Bing, Ecosia, Startpage, Qwant, Yahoo, Yandex, Mojeek, kustom.
- Layar penuh buatan pengguna (Menu > Layar penuh), keluar lewat tombol/Back.
- Ekstensi: cari dan pasang dari addons.mozilla.org (hanya host AMO), dialog izin, aktif/nonaktif/hapus. Belum ada tombol/popup ekstensi di toolbar. Alur pasang AMO belum pernah dijalankan di perangkat.
- Authenticator (Menu, di bawah Situs desktop): TOTP RFC 6238 (SHA1/256/512, 6/8 digit), diuji dengan vektor RFC. Kunci dienkripsi AES-256-GCM dengan Android Keystore, hanya lokal (tanpa server, sinkronisasi, atau backup). Layar FLAG_SECURE; kode disalin ditandai sensitif. Bergantung pada jam perangkat. Menghapus data aplikasi menghapus akun.
- Pindai QR Authenticator: kamera (CameraX + ZXing core) atau dari gambar galeri; dibaca sepenuhnya di perangkat, gambar tidak disimpan/dikirim. Dekoder diuji unit (QR dirender lalu dibaca, QR terbalik, frame YUV dengan stride). Alur kamera dan izin CAMERA belum pernah dijalankan di perangkat.
- Memori: `onTrimMemory` melepas gambar mini (>=20) dan sesi Gecko tab latar normal (>=15, dimuat ulang dari URL). Efek nyata pada RAM belum diukur.
- Pintasan beranda: ikon situs diambil dari situs itu sendiri (HTTPS saja, `<link rel=icon>` lalu `/favicon.ico`), disimpan lokal di filesDir/favicons, tidak disinkronkan; situs yang hanya punya ikon SVG, http, atau gagal memakai huruf awal. Pengambilan ikon menghubungi situs tujuan (sama seperti mengunjunginya).
- Pengaturan, Privasi, Akun, Unduhan, dan dialog Info situs memakai kartu kaca yang seragam (`ui/SettingsKit.kt`): segmen untuk pilihan pendek, daftar radio untuk cookie, dropdown untuk mesin pencari, baris aksi. Riwayat, Bookmark, dan Ekstensi sudah berkartu kaca sebelumnya.

## Belum / batas
- Blur latar sungguhan di atas halaman web TIDAK mungkin (surface native Gecko).
- Fitur Brave yang butuh server Brave (Wallet/BAT, Leo, VPN, Talk) tidak mungkin. Grup tab, mode baca, blokir banner cookie, dan pemblokir iklan setara Brave Shields belum ada (uBlock Origin bisa dipasang sebagai ekstensi).
- Menu belum memakai chevron/menu ringkas seperti mock.
- Tidak ada baseline profile/R8 (R8 belum diuji bersama GeckoView); penyebab lag belum diukur. Tidak ada metrik FPS/RAM yang diklaim. Penulisan ulang ke Rust tidak dilakukan (mesin Gecko sudah native; Kotlin bukan bottleneck yang terbukti).
