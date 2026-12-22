# OpenCode APK

> Pembuka aplikasi (launcher + WebView) untuk **OpenCode** yang berjalan di Termux.
> Bukan produk resmi dari tim [OpenCode](https://opencode.ai) dan tidak berafiliasi dengan mereka.

Buka satu aplikasi saja tanpa harus membuka Termux dulu: saat dibuka, aplikasi menampilkan layar *Loading OpenCode*, menjalankan `opencode serve` di Termux, lalu menampilkan **UI chat native** bergaya WebUI OpenCode (tema gelap, sidebar sesi, area percakapan) langsung terhubung ke API lokal — **tanpa WebView**, jauh lebih ringan di HP.

## Fitur

- **Loading otomatis** → `opencode serve --hostname 127.0.0.1 --port <port>` dijalankan lewat `RUN_COMMAND` intent Termux, kata sandi server ditangkap otomatis oleh Rust bridge.
- **UI chat native bergaya OpenCode WebUI** → sidebar daftar sesi (+ sesi baru, hapus tahan-lama), area chat dengan bubble pengguna/asisten, indikator *"OpenCode sedang bekerja…"*, chip model & connect mode, input multi-baris. Tidak memuat bundle JS/WebView sehingga hemat RAM, CPU, dan baterai.
- **Connect Mode: Low / Medium / High** — preset kombinasi model + timeout + batas output yang digabungkan ke `~/.config/opencode/opencode.json` **tanpa menghapus API key / provider yang sudah ada**:
  | Mode | Model default | Timeout penuh | Header timeout | Output tool |
  | --- | --- | --- | --- | --- |
  | Low | `xingchi/gpt-5.4-mini` | 60 dtk | 30 dtk | 16 KB |
  | Medium | `xingchi/gpt-6.1-sol` | 180 dtk | 90 dtk | 50 KB |
  | High | `xingchi/gpt-6.3-astra` | 600 dtk | 300 dtk | 100 KB |
- **Pemilih Model** — pilih dari daftar model `xingchi`, ketik model custom (`provider/model`), atau biarkan default OpenCode.
- **Animasi fluid** — layar loading memakai `FluidLoadingView` (Canvas + cubic/quadratic Bezier blob, cincin cair berputar, dan gelombang bawah) plus transisi fade/scale halus antar layar. Ringan tanpa Lottie, otomatis berhenti saat view disembunyikan dan menghormati pengaturan *Reduce animation* Android.
- **Native Rust (`libocnative.so`)** — HTTP loopback + Basic auth + parsing JSON + deteksi password server dipindah ke Rust (`rust/ocnative`, `opt-level="z"`, LTO, strip, tanpa serde/tokio/TLS), sehingga polling notifikasi & pengecekan server tidak membebani DEX/Kotlin. Dibangun untuk `arm64-v8a`, `armeabi-v7a`, dan `x86_64` di GitHub Actions dengan Android NDK.
- **Notifikasi saat tugas selesai** — foreground service memantau `/api/session/active` lewat native Rust; saat sesi berubah dari *running* ke selesai, muncul notifikasi (judul sesi disertakan jika tersedia) yang membuka aplikasi saat diketuk.
- **Pengaturan port server**, auto-start, tombol tes koneksi, dan panduan setup Termux.

## Persyaratan di HP

1. [Termux](https://termux.dev/) (disarankan dari F-Droid) dengan `opencode` v2 sudah terpasang:
   ```bash
   curl -fsSL https://opencode.ai/v2/install | bash
   opencode --version
   ```
2. Beri izin `Run commands in Termux environment` (`com.termux.permission.RUN_COMMAND`) ke **OpenCode APK** melalui *Pengaturan Android → Aplikasi → OpenCode APK → Izin*.
3. Di Termux, aktifkan perintah eksternal:
   ```bash
   echo 'allow-external-apps = true' >> ~/.termux/termux.properties && termux-reload-settings
   ```
4. (Disarankan) Aktifkan *Draw over other apps* untuk Termux agar sesi terminal bisa muncul otomatis dari latar belakang.
5. Izinkan notifikasi saat aplikasi pertama dibuka.

Semua langkah ini juga tersedia di dalam aplikasi (tombol **Panduan Setup** / **Salin Perintah**).

## Build di GitHub Actions

Build dilakukan **di GitHub**, bukan di HP. Workflow `.github/workflows/build.yml` berjalan pada `push` ke `main`/`master` atau lewat **Actions → Build & Upload APK → Run workflow**:

1. Menyiapkan JDK 17 + Android SDK + Gradle 8.11.1.
2. Menandatangani APK dengan keystore sementara (ephemeral).
3. Menjalankan `gradle assembleRelease`.
4. Mengunggah `Opencode-apk-v1.0.0.apk` ke **Pixeldrain** memakai GitHub Secret `PIXELDRAIN_API_KEY`.
5. Menampilkan tautan unduhan di *Actions run summary* dan melampirkan APK sebagai artifact.

### Build terbaru (v1.2.1 — UI chat native + Rust, tanpa WebView)

- **Halaman unduh Pixeldrain:** https://pixeldrain.com/u/4GntQLG9
- **Unduh langsung:** https://pixeldrain.com/api/file/4GntQLG9
- **Nama file:** `Opencode-apk-v1.2.1.apk` (2,4 MB, `libocnative.so` arm64-v8a / armeabi-v7a / x86_64)
- **SHA-256:** `8694fc2e54bf4e834e19770b87e089c62dbb343fcd7829b5cb8e1e057fa91290`

Riwayat:
- v1.2.0: https://pixeldrain.com/u/7ChZSWLv (perbaikan nama symbol JNI ada di v1.2.1)
- v1.1.0: https://pixeldrain.com/u/W6EPVpoP
- v1.0.0: https://pixeldrain.com/u/mS2GRRj8

Setiap kali kode di-`push` ke `main`, workflow otomatis membuat build baru dan mengunggahnya ke Pixeldrain (tautan terbaru selalu ada di *Actions run summary*).

## Catatan keamanan

- API key Pixeldrain **tidak** disimpan di kode/repo; hanya sebagai GitHub Actions Secret.
- Kata sandi server OpenCode disimpan lokal di SharedPreferences aplikasi dan hanya dipakai untuk `127.0.0.1`.
- Perubahan konfigurasi hanya menambah/memperbarui kunci `model`, `providers.<id>.settings.timeout`, `providers.<id>.settings.headerTimeout`, dan `tool_output.max_bytes`; kredensial API existing dipertahankan.

## Lisensi

MIT — lihat [LICENSE](LICENSE).
