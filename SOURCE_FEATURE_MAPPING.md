# Pemetaan fitur dari proyek kamera-native.zip

Inventaris sumber HTML/JS:
- Mode: Video, Foto, Potret, Malam, Persegi.
- Filter: Asli, Vivid, Vivid Hangat, Vivid Dingin, Dramatic, Dramatic Hangat, Dramatic Dingin, Mono, Silvertone, Noir.
- Kontrol: Live, timer 3/10 detik, rasio 4:3/16:9/1:1, grid, zoom, resolusi, FPS, exposure, fokus, flash.
- Penyimpanan DCIM/Kamera, viewer hasil, dan Motion Photo berbasis XMP+MP4.

Status pada proyek native:
- CameraX native: preview, foto, video, switch kamera, zoom, tap-focus, flash, exposure, timer, rasio, grid.
- Live Photo: foto + klip MP4 pendek direkam dan dikemas sebagai satu JPEG dengan metadata XMP Motion Photo. Pemutaran tergantung kompatibilitas galeri.
- Liquid Glass: gaya native transparan/bergradasi, garis kaca, elevation dan blur dialog pada Android 12+.
- Filter: sepuluh pilihan, diterapkan ke hasil foto.
- Potret/Malam: efek software sederhana, bukan fitur kedalaman/multi-frame sesungguhnya.

Belum setara penuh dengan sumber:
- HEIF/HEIC, filter preview dan video, fokus manual slider, pemilihan FPS sensor, viewer internal, mode portrait-depth dan night computational asli, serta penyamaan visual piksel-per-piksel dengan desain iOS.
- Tidak ada klaim APK telah berhasil dibangun atau diuji di perangkat fisik.
