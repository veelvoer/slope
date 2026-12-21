# Changelog

## 0.3.6
- Reliable all-day recording: the permission flow now asks to exempt Slope from battery optimisation (the usual reason background recordings stop halfway on many phones).

## 0.3.5
- Queues right after a run are no longer counted as riding (slow, quiet shuffling needs board vibration or >3 m/s to stay a RIDE). Synthetic full-day accuracy 89% → 98%.
- Phones without a barometer: GPS altitude is smoothed (weighted by its reported vertical accuracy) instead of used raw.
- New harsh-day test (stopped chairs, flat lifts, slow greens, ±2.5 m altitude noise).

## 0.3.4
- Lifts: smooth, quiet, steady movement that is not a descent (flat sections of chairlifts, gondolas, T-bars) is now LIFT instead of REST.
- Top speed only counts while riding, never on a lift.

## 0.3.3
- Vertical accuracy: barometer smoothing and a noise deadband, so altitude jitter is no longer summed as descent/ascent (run drop, day totals and live drop).

## 0.3.2
- Much more accurate speed: Kalman-filtered Doppler speed, cross-checked against track displacement (a contradicting Doppler is ignored), outlier/acceleration gating, standing jitter no longer adds speed or distance. Verified on emulator-simulated GPS (36 km/h shown as ~37, standing as 0).

## 0.3.1
- Update-flow end-to-end test workflow (`Update E2E`); no functional changes.

## 0.3.0
- Obtainium-style in-app updates: check GitHub Releases, download the APK with a progress bar, verify its SHA-256, install through Android's package installer. One card shows every state (available / downloading / installing / error) on Home and in Settings.
- Releases are now signed with a stable release key, so updates install over the previous version. **Builds before 0.3.0 were debug-signed: uninstall them once, then install 0.3.0.**

## 0.2.0
- Map rewrite: full-screen interactive map (pinch/pan/rotate, tap-to-inspect, scrub slider, per-run focus, fit, street/topo layers, colour mode, 3D). The map no longer lives inside the scrolling page, so it cannot fight page scrolling; the day page shows a fast canvas preview instead.
- Map data is built off the UI thread and capped in size, so long days stay smooth; style is created once instead of on every recomposition.
- Recording screen: Stop / Pause are pinned at the bottom and always visible; tighter huge-speed layout; live map can be enlarged and set to follow you.
- Demo route now winds like a real mountain; demo no longer opens the day twice.
- CI: Android emulator end-to-end tour with screenshots on every push.

## 0.1.2
- In-app update check against GitHub Releases (daily, can be switched off; manual "Check now" in Settings). Shows a banner with Download / What's new.

## 0.1.1
- Live map on the recording screen (follows your position, draws the trail).
- Map of the run (with top-speed marker) in the run detail sheet.

## 0.1.0 — first release
- Foreground-service recording (GPS + barometer + accelerometer + gyro), resumes after process death.
- Automatic LIFT / PAUSE / RIDE detection (state machine with hysteresis, GPS-dropout handling, run merging) with unit tests.
- Per-run stats, run badges, day timeline, speed/state-coloured map (MapLibre + OSM, plain-canvas offline fallback), charts, share card.
- Manual correction: relabel segments, split runs. Lifetime/season stats, achievements, friend compare via file.
- JSON + GPX export, JSON import. Demo mode. English + Dutch. Material 3 Expressive, dynamic colour, AMOLED, reduced motion.
- Known gaps: see README "Not done / not tested".
