package casa.nuviofy.tv

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import java.io.File

// Device classification and the persisted numbers are independent of screen
// shape, touch hardware and whichever controller happens to be connected.
object InterfaceMode {
    const val TV = 0
    const val MOBILE = 1
    const val AUTO = 2
    enum class Orientation { LANDSCAPE, SENSOR_LANDSCAPE, PORTRAIT }

    fun automaticMobile(tvUiMode: Boolean, televisionFeature: Boolean,
                        leanbackFeature: Boolean): Boolean =
        !(tvUiMode || televisionFeature || leanbackFeature)

    // A phone/tablet without TV features is always mobile portrait touch,
    // even if an old TV preference was stored on it.
    fun resolve(preference: Int, automaticMobile: Boolean): Boolean =
        automaticMobile || preference == MOBILE

    // Music/YouTube must follow the same interface the Jarvis shell is
    // showing. Hardware alone misrouted TV QA (google_apis emulator: no
    // leanback feature, touchscreen present, TV forced via jarvis_qa_tv)
    // to the phone OpenTune UI, and TV boxes without leanback likewise.
    fun tvInterface(qaTv: Boolean, automaticMobile: Boolean,
                    largeNoTouch: Boolean, preference: Int): Boolean = when {
        qaTv -> true
        preference == MOBILE -> false
        !automaticMobile -> true
        else -> largeNoTouch
    }

    @Suppress("DEPRECATION") // FEATURE_TELEVISION
    fun tvInterface(ctx: Context): Boolean {
        val pm = ctx.packageManager
        val uiMode = (ctx.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)
            ?.currentModeType
        val automaticMobile = automaticMobile(
            uiMode == Configuration.UI_MODE_TYPE_TELEVISION,
            pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION),
            pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK))
        val cfg = ctx.resources.configuration
        val largeNoTouch = cfg.smallestScreenWidthDp >= 600 &&
            !pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
        val qaTv = ctx.getSharedPreferences("jarvis_qa", Context.MODE_PRIVATE)
            .getBoolean("tv", false)
        val preference = readPreference(File(ctx.filesDir, "dados/ajustes.txt"))
        return tvInterface(qaTv, automaticMobile, largeNoTouch, preference)
    }

    fun orientation(mobile: Boolean, fullScreenPlayer: Boolean): Orientation = when {
        !mobile -> Orientation.LANDSCAPE
        fullScreenPlayer -> Orientation.SENSOR_LANDSCAPE
        else -> Orientation.PORTRAIT
    }

    internal fun viewport(mobile: Boolean, width: Int, height: Int): TouchViewport.Bounds? =
        if (mobile) TouchViewport.fit(width, height, 0, 0, 0, 0) else null

    fun preference(lines: Sequence<String>): Int {
        var preference = AUTO
        for (line in lines) {
            // Match the native 96-byte buffer (94 bytes plus LF and NUL).
            if (line.removeSuffix("\r").toByteArray(Charsets.UTF_8).size > 94) continue
            val fields = line.trim().split(Regex("\\s+"), limit = 3)
            if (fields.size < 2 || fields[0] != "interfaceModoLocal") continue
            val number = Regex("^[+-]?\\d+").find(fields[1])?.value?.toIntOrNull()
            number?.takeIf { it in TV..AUTO }?.let { preference = it }
        }
        return preference
    }

    fun readPreference(file: File): Int = try {
        file.useLines { preference(it) }
    } catch (_: Exception) { AUTO }
}
