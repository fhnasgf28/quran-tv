# Al-Qur'an TV: Multi-Pembaca Terakhir Baca & Gulir Ayat Panjang

## Tujuan
1. Mendukung penyimpanan **Terakhir Baca** terpisah untuk beberapa orang di rumah (bawaan **Bapak** dan **Ibu**, plus opsi **+ Tambah Pembaca** hingga 5 profil).
2. Memperbaiki navigasi D-pad ▲ / ▼ pada ayat Arab yang lebih tinggi dari viewport TV 43" (misalnya Al-Baqarah 282) agar teks bergulir bertahap di dalam ayat yang sama tanpa memotong bacaan.

## Keputusan Desain (Disetujui: Opsi A)
- **Profil Pembaca (`ReaderProfileLogic` + `Prefs`):**
  - Bawaan 2 profil tetap yang terlindung dari hapus tidak sengaja: `Bapak` (`id="bapak"`) dan `Ibu` (`id="ibu"`).
  - Migrasi aman: posisi `Terakhir Baca` lama otomatis dipindahkan ke profil `Bapak` saat pertama kali upgrade.
  - Maksimal 5 profil total; profil tambahan dapat dibuat lewat pilihan chip cepat (`Anak`, `Keluarga`, `Kakek`, `Nenek`) atau ketik nama sendiri, dan dapat dihapus lewat tahan tombol `OK`.
  - Penyimpanan sinkron via `SharedPreferences.Editor.commit()` sehingga posisi tiap pembaca tetap aman saat TV mati mendadak.
  - Tidak ada *auto-overwrite* lintas pembaca saat `onPause()`: hanya profil tanpa posisi sama sekali (saat belum ada satu pun posisi tersimpan) yang memakai fallback otomatis.
- **Alur UI Ramah TV:**
  - Menu Utama kartu `TERAKHIR BACA` menampilkan ringkasan pembaca yang sudah punya posisi (misal `Bapak: Al-Baqarah 142 · Ibu: Yasin 12`), dan saat dibuka menampilkan modal **Lanjutkan Bacaan Siapa?**.
  - Banner `Terakhir Dibaca` di `SurahListActivity` juga membuka modal yang sama.
  - Di `ReaderActivity`, menekan `OK` lalu **Simpan sebagai Terakhir Dibaca** membuka modal **Simpan Terakhir Baca untuk Siapa?** (fokus awal otomatis ke pembaca aktif bila ada) dengan opsi simpan 1 klik atau tambah pembaca baru.
- **Gulir Ayat Panjang (`LongAyahScrollHelper` + `ReaderActivity`):**
  - Intersep `KEYCODE_DPAD_DOWN` dan `KEYCODE_DPAD_UP` saat fokus berada pada kartu ayat (`!autoScrolling`).
  - Selama bagian bawah ayat fokus masih tersembunyi di bawah viewport (`> 8dp`), `DPAD_DOWN` menggulir `RecyclerView` ~55% tinggi viewport (45% *overlap* bacaan agar tidak kehilangan baris; sisa kecil <= 72% langsung diselesaikan dalam 1 tekan) sambil mempertahankan fokus pada ayat tersebut.
  - Setelah bagian bawah terlihat penuh, `DPAD_DOWN` berikutnya pindah ke ayat selanjutnya dan menyelaraskan bagian **atas** ayat panjang ke atas viewport agar baris pembuka tidak pernah terlewat.
  - Indikator tenang `▼ Tekan Bawah untuk lanjutan ayat` tampil otomatis hanya ketika ayat yang sedang fokus masih berlanjut di bawah layar.
