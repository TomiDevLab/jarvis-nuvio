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
