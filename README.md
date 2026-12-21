# Slope

A private, offline-first snowboard tracker for Android. It records your day and automatically splits it into **lift**, **rest** and **ride**. No account, no cloud, no analytics, no ads. MIT licensed.

> Working name. Built with Kotlin, Jetpack Compose and Material 3 Expressive.

## Features
- **Automatic detection** of LIFT / PAUSE / RIDE from GPS speed, barometer, accelerometer vibration, with smoothing, hysteresis, GPS-dropout fallback, short-stop-in-run merging, queue/walking/lift-down handling. Confidence shown in the debug view.
- **Recording**: foreground service, notification with speed/state + pause/stop, resumes after process death, adaptive GPS interval, low-power mode, battery warning, max-duration guard, optional voice announcements.
- **Maps**: live map while recording (enlarge it, follow-me toggle); a full-screen interactive map per day with pinch/pan/rotate, tap-the-track or slider scrubbing with a live readout, per-run focus, fit-to-track, street/topo layers, speed/state colouring and 3D tilt. The day page shows a fast static preview so scrolling never fights the map.
- **Glove-friendly recording screen**: huge speed, state chip, hold-to-stop button.
- **Per run**: top speed (marked on map), average speed, distance, vertical drop, duration, max/avg slope, max G, airtime and jumps, turns, start/end altitude, badges (fastest / longest / steepest / biggest drop).
- **Day view**: tappable colour-coded timeline, map coloured by speed or state with top/high/low markers (2D + tilted 3D), charts (speed, altitude, slope, G-force, battery, heart rate if data present), totals, calories estimate, shareable summary image.
- **Corrections**: relabel any segment, split a run, rename runs, reset.
- **Profile**: lifetime and per-season stats, records, streaks, per-resort breakdown, achievements, friend compare via exported file.
- **Updates**: checks GitHub Releases once a day (optional), downloads the new APK in the app with a progress bar, verifies its checksum and installs it (Android asks you to allow installs from Slope once). No personal data is sent. The whole flow (v0.3.0 → v0.3.1: banner, download, verify, install) is tested on an emulator by the `Update E2E` workflow.
- **Data**: JSON backup/import, GPX export. Everything stays on the phone.
- **Design**: Material 3 Expressive theme, dynamic colour (Android 12+) with a snowy blue/orange fallback, light/dark/system, AMOLED black, reduce-motion, predictive back, edge-to-edge, adaptive two-pane day view on wide screens, TalkBack labels. English and Dutch.
- **Demo mode**: replays a realistic simulated day through the real pipeline, no mountain needed.

## Screenshots
Taken on an Android 14 emulator (CI) while replaying the built-in demo day.

| Home | Recording | Day |
|---|---|---|
| ![](docs/screenshots/01-home-empty.png) | ![](docs/screenshots/03-recording.png) | ![](docs/screenshots/04-day-top.png) |

| Full map | Scrub the track | Run detail |
|---|---|---|
| ![](docs/screenshots/06-full-map.png) | ![](docs/screenshots/07b-map-scrub.png) | ![](docs/screenshots/08-run-sheet.png) |

| Profile | Settings | Day map card |
|---|---|---|
| ![](docs/screenshots/10-profile.png) | ![](docs/screenshots/11-settings.png) | ![](docs/screenshots/05-day-map-card.png) |

## Install
Download the APK from the [latest release](../../releases/latest) and open it on your phone (allow "install unknown apps" for your browser/file manager). Android 8.0+.

Release APKs are built by GitHub Actions on every `v*` tag. Releases are signed with the project's release key (CI secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`); forks without the secrets get a debug-signed APK, and the file name says so. v0.1.x–v0.2.x were debug-signed: uninstall them once before installing v0.3.0 or later.

## Build
```
./gradlew :app:testDebugUnitTest      # classifier + stats tests
./gradlew :app:assembleDebug
./gradlew :app:connectedDebugAndroidTest   # smoke test, needs a device/emulator
```
JDK 17+, Android SDK 36.

## Notes
- Uses Material 3 `1.5.0-alpha10`: the Expressive APIs (ButtonGroup, FloatingToolbar, LoadingIndicator, wavy progress) are not in the stable 1.4.0 release, and newer releases need AGP 9.x.
- Map tiles come from the public OpenStreetMap tile server. Please respect its usage policy; switch tiles off in Settings for a plain offline track view.

## Not done / not tested (honest list)
- **Not tested on a real phone or on real GPS data.** It is tested on an Android 14 x86 emulator in CI (`.github/workflows/ci.yml`): an instrumented end-to-end tour of the demo day (home → recording → day → full map → run → profile → settings) passes and produces the screenshots above. Emulator GPU rendering is software-based, so map frame timing there says little about a real phone.
- Classifier is tuned and tested on **synthetic** tracks only; thresholds need tuning on real mountain data.
- Not implemented: activity-recognition based auto-start suggestion, QR friend compare (file only), slope/piste names from a database (names are manual), BLE heart-rate sensor connection (chart shows data if present), Wear OS, weather lookup (manual note), mock-location emulator player (Demo mode feeds the pipeline directly instead).
- No performance/battery profiling was done on real 10 h data; charts are downsampled and points are written in batches.
