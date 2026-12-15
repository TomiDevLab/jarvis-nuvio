#!/usr/bin/env python3
"""Jarvis: copy the complete OpenTune (Music) modules into the assembled app.

Run from the assembled app root (android/ present), with the repo's
opentune/ subtree as the argument:

    python3 tools/opentune.py <path-to-opentune-subtree>

The subtree is kept current by the upstream-sync workflow, so nothing here
may depend on a pinned OpenTune version: every adaptation is a pattern
transform on the copied files, and the structural ones assert, so an
upstream change that breaks the integration fails the build loudly instead
of silently shipping a half-integrated Music.

What is copied (into android/opentune/, wired up in android/settings.gradle.kts):
  app/     phone UI, already a library upstream (com.opentune.MainActivity,
           self-initialises lazily, no Hilt, no host Application needed)
  tv/      TV UI (com.opentune.tv.MainActivity, D-pad); upstream it is its
           own application, here it is converted to a library (below)
  core/    services, library, downloads, player service (shared)
  shared/  multiplatform models (JVM target)
  third_party/tdlib/java   Telegram source binding (the native TDLib is not
           built, so Telegram shows as unavailable, same as a local build)
  fastlane changelogs      read by app/build.gradle.kts for "What's new"

Adaptations:
  core: the compile-only FFmpeg decoder AAR path points into the old host
        app (../../app/libs/...); here the same classes come from the
        Jellyfin Maven artifact the shell already ships at runtime.
        Native ABIs are pinned to the ones Jarvis ships (+ x86_64 for QA).
  tv:   application -> library, compileSdk 37 -> 36, minSdk 26 -> 24 (the
        Jarvis floor; the phone UI never opens on a TV and vice versa),
        applicationId/signing/buildTypes dropped, manifest application
        attributes dropped (host wins), leanback no longer required (that
        would filter the APK off phones), the TV launcher entry and the
        duplicate player service/provider/receiver (declared by the phone
        module) removed, launcher-icon resources removed (name clash with
        the phone module, unused without a launcher entry).
"""
import pathlib, re, shutil, sys

src = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else None
root = pathlib.Path.cwd()
dst = root / "android" / "opentune"
if src is None or not (src / "app" / "build.gradle.kts").is_file():
    sys.exit(f"usage: opentune.py <opentune-subtree> (got {src})")
if not (root / "android" / "settings.gradle.kts").is_file():
    sys.exit("run from the assembled app root (android/settings.gradle.kts)")

def must(cond, msg):
    if not cond:
        sys.exit(f"opentune.py: {msg}")

def sub(path, pattern, repl, what, count=0):
    s = path.read_text()
    s2, n = re.subn(pattern, repl, s, count=count, flags=re.S)
    must(n > 0, f"{what}: pattern not found in {path} (upstream changed?)")
    path.write_text(s2)
    return n

def drop_block(path, header, what):
    """Remove a `header { ... }` block (brace matched) if present."""
    s = path.read_text()
    i = s.find(header)
    if i < 0:
        print(f"opentune: {what} absent in {path.name}, skipping")
        return
    j = s.index("{", i)
    depth = 0
    for k in range(j, len(s)):
        depth += {"{": 1, "}": -1}.get(s[k], 0)
        if depth == 0:
            path.write_text(s[:i] + s[k + 1:].lstrip("\n"))
            print(f"opentune: dropped {what} from {path.name}")
            return
    sys.exit(f"opentune.py: unbalanced braces dropping {what} in {path}")

# --- copy -------------------------------------------------------------------
if dst.exists():
    shutil.rmtree(dst)
ignore = shutil.ignore_patterns("build", ".cxx", ".gradle", "*.iml")
for mod in ("app", "tv", "core", "shared"):
    must((src / mod).is_dir(), f"module {mod} missing in {src}")
    shutil.copytree(src / mod, dst / mod, ignore=ignore)
tdlib = src / "third_party" / "tdlib" / "java"
if tdlib.is_dir():
    shutil.copytree(tdlib, dst / "third_party" / "tdlib" / "java", ignore=ignore)
changelogs = src / "fastlane" / "metadata" / "android" / "en-US" / "changelogs"
if changelogs.is_dir():
    shutil.copytree(changelogs,
                    dst / "fastlane" / "metadata" / "android" / "en-US" / "changelogs")

app_gradle = (dst / "app" / "build.gradle.kts").read_text()
must('id("com.android.library")' in app_gradle,
     "opentune/app is no longer a library; revisit the integration")
ver = re.search(r'versionName = "([^"]+)"', app_gradle)
print(f"opentune: copied app+tv+core+shared, version {ver.group(1) if ver else '?'}")

# compileSdk 37 everywhere (InnerTubeX AAR metadata); strip upstream
# metadata/lint disable blocks that break BundleAar inputs.
for mod in ("app", "core"):
    g = dst / mod / "build.gradle.kts"
    sub(g, r'compileSdk = 36', 'compileSdk = 37', f"{mod} compileSdk")
for mod in ("app", "core", "shared", "tv"):
    g = dst / mod / "build.gradle.kts"
    t = g.read_text()
    t = re.sub(r'tasks\.matching \{[^}]*AarMetadata[^}]*\}\s*\.configureEach \{ enabled = false \}\n', '', t)
    t = re.sub(r'tasks\.matching \{ it\.name\.startsWith\("lintVital"\) \}\.configureEach \{ enabled = false \}\n', '', t)
    g.write_text(t)

# --- core -------------------------------------------------------------------
core = dst / "core" / "build.gradle.kts"
sub(core, r'compileOnly\(files\("\.\./\.\./app/libs/lib-decoder-ffmpeg-release\.aar"\)\)',
    'compileOnly("org.jellyfin.media3:media3-ffmpeg-decoder:1.8.0+1")',
    "core FFmpeg compile-only AAR")
sub(core, r'(defaultConfig \{\n\s*minSdk = 24\n)',
    r'\1        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }\n',
    "core native ABIs", count=1)

# --- tv: application -> library ---------------------------------------------
tv = dst / "tv" / "build.gradle.kts"
sub(tv, r'id\("com\.android\.application"\)', 'id("com.android.library")', "tv plugin")
sub(tv, r'minSdk = 26', 'minSdk = 24', "tv minSdk")
# Version is read from the phone module via rootProject; in this build the
# root is android/, so point it at the copied phone module, then drop the
# application-only identity lines that used it.
s = tv.read_text()
s = s.replace('rootProject.file("app/build.gradle.kts")',
              'rootProject.file("opentune/app/build.gradle.kts")')
s = re.sub(r'\n\s*applicationId = "[^"]*"', "", s)
s = re.sub(r'\n\s*versionCode = appVersionCode', "", s)
s = re.sub(r'\n\s*versionName = appVersionName', "", s)
s = re.sub(r'\n\s*targetSdk = \d+', "", s)  # library: host targetSdk wins
s = re.sub(r'\n\s*ndk \{ abiFilters \+= listOf\([^)]*\) \}', "", s)
s = re.sub(r'\n\s*val releaseKeystore = .*', "", s)
s = re.sub(r'\n\s*val unsignedRelease = .*', "", s)
tv.write_text(s)
must("applicationId" not in tv.read_text(), "tv applicationId still present")
for header, what in (("signingConfigs {", "tv signingConfigs"),
                     ("buildTypes {", "tv buildTypes"),
                     ("dependenciesInfo {", "tv dependenciesInfo")):
    drop_block(tv, header, what)

# --- tv manifest -------------------------------------------------------------
mf = dst / "tv" / "src" / "main" / "AndroidManifest.xml"
s = mf.read_text()
must('android:name="android.software.leanback"' in s, "tv leanback feature gone?")
s = s.replace('android:name="android.software.leanback" android:required="true"',
              'android:name="android.software.leanback" android:required="false"')
s, n = re.subn(r'<application\b[^>]*>', '<application tools:node="merge">', s, count=1)
must(n == 1, "tv <application> tag not found")
# Launcher + voice-search entries: Music opens from inside Jarvis, and the
# phone module already declares MEDIA_PLAY_FROM_SEARCH.
def drop_intent_filters(text, marker):
    return re.sub(r'\s*<intent-filter>.*?</intent-filter>',
                  lambda m: "" if marker in m.group(0) else m.group(0),
                  text, flags=re.S)
s = drop_intent_filters(s, "LEANBACK_LAUNCHER")
s = drop_intent_filters(s, "MEDIA_PLAY_FROM_SEARCH")
# Player service / artwork provider / media-button receiver are declared by
# the phone module with the same names; keep exactly one declaration.
for name in ("com.opentune.playback.PlaybackService",
             "com.opentune.playback.ArtworkProvider",
             "androidx.media3.session.MediaButtonReceiver"):
    s = re.sub(r'\s*<(service|provider|receiver)\b[^>]*android:name="'
               + re.escape(name) + r'"[^>]*(/>|>.*?</\1>)', "", s, flags=re.S)
mf.write_text(s)
for gone in ("LEANBACK_LAUNCHER", "TvApp", 'required="true"'):
    must(gone not in s, f"tv manifest still contains {gone}")
must(".MainActivity" in s, "tv MainActivity lost from manifest")

# --- tv resources that clash / are unused without a launcher entry ----------
res = dst / "tv" / "src" / "main" / "res"
for p in list(res.rglob("ic_launcher*")) + [res / "drawable-xhdpi" / "tv_banner.png",
                                            res / "xml" / "network_security_config.xml"]:
    if p.is_file():
        p.unlink()
        print(f"opentune: removed {p.relative_to(dst)}")

# --- Jarvis QA hooks ---------------------------------------------------------
# TV: the router passes jarvis_qa_music through; play that song in the TV UI
# and log playing state, so emulator QA proves D-pad UI + playback, not
# just that an activity opened. Phone: log the same marker from the
# existing player-state watcher. Inert without the QA extra.
tv_main = dst / "tv" / "src" / "main" / "java" / "com" / "opentune" / "tv" / "MainActivity.kt"
sub(tv_main, r"private val voice = MutableStateFlow<String\?\>\(null\)",
    "private val voice = MutableStateFlow<String?>(null)\n"
    "    private val qaSong = MutableStateFlow<String?>(null)",
    "tv QA song flow")
sub(tv_main, r"voice\.value = spokenQuery\(intent\)",
    "voice.value = spokenQuery(intent)\n"
    "        qaSong.value = intent?.getStringExtra(\"jarvis_qa_music\")",
    "tv QA song extra")
sub(tv_main, r"setContent \{ TvTheme \{ TvRoot\(viewModel\(\), voice, remote\) \} \}",
    "setContent { TvTheme { TvRoot(viewModel(), voice, remote, qaSong) } }",
    "tv QA song root")
sub(tv_main, r"spokenQuery\(intent\)\?\.let \{ voice\.value = it \}",
    "spokenQuery(intent)?.let { voice.value = it }\n"
    "        intent.getStringExtra(\"jarvis_qa_music\")?.let { qaSong.value = it }",
    "tv QA song new intent")
tv_root = dst / "tv" / "src" / "main" / "java" / "com" / "opentune" / "tv" / "TvRoot.kt"
sub(tv_root,
    r"fun TvRoot\(player: TvPlayer, voice: MutableStateFlow<String\?> = MutableStateFlow\(null\), remote: TvRemote\? = null\) \{",
    "fun TvRoot(player: TvPlayer, voice: MutableStateFlow<String?> = MutableStateFlow(null), remote: TvRemote? = null, "
    "qaSong: MutableStateFlow<String?> = MutableStateFlow(null)) {",
    "tv QA root signature")
sub(tv_root, r"val nav = remember\(player, remote\) \{ TvNav\(stack, player, remote\) \}",
    "val nav = remember(player, remote) { TvNav(stack, player, remote) }\n"
    "    val qa by qaSong.collectAsState()\n"
    "    LaunchedEffect(qa) { qa?.takeIf { it.isNotBlank() }?.let { id ->\n"
    "        nav.play(Song(videoId = id, title = \"QA\", artist = \"\", thumbnailUrl = null), \"jarvis-qa\"); qaSong.value = null } }\n"
    "    val qaPlaying by player.isPlaying.collectAsState()\n"
    "    val qaCurrent by player.currentSong.collectAsState()\n"
    "    LaunchedEffect(qaPlaying, qaCurrent?.videoId) {\n"
    "        android.util.Log.i(\"jarvis-music\", \"playing=$qaPlaying id=${qaCurrent?.videoId ?: \"\"}\") }",
    "tv QA play + log")
phone_main = dst / "app" / "src" / "main" / "java" / "com" / "opentune" / "MainActivity.kt"
# Phone first-run onboarding (language picker) swallows the deeplink, so QA
# plays through the player directly, same as the TV hook above.
sub(phone_main, r"private fun receive\(intent: Intent\?\) \{",
    "private fun receive(intent: Intent?) {\n"
    "        intent?.getStringExtra(\"jarvis_qa_music\")?.takeIf { it.isNotBlank() }?.let { id ->\n"
    "            lifecycleScope.launch { kotlinx.coroutines.delay(3000); playerVm.play(com.opentune.data.model.Song(videoId = id, title = \"QA\", artist = \"\", thumbnailUrl = null), \"jarvis-qa\") } }",
    "phone QA play")
sub(phone_main, r"\.collect \{\n(\s*)// Only where the window exists",
    ".collect {\n"
    "                    android.util.Log.i(\"jarvis-music\", \"playing=${vm.isPlaying.value} id=${vm.currentSong.value?.videoId ?: \"\"}\")\n"
    r"\1// Only where the window exists",
    "phone QA playing log")

print("opentune: integration transforms applied")
