# Jarvis Nuvio

Fork of [homelessbrian/NuvioPlusIPTV](https://github.com/homelessbrian/NuvioPlusIPTV)
(GPL-3.0), kept as close to upstream as possible: same app, same Nuvio
login/sync, same features. Guide and rebrand changes come later.

## Devices

One codebase (Android, minSdk 24 = Android 7.0+ / Fire OS 6+), phone, tablet,
Google TV, Android TV and Fire TV form factors (touchscreen and leanback are
both optional in the manifest).

APKs built by `.github/workflows/jarvis-nuvio-build.yml`:

| APK | Devices |
| --- | --- |
| `universal` | Every ARM device (arm64 + armeabi in one file, biggest) |
| `arm64-v8a` | Most Google TV / Android TV devices, modern phones/tablets |
| `armeabi-v7a` | Fire TV (all models), older/budget boxes and phones |
| `x86_64` | Chromebooks, Intel/AMD Android devices, emulators |
| `x86` | Older 32-bit x86 tablets/emulators |

The x86 splits are built in a second pass (`-PjarvisAbis=x86_64,x86`) so the
universal APK does not grow by the x86 native libraries.

Later stages (not in this codebase): iOS/iPadOS/Apple TV, desktop
(Windows/macOS/Linux) and web.

## Build

GitHub Actions: **Jarvis Nuvio Build** runs on push to `dev` and manually via
workflow_dispatch. APKs are uploaded as workflow artifacts (kept 30 days);
nothing is published to releases.

Signing uses the fixed fork key committed upstream (`keystore/livetv-fork.jks`),
so builds update each other in place. Set the `LIVETV_KEYSTORE_BASE64` secret
to use a private key instead.

Optional secrets (same names as upstream) unlock extra services:
`NUVIO_BACKEND_URL`, `NUVIO_BACKEND_KEY`, `TMDB_API_KEY`, `TRAKT_*`,
`SIMKL_*`, `MDBLIST_CLIENT_ID`, `GOOGLE_DRIVE_*`, `PREMIUMIZE_CLIENT_ID`,
`IMDB_*`, `INTRODB_API_URL`, `LIVETV_APP_KEY`. Without backend secrets the
official Nuvio backend is read from its public discovery document
(`https://api.nuvio.tv/.well-known/nuvio`), so Nuvio login/sync works.

Local build: `./gradlew :app:assembleFullRelease` (add
`-PjarvisAbis=x86_64,x86` for the x86 splits).

## Languages (Slovak / Czech)

The whole UI is available in Slovak (`values-sk`) and Czech (`values-cs`):
all resource strings are translated, and strings that were hardcoded in
upstream UI code were moved to `strings_jarvis_hardcoded.xml` (en/sk/cs).
Pick Slovenčina or Čeština in the app's language settings; by default the
app follows the device language.

On each upstream sync, check for new/changed English strings in
`app/src/main/res/values*`, translate the missing keys into `values-sk` and
`values-cs` (same file names, placeholders preserved), and re-scan UI code
for new hardcoded `Text("...")`/`LiveText("...")` literals.

## Updates from upstream

Sync the fork with `homelessbrian/NuvioPlusIPTV:dev` (GitHub "Sync fork", or
merge `upstream/dev` locally), resolve conflicts keeping the small Jarvis
changes (this file, the build workflow, the `jarvisAbis` splits property),
then push to `dev` — the build workflow produces fresh APKs automatically.
