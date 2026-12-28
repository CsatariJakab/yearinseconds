# Year in Seconds

Android app that turns a year into a video made of a short moment per day
(one second by default, so 365 / 366 seconds for a full year).

Built with AI assistance.

## What it does

- **Calendar** of the year. Each day shows the frame you picked, or a dot if videos exist for it.
- **Picking a video for a day** (from that day's screen; whatever is picked is used for that day,
  whatever its recording date):
  - **Phone videos**: the app's own browser of every video on the phone, grouped by recording day
    and opened scrolled to the day being edited. Videos already used on another day are marked.
  - **Google Photos**: Android's photo picker, which also shows cloud-only Google Photos videos.
    It always opens at the newest videos (no API can open it at a date).
- **Day editor**: choose the video, then where the moment starts with a slider (0.1 s steps) and
  −1 s / −0.1 s / +0.1 s / +1 s buttons. The moment loops while you adjust. Per day you can also set:
  - **Own length**: any length instead of the default (a day whose video is shorter uses all of it).
  - **Volume**: 0–300 %, in 5 % steps (Mute / 100 % shortcuts). Boosts above 100 % are audible in the editor.
  - **Crop**: drag a frame over the picture; free, the exported video's shape (fills it without black
    bars) or square.
  Nothing is stored until you press **Save**; leaving with unsaved changes asks Save / Discard.
- **Stored moments**: on Save, the day's moment is cut into app storage with its crop and volume
  applied (about 1-2 MB per second). A changed default length re-stores the days that use it.
  Preview and export use these clips, so they work offline and keep working if the original is
  deleted or only in the cloud. Re-editing a day's second needs the original again.
- **Projects per year**: switch years with the arrows; every year keeps its own days, clips and
  can be edited any time. Nothing is deleted automatically: "⋮ → Delete <year> project" removes a
  year's saved seconds and clips (never the original videos).
- **Daily reminder** (optional, off by default): a notification around a chosen time, only on days
  without a video; tapping it opens that day. Asked once after installing or updating, changeable
  in Settings. It uses an inexact alarm, so Android may deliver it a little late to save battery,
  and it is re-scheduled after a reboot or an app update.
- **About** at the bottom of Settings shows the installed version.
- **Calendar** opens at the current month. Its thumbnails are small JPEGs made from the stored
  clips; it never decodes videos (decoding many full-size videos at once can tie up the phone's
  hardware decoders and leave every player in the app black). Other video thumbnails are decoded
  at most two at a time.
- **Preview** plays the filled days in date order. Empty days are left out, with a note saying how
  many were skipped.
- **Settings**: date label on/off, date format, bottom-left or bottom-right corner, default length
  per day (any value, e.g. 1.5 s), portrait 1080×1920 or landscape 1920×1080, keep or drop the sound.
- **Export** renders the same thing to an H.264/AAC MP4 with Media3 Transformer and saves it to
  `Movies/YearInSeconds`. HDR clips are tone-mapped to SDR; clips of the other shape get black bars.

Everything you choose is saved on the phone (`files/state.json` in app storage) after every change,
with the previous version kept as `state.json.bak`. Saves from every older version keep loading
(rules in `StateJson`, checked by `StateJsonCompatTest`: `.\gradlew.bat test`). A save that can't be
read is copied aside, never overwritten.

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

## Versions

`MAJOR.MINOR.PATCH`, set in one place (`appVersion` in `app/build.gradle.kts`):
MAJOR for huge changes (e.g. projects that can't be carried over as they are), MINOR for new
features or bigger changes, PATCH for small changes and fixes. The build number is derived from it
(0.6.0 -> 600, 1.2.3 -> 10203), so it always grows and every new APK installs over the old one.

## Layout

```
app/src/main/kotlin/fi/jakab/yearinseconds/
  data/     Models, JSON persistence (Store), MediaRepository (scan/import/save), Timeline
  export/   Exporter (year video + date overlay), ClipCutter (stores each day's second)
  ui/       AppViewModel and the Compose screens (Home, Day + VideoBrowser, Preview, Settings, Export)
app/src/main/res/raw/black_1s.mp4   1 s black clip with silent audio, used for empty days
```

## Notes and limits

- Export runs in the app process: keep the app open until it finishes (the screen stays on).
- If a day's second couldn't be stored yet (e.g. a cloud-only video picked while offline), the day
  screen offers to try again; until then preview and export read the original.
- Google Photos access goes through Android's photo picker: since March 2025 Google's Library API
  only exposes media the app uploaded itself, and neither Google's Picker API nor Android's photo
  picker can open at a date.
