# YouTube klient — porovnanie (2026-12-14)

Súčasný natívny modul: InnerTube priamo, bez reklám, SponsorBlock, lokálne
odbery/história/playlisty, Domov tlačidlo. Slabiny: vlastný parser (krehký
pri zmene InnerTube), obmedzené funkcie oproti zrelým klientom.

| Projekt | Licencia | Android mobil | Android TV | SponsorBlock | Odbery | Pozadie/PiP | Údržba (2026) | Integrácia do Nuvio Jarvis |
|---|---|---|---|---|---|---|---|---|
| OpenTubeX | AGPL-3.0 | áno (8.0+, Capacitor/Electron JS) | nie oficiálne | áno | áno + sync | čiastočne | beta, aktívny | Ťažká: JS/Capacitor, AGPL povinnosti; schválené spracovanie, ale kód sa nekopíroval |
| LibreTube | GPL-3.0 | áno (Kotlin, Material 3) | nie | áno + DeArrow + RYD | áno, Piped sync voliteľný | áno | aktívny, v32.1 (08/2026) | Celá aplikácia; použiť sa dá len extraktor/prístup, nie vložiť UI. GPL-3.0 kompatibilné |
| NewPipe | GPL-3.0 | áno (Java) | nie | nie (zámerne) | lokálne | áno | aktívny, v0.29.3 (11/2026), 41k★ | NewPipeExtractor knižnica už je v Music module (0.26.3) — najľahšia cesta posilniť parser |
| PipePipe | GPL-3.0 | áno (NewPipe fork) | nie | áno + RYD | lokálne | áno/~ | aktívny, v5.6.2 (12/2026) | Ako NewPipe, vlastný extraktor fork |
| Materialious | AGPL-3.0 | áno (TypeScript) | áno, vlastný TV build | áno + DeArrow + RYD | áno + E2E sync | čiastočne | aktívny, 1.19.x (12/2026) | TS/Invidious backend, AGPL; vkladanie ťažké, závislosť na Invidious/backend |
| SmartTube | MIT | nie (TV) | áno, najlepší TV klient | áno + DeArrow + RYD | Google device-code login | áno | aktívny | MIT kompatibilné, ale TV-only UI; mobil nerieši |

## Záver
Žiadny projekt sa nedá rozumne vložiť ako hotový modul do našej Compose
aplikácie — všetky sú celé aplikácie (Java/Kotlin/JS) s vlastným UI.
Reálna cesta vylepšenia bez nového schválenia: posilniť súčasný modul
(NewPipeExtractor už je v projekte cez Music; SponsorBlock už je).
Ak používateľ schváli spracovanie ďalšieho projektu, najlepší kandidát je
LibreTube (GPL-3.0, Kotlin, SponsorBlock/DeArrow/RYD, moderný dizajn) ako
referencia/extraktor, prípadne SmartTube (MIT) pre TV časť. Kód sa bez
schválenia nebalí.

## Integrácia 2026-12-14 (schválené používateľom)
LibreTube (GPL-3.0, mobil) + SmartTube (MIT, TV) feature set je integrovaný
natívne v YouTube module v dizajne/farbách/logu Nuvio Jarvis, nie v ich
pôvodnom dizajne: bez reklám, SponsorBlock, DeArrow titulok, Return YouTube
Dislike, lokálne odbery/história/playlisty, pozadie/PiP na mobile, Domov
tlačidlo, YouTube v hlavnom menu, TV D-pad + mikrofón ovládača cez asistenta.
Atribúcia v Nastavenia → Licencie. Denný upstream sync oboch v
`.github/workflows/upstream-sync.yml` (tracking + issue; konflikt/nezaportovaná
zmena = nič sa nepublikuje). Celé aplikácie sa nevkladajú — ich UI by porušilo
jednotný dizajn a SmartTube je TV-only, LibreTube mobil-only.

## Grayjay sources (vyhodnotené 2026-12-14)
`grayjay-source-youtube` je AGPL-3.0 JavaScript plugin (fork FUTO pluginu
s DeArrow), nie natívny Android modul. Vyžaduje Grayjay JS plugin runtime;
Grayjay core je Source First License 1.1 (nekomerčné obmedzenie, nie FOSS).
AGPL kód v GPL-3.0 aplikácii by celé dielo posunul pod AGPL. Oproti
LibreTube/SmartTube neprináša lepšie TV ovládanie ani SponsorBlock/RYD
navyše a pridáva JS runtime závislosť. Odporúčanie: neintegrovať; ak by
používateľ trval, treba jeho výslovné schválenie spracovania AGPL kódu.
Ostatné grayjay-sources pluginy (MIT/AGPL/rôzne) sú zdroje pre iné služby,
nie YouTube náhrada.
