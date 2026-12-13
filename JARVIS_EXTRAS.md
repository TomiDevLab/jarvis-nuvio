# Jarvis extras (feat/extras)

Settings → **Jarvis extras** is the one place for this batch. Status is
staged honestly; nothing here was device-tested in this branch.

## Already existed (not duplicated)

- **Music widgets + Android Auto**: OpenTune (`opentune/`) already ships
  now-playing home-screen widgets, a `MediaLibraryService`/`MediaSessionService`
  (`PlaybackService`) and `automotive_app_desc.xml` (`uses media`), so Music
  browses/plays in Android Auto. **Podcasts have no source yet** — the module
  is still `COMING_SOON`, so there is nothing to expose to Auto; when a
  podcast source lands it should publish through the same media session.
- **Profile avatars**: server catalog with categories in the picker. This
  branch only adds local **kids** presets (emoji, category "Kids", offline);
  local ids are not synced, other devices fall back to the coloured initial.
- **Large text**: already a toggle; this branch fixes it not applying before
  the locale cache was ready, and surfaces it in Jarvis extras too.
- **Download manager**: Downloads page already lists items with sizes,
  progress, move/delete and free space. This branch adds a one-place storage
  total (app files / downloads area / cache / device free) in Jarvis extras.
- **Voice control**: parser + host already covered playback, search and the
  main menu. This branch adds Apps, Collections, Account, Profiles,
  Podcasts, YouTube and "Jarvis extras" (sk/cs/de/en).
- **Settings sharing/backup**: profile sync backups already exist. This
  branch adds a user-picked **JSON file** export/import of UI settings only.

## New in this branch

- **Home-screen widget** `ContinueWidgetProvider`: latest Continue Watching
  title (kept fresh from `WatchProgressRepository` in MainActivity) +
  Continue and Music buttons.
- **Simple TV menu**: filters the drawer to Home, Live TV, Search, Library,
  Calendar, Music, Settings. Applies immediately, no restart.
- **Day/night by time**: day/night start hours + day/night theme pickers;
  MainActivity re-checks every minute and on setting change.
- **Premiere notifications**: off by default; schedules inexact alarms from
  Calendar entries (series/season premieres + movie releases for saved/
  followed titles) with a configurable lead time. Needs
  `POST_NOTIFICATIONS` (asked only when enabled). Alarms are (re)scheduled
  while the app runs; after a reboot they are re-armed on next app open —
  there is no boot receiver for them yet.
- **Settings backup/restore**: SAF create/open document, allowlisted
  preference files only (`jarvis_features`, `jarvis_extras`, `app_modules`),
  credential-looking keys dropped. No passwords/tokens/API keys ever.
- **AI assistant BYO key**: provider choice (OpenAI, Anthropic, Gemini,
  OpenRouter, Custom), key encrypted with an Android-Keystore AES-256-GCM
  key, ciphertext in a private prefs file excluded from backups, per-provider
  consent toggle + notice. **No bundled key, no personal data, and no chat
  client yet** — this stage is secure key entry only; a future client must
  check `AiAssistantStore.hasConsent()` before any request.

## Manifest changes

- `POST_NOTIFICATIONS` permission.
- `ContinueWidgetProvider` receiver (exported, `APPWIDGET_UPDATE`).
- `PremiereAlarmReceiver` receiver (not exported).
- No new services, no Android Auto metadata added to the main manifest
  (OpenTune's library manifest already contributes it).
