# Jarvis TV — build, publish, fork notes

Jarvis TV is our fork of **nuviofy** (`jyan1992/nuviofy`, itself a modified
Nuvio Legacy / Nuvio): a native C core (`src/`, SDL2 + GLES2, `libmain.so`)
with a small Kotlin shell (`android/`, Media3/ExoPlayer) for Android TV and
mobile. License stays GPL-3.0; keep `LICENSE` and the bundled notices
(`deploy/app/licencas/`) in every distribution and offer the corresponding
source of the exact build you ship.

> **Current state:** only the CI/release plumbing is ours so far. The APK
> still installs as **"Nuviofy"**, `applicationId = casa.nuviofy.tv`
> (`android/app/build.gradle.kts`, `android/app/src/main/res/values/strings.xml`),
> with the upstream icon/banner. Renaming to Jarvis TV (label, icon, banner)
> and deciding the applicationId is a separate, deliberate step: keeping
> `casa.nuviofy.tv` means our signed build cannot update an upstream-signed
> install (different signature → Android refuses / user must uninstall
> first); changing the id makes it a separate app with fresh data. Do not
> rename casually — see "Blockers".

## Build path (what CI runs)

`.github/workflows/jarvis-tv.yml` on `ubuntu-24.04`:

1. JDK 17 (Temurin). `tools/android.sh` aborts without `JAVA_HOME` pointing
   at a JDK 17 (its default is a macOS path).
2. Android SDK exact versions, because `android.sh` checks for them by path:
   `platforms;android-35`, `build-tools;35.0.0`, `ndk;27.2.12479018`,
   `cmake;3.22.1` (+ platform-tools). compileSdk/targetSdk 35, minSdk 24
   (Android 7.0+), Gradle 8.9 wrapper, AGP 8.7.3, Kotlin 2.0.21.
3. `tools/android/deps.sh arm64-v8a armeabi-v7a` — builds the native prefix
   `~/.cache/nuvio-android/prefix/<abi>/lib/` with `libcurl.so`
   (curl 8.22.0 + static mbedTLS 3.6.7), `libjpeg.so` (libjpeg-turbo 3.1.4.1)
   and `libwebp.so` (1.6.0), dlopen'ed by the core at runtime.
   **This step is mandatory.** Without `libcurl.so`, `android.sh` aborts
   unless `NUVIO_SEM_CURL=1` — but its final APK verification still requires
   `libcurl.so`, `libjpeg.so` and `libwebp.so` inside the APK for every ABI,
   so `NUVIO_SEM_CURL=1` cannot produce a passing build. Never use it in CI.
4. `tools/android.sh` with `NUVIO_APK_LITE=1 NUVIO_P2P_MOTOR=none
   NUVIO_RUST_MKVCORE=0`:
   - downloads SDL2 2.30.9 / SDL2_image 2.8.2 / SDL2_ttf 2.22.0 / libwebp
     sources into `~/.cache/nuvio-android/src` (cached in CI),
   - stages art/fonts/licenses (`tools/tizen-art.sh`; personal collections,
     caches and credential `.txt` files are excluded by design),
   - turns `local.properties` into `-D` macros via `tools/env.sh`
     (`build/android/nuvio-env.cmake`, chmod 600 — never cache or upload
     `build/`, it contains those values),
   - rebuilds the Media3 FFmpeg decoder AAR's 64-bit JNI for 16 KB pages
     (`tools/android/ffmpeg-android.sh`: pinned Jellyfin
     `media3-ffmpeg-decoder 1.8.0+1` AAR + pinned FFmpeg commit, arm64 only;
     32-bit JNI is taken from the published AAR),
   - runs Gradle `assembleRelease` (signed, `--release-only`) or
     `assembleDebug` (`--debug-only`), then verifies each APK: exact ABI set,
     `libmain/libSDL2/libcurl/libjpeg/libwebp/libffmpegJNI.so` per ABI,
     assets present, no personal credential files, 16 KB page alignment.

### Variants

| Variant | How | Result |
|---|---|---|
| **Lite splits (CI, published)** | `NUVIO_APK_LITE=1` | One APK per ABI (`splits.abi`, no universal), **no embedded P2P motor**. `Nuvio-<v>-android-lite-arm64.apk` / `-armv7.apk` |
| Universal full | no `NUVIO_APK_LITE`, P2P motor present | Single APK with both ABIs + P2P motor; `android.sh` then also builds the lite splits when signing |
| Debug | `--debug-only` | `applicationIdSuffix .strictdebug`, version suffix `-strictdebug`, debug signature. Installs **next to** the release app, no self-update. Never publish as the real thing |

P2P motor: `tools/p2p-motor/pasta.sh` resolves `$NUVIO_P2P_MOTOR`, else
`~/.nuvio-p2p-motor`, else `/Volumes/ExternalSSD/nuvio-p2p-motor`;
`=none` disables it explicitly, and "not found" also means off. A configured
but incomplete motor folder is a hard error. Building it
(`tools/p2p-motor/build-android.sh`: nuvio-engine pinned commit +
`janela-334.patch`, libtorrent, OpenSSL) needs host CMake ≥ 3.24 (the SDK's
3.22.1 is not enough) and a long native build — it is **not** in CI.
Consequence of lite: torrent/P2P streams without a direct link do not play
on-device; direct/debrid links work, and an external Stremio streaming
server on the LAN can still serve P2P sources (Settings option).

Rust mkvcore: default on in `android.sh`, but CI sets `NUVIO_RUST_MKVCORE=0`
(C core, the README recipe). `tools/rust-mkvcore.sh` defaults
`RUSTUP_HOME`/`CARGO_HOME` to a macOS external SSD and never installs
anything; the workflow's manual `rust_mkvcore=true` input overrides both and
adds `aarch64-linux-android` + `armv7-linux-androideabi` targets, but that
path is **untested in CI** — treat a green run as the first proof, and test
MKV playback on a device before shipping it.

### Configuration secrets (`local.properties`)

`tools/env.sh` reads `local.properties` (gitignored, never commit it) and
compiles values in. All are optional for building; without the core three,
account login is unconfigured in the APK. CI writes the file from same-named
repository secrets, only for keys that are set, and never prints values.
Manual run input `require_core=true` sets `NUVIO_REQUIRE_CORE=1` to fail
instead of warning.

| Key | Needed for |
|---|---|
| `NUVIO_SUPABASE_URL`, `NUVIO_SUPABASE_ANON_KEY`, `TV_LOGIN_WEB_BASE_URL` | Nuvio account sign-in / sync (core) |
| `TRAKT_CLIENT_ID`, `TRAKT_CLIENT_SECRET` | Trakt sign-in |
| `SIMKL_CLIENT_ID`, `SIMKL_APP_NAME` | Simkl sign-in |
| `TMDB_API_KEY` | Built-in TMDB key (users can also add their own in Settings) |
| `NUVIO_REC_URL`, `DISCORD_CLIENT_ID`, `WETRAKR_CLIENT_ID` | Optional extras; empty = feature hidden |

Use **our own** client ids/keys for the fork, not upstream's.

## Signing and release

Android only updates an app in place with the **same signature**, so one
release keystore must sign every published build, forever. Back it up
offline; losing it means every user must uninstall/reinstall.

One-time setup (locally, never in the repo):

```sh
keytool -genkeypair -v -keystore jarvis-tv-release.keystore \
  -alias jarvis-tv -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 jarvis-tv-release.keystore   # value for the secret below
```

Repository secrets (Settings → Secrets and variables → Actions):

| Secret | Value |
|---|---|
| `JARVIS_TV_KEYSTORE_BASE64` | base64 of the keystore file |
| `JARVIS_TV_KEYSTORE_PASSWORD` | keystore password |
| `JARVIS_TV_KEY_ALIAS` | key alias |
| `JARVIS_TV_KEY_PASSWORD` | key password |

All four or none — a partial set fails the build early. With them, CI runs
`tools/android.sh --release-only` and publishes stable asset names:

- `JarvisTV-arm64-v8a.apk`
- `JarvisTV-armeabi-v7a.apk`
- plus `Nuvio-<version>-android-lite-arm64.apk` / `-armv7.apk` copies
  (the names the in-app updater searches for, see below) and
  `JarvisTV-sha256sums.txt`.

Without them, CI builds debug APKs named `JarvisTV-*-debug.apk`, uploads
them as artifacts, and any release created from them is forced to
pre-release with a warning. Debug assets must never get a Downloader code:
the signature is an ephemeral runner key and the package id differs.

Release procedure:

1. Bump the version in **both** `deploy/app/appinfo.json` and
   `tools/tizen-config.xml` (`tools/env.sh` aborts if they differ). Version
   is the single source for `versionName`; `versionCode = x*10000+y*100+z`.
2. Tag `v<version>` and push, **or** run the workflow manually with
   `publish_release=true` (tag defaults to `v<version>`). A pushed tag that
   does not match `v<version>` fails the build on purpose: the in-app
   updater compares the release tag with the running version.
3. The release job creates/updates the GitHub Release (`gh release`,
   `--clobber` on re-run) with the assets above. Plain pushes to `main`
   only build + upload artifacts (30 days), no release.

In-app updater caveat: `src/atualizacao.c` (release builds only) queries
`https://api.github.com/repos/<NV_REPO_SLUG>/releases/latest` and looks for
an asset ending `-android-lite-arm64.apk` / `-android-lite-armv7.apk` with a
sha256 digest. `NV_REPO_SLUG` in `src/nuviofyrepo.h` still points at
`jyan1992/nuviofy`, so our builds currently check **upstream** for updates
(and would offer an upstream-signed APK that cannot install over ours).
Point the slug at our fork repo before the first public release; the
versioned asset copies above then make self-update work. The same slug is
used for the User-Agent contact, empty-home QR and raw-tag file fetches.

## Downloader code (manual step — cannot be automated here)

The AFTVnews Downloader app resolves short codes registered at
<https://go.aftvnews.com/>. Registration needs a live browser + captcha, so
it is a manual step for a human, done **once** after the first signed
release exists:

1. Publish a signed release (above) and verify this URL downloads the APK:
   `https://github.com/<owner>/<repo>/releases/latest/download/JarvisTV-armeabi-v7a.apk`
   (armeabi-v7a = most TV boxes/sticks; that is also what upstream's code
   serves. A code can only point at one URL.)
2. Open <https://go.aftvnews.com/> in a browser, paste that URL, solve the
   captcha, submit. It returns a numeric code.
3. On the TV: open Downloader, enter the code, confirm it downloads
   `JarvisTV-armeabi-v7a.apk`, allow installs from Downloader, install,
   launch from the TV home screen.
4. Record the code here and in the release notes. Because the URL uses
   `releases/latest/download/` + a stable asset name, the same code keeps
   serving the newest signed release — **never rename the asset** and never
   let a debug/pre-release become "latest" (GitHub's `latest` skips
   pre-releases, which is why debug releases are forced pre-release).

Fallback without a code: type the full URL into Downloader, or
`adb install JarvisTV-<abi>.apk`.

Do **not** reuse upstream's Downloader code `8405413` — it serves upstream
builds, not ours.

## Mobile vs TV layout

One APK per ABI serves both form factors:

- Manifest: single activity (`NuvioActivity`, landscape, singleTask) behind
  the `.Icone_original` activity-alias declaring both `LAUNCHER` (mobile)
  and `LEANBACK_LAUNCHER` (Android TV); `android.software.leanback` and
  `android.hardware.touchscreen` are `required=false`, GLES2 required,
  TV banner + launcher icon included.
- Runtime mode: `InterfaceMode` (Kotlin) auto-detects mobile vs TV from
  uiMode / television / leanback features, with a persisted user override
  (TV / Mobile / Auto). Mobile gets touch viewport fitting
  (`TouchViewport`) and free orientation outside the player; TV stays
  landscape, remote/D-pad driven. The C core draws its own UI either way —
  there is no separate mobile UI codebase to maintain, but touch behaviour
  on phones is the less-tested path (upstream tests mainly on a Mi Box).
- Which APK: `armeabi-v7a` for most TV boxes/sticks (32-bit), `arm64-v8a`
  for 64-bit devices and modern phones. A 64-bit device can also run the
  v7a build, but prefer arm64 there.

## Catalogues and sources

Nothing is bundled: no movies, series, channels or catalogues ship in the
APK, and the home screen stays near-empty until the user adds sources.
Personal collections/caches/credentials from `deploy/app/art` are excluded
from the package by `tools/tizen-art.sh` + the APK credential check in
`android.sh` — keep it that way.

- **Stremio-compatible add-ons** provide catalogues and streams
  (`src/addons.c`, `src/catalogo.c`); add/remove them in Settings, or sync
  them via the Nuvio account (needs the core Supabase config above).
  Add-on URLs can embed debrid keys — they are per-user secrets, never
  commit or bake them in.
- **Live TV**: user-supplied M3U / Xtream playlists with EPG
  (`src/m3u.c`, `src/xtream.c`, `src/livecat.c`).
- **Metadata/artwork**: TMDB (user's own free API key in Settings, or the
  optional built-in `TMDB_API_KEY`), Metahub, Kitsu, Wikidata; optional
  Fanart.tv / MDBList / RatingPosterDB / Seekr keys per user.
- **Tracking/sync**: Nuvio cloud account, Floppy; Trakt/Simkl only with
  client ids compiled in (see secrets table).
- P2P/torrent catalogue entries need either the full (non-lite) build with
  the P2P motor, a debrid direct link, or an external Stremio streaming
  server — see Variants.

## Fork / upstream sync

Current checkout's `origin` is upstream itself
(`https://github.com/jyan1992/nuviofy.git`) — there is no fork remote yet.
Set up once (replace `<owner>`):

```sh
git remote rename origin upstream
git remote add origin https://github.com/<owner>/jarvis-tv.git
git push -u origin main
```

Syncing upstream:

```sh
git fetch upstream
git log --oneline main..upstream/main     # what is new
git merge upstream/main                    # or rebase our commits on top
```

Expect conflicts where we diverge: `.github/workflows/jarvis-tv.yml`,
`JARVIS_TV.md`, `.gitignore` (the `!/JARVIS_TV.md` exception — upstream
ignores root `/*.md`), and later branding (`strings.xml`, icons/banner,
`src/nuviofyrepo.h`, README). Version bumps upstream also touch
`deploy/app/appinfo.json` + `tools/tizen-config.xml`; after a merge, make
sure both still agree and the next tag matches. Re-run the workflow manually
(debug is fine) after every sync before tagging a release. Keep upstream
credits and GPL-3.0 notices intact; do not present the fork as upstream or
use their Downloader code.

## Blockers / open decisions

1. **No fork repo / remotes yet** — workflow file exists locally; nothing
   builds until it is pushed to our GitHub repo with Actions enabled.
2. **No release keystore secrets yet** — until the four
   `JARVIS_TV_KEYSTORE_*` secrets exist, CI only produces debug APKs and
   pre-releases; no Downloader code may be registered.
3. **Downloader code registration is manual** (go.aftvnews.com captcha) and
   must wait for the first signed release with the stable asset name.
4. **Branding/applicationId undecided** — APK still says Nuviofy /
   `casa.nuviofy.tv`; renaming and the id choice (update-over-upstream vs
   separate app) need an explicit decision before public release.
5. **`NV_REPO_SLUG` still upstream** — in-app update check, QR and raw-tag
   fetches point at `jyan1992/nuviofy`; patch `src/nuviofyrepo.h` to the
   fork before shipping signed builds.
6. **Core config secrets** — without our own Supabase/TV-login values,
   account sign-in is unconfigured; Trakt/Simkl likewise need our client ids.
7. **Lite = no P2P motor** in CI; the full universal build (motor via
   `tools/p2p-motor/build-android.sh`, host CMake ≥ 3.24) is not automated.
8. **Rust mkvcore in CI untested** (manual input only); C core is the
   shipped default until a device test passes.
9. **Not device-tested**: this plumbing was validated statically (YAML +
   script reading), not by a CI run or on a TV/phone. First green run +
   install test on armv7 TV and arm64 phone are still required.

## Music (complete OpenTune / NepTune)

Music is the complete OpenTune app embedded as libraries, not the old
lightweight player: `:opentune-app` (phone UI, portrait touch),
`:opentune-tv` (TV UI, landscape D-pad), `:core`, `:shared`. The modules
are not in this overlay; CI copies them from the repo's `opentune/`
subtree (kept current by the upstream-sync workflow, and `opentune/**`
is a build trigger, so a sync rebuilds Jarvis and the in-app updater
delivers it) and adapts them with `tools/opentune.py` — pattern
transforms with assertions, so an upstream shape change fails the build
loudly. The TV module is converted from application to library there
(leanback not required, no second launcher entry, duplicate player
service/provider/receiver dropped); the phone module is already a
library upstream, self-initialises lazily and needs no Hilt.

Routing: the C core still opens `casa.nuviofy.tv.MusicActivity`, now a
thin router by hardware (TV/box -> `com.opentune.tv.MainActivity`,
phone/tablet -> `com.opentune.MainActivity`), labelled "Hudba".
`JarvisApplication` provides Coil's singleton image loader (OpenTune
expects its Application class to); Music itself initialises lazily on
first open, never at app start. Telegram shows as unavailable (native
TDLib not built), same as a local OpenTune build.

Toolchain: OpenTune's dependencies carry Kotlin 2.4 metadata and its
modules compile against SDK 36, so the overlay pins the combination the
old host already builds the same subtree with — AGP 8.13.2, Kotlin
2.4.0, Gradle 8.13, compileSdk 36 (targetSdk stays 35), SDK platform
36 + build-tools 36.0.0 installed in CI alongside the 35 pair
`tools/android.sh` checks for. InnerTubeX demands compileSdk 37 in its
AAR metadata; only that check (and lint-vital) is disabled, as in the
OpenTune modules themselves.

Known issue: OpenTune's own in-app update check still points at the
standalone NepTune releases; if upstream releases ahead of the subtree
sync, Music may offer that APK (a separate app). Jarvis updates remain
the delivery path; disabling/redirecting that check is a follow-up.
