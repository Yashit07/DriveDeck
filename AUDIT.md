# DriveDeck Complete External Audit Bundle

- **Date:** 2026-12-30 (IST)
- **Git commit audited:** `fc3a0de` (`main`) — no app code changed during this audit.
- **Target hardware (from user's brief):** Rockchip `auto_rk_t20`, board `rk30sdk`/`rk30board`, ARMv8 4 cores, real Android 11 (API 30), patch `2021-10-01`, build `RD2A.211001.002.V2.00.02-20260201 release-keys`, RAM 3959 MB, `1280×720` @ 160 dpi (`1067×600` layout units), `com.carletter.car`, `com.imotor.contacts/.ui.MainActivity`, `com.android.launcher3`, `com.android.settings`.
- **Test host environment:** macOS arm64, OpenJDK `17.0.21.0.3`, Gradle `8.9`, Android SDK `platforms/android-30` (compile) + `build-tools/36.0.0`, emulator `Medium_Phone_API_37.0` (`google_apis_playstore/arm64-v8a`, API 37, `-cores 4 -memory 4096 -no-audio -gpu swiftshader_indirect -no-window`), resized via `adb shell wm size 1280x720` / `wm density 160`.
- **Fresh screenshots directory:** `audit/screenshots/` (26 PNGs captured at `1280×720`).

---

## 1. Acceptance Test Report

Every requirement from the original 5-page PDF brief is listed below. Nothing is upgraded to `PASS` based on code inspection alone. If an interactive flow or hardware dependency was not executed end-to-end, it is marked `NOT RUN`.

### A. Build, Signing, Unit Tests & Static Checks

| # | Test | Status | Exact Command Run | Exact Output / Evidence |
| --- | --- | --- | --- | --- |
| 1 | Gradle build (`compileSdk 30`, `targetSdk 30`, `minSdk 23`) produces debug & signed release APKs | **PASS** | `export JAVA_HOME=/opt/homebrew/opt/openjdk@17 && gradle -p DriveDeck testDebugUnitTest assembleDebug assembleRelease lintDebug --no-daemon` | `BUILD SUCCESSFUL in 41s` (commit `fc3a0de` source; `app-release.apk`: `4456122` bytes; `app-debug.apk`: `5749103` bytes). `aapt dump badging` confirms `platformBuildVersionCode='30' compileSdkVersion='30' sdkVersion:'23' targetSdkVersion:'30'`. |
| 2 | Release APK signature verification | **PASS** | `apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk` | Exit `0`. `Signer #1 certificate DN: CN=Yashit DriveDeck Personal, OU=Personal, O=DriveDeck, C=IN`, SHA-256 `7a4f9bbca3447ea7cf738d4fc1ddcc381a2ddaf2e387129a8f7b331537dad8bf`. (Standard JAR `META-INF/*.version` warnings printed.) |
| 3 | JVM unit test suite (re-run fresh during audit with `--rerun-tasks`) | **PASS** | `export JAVA_HOME=/opt/homebrew/opt/openjdk@17 && gradle -p DriveDeck testDebugUnitTest --rerun-tasks --no-daemon --console=plain` | `BUILD SUCCESSFUL in 1m 42s`, `27 actionable tasks: 27 executed`. XML results (`2026-12-30T09:07:52Z`): `DtcDictionaryTest` (2/2), `Elm327ParserTest` (3/3), `SunsetCalcTest` (2/2), `ThemeAndWeatherTest` (2/2) — **9/9 passed, 0 failures, 0 errors**. |
| 4 | Android Lint (`lintDebug`) | **PASS** | Parsed `app/build/reports/lint-results-debug.html` (generated during `lintDebug`) | `ERRORS_COUNT: 0`, `SUM_WARNINGS: 254` across 16 warning categories (`DefaultLocale`: 24, `GradleDependency`: 6, `DiscouragedApi`: 11, `DrawAllocation`: 16, `NotifyDataSetChanged`: 2, `ObsoleteSdkInt`: 1, `UseCompoundDrawables`: 1, `DisableBaselineAlignment`: 2, `NestedWeights`: 2, `Overdraw`: 1, `UnusedResources`: 17, `UselessParent`: 1, `IconLauncherShape`: 5, `IconDuplicates`: 5, `SetTextI18n`: 132, `HardcodedText`: 28). Note: `ExpiredTargetSdkVersion` and `OldTargetApi` are disabled in `app/build.gradle.kts` because API 30 is required. |
| 5 | Forbidden permissions/services & Play Services absent | **PASS** | `grep` on `app/src/main/AndroidManifest.xml`, `app/build.gradle.kts`, and `aapt dump permissions app-release.apk` | `NONE forbidden permissions/services` (`SYSTEM_ALERT_WINDOW`, `BIND_ACCESSIBILITY_SERVICE`, `BIND_DEVICE_ADMIN` absent). `NO Google Play Services / Firebase dependencies`. `NO READ_MEDIA permissions`. |
| 6 | Release APK installs and launches cleanly | **PASS** | `adb install -r app-release.apk && adb shell am start -n com.yashit.drivedeck/.ui.HomeActivity` | `Performing Streamed Install / Success`; `mCurrentFocus=Window{... com.yashit.drivedeck/com.yashit.drivedeck.ui.HomeActivity}` (verified earlier in session). Not re-launched during this read-only screenshot pass (which ran `com.yashit.drivedeck.debug`). |
| 7 | Crash-free launch of all screens during fresh audit screenshot pass | **PASS** | `adb logcat -d -s AndroidRuntime:E \| grep -c 'FATAL EXCEPTION'` | `0` fatal exceptions across all 26 fresh `1280×720` launches (including revoked permissions and missing-CarLetter tap). |

### B. Brief Feature Requirements (Tested vs Not Run)

| # | Requirement from Brief | Status | Command / Evidence | Notes / Limitation |
| --- | --- | --- | --- | --- |
| 8 | Completely free personal app (no trial, licence, activation, account, subscription, ads, analytics, payment) | **PASS** | Visually inspected all 26 screenshots in `audit/screenshots/`; `grep` shows zero Play Services/Firebase/ad SDKs | No trial badge, login, or paywall rendered anywhere. |
| 9 | Home layout at `1280×720` (`160 dpi`): clock top-left, left dock, car centre-left + `W6` + `MAHINDRA XUV 300` + `SPORT` pill, live OSM map top-right, music card below, 3 pills bottom | **PASS** | `audit/screenshots/10_home_default.png` | Zero fatal clipping. See Section 2 for exact minor visual/touch-target findings. |
| 10 | Layout verification at `1280×720 @ 192 dpi` (`1067×600 dp`) | **PASS** | Previous session capture `screenshots/1280x720_192dpi/01_home.png` (visually inspected; NOT re-captured in this 1280×720-only audit pass) | Only Home was visually inspected at `192 dpi` (not every secondary screen). |
| 11 | Layout verification at `1024×600` and `1920×720` | **PASS** *(Home/Sport/Engine/Settings spot-checked)* / **NOT RUN** *(every secondary screen visually)* | Previous session captures `screenshots/1024x600/` and `screenshots/1920x720/` had 0 crashes; only `01_home`, `06_sport`, `08_engine_sim_obd`, `14_settings` were visually inspected. | Full visual inspection of every screen at `1024×600` and `1920×720` was **NOT RUN** in this pass. |
| 12 | Welcome sequence hero frame & text (`Welcome back, Yashit`, tap-to-skip hint) | **PASS** *(static hero frame only)* | `audit/screenshots/09_welcome_sequence.png` via `--es sim_mode welcome --ez jump_hero true` | Intermediate animation frames (badge glow-in → morph to horizontal line of light → car rise) and actual tap-to-skip gesture were **NOT RUN** / visually verified frame-by-frame. |
| 13 | Welcome audio plays over music without pausing it, call/media mute, delay, cooldown, cold boot vs wake | **NOT RUN** | Never executed on emulator or device with playing audio/call | Code exists in `AudioGreetingManager.kt`, but audio-over-music mixing, delay, cooldown, and mute guards were never actually tested at runtime. |
| 14 | Goodbye sequence visual frame (car headlights ON, today's drive time/distance, driver name) | **PASS** *(static hold frame only)* | `audit/screenshots/23_goodbye_sequence.png` via `GoodbyeActivity --ez hold true` | Double amber lock blink animation, soft chime audio, fade-to-black timing, and key-off trigger broadcast were **NOT RUN**. |
| 15 | Setup wizard 8 steps render with progress bar, Back/Next/Skip, live preview | **PASS** | `audit/screenshots/01_setup_step1_welcome.png` through `08_setup_step8_safety_finish.png` | All 8 steps visually inspected individually. Interactive Back/Next/Skip tap-through was **NOT RUN** (steps were opened via `--ei start_step N`). |
| 16 | 7 colour themes change icons, sliders, map tint, Sport dials, setup, settings, dialogs | **NOT RUN** *(only Racing Red visually captured)* | `ThemeAndWeatherTest.sevenThemesPresentAndRacingRedIsFirst` passed on JVM (enum names/count only) | Switching to Ice Blue, Amber, Violet, Ember, Green, Classic and visually inspecting UI/map/Sport dials/dialogs was **NOT RUN**. |
| 17 | Day / Night theme mode switch | **NOT RUN** | Never switched to `Always Day` and captured | Only Night/Auto obsidian palette was visually verified. |
| 18 | Music screen: big title over 3D waves, Mic OFF by default | **PASS** *(empty/no-perm state only)* | `audit/screenshots/13_music_waves_mic_off_no_perm.png` | Real playing song metadata/album art/seek bar from CarLetter or Bluetooth was **NOT RUN** (no active MediaSession or Notification Access on emulator). |
| 19 | Music screen opt-in Live Mic Beat (requests `RECORD_AUDIO` only on Music screen, stops on leave) | **NOT RUN** | Mic toggle remained OFF; permission dialog and `AudioRecord` FFT loop were never executed | Real audio reactivity untested. |
| 20 | Sport screen: dial, track/closed-road warning, `0–60` / `0–80` / `0–100` selector, best times card | **PASS** *(static idle/no-GPS state only)* | `audit/screenshots/14_sport_gps_zero.png` and `25_sport_permissions_denied.png` | Actual timed `0–60`/`0–80`/`0–100` run with moving GPS/OBD mock speed, Result Card, and persistence of best times were **NOT RUN**. |
| 21 | Engine (OBD) empty state (no adapter, no fake values) | **PASS** | `audit/screenshots/15_engine_obd_empty.png` | All 6 gauges show `--` with `No OBD`. |
| 22 | Engine (OBD) simulated ELM327 data, DTC plain-words decode, unsupported PID blank, overheat & not-charging banners + notification | **PASS** *(simulated `FakeElm327Source` only)* | `audit/screenshots/16_engine_obd_simulated_dtcs.png` (`2150 rpm`, `89°C`, `14.1V`, `63%`, `48 km/h`, `35%`, `P0401`, `P2453`) & `17_engine_obd_overheat_not_charging.png` (`111°C`, `11.7V`, `-- Unsupported FUEL`, red warning banner + heads-up notification) | Real ELM327 Bluetooth/Wi-Fi connection, auto-reconnect, Trip Log recording, and actual DTC clear flow (parked vs moving) were **NOT RUN**. |
| 23 | ELM327 Mode 01/03/07/04 parsing & no-fake-values contract | **PASS** *(JVM unit test)* | `Elm327ParserTest` (3/3 passed) and `DtcDictionaryTest` (2/2 passed) | Tested against synthetic hex strings & `FakeElm327Source`, not real ECU frames. |
| 24 | Diagnostics screen renders expected rows (unit, API, patch, build, board, CPU, RAM, px/dpi, layout units, OBD, etc.) | **PASS** *(rows 1–10 visually; rows 11–24 NOT visually captured)* | `audit/screenshots/22_diagnostics.png` | Rows 11–24 (projection, home, BT, volume, storage, song-info, headlights, blinkers, overlay, key-off, location, mic, TTS, media) are below the fold and were **NOT** scrolled/captured, and tapping a row for its cause/fix dialog + scrubbed export were **NOT RUN**. |
| 25 | Headlight sensing (simulated ON/OFF visually on Home) | **PASS** *(in-memory debug simulation only)* | `audit/screenshots/10_home_default.png` (OFF) vs `11_home_headlights_on.png` (ON) | Testing via `adb shell settings put global carletter_night_mode 1` or vendor broadcast intent was **NOT RUN**; testing with the real car light stalk is **NOT RUN**. |
| 26 | Sunset offline sunrise/sunset calculator | **PASS** *(JVM unit test)* | `SunsetCalcTest` (2/2 passed: Delhi noon = day, midnight = night; summer day > winter day) | End-to-end UI switch on `Follow Sunset` mode was **NOT RUN**. |
| 27 | Live blinker/indicator sensing from car CAN/MCU/CarLetter/iMotor/OBD | **FAIL** *(platform/hardware unavailable)* | Web & spec check confirmed no public Android API, no public CarLetter/iMotor intent, and no standard SAE J1979 Mode 01 PID carries turn signals. | Never faked. Fallback shipped: amber glow animations on Welcome/Goodbye + clearly labelled Demo toggle in Settings. Demo toggle visual blink was **NOT RUN**. |
| 28 | Key-off / ACC sleep/wake detection | **NOT RUN** | Broadcasts registered in `VehicleSignalMonitor.kt`, never injected or tested on real unit | Real head units may cut 12V ACC power instantly (0 s grace). |
| 29 | Missing CarLetter error handling on map card tap | **PASS** | `adb shell input tap 1040 220` → `audit/screenshots/26_error_missing_carletter_dialog.png` | Displays `"CarPlay / CarLetter Not Found — App \"com.carletter.car\" is not installed on this unit."` with `Dismiss` / `Open Settings`. |
| 30 | Offline map grid & weather fallback | **PASS** | `audit/screenshots/12_home_offline_no_map_no_weather.png` (tiles & weather disabled) | Map fell back cleanly to `OfflineMapGridView` (`Offline map`). Note: cached weather `8°C*` remained visible rather than clearing. |
| 31 | Denied permissions (Location & Storage revoked) | **PASS** *(no crash; partial UI test)* | `adb pm revoke` + `24_home_permissions_denied.png` (`Location permission off` chip), `25_sport_permissions_denied.png` (`--`, `GPS permission off`), `05_setup_step5_permissions.png` (Storage `Allow`) | Note: on `24_home_permissions_denied.png`, `osmMapView` still drew cached/online tiles centred on hardcoded New Delhi fallback (`28.6139, 77.2090`). |
| 32 | App drawer renders launchable apps + search/favs/hidden/large/stock home UI | **PASS** *(render only)* | `audit/screenshots/18_app_drawer.png` | Interactive search typing, favourite pinning, hide/unhide, custom reorder, compact toggle, pin-to-dock, and Stock Home launch were **NOT RUN**. |
| 33 | Car Studio & Photo Tools UI renders | **PASS** *(render only; scrolled top section)* | `audit/screenshots/19_car_studio_editor.png` | Paint/rim/body-style selection, plate edit, USB/storage photo import, zoom/pan/brightness/contrast/darken/feather/reflection sliders, copy prompt button, corrupt photo fallback, and tap-to-place headlight calibration were **NOT RUN**. |
| 34 | One-time local-network QR Upload screen renders QR + random token + countdown | **PASS** *(render only)* | `audit/screenshots/20_qr_upload_local_server.png` (`http://10.0.2.15:34271/upload/2c1a57ed...`, `Expires in 4:57`) | Actual HTTP GET/POST file upload from a phone or curl, single-use invalidation, expiry shutdown, and server-stop-on-exit were **NOT RUN**. |
| 35 | Settings screen renders above-the-fold sections | **PASS** *(render only)* | `audit/screenshots/21_settings.png` | Scrolling through all 8 sections, Backup Export/Import JSON + missing-media warnings, separate Reset actions, Driving Lock parked confirmation (> 5 km/h), and offline TTS check were **NOT RUN**. |
| 36 | Real CarLetter launch & music metadata (`com.carletter.car`) | **NOT RUN** | Not installed on emulator | Manual on-car check required. |
| 37 | Real Bluetooth/Phone launch (`com.imotor.contacts/.ui.MainActivity`) | **NOT RUN** | Not installed on emulator | Manual on-car check required. |
| 38 | Real reverse camera / steering wheel controls / Bluetooth calls non-blocking | **NOT RUN** | No vehicle hardware on emulator | Only manifest absence of overlays/Accessibility/Device Admin verified. |
| 39 | Real `auto_rk_t20` Android 11 (API 30) performance, cold start, low memory, Wi-Fi/BT ELM327 | **NOT RUN** | Emulator ran API 37, not Rockchip `auto_rk_t20` API 30 | Manual on-car check required. |
| 40 | Home long-press pill picker, edit mode add/remove/reorder, dock configuration, uninstalled dock shortcut fix-it dialog, brightness popup | **NOT RUN** | Not interactively exercised on emulator | Only static initial rendering captured. |
| 41 | Custom audio import (MP3/M4A/WAV/OGG/OPUS ≤20s), loudness normalization, trim, fade, corrupt audio fallback | **NOT RUN** | Not interactively exercised on emulator | No real audio file was imported or played. |

---

## 2. Fresh 1280×720 Screenshots & Honest Visual Inspection

All 26 screenshots below were freshly captured on `emulator-5554` (`1280×720`, `160 dpi`, `com.yashit.drivedeck.debug`) into `audit/screenshots/` and personally inspected. Issues are listed plainly, including minor ones.

| File | Size (bytes) | Visual Inspection Findings (Honest) |
| --- | --- | --- |
| `01_setup_step1_welcome.png` | 62,993 | No overlap or clipping. `Skip Setup` button height is `40dp` (< 48dp driving target). Live preview car silhouette is a plain dark rounded rectangle placeholder, not the SUV illustration. Footer text under preview is `10.5sp` (small). |
| `02_setup_step2_you_and_car.png` | 60,550 | Clean, readable inputs (`Yashit`, `Mahindra XUV300`, `W6 Diesel`, `Welcome back, Yashit`, `XUV 300`). Same `40dp` `Skip Setup` target and `10.5sp` preview caption. |
| `03_setup_step3_car_picture.png` | 67,795 | No clipping/overlap. Two action buttons (`44dp` tall, slightly under 48dp). Empty vertical space below buttons inside the left card. |
| `04_setup_step4_sound_badge.png` | 69,952 | `"Spoken Welcome (Offline TTS)"` chip text sits very tight against left/right chip borders. All badge/sound chips are `38dp` tall (< 48dp). Missing inline controls for trim, fade, delay, cooldown, cold-boot/wake, and mute toggles (those exist only in Settings). |
| `05_setup_step5_permissions.png` | 63,385 | No clipping. **`Storage / USB` shows `Allow` (ungranted)** even though `adb install -g` was used, because API 37 emulator does not auto-grant legacy `READ_EXTERNAL_STORAGE` without `READ_MEDIA_*` / user prompt. `Allow` buttons are `36dp` tall (< 48dp). |
| `06_setup_step6_carplay_bt.png` | 69,244 | Clean, honest `NOT FOUND` status for both `com.carletter.car` and `com.imotor.contacts`. Buttons are `44dp` tall (< 48dp). |
| `07_setup_step7_widgets_theme.png` | 77,224 | No clipping/overlap (`Linked (carletter_night_mode)` fits cleanly). All choice chips are `38dp` tall (< 48dp). No dock shortcut editor inside step 7 (pills preset toggle only). |
| `08_setup_step8_safety_finish.png` | 82,443 | Clean. `Back` and `Launch DriveDeck ✓` are `48dp`. Middle two buttons are `44dp`; `Skip Setup` is `40dp`. |
| `09_welcome_sequence.png` | 191,076 | **Clipping defect:** Right volumetric headlight beam cone hits a hard vertical cutoff at the right edge of `seqCarView` (`activity_home.xml:527`, `layout_marginHorizontal="60dp"`). Also shows only the static hero reveal frame (`jump_hero=true`), not the badge→line-of-light morph animation. Car drawing shows slightly jagged diagonal line anti-aliasing on hood/nose. |
| `10_home_default.png` | 332,065 | **Minor defects:** (1) `tvClock` renders `02:39 PM` cleanly, but top-right `btnSportPill`, `btnHeadlightToggle`, `btnEditLayout` are `38dp` tall (< 48dp). (2) Left dock labels (`Nav`, `Music`, `Phone`, `Apps`, `OBD`, `Set`, `Dim`) are `9.5sp` (below Android's `11sp` guideline). (3) `osmMapView` renders **New Delhi** hardcoded fallback (`HomeActivity.kt:479`) even though the pill accurately says `Waiting for GPS`, with no current-location marker shown on the map. (4) `XUV 300` car is clearly stylized vector art with minor diagonal aliasing, not photorealistic. (5) Top-left weather pill reads `8°C*` (cached). |
| `11_home_headlights_on.png` | 361,794 | Headlights visibly glow ON and `btnHeadlightToggle` highlights red. **Defect:** Right headlight beam cone clips straight vertically at the right edge of `carStudioView`, and the left flare sits slightly high/forward on the near headlamp blade edge. Same `38dp` top buttons and `9.5sp` dock labels. |
| `12_home_offline_no_map_no_weather.png` | 164,797 | Map card cleanly shows `OfflineMapGridView` (`Offline map`). **Minor note:** cached weather `8°C*` / `8°C DRIZZLE` remains displayed even after toggling offline mode (good offline cache behavior, though the bottom pill does not indicate it is cached/stale). |
| `13_music_waves_mic_off_no_perm.png` | 152,188 | 3D waves and `Mic Beat: OFF` render cleanly with zero clipping. **Functional gap spotted:** Subtitle says `"Tap to allow in Settings — controls still work"`, but `MusicActivity.kt` has **no** click listener opening `ACTION_NOTIFICATION_LISTENER_SETTINGS` (`grep` confirmed `NONE in MusicActivity.kt`). Top-right buttons are `44dp` (< 48dp). |
| `14_sport_gps_zero.png` | 59,977 | Clean, zero overlap. `0–60` / `0–80` / `0–100` chips are `44dp` (< 48dp). `Clear` text button in Best Times card has small touch padding (`10dp × 4dp`). |
| `15_engine_obd_empty.png` | 70,058 | Honest `--` + `No OBD` on all 6 gauges. **Minor defects:** (1) `Clear Codes (Parked Only)` button is visually styled as active/enabled even with no adapter connected (safe guard exists on tap, but button looks clickable). (2) `Read` chip is small (~`28dp` tall). (3) `Trip Log` / `Connect OBD` are `44dp` tall. |
| `16_engine_obd_simulated_dtcs.png` | 110,163 | Clean gauges + `P0401` / `P2453` cards. **Defects:** (1) `COOLANT` at `89°C` (normal operating temperature) fills into the red danger zone arc visually because `EngineActivity.kt:168` sets `warnThreshold = 0.80f`, which corresponds to `92°C` on a `-20..120°C` scale (actual warning threshold is `105°C`). (2) `FakeElm327Source` passed `fuelPct=64`, `engineLoadPct=36` which quantized to `63%` and `35%` via 8-bit OBD integer scaling (`(v*255)/100` → `(b*100)/255`). |
| `17_engine_obd_overheat_not_charging.png` | 127,421 | **Covered content / overlap (transient system toast):** Android heads-up notification (`Battery / Charging Warning • Not charging (11.7V while running)...`) covers top-right `Trip Log` / `Disconnect` buttons and slices across the top of the red `OVERHEAT WARNING` / `NOT CHARGING` banner while visible (~5 s). This proves non-overlay system notifications fire, at the cost of temporary overlap. |
| `18_app_drawer.png` | 115,635 | Clean 5-column large grid with zero text clipping. **Defect (side-by-side debug+release installs only):** Release `DriveDeck` (`com.yashit.drivedeck`) appears inside debug DriveDeck's drawer because `AppRepository.kt:32` only excludes `context.packageName` (`com.yashit.drivedeck.debug`). Top chips (`★ Favs`, `Hidden`, `Large`, `Stock Home`) are `44dp` tall (< 48dp). |
| `19_car_studio_editor.png` | 144,008 | Clean split view. `RIM FINISH` chips sit cut off at the bottom fold of the `ScrollView` (normal scroll behavior; remaining rims, plate input, and copyable prompt require scrolling). Top buttons are `42dp`, tabs and paint chips are `38–40dp` (< 48dp). |
| `20_qr_upload_local_server.png` | 37,218 | Crisp QR code, live URL `http://10.0.2.15:34271/upload/2c1a57ed0a29e18e78fd5bc533e594df`, countdown `4:57`, green status line. `Close & Stop Server` is `46dp` (< 48dp). Note: `10.0.2.15` is the emulator NAT address (unusable from a phone outside emulator). |
| `21_settings.png` | 60,103 | Clean above-the-fold layout (`Theme & Display` + start of `Identity, Car & Studio`). **Touch-target issues:** top buttons `42dp`, theme/mode/animation chips `38dp`, `ON`/`OFF` toggle chips `34dp` (< 48dp). Lower sections were scrolled below the fold and not individually photographed. |
| `22_diagnostics.png` | 73,084 | Crisp rows 1–10 (`Unit`, `Android / API`, `Security patch`, `Build`, `Board`, `CPU`, `RAM total / free`, `Screen px / dpi`, `Layout units`, `OBD state`). Rows 11–24 are below the fold and were not photographed. Top buttons are `42dp` (< 48dp). |
| `23_goodbye_sequence.png` | 187,627 | **Clipping defect:** Right volumetric headlight beam cone clips straight vertically at the right edge of `CarStudioView` (`60dp` horizontal margins). Shows static hold frame only (not amber double-blink or fade-to-black). |
| `24_home_permissions_denied.png` | 330,899 | Correctly displays `Location permission off` pill. **Honest bug/quirk:** `osmMapView` still renders hardcoded New Delhi tiles (`HomeActivity.kt:479`) even though location permission is denied and no fix exists, instead of defaulting to `OfflineMapGridView`. |
| `25_sport_permissions_denied.png` | 62,924 | Clean honest denied-permission state: `NO SIGNAL`, `--`, `GPS permission off`. Same `44dp` chips and small `Clear` text target. |
| `26_error_missing_carletter_dialog.png` | 126,291 | Clean modal dialog triggered by tapping the Map Card with `com.carletter.car` absent. Both `Dismiss` and `Open Settings` buttons are `48dp` tall. |

---

## 3. Headlight & Blinker Findings (Exact Code Locations)

### A. Headlight Sensing (`carletter_night_mode` + Fallbacks)

What was implemented in `app/src/main/java/com/yashit/drivedeck/core/VehicleSignalMonitor.kt`:

1. **`ContentObserver` on `carletter_night_mode` across all three Android Settings namespaces** (`VehicleSignalMonitor.kt:155-157`, `356-368`, `424`):
   - `const val CARLETTER_NIGHT_KEY = "carletter_night_mode"` (line `424`)
   - Registers observers on `Settings.Global.getUriFor(CARLETTER_NIGHT_KEY)`, `Settings.System.getUriFor(CARLETTER_NIGHT_KEY)`, and `Settings.Secure.getUriFor(CARLETTER_NIGHT_KEY)` (lines `155-157`).
   - Reads in order `Settings.System` → `Settings.Global` → `Settings.Secure` (lines `356-368`), plus polls every 15 seconds via `periodicCheckRunnable` (lines `144-149`).
   - Interprets `"1"`, `"true"`, `"yes"`, `"on"`, `"night"` (case-insensitive) as ON (lines `370-373`).
2. **Dynamic `BroadcastReceiver` listening for 11 night-mode / lamp / illumination actions** (`VehicleSignalMonitor.kt:129-136`, `176`, `428-440`):
   - `"carletter_night_mode"`
   - `"com.carletter.night_mode"`
   - `"com.carletter.car.NIGHT_MODE"`
   - `"com.carletter.ACTION_NIGHT_MODE"`
   - `"com.imotor.night_mode"`
   - `"com.android.car.NIGHT_MODE"`
   - `"android.intent.action.HEADLIGHT_STATE_CHANGED"`
   - `"com.microntek.lamp"`
   - `"com.microntek.backlight"`
   - `"com.syu.ms.light"`
   - `"com.tw.light"`
   - Parses extras in order: `carletter_night_mode`, `night_mode`, `night`, `state`, `status`, `value`, `mode`, `lamp`, `ill`, `on` (boolean, int `> 0`, long `> 0`, or string via `interpretNightSetting`) (`VehicleSignalMonitor.kt:375-388`).
   - Uses reflection on API 33+ to pass `RECEIVER_EXPORTED` (`0x2`) so `compileSdk` stays `30` (`VehicleSignalMonitor.kt:179-192`).
3. **Standard Android `uiMode` check (diagnostic string only — NOT currently driving lights!)** (`VehicleSignalMonitor.kt:340-349`):
   - Reads `Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES`, prints it inside `headlightSource` diagnostic text (`OS uiNight=...`), **but passes `sunsetNight` into `headlightsOn`** — i.e., when `carletter_night_mode` and vendor broadcasts are absent in `LINKED` mode, it falls straight back to offline NOAA sunset rather than OS `uiNight`.
4. **Fallbacks shipped** (`VehicleSignalMonitor.kt:296-352`):
   - `HeadlightMode.SUNSET`: Offline NOAA sunrise/sunset calculation via `SunsetCalc.isAfterSunsetOrBeforeSunrise(lastLat, lastLon, now)` (defaults to latitude `28.6139`, longitude `77.2090` if no GPS fix yet, lines `44-45`).
   - `HeadlightMode.MANUAL`: Uses `prefs.manualHeadlightsOn` (toggled from Home top bar or Settings).
   - Live source, raw value, and timestamp reported in Diagnostics (`DiagnosticsBuilder.kt:193-200`).
5. **Key-off / ACC / Sleep broadcasts monitored** (`VehicleSignalMonitor.kt:64-128`, `160-175`):
   - `ACTION_SCREEN_OFF`, `ACTION_SCREEN_ON`, `ACTION_SHUTDOWN`, `android.intent.action.ACTION_REQUEST_SHUTDOWN`, `ACTION_POWER_DISCONNECTED`, `ACTION_POWER_CONNECTED`, `autochips.intent.action.QB_POWEROFF`, `autochips.intent.action.QB_POWERON`, `com.microntek.bootcheck`, `com.imotor.acc_off`, `com.imotor.acc_on`, `com.carletter.acc_off`, `com.carletter.acc_on`, `com.yf.acc_off`, `com.yf.acc_on`.
6. **Glow point overlay coordinates** (`CarStudioView.kt:193-196`, `686-705`):
   - Uses user-tapped normalized coordinates from `editConfig` when a custom photo is active, or built-in defaults (`defaultLeftHeadlight`, `defaultRightHeadlight`, `defaultLeftIndicator`, `defaultRightIndicator`).

### B. Blinker / Indicator Sensing

- **What was checked (public sources & standards):**
  1. Web searches for `"com.carletter"` / `"carletter_night_mode"` / `"com.imotor"` / `"auto_rk_t20"` Android head-unit broadcasts & intent filters.
  2. Web search for Rockchip FYT/TopWay/MTC turn-signal / CAN-bus broadcast intents.
  3. Web search for standard **SAE J1979 OBD-II Mode 01 PIDs** and public **Mahindra XUV300** turn-signal PIDs.
- **What was found:**
  - **No public Android SDK API** exposes car turn signals to normal apps.
  - **No publicly documented `com.carletter.car` or `com.imotor.*` broadcast intent** for blinkers was found.
  - **No standard SAE J1979 OBD-II Mode 01 PID** reports turn signals (emissions/powertrain only), and no public Mahindra XUV300 BCM PID is documented. On Rockchip head units, turn signals typically pass from BCM → CAN decoder box → MCU serial UART → private vendor services/signature-protected apps (not reachable from a normal non-root app without Accessibility/overlay/serial hacks).
- **What was shipped (fallback + passive listener):**
  - Passive listener for 4 unverified/guessed optional vendor action names (`VehicleSignalMonitor.kt:137-139`, `390-405`, `442-447`): `"com.android.car.broadcast.TURNSIGNAL"`, `"com.syu.canbus.turn"`, `"com.imotor.turn_signal"`, `"com.carletter.turn_signal"`.
  - Default honest source string: `BLINKER_HONEST_SOURCE = "Unavailable via public Android API / CarLetter / iMotor / SAE J1979 OBD-II Mode 01 (welcome/goodbye + demo fallback only)"` (`VehicleSignalMonitor.kt:425-426`), surfaced in Diagnostics (`DiagnosticsBuilder.kt:201-207`) and Settings (`SettingsActivity.kt:160-165`).
  - **Welcome sequence amber flash** (`WelcomeOverlayController.kt:135-140`, 360 ms).
  - **Goodbye sequence double amber lock blink** (`WelcomeOverlayController.kt:201-205`, two 250 ms pulses at 450 ms and 950 ms).
  - **Manual Demo Toggle** in Settings (`SettingsActivity.kt:155-159`, `VehicleSignalMonitor.kt:229-269`), alternating left/right/hazard every 520 ms and clearly labelled `"Demo toggle active (not live car signal)"`.

---

## 4. `app-release.apk` Facts & Full Permission List

Verified directly via `ls -l`, `shasum -a 256`, `aapt dump badging`, `aapt dump permissions`, and `apksigner verify --print-certs`:

- **File path:** `app/build/outputs/apk/release/app-release.apk`
- **File size:** `4,456,122` bytes (4.2 MiB)
- **SHA-256:** `4e1ff86ca29926e90b0914f3d19863426e47248a6bc67b731927961555db590c`
- **Package name:** `com.yashit.drivedeck`
- **Version name:** `1.0.0`
- **Version code:** `1`
- **`minSdkVersion`:** `23` (Android 6.0)
- **`targetSdkVersion`:** `30` (Android 11)
- **`compileSdkVersion`:** `30` (Android 11)
- **Release certificate DN:** `CN=Yashit DriveDeck Personal, OU=Personal, O=DriveDeck, C=IN`
- **Release certificate SHA-256:** `7a4f9bbca3447ea7cf738d4fc1ddcc381a2ddaf2e387129a8f7b331537dad8bf`
- **Note on keystore:** Stored outside git at `/Users/yashit/.gemini/antigravity/scratch/drivedeck-keystore/drivedeck-release.jks`.

### Full Permission List (`aapt dump permissions app-release.apk`)

| Permission | Constraint | One-Line Reason |
| --- | --- | --- |
| `android.permission.INTERNET` | normal | Optional OpenStreetMap map tiles, Nominatim street labels, Open-Meteo weather, local QR upload server socket, and Wi-Fi ELM327 TCP socket. |
| `android.permission.ACCESS_NETWORK_STATE` | normal | Checks whether internet is available so the map card switches cleanly to the offline grid when disconnected. |
| `android.permission.ACCESS_WIFI_STATE` | normal | Reads Wi-Fi state (note: QR upload enumerates `NetworkInterface` IPv4 addresses directly). |
| `android.permission.ACCESS_FINE_LOCATION` | dangerous | GPS speed, 0–60/0–80/0–100 timing, map position/heading, trip distance, offline sunrise/sunset coordinates, and weather lookup. |
| `android.permission.ACCESS_COARSE_LOCATION` | dangerous | Coarse location fallback when fine GPS is unavailable or only approximate permission is granted. |
| `android.permission.READ_EXTERNAL_STORAGE` | dangerous (`maxSdkVersion=32`) | Importing user car photo, custom logo, or welcome audio files from storage/USB on Android 11 (API 30). |
| `android.permission.WRITE_EXTERNAL_STORAGE` | dangerous (`maxSdkVersion=28`) | Legacy storage compatibility for Android 6–9 (`minSdk 23`). Not requested on API 29+. |
| `android.permission.BLUETOOTH` | normal (API ≤ 30) | Discovering bonded ELM327 Bluetooth OBD-II adapters and opening RFCOMM SPP socket on API 30. |
| `android.permission.BLUETOOTH_ADMIN` | normal (API ≤ 30) | Calling `cancelDiscovery()` before opening an ELM327 RFCOMM connection on API 30. |
| `android.permission.RECORD_AUDIO` | dangerous (NOT auto-requested) | Opt-in only if the user explicitly taps `Mic Beat: OFF` inside the Music screen; reads energy levels in-memory only and stops on `onPause()`. |
| `android.permission.RECEIVE_BOOT_COMPLETED` | normal | Minimal `BootReceiver` records `elapsedRealtime` and wall timestamp on boot so Welcome distinguishes cold boot from wake. |
| `android.permission.MODIFY_AUDIO_SETTINGS` | normal | Declared alongside audio stream volume readout/control (note: `AudioManager.setStreamVolume` works without it on most Android builds). |

*(Also declares `BIND_NOTIFICATION_LISTENER_SERVICE` on `SongInfoListenerService` — a service protection permission required by Android so only the OS binds it once the user enables Notification Access.)*

---

## 5. Known Gaps (Plain List — Missing, Partial, Simulated, or Untested on Real Hardware)

### Missing / Not Implemented
1. **Live turn-signal / blinker sensing:** No real CAN/MCU/CarLetter/iMotor/OBD signal is reachable from a normal non-root app; only welcome/goodbye pulses and a manual Demo toggle exist.
2. **Real `carletter_night_mode` integration test:** Neither a real head-unit switch nor an injected `settings put global carletter_night_mode` test was executed end-to-end.
3. **Interactive dock/pill reorder UI inside Settings:** Adding/removing pills and changing dock slots works via Home's Edit pencil / long-press dialogs, not via a drag-and-drop editor inside Settings.
4. **In-wizard audio trim/fade/delay/cooldown/cold-boot/wake/mute controls:** Setup Step 4 only shows badge style, sound type, volume, Preview, and TTS check; the remaining audio controls live only in `SettingsActivity`.
5. **Tap-to-open Notification Access on Music screen:** `MusicActivity` displays `"Tap to allow in Settings"` when song-info permission is off, but clicking it does nothing (no listener wired in `MusicActivity.kt`).
6. **Automatic `OS uiNight` fallback in `LINKED` mode:** `VehicleSignalMonitor.kt:340-349` reads `uiModeNight` only to display it in the Diagnostics string — actual headlight state falls back to NOAA sunset instead.
7. **Automatic offline grid when location permission is denied:** `HomeActivity.kt:479` centres `osmMapView` on hardcoded New Delhi (`28.6139, 77.2090`) even when location permission is revoked and no GPS fix exists.
8. **True background blur for user photo editor:** `MediaFileProcessor.kt` implements a radial edge feather (`bgBlurEdge`) and dark vignette (`bgDarken`) rather than a true Gaussian blur filter.
9. **Actual loudness normalization rewriting file bytes:** `MediaFileProcessor.kt` computes a conservative peak scaling multiplier (`0.45..1.0`) applied via `MediaPlayer.setVolume()`, rather than re-encoding the audio file.

### Partial / Visual Polish Gaps
10. **Touch targets below `48dp`:** Several secondary buttons/chips measure `34–44dp` tall (`ON`/`OFF` toggles `34dp`, `Allow` `36dp`, Setup/Settings chips `38dp`, `Skip Setup` `40dp`, top-bar `Refresh`/`Export`/`Lights`/`QR` `42dp`, `Sport`/`Music`/`Engine` action chips `44dp`, Home top-bar `SPORT`/`Headlight`/`Edit` `38dp`).
11. **Small secondary labels:** Home left dock labels are `9.5sp`; Setup `MiniHomePreviewView` caption is `10.5sp`.
12. **Headlight beam cone clipping:** Volumetric right headlight cone terminates at a sharp vertical edge on the right side of `carStudioView` / `seqCarView` (`09_welcome_sequence.png`, `11_home_headlights_on.png`, `23_goodbye_sequence.png`).
13. **Built-in SUV artwork quality:** Original parametric vector illustration has minor diagonal anti-aliasing and stylized proportions; it is not photorealistic (intended for fallback until Yashit imports his own studio photo).
14. **`MiniHomePreviewView` placeholder:** Shows a simple dark rounded rectangle instead of the actual car illustration/photo.
15. **Coolant gauge red zone mismatch:** `EngineActivity.kt:168` sets `warnThreshold = 0.80f`, which colours `92°C+` red visually even though the overheat alert triggers at `105°C`.
16. **Disconnected Clear Codes button styling:** On `15_engine_obd_empty.png`, `Clear Codes (Parked Only)` looks visually active/enabled when no OBD adapter is connected (still blocked safely on tap).
17. **Debug build lists release DriveDeck in App Drawer:** When both `.debug` and release APKs are installed side-by-side, `AppRepository.kt:32` only hides `context.packageName`.
18. **Heads-up OBD warning overlaps header momentarily:** On `17_engine_obd_overheat_not_charging.png`, the Android system heads-up notification temporarily covers `Trip Log`/`Disconnect` and the top of the warning banner for ~5 s. Also when overheat and low-voltage both trigger together, the second notification (`9002`) captures heads-up attention over the first (`9001`).
19. **Cached weather remains visible when online weather is disabled:** `12_home_offline_no_map_no_weather.png` still displays cached `8°C*` / `8°C DRIZZLE` without explicitly labelling the bottom pill `"Cached"`/`"Offline"`.
20. **Multi-size visual audit incomplete:** Only Home was visually re-verified at `1280×720 @ 192 dpi` (`1067×600 dp`), and only 4 screens were visually inspected at `1024×600` / `1920×720` in the prior session.
21. **254 Android Lint warnings** (0 errors), mostly `SetTextI18n` (132), `HardcodedText` (28), `DefaultLocale` (24), `UnusedResources` (17), `DrawAllocation` (16), and 4 `startActivityForResult` deprecation compiler warnings.
22. **Rows 11–24 of Diagnostics and lower Settings sections** were not scrolled into view for screenshots during this audit pass.

### Simulated / Mocked in Testing
23. **OBD telemetry (`16_engine_obd_simulated_dtcs.png`, `17_engine_obd_overheat_not_charging.png`):** Driven by `FakeElm327Source` (debug-only intent extra). No real ELM327 adapter was connected.
24. **Headlights ON (`11_home_headlights_on.png`):** Driven by in-memory `sim_mode headlights_on`, not a real `carletter_night_mode` setting or broadcast.
25. **Welcome & Goodbye (`09_welcome_sequence.png`, `23_goodbye_sequence.png`):** Captured as static hold frames (`jump_hero=true`, `hold=true`) without audio playback or animation progression.

### Untested on Real Hardware (`auto_rk_t20` / Android 11 API 30 / XUV300)
26. Real Android 11 (API 30) runtime behavior, cold-start latency, 4 GB RAM pressure, and vendor spoofed version string (`13` vs API `30`).
27. Real `carletter_night_mode` setting/broadcast updates from the car's headlight stalk.
28. Real `com.carletter.car` launch and live MediaSession metadata/album art/transport controls.
29. Real `com.imotor.contacts/.ui.MainActivity` launch and call mute behavior.
30. Real `com.android.launcher3` default-home switching and stock-home return.
31. Real reverse camera, steering-wheel controls, radio, and Bluetooth hands-free call non-blocking verification.
32. Real ACC key-off grace window (instant 0 s power cut vs graceful sleep/wake).
33. Real ELM327 Bluetooth/Wi-Fi adapter pairing, auto-reconnect, Mahindra XUV300 W6 Diesel PID support (especially `012F` fuel %), Trip Log persistence, and parked Mode 04 DTC clear.
34. Real GPS speed, 0–60 / 0–80 / 0–100 timing run, Driving Lock parked prompt (> 5 km/h), and real offline TTS voices installed on the head unit.
35. Real USB/storage import, custom audio import/trim/fade/loudness playback over music, QR upload from phone over car hotspot, backup JSON export/restore, and Live Mic Beat FFT visualizer.
