# Jarvis Nuvio

Fork of [homelessbrian/NuvioPlusIPTV](https://github.com/homelessbrian/NuvioPlusIPTV)
(GPL-3.0), kept as close to upstream as possible: same app, same Nuvio
login/sync, same features. Guide and rebrand changes come later.

## Nuviofy design

The whole app (TV, phone, large windows/PC, Live TV guide, detail, player
chrome, settings and the Music module) uses the design language of
[Nuviofy](https://github.com/jyan1992/nuviofy) by jyan1992 (GPL-3.0, same
license as this fork; studied at commit `726e360`, user-approved processing
2026-12-13). No Nuviofy code or assets were copied: its published design
values (`src/layout.h`, `src/botoes.h`, `src/corviva.h`) were reimplemented
in our Compose theme tokens. Attribution stays here and in
`ui/theme/PrimitiveTokens.kt`.

Design tokens (1080p px in Nuviofy = 2x our dp):

| Token | Value | Use |
| --- | --- | --- |
| Page background | `#0D0D0D` | every screen, splash |
| Island | `#121316` | panels, menus, modals, sidebar, top capsule |
| Island raised / chip | `#24262B` | chips, primary-button rest, fields |
| Card | `#1A1C20` | card surfaces |
| Resting pill | `#303030` | resting menu item / pill |
| Focused line | `#2E3036` | focused row (white ~13% over island) |
| Skeleton | `#2C2C2C` | poster/card without art |
| Accent (default) | white fill, ink `#121316` | focused/selected pills and buttons, no outline |
| Focus ring | white, 4px (2dp) | artwork cards/posters/fields only |
| Secondary text | `#B3B3B3`, warm gray `#A3A19C` | meta, resting labels |
| Veil | black 42% solid / 28% blurred | behind sheets and dialogs |
| Corners | panel 28px, card ~5.5% of smaller side, buttons/nav/chips pill | shapes |
| Motion | short, calm, no overshoot; ring settles ~120ms; focus scale 1.03-1.06 in rows | D-pad |

Rules kept from Nuviofy: windows and labels keep their size and place while
moving; glass island panels with a weak top light and soft glow; focus is a
fill, not an outline, wherever filling is possible; the ring stays only on
artwork. `AppTheme.NUVIOFY` ("Nuviofy" in Settings) is the default theme;
the other themes keep their accent over the same island surfaces, shapes and
focus rules, and a previously stored theme choice is not overwritten.
Not ported (separate features, not design): dynamic accent from artwork
("live color"), the clock island/notices, Top-10 expanding cards and the
glass player bar layout - the player keeps its controls, restyled.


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

Application ID is `com.tomidevlab.nuviojarvis`, so Nuvio Jarvis installs
beside official Nuvio on phone and TV (sharing official Nuvio's ID with a
different signature made Android reject the APK as an invalid package).
First install needs a fresh sign-in; Nuvio sync restores settings/library.
Stable release assets: `JarvisNuvio-universal.apk` (Downloader/TV, biggest),
`JarvisNuvio-arm64-v8a.apk` (smaller, most TVs/phones) and
`JarvisNuvio-armeabi-v7a.apk` (32-bit TV boxes).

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

## Languages and voice control (Jarvis additions)

First-class languages: Slovak, Czech, German, English. UI string coverage:
7032/7032 keys in each of `values-sk`, `values-cs`, `values-de` (English is
the base `values`). Choose the main language in Settings → Appearance →
App Language (Slovenčina / Čeština / Deutsch / English / system default);
it persists across restarts and applies immediately (activity recreates).

Voice control: floating microphone button (bottom end) on phone and TV.
Tap to speak in the selected app language (sk-SK / cs-CZ / de-DE / en-US);
long-press shows example commands. Commands: play/pause/resume/stop,
next/previous, seek back/forward, volume up/down/mute, navigation
(Home, Live TV, Sports, Calendar, On Demand, Recordings, Downloads,
Settings, Search), "search <title>" and back — in Slovak, Czech, German
and English. Parser lives in `jarvis/voice/VoiceCommandParser.kt` with unit
tests; on each upstream sync, translate new strings into values-sk/cs/de
and extend the phrase tables if new sections appear. Recognition needs the
device speech service, usually with internet.

## Downloader code (Fire TV / Android TV)

Stable APK URL (always newest build):
https://github.com/TomiDevLab/jarvis-nuvio/releases/latest/download/JarvisNuvio-universal.apk

Install: open the Downloader app, enter the numeric code (registered at
go.aftvnews.com, see release notes), download and install. Allow installs
from Downloader if asked. The code itself is recorded here once registered.

## Stream failover

Auto-selected streams that fail or show no first frame within the startup
timeout (default 15 s, adjustable 5–45 s) automatically fall back to the next
matching source, up to 7 further sources by default (adjustable 1–10), with
an on-screen "trying the next stream (n/total)" status. Enabled by default;
toggle and sliders in Settings → Playback → Auto-play (fallback to next
matching source). Manual stream selection is unchanged; the working source
is cached for reuse and tried sources are skipped within the attempt.

## Trakt comment translation

Trakt comments are auto-translated into the selected app language
(sk/cs/de/en) on-device with ML Kit (free, no key; language model downloads
on first use, ~30 MB per pair, then offline; needs Google Play services,
so Fire TV may fall back to the original). Toggle in Settings → Tracking
(Trakt) → "Automaticky prekladať komentáre", default on. Translated comments
show "Preložené · Zobraziť originál" to view the original. Translations are
cached in memory per comment+language.

## Netflix-style home rows

Home shows (after Continue Watching) "Čoskoro" (future releases from loaded
catalogs), "Pretože si pozeral …" (shared genres with recently watched) and
"Odporúčané pre teba" (genre-weighted picks; top-rated fallback without
history). Built from already-loaded addon catalogs + watch history, no new
API/key. Toggle in Settings → Layout/Home → "Riadky ako Netflix…", default
on. Limit: coming-soon only shows unreleased titles present in loaded
catalogs (hidden if "hide unreleased" is on).

## Feature waves status

Already upstream (kept): skip intro/recap segments + next-episode autoplay,
downloads page + VOD download service, multiple profiles with PIN lock and
per-profile history/settings, Nuvio profile settings sync, night mode audio,
subtitle preferred-language (device/app language), in-app updater (now
pointed at TomiDevLab/jarvis-nuvio releases), stream quality/language badges,
adaptive buffering/backup watchdog.

Jarvis additions: stream failover (default on, torrent included), Trakt
comment auto-translation (ML Kit), Netflix-style home rows, kids mode filter
(family/animation rows), large text, phone-as-remote LAN web remote with
pairing code (Settings → Layout/Home), speed test + diagnostics, PiP on
phone, voice control sk/cs/de/en.

Partial/limits: subtitle auto-translation of cues not yet (preferred-language
subtitles auto-selected; comment translation done); premiere/new-episode
push notifications not yet (calendar + coming-soon rows exist); smart
quality uses upstream adaptive buffering + failover rather than a bitrate
cap; kids mode filters Jarvis rows, full profile PIN is upstream profile lock.

## Waves 3-4 status

Existing upstream: trailer preview on home/On Demand, audio/subtitle delay
remembered per stream, cross-device resume via Nuvio sync/history, voice
control layer (assistant backend pluggable, off until user provides key/server).
Jarvis additions: mood picker + family voting + sleep timer + spoiler/data-saver
toggles in Settings → Layout/Home.
Partial/blocked: CSFD has no free public API (no scraping; integration point
only), watch-together needs a relay server (protocol: invite code + play/pause/
seek events over WebSocket; hosting decision pending), Chromecast sender not
added (format limits), cinema lights need user HA address/token entry UI,
subscription reminders need expiry-date entry UI. None bought/hosted.

## Privacy (Jarvis assistant and all Jarvis features)

No personal data (name, family, email, accounts, playlists, credentials,
tokens, location, identity-tied watch history) is hardcoded in the repo/app
or sent to any AI backend or third party by default. Voice commands and
comment translation run on-device. Any future cloud assistant backend is
OFF until the user explicitly opts in per backend; then only the minimum
anonymized request text is sent, shown to the user first. No telemetry or
analytics added. Watch history/recommendations stay on device and in the
user's existing Nuvio/Trakt accounts. Test data is generated only.

## Jarvis assistant providers (bring-your-own-AI)

Default: open-source/free on-device voice commands + local recommendations,
no key, no data leaves the device. Optional: user's own AI agent
(OpenAI-compatible / Gemini / Claude / own Ollama or local server) — key or
endpoint entered by the user, stored only on device, masked, deletable,
never synced or in the repo; before enabling, the app explains that only
anonymized request text would be sent and costs/terms are the user's with
their provider. Local LLM feasibility: small quantized models are feasible
on modern phones, generally too heavy for TV boxes — rule-based commands
remain the TV default. Muse itself cannot be embedded (no public API for
this personal agent; personal data must not enter the app): "Jarvis v Muse"
opens muse.ai and share actions send title+question via the Android share
sheet; if Meta/Muse offers an official API later it plugs in as a provider.

## Sharing from TV/phone

Share is a generic Android chooser (Muse, WhatsApp, Telegram, e-mail, notes,
any installed app); Jarvis in Muse is one option, not the only route. On TV,
share shows a QR code encoding the prepared text directly (no account, no
personal data beyond title/question); scanning with the phone opens the text
there for the normal share chooser. Example (sk): "Ahoj Jarvis, čo mi vieš
povedať o filme <Názov> (<rok>)? Oplatí sa pozrieť a kde ho nájdem s českým/
slovenským dabingom alebo titulkami?" Preview/edit before sending; last
destination remembered by Android chooser.

## Automatic subtitles

Toggle in Settings → Layout/Home (default on). Priority: existing subtitles
in the app language (preferred-language selection upstream), then other
languages translated on-device with ML Kit (same engine as comment
translation, sk/cs/de/en, model downloads on first use ~30 MB/pair), then
generation from audio. Live ASR generation reuses the Sherpa ASR already in
the app for subtitle sync; full live cue generation + caching is staged —
accuracy depends on audio/language, TV hardware may lag, nothing leaves the
device. Honest status: toggle + preferred-language + translation engine
done; live generated cues partial.

## AI dubbing (experimental)

Toggle in Settings → Layout/Home, default off. Pipeline: subtitles/ASR →
ML Kit translation to app language → on-device TTS (sk/cs/de/en where the
device voice exists; phones usually yes, TVs often limited/no TTS voice)
spoken over ducked original audio, adjustable rate/pitch in code. Robotic
voice, timing may drift; best for documentaries/news/simple dialogue, not a
replacement for real dubbing. Everything on-device; BYO-AI provider only
with explicit opt-in. Live cue-to-speech wiring staged with auto-subtitles.

## Dubbing decision (quality gate)

Auto-subtitles are primary. The only voice feature is "Hlasový preklad popri
titulkoch" — translated subtitle lines read aloud quietly over ducked
original audio, subtitles stay visible; it cannot run without subtitles
unless explicitly overridden. No robotic single-voice "full dubbing" will
ship. Full AI dubbing only later if natural multi-voice delivery matching
characters/emotion/timing is possible (e.g. user's own BYO-AI provider,
explicit opt-in); no voice cloning of real actors without rights/consent.

## Aplikácie (moduly) — ako pridať ďalšiu aplikáciu

Nuvio Jarvis je pripravený na pridávanie ďalších aplikácií/modulov.
**Nie je žiadne podmenu „Aplikácie“** — každá pridaná aplikácia sa zobrazí
priamo v hlavnom menu pod presným názvom, ktorý používateľ povie
(`customName`), a po kliknutí sa otvorí vnútri Nuvio Jarvis; Späť sa vráti
na predchádzajúcu obrazovku/menu. Správa (zapnúť/vypnúť, poradie v menu,
zobraziť pripravované) je v Nastaveniach → Obsah a objavovanie →
Aplikácie. Register je v
`app/src/main/java/com/nuvio/tv/modules/AppModules.kt`
(`AppModuleRegistry.modules`), obrazovka správy a hostiteľa modulu v `AppsHubScreen.kt`.
Každý modul má: `id`, lokalizovaný názov a popis (string resources
sk/cs/de/en), ikonu, druh, vstupnú cestu, predvolené zapnutie a zoznam
oprávnení. Používateľ vie moduly v Nastaveniach zapnúť/vypnúť,
preusporiadať a zobraziť pripravované („čoskoro“); voľby sa ukladajú len
lokálne v zariadení.

Druhy modulov:
1. **Natívny modul** (`ModuleKind.NATIVE`): nová obrazovka v aplikácii +
   route v `Screen.kt` + composable v `NuvioNavHost.kt`, potom jeden záznam
   v registri. Takto sú zapojené Live TV, On Demand, Šport, Kalendár,
   Nahrávky a Stiahnuté.
2. **Web/PWA modul** (`ModuleKind.WEB` + `webUrl` + `inMainMenu = true` +
   `customName`): v menu je pod zvoleným názvom, po kliknutí sa otvorí
   vstavaný WebView s vlastným úložiskom (DOM storage) vnútri aplikácie;
   stačí záznam v registri, bez nového dizajnu.
3. **Externá aplikácia** (`ModuleKind.EXTERNAL_APP` + `packageName`):
   spustí nainštalovanú aplikáciu, inak otvorí jej stránku v obchode.
4. **Pripravovaný** (`ModuleKind.COMING_SOON`): zástupný slot (Hudba,
   YouTube, Podcasty), viditeľný len po zapnutí „Zobraziť pripravované“.

Pravidlá súkromia: moduly medzi sebou nezdieľajú osobné údaje bez
výslovného súhlasu používateľa; oprávnenia modulu sa deklarujú v registri
a nikdy sa neudeľujú potichu; žiadna telemetria. Pridanie modulu = záznam
v registri (+ prípadne obrazovka/route) a preklady názvu/popisu; položka v hlavnom menu,
správa a poradie fungujú automaticky.

## Music (OpenTune) a automatické aktualizácie upstreamov

**Music** v hlavnom menu je kompletná aplikácia OpenTune
(https://github.com/justshivv/Opentune, GPL-3.0, atribúcia zachovaná)
zabudovaná natívne do Nuvio Jarvis: zdroj je v `opentune/` ako git subtree
(zaznamenaný upstream commit af9ea0b), jej `app` modul sa stavia ako
knižnica (`:opentune-app` + `:core` + `:shared`), kliknutie na Music otvorí
`com.opentune.MainActivity` vnútri aplikácie, Späť sa vracia do menu.
Funkcie: home/search/library/playlisty, prehrávač a layouty, texty piesní,
rádio, podcasty/audioknihy, offline sťahovanie, EQ, crossfade, témy,
nastavenia, listen together, importy, scrobbling, Android Auto/casting.
Úpravy oproti upstreamu: žiadna launcher ikona, inicializácia z host
Application, telemetria používania vypnutá, samoaktualizácia Music vypnutá
(aktualizuje sa celá Nuvio Jarvis), minSdk 24.

**Automatický sync** (`.github/workflows/upstream-sync.yml`, denne 04:17 UTC
+ ručne): stiahne `homelessbrian/NuvioPlusIPTV` (dev) a
`justshivv/Opentune` (main, subtree pull do `opentune/`), zlúči do `dev` so
zachovaním našich zmien (názov Nuvio Jarvis, ikona, sk/cs/de/en, moduly,
Music). Čisté zlúčenie → push + build workflow → release so stabilným
`JarvisNuvio-universal.apk` (Downloader 2512880) a arm64 variantom.
Konflikt alebo zlyhanie buildu → nič sa nepublikuje, otvorí sa issue
„Upstream sync conflict“ a posledná dobrá verzia zostáva aktuálna.

**OpenTubeX (YouTube, AGPL-3.0)** sleduje ten istý workflow (job
`opentubex`, denne po hlavnom synce, nezávisle od jeho výsledku):
zistí HEAD predvolenej vetvy `OpenTubeX/OpenTubeX` a najnovší release a
porovná ich so záznamom v `.github/upstream-tracking.json` (prvý beh len
zapíše východiskový stav). Kým neexistuje modul `youtube/` alebo
`opentubex/`, nič nemerguje ani nepublikuje — pri novom release/commite
len aktualizuje záznam a otvorí issue „OpenTubeX update available“
(bez duplicitných issue). Po integrácii modulu ako subtree (a zapísaní
integrovaného commitu do tracking súboru) robí `git subtree pull` ako
OpenTune: čistý merge → push + build/release, konflikt alebo zlyhanie
buildu → nič sa nepublikuje a otvorí sa issue. Pri integrácii zachovať
AGPL-3.0 licenciu/atribúciu a dostupnosť zdrojového kódu.

**Aktualizácia aplikácie v zariadení** (in-app updater, flavor `full`):
kontroluje GitHub releases `TomiDevLab/jarvis-nuvio` (kanál stable/beta),
porovná verziu s nainštalovanou, vyberie APK podľa ABI zariadenia
(arm64-v8a a pod., inak universal), stiahne ho s progressom a overením
checksumu a nainštaluje cez systémový inštalátor (FileProvider,
`REQUEST_INSTALL_PACKAGES` / povolenie „inštalovať neznáme aplikácie“),
prípadne potichu v idle režime na Android 12+. Nastavenia → Aktualizácie:
kanál, banner, **automatická kontrola** (predvolene zapnutá; vypnutá =
kontroluje sa len ručne tlačidlom), **automatické sťahovanie**
(predvolene zapnuté; vypnuté = APK sa stiahne až po potvrdení v banneri,
inštalácia sa vždy pýta, kým nie je zapnutá automatická inštalácia),
automatická inštalácia a ručná kontrola. Periodická kontrola na pozadí
beží každých 12 hodín, keď je automatická kontrola zapnutá.

## Standard module integration rule (standing rule)

Every future app/module added to Nuvio Jarvis gets the same treatment as
Music (OpenTune):

- Integrated directly into Nuvio Jarvis — native, inside the app, no
  external/web final state, no separate launcher entry.
- Unified Jarvis graphics/theme across the whole app: near-black dark blue
  background, turquoise/cyan accents, subtle gold, same typography, cards
  and menu styling as the host. The module must not look like a separate app.
- Entry directly in the main menu under the exact name the user gives;
  opens inside the app with Back returning to the menu.
- Auto-updates from its upstream via the daily sync workflow
  (.github/workflows/upstream-sync.yml).
- GPL/attribution respected (keep license + attribution in settings/about).
- Telemetry off; no personal data sharing between modules without consent.
- Versions aligned to the host where they conflict (e.g. Media3); any
  feature disabled for compatibility is documented here.

## Android Auto (Music + YouTube/filmy len zvuk)

One media session (Music's `PlaybackService : MediaLibraryService`,
`automotive_app_desc` media) serves the car. Root folders: Hudba – Domov /
Nedávne / Knižnica (full Music tree, search, voice), **YouTube (len zvuk)**
(História/Odbery/Playlisty/Domov) and **Filmy a seriály (len zvuk)**
(Pokračovať v pozeraní + search). App content reaches core through the
`CarExternalProvider` registry (dependency inversion; core cannot depend on
the app module), registered in `NuvioApplication.onCreate`.

- YouTube resolve prefers the extractor's audio-only URL, else the lowest
  video URL's audio track. Films resolve addon streams ranked CZ/SK-audio
  first, best quality (same `StreamQualityRank` as autoplay), up to 5
  failover candidates tried in order on playback error, resuming at the
  saved position. Only streams that become a direct HTTP URL in-app play in
  the car (direct addon URL, cached direct-debrid, YouTube-id); torrent-only,
  Usenet, media-server and external links are skipped — honest limit.
- In the car there is no video surface at all and the session disables the
  video track for YouTube/film items (films also prefer sk/cs audio).
- Search mixes Music + YouTube + films; keywords route voice/search:
  "pusti film …", "zahraj … na YouTube", plain queries stay Music-first.
  Play/pause/next/seek work through the media session as before.
- Phone video gate: while Android Auto/car mode is connected
  (androidx.car.app `CarConnection`, UiMode car, or the AA host holding the
  media session), film/series/YouTube on the phone is audio-only with a
  Slovak message; no fullscreen/PiP. The phone cannot read parked/moving
  state through public APIs and the AA host enforces driving restrictions
  on the car display, so fullscreen video returns only after the car
  disconnects. No override/bypass.
- Device test: Android Auto desktop head unit (DHU) or car — browse all
  five root folders, play a song, a YouTube history item and a
  continue-watching film (audio only, controls + seek), voice "pusti film …"
  and "zahraj … na YouTube", then with AA connected open a film/YouTube
  video on the phone (audio + Slovak message, no fullscreen), disconnect
  and confirm video/fullscreen return.

## Opravy zo screenshotov (14. 12. 2026)
- Play vždy automaticky vyberie CZ/SK najlepšiu kvalitu bez panelu (aj pri uloženom
  MANUAL/neplatnom regexe; fallback cez všetky zdroje). Panel len manuálne cez Zdroje;
  na mobile jeden stĺpec na celú šírku, in-player Zdroje panel tiež plná šírka.
- Live TV EPG na mobile: jeden stĺpec – kanál + Teraz/Ďalej celý text (2 riadky).
- Aktualizácie: oficiálna Nuvio, stará kópia a Nuvio Jarvis môžu byť vedľa seba,
  nič sa neodinštaluje. Updater mieri len na com.tomidevlab.nuviojarvis, banner
  ukazuje „Nuvio Jarvis + verzia", žiadny migration dialóg. Zlý/chýbajúci stiahnutý
  súbor sa zahodí, takže Retry stiahne znova namiesto zaseknutého banneru.
