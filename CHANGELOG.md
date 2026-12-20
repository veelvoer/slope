# Changelog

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
