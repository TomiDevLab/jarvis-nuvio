# Zdroje a kategórie (ďalšia etapa po oprave mobilného ovládania)

Stav: **neimplementované** — zámerne až po uzavretí a otestovaní mobilnej
opravy (dotyk/layout). Nič z tohto nie je v release s mobilnou opravou.

## Zdroje (schválené používateľom)

Používateľ sa prihlasuje vlastnými účtami; prihlasovacie údaje len bezpečne
v zariadení (Keystore/EncryptedSharedPreferences), nikdy sync ani repo.
Žiadny bundlovaný obsah ani účty. Rešpektovať podmienky a rate limity;
kde nie je použiteľné API, len search/link integrácia + úprimný report.

- [ ] Webshare.cz — overiť oficiálne API/podmienky, prihlásenie vlastným účtom
- [ ] Kra.sk — overiť oficiálne API/podmienky, prihlásenie vlastným účtom
- [ ] Torrent.sk — overiť oficiálne API/podmienky, prihlásenie vlastným účtom
- [ ] Hellspy — overiť oficiálne API/podmienky, prihlásenie vlastným účtom

Každý titul zobrazuje zdroj, kvalitu a dabing/titulky. Automatický výber
streamu s failoverom na ďalší zdroj, ak prehrávanie nezačne (existujúce
pravidlo stream failoveru v aplikácii).

## Kategórie na Home (presne tieto, žiadne iné)

1. Pokračovať v pozeraní
2. Čo pozerám
3. Najnovšie filmy
4. Najnovšie seriály a nové diely
5. CZ/SK dabing (spolu)
6. CZ/SK titulky (spolu)
7. 4K/HDR
8. Pretože si pozeral…
9. Čoskoro
10. ČSFD top
11. Detské a rodinné (preferencia CZ/SK dabingu)
12. Rozprávky (klasické CZ/SK rozprávky s dabingom, zvlášť od Detské a rodinné)
13. Vianočné (vianočné filmy/rozprávky)

Poznámky k realizácii:

- ČSFD top: ČSFD nemá voľné verejné API; bez scrapingu len odkaz na
  rebríček/hľadanie na csfd.cz, kým sa nenájde legitímny zdroj dát.
  (V detaile titulu už je tlačidlo ČSFD otvárajúce hľadanie názov+rok.)
- Riadky na Home sú dnes katalógové riadky z addonov + Continue Watching;
  nové kategórie treba namapovať na existujúci systém riadkov, nie
  duplikovať Home.
- Implementovať po etapách a otestovať každú etapu zvlášť (mobil aj TV),
  zdroje po jednom, až po potvrdení mobilnej opravy na zariadení.

## Riadky streaming služieb (samostatná sekcia, po oprave mobilu)

- [ ] Netflix
- [ ] Disney+
- [ ] Max (HBO)
- [ ] Prime Video
- [ ] Apple TV+
- [ ] SkyShowtime
- [ ] Voyo
- [ ] Paramount+

Každá: najnovšie filmy/seriály z danej služby, dostupnosť CZ/SK dabingu
a titulkov zo zdrojov vyššie. V nastaveniach prepínače, ktoré služby sa
zobrazujú. Metadáta poskytovateľov legitímne (TMDB watch providers /
networks), len nominatívne názvy služieb, žiadne logá/obsah služieb.
Stav: neimplementované, ďalšia etapa spolu so zdrojmi/kategóriami.

## „Čo pozerať dnes večer?" (po oprave mobilu)

- [ ] Výrazný mood-based náhodný výber na Home: nálada, dostupný čas,
      s kým pozerá, preferencia CZ/SK dabingu/titulkov; vyberie titul
      z katalógov/zdrojov.
- Filtre/zoznamy NIE sú potvrdené — vynechať, kým používateľ nepotvrdí.

## Dizajn (po oprave mobilu)

- [ ] Netflix-style layout: hero banner, horizontálne riadky, veľké karty,
      hover/tap preview; vo farbách Jarvis (takmer čierna tmavomodrá,
      tyrkysovo-cyan glow, jemná zlatá), futuristický sci-fi pocit na
      Home/kategóriách/detaile/Music. Zachovať mobilný dotyk, TV D-pad
      aj PC layout, čitateľnosť a výkonovo bezpečné efekty.
- Stav: v tomto release sa vizuál nemenil (len layout/dotyk/trailer/ČSFD
  tlačidlá); dizajn je ďalšia etapa po potvrdení core opravy.

## Dizajn mockupy + AI asistent (čiastočne v tomto builde)

Mockupy schválené (mobil/TV/Music): Netflix riadky/hero, Jarvis tmavomodrá/
cyan/zlatá, ľavé menu TV vrátane Music, bottom nav mobil.
- Hotové v tomto builde: Jarvis farby adaptívnej navigácie (bottom bar pill,
  rail, More sheet), bottom nav mobil, ľavé menu TV (existujúce) vrátane
  Music, hero/riadky (existujúce), označené Trailer/ČSFD tlačidlá.
- Ďalšia etapa: plný vizuálny redesign Home/detail/Music podľa mockupov
  (veľké karty, glow efekty, Music obrazovka) — po potvrdení core opravy.

AI asistent:
- Hotové v tomto builde: hlas (existujúci, sk/cs/de/en) + textové príkazy
  (dlhé podržanie mikrofónu), ovládanie aplikácie (hľadanie, Music, Live TV,
  Domov, pauza/play…), „Čo pozerať dnes večer?" mood chipy (akcia/komédia/
  rozprávky/vianočné cez hľadanie) a hlasový príkaz otvárajúci Discover.
  Všetko on-device, žiadne osobné údaje von, žiadna telemetria.
- Ďalšia etapa: BYO-AI vlastný provider kľúč bezpečne v zariadení alebo
  free on-device open-source model; cloud len s výslovným súhlasom.
  V tomto builde žiadny cloud model nie je napojený.

## Artwork a ČSFD odznak

- Pravidlo: filmy/seriály/hudba zobrazujú reálne plagáty/artwork z
  metadátových poskytovateľov (TMDB/katalógy addonov), reálne logá kde
  sú dostupné. Nikdy generované/falošné plagáty v obsahu; mockupy sú len
  dizajnová referencia. Overené: karty/detail načítavajú poster/backdrop/
  logo z metadát (Coil), placeholder len keď poskytovateľ artwork nemá.
- ČSFD odznak na plagátových kartách: bez legitímneho voľného zdroja
  hodnotenia odznak nezobrazuje %; je to odkaz (ťuknutie otvorí ČSFD
  hľadanie názov+rok), rovnako ako tlačidlo v detaile. Na TV neodoberá
  D-pad fokus.
- Dizajn zosvetlenie: adaptívna navigácia má svetlejší tmavomodrý
  gradient, priesvitné glass panely a cyan hranu; skutočný backdrop blur
  v navigácii nie je (výkon TV/low-end), plný glass redesign kariet/
  panelov v celej aplikácii je ďalšia etapa.

## Addony (Stremio-style, ako Nuvio)

Overené v kóde: inštalácia cez URL/manifest (aj deep link), katalógy/
streamy/titulky z addonov, zapnutie/vypnutie, poradie (drag + Catalog
Order), odstránenie, nastavenia addonov cez ich konfiguračné stránky.
Dostupné vo všetkých layoutoch: Nastavenia → Addony (mobil cez Viac,
PC rail, TV sidebar). Home riadky sú katalógy addonov; nové kategórie
sa na ne namapujú v ďalšej etape. Opravený gap: potvrdzovací dialóg
inštalácie mal pevnú šírku 560dp (pretečenie na mobile), teraz max
560dp / 92 % šírky.

## Schválené vylepšenia — stav (mobilný dotyk má prednosť)

1. Trailer dlhým podržaním plagátu: ČIASTOČNE — dlhé podržanie karty už
   existuje (možnosti), trailer preview je viazaný na TV fokus; premapovanie
   na dotykové dlhé podržanie je ďalšia etapa (konflikt s existujúcimi
   možnosťami treba vyriešiť v UI).
2. Cross-device resume mobil→TV: EXISTUJE — synchronizácia profilu/
   Continue Watching cez Nuvio účet; overiť na zariadeniach po oprave.
3. Notifikácie nových dielov: ČIASTOČNE — Kalendár + pripomienky Live TV
   existujú; systémové notifikácie pre seriály z katalógov ďalšia etapa.
4. Detský profil s PIN: ČIASTOČNE — profily s PIN existujú; detský režim
   (obmedzenie obsahu) ďalšia etapa.
5. Hlasové hľadanie vo všetkých zdrojoch: ČIASTOČNE — hlasové/textové
   hľadanie existuje a hľadá v katalógoch addonov; nové zdroje
   (Webshare/Kra/Torrent/Hellspy) sa pripoja v etape zdrojov.
6. Offline sťahovanie filmy+hudba: EXISTUJE/ČIASTOČNE — Downloads pre
   filmy/seriály v aplikácii, Music (OpenTune) má vlastné sťahovanie;
   overiť na mobile po oprave.
7. Cinema mode (stmaviť svetlá + spustiť film, Home Assistant):
   BLOKOVANÉ/ďalšia etapa — HA integrácia v kóde nie je; treba HA adresu/
   token používateľa uložený len v zariadení.

## Druhé kolo vylepšení — stav

1. Automatické titulky v jazyku aplikácie: ČIASTOČNE — preferovaný jazyk
   titulkov v nastaveniach prehrávača existuje; generovanie titulkov
   on-device, keď žiadne nie sú, je ďalšia etapa (model/výkon).
2. Hlasový preklad ako doplnok titulkov: BLOKOVANÉ/ďalšia etapa — len
   s kvalitnou bránou, žiadny robotický plný dabing; v tomto builde nie je.
3. Skip intro + auto ďalší diel: EXISTUJE — SkipIntroRepository,
   auto-next epizóda vrátane externých prehrávačov.
4. Watch together synchronizované: EXISTUJE — Watch Party v aplikácii;
   overiť v novom layoute na zariadeniach.
5. Mobil ako TV ovládač: ČIASTOČNE — remote infraštruktúra v kóde existuje
   (RemoteControlStore/Router); spárovanie mobil↔TV overiť/dokončiť.
6. PiP na mobile: ČIASTOČNE — manifest PiP podporuje; vstup do PiP pri
   odchode z prehrávača na telefóne overiť na zariadení.
7. Backup/sync nastavení medzi zariadeniami: ČIASTOČNE — sync profilu cez
   účet existuje; úplný backup/export nastavení ďalšia etapa.

## Tretie kolo — stav

- Sleep timer: ČIASTOČNE — v Live TV prehrávači existuje; do hlavného
  prehrávača/hudby ďalšia etapa.
- Mobile data saver: ĎALŠIA ETAPA — v kóde nie je; obmedzenie kvality/
  sťahovania na mobilných dátach.
- Chromecast: ĎALŠIA ETAPA — Cast SDK v aplikácii nie je.
- Family voting (hlasovanie rodiny o filme): ĎALŠIA ETAPA.
- Speed test/diagnostika: ĎALŠIA ETAPA.
- Spoiler protection/rozmazané obrázky: NEPIDÁVAŤ (výslovne odmietnuté).

## Music vylepšenia — stav

OpenTune (Music) má vstavané texty piesní (lyrics vrátane plávajúcich),
rádio/podcasty a sťahovanie; glass dizajn Music obrazovky je ďalšia etapa
(v tomto builde sa Music UI nemenilo). Word-by-word synchronizácia textov,
EQ + nočný zvuk, listen together, rozpoznávanie skladby a AI DJ podľa
nálady cez Jarvis asistenta: overiť rozsah OpenTune / ďalšia etapa,
v tomto builde nepridané.

## YouTube / OpenTubeX (schválené spracovanie kódu 13. 12. 2026)

Zistené: OpenTubeX (opentubex.org, github.com/OpenTubeX/OpenTubeX) je
AGPL-3.0 beta, fork FreeTube, Electron/Capacitor (JavaScript), Android 8+
existuje (F-Droid/Obtainium), bez oficiálneho YouTube API (vlastný
extractor/Invidious), SponsorBlock, odbery/história/playlisty lokálne,
background prehrávanie, sťahovanie cez yt-dlp (nie v Lite).
Plán ďalšej etapy po mobilnom core: „YouTube" priamo v hlavnom menu ako
Music. AGPL kód v GPL-3.0 forku znamená AGPL povinnosti pre kombinované
dielo — zdokumentovať licenciu a zdroj; ak zlúčenie Capacitor kódu nebude
čisté, natívny YouTube modul s funkciami OpenTubeX (odbery, história,
playlisty, SponsorBlock, Return Dislike, background/PiP, sťahovanie,
komentáre, bez reklám/účtu). Denný auto-sync upstreamu OpenTubeX,
pri konflikte sa nič nepublikuje (ako Nuvio/OpenTune sync).
V tomto builde YouTube modul NIE je.

## Prihlásenie Nuvio (regresia)

Redesign/moduly nesmú rozbiť prihlásenie (QR/link, e-mail, hosť),
profily ani sync. V tomto builde sa auth/profile/sync kód nemenil
(overené diffom voči 74bd798); prihlásenie treba po inštalácii overiť
na zariadení (QR/link, e-mail, pokračovať bez účtu).

## Účty (Nastavenia → Účty) — stav

Len oficiálne OAuth/prihlásenie, tokeny bezpečne len v zariadení, nikdy
sync/repo, odpojenie/zmazanie. Existuje: Nuvio účet, Trakt nastavenia,
YouTube Music účet v Music (OpenTune). Ďalšia etapa: jednotná stránka
Nastavenia → Účty so stavom pripojenia pre Spotify (pozor: limity
prehrávania cez Web API/SDK, Premium), YouTube Music, YouTube, Trakt,
Last.fm/ListenBrainz, Subsonic, Webshare/Kra/Hellspy, Nuvio; kde nie je
verejné API/oficiálne prihlásenie tretej strany, úprimne označiť limit.

## Ďalšie účty + Rotten Tomatoes

Účty navyše (Nastavenia → Účty, oficiálne toky, tokeny len v zariadení,
odpojenie/zmazanie): TMDB, IMDb (bez verejného prihlásenia tretej strany
— limit), ČSFD (bez verejného API/prihlásenia — limit, len odkaz),
Trakt, Letterboxd (API len na pozvanie — limit), Simkl, Real-Debrid/
Premiumize (OAuth/API kľúč používateľa), Google Drive. Existuje už:
Trakt/Simkl nastavenia, Real-Debrid/Premiumize v nastaveniach prehrávania,
Google Drive integrácia; jednotná stránka Účty je ďalšia etapa.
Rotten Tomatoes: Tomatometer + audience už v detaile cez MDBList
(legitímne API) popri IMDb/TMDB/Trakt/Letterboxd/Metacritic; na
plagátových kartách pribudol RT odznak (odkaz na RT hľadanie názov+rok,
bez scrapingu a bez % na karte) vedľa ČSFD odznaku.

## Jellyfin + Plex, streaming služby (linking)

- Jellyfin/Plex/Emby/Silo media servery už v kóde existujú
  (data/mediaserver: JellyfinProvider, PlexAccountClient, katalógy,
  prehrávanie, watched sync). Pripojenie vlastného servera (adresa +
  prihlásenie/token len v zariadení), knižnice v kategóriách s reálnymi
  plagátmi, Continue Watching a prehrávanie v prehrávači aplikácie sú
  existujúca funkcia — overiť v novom layoute na zariadení; hudobné
  knižnice podľa možností ďalšia etapa.
- Streaming služby (Netflix/Disney+/Max/Prime/Apple TV+/SkyShowtime/
  Voyo/Paramount+): katalógy/novinky podľa služby a odznaky dostupnosti
  cez legitímne metadáta (TMDB watch providers), ťuknutie otvorí
  oficiálnu aplikáciu/deep link. Žiadne DRM prehrávanie vnútri, žiadne
  zbieranie prihlasovacích údajov týchto služieb. Ďalšia etapa spolu
  s kategóriami.

## QA brána (pred hotovo)

Overené: CI build (ARM+x86) úspešný pre core commit 552e7fe a release
publikovaný; kódové cesty dotyku (clickable karty/hero/bottom nav/More
sheet/rail), menu navigácia (drawerItems → navigateToDrawerRoute),
Music položka v menu, prihlásenie/hosť kód nedotknutý diffom, reálne
plagáty z metadát, ČSFD/RT odznaky ako odkazy, RT/IMDb/TMDB hodnotenia
v detaile cez MDBList, obrazovka addonov (inštalácia URL/manifest,
zapnutie/vypnutie/poradie), nastavenia dostupné cez Viac/rail/sidebar.
TV D-pad: TV scaffoldy a fokus logika nezmenené (len zariadenia bez
leanback idú do adaptívneho layoutu); OK/Back/menu/riadky/prehrávač
kódové cesty nedotknuté, ČSFD/RT odznaky neberú D-pad fokus.
NIE je overené na reálnom zariadení: OnePlus 12 dotyk/layout, TV
ovládač, Music/YouTube TV layout (YouTube modul ešte nie je), účty
stránka (ešte nie je), kategórie (ďalšia etapa), prihlásenie QR/e-mail/
hosť po inštalácii, PiP, trailer prehrávanie. Unit testy/lint v CI
workflow nie sú — len assemble build; APK inšpekcia = release assety
z workflow (universal/arm64/armeabi/x86_64/x86 + SHA256SUMS).

## Ikony, splash, služby (korekcie)

- Všetky ikony Jarvis: launcher (všetky flavor/tematické varianty),
  TV banner, wordmark/logo, notifikačné ikony prehrávača/sťahovania/
  nahrávania (predtým Nuvio/systémové) nahradené Jarvis krúžkom
  (tmavomodrá/cyan/zlatá). Splash používa Nuvio Jarvis wordmark.
  Media session artwork je reálny poster titulu.
- Streaming služby: výber v nastaveniach/menu, zobrazujú sa len vybrané
  (vrátane Voyo výslovne v službách/katalógoch), otvorenie oficiálnej
  aplikácie z titulu a návrat Back do Nuvio Jarvis — ďalšia etapa spolu
  s kategóriami (v tomto builde nie je).
