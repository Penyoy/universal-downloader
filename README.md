# UniDown

Downloader video dan musik untuk Android 7+ dengan antarmuka neumorphism.
Mendukung YouTube, TikTok, dan Instagram, dengan output video MP4 atau audio
MP3/M4A.

## Fitur

- Unduh video MP4 dengan pilihan kualitas (Terbaik, 1080p, 720p, 480p).
- Ekstrak audio ke MP3 atau M4A.
- Simpan otomatis ke folder `Downloads/UniDown`.
- Riwayat unduhan: buka, bagikan, dan hapus file.
- Mesin yt-dlp + FFmpeg berjalan sepenuhnya di perangkat dan bisa diperbarui.
- Antarmuka Bahasa Indonesia bergaya neumorphism terang.

## Build

Proyek ini sengaja dibangun tanpa toolchain lokal. Semua APK dibuat oleh
GitHub Actions:

1. Setiap push ke `main` menjalankan workflow **Build UniDown APK**.
2. Workflow memakai JDK 17 dan Gradle 8.9.
3. APK yang dihasilkan: `arm64-v8a`, `armeabi-v7a`, dan universal.
4. Rilis GitHub `v1.0.<run_number>` dibuat otomatis beserta artifact APK.

Build manual melalui tab **Actions** → **Build UniDown APK** → **Run workflow**.

## Tanda tangan

APK rilis ditandatangani dengan keystore tetap di `keystore/unidown.p12`
(alias `unidown`) agar pembaruan dapat dipasang di atas versi sebelumnya.
Karena keystore disimpan di repositori publik, kunci ini hanya cocok untuk
distribusi pribadi; jangan gunakan untuk aplikasi komersial.

## Kredit

Dibangun dengan [yt-dlp](https://github.com/yt-dlp/yt-dlp),
[youtubedl-android](https://github.com/yausername/youtubedl-android),
FFmpeg, AndroidX, Material Components, dan Glide.

UniDown tidak berafiliasi dengan YouTube, TikTok, atau Instagram. Gunakan
aplikasi ini hanya untuk konten yang Anda berhak akses dan patuhi hak cipta
serta ketentuan layanan masing-masing platform.
