# OpenCode APK (Mandiri)

> Aplikasi Android **mandiri** untuk [OpenCode](https://opencode.ai): Bundel Bun + OpenCode langsung di dalam satu APK, UI chat native bergaya WebUI OpenCode, **tanpa Termux dan tanpa WebView**.
> Bukan produk resmi dari tim OpenCode dan tidak berafiliasi dengan mereka.

Install → buka → langsung masuk chat memakai Connect / provider bawaan OpenCode (tanpa menu awal isi API key). API key custom bisa diisi nanti lewat ⚙ kalau mau pakai provider OpenAI-compatible. Ringan saat dipakai (tanpa render JS/WebView), notifikasi muncul saat tugas selesai.

## Fitur

- **Satu APK, tanpa Termux**: runtime `bun` v1.5.0 + `opencode` v2.6.7 (sudah dipangkas dari file desktop/platform lain) + library ICU dibundel di aset, diekstrak sekali ke penyimpanan aplikasi pada peluncuran pertama. Tidak butuh izin `RUN_COMMAND`, `allow-external-apps`, atau *Draw over other apps*.
- **UI chat native bergaya OpenCode WebUI**: tema gelap, sidebar sesi (＋ sesi baru, tahan-lama untuk hapus), bubble pesan user/asisten, indikator *"OpenCode sedang bekerja…"*, chip model & connect mode, input multi-baris. Tanpa WebView → hemat RAM/CPU/baterai.
- **Tanpa setup awal**: langsung masuk chat; tombol **Connect OpenCode** di ⚙ menjalankan `opencode auth login` untuk login/Connect bawaan OpenCode. Field API key & Base URL di ⚙ bersifat opsional (kosong = pakai Connect/default OpenCode), dan **tidak pernah** masuk ke repo.
- **Connect Mode Low / Medium / High** — preset model + timeout + batas output:
  | Mode | Model default | Timeout penuh | Header timeout | Output tool |
  | --- | --- | --- | --- | --- |
  | Low | `xingchi/gpt-5.4-mini` | 60 dtk | 30 dtk | 16 KB |
  | Medium | `xingchi/gpt-6.1-sol` | 180 dtk | 90 dtk | 50 KB |
  | High | `xingchi/gpt-6.3-astra` | 600 dtk | 300 dtk | 100 KB |
- **Pemilih Model**: 19 model katalog `xingchi`, atau ikuti preset Connect Mode.
- **Native Rust (`libocnative.so`)**: seluruh HTTP loopback ke `opencode serve`, Basic auth, dan parsing session aktif/judul sesi ditangani Rust (`opt-level="z"`, LTO, strip), bukan `HttpURLConnection` Kotlin.
- **Animasi fluid** di layar loading (Canvas Bezier, otomatis berhenti saat view disembunyikan & menghormati *Reduce animation* Android).
- **Notifikasi saat tugas selesai**: foreground service memantau `/api/session/active` lewat Rust; notifikasi menampilkan judul sesi dan membuka aplikasi saat diketuk.

## Persyaratan

- Android 7.0+ (API 24), **ARM64 (64-bit)**
- ± 200 MB ruang kosong untuk ekstrak runtime sekali (+ ruang untuk sesi/cache OpenCode)
- Koneksi internet untuk mengirim prompt ke provider AI (server `opencode serve` sendiri berjalan lokal di `127.0.0.1`)

## Build di GitHub Actions

Workflow `.github/workflows/build.yml` berjalan otomatis pada `push` ke `main` atau lewat **Actions → Build & Upload APK → Run workflow**:

1. Unduh `.deb` Termux (`bun`, `opencode`, `libicu`, `libc++`) lalu pangkas file yang tidak dipakai Android ARM64 dan kemas ke `opencode.pack`.
2. Kompilasi `libocnative.so` (Rust + NDK) untuk `arm64-v8a`.
3. Build `assembleRelease` dengan keystore sementara.
4. Upload APK ke **Pixeldrain** memakai GitHub Secret `PIXELDRAIN_API_KEY`, tampilkan tautan di *Actions run summary*, dan lampirkan sebagai artifact.

### Build terbaru (v2.0.4)

- **Pixeldrain:** https://pixeldrain.com/u/2B2kGEqG
- **Unduh langsung:** https://pixeldrain.com/api/file/2B2kGEqG
- **File:** `Opencode-apk-v2.0.4.apk` (~94 MB, `extractNativeLibs=true`, path JS relatif, Connect dengan pemilih integrasi)
- **SHA-256:** `d5b0b3b0ef63b986d22f6179d8a14d7f4bb9dbc7b3f7f74c9ef2858e37478de2`

Riwayat: v2.0.3 https://pixeldrain.com/u/mxbpRTiR · v2.0.2 https://pixeldrain.com/u/SuK7ZLdZ · v2.0.1 https://pixeldrain.com/u/BSpKGoH8 · v2.0.0 https://pixeldrain.com/u/Mf8zFLh5

## Catatan keamanan

- API key Pixeldrain hanya sebagai GitHub Actions Secret, tidak di kode/repo.
- API key pengguna disimpan lokal di SharedPreferences & `opencode.json` privat aplikasi, tidak dikirim ke server lain selain Base URL provider yang dipilih pengguna.

## Lisensi

MIT — lihat [LICENSE](LICENSE).
