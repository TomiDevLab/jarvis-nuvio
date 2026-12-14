package com.nuvio.tv.jarvis.addons

/**
 * Catalog of well-known Stremio/Nuvio addons the user can enable, plus the
 * manifest-URL normalization shared by every install path.
 *
 * Honest-limit rule (same as AccountServices): [manifestUrl] is only set
 * when a public, account-free manifest really exists. Addons that are
 * configured per user (debrid keys, a config password, a self-hosted
 * server) have no public manifest to bundle — the catalog opens their
 * official configure page and the user pastes their own manifest URL,
 * which may embed credentials and is therefore stored encrypted on the
 * device only (SecureAccountStore) or as the installed addon itself.
 * No bundled accounts, keys or content, ever. Enabling an addon is always
 * an explicit user action; nothing here auto-installs.
 */
data class KnownAddon(
    val id: String,
    val name: String,
    val descriptionSk: String,
    /** Public manifest URL, or null when the manifest is personal/self-hosted. */
    val manifestUrl: String?,
    /** Official configure/download page, opened in the browser. */
    val configureUrl: String,
    /** True when using it needs the user's own account/key/config. */
    val loginNeeded: Boolean,
    val loginNoteSk: String
)

object KnownAddons {
    val all: List<KnownAddon> = listOf(
        KnownAddon(
            id = "cinemeta",
            name = "Cinemeta",
            descriptionSk = "Oficiálny Stremio katalóg a metadáta filmov a seriálov.",
            manifestUrl = "https://v3-cinemeta.strem.io/manifest.json",
            configureUrl = "https://www.stremio.com/",
            loginNeeded = false,
            loginNoteSk = "Bez prihlásenia."
        ),
        KnownAddon(
            id = "opensubtitles_v3",
            name = "OpenSubtitles v3",
            descriptionSk = "Oficiálny Stremio addon na titulky k filmom a seriálom.",
            manifestUrl = "https://opensubtitles-v3.strem.io/manifest.json",
            configureUrl = "https://www.opensubtitles.org/",
            loginNeeded = false,
            loginNoteSk = "Bez prihlásenia; dostupnosť titulkov závisí od služby."
        ),
        KnownAddon(
            id = "watchhub",
            name = "WatchHub",
            descriptionSk = "Oficiálny Stremio addon: kde sa titul legálne prehráva.",
            manifestUrl = "https://watchhub.strem.io/manifest.json",
            configureUrl = "https://www.stremio.com/",
            loginNeeded = false,
            loginNoteSk = "Bez prihlásenia."
        ),
        KnownAddon(
            id = "torrentio",
            name = "Torrentio",
            descriptionSk = "Komunitný stream addon. Verejný manifest funguje aj bez " +
                "konfigurácie; vlastný debrid účet sa nastavuje na jeho stránke.",
            manifestUrl = "https://torrentio.strem.fun/manifest.json",
            configureUrl = "https://torrentio.strem.fun/configure",
            loginNeeded = true,
            loginNoteSk = "Voliteľné: vlastný debrid účet (Real-Debrid a pod.) cez " +
                "konfiguračnú stránku; osobný manifest potom vlož ručne. " +
                "Za obsah, ktorý prehrávaš, zodpovedáš ty."
        ),
        KnownAddon(
            id = "aiostreams",
            name = "AIOStreams",
            descriptionSk = "Agregátor stream addonov do jedného zoznamu s filtrami " +
                "a formátovaním. Manifest je osobný (UUID + heslo konfigurácie).",
            manifestUrl = null,
            configureUrl = "https://aiostreams.elfhosted.com/stremio/configure",
            loginNeeded = true,
            loginNoteSk = "Treba vlastnú konfiguráciu a spravidla vlastný debrid/" +
                "Usenet účet. Verejná inštancia je rate-limitovaná. Po nastavení " +
                "skopíruj svoj manifest odkaz a vlož ho vyššie."
        ),
        KnownAddon(
            id = "comet",
            name = "Comet",
            descriptionSk = "Ľahký komunitný stream addon; manifest je osobný " +
                "po konfigurácii na verejnej inštancii.",
            manifestUrl = null,
            configureUrl = "https://comet.elfhosted.com/",
            loginNeeded = true,
            loginNoteSk = "Treba vlastnú konfiguráciu a spravidla vlastný debrid účet. " +
                "Po nastavení skopíruj svoj manifest odkaz a vlož ho vyššie."
        ),
        KnownAddon(
            id = "mediafusion",
            name = "MediaFusion",
            descriptionSk = "Komunitný stream addon so silnou konfiguráciou a " +
                "regionálnym obsahom; manifest je osobný po konfigurácii.",
            manifestUrl = null,
            configureUrl = "https://mediafusion.elfhosted.com/",
            loginNeeded = true,
            loginNoteSk = "Treba vlastnú konfiguráciu a spravidla vlastný debrid účet. " +
                "Po nastavení skopíruj svoj manifest odkaz a vlož ho vyššie."
        ),
        KnownAddon(
            id = "jarvis_katalogy_sk",
            name = "Katalógy Slovensko (Jarvis)",
            descriptionSk = "Naše katalógy podľa popularity na Slovensku: Čo pozerať " +
                "dnes večer (oddych, napätie, romantika vo dvojici, s rodinou, " +
                "krátke do 100 minút, dlhý film), Top 10 filmov a seriálov, trendy, " +
                "nové vydania, žánre, detské, anime a vianočné. Aktualizuje sa " +
                "každý deň. Pre Švajčiarsko zmeň v odkaze SK na CH.",
            manifestUrl = "https://cdn.jsdelivr.net/gh/TomiDevLab/jarvis-nuvio@addons/top10/SK/manifest.json",
            configureUrl = "https://github.com/TomiDevLab/jarvis-nuvio/tree/addons",
            loginNeeded = false,
            loginNoteSk = "Bez prihlásenia a bez účtu. Nie je to rebríček Netflixu; " +
                "zdroj je popularita JustWatch pre krajinu."
        ),
        KnownAddon(
            id = "cz_dabing_katalog",
            name = "CZ Dabing & Streamovací služby",
            descriptionSk = "České katalógy a metadáta pre Stremio/Nuvio: Filmy/Seriály " +
                "CZ Dabing, ČSFD katalógy (najnavštevovanejšie, Startuje na VOD, " +
                "TOP 10 VOD), populárne/trendy a IMDb katalógy. Na jeho stránke si " +
                "do manifestu pridáš aj katalógy streamovacích služieb (Netflix, " +
                "Disney+, Max, Prime Video, Apple TV+, Prima+, Oneplay, SkyShowtime, " +
                "Canal+ a ďalšie) a voliteľné RPDB plagáty s hodnotením.",
            // Verified 2026-12-14: bare manifest is public (200, catalog+meta,
            // configurationRequired=false) with the CZ Dabing/ČSFD catalogs above.
            manifestUrl = "https://katalog.streamstr.stream/manifest.json",
            configureUrl = "https://katalog.streamstr.stream/",
            loginNeeded = true,
            loginNoteSk = "Verejný manifest funguje bez účtu. Vlastný odkaz s vybranými " +
                "službami/katalógmi si vygeneruješ na jeho stránke; na nový odkaz " +
                "treba vlastný bezplatný TMDB kľúč (RPDB voliteľne) a odkaz ho " +
                "obsahuje, preto ho nezdieľaj. Vygenerovaný manifest vlož vyššie."
        ),
        KnownAddon(
            id = "filmas",
            name = "Filmas (CZ/SK metadáta)",
            descriptionSk = "Názvy, popisy, plagáty a názvy epizód v češtine alebo " +
                "slovenčine (dáta z TMDB) pre tituly, ktoré otvoríš. Zvuk ani " +
                "titulky nemení; manifest je osobný po nastavení na jeho stránke.",
            manifestUrl = null,
            configureUrl = "https://filmasaddon.com/filmas-cz/",
            loginNeeded = true,
            loginNoteSk = "Treba vlastný bezplatný TMDB API kľúč; je súčasťou " +
                "osobného inštalačného odkazu, preto ho nezdieľaj. Po nastavení " +
                "skopíruj svoj manifest odkaz a vlož ho vyššie."
        ),
        KnownAddon(
            id = "filmas_lists",
            name = "Filmas Lists (CZ/SK katalógy)",
            descriptionSk = "Riadky na domovskú obrazovku v češtine/slovenčine: " +
                "populárne, novinky, Netflix, Prime Video, Disney+, žánre a " +
                "ďalšie zoznamy. Manifest je osobný po nastavení na jeho stránke.",
            manifestUrl = null,
            configureUrl = "https://filmasaddon.com/filmas-cz/lists/",
            loginNeeded = true,
            loginNoteSk = "Treba vlastný bezplatný TMDB API kľúč; je súčasťou " +
                "osobného inštalačného odkazu, preto ho nezdieľaj. Po nastavení " +
                "skopíruj svoj manifest odkaz a vlož ho vyššie."
        ),
        KnownAddon(
            id = "webshare_cz",
            name = "Webshare.cz",
            descriptionSk = "Komunitný addon (coffei): vyhľadávanie a prehrávanie " +
                "súborov z Webshare.cz u filmov a seriálov, vrátane katalógu " +
                "nájdených súborov. Manifest vyžaduje konfiguráciu, preto sa " +
                "nastavuje na jeho stránke; záložný server je " +
                "webshare-stremio-addon-fly.fly.dev.",
            // Verified 2026-12-14: manifest 200 (stream+catalog+meta) but
            // configurationRequired=true with login/password config, so no
            // public manifest is bundled.
            manifestUrl = null,
            configureUrl = "https://20317bf4c6c6-webshare-stremio-addon.baby-beamup.club/configure",
            loginNeeded = true,
            loginNoteSk = "Treba vlastný Webshare.cz účet (spravidla Premium); " +
                "prihlasovacie údaje zadávaš len na konfiguračnej stránke addonu " +
                "a osobný manifest potom vlož vyššie, nezdieľaj ho. Za obsah, " +
                "ktorý prehrávaš, zodpovedáš ty."
        ),
        KnownAddon(
            id = "subtitle_sync",
            name = "Subtitle Sync (CZ/SK titulky)",
            descriptionSk = "Titulky v češtine/slovenčine (a ďalších jazykoch) " +
                "načasované na presný súbor, ktorý prehrávaš; keď titulky " +
                "neexistujú, vie ich preložiť AI tvojím vlastným kľúčom. Len " +
                "titulky, žiadne video. Manifest je osobný po nastavení.",
            // Verified 2026-12-14: bare manifest 200 (subtitles) but
            // configurationRequired=true; the bare copy is not set up.
            manifestUrl = null,
            configureUrl = "https://subtitlesync.stream/",
            loginNeeded = true,
            loginNoteSk = "Treba vlastný bezplatný OpenSubtitles účet a API kľúč; " +
                "voliteľne vlastné kľúče SubDL/SubSource a Gemini/DeepL na AI " +
                "preklad. Po nastavení skopíruj svoj manifest odkaz a vlož ho vyššie."
        ),
        KnownAddon(
            id = "subdl",
            name = "SubDL titulky (CZ/SK)",
            descriptionSk = "Oficiálny SubDL addon na titulky k filmom, seriálom " +
                "a anime; jazyky vrátane češtiny a slovenčiny si vyberieš pri " +
                "nastavení. Manifest je osobný po konfigurácii.",
            manifestUrl = null,
            configureUrl = "https://stremio.subdl.com/configure",
            loginNeeded = true,
            loginNoteSk = "Treba vlastný SubDL účet a API kľúč (bezplatný plán " +
                "stačí); zadávaš ho len na konfiguračnej stránke a osobný " +
                "manifest potom vlož vyššie, nezdieľaj ho."
        ),
        KnownAddon(
            id = "ratings",
            name = "Ratings",
            descriptionSk = "Hodnotenia nad streamami: Rotten Tomatoes, Popcornmeter, " +
                "IMDb, Metacritic, Trakt, TMDB, Letterboxd a ďalšie (zdroj MDBList).",
            manifestUrl = null,
            configureUrl = "https://72059fbbd1e5-stremio-addon-ratings.baby-beamup.club",
            loginNeeded = true,
            loginNoteSk = "Treba vlastný bezplatný MDBList API kľúč; nastavíš ho na " +
                "konfiguračnej stránke addonu a osobný manifest vložíš vyššie."
        ),
        KnownAddon(
            id = "nokturno",
            name = "Nokturno",
            descriptionSk = "Prehrávač a vyhľadávač nad vlastným úložiskom (voliteľne " +
                "aj úložiskami tretích strán) pre Kodi, Home Assistant a Stremio/Nuvio. " +
                "Stremio časť je aplikácia, ktorú si pustíš u seba (PC/NAS/Android TV box).",
            manifestUrl = null,
            configureUrl = "https://nokturno.stream/",
            loginNeeded = true,
            loginNoteSk = "Prihlásenia do úložísk sa nastavujú vnútri Nokturna, nie tu. " +
                "Po spustení vlastnej Nokturno aplikácie vlož jej manifest odkaz " +
                "(Nastavenia → Účty → Nokturno alebo vyššie). Kodi repozitár: " +
                "https://nokturno.stream/repo/"
        ),
        KnownAddon(
            id = "luna",
            name = "Luna: Absolute Cinema",
            descriptionSk = "Samostatný Stremio addon server nad Webshare.cz " +
                "(hlavný + Search + Metadata manifest), ktorý si pustíš u seba: " +
                "Android aplikácia alebo Linux/macOS balík z Webshare priečinka. " +
                "Nie je to súbor, ktorý by sa dal nainštalovať dovnútra Nuvio Jarvis.",
            manifestUrl = null,
            configureUrl = "https://webshare.cz/#/folder/KyN6eDiLNF/",
            loginNeeded = true,
            loginNoteSk = "Vlastný Webshare účet/master key a prípadne TMDB kľúč sa " +
                "nastavujú vnútri Luny. Po jej spustení vlož jej manifest odkaz " +
                "(Nastavenia → Účty → Luna alebo vyššie). Nič z Luny sa nepribaľuje " +
                "ani nespúšťa v tejto aplikácii."
        )
    )

    fun byId(id: String): KnownAddon? = all.firstOrNull { it.id == id }
}

/**
 * Normalizes a pasted addon install link to the addon base URL the
 * repository fetches `<base>/manifest.json` from.
 *
 * Accepts what users actually paste: `stremio://…` links, full
 * `…/manifest.json` URLs (also with a config path segment, a trailing
 * slash, a query/fragment from a configure page), scheme-less
 * `host/path/manifest.json`, and plain base URLs. Returns null for
 * anything that is not an http(s) URL with a host. Local/self-hosted
 * addons (Nokturno/Luna on the LAN, `http://192.168.…:port/…`) stay
 * allowed — that is how those addons are meant to be installed.
 */
object JarvisAddonUrl {
    fun normalize(input: String): String? {
        var trimmed = input.trim().trim('"', '\'', '<', '>')
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("stremio://", ignoreCase = true)) {
            trimmed = "https://" + trimmed.substring("stremio://".length)
        }
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            if (trimmed.contains("://")) return null
            // Scheme-less paste like "v3-cinemeta.strem.io/manifest.json".
            // Only assume https when it really looks like host/path.
            val host = trimmed.substringBefore('/').substringBefore('?')
            if (!host.contains('.') && !host.contains(':')) return null
            if (host.any { it.isWhitespace() }) return null
            trimmed = "https://$trimmed"
        }
        // Drop query/fragment a configure page may have appended; the
        // manifest path itself is what identifies the addon. Config that
        // belongs to the addon lives in the path, never the query.
        trimmed = trimmed.substringBefore('#').substringBefore('?')
        trimmed = trimmed.trimEnd('/')
        if (trimmed.endsWith("/manifest.json", ignoreCase = true)) {
            trimmed = trimmed.dropLast("/manifest.json".length).trimEnd('/')
        }
        val afterScheme = trimmed.substringAfter("://", "")
        val host = afterScheme.substringBefore('/')
        if (host.isBlank() || host.any { it.isWhitespace() }) return null
        return trimmed
    }

    /** True when [installedBaseUrl] is the addon [manifestOrBaseUrl] points at. */
    fun sameAddon(installedBaseUrl: String, manifestOrBaseUrl: String): Boolean {
        val normalized = normalize(manifestOrBaseUrl) ?: return false
        return installedBaseUrl.trim().trimEnd('/').equals(normalized, ignoreCase = true)
    }
}
