# Timer TV (`com.keluarga.timertv`)

Aplikasi pemantau durasi layar dan Sleep Timer native Android TV / Google TV (`minSdk 26`, `targetSdk 34`, pure Java 17 tanpa dependensi runtime, ~371 KB, 100% offline tanpa izin `INTERNET`).

## Fitur Utama (v1.4)

- **Sleep Timer Langsung (`Matikan otomatis`):** Mode Durasi (custom stepper `-1j / -15m / -5m / +5m / +15m / +1j` + preset cepat) maupun Mode Target Jam (misal mati pukul `23:00`), banner peringatan lembut 1 menit sebelum mati, aksi cepat `+15m / +30m / Batalkan`, dan tampil otomatis di kartu Beranda CleanYourTV.
- **Perlindungan Panel Bertahap + Auto-Standby 5 Menit:**
  - Tahap 1: banner pojok lembut tanpa mencuri fokus remote.
  - Tahap 2: dialog sopan (fokus aman di `Tunda`) dengan hitung mundur **auto-standby 5 menit** (bisa diatur custom `1–30 menit` atau `Mati`) jika tidak ada respon remote.
  - Jam Malam custom (jam mulai, jam selesai, serta tunda khusus jam malam) dengan auto-standby 2 menit tanpa respon.
- **Nilai Custom Bebas & Pemantau Termal:** Tekan `OK` pada baris pengaturan mana saja untuk mengatur nilai custom; sensor termal Android 14 memantau panas berlebih dengan *debounce* 2 menit.
- **Layar Gelap Anti-Burn-In (Pixel Drift) & Whitelist:** Layar istirahat gelap dengan pergeseran piksel tiap menit, serta daftar `Jangan ganggu` (default: `Al-Qur'an TV`).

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

## Pasang & Izin ADB di Android TV

```bash
adb connect <IP_TV>:<PORT>
adb -s <IP_TV>:<PORT> install -r app/build/outputs/apk/release/app-release.apk

# Izin overlay, pemantau aplikasi aktif (whitelist), dan standby hardware TV tanpa root:
adb -s <IP_TV>:<PORT> shell appops set com.keluarga.timertv SYSTEM_ALERT_WINDOW allow
adb -s <IP_TV>:<PORT> shell appops set com.keluarga.timertv GET_USAGE_STATS allow
adb -s <IP_TV>:<PORT> shell appops set com.keluarga.timertv WRITE_SETTINGS allow
adb -s <IP_TV>:<PORT> shell pm grant com.keluarga.timertv android.permission.WRITE_SECURE_SETTINGS
```
