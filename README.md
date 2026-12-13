# Al-Qur'an TV (`com.keluarga.qurantv`)

Aplikasi Al-Qur'an & Doa Harian native Android TV / Google TV yang 100% offline, ringan (~2,05 MB), bebas iklan, tanpa izin internet, dan dirancang khusus untuk layar TV besar (43" ke atas) dengan kontrol penuh menggunakan remote D-pad.

## Fitur Utama

- **114 Surah / 6.236 Ayat + 30 Juz 100% Offline:** teks Arab Mushaf Standar Indonesia, terjemahan bahasa Indonesia (Kemenag RI), serta transliterasi Latin opsional (mati secara default agar tampilan lega).
- **321 Doa Harian, Shalat Sunnah, Wirid, Tahlil, & Sholawat (100% Offline):** meliputi Doa Shalat Tahajjud, Bangun Malam, Dhuha, Istikharah, Hajat, Taubat (Sayyidul Istighfar), Qunut Subuh, Kamilin Tarawih, Witir, Wirid Ba'da Shalat, Susunan Tahlil & Doa Arwah, Sholawat, Doa Orang Tua, hingga Doa Para Nabi. Dilengkapi **pencarian ketik + suara mic remote** yang toleran ejaan Indonesia (`tahajud`/`tahajjud`, `duha`/`dhuha`, `istikoroh`/`istikharah`, `kunut`/`qunut`), chip kategori, dan **★ Favorit**.
- **Tipografi Nyaman di Mata (TV 43"+):** font resmi **LPMQ Isep Misbah** untuk teks Arab (ukuran dapat diatur 64 / 76 / 92 px), **Aref Ruqaa** untuk kaligrafi surah, dan **Inter** untuk Latin & terjemahan, dengan 2 tema (**Gelap Zamrud** anti-silau & **Kertas Mushaf**).
- **Gulir Bertahap Ayat Panjang:** ayat panjang (seperti QS. Al-Baqarah ayat 282) bergulir bertahap di dalam ayat yang sama saat tekan ▲ / ▼ tanpa terpotong atau terlewat, dilengkapi indikator `▼ Tekan Bawah untuk lanjutan ayat`.
- **Gulir Otomatis (*Auto-Scroll*) 60fps:** 3 tingkat kecepatan (`Lambat 0.6×`, `Sedang 1.0×`, `Cepat 1.5×`) dengan mode layar penuh bebas gangguan.
- **Terakhir Baca Multi-Pembaca (Hingga 5 Orang):** bawaan profil **Bapak** & **Ibu** (terlindung dari hapus tidak sengaja) plus tombol **+ Tambah Pembaca Baru**, tersimpan sinkron permanen di penyimpanan flash TV melalui menu tombol **OK**.
- **Pencarian & Daftar Penanda (*Bookmarks*):** pencarian cepat surah/nomor serta pintasan surah populer (`Al-Fatihah`, `Al-Kahf`, `Yasin`, `Ar-Rahman`, `Al-Waqi'ah`, `Al-Mulk`, `Juz 30`).
- **Jadwal Sholat Kemenag RI 100% Offline:** perhitungan astronomi lokal untuk 59 kota di Indonesia (WIB, WITA, WIT) lengkap dengan hitungan mundur waktu sholat berikutnya.

## Privasi & Keamanan

- **0 izin (`uses-permission` kosong):** tidak meminta akses internet, lokasi, penyimpanan eksternal, atau `AccessibilityService`.
- **Target perangkat:** Android TV / Google TV (`minSdk 26`, `targetSdk 34`).

---

## Cara Pasang Cepat di TV Lain (Cocok untuk Agent maupun Manual)

### Opsi 1: Langsung Pasang APK dari GitHub Releases (Tanpa Android SDK)

1. Aktifkan **Debugging USB** / **Network debugging** di TV target, lalu catat IP TV (misalnya `<IP_TV>`).
2. Unduh `quran-tv-v1.2.apk` dari halaman [Releases](https://github.com/fhnasgf28/quran-tv/releases).
3. Pasang via ADB:

```bash
adb connect <IP_TV>:5555
adb -s <IP_TV>:5555 install -r quran-tv-v1.2.apk
```

Atau (Windows PowerShell):

```powershell
adb connect <IP_TV>:5555
adb -s <IP_TV>:5555 push quran-tv-v1.2.apk /data/local/tmp/quran-tv.apk
adb -s <IP_TV>:5555 shell "pm install -r /data/local/tmp/quran-tv.apk; rm -f /data/local/tmp/quran-tv.apk"
```

4. Setelah terpasang dan dicek, matikan kembali **Debugging USB** di TV demi keamanan.

### Opsi 2: Build dari Kode Sumber

Kebutuhan: **JDK 17** dan **Android SDK Platform 34** (`build-tools;34.0.0`).

```bash
git clone https://github.com/fhnasgf28/quran-tv.git
cd quran-tv

# Linux / macOS
./gradlew --no-daemon testReleaseUnitTest lintRelease assembleRelease

# Windows PowerShell
.\gradlew.bat --no-daemon testReleaseUnitTest lintRelease assembleRelease
```

APK hasil *build* berada di `app/build/outputs/apk/release/app-release.apk`.

## Pengujian Unit

```bash
./gradlew --no-daemon testReleaseUnitTest
```

Mencakup pengujian logika:
- `ReaderProfileLogicTest`: migrasi posisi lama, penyimpanan multi-pembaca, batas 5 profil, proteksi profil bawaan.
- `LongAyahScrollHelperTest`: gulir bertahap ayat panjang dengan *overlap* bacaan dan penyelarasan fokus atas/bawah.
- `PrayerTimesTest`: verifikasi jadwal sholat Kemenag RI offline.
- `DoaSearchLogicTest`: verifikasi integritas 321 bacaan offline, pencarian toleran ejaan Indonesia, pembersihan kalimat pencarian suara, dan filter kategori/favorit.

## Kredit Aset

- **Font Arab:** LPMQ Isep Misbah (Lajnah Pentashihan Mushaf Al-Qur'an, Kemenag RI).
- **Font Kaligrafi & UI:** Aref Ruqaa & Inter (SIL Open Font License).
- **Teks Al-Qur'an & Terjemahan:** Standar Mushaf & Terjemahan Kemenag RI (tersimpan lokal di `app/src/main/assets/quran/`).
