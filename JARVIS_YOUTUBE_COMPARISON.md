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
