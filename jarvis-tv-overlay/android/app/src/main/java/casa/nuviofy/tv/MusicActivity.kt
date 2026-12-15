package casa.nuviofy.tv

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

// Hudba = complete OpenTune (NepTune), embedded as library modules
// (:opentune-app phone UI, :opentune-tv TV UI, :core/:shared; copied from
// the repo's opentune/ subtree at assemble time by tools/opentune.py).
// This activity is only the router the C core opens ("music" in
// src/android.c): a TV/box gets the D-pad UI, a phone/tablet the portrait
// touch UI. Routing follows the Jarvis interface mode (InterfaceMode:
// TV hardware, large no-touch box, stored preference, QA-forced TV), so
// Music never opens the phone UI inside the TV shell or vice versa.
//
// Init is lazy, only when Music opens (eager init froze startup in the old
// app): the phone activity initialises itself (OpenTuneApp.init, guarded),
// the TV activity expects its Application to have done it, so the router
// runs the same steps TvApp.onCreate runs upstream.
class MusicActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val tv = InterfaceMode.tvInterface(this) ||
            intent?.getBooleanExtra("jarvis_qa_tv", false) == true
        val qaId = intent?.getStringExtra("jarvis_qa_music")
            ?: intent?.getStringExtra("jarvis_qa_video")
        Log.i("jarvis-music", "route=${if (tv) "tv" else "phone"} qa=${qaId ?: ""}")
        val target = if (tv) {
            initTv(application)
            Intent().setClassName(this, "com.opentune.tv.MainActivity")
                .apply { qaId?.let { putExtra("jarvis_qa_music", it) } }
        } else if (!qaId.isNullOrBlank()) {
            // QA: open the song through OpenTune's own link handling.
            Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/watch?v=$qaId"))
                .setClassName(this, "com.opentune.MainActivity")
                .putExtra("jarvis_qa_music", qaId)
        } else {
            Intent().setClassName(this, "com.opentune.MainActivity")
        }
        startActivity(target)
        finish()
    }

    companion object {
        private val tvInitialized = AtomicBoolean(false)

        /** The TvApp.onCreate steps, once, lazily. Coil's image loader is
         *  JarvisApplication's factory, shared with the phone UI. */
        private fun initTv(app: Application) {
            if (!tvInitialized.compareAndSet(false, true)) return
            runCatching {
                com.opentune.data.CrashLog.install(app)
                com.opentune.data.Core.init(app, phone = false)
                com.opentune.i18n.Tr.use(app, "")
                com.opentune.data.MusicRepository.init(app)
            }.onFailure { Log.e("jarvis-music", "TV Music init failed", it) }
        }
    }
}
