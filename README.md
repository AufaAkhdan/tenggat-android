# DueKu Android

**DueKu** is a native Android app for tracking and getting reminded about university assignment deadlines, with automatic **UMBY Moodle e-learning** calendar sync (Universitas Mercu Buana Yogyakarta).

- **Current version:** `1.4` (build `5`, prerelease `v1.4-beta`)
- **Package ID:** `id.tenggat.kuliah`
- **Minimum Android:** Android 8.0 (API 26)
- **Target Android:** Android 15 (API 35)

---

## Key Features

- **Personal & Group Tasks:** Separate tasks into two categories with live active counters, instant search (title & course), `All` / `Active` / `Completed` (`Semua` / `Aktif` / `Selesai`) filters, Bottom Sheets for creating and editing with quick deadline presets (`Today · 23:59`, `Tomorrow · 23:59`, `+3 days`), and **Share to Group / WhatsApp**.
- **One-Tap Delete in Completed View:** A red one-tap trash button on each completed card and a **Delete All** (`Hapus semua`) bar appear strictly under the **Completed (`Selesai`)** filter. Deletions happen immediately without a confirmation dialog, paired with a **4-second Undo (`Urungkan`) Snackbar**. Deleted UMBY calendar task IDs are recorded locally (`dismissedUmbyIds`) so they do not reappear on the next sync.
- **UMBY Moodle Calendar Sync:** Automatically imports course deadlines using the official **Get Calendar URL** feed, merging without duplicates while preserving completion state, group category, muted alarm state, and personal notes.
- **Automatic Course Name Lookup:** Resolves numeric Moodle course codes into readable course titles from UMBY's public catalog, with manual override and **Use Automatic** (`Pakai Otomatis`) reset options.
- **Multi-Reminder & Notification Controls:** Choose reminder schedules before each deadline (`30m`, `1h`, `3h + 30m`, `1d + 30m`), customize the Android notification channel sound, monitor **Reminder Health** (Notifications, Exact Alarms, Battery Optimization), deep-link directly from a notification to the matching task, and automatically reschedule alarms and sync jobs after reboot, app updates, or clock/timezone changes.
- **Clean Academic Dual Theme:** Supports **Light** (`Mode Biasa`), **Dark** (`Mode Gelap`), and **Follow System** (`Ikuti Sistem`), with a quick sun/moon toggle in the header and a 3-way selector in the **Reminders** tab.
- **Local Student Profile:** Store your name, optional student ID (NIM), optional study program, and cropped local profile photo on-device with async loading and in-memory caching.

---

## Download & Setup

Download the latest APK from [GitHub Releases](https://github.com/AufaAkhdan/tenggat-android/releases).

To upgrade from an earlier version (Tenggat 1.1–1.2 or DueKu 1.3), install the new APK directly over the existing app so your tasks, profile, and connected calendar URL are preserved.

### Connecting the UMBY e-learning Calendar

1. Sign in to UMBY SSO and Moodle e-learning with your student account (including 2FA verification).
2. Go to **Calendar → Import or export calendars → Export Calendar**.
3. Select **Events related to courses** and **Recent and next 60 days**.
4. Click **Get Calendar URL** and copy the generated link.
5. In DueKu, open the **Calendar (`Kalender`)** tab, tap **Connect (`Sambungkan`)**, and paste the URL.

---

## Tech Stack & Project Structure

DueKu is built with **Java 8** and the **plain Android SDK** (no Gradle, AndroidX, or third-party dependencies) to keep the APK lightweight and builds fast.

```text
tenggat-android/
├── AndroidManifest.xml          # Permissions, version (1.4 / build 5), components
├── Build-Tenggat.ps1            # Build & sign script (aapt2, javac, d8, zipalign, apksigner)
├── res/
│   ├── drawable/                # 19 vector XML icons & notification icon
│   ├── drawable-nodpi/          # DueKu adaptive icon foreground asset
│   ├── mipmap-anydpi-v26/       # Adaptive launcher icon definition
│   └── values/                  # App name, brand colors, and base theme
└── src/id/tenggat/kuliah/
    ├── MainActivity.java        # 3-tab UI (Tasks, Calendar, Reminders), FAB, Snackbar, actions
    ├── BottomSheets.java        # Reusable Bottom Sheet, styled inputs, and action rows
    ├── UiTheme.java             # Clean Academic design tokens (Light/Dark/System) & drawables
    ├── Task.java                # Task model & multi-reminder scheduling logic
    ├── TaskStore.java           # Local JSON storage & dismissedUmbyIds persistence
    ├── MoodleCalendar.java      # URL validation, iCalendar parser, & merge logic
    ├── CalendarSync.java        # Background sync & JobScheduler management
    ├── CalendarSyncJob.java     # Periodic sync JobService
    ├── CourseNames.java         # Course name resolution & manual override cache
    ├── UmbyCourseCatalog.java   # Numeric course code detection & catalog title extraction
    ├── UmbyHttp.java            # HTTPS helper without redirects & response size limits
    ├── Reminders.java           # AlarmManager, multi-reminder, channel, & deep linking
    ├── ReminderReceiver.java    # Restores alarms & calendar job on boot/update/time change
    └── ProfilePhoto.java        # Atomic read/write, crop/resize, & async avatar cache
```

---

## Building Locally

Prerequisites on Windows:
- **JDK** (e.g., JDK 21; sources are compiled with `--release 8`)
- **Android SDK Platform 35** (`android.jar`)
- **Android Build Tools 35** (`aapt2.exe`, `zipalign.exe`, `lib/d8.jar`, `lib/apksigner.jar`)

Run `Build-Tenggat.ps1` from PowerShell:

```powershell
.\Build-Tenggat.ps1 `
  -JdkDirectory "<path-to-jdk>" `
  -PlatformDirectory "<path-to-android-35>" `
  -BuildToolsDirectory "<path-to-build-tools-35>"
```

The signed APK is output to `build/DueKu.apk` (`build/` is gitignored). If `build/tenggat-development.p12` already exists, keep it so local APK updates continue using the same signing key.

---

## Privacy & Security

- All tasks, profile details, photos, and calendar links are stored **100% locally** on-device (`android:allowBackup="false"`).
- Network traffic is restricted to HTTPS (`android:usesCleartextTraffic="false"`), does not follow automatic redirects, and is locked strictly to `elearning.mercubuana-yogya.ac.id`.
- The `build/` folder (local APKs and signing keystore) is ignored by Git and never committed.
