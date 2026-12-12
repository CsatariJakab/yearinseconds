# Year in Seconds

Android app that turns a year into a video made of one second per day
(365 / 366 seconds for a full year).

## What it does

- **Calendar** of the year. Each day shows the frame you picked, or a dot if videos exist for it.
- **Finding videos**
  - Videos stored on the phone are found automatically and grouped by the day they were recorded
    (needs the "videos" permission; Android 14's "selected videos only" also works).
  - **From Photos** opens Android's photo picker. On phones where Google Photos is the picker's
    cloud app, cloud-only Google Photos videos show up there too.
  - **Other apps** opens the system chooser (e.g. the Google Photos app itself). Files whose access
    can't be kept across restarts are copied into the app's private storage.
  - Added from the home screen: each video goes to the day it was recorded, and fills that day
    (from 0 s) if it was empty. Added from a day's screen: it goes to that day.
- **Day editor**: choose the video, then the second with a slider (0.1 s steps) and
  −1 s / −0.1 s / +0.1 s / +1 s buttons. The chosen second loops while you adjust.
  Nothing is stored until you press **Save**; leaving with unsaved changes asks Save / Discard.
- **Jumping to a date in Photos**: neither Android's photo picker nor Google Photos can be opened
  at a given date (no API for it). Instead, opening them from a day copies that date (in the
  phone's language) to the clipboard, so you can paste it into the search box.
- **Preview** plays 1 January up to the last filled day; empty days in between are black seconds.
- **Settings**: date label on/off, date format, bottom-left or bottom-right corner,
  portrait 1080×1920 or landscape 1920×1080, keep or drop the original sound.
- **Export** renders the same thing to an H.264/AAC MP4 with Media3 Transformer and saves it to
  `Movies/YearInSeconds`. HDR clips are tone-mapped to SDR; clips of the other shape get black bars.

Everything you choose is saved on the phone (`files/state.json` in app storage) after every change.

## Building

Requirements: JDK 17+ (Android Studio's bundled JBR is fine) and the Android SDK (platform 35).

**Android Studio**: open this folder, let Gradle sync, then *Build → Build App Bundle(s) / APK(s) → Build APK(s)*.

**Command line** (Windows PowerShell):

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat assembleDebug
```

The APK lands in `app\build\outputs\apk\debug\app-debug.apk`. Copy it to the phone and open it
(allow installing from unknown sources), or with USB debugging: `adb install -r app\build\outputs\apk\debug\app-debug.apk`.

`assembleRelease` also works; it is signed with the debug key since this is a sideloaded personal app.

### Updating without losing data

Installing a newer APK over the old one is an update: saved days, picked videos and settings stay.
This only works while every build is signed with the same key, i.e. built on the same PC
(the debug key lives in `%USERPROFILE%\.android\debug.keystore`; back it up if you change PCs).
A build signed with a different key won't install over the old one, and uninstalling first
deletes the app's data. Bump `versionCode` in `app/build.gradle.kts` for each new build.

## Layout

```
app/src/main/kotlin/fi/jakab/yearinseconds/
  data/     Models, JSON persistence (Store), MediaRepository (scan/import/save), Timeline
  export/   Exporter (Media3 Transformer composition + date overlay)
  ui/       AppViewModel and the Compose screens (Home, Day, Preview, Settings, Export)
app/src/main/res/raw/black_1s.mp4   1 s black clip with silent audio, used for empty days
```

## Notes and limits

- Export runs in the app process: keep the app open until it finishes (the screen stays on).
- If a source video is deleted later, export lists the affected days so you can re-pick them;
  the preview skips them.
- Google's Photos Library API no longer lets third-party apps browse a user's library (since 2025),
  which is why Google Photos access goes through the picker / Google Photos app.
