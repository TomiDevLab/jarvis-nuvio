package com.opentune

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.opentune.data.Http
import com.opentune.data.MusicRepository
import com.opentune.data.subsonic.Subsonic
import com.opentune.ui.ScreenCache
import okio.Path.Companion.toOkioPath

class OpenTuneApp : Application(), SingletonImageLoader.Factory {
    /**
     * Artwork on the app's shared HTTP client (warm connections to Google's
     * image hosts), a fifth of memory for decoded images and 100 MB on disk,
     * with a short cross-fade as each one lands.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                // The same picture asked for several times at once is downloaded once.
                add(com.opentune.ui.components.OneFetchPerImage())
                add(OkHttpNetworkFetcherFactory(callFactory = { Http.client }))
                add(coil3.svg.SvgDecoder.Factory())
                add(coil3.map.Mapper<String, String> { data, _ -> com.opentune.data.library.LibraryArtwork.local(data) })
                // A cover on your own server is stored without credentials; sign it here.
                add(coil3.map.Mapper<String, String> { data, _ -> if (Subsonic.isCoverRef(data)) Subsonic.resolveCover(data) else null })
            }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.2).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("image_cache").toOkioPath())
                    .maxSizeBytes(100L * 1024 * 1024)
                    .build()
            }
            .crossfade(200)
            .build()

    override fun onCreate() {
        super.onCreate()
        init(this)
    }

    companion object {
        private val initialized = java.util.concurrent.atomic.AtomicBoolean(false)

        /** Nuvio Jarvis: Music module init, called lazily when Music opens. Idempotent. */
        fun init(app: Application) {
            if (!initialized.compareAndSet(false, true)) return
            android.util.Log.i("NuvioStartup", "Music init start")
        // First, so a crash anywhere after app is kept for Export diagnostics.
        com.opentune.data.CrashLog.install(app)
        // The listener's country for YouTube's suggestions, also when the app starts from
        // Android Auto or the widget and the activity (which sets it again) never opens.
        com.opentune.data.innertube.Innertube.regionOverride = com.opentune.data.UserCountry.quick(app)
        // The home-screen widget follows the shared player service.
        com.opentune.data.AppHooks.onPlayerChanged = { context, player ->
            com.opentune.widget.NowPlayingWidget.refresh(context, player)
            com.opentune.lyrics.LyricsOutside.onPlayer(player)
        }
        // The notification's covers through the app's image cache, shared with the player's.
        com.opentune.playback.PlaybackHooks.sessionArtwork = { SessionArtwork(it) }
        com.opentune.data.AppHooks.onPlayerStopped = { context ->
            com.opentune.widget.NowPlayingWidget.stopped(context)
            com.opentune.lyrics.LyricsOutside.onPlayer(null)
        }
        java.util.Locale.setDefault(com.opentune.ui.theme.AppLanguages.wrap(app).resources.configuration.locales[0])
        // The words on every screen, in the chosen language (the phone's own when none is chosen).
        com.opentune.i18n.Tr.use(app, com.opentune.ui.theme.AppLanguages.selected(app).tag)
        // Telegram as a music source runs on TDLib, which only the phone app carries, and only a
        // build with the library in it (see third_party/tdlib): without it Telegram shows as unavailable.
        if (com.opentune.telegram.TdlibPresence.packaged(app)) {
            com.opentune.data.telegram.Telegram.clientFactory = { com.opentune.telegram.TdlTelegramClient() }
        }
        com.opentune.data.Core.init(app)
        // Tips at first use: which were seen, and none while the welcome is up.
        com.opentune.data.tips.Tips.init(app)
        com.opentune.data.tips.Tips.welcoming = {
            com.opentune.data.settings.AppSettings.ui.value.welcome == com.opentune.data.settings.WelcomeState.DUE
        }
        // Settings › Equalizer › Each output its own: follows the output from now on.
        com.opentune.playback.OutputEqualizer.start(app)
        // A launcher icon that's no longer offered (Kitty, Chef, Ember) becomes Classic.
        // Nuvio Jarvis: no launcher icon to retire
        // The icon's long-press shortcuts, published again only for a new version or language.
        // Nuvio Jarvis: no launcher shortcuts
        // The "What's app song?" widget's tap: the card over other apps, or the app, as allowed now.
        com.opentune.widget.RecognizeWidget.refresh(app)
        // Lyrics on widgets and floating over other apps; each does nothing until turned on.
        com.opentune.lyrics.FloatingLyrics.install(app)
        com.opentune.lyrics.LyricsOutside.install(app, com.opentune.widget.WidgetLyrics, com.opentune.lyrics.FloatingLyrics)
        // Spotify's personal song radio, when Spotify is connected; the cookie stays with the WebView.
        com.opentune.data.spotify.SpotifyWebPlayer.account = {
            if (com.opentune.ui.spotify.SpotifyConnection.connected.value) com.opentune.ui.spotify.SpotifyConnection.cookie() else null
        }
        // Last session's Home, shown at once and refreshed in the background.
        // Kept under the country and language it was made for: opened somewhere else, Home is fetched afresh.
        MusicRepository.init(app)?.let { saved ->
            ScreenCache.put(com.opentune.ui.home.homeCacheKey(locale = MusicRepository.savedHomeLocale ?: MusicRepository.homeLocale()), saved, at = MusicRepository.homeSavedAt)
        }
        // After history, library, downloads and account: they tell an existing user from a new one.
        com.opentune.data.Welcome.settle(app)
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // The phone's language changed: follow it, when the app is set to.
        com.opentune.i18n.Tr.use(this, com.opentune.ui.theme.AppLanguages.selected(this).tag)
        com.opentune.ui.LauncherShortcuts.update(this)
    }
}
