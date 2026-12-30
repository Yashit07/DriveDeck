# Installing DriveDeck on Your Rockchip `auto_rk_t20` Head Unit

DriveDeck is a personal, completely free Android head-unit launcher APK built strictly for **Android 11 (API 30)** (`minSdk 23`, `targetSdk 30`). No account, no internet required after install, no trial, no ads.

> **Important:** Always perform installation, setup, photo import, and default-launcher changes while **safely parked**.

---

## 1. Transfer the Signed Release APK

Use **`app-release.apk`** (`com.yashit.drivedeck`) — not the debug APK unless you are testing simulated OBD/signals.

- **Option A — USB Flash Drive (Recommended):**
  1. Copy `app-release.apk` to the root folder of a FAT32/exFAT USB stick.
  2. Plug the USB stick into the head unit's USB port.
  3. Open the unit's **File Manager** app and navigate to the USB drive.
- **Option B — Phone Hotspot / Local Share:**
  1. Turn on your phone's hotspot and connect the head unit to it.
  2. Transfer `app-release.apk` using your preferred local share app (e.g. LocalSend / HTTP file share) or open the file download on the head unit's browser.

---

## 2. Allow Install from Browser / File Manager ONLY

1. Tap `app-release.apk` in your **File Manager** (or Browser Downloads).
2. If Android asks, tap **Settings** on the prompt and enable **Allow from this source** for **that specific File Manager or Browser only**.
3. Do **not** disable Google Play Protect or enable unknown sources system-wide.
4. Tap **Install**. When done, tap **Open** (DriveDeck runs normally as an app *before* being set as default Home).
5. Optional: go back to Android Settings → Apps → Special app access → Install unknown apps, and turn the permission back OFF for that File Manager/Browser after installing.

---

## 3. First Setup (8-Step Wizard)

1. Tap **Setup Wizard →** on the Home screen (or open **Settings → Setup Wizard**).
2. Walk through all 8 steps:
   - **Step 1 — Welcome:** overview and privacy commitment.
   - **Step 2 — You and Your Car:** pre-filled with `Yashit`, `Mahindra XUV300`, `W6 Diesel`, `Welcome back, Yashit` (edit anything).
   - **Step 3 — Car Picture & Lights:** pick a built-in illustration, import your studio photo from USB/storage, or use **One-Time Phone QR Upload** (same hotspot/Wi-Fi, no cloud, expires after upload or 5 minutes). Tap **Glow Points** to place your left/right headlight glow coordinates directly on your photo.
   - **Step 4 — Sound & Badge:** pick chrome initial / generic crest / imported logo, choose chime / offline TTS / airline greeting / custom audio (≤20s), preview over music, adjust volume/delay/cooldown, and check offline TTS voices.
   - **Step 5 — Permissions:** allow **Location** (GPS speed, map, offline sunset, weather), **Storage** (USB photo/audio import), and **Song Info** (Notification Access so CarLetter/Bluetooth track title & art show up). *Microphone is intentionally NOT requested here — only inside Music if you enable Live Mic Beat.*
   - **Step 6 — CarPlay & Bluetooth:** verify `com.carletter.car` (CarLetter) and `com.imotor.contacts` (Bluetooth/Phone) are detected; test launch each button.
   - **Step 7 — Home Widgets & Theme:** Racing Red is pre-selected; choose any of 7 themes, Day/Night/Auto, headlight mode (`Linked` / `Sunset` / `Manual`), and bottom pills.
   - **Step 8 — Finish & Safety Check:** confirm safety checklist and launch DriveDeck.

---

## 4. Set DriveDeck as Default Home Launcher

Only do this after confirming CarPlay, Phone, App Drawer, and Stock Home return all work properly:

1. Press the physical/virtual **Home** button on the head unit (or go to **Settings → Default Home App Settings** / **Android Settings → Apps → Default apps → Home app**).
2. Select **DriveDeck**.
3. If prompted **Just once / Always**, choose **Just once** first to test, then **Always** once you're happy.

---

## 5. Return to the Stock Launcher Anytime

You can ALWAYS return to `com.android.launcher3` (or `com.android.settings`) in 3 ways:

1. **App Drawer** → tap **Stock Home** (top-right).
2. **Settings** → tap **Stock Home** (top-right) or **Default Home App Settings**.
3. **Android Settings** → **Apps** → **Default apps** → **Home app** → select **Launcher3** (stock launcher).

---

## 6. Updating Later (Same Signing Key!)

- **Always build future updates signed with the SAME release keystore** (`drivedeck-release.jks`).
- Installing a new `app-release.apk` with the same key and higher `versionCode` updates DriveDeck **in place** — keeping all your settings, car photo, glow points, custom audio, layout, trip log, and best 0–100 times.
- If Android refuses to update with *"App not installed / signatures do not match"*, check that you are installing `app-release.apk` signed with your backed-up keystore (never mix debug and release APKs expecting an in-place upgrade).

---

## 7. Uninstall Safely

1. First switch your default Home app back to **Launcher3** (**Settings → Stock Home → Default Home App Settings**).
2. Open **Android Settings → Apps → DriveDeck → Uninstall**.
3. Uninstalling deletes DriveDeck's app-private data (settings, imported photo/audio copy inside app storage, trip log). If you want a copy first, use **Settings → Backup & Restore → Export Settings JSON**.

---

## 8. Signing Key Backup Note

Your release signing key was generated **outside** the git repository so no keys or passwords are ever committed:

- Keystore path: `/Users/yashit/.gemini/antigravity/scratch/drivedeck-keystore/drivedeck-release.jks`
- Credentials backup file: `/Users/yashit/.gemini/antigravity/scratch/drivedeck-keystore/BACKUP_CREDENTIALS_KEEP_PRIVATE.txt`
- **Back up both files safely** (e.g. encrypted password manager / private backup drive). Never upload them to git or share them publicly.
