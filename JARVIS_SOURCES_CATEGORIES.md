# Zdroje a kategórie (ďalšia etapa po oprave mobilného ovládania)

Stav: **kategórie + streaming riadky implementované na vetve
`feat/categories`** (z už načítaných katalógov/metadát, bez scrapingu);
zdroje nižšie (Webshare/Kra/Torrent/Hellspy) naďalej neimplementované.
Neoverené na zariadení ani CI buildom v tejto etape — overiť mobil
(dotyk), TV (D-pad/OK/Back) a otvorenie oficiálnych aplikácií.

## Zdroje (schválené používateľom)

Používateľ sa prihlasuje vlastnými účtami; prihlasovacie údaje len bezpečne
v zariadení (Keystore/EncryptedSharedPreferences), nikdy sync ani repo.
Žiadny bundlovaný obsah ani účty. Rešpektovať podmienky a rate limity;
kde nie je použiteľné API, len search/link integrácia + úprimný report.

- [x] Webshare.cz — IMPLEMENTOVANÉ (feat/sources-accounts): prihlásenie vlastným
  účtom cez Webshare API (salt → sha1(md5crypt(heslo, salt)) → token `wst`),
  údaje aj token len šifrovane v zariadení (Android Keystore AES-GCM,
  `SecureAccountStore`; bez deprecated security-crypto), hľadanie
  `/api/search/` (video, sort rating, cache 10 min, serializované volania
  min. 800 ms, timeouty), výsledky medzi zdrojmi streamov s kvalitou a
  CZ/SK dabingom/titulkov z názvu súboru, priamy odkaz (`file_link`,
  video_stream) len pre najlepších 6, ostatné otvárajú stránku súboru.
  Bez VIP môže služba prehrávanie obmedziť. Neoverené na zariadení ani
  s reálnym účtom — overiť prihlásenie, hľadanie a prehrávanie.
- [~] Kra.sk — ČIASTOČNE: použiteľné verejné API sa nenašlo. Vlastné údaje
  šifrovane v zariadení, medzi zdrojmi streamov odkaz na predvyplnené
  hľadanie na webe (cesta best-effort, neoverená), úprimná poznámka v UI.
  Priame prehrávanie v aplikácii nie je možné.
- [~] Torrent.sk — ČIASTOČNE: ako Kra.sk (bez verejného API, search/link).
- [~] Hellspy — ČIASTOČNE: ako Kra.sk; Hellspy je dnes vyhľadávač odkazov
  bez použiteľného verejného API (search/link, poznámka v UI).
- [~] SKTorrent (sktorrent.eu) — ČIASTOČNE (feat/sources2): ako Kra.sk,
  vlastné údaje šifrovane v zariadení + odkaz na predvyplnené hľadanie
  (`/torrent/browse.php?search=…`, cesta best-effort, neoverená na
  prihlásenom účte). Bez verejného API, priame prehrávanie nie je možné.
- [~] Nokturno (nokturno.stream) — ČIASTOČNE (feat/sources2): prehrávač/
  vyhľadávač nad vlastným úložiskom pre Kodi (repo
  https://nokturno.stream/repo/), Home Assistant a Stremio/Nuvio.
  Stremio časť je aplikácia, ktorú si používateľ pustí u seba
  (PC/NAS/Android TV box); verejný manifest neexistuje. V Nastavenia →
  Účty → Nokturno vloží manifest odkaz svojej aplikácie (šifrovane len
  v zariadení), nainštaluje sa ako bežný addon; prihlásenia do úložísk
  zostávajú vnútri Nokturna. Neoverené s bežiacou Nokturno aplikáciou.
- [~] Luna: Absolute Cinema (Webshare priečinok KyN6eDiLNF) — ČIASTOČNE
  (feat/sources2): priečinok overený cez verejné Webshare API
  (`POST /api/folder/`, bez prihlásenia) — „Luna - Absolute Cinema
  1.10.1“, 5 súborov: Linux amd64/arm64 a macOS amd64/arm64 ZIP
  (heslo v názve súboru) + `luna-1_10_1.apk` (54,5 MB). Inšpekcia APK
  bez spustenia: samostatný Stremio addon server nad Webshare.cz
  (Go server + Android obal `com.luna.absolutecinema`, manifest
  `luna.absolutecinema.addon`, hlavný/Search/Metadata manifest,
  admin/konfigurácia, master key, TMDB, Usenet NZB import), nie
  Kodi/Stremio súbor na nainštalovanie dovnútra Nuvio Jarvis.
  Integrácia: prehliadanie/hľadanie priečinka v Nastavenia → Účty →
  Luna (len názvy/veľkosti, cache + rate limit, súbor sa otvára na
  Webshare.cz, nič sa nesťahuje ani nespúšťa), manifest odkaz
  vlastnej Luny šifrovane v zariadení + inštalácia ako addon,
  video súbory z priečinka zhodné s titulom by sa ponúkli medzi
  streamami (teraz tam žiadne videá nie sú). Linux ZIP sa bez účtu
  stiahnuť nepodarilo (Webshare vrátil HTML stránku), desktop balíky
  preto neboli inšpektované zvnútra.

Zdroje sa zapínajú pripojením v Nastavenia → Účty; nepripojený zdroj
negeneruje žiadnu sieťovú prevádzku ani riadky v zozname streamov.
Žiadny bundlovaný obsah ani účty.

Každý titul zobrazuje zdroj, kvalitu a dabing/titulky. Automatický výber
streamu s failoverom na ďalší zdroj, ak prehrávanie nezačne (existujúce
pravidlo stream failoveru v aplikácii).

## Kategórie na Home (presne tieto, žiadne iné) — IMPLEMENTOVANÉ (feat/categories)

`JarvisHomeRows.build` skladá riadky len z už načítaných katalógov/metadát
(addony/TMDB/Trakt riadky) + histórie pozerania, v tomto poradí; pôvodné
katalógové riadky addonov nasledujú za nimi. Riadok bez signálu v
metadátach sa skryje (nič sa nevymýšľa). Reálne plagáty, ČSFD/RT odznaky
na kartách (Classic/Grid) a D-pad/dotyk cez existujúcu infraštruktúru
riadkov (Modern/Classic/Grid); syntetické riadky nemajú See All ani
príponu typu/addonu v nadpise. Predchádzajúci riadok „Odporúčané pre
teba" bol odstránený (nie je v tomto zozname).

1. Pokračovať v pozeraní — existujúci Continue Watching riadok (SK nadpis
   zmenený na presné „Pokračovať v pozeraní")
2. Čo pozerám — seriály z Continue Watching/Next Up (min. 1)
3. Najnovšie filmy — filmy vydané za posledných 18 mesiacov (resp. rok
   ≥ minulý), zoradené od najnovších; min. 3, inak skryté
4. Najnovšie seriály a nové diely — odvysielané Next Up diely prvé, potom
   najnovšie seriály ako pri filmoch
5. CZ/SK dabing (spolu) — len explicitný signál v názve katalógu/addonu
   alebo popise titulu (CZ/SK/český/slovenský + dabing/dubbed)
6. CZ/SK titulky (spolu) — rovnako explicitný signál (titulky/subtitles)
7. 4K/HDR — len explicitný signál 4K/2160p/UHD/HDR/Dolby Vision
8. Pretože si pozeral… — spoločné žánre s naposledy pozeraným titulom
9. Čoskoro — budúci dátum/rok vydania v metadátach
10. ČSFD top — bez scrapingu/API: len tituly z načítaného katalógu, ktorý
    sám je ČSFD katalóg (napr. od addonu); bez neho riadok skrytý
11. Detské a rodinné (preferencia CZ/SK dabingu) — žánre Family/Kids/
    Children alebo detské vekové hodnotenie, CZ/SK dabované prvé
12. Rozprávky (klasické CZ/SK rozprávky s dabingom, zvlášť od Detské a
    rodinné) — Animation + CZ/SK pôvod/jazyk/dabing/pohádka/rozprávka;
    ak takých nie je dosť, fallback Animation+Family, CZ/SK prvé
13. Vianočné (vianočné filmy/rozprávky) — christmas/vianočné/vánoční/
    Santa/Grinch/advent/Mikuláš v názve/žánroch/popise

Obmedzenie: dabing/titulky/4K/ČSFD/streaming riadky závisia od toho, či
načítané katalógy daný signál vôbec nesú (názov katalógu/addonu, popis,
linky). TMDB watch-provider dopyty sa v tejto etape nerobia.

Poznámky k realizácii:

- ČSFD top: ČSFD nemá voľné verejné API; bez scrapingu riadok vzniká len
  z ČSFD katalógu načítaného cez addon (vyššie). V detaile titulu je
  tlačidlo ČSFD otvárajúce hľadanie názov+rok.
- Kategórie sú namapované na existujúci systém riadkov (HomeRow.Catalog),
  Home sa neduplikuje. Unit testy buildera:
  `JarvisHomeRowsTest` (poradie, signály, skrývanie bez signálu,
  nevybrané služby, marker). Lokálne bez JDK nebežali — spustiť v CI
  (`testFullDebugUnitTest`) a otestovať na mobile aj TV.

## Riadky streaming služieb — IMPLEMENTOVANÉ (feat/categories)

- [x] Netflix
- [x] Disney+
- [x] Max (HBO)
- [x] Prime Video
- [x] Apple TV+
- [x] SkyShowtime
- [x] Voyo
- [x] Paramount+

Každá služba má riadok len vtedy, keď je vybraná v nastaveniach
(Nastavenia → Layout/Home → Streaming služby; predvolene všetky zapnuté,
zobrazujú sa len vybrané) a načítaný katalóg/metadáta službu skutočne
signalizujú (názov katalógu/addonu alebo linky titulu, celé slová —
„Maximum" sa neráta ako Max). Tituly zoradené od najnovších, karta má
availability badge s názvom služby (len nominatívny názov, žiadne logá;
badge neberie D-pad fokus). Ťuknutie/OK otvorí titul v oficiálnej
aplikácii (search/deep link cielený na nainštalovaný balíček, potom
oficiálna URL, potom aplikácia; balíčky v `<queries>` v manifeste),
Back sa vracia do Nuvio Jarvis; keď sa nič externé otvoriť nedá, otvorí
sa detail titulu (detail je dostupný aj dlhým podržaním). Žiadne DRM
prehrávanie vnútri, žiadne prihlasovacie údaje služieb.
Neoverené na zariadení: presné balíčky/deep linky SkyShowtime a Voyo
a správanie TV verzií aplikácií treba potvrdiť na mobile/TV.
Dostupnosť CZ/SK dabingu/titulkov priamo na streaming kartách zatiaľ
nie je (chýba legitímny zdroj týchto údajov bez scrapingu).

## Top 10 krajiny + Netflix riadky — IMPLEMENTOVANÉ (feat/top10)

Zlúčené s 13 kategóriami vyššie bez duplicitných riadkov (každý kľúč
riadku existuje raz v `JarvisHomeRows.DEFAULT_ROW_ORDER`; tituly sa môžu
opakovať naprieč riadkami ako na Netflixe, vnútri riadku sú unikátne).
Predvolené poradie: Čo pozerám, Trendy teraz, Top 10 filmy, Top 10
seriály, Nové vydania, Pretože si pozeral…, Najnovšie filmy, Najnovšie
seriály a nové diely, CZ/SK dabing, CZ/SK titulky, 4K/HDR, Akčné,
Komédie, Drámy, Horory, Romantické, Dokumenty, Ocenené, Kritikmi
oceňované, ČSFD top, Detské a rodinné, Rozprávky, Anime, Medzinárodné,
Krátke na jeden večer, Čoskoro, Vianočné, streaming riadky.
Používateľ môže každý riadok v Nastaveniach (Layout/Home) posúvať
hore/dole a skrývať/zobrazovať; poradie aj skrytie sa ukladá a po
návrate na Home sa prejaví. Riadok bez dát sa skryje sám.

Zdroj dát — úprimne: Top 10 NIE je rebríček Netflixu (Netflix také API
iným aplikáciám nedáva a nescrapujeme ho). Ak má build TMDB kľúč
(`TMDB_API_KEY` z local.properties/CI), `JarvisTmdbRows` ťahá: trending
týždňa, now_playing/on_the_air pre krajinu, discover podľa popularity s
`watch_region` = krajina a flatrate/free/ads pre Top 10 (pri tenkých
dátach regiónu plain TMDB popularity), žánre/acclaimed (vote floor)/
anime (Animation + ja)/medzinárodné (ne-sk/cs/en originál)/krátke
(`with_runtime` 40–100 min). Cache v pamäti 6 h (krajina+jazyk), chyba
sa neskúša znova 30 min, Home sa nikdy nečaká na sieť (katalógový
fallback hneď, TMDB riadky po dobehnutí). Bez kľúča alebo pri chybe:
signály z načítaných katalógov (počet riadkov, v ktorých sa titul
objaví + pozícia, žánre sk/cs/de/en, runtime, hodnotenie, dátum,
explicitné award/ČSFD/streaming zmienky). Ocenené má len katalógový
signál (TMDB awards dáta nemá). ČSFD odznak je len odkaz na hľadanie
(žiadne vymyslené %); RT % len z reálnych MDBList dát, inak len „RT“.

Krajina: ručný výber v nastaveniach, inak automaticky SIM → mobilná
sieť → locale región → časové pásmo. Žiadna presná poloha, žiadne
oprávnenie, žiadny IP lookup. Top 10 karty majú veľké číslo 1–10
(glass Jarvis overlay) a reálne plagáty vo všetkých layoutoch
(Modern/Classic/Grid); odznaky neberú D-pad fokus, karty sú dotyk/OK.
Názvy riadkov sk/cs/de/en. Neoverené na zariadení ani CI buildom
(lokálne bez JDK) — overiť mobil (dotyk), TV (D-pad), krajinu CH/SK,
poradie/skrývanie a či CI build nesie TMDB kľúč.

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

feat/sources2: normalizácia vkladaného manifest odkazu zjednotená
(`JarvisAddonUrl`, unit testy) — `stremio://`, plný `…/manifest.json`
aj s konfiguračným segmentom, bez schémy, s query/fragmentom z
konfiguračnej stránky, aj LAN/self-hosted `http://192.168.…` pre
Nokturno/Lunu. Pod poľom inštalácie je katalóg „Známe addony“
(Cinemeta, OpenSubtitles v3, WatchHub, Torrentio a CZ Dabing &
Streamovací služby — verejný manifest overený 14. 12. 2026, katalógy
CZ Dabing + ČSFD, služby ako Prima+/Oneplay sa pridávajú vlastným
odkazom s TMDB kľúčom — s manifestom na jedno ťuknutie;
AIOStreams/Comet/MediaFusion/Filmas/Filmas Lists/Webshare.cz/
Subtitle Sync/SubDL/Nokturno/Luna bez verejného manifestu — otvorí sa
oficiálna konfiguračná stránka a používateľ vloží vlastný manifest;
pri každom je popis, či treba prihlásenie/vlastný účet a poznámka).
Nainštalované sú označené. Nič sa neinštaluje samo, žiadne
účty/obsah sa nepribaľujú.
Neoverené na zariadení ani CI buildom (lokálne bez JDK).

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
Implementované natívne (vetva feat/youtube-module): „YouTube" priamo v
hlavnom menu ako Music, otvára sa vnútri aplikácie, viditeľné tlačidlo
Domov späť na hlavnú domovskú obrazovku (aj v Music), Back sa vracia.
Funkcie: hľadanie, domovský feed, lokálne odbery (RSS kanálov), lokálna
história, lokálne playlisty, detail videa + prehrávanie cez existujúci
InAppYouTubeExtractor a Media3 (priame streamy, bez vložených reklám
prehrávača; sponzorované časti vo videu rieši SponsorBlock preskakovanie),
bez účtu. Žiadny kód OpenTubeX (AGPL) sa nekopíroval — len inšpirácia
funkciami, vlastná implementácia. Limity: bez prihlásenia nie je
personalizovaný feed ani odbery z účtu; InnerTube endpointy sa môžu
meniť (chyba sa ukáže s možnosťou skúsiť znova); background/PiP a
sťahovanie zatiaľ nie sú.

## Prihlásenie Nuvio (regresia)

Redesign/moduly nesmú rozbiť prihlásenie (QR/link, e-mail, hosť),
profily ani sync. V tomto builde sa auth/profile/sync kód nemenil
(overené diffom voči 74bd798); prihlásenie treba po inštalácii overiť
na zariadení (QR/link, e-mail, pokračovať bez účtu).

## Účty (Nastavenia → Účty) — stav

IMPLEMENTOVANÉ (feat/sources-accounts): jednotná stránka Nastavenia → Účty
(sekcie Zdroje streamov + Účty a služby) so stavom Pripojené/Nepripojené/
Len odkaz, pripojením aj odpojením/zmazaním pre: Spotify, YouTube Music,
YouTube, TMDB, IMDb, ČSFD, Letterboxd, Simkl, Real-Debrid, Premiumize,
Google Drive, Trakt, Last.fm, Jellyfin, Plex, Nuvio + Webshare.cz/Kra.sk/
Torrent.sk/Hellspy. Tokeny/údaje len šifrovane v zariadení (Keystore
AES-GCM), nikdy sync/repo. Existujúce toky sa neduplikujú: Trakt device
flow, Simkl PIN, Real-Debrid/Premiumize API kľúče v Debrid nastaveniach,
Jellyfin/Plex servery (vrátane Plex kódu), Nuvio účet. Kde oficiálne
OAuth vyžaduje registrovanú aplikáciu/client secret (Spotify, YouTube/
YouTube Music, Google Drive) alebo API nie je verejné (Letterboxd len na
pozvanie, Last.fm vlastný API účet), je zadanie vlastného tokenu/kľúča +
odkaz a úprimná poznámka; IMDb a ČSFD nemajú verejné prihlásenie/API —
len odkaz, nič sa neukladá. Uložené tokeny Spotify/YouTube/Drive/TMDB/
Letterboxd/Last.fm zatiaľ nie sú napojené na ďalšie funkcie (len bezpečné
uloženie + stav) — napojenie je ďalšia etapa podľa konkrétnej funkcie.
Neoverené na zariadení ani CI buildom v tejto etape.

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
ovládač, Music/YouTube TV layout, účty
stránka (ešte nie je), kategórie/streaming riadky (feat/categories,
na zariadení neoverené), prihlásenie QR/e-mail/
hosť po inštalácii, PiP, trailer prehrávanie. Unit testy/lint v CI
workflow nie sú — len assemble build; APK inšpekcia = release assety
z workflow (universal/arm64/armeabi/x86_64/x86 + SHA256SUMS).

## Ikony, splash, služby (korekcie)

- Všetky ikony Jarvis: launcher (všetky flavor/tematické varianty),
  TV banner, wordmark/logo, notifikačné ikony prehrávača/sťahovania/
  nahrávania (predtým Nuvio/systémové) nahradené Jarvis krúžkom
  (tmavomodrá/cyan/zlatá). Splash používa Nuvio Jarvis wordmark.
  Media session artwork je reálny poster titulu.
- Streaming služby: výber v nastaveniach, zobrazujú sa len vybrané
  (vrátane Voyo), otvorenie oficiálnej aplikácie z titulu a návrat Back
  do Nuvio Jarvis — implementované na vetve `feat/categories` spolu s
  kategóriami (detail vyššie); na zariadení ešte neoverené.
