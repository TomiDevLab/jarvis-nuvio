package com.nuvio.tv.jarvis.voice

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.nuvio.tv.LocaleCache
import com.nuvio.tv.MainActivity
import java.util.Locale

/**
 * Jarvis assistant over Music.
 *
 * Music (OpenTune) is a separate activity and its module cannot depend on
 * the app module, so its header button starts this translucent overlay by
 * class name. The same assistant panel as everywhere else opens at once
 * and starts listening; commands run with [AssistantContext.MUSIC], so
 * "hľadaj Elán" searches Music, "pusti Elán" plays it, pause/next go to
 * the Music media session. Closing the panel finishes the overlay and
 * Music is exactly as it was underneath — nothing floats over its
 * content while it is used.
 *
 * A navigation command for another section brings MainActivity to the
 * front and hands it the route through [JarvisRouteBridge].
 */
class JarvisAssistantActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        // Same app language as MainActivity, so replies/help match.
        val tag = LocaleCache.localeTag.takeIf { it != LocaleCache.UNSET }
        if (!tag.isNullOrEmpty()) {
            val config = Configuration(newBase.resources.configuration)
            val locale = Locale.forLanguageTag(tag)
            Locale.setDefault(locale)
            config.setLocale(locale)
            super.attachBaseContext(newBase.createConfigurationContext(config))
        } else {
            super.attachBaseContext(newBase)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            JarvisVoiceHost(
                currentRoute = null,
                onNavigateRoute = { route ->
                    if (route == VoiceDestination.MUSIC.route) {
                        finish()
                    } else {
                        JarvisRouteBridge.pendingRoute.value = route
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                            }
                        )
                        finish()
                    }
                },
                onBack = { finish() },
                assistantContext = AssistantContext.MUSIC,
                floatingButtonVisible = false,
                panelOnly = true,
                onClose = { finish() },
            )
        }
    }
}
