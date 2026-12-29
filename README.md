# DueKu Android

**DueKu** adalah aplikasi Android native untuk mencatat dan mengingatkan tenggat tugas kuliah, lengkap dengan sinkronisasi otomatis kalender **e-learning Moodle UMBY** (Universitas Mercu Buana Yogyakarta).

- **Versi saat ini:** `1.4` (build `5`, prarilis `v1.4-beta`)
- **Package ID:** `id.tenggat.kuliah`
- **Minimum Android:** Android 8.0 (API 26)
- **Target Android:** Android 15 (API 35)

---

## Fitur Utama

- **Tugas Pribadi & Tugas Kelompok:** Pisahkan tugas dalam dua kategori dengan penghitung tugas aktif masing-masing, pencarian langsung (judul & mata kuliah), filter `Semua` / `Aktif` / `Selesai`, serta *Bottom Sheet* untuk tambah/edit dengan preset tenggat cepat (`Hari ini · 23.59`, `Besok · 23.59`, `+3 hari`) dan aksi **Bagikan ke Grup / WhatsApp**.
- **Hapus Otomatis di Filter `Selesai`:** Tombol tempat sampah merah 1-ketuk di setiap kartu selesai dan tombol **Hapus semua** hanya muncul saat filter **`Selesai`** aktif. Penghapusan berjalan langsung tanpa pop-up konfirmasi, disertai **Snackbar `Urungkan` (4 detik)**. ID tugas Kalender UMBY yang dihapus dicatat secara lokal (`dismissedUmbyIds`) agar tidak muncul kembali saat sinkronisasi ulang.
- **Sinkronisasi Kalender Moodle UMBY:** Impor otomatis tenggat mata kuliah menggunakan tautan resmi **Get Calendar URL**, penggabungan tanpa duplikat yang mempertahankan status selesai, kategori kelompok, status bisu alarm, dan catatan pribadi.
- **Deteksi Nama Mata Kuliah:** Mengubah kode mata kuliah numerik dari Moodle menjadi nama mata kuliah otomatis dari katalog publik UMBY, dengan opsi **Ubah** manual maupun **Pakai Otomatis**.
- **Multi-Pengingat & Nada Notifikasi:** Pilihan jadwal pengingat sebelum tenggat (`30m`, `1j`, `30m + 3j`, `H-1 + 30m`), pengaturan nada channel Android, indikator **Kesehatan Pengingat** (Notifikasi, Alarm Tepat Waktu, Optimasi Baterai), *deep link* notifikasi langsung ke tugas terkait, serta pemulihan jadwal otomatis saat boot, pembaruan aplikasi, atau perubahan waktu/zona waktu.
- **Tampilan Clean Academic (Dual Theme):** Mendukung **Mode Biasa**, **Mode Gelap**, dan **Ikuti Sistem**, dilengkapi sakelar cepat ikon matahari/bulan di header serta kontrol 3-arah di tab **Pengingat**.
- **Profil Mahasiswa Lokal:** Simpan nama, NIM (opsional), program studi (opsional), dan foto profil langsung di penyimpanan internal perangkat dengan pemuatan asinkron & cache memori.

---

## Unduh & Cara Menggunakan

Unduh APK terbaru dari halaman [GitHub Releases](https://github.com/AufaAkhdan/tenggat-android/releases).

Untuk memperbarui dari versi sebelumnya (Tenggat 1.1–1.2 atau DueKu 1.3), pasang APK baru langsung di atas versi lama agar data tugas, profil, dan tautan kalender tetap terbawa.

### Menyambungkan Kalender e-learning UMBY

1. Masuk ke SSO dan e-learning UMBY menggunakan akun mahasiswa kamu (termasuk verifikasi 2FA).
2. Buka **Calendar → Import or export calendars → Export Calendar**.
3. Pilih **Events related to courses** dan **Recent and next 60 days**.
4. Klik **Get Calendar URL**, lalu salin tautannya.
5. Di aplikasi DueKu, buka tab **Kalender → Sambungkan**, lalu tempel tautan tersebut.

---

## Stack & Struktur Proyek

Aplikasi ini dibangun menggunakan **Java 8** dan **Android SDK murni** (tanpa Gradle, AndroidX, atau library pihak ketiga) untuk menjaga ukuran APK tetap ringan dan build cepat.

```text
tenggat-android/
├── AndroidManifest.xml          # Konfigurasi izin, versi (1.4 / build 5), komponen
├── Build-Tenggat.ps1            # Skrip build & penandatanganan APK (aapt2, javac, d8, zipalign, apksigner)
├── res/
│   ├── drawable/                # 19 ikon vektor XML & ikon notifikasi
│   ├── drawable-nodpi/          # Aset foreground adaptive icon DueKu
│   ├── mipmap-anydpi-v26/       # Definisi adaptive icon launcher
│   └── values/                  # Nama aplikasi, warna brand, dan tema dasar
└── src/id/tenggat/kuliah/
    ├── MainActivity.java        # UI utama 3 tab (Tugas, Kalender, Pengingat), FAB, Snackbar, aksi
    ├── BottomSheets.java        # Helper Bottom Sheet, field input, dan baris aksi
    ├── UiTheme.java             # Token warna Clean Academic (Mode Biasa/Gelap/Sistem) & utilitas drawable
    ├── Task.java                # Model tugas & logika penjadwalan multi-pengingat
    ├── TaskStore.java           # Penyimpanan JSON lokal & daftar dismissedUmbyIds
    ├── MoodleCalendar.java      # Validasi URL, parser iCalendar, & merge kalender UMBY
    ├── CalendarSync.java        # Sinkronisasi latar belakang & penjadwalan JobScheduler
    ├── CalendarSyncJob.java     # JobService sinkronisasi berkala
    ├── CourseNames.java         # Resolusi & override manual nama mata kuliah
    ├── UmbyCourseCatalog.java   # Deteksi kode mata kuliah & ekstraksi judul katalog UMBY
    ├── UmbyHttp.java            # Utilitas HTTP HTTPS tanpa redirect & batas ukuran respons
    ├── Reminders.java           # Penjadwalan AlarmManager, multi-pengingat, channel, & deep link
    ├── ReminderReceiver.java    # Pemulihan pengingat & jadwal kalender setelah boot/update/ubah waktu
    └── ProfilePhoto.java        # Baca/tulis atomik, crop/resize, & cache asinkron foto profil
```

---

## Cara Build Lokal

Prasyarat di Windows:
- **JDK** (mis. JDK 21; source dikompilasi dengan `--release 8`)
- **Android SDK Platform 35** (`android.jar`)
- **Android Build Tools 35** (`aapt2.exe`, `zipalign.exe`, `lib/d8.jar`, `lib/apksigner.jar`)

Jalankan `Build-Tenggat.ps1` dari PowerShell:

```powershell
.\Build-Tenggat.ps1 `
  -JdkDirectory "<path-ke-jdk>" `
  -PlatformDirectory "<path-ke-android-35>" `
  -BuildToolsDirectory "<path-ke-build-tools-35>"
```

Hasil build akan disimpan di `build/DueKu.apk` (folder `build/` diabaikan Git). Jika `build/tenggat-development.p12` sudah ada, pertahankan file tersebut agar pembaruan APK lokal tetap menggunakan kunci penandatanganan yang sama.

---

## Privasi & Keamanan

- Seluruh data tugas, profil, foto, dan tautan kalender disimpan **100% secara lokal** di perangkat (`android:allowBackup="false"`).
- Koneksi jaringan hanya diizinkan melalui HTTPS (`android:usesCleartextTraffic="false"`), tanpa mengikuti redirect otomatis, dan dibatasi ketat ke `elearning.mercubuana-yogya.ac.id`.
- Folder `build/` (termasuk APK lokal dan keystore penandatanganan) tidak dilacak di repositori Git.
