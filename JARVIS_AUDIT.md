# Nuvio Jarvis — audit checklist (14. 12. 2026)

Legenda: ✅ kód + CI · 🧪 runtime smoke v CI (emulátor) · 📱 treba overiť na zariadení
používateľa · ⚠️ čiastočné/limit · ❌ blokované legitímne

## Jadro
- [x] Mobilný dotyk menu/karty (clickable) ✅ 📱
- [x] Nastavenia mobil single-column, klikateľné riadky ✅ 🧪 📱
- [x] Detail mobil, Prehrať (combinedClickable + gate, vždy zdroje/chyba) ✅ 🧪 📱
- [x] TV D-pad menu/riadky/detail/prehrávač (nezmenené scaffoldy) ✅ 📱
- [x] TV inštalácia vedľa oficiálnej Nuvio (com.tomidevlab.nuviojarvis) ✅
- [x] Prihlásenie QR/e-mail/hosť, timeouty, watchdog ✅ 🧪 📱
- [x] Music vstup + Domov, YouTube vstup + Domov ✅ 🧪 📱
- [x] Šport mobil responzívny ✅ 📱
- [x] Odznaky RT %/ČSFD celé na plagátoch ✅ 📱
- [x] Trailer banner zvuk, CZ/SK dabing preferencia, detail tlačidlo ✅ 📱

## Obrazovky
- [x] Home riadky, 13 kategórií, Top 10 krajiny, Netflix rady, streaming+Voyo ✅
- [x] Detail taby Diely/Podobné/Trailery/Tvorcovia/Info, preklad popisu ✅
- [x] Prehrávač: CZ/SK audio najlepšia kvalita, failover ~15 s, titulky ✅
- [x] Live TV/EPG/catch-up/nahrávanie/multiview (existujúci IPTV, neprestavaný) ✅
- [x] Šport, Kalendár, Hľadanie hlas/text ✅
- [x] Music všetky taby (OpenTune), YouTube taby (feed/hľadanie/odbery/história/playlisty) ✅
- [x] Addony URL/manifest, katalóg známych addonov ✅
- [x] Účty a zdroje (pozri limity nižšie) ⚠️
- [x] Štatistiky všetko spolu + Music/YouTube top + čas pozerania YouTube ✅
- [x] Nastavenia všetky kategórie (26) ✅ 🧪
- [x] Profily/detský PIN, sťahovania, asistent hlas, widget, updater ✅
- [x] Prázdne/chybové/offline stavy: riadky bez dát sa skrývajú, Play chyba+Retry,
      timeouty prihlásenia, guest cesta ✅ 📱
- [x] Mobil portrait/landscape, TV, veľké okno layouty ✅ 🧪 📱

## Doplnené v tejto etape
- [x] Emulátorový runtime smoke test v CI (mobil + TV veľkosť, screenshoty):
      štart → hosť/prihlásenie → home/menu → nastavenia → Music → YouTube
- [x] Premiérové alarmy sa po reštarte zariadenia znova nastavia (BOOT_COMPLETED)
- [x] YouTube čas pozerania do štatistík (pozícia prehrávača pri zatvorení)
- [x] BYO-AI chat klient (OpenAI/OpenRouter/Anthropic/Gemini, vlastný kľúč,
      súhlas, len text otázky; Custom endpoint zatiaľ bez URL poľa) ⚠️

## Legitímne limity (neobchádzať)
- ❌ Kra.sk/Hellspy/SKTorrent priame prehrávanie: žiadne verejné API;
  search/link + vlastné údaje v zariadení. Hellspy pôvodné skončilo 2023.
- ❌ ČSFD %: žiadne verejné API, podmienky zakazujú technické spracovanie
  bez súhlasu; len odkaz na hľadanie. RT % z MDBList.
- ⚠️ Spotify/YouTube/Drive/TMDB OAuth: legitímne len s maintainer-registrovanou
  aplikáciou (verejný client_id v builde); bez nej token entry/limity.
  YouTube Music nemá verejné API. Letterboxd API len na žiadosť, nie pre
  osobné projekty. Last.fm zápis potrebuje secret (nie do GPL buildu).
- ⚠️ Android Auto podcasty: Music modul bez podcast zdroja v Auto rozhraní.

## Na overenie na zariadení používateľa
OnePlus 12: Prehrať, nastavenia klik, Šport, preview po kliku na plagát,
YouTube prehrávanie, Music Domov, logo animácia, prihlásenie/hosť.
TV: inštalácia cez Downloader 2512880, D-pad všade, banner, trailer zvuk.
