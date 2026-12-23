# OpenCode APK (Mandiri)

> Aplikasi Android **mandiri** untuk [OpenCode](https://opencode.ai): Bundel Bun + OpenCode langsung di dalam satu APK, menampilkan **WebUI OpenCode asli** dari server lokal, **tanpa Termux, tanpa API key, tanpa login**.
> Bukan produk resmi dari tim OpenCode dan tidak berafiliasi dengan mereka.

Install → buka → animasi loading fluid → langsung pakai **model gratis bawaan official OpenCode** (sama seperti menjalankan `opencode` biasa di Termux).

## Fitur

- **Satu APK, tanpa Termux & tanpa login**: runtime `bun` v1.5.0 (official static Android) + `opencode` v2.6.7 dibundel langsung; `libbun.so` dipasang di `nativeLibraryDir` agar bisa dieksekusi Android. Tidak butuh izin `RUN_COMMAND`, `allow-external-apps`, API key, atau Connect.
- **Model gratis official OpenCode**: config default memakai model `opencode/*` gratis tanpa provider custom. Pilihan Connect Mode & Model tersedia di ⚙.
- **WebUI OpenCode asli**: `opencode serve` lokal (`127.0.0.1`) ditampilkan di WebView dengan Basic auth otomatis — sidebar sesi, chat, tool, file picker, tampilan persis seperti OpenCode di browser.
- **Connect Mode Low / Medium / High** — preset model gratis + batas output:
  | Mode | Model default | Output tool |
  | --- | --- | --- |
  | Low | `opencode/hy4-flash-free` | 16 KB |
  | Medium | `opencode/mimo-v2.6-flash-free` | 50 KB |
  | High | `opencode/nemotron-3.5-super-vl-free` | 100 KB |
- **Pemilih Model**: 10 model gratis `opencode/*` atau default OpenCode.
- **Native Rust (`libocnative.so`)**: HTTP loopback & deteksi sesi aktif untuk notifikasi ditangani Rust (`opt-level="z"`, LTO, strip).
- **Animasi fluid** di layar loading (Canvas Bezier, berhenti otomatis saat tersembunyi & menghormati *Reduce animation* Android).
- **Notifikasi saat tugas selesai**: foreground service memantau `/api/session/active` lewat Rust; klik notifikasi membuka aplikasi.

## Persyaratan

- Android 7.0+ (API 24), **ARM64 (64-bit)**
- ± 200 MB ruang kosong untuk ekstrak runtime sekali (+ sesi/cache OpenCode)

## Build di GitHub Actions

Workflow `.github/workflows/build.yml` berjalan pada `push` ke `main` atau **Actions → Build & Upload APK → Run workflow**:

1. Unduh Bun official static Android & paket `opencode` Termux, pangkas file desktop/platform lain, rewrite path JS absolut ke relatif, kemas `opencode.pack`.
2. Kompilasi `libocnative.so` (Rust + NDK) untuk `arm64-v8a`.
3. Build `assembleRelease` (`extractNativeLibs=true`) dengan keystore sementara.
4. Upload APK ke **Pixeldrain** memakai GitHub Secret `PIXELDRAIN_API_KEY`, tampilkan tautan di *Actions run summary*, dan lampirkan sebagai artifact.

### Build terbaru (v2.6.1)

- **Pixeldrain:** https://pixeldrain.com/u/XU8JQeu2
- **Unduh langsung:** https://pixeldrain.com/api/file/XU8JQeu2
- **File:** `Opencode-apk-v2.6.1.apk` (~114 MB)
- **SHA-256:** `d419834eee6cf543cb141793a69921a07a078d44461ebf3a8f214ecea6de171b`

Perbaikan v2.6.1: status/dialog izin Shizuku lebih jelas (Minta Izin / Buka Shizuku), Mic mengambang otomatis menyalakan server OpenCode bila belum aktif + Toast/notification error saat gagal kirim.

Fitur v2.6.x:
- **🔌 ADB / Shizuku**: integrasi Shizuku API (`shell` UID, setara akses ADB seperti Shizuku/Brevent) — aktifkan sekali lewat Wireless debugging + aplikasi Shizuku, lalu Terminal 🐚 bisa menjalankan perintah `pm`, `am`, `settings put`, `input`, dll dengan izin shell.
- **🎤 Mic Mengambang**: tombol overlay yang bisa dipakai di luar aplikasi (butuh izin Overlay + Mic); ucapkan perintah → dikirim ke OpenCode / membuka app / `shell <cmd>` jika Shizuku aktif.
- **Mode Termux** (v2.5.0) + runtime mandiri, `pkg install` dengan dependency, header tipis, notifikasi, akses storage/screen/accessibility.

**Mode Termux (opsional):** di ⚙ aktifkan *Mode Termux*, jalankan `opencode serve --hostname 127.0.0.1 --port 4096` di Termux, lalu tempel baris `server password …`. Aplikasi terhubung lewat loopback `127.0.0.1` memakai `opencode.json`, paket, & sesi Termux kamu langsung (tanpa izin RUN_COMMAND). Matikan Mode Termux untuk kembali ke runtime mandiri bawaan APK.

Semua perbaikan dari laporan fix on-device sudah diport ke `app/src/main/assets/opencode-pkg.js` & `pkg-wrapper.sh`: dependency otomatis, remap path `data/data/com.termux/files/usr` → `$PREFIX`, tar GNU/pax, `.xz/.gz/.zst`, wrapper `git` + `GIT_*`/`SSL_CERT_*` yang dipulihkan otomatis, dan Terminal memakai `pkg` yang sama.

Fitur v2.3.x:
- **🐚 Terminal + `pkg install`**: unduh & pasang paket `.deb` dari repo Termux (`git`, `ripgrep`, `gh`, `curl`, dll) memakai `libbusybox.so`, lalu jalankan langsung (mis. `git status`, `gh auth login`) dengan `PREFIX`/`PATH` seperti Termux (`targetSdk 28` agar binary hasil install bisa dieksekusi).
- Auto-auth WebUI tanpa Pair, header tipis, tombol ⌨ Keyboard, 📋 Tempel, 🖥 Tangkap Layar realtime (`127.0.0.1:4101/latest.jpg` + `/control?tap=x,y` lewat Accessibility), 📁 Akses Storage, ♿ Aksesibilitas, dan izin lengkap.

Riwayat: v2.2.4 https://pixeldrain.com/u/rCYefufW · v2.2.0 https://pixeldrain.com/u/fMUZuFMK

## Lisensi

MIT — lihat [LICENSE](LICENSE).
