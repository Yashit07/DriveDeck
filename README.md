# DriveDeck — Personal Android Head-Unit Launcher

DriveDeck is a completely free, personal, native Kotlin Android head-unit launcher engineered specifically for **Rockchip `auto_rk_t20`** (`rk30sdk/rk30board`, ARMv8 4 cores, real Android 11 / **API 30**, patch `2021-10-01`, build `RD2A.211001.002.V2.00.02-20260201`, RAM 3959 MB, `1280×720` @ 160 dpi / `1067×600` layout units).

No trial, no licence check, no activation, no account, no subscription, no ads, no analytics, no payment screen, and **no Google Play Services dependency**.

---

## Why Native Kotlin + Lightweight XML/Custom Canvas Views (Not Compose)?

- **Fast cold start & smooth 60fps on 4-core ARMv8 / 4 GB RAM / API 30:** Zero Jetpack Compose runtime initialization, recomposition tracking, or extra GC churn.
- **Strict API 30 compilation:** Built with `minSdk = 23`, `compileSdk = 30`, `targetSdk = 30`. Compiling against the actual API 30 SDK jar guarantees no API > 30 call slips in without a runtime guard (it caught `android:clipToOutline` during development!).
- **Compact footprint:** Signed release APK is **4.2 MB**; debug APK is **5.5 MB**.
- **Bespoke automotive rendering:** Custom hardware-accelerated Canvas views (`CarStudioView`, `BadgeEmblemView`, `WaveVisualizerView`, `GaugeArcView`, `OfflineMapGridView`, `MiniHomePreviewView`) deliver flagship obsidian styling, instant theme switching across 7 themes, tabular numerals, and smooth headlight fades.

---

## Headlight, Blinker & Key-Off Signal Investigation

| Signal | Investigation & Findings | Implementation |
| --- | --- | --- |
| **Headlights (`carletter_night_mode`)** | No official public CarLetter documentation exists for `carletter_night_mode`, so it may live in `Settings.System`, `Settings.Global`, `Settings.Secure`, or a vendor broadcast. | Watches `carletter_night_mode` via `ContentObserver` across **System, Global, and Secure** tables + passive dynamic receivers for common CarLetter/Rockchip/MTC/FYT/iMotor night-mode broadcasts (`carletter_night_mode`, `com.carletter.night_mode`, `com.carletter.car.NIGHT_MODE`, `com.microntek.lamp`, `com.syu.ms.light`, `com.tw.light`, etc.) + **offline NOAA Sunset** and **Manual toggle** fallbacks. Live source & raw value shown in Diagnostics. |
| **Blinkers / Indicators** | Checked Android public SDKs, public CarLetter/iMotor docs, Rockchip MCU/CAN patterns, and **SAE J1979 OBD-II Mode 01**. Standard OBD-II does **not** expose turn-signal PIDs; Mahindra XUV300 body signals are not publicly documented Mode 01 PIDs. On Rockchip units, blinkers pass from BCM → CAN decoder box → MCU serial UART → private vendor services (unreachable from a normal non-root app without Accessibility/overlay abuse). | **Never fakes live blinker state.** Passively listens for optional known broadcasts if present; honestly reports unavailability in Diagnostics; implements amber indicator glow animation on **Welcome & Goodbye sequences** plus a clearly labelled **Demo Toggle** in Settings. |
| **Key-Off / ACC / Sleep** | Many Rockchip head units cut 12V ACC power instantly (0 s grace) while others send `ACTION_SCREEN_OFF` or `ACTION_SHUTDOWN` first. | Listens to `ACTION_SCREEN_OFF/ON`, `ACTION_SHUTDOWN`, `ACTION_POWER_DISCONNECTED/CONNECTED`, and common Rockchip/MTC/CarLetter/iMotor ACC intents. If the unit cuts power instantly, the Goodbye screen cannot execute before power loss — reported honestly in Diagnostics. Includes manual **Preview Goodbye** in Settings. |

---

## Privacy & Documented Network Endpoints

All personal data (driver name, car name/plate, imported photo, custom audio, trip log, best 0–60/0–80/0–100 times, layout, preferences) stays **100% local** in app-private storage. Nothing is logged or uploaded. Scrubbed diagnostics exports explicitly exclude names, plates, coordinates, contacts, and personal file paths.

Network is used **only** for features you keep enabled:
- `https://tile.openstreetmap.org` — live OpenStreetMap tiles inside the Home map card (no Google Play Services; gracefully falls back to `OfflineMapGridView` radar grid when offline/disabled).
- `https://nominatim.openstreetmap.org` — reverse-geocoded street label (optional, cached, graceful fallback).
- `https://api.open-meteo.com` — outside temperature & weather condition (optional, no API key/account, cached, graceful `Offline` state).
- `https://api.github.com/repos/Yashit07/DriveDeck/releases/latest` — free, tokenless in-app self-updater check (on launch & every 6 hours when online; can be toggled off in Settings).
- **One-time local LAN HTTP server (`http://<lan-ip>:<port>/upload/<random-token>`)** — runs **strictly while the QR Upload screen is open**, expires after 1 upload or 5 minutes, zero cloud.

---

## In-App Self-Updater (Added in v1.1.0)

DriveDeck checks public GitHub Releases (`Yashit07/DriveDeck`) with **no auth token or account**:
- Checks on launch and once every 6 hours while running (only when online and Auto-Check is enabled).
- When a newer `vX.Y.Z` tag is published, shows a small non-blocking **`Update available`** pill on Home (hidden while driving; respects Driving Lock).
- Tapping shows version, release notes, APK size, and **Install / Later**. Never auto-installs without your tap.
- Downloads the `.apk` asset into app cache with a progress bar, verifies exact byte size against GitHub metadata, checks `Install unknown apps` permission for DriveDeck only (with a one-time walkthrough if needed), and launches the system installer via `FileProvider`.
- Same signing key preserves all settings, photo, custom audio, layout, and logs. After updating, Home displays a one-time **`Updated to vX.Y.Z`** pill.
- Settings → **Updates** shows current version, auto-check toggle, last-checked time, and **Check for updates now**. Diagnostics includes an **Updates** row.
- See [RELEASE.md](RELEASE.md) for how to publish future releases.

Safety guarantees:
- **NO** Accessibility Service, **NO** Device Admin, **NO** `SYSTEM_ALERT_WINDOW` ("draw over other apps" overlay), **NO** background microphone (`RECORD_AUDIO` requested **only** if you tap Live Mic Beat inside the Music screen and stopped immediately on exit), **NO** root, **NO** Play Protect disabling.
- Reverse camera, steering controls, radio, and Bluetooth calls remain 100% firmware-controlled.
- OBD overheat/not-charging alerts while CarPlay is foreground use standard high-priority Android **Notifications** (never blocking overlays).

---

## Build Artifacts, Sizes, Signatures & SHA-256

| Artifact | Path | Version | Size | SHA-256 |
| --- | --- | --- | --- | --- |
| **Debug APK** | `app/build/outputs/apk/debug/app-debug.apk` | `1.0.0-debug` (`versionCode 1`) | `5,749,103 bytes (5.5 MB)` | `82c2ba93b3bf56e29c61fb003bd0e2f8192bb66a41596e0aad6c084274316363` |
| **Signed Release APK** | `app/build/outputs/apk/release/app-release.apk` | `1.0.0` (`versionCode 1`) | `4,456,122 bytes (4.2 MB)` | `4e1ff86ca29926e90b0914f3d19863426e47248a6bc67b731927961555db590c` |

Full Release APK SHA-256:
```
4e1ff86ca29926e90b0914f3d19863426e47248a6bc67b731927961555db590c
```
Release Certificate (`apksigner verify --print-certs`):
- DN: `CN=Yashit DriveDeck Personal, OU=Personal, O=DriveDeck, C=IN`
- SHA-256: `7a4f9bbca3447ea7cf738d4fc1ddcc381a2ddaf2e387129a8f7b331537dad8bf`
- Keystore stored **outside** git at `/Users/yashit/.gemini/antigravity/scratch/drivedeck-keystore/drivedeck-release.jks` (never commit keys or passwords!).

---

## Acceptance Test Report

| Test Area | Status | Evidence | Limitation / Note |
| --- | --- | --- | --- |
| Gradle build (`compileSdk 30`, `targetSdk 30`, `minSdk 23`) | **PASS** | `BUILD SUCCESSFUL` for `assembleDebug`, `assembleRelease`, `lintDebug`, `lintVitalRelease` | Compiled against real `platforms/android-30` SDK |
| Release APK signing & verification | **PASS** | `apksigner verify --print-certs` succeeded; installed cleanly on emulator | Self-signed personal key backed up outside git |
| JUnit unit tests (ELM327 parser, FakeElm327Source, DTC dictionary, SunsetCalc, Themes/Weather) | **PASS** | 9/9 unit tests passed (`0 failures`, `0 errors`) | Pure JVM tests |
| Android Lint (`lintDebug` / `lintVitalRelease`) | **PASS** | `0 errors` after fixing `insetsController`, `RECEIVER_EXPORTED` reflection guard, `SunsetCalc` indentation | Non-fatal style/translation warnings remain |
| API 30+ runtime stability & immersive mode | **PASS** | Caught & fixed real `DecorView.getWindowInsetsController()` NPE on launch; `FATAL EXCEPTION count: 0` across all 4 viewport passes | Verified on API 37 emulator with `targetSdk 30` |
| Home layout at `1280×720` (`160 dpi`) | **PASS** | Inspected `screenshots/1280x720/01_home.png` — zero clipping/overlap | Exact primary resolution |
| Home layout at `1280×720 @ 192 dpi` (`1067×600 dp`) | **PASS** | Inspected `screenshots/1280x720_192dpi/01_home.png` — zero clipping/overlap | Matches unit's reported `1067×600` layout units |
| Alternate widths `1024×600` & `1920×720` | **PASS** | Inspected `1024x600/01_home.png`, `1024x600/06_sport.png`, `1920x720/01_home.png`, `1920x720/08_engine_sim_obd.png`, `1920x720/14_settings.png` | Clean scaling across all 3 sizes |
| Welcome & Goodbye sequences | **PASS** | Inspected `02_welcome.png`, `16_goodbye.png` (headlights ON, greeting, today's drive time/distance, tap-to-skip) | Real key-off instant-cut behaviour depends on head unit |
| Setup Wizard (8 steps + live preview) | **PASS** | Inspected steps 1, 4, 8; caught & fixed `MiniHomePreviewView` clock/title overlap and verified clean capture | All 8 steps navigable Back/Next/Skip |
| Music screen + 3D waves + Mic OFF by default | **PASS** | Inspected `05_music.png` — glowing 3D waves, `Mic Beat: OFF`, graceful `No song info permission` state | Real mic beat FFT untested on emulator mic hardware |
| Sport screen + dial + warning + 0–60/80/100 panel | **PASS** | Inspected `06_sport.png` — big `0 km/h` dial, track warning, armed run panel, saved best times | Live vehicle 0–100 timing requires road/track test |
| Engine (OBD) empty + simulated ELM327 + overheat/not-charging | **PASS** | Inspected `07_engine_empty.png` (`-- No OBD`), `08_engine_sim_obd.png` (6 live dials + `P0401`/`P2453`), `09_engine_overheat.png` (`111°C`, `11.7V`, `-- Unsupported FUEL`), plus live heads-up notification in `11_car_editor.png` | Tested with `FakeElm327Source`; real ELM327 hardware is `NOT RUN` |
| App Drawer + Search + Favs/Hide/Large/Stock Home | **PASS** | Inspected `10_drawer.png` — 5-col large cards, clean search bar & chips | Stock launcher button points to `com.android.launcher3` |
| Car Studio + Library + Photo Tools + QR Upload | **PASS** | Inspected `11_car_editor.png` and `12_qr_upload.png` (valid QR, random hex token, 5-min expiry) | Phone camera scan over local Wi-Fi hotspot is `NOT RUN` |
| Diagnostics screen (all rows + scrubbed export) | **PASS** | Inspected `15_diagnostics.png` — Unit, API, patch, build, board, CPU, RAM, px/dpi, layout units, OBD, etc. | Real `auto_rk_t20` hardware values will appear on unit |
| Offline map & weather fallback | **PASS** | Verified live dark OSM tiles (`CA 20` / `New Delhi`), live Open-Meteo (`8°C DRIZZLE`), and offline radar grid (`OfflineMapGridView`) | Verified without Google Play Services |
| Headlights `carletter_night_mode` real switch | **NOT RUN** | Simulated ON/OFF tested visually (`02_welcome.png`, `03_home_headlights_on.png`, `16_goodbye.png`) | Must be verified with real car stalk on `auto_rk_t20` |
| Live blinkers/indicators from car CAN/MCU | **FAIL / UNAVAILABLE** | Verified no public Android/CarLetter/iMotor API or SAE J1979 Mode 01 PID exposes blinkers | Safe fallback implemented (Welcome/Goodbye + labelled Demo toggle) |
| Real CarLetter (`com.carletter.car`) launch & media metadata | **NOT RUN** | Missing-app graceful error tested; `com.carletter.car` not installed on emulator | Must be verified on `auto_rk_t20` |
| Real Bluetooth app (`com.imotor.contacts`) launch | **NOT RUN** | `com.imotor.contacts` not installed on emulator | Must be verified on `auto_rk_t20` |
| Real reverse camera / steering controls / BT call non-blocking | **NOT RUN** | Zero overlay / Accessibility / Device Admin verified in Manifest | Must be verified parked on `auto_rk_t20` |
| Real Android 11 API 30 unit cold start & ACC sleep/wake | **NOT RUN** | Verified on API 37 emulator (`targetSdk 30`) | Must be verified on `auto_rk_t20` |
| Real ELM327 Bluetooth/Wi-Fi adapter + parked DTC clear | **NOT RUN** | Unit-tested & simulated with `FakeElm327Source` | Must be verified on your XUV300 W6 Diesel |

---

## Manual On-Car Checklist (Parked / Driving)

### Parked Checks
1. Install `app-release.apk` (see [INSTALL.md](INSTALL.md)); confirm it opens cleanly before setting default Home.
2. Check **Diagnostics** shows real `auto_rk_t20`, `API 30`, patch `2021-10-01`, `3959 MB` RAM, `1280×720 / 160 dpi`, `1067×600 dp`, CarLetter state, iMotor state, song-info `Allowed`, storage prompt.
3. Grant **Storage** and **Location** permissions; confirm **Song Info** stays enabled.
4. Import your real black XUV300 studio photo (USB or phone QR upload over hotspot); tune darken/reflection sliders and tap **Glow Points** to align both headlights.
5. **Flip your real headlight switch ON/OFF** and check Diagnostics → *Headlight-link state* to confirm whether `carletter_night_mode` updates live; switch to Sunset/Manual fallback if needed.
6. Tap **Map Card** → confirm `com.carletter.car` opens; play music in CarLetter/Bluetooth → confirm title/artist/controls update on Home & Music screen.
7. Tap **Phone** dock button → confirm `com.imotor.contacts/.ui.MainActivity` opens.
8. Test **Reverse Gear** — confirm reverse camera displays immediately with zero delay or overlay.
9. Test **Steering Wheel Controls** & an incoming **Bluetooth Call** — confirm audio greeting mutes during call and firmware controls behave normally.
10. Turn **Key OFF / ACC OFF** — note whether the unit gives 2–5 s for Goodbye sequence or cuts power instantly.
11. If using an ELM327 adapter: pair/connect in **Engine (OBD)**, check live RPM/coolant/battery/fuel/load (unsupported PIDs remain `--`), read codes, and confirm clear codes button prompts confirmation while parked.
12. Verify **Stock Home** button in App Drawer / Settings safely returns to `com.android.launcher3`.

### Driving Checks (Quick Glance Only — Passenger Helps)
13. Confirm Home clock, map card, music controls, and bottom pills stay legible at a glance.
14. Confirm **Driving Lock** shows parked confirmation if tapping Settings/Edit while GPS speed > 5 km/h.
15. Confirm CarPlay/Bluetooth track changes reflect smoothly without interrupting audio.

---

## What to Try First on the Car

1. **Install** `app-release.apk` via USB stick (allow install for File Manager only).
2. **Open DriveDeck** and verify **Stock Home** works in App Drawer before setting it as default Home.
3. **Import your black XUV300 studio photo** (USB or QR Upload from your phone on the car hotspot).
4. **Place your two headlight glow points** once inside *Car Studio → Glow Points*.
5. **Flip your real headlights ON/OFF** and watch your XUV300's headlights fade on/off in sync (check *Diagnostics → Headlight-link state* if needed).
6. **Tap the Map Card** to launch CarLetter (`com.carletter.car`) and play a track to test the Music card + 3D wave screen.
7. **Pair an ELM327 OBD-II adapter** in *Engine (OBD)* if you have one (optional — everything works without it).
