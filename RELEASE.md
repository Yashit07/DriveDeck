# Releasing DriveDeck Updates (GitHub Releases)

DriveDeck includes a free, tokenless in-app self-updater backed by public GitHub Releases at:
`https://api.github.com/repos/Yashit07/DriveDeck/releases/latest`

> **CRITICAL SIGNING-KEY WARNING**
> - **NEVER** commit `*.jks`, `*.keystore`, `keystore.properties`, `signing.properties`, or passwords to git.
> - **ALWAYS** build every future release with the **exact same keystore** (`/Users/yashit/.gemini/antigravity/scratch/drivedeck-keystore/drivedeck-release.jks`). Android refuses in-place updates signed with a different key, and forcing a reinstall would erase your local settings, imported photo/audio, and trip logs.
> - Back up both `drivedeck-release.jks` and `BACKUP_CREDENTIALS_KEEP_PRIVATE.txt` in a private encrypted location outside this repo.

---

## Steps for Every Future Release

### 1. Bump Version
Edit `app/build.gradle.kts`:
- Increment `versionCode` by 1 (e.g., `2` → `3`).
- Bump `versionName` using semantic versioning `X.Y.Z` (e.g., `"1.1.0"` → `"1.2.0"`).
  - The updater parses GitHub release tags formatted as `vX.Y.Z` (must match `versionName`!).

### 2. Verify No Secrets Are Tracked
```bash
git status
git ls-files | grep -iE "\.(jks|keystore)$|keystore\.properties|signing\.properties"
```
The `grep` command must return **no output**.

### 3. Build Signed Release APK & Run Unit Tests + Lint
```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@17
gradle -p . testDebugUnitTest assembleRelease lintDebug --no-daemon
```
Confirm:
- Unit tests pass (0 failures).
- `app/build/outputs/apk/release/app-release.apk` is generated.
- Verify signature & SHA-256 hash:
```bash
/Users/yashit/Library/Android/sdk/build-tools/36.0.0/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
shasum -a 256 app/build/outputs/apk/release/app-release.apk
```
Confirm the certificate SHA-256 matches:
`7a4f9bbca3447ea7cf738d4fc1ddcc381a2ddaf2e387129a8f7b331537dad8bf`

### 4. Commit & Push Code Changes
```bash
git add -A
git commit -m "Release v1.2.0"
git push origin main
```

### 5. Publish GitHub Release with `app-release.apk` Attached
Use the official `gh` CLI (never upload keys!):
```bash
gh release create v1.2.0 \
  app/build/outputs/apk/release/app-release.apk \
  --title "DriveDeck 1.2.0" \
  --notes "DriveDeck 1.2.0 — describe changes here."
```
- The asset filename should be `app-release.apk` (the updater looks for `.apk` assets and prefers `app-release.apk`).
- Within 6 hours (or immediately when tapping **Settings → Updates → Check for updates now**), DriveDeck on the head unit shows the non-blocking **Update available** button when parked.

### 6. Pre-Publish Rollback Tip
If you ship a broken release tag, mark it as pre-release or delete the GitHub Release so `/releases/latest` points back to the previous known-good version, then publish a higher `versionCode` / `vX.Y.Z` fix release.
