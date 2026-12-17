# Kamera Native (CameraX)

Project Android Kotlin native — tidak memakai WebView/HTML. Basis ini menyediakan:
- Preview kamera native dengan CameraX
- Foto JPEG ke `DCIM/KameraNative`
- Rekam video MP4 ke `DCIM/KameraNative`
- Kamera depan/belakang
- Zoom dengan batas kemampuan perangkat
- Torch/flash dan tap-to-focus
- Pemilihan kualitas video tertinggi yang didukung perangkat
- GitHub Actions untuk build APK

## Build lokal
Buka folder ini melalui Android Studio (JDK 17), tunggu Gradle Sync, lalu jalankan `assembleDebug`.

## Build lewat GitHub
1. Buat repository baru di GitHub.
2. Upload seluruh isi folder project ini (folder `app`, `.github`, `build.gradle`, `settings.gradle`, dan `gradle.properties`) ke root repository.
3. Buka tab **Actions**.
4. Pilih workflow **Build APK** lalu klik **Run workflow** (atau push commit).
5. Setelah selesai, buka hasil run dan unduh artifact **KameraNative-debug-apk**.

## Catatan penting tentang kesetaraan fitur
Ini adalah fondasi aplikasi kamera native yang benar-benar memakai CameraX, bukan konversi penuh semua fitur dari aplikasi WebView asal. Fitur lanjutan seperti Motion Photo satu-file, filter foto/video, mode malam komputasional, portrait/depth, grid/level, timer, exposure slider, HEIF, serta seluruh panel Liquid Glass belum dimigrasikan. Saya sengaja mencantumkannya agar tidak diklaim sudah berfungsi. Kualitas/zoom juga bergantung kemampuan kamera perangkat.
