package casa.nuviofy.tv

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.opentune.data.Http
import com.opentune.data.library.LibraryArtwork
import com.opentune.data.subsonic.Subsonic
import com.opentune.ui.components.OneFetchPerImage
import okio.Path.Companion.toOkioPath

// Host Application for Jarvis. It does no eager work: OpenTune (Music)
// initialises lazily when Music opens, and the C core needs nothing here.
// Its one job is Coil's singleton image loader, which OpenTune expects its
// own Application class to provide (OpenTuneApp/TvApp upstream): artwork on
// OpenTune's shared HTTP client, local-library and Subsonic cover mapping,
// SVG artist signatures. Without this, Coil falls back to a default loader
// and those covers silently fail.
class JarvisApplication : Application(), SingletonImageLoader.Factory {
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(OneFetchPerImage())
                add(OkHttpNetworkFetcherFactory(callFactory = { Http.client }))
                add(coil3.svg.SvgDecoder.Factory())
                add(coil3.map.Mapper<String, String> { data, _ -> LibraryArtwork.local(data) })
                add(coil3.map.Mapper<String, String> { data, _ ->
                    if (Subsonic.isCoverRef(data)) Subsonic.resolveCover(data) else null
                })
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
}
