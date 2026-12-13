package com.nuvio.tv.jarvis.accounts

/**
 * Catalog for Settings → Účty plus the CZ/SK stream sources.
 *
 * Honest-limit rule: a service is only described as connected through an
 * official flow when the app really has one. Where a provider offers no
 * usable third-party OAuth/API for this app (no bundled client secret is
 * shipped), the page offers token/API-key entry stored encrypted on the
 * device and/or a link to the official site, and says so in [limitNoteSk].
 * No bundled accounts or content, ever.
 */
enum class AccountKind {
    /** Own username+password, real login against the service API (Webshare). */
    SOURCE_LOGIN,

    /** Own username+password stored encrypted; no usable public API, search/link only. */
    SOURCE_LINK,

    /** API key / token the user pastes; stored encrypted on device. */
    TOKEN_ENTRY,

    /** No third-party sign-in exists; official link only, nothing stored. */
    LINK_ONLY,

    /** Already implemented elsewhere in the app; this page exposes its state. */
    EXISTING
}

data class AccountField(val key: String, val labelSk: String, val secret: Boolean = true)

data class AccountService(
    val id: String,
    val name: String,
    val kind: AccountKind,
    val connectUrl: String,
    val limitNoteSk: String,
    val fields: List<AccountField> = emptyList()
)

object AccountServices {
    private val userPass = listOf(
        AccountField("username", "Používateľské meno / e-mail", secret = false),
        AccountField("password", "Heslo")
    )
    private val token = listOf(AccountField("token", "Token / API kľúč"))

    /** Stream sources (task: Webshare.cz / Kra.sk / Torrent.sk / Hellspy). */
    val sources: List<AccountService> = listOf(
        AccountService(
            id = "webshare",
            name = "Webshare.cz",
            kind = AccountKind.SOURCE_LOGIN,
            connectUrl = "https://webshare.cz/",
            limitNoteSk = "Prihlásenie vlastným účtom cez Webshare API (token len v zariadení). " +
                "Výsledky hľadania sa pridávajú medzi zdroje streamov s kvalitou a dabingom; " +
                "priamy odkaz sa vyžiada len pre najlepšie súbory a rešpektuje limity služby. " +
                "Bez VIP účtu môže byť prehrávanie obmedzené službou.",
            fields = userPass
        ),
        AccountService(
            id = "kra",
            name = "Kra.sk",
            kind = AccountKind.SOURCE_LINK,
            connectUrl = "https://kra.sk/",
            limitNoteSk = "Kra.sk nemá použiteľné verejné API pre aplikácie tretích strán. " +
                "Údaje sa uložia šifrovane len v zariadení a medzi zdrojmi streamov sa " +
                "zobrazí odkaz na hľadanie na webe (prihlásenie prebehne tam). " +
                "Priame prehrávanie z Kra.sk v aplikácii preto nie je možné.",
            fields = userPass
        ),
        AccountService(
            id = "torrent",
            name = "Torrent.sk",
            kind = AccountKind.SOURCE_LINK,
            connectUrl = "https://www.torrent.sk/",
            limitNoteSk = "Torrent.sk nemá použiteľné verejné API pre aplikácie tretích strán. " +
                "Údaje sa uložia šifrovane len v zariadení a medzi zdrojmi streamov sa " +
                "zobrazí odkaz na hľadanie na webe (prihlásenie prebehne tam). " +
                "Priame prehrávanie z Torrent.sk v aplikácii preto nie je možné.",
            fields = userPass
        ),
        AccountService(
            id = "hellspy",
            name = "Hellspy",
            kind = AccountKind.SOURCE_LINK,
            connectUrl = "https://hellspy.to/",
            limitNoteSk = "Hellspy nemá použiteľné verejné API pre aplikácie tretích strán " +
                "a funguje ako vyhľadávač odkazov. Údaje sa uložia šifrovane len v zariadení " +
                "a medzi zdrojmi streamov sa zobrazí odkaz na hľadanie na webe. " +
                "Priame prehrávanie z Hellspy v aplikácii preto nie je možné.",
            fields = userPass
        )
    )

    /** Settings → Účty, in the order the user asked for. */
    val accounts: List<AccountService> = listOf(
        AccountService(
            id = "spotify",
            name = "Spotify",
            kind = AccountKind.TOKEN_ENTRY,
            connectUrl = "https://www.spotify.com/account/overview/",
            limitNoteSk = "Oficiálne Spotify OAuth vyžaduje registrovanú aplikáciu s client ID " +
                "a redirect URI; žiadny cudzí client secret sa do aplikácie nepribaľuje. " +
                "Môžeš uložiť vlastný token/API údaje šifrovane v zariadení; prehrávanie " +
                "cez Spotify Web API je navyše obmedzené na Premium a podmienky Spotify.",
            fields = token
        ),
        AccountService(
            id = "youtube_music",
            name = "YouTube Music",
            kind = AccountKind.TOKEN_ENTRY,
            connectUrl = "https://music.youtube.com/",
            limitNoteSk = "Účet YouTube Music sa spravuje v sekcii Music (OpenTune). Tu si môžeš " +
                "uložiť vlastný token šifrovane v zariadení; Google nedáva aplikáciám " +
                "tretích strán všeobecné prihlásenie do YouTube Music.",
            fields = token
        ),
        AccountService(
            id = "youtube",
            name = "YouTube",
            kind = AccountKind.TOKEN_ENTRY,
            connectUrl = "https://www.youtube.com/",
            limitNoteSk = "Google OAuth pre YouTube vyžaduje registrovaný Google projekt; " +
                "žiadne cudzie prihlasovacie údaje sa nepribaľujú. Môžeš uložiť vlastný " +
                "token/API kľúč šifrovane v zariadení.",
            fields = token
        ),
        AccountService(
            id = "tmdb",
            name = "TMDB",
            kind = AccountKind.TOKEN_ENTRY,
            connectUrl = "https://www.themoviedb.org/settings/api",
            limitNoteSk = "Vlastný TMDB API kľúč (z themoviedb.org → Settings → API) uložený " +
                "šifrovane v zariadení. Nastavenia TMDB zobrazenia sú v Integráciách → TMDB.",
            fields = token
        ),
        AccountService(
            id = "imdb",
            name = "IMDb",
            kind = AccountKind.LINK_ONLY,
            connectUrl = "https://www.imdb.com/",
            limitNoteSk = "IMDb nemá verejné prihlásenie ani API pre aplikácie tretích strán. " +
                "Hodnotenia IMDb sa zobrazujú cez MDBList; tu je len odkaz na oficiálny web. " +
                "Nič sa neukladá."
        ),
        AccountService(
            id = "csfd",
            name = "ČSFD",
            kind = AccountKind.LINK_ONLY,
            connectUrl = "https://www.csfd.cz/",
            limitNoteSk = "ČSFD nemá verejné API ani prihlásenie pre aplikácie tretích strán " +
                "(bez scrapingu). Odznak ČSFD na kartách a tlačidlo v detaile otvárajú " +
                "hľadanie názov+rok; tu je len odkaz na oficiálny web. Nič sa neukladá."
        ),
        AccountService(
            id = "letterboxd",
            name = "Letterboxd",
            kind = AccountKind.TOKEN_ENTRY,
            connectUrl = "https://letterboxd.com/settings/",
            limitNoteSk = "Letterboxd API je len na pozvanie, všeobecné OAuth pre tretie strany " +
                "nie je dostupné. Môžeš uložiť vlastný token šifrovane v zariadení; " +
                "hodnotenia Letterboxd sa zobrazujú cez MDBList.",
            fields = token
        ),
        AccountService(
            id = "simkl",
            name = "Simkl",
            kind = AccountKind.EXISTING,
            connectUrl = "https://simkl.com/",
            limitNoteSk = "Existujúce oficiálne PIN prihlásenie Simkl; token zostáva v zariadení. " +
                "Podrobné nastavenia sú v Sledovaní obsahu."
        ),
        AccountService(
            id = "realdebrid",
            name = "Real-Debrid",
            kind = AccountKind.EXISTING,
            connectUrl = "https://real-debrid.com/apitoken",
            limitNoteSk = "Existujúce pripojenie cez vlastný API token (real-debrid.com/apitoken); " +
                "podrobné nastavenia sú v Integráciách → Debrid."
        ),
        AccountService(
            id = "premiumize",
            name = "Premiumize",
            kind = AccountKind.EXISTING,
            connectUrl = "https://www.premiumize.me/account",
            limitNoteSk = "Existujúce pripojenie cez vlastný API kľúč; podrobné nastavenia " +
                "sú v Integráciách → Debrid."
        ),
        AccountService(
            id = "google_drive",
            name = "Google Drive",
            kind = AccountKind.TOKEN_ENTRY,
            connectUrl = "https://drive.google.com/",
            limitNoteSk = "Google OAuth vyžaduje registrovaný Google projekt; žiadne cudzie " +
                "údaje sa nepribaľujú. Môžeš uložiť vlastný token šifrovane v zariadení. " +
                "Existujúca Drive synchronizácia Live TV sa nastavuje v Live TV nastaveniach.",
            fields = token
        ),
        AccountService(
            id = "trakt",
            name = "Trakt",
            kind = AccountKind.EXISTING,
            connectUrl = "https://trakt.tv/",
            limitNoteSk = "Existujúce oficiálne device prihlásenie Trakt; token zostáva v zariadení. " +
                "Podrobné nastavenia sú v Sledovaní obsahu."
        ),
        AccountService(
            id = "lastfm",
            name = "Last.fm",
            kind = AccountKind.TOKEN_ENTRY,
            connectUrl = "https://www.last.fm/api/account/create",
            limitNoteSk = "Last.fm API vyžaduje vlastný API účet (api key + secret). " +
                "Ulož si ich šifrovane v zariadení; bez nich scrobbling nie je možný.",
            fields = listOf(
                AccountField("api_key", "API kľúč"),
                AccountField("api_secret", "API secret"),
                AccountField("username", "Používateľské meno", secret = false)
            )
        ),
        AccountService(
            id = "jellyfin",
            name = "Jellyfin",
            kind = AccountKind.EXISTING,
            connectUrl = "https://jellyfin.org/",
            limitNoteSk = "Existujúci poskytovateľ médií: pripojenie vlastného servera " +
                "(adresa + prihlásenie), knižnice a prehrávanie v aplikácii."
        ),
        AccountService(
            id = "plex",
            name = "Plex",
            kind = AccountKind.EXISTING,
            connectUrl = "https://www.plex.tv/link/",
            limitNoteSk = "Existujúci poskytovateľ médií: prihlásenie kódom na plex.tv/link, " +
                "knižnice a prehrávanie v aplikácii."
        ),
        AccountService(
            id = "nuvio",
            name = "Nuvio",
            kind = AccountKind.EXISTING,
            connectUrl = "https://nuvio.tv/",
            limitNoteSk = "Účet Nuvio Jarvis (profily a synchronizácia). Prihlásenie QR/e-mailom " +
                "je v Nastaveniach → Účet; tu vidíš stav a môžeš sa odhlásiť."
        )
    )

    val all: List<AccountService> = sources + accounts

    fun byId(id: String): AccountService? = all.firstOrNull { it.id == id }
}
