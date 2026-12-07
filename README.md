[![Release](https://img.shields.io/github/v/release/aichandroid/Streambert-Android?style=for-the-badge)](https://github.com/aichandroid/Streambert-Android/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/aichandroid/Streambert-Android/total?style=for-the-badge)](https://github.com/aichandroid/Streambert-Android/releases)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/aichandroid/Streambert-Android/releases/latest)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue?style=for-the-badge)](LICENSE)
[![Upstream Desktop](https://img.shields.io/badge/Desktop%20Source-truelockmc%2Fstreambert-181717?style=for-the-badge&logo=github)](https://github.com/truelockmc/streambert)

# Streambert Android

Aplikasi Android native yang dibangun dengan Kotlin, Jetpack Compose, dan Media3 ExoPlayer untuk menelusuri katalog, memutar secara hybrid, serta mengunduh film, serial TV, dan anime langsung dari perangkat Android tanpa iklan atau pelacak.

Proyek ini merupakan port Android native yang terinspirasi dan menjaga kompatibilitas data dengan aplikasi desktop sumber terbuka **[truelockmc/streambert](https://github.com/truelockmc/streambert)** ([mirror Codeberg](https://codeberg.org/truelockmc/streambert)).

> **Unduh APK Terbaru:** Kunjungi halaman [GitHub Releases](https://github.com/aichandroid/Streambert-Android/releases/latest) untuk mengunduh berkas `app-release.apk`.

---

## Fitur Utama

### 1. Pemutar Hybrid (ExoPlayer-First + WebView Sniffer & Fallback)
- **Media3 ExoPlayer Native**: Memutar stream `.m3u8` (HLS) dan `.mp4` secara native dengan dukungan pemilihan kualitas video, rasio aspek, kunci layar, Picture-in-Picture (PiP), serta kontrol gestur kecerahan/volume dan *double-tap seek*.
- **Headless Stream Sniffer & Failover**: `WebViewStreamSniffer` mengekstrak URL stream beserta header `Referer`/`User-Agent` secara otomatis di latar belakang, sementara `PersistentFailoverSourceCache` mencatat sumber yang sempat bermasalah agar pemutaran berikutnya lebih cepat.
- **Resolusi Anime Native**: `HiAnimeScraper` dan klien AniList (`AniListClient`) secara bawaan memutar film maupun serial anime melalui HiAnime (mode Sub/Dub) dilengkapi fallback DNS-over-HTTPS (`ResilientDns`) serta metadata relasi TMDB ke MAL/AniList.
- **Mode Fallback WebView Interaktif**: Jika stream langsung dilindungi tantangan atau belum terdeteksi, pemutar otomatis beralih ke `WebViewFallbackPlayer` lengkap dengan penyuntik skrip situs (`SiteTweaksRegistry`) dan pemblokiran popup.

### 2. Pemblokir Iklan & Pelacak Bawaan
- **Adblock Tingkat Jaringan & WebView**: `AdBlockRegistry` menyaring permintaan domain iklan dan pelacak pada sniffer, WebView fallback, dan pemutar trailer Invidious.
- **Statistik Pemblokiran Real-Time**: `BlockedStatsSheet` di halaman Settings menampilkan total permintaan terblokir pada sesi aktif maupun sepanjang waktu beserta 25 domain terbanyak.

### 3. Unduhan Offline & Pemutar Media Lokal
- **Media3 DownloadService**: Mengunduh video `.m3u8` dan `.mp4` di latar belakang melalui `ForegroundService` (`dataSync`) dengan dukungan header sumber, notifikasi progres real-time, aksi jeda/lanjutkan, serta hapus satuan atau hapus semua unduhan.
- **Pemutaran Mode Pesawat**: File hasil unduhan serta subtitle *sidecar* (termasuk pengunduhan otomatis subtitle bahasa Inggris dari sumber saat mengunduh video) tersimpan lokal di penyimpanan internal aplikasi dan dapat diputar penuh tanpa koneksi internet dengan resume posisi terakhir.
- **Pemindai Folder Lokal (SAF)**: Memindai berkas video lokal (`.mp4`, `.mkv`, `.webm`, `.mov`, `.avi`, `.m4v`, `.ts`, `.m2ts`) lewat Storage Access Framework (SAF) dan membaca durasi video via `MediaMetadataRetriever`.

### 4. Penjelajahan Katalog, Pencarian & Detail
- **Beranda Dinamis**: Menampilkan Hero Carousel, Trending Movies, Trending TV, Top Rated, Continue Watching, serta baris rekomendasi personal yang disusun dari maksimal 5 judul riwayat tonton 30 hari terakhir. Urutan dan visibilitas kelima baris Home dapat disesuaikan.
- **Pencarian & Riwayat**: Pencarian multi-tipe TMDB lengkap dengan riwayat kueri di Room Database.
- **Halaman Detail Kaya Informasi**: Menampilkan daftar musim dan episode, pemetaan Episode Groups, koleksi film, pemeran dan kru, serta pemutar trailer YouTube via instance Invidious dengan failover otomatis.

### 5. Subtitle & Kenyamanan Menonton
- **Pencarian Subtitle Eksternal**: Mendukung SubDL API (dengan ekstraktor ZIP anti *zip-bomb* berbatas dekompresi 10 MB) serta Wyzie sebagai fallback dengan filter bahasa dan penanda HI/AI.
- **AniSkip, Auto-Watched & Autoplay Next**: Tombol atau lewati otomatis intro/outro anime melalui AniSkip, penanda selesai tonton otomatis berdasarkan ambang detik sebelum akhir video, dan hitung mundur episode berikutnya.

### 6. Library & Kontrol Usia (Parental Control)
- **Library Terpadu**: Mengelola Watchlist (urutan manual naik/turun atau urut berdasarkan tanggal, judul, maupun rating), Continue Watching, dan Riwayat tonton dengan hapus per item atau hapus semua.
- **Filter Batas Usia 9 Negara**: `AgeRatingRepository` memetakan sertifikasi resmi untuk `US`, `DE`, `GB`, `FR`, `AU`, `NZ`, `BR`, `CA`, dan `JP`, menandai konten melampaui batas usia dengan lencana kunci, dan menyaringnya dari rekomendasi Home.

### 7. Pengaturan Lengkap, Backup JSON & Background Workers
- **Tampilan & Multi-Bahasa**: Tersedia 5 preset tema (Dark, AMOLED, Mocha, Slate, Light), 6 warna aksen, pengaturan skala font (`0.85x` sampai `1.30x`), mode ringkas (*compact mode*), kurangi animasi, bahasa antarmuka (`en`, `id`, bawaan bahasa Inggris) yang diterapkan penuh di seluruh layar serta `AppCompatDelegate.setApplicationLocales`, dan bahasa metadata TMDB yang otomatis membersihkan cache saat diganti.
- **Penyimpanan Kunci Terenkripsi**: Token TMDB, SubDL API key, dan Wyzie API key dienkripsi menggunakan Google Tink AEAD (`TinkSecureKeyStore`).
- **Backup & Restore JSON Kompatibel Desktop**: `BackupCodec` memakai skema `BACKUP_KEYS` yang identik (35 kunci) dengan [backup.js](https://github.com/truelockmc/streambert/blob/main/src/utils/backup.js) di versi desktop sehingga berkas backup JSON dapat ditukar lintas perangkat via SAF (tanpa menyertakan API key rahasia).
- **WorkManager Latar Belakang**: `ScheduledBackupWorker` menulis backup berkala (harian/mingguan/bulanan) ke folder SAF dan memangkas file lama sesuai `keepCount`; `NewEpisodeCheckWorker` memeriksa episode terbaru pada Watchlist setiap 12 jam dan mengirim notifikasi lokal.

---

## Perbandingan Versi Desktop vs Android

| Aspek | Streambert Desktop | Streambert Android |
| :--- | :--- | :--- |
| **Teknologi Inti** | Electron, React, Vite | Kotlin, Jetpack Compose, Material 3 |
| **Pemutar Video** | Chromium WebView + Embed | ExoPlayer-First (Media3) + WebView Sniffer & Fallback |
| **Unduhan Offline** | `vid-dl-cli` + `ffmpeg` | Media3 `DownloadService` + `HlsDownloader` native + Sidecar Subtitle |
| **Penyimpanan Data** | `localStorage` & IPC Electron | Room Database (SQLite v3), Preferences DataStore, Google Tink |
| **Skema Backup JSON** | `BACKUP_KEYS` (35 kunci) | `BackupCodec` 1:1 kompatibel 35 `BACKUP_KEYS` |
| **Tugas Latar Belakang** | Proses background Electron | AndroidX `WorkManager` (`ScheduledBackupWorker`, `NewEpisodeCheckWorker`) |
| **Sumber Proyek** | [truelockmc/streambert](https://github.com/truelockmc/streambert) | [aichandroid/Streambert-Android](https://github.com/aichandroid/Streambert-Android) |

---

## Persyaratan & Pemasangan (Pengguna)

### Persyaratan Sistem
- Perangkat Android dengan versi minimal **Android 8.0 Oreo (API 26)**.
- **TMDB API Read Access Token** gratis ([daftar / buat di TMDB Settings](https://www.themoviedb.org/settings/api)).
- Opsional: SubDL / Wyzie API key untuk memperluas sumber pencarian subtitle.

### Langkah Pemasangan
1. Unduh berkas `app-release.apk` dari halaman [Releases](https://github.com/aichandroid/Streambert-Android/releases/latest).
2. Buka berkas APK di perangkat Android dan izinkan pemasangan aplikasi dari sumber tersebut bila diminta oleh sistem.
3. Jalankan Streambert, masukkan **TMDB API Read Access Token** pada layar Setup awal (atau pilih lewati untuk mode offline bila hanya memutar unduhan/berkas lokal).

---

## Membangun dari Kode Sumber (Developer)

### Prasyarat Lingkungan Build
- **JDK 21**
- **Android SDK** (`compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`)

### Perintah Gradle
```bash
# Kloning repositori
git clone https://github.com/aichandroid/Streambert-Android.git
cd Streambert-Android

# Jalankan seluruh unit test (JVM)
./gradlew testDebugUnitTest

# Jalankan Android Lint
./gradlew lintDebug

# Bangun APK Debug
./gradlew assembleDebug

# Bangun APK Release (R8 minification + resource shrinking)
./gradlew assembleRelease
```

Keluaran APK berada di:
- Debug: `app/build/outputs/apk/debug/app-debug.apk`
- Release: `app/build/outputs/apk/release/app-release.apk`

#### Catatan Penandatanganan Release (`keystore.properties`)
Secara bawaan, build release memakai keystore debug sebagai fallback agar mudah diuji. Untuk memakai kunci signing produksi sendiri, buat berkas `keystore.properties` di root proyek (sudah diabaikan di `.gitignore`):

```properties
storeFile=/path/ke/release.keystore
storePassword=password-keystore
keyAlias=alias-kunci
keyPassword=password-kunci
```

---

## Struktur Proyek

```text
Streambert-Android
├── LICENSE
├── README.md
├── build.gradle.kts
├── settings.gradle.kts
├── gradle/
│   └── libs.versions.toml
└── app/
    ├── proguard-rules.pro
    ├── build.gradle.kts
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── res/                         # Resource & terjemahan (default en, values-id, values-de)
        │   └── java/com/streambert/android/
        │       ├── MainActivity.kt
        │       ├── StreambertApp.kt
        │       ├── core/
        │       │   ├── designsystem/        # Tema, warna aksen, palet
        │       │   ├── network/             # TmdbClient, AniListClient, AniSkipClient, AgeRatingRepository
        │       │   └── storage/             # Room DB v3, DAO, DataStore, TinkSecureKeyStore, BackupCodec
        │       ├── di/                      # AppContainer (dependency graph manual)
        │       ├── feature/
        │       │   ├── detail/              # Layar detail, episode group, trailer Invidious
        │       │   ├── downloads/           # DownloadService, DownloadManagerHolder, SAF LocalMediaScanner
        │       │   ├── home/                # Beranda & rekomendasi personal
        │       │   ├── library/             # Watchlist, Continue Watching, Riwayat
        │       │   ├── player/
        │       │   │   ├── adblock/         # AdBlockRegistry & BlockStatsTracker
        │       │   │   ├── fallback/        # WebViewFallbackPlayer & SiteTweaksRegistry
        │       │   │   ├── model/           # Model stream, matcher, konfigurasi WebView
        │       │   │   ├── sniff/           # WebViewStreamSniffer
        │       │   │   ├── source/          # PlayerSourceRegistry, ExternalIdResolver, HiAnimeScraper
        │       │   │   └── ui/              # Overlay kontrol ExoPlayer native
        │       │   ├── search/              # Layar pencarian & riwayat
        │       │   ├── settings/            # Layar pengaturan & BlockedStatsSheet
        │       │   ├── setup/               # Setup token TMDB awal
        │       │   └── subtitles/           # SubDL/Wyzie & ekstraktor ZIP aman
        │       ├── navigation/              # StreambertNavHost
        │       └── work/                    # ScheduledBackupWorker & NewEpisodeCheckWorker
        └── test/                            # 25 suite unit test JVM
```

---

## Sumber Upstream & Atribusi

- **Proyek Desktop Asli**: **[truelockmc/streambert](https://github.com/truelockmc/streambert)** ([Codeberg](https://codeberg.org/truelockmc/streambert)).
- **TMDB**: Produk ini menggunakan TMDB API tetapi tidak didukung atau disertifikasi oleh TMDB.
- **Layanan Komunitas & Pustaka Terbuka**: [AniList](https://anilist.co/), [AniSkip](https://aniskip.com/), [SubDL](https://subdl.com/), [Wyzie](https://sub.wyzie.io/), Invidious, AndroidX Media3, Room, WorkManager, Coil 3, dan Google Tink.

## Lisensi & Disclaimer Hukum

Perangkat lunak ini dirilis di bawah lisensi **GNU General Public License v3.0 ([GPL-3.0](LICENSE))**, selaras dengan proyek upstream [truelockmc/streambert](https://github.com/truelockmc/streambert). Setiap modifikasi atau turunan yang didistribusikan wajib tetap terbuka di bawah lisensi yang sama.

- Streambert Android tidak meng-host, menyimpan, atau mendistribusikan konten berhak cipta apa pun.
- Seluruh aliran media berasal dari penyedia pihak ketiga; aplikasi ini hanya bertindak sebagai agregator pencarian dan pemutar lokal.
- Pengguna bertanggung jawab penuh atas kepatuhan hukum yang berlaku di wilayah masing-masing dan dianjurkan mendukung kreator melalui saluran resmi.
- Aplikasi tidak mengumpulkan data telemetri terpusat; data preferensi, kunci API terenkripsi, dan riwayat tontonan hanya disimpan secara lokal di perangkat Anda.
