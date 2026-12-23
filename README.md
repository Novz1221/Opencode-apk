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

### Build terbaru (v2.4.1 — pkg install stabil)

- **Pixeldrain:** https://pixeldrain.com/u/nRioSiQe
- **Unduh langsung:** https://pixeldrain.com/api/file/nRioSiQe
- **File:** `Opencode-apk-v2.4.1.apk` (~114 MB, `xz`/`liblzma` + alias SONAME `liblzma.so.5`, parser `ar` & `tar` langsung)
- **SHA-256:** `803c3dc3cf5d92264f2984e30a052b9655aa9a8e12713344cf608b3d1e3c6ca7`

Fitur v2.3.x:
- **🐚 Terminal + `pkg install`**: unduh & pasang paket `.deb` dari repo Termux (`git`, `ripgrep`, `gh`, `curl`, dll) memakai `libbusybox.so`, lalu jalankan langsung (mis. `git status`, `gh auth login`) dengan `PREFIX`/`PATH` seperti Termux (`targetSdk 28` agar binary hasil install bisa dieksekusi).
- Auto-auth WebUI tanpa Pair, header tipis, tombol ⌨ Keyboard, 📋 Tempel, 🖥 Tangkap Layar realtime (`127.0.0.1:4101/latest.jpg` + `/control?tap=x,y` lewat Accessibility), 📁 Akses Storage, ♿ Aksesibilitas, dan izin lengkap.

Riwayat: v2.2.4 https://pixeldrain.com/u/rCYefufW · v2.2.0 https://pixeldrain.com/u/fMUZuFMK

## Lisensi

MIT — lihat [LICENSE](LICENSE).
