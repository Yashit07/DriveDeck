#!/usr/bin/env bash
set -euo pipefail

ADB="/Users/yashit/Library/Android/sdk/platform-tools/adb"
PKG="com.yashit.drivedeck.debug"
BASE_OUT="/Users/yashit/.gemini/antigravity/scratch/DriveDeck/screenshots"

dismiss_system_dialogs() {
    # Dismiss emulator transient "Viewing full screen" / "System UI isn't responding" overlays if present
    $ADB shell input keyevent KEYCODE_BACK >/dev/null 2>&1 || true
    # Mark immersive confirmation seen so Android never pops it during screenshot sweep
    $ADB shell settings put secure immersive_mode_confirmations confirmed >/dev/null 2>&1 || true
    $ADB shell settings put global anr_show_background 0 >/dev/null 2>&1 || true
}

capture_set() {
    local LABEL="$1"
    local W="$2"
    local H="$3"
    local DPI="$4"
    local OUT="$BASE_OUT/$LABEL"
    mkdir -p "$OUT"

    echo "=== Capturing $LABEL (${W}x${H} @ ${DPI}dpi) ==="
    $ADB shell wm size "${W}x${H}"
    $ADB shell wm density "$DPI"
    $ADB shell settings put system accelerometer_rotation 0
    $ADB shell settings put system user_rotation 0
    $ADB shell settings put secure immersive_mode_confirmations confirmed >/dev/null 2>&1 || true
    sleep 1.5
    $ADB logcat -c

    snap() {
        local name="$1"
        local max_wait=0
        sleep 1.2
        # Clear any transient emulator ANR dialog before snapping
        while $ADB shell dumpsys window | grep -q "Application Not Responding"; do
            $ADB shell input tap $((W * 38 / 100)) $((H * 56 / 100)) >/dev/null 2>&1 || true
            sleep 0.8
            max_wait=$((max_wait + 1))
            [ $max_wait -ge 4 ] && break
        done
        $ADB exec-out screencap -p > "$OUT/${name}.png"
        echo "  saved ${LABEL}/${name}.png"
    }

    # Clear previous app state
    $ADB shell am force-stop "$PKG"

    # 1. Home (default Racing Red, offline-friendly map grid underneath)
    $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.HomeActivity" --es sim_mode clear_sim >/dev/null
    sleep 2.0
    snap "01_home"

    # 2. Welcome overlay (hero reveal frame)
    $ADB shell am force-stop "$PKG"
    $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.HomeActivity" --es sim_mode welcome --ez jump_hero true >/dev/null
    snap "02_welcome"

    # 3. Home headlights ON (carletter_night_mode simulated)
    $ADB shell am force-stop "$PKG"
    $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.HomeActivity" --es sim_mode headlights_on >/dev/null
    sleep 0.8
    snap "03_home_headlights_on"

    # 4. Home explicit offline state (tiles off + weather off)
    $ADB shell am force-stop "$PKG"
    $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.HomeActivity" --es sim_mode offline >/dev/null
    snap "04_home_offline"

    # Restore online flags for remaining screens
    $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.HomeActivity" --es sim_mode clear_sim >/dev/null
    sleep 0.6

    # 5. Music screen (Mic OFF default)
    $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.MusicActivity" >/dev/null
    snap "05_music"

    # 6. Sport screen
    $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.SportActivity" >/dev/null
    snap "06_sport"

    # 7. Engine empty (no OBD — honest "--" state)
    $ADB shell am force-stop "$PKG"
    $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.EngineActivity" >/dev/null
    snap "07_engine_empty"

    # 8. Engine simulated ELM327 normal + DTCs
    $ADB shell am force-stop "$PKG"
    $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.EngineActivity" --ez sim_obd true --ez sim_overheat false >/dev/null
    sleep 1.4
    snap "08_engine_sim_obd"

    # 9. Engine simulated overheat + not-charging + unsupported fuel
    $ADB shell am force-stop "$PKG"
    $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.EngineActivity" --ez sim_obd true --ez sim_overheat true >/dev/null
    sleep 1.4
    snap "09_engine_overheat"

    # 10. App drawer
    $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.DrawerActivity" >/dev/null
    snap "10_drawer"

    # 11. Car Studio & Photo Editor
    $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.CarEditorActivity" >/dev/null
    snap "11_car_editor"

    # 12. QR Upload
    $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.QrUploadActivity" >/dev/null
    snap "12_qr_upload"

    # Setup Wizard: all 8 steps on primary, steps 1 & 7 on alternate sizes
    if [ "$LABEL" = "1280x720" ]; then
        for s in 0 1 2 3 4 5 6 7; do
            $ADB shell am force-stop "$PKG"
            $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.SetupWizardActivity" --ei start_step "$s" >/dev/null
            snap "13_setup_step$((s+1))"
        done
    else
        $ADB shell am force-stop "$PKG"
        $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.SetupWizardActivity" --ei start_step 0 >/dev/null
        snap "13_setup_step1"
        $ADB shell am force-stop "$PKG"
        $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.SetupWizardActivity" --ei start_step 6 >/dev/null
        snap "13_setup_step7"
    fi

    # Settings
    $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.SettingsActivity" >/dev/null
    snap "14_settings"

    # Diagnostics
    $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.DiagnosticsActivity" >/dev/null
    snap "15_diagnostics"

    # Goodbye sequence
    $ADB shell am start -n "$PKG/com.yashit.drivedeck.ui.GoodbyeActivity" --ez hold true >/dev/null
    snap "16_goodbye"

    echo "=== Crash check for $LABEL ==="
    local CRASHES
    CRASHES="$($ADB logcat -d -s AndroidRuntime:E | grep -c 'FATAL EXCEPTION' || true)"
    echo "FATAL EXCEPTION count: $CRASHES"
    if [ "$CRASHES" != "0" ]; then
        $ADB logcat -d -s AndroidRuntime:E | tail -n 30
    fi
}

dismiss_system_dialogs

if [ "${1:-all}" = "all" ]; then
    capture_set "1280x720" 1280 720 160
    capture_set "1280x720_192dpi" 1280 720 192
    capture_set "1024x600" 1024 600 160
    capture_set "1920x720" 1920 720 160
else
    capture_set "1280x720" 1280 720 160
fi
