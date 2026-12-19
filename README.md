# Gemini TV (`com.keluarga.geminitv`)

Aplikasi asisten AI native Android TV / Google TV (`minSdk 26`, `targetSdk 34`, pure Java 17 tanpa dependensi eksternal, ~321 KB, RAM idle 0 MB).

## Fitur Utama (v1.3)

- **Dual-Provider + SSE Streaming Real-time:** Mendukung OpenAI Responses API (`/v1/responses` dengan sinkronisasi `/v1/models`) dan Google Gemini Interactions API v1 (`/v1/interactions?alt=sse`).
- **Remote MCP Client (Streamable HTTP JSON-RPC 2.0 + SSE):** Mendukung `tools/list`, pemanggilan tool hingga 4 langkah berantai dengan status progres langsung, badge tool, timeout eksekusi 60 detik, dan dialog konfirmasi TV untuk aksi tulis.
- **Layar Penuh & Overlay Suara Melayang:** Kontrol D-pad + suara mic remote + TTS, pembatalan koneksi HTTP/MCP real (`Batal` / `Kembali`), chip 1 klik `Coba di <Model Lain>`, serta aksi lokal cepat (YouTube / Al-Qur'an / Volume).
- **Penyimpanan Lokal Aman & Ringan:** Riwayat obrolan dibatasi FIFO (default 10 percakapan) dengan **auto-clean otomatis** ke `<= 768 KB` saat melampaui 1 MB. Semua kunci API & token MCP disimpan privat lokal (`allowBackup="false"`, tidak ada kunci di kode sumber).

## Build dari Kode Sumber

Kebutuhan: **JDK 17** dan **Android SDK Platform 34** (`build-tools;34.0.0`).

```powershell
# Windows PowerShell
.\gradlew.bat --no-daemon testReleaseUnitTest lintRelease assembleRelease
```

```bash
# Linux / macOS
./gradlew --no-daemon testReleaseUnitTest lintRelease assembleRelease
```

APK rilis berada di `app/build/outputs/apk/release/app-release.apk`.

## Pasang ke Android TV via ADB

```bash
adb connect <IP_TV>:<PORT>
adb -s <IP_TV>:<PORT> install -r app/build/outputs/apk/release/app-release.apk
adb -s <IP_TV>:<PORT> shell pm grant com.keluarga.geminitv android.permission.RECORD_AUDIO
```

Kunci API & URL/Token MCP dapat dimasukkan langsung lewat menu **Pengaturan** di TV (mendukung copy-paste lewat keyboard HP Google TV Remote) atau diimpor satu kali via file lokal sementara `import_key.txt` yang langsung terhapus otomatis setelah terbaca.
