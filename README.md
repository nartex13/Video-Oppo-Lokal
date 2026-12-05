# Videos (Video Lokal)

Pemutar video offline yang ringan. Pengganti `com.coloros.video` (72 MB).

- Package: `id.lokal.videoplayer` (tidak bentrok dengan aplikasi bawaan)
- Tidak ada izin INTERNET, jadi tidak bisa online, tidak ada iklan, tidak bisa update sendiri
- Mesin pemutar LibVLC (codec lengkap: MKV, AVI, WMV, FLV, RMVB, TS, DTS, AC3, subtitle). Ukuran APK sekitar 10–15 MB, khusus HP 64-bit
- Android 11 ke atas

## Fitur
- Tab Videos / Folders / Playlists dan menu bawah Local / Me (meniru tampilan asli)
- Tombol pensil: pilih banyak video, lalu Semua / Playlist / Bagikan / Hapus
- Tombol titik tiga: urutkan (terbaru, nama, ukuran, durasi), muat ulang
- Tekan lama video: tambah ke playlist, bagikan, info, hapus
- Player: lanjut dari posisi terakhir, maju/mundur 10 detik (tombol atau ketuk 2x),
  geser kiri = kecerahan, geser kanan = volume, geser mendatar = loncat waktu,
  kecepatan 0.5x sampai 2x, putar layar, video sebelumnya/berikutnya
- Bisa dipilih sebagai "Buka dengan" dari File Manager

## Build lewat GitHub (tanpa install apa pun)
1. Buat repo baru di GitHub, lalu upload seluruh isi folder ini.
2. Buka tab **Actions**, tunggu workflow "Build APK" selesai (sekitar 3–5 menit).
3. Unduh artifact **VideoLokal-apk**, ekstrak, lalu install `app-release.apk` di HP.

## Build lewat Android Studio
1. File > Open > pilih folder `VideoLokal`, tunggu Gradle sync selesai.
2. Build > Build App Bundle(s) / APK(s) > Build APK(s).
3. APK ada di `app/build/outputs/apk/`.

## Catatan
- APK ditandatangani dengan debug key. Kalau build ulang di mesin lain lalu mau update,
  uninstall versi lama dulu (riwayat dan playlist ikut hilang).
- Pemutaran memakai decoder bawaan HP. Format umum (MP4, MKV, WebM, 3GP, H.264/H.265)
  aman. Audio langka seperti DTS/AC3 di sebagian MKV bisa tanpa suara, karena aplikasi
  asli menambal itu dengan FFmpeg (sekitar 10 MB).
