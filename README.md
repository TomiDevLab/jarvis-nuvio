# Katalógy podľa krajiny (Stremio/Nuvio addon)

Statický addon podľa popularity v krajine (zdroj JustWatch popularTitles).
**Nie je to Netflix ani jeho rebríček.**

SK a CH majú všetky katalógy: **Čo pozerať dnes večer** a varianty podľa
nálady, spoločnosti a času (oddych a smiech, napätie, romantika vo dvojici,
s rodinou a deťmi, krátke do 100 minút, dlhý film), trendy, nové vydania,
Top 10 filmov/seriálov, žánre, detské, anime, vianočné a ďalšie.
Ostatné krajiny (CZ, DE, AT, PL, HU, GB, US) majú Top 10.
Každá krajina má vlastný manifest v `top10/<KÓD>/manifest.json`.

„Pretože si pozeral…“ v tomto addone nie je a nemôže byť: história pozerania
zostáva len v zariadení v aplikácii Nuvio Jarvis, žiadne osobné dáta
neodchádzajú na server. CZ/SK dabing/titulky zdroj neposkytuje; v aplikácii
sa stream pri prehrávaní vyberie sám CZ/SK v najlepšej kvalite.

Obnova dát: `python3 generate.py` (bez účtu a kľúča), denne cez GitHub Actions.
