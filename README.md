# Year in Seconds

Android app that turns a year into a video made of one second per day
(365 / 366 seconds for a full year).

## What it does

- **Calendar** of the year. Each day shows the frame you picked, or a dot if videos exist for it.
- **Videos come only from the phone's storage**, so everything also previews offline.
  Videos that exist only in Google Photos need to be downloaded first (open the video, ⋮ → Download).
  Needs the "videos" permission; Android 14's "selected videos only" also works, but then only
  the selected videos are visible.
- **Day editor**: choose the video, then the second with a slider (0.1 s steps) and
  −1 s / −0.1 s / +0.1 s / +1 s buttons. The chosen second loops while you adjust.
  Nothing is stored until you press **Save**; leaving with unsaved changes asks Save / Discard.
- **Video browser** (from a day's screen): every video on the phone, grouped by recording day,
  opened scrolled to the day you came from. Any video can be picked for the day, whatever its date;
  videos already used on another day are marked.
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
  ui/       AppViewModel and the Compose screens (Home, Day + VideoBrowser, Preview, Settings, Export)
app/src/main/res/raw/black_1s.mp4   1 s black clip with silent audio, used for empty days
```

## Notes and limits

- Export runs in the app process: keep the app open until it finishes (the screen stays on).
- If a source video is deleted later, export lists the affected days so you can re-pick them;
  the preview skips them.
- Why no Google Photos integration: since March 2025 Google's Library API only exposes media the app
  uploaded itself, and neither Google's Picker API nor Android's photo picker can open at a date.
  Days saved with the photo picker in 0.2 keep working; those videos can still be removed from the day.
