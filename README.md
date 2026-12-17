# Kamera Native — Android Kotlin + CameraX

Aplikasi menggunakan UI Android native dan CameraX. Tidak memakai WebView, HTML, atau JavaScript runtime.

## Implementasi dalam proyek
- Preview kamera native, kamera depan/belakang.
- Foto JPEG dan video MP4 ke `DCIM/Kamera`.
- Live Photo: CameraX merekam klip singkat bersamaan dengan foto, lalu menggabungkan MP4 ke satu JPEG dengan metadata XMP Motion Photo (GCamera MicroVideoOffset).
- Tombol/panel native dengan gaya kaca transparan, gradasi, outline, elevation, dan blur di dialog pada Android 12+.
- Zoom yang dibatasi kemampuan perangkat, tap-to-focus, torch/flash, exposure.
- Timer 3 dan 10 detik, rasio 4:3/16:9/1:1, grid 3x3.
- Sepuluh filter foto.
- Mode Video, Foto, Potret, Malam, Persegi.
- Pilihan target kualitas video melalui CameraX.

## Catatan kompatibilitas dan batasan
- Motion Photo disimpan sebagai satu file JPEG dengan MP4 terlampir dan metadata XMP gaya Google Camera. Tidak semua aplikasi galeri Android menampilkan animasi Motion Photo; kompatibilitas perlu diuji pada perangkat/galeri tujuan.
- Liquid Glass di sini adalah pendekatan native (transparansi, gradasi, stroke, elevation, blur pada dialog Android 12+), bukan replika piksel-per-piksel antarmuka iOS.
- Mode Potret dan Malam adalah efek software sederhana, bukan segmentasi kedalaman atau computational photography multi-frame.
- Filter diterapkan pada hasil foto, belum pada preview/rekaman video.
- HEIF/HEIC, penguncian FPS sensor secara manual, viewer internal, dan fokus manual slider belum tersedia.
- Kualitas video, zoom, flash, exposure, dan dukungan simultan foto+video mengikuti kemampuan perangkat.
- Proyek belum dapat saya build atau uji pada perangkat fisik dalam sesi ini. Jalankan GitHub Actions untuk mengetahui hasil build sebenarnya.

## Build dengan GitHub Actions
1. Buat repository GitHub baru.
2. Upload **isi folder proyek ini** ke root repository (`app`, `.github`, `build.gradle`, `settings.gradle`, `gradle.properties`, dan README).
3. Buka tab **Actions**.
4. Pilih workflow **Build APK** lalu klik **Run workflow**.
5. Setelah selesai, buka hasil run dan unduh artifact **KameraNative-debug-apk**.
6. Instal APK debug pada Android dan izinkan akses kamera/mikrofon bila diminta.

## Build lokal
Buka folder proyek di Android Studio dengan JDK 17, tunggu Gradle Sync, lalu jalankan `assembleDebug`.
