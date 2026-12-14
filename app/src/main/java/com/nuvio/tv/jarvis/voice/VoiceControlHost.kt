package com.nuvio.tv.jarvis.voice

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.nuvio.tv.LocaleCache
import com.nuvio.tv.R
import com.nuvio.tv.jarvis.extras.AiAssistantStore
import com.nuvio.tv.jarvis.extras.AiChatClient
import com.nuvio.tv.ui.components.JarvisLogo
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Pending voice search query consumed by SearchScreen. */
object VoiceSearchBridge {
    val pendingQuery = MutableStateFlow<String?>(null)
    /** Pending YouTube search, consumed by YouTubeScreen. */
    val pendingYoutubeQuery = MutableStateFlow<String?>(null)
    /** Pending YouTube "play the best match", consumed by YouTubeScreen. */
    val pendingYoutubePlayQuery = MutableStateFlow<String?>(null)
    /** Pending YouTube playback command, consumed by YouTubeScreen/detail. */
    val pendingYoutubeCommand = MutableStateFlow<YoutubeAssistantCommand?>(null)
}

/** Playback commands for the native YouTube player (no media session). */
enum class YoutubeAssistantCommand { PLAY, PAUSE, NEXT_RELATED, PREVIOUS, SEEK_BACK, SEEK_FORWARD }

/**
 * Remote-microphone bridge: MainActivity increments [requests] on
 * KEYCODE_VOICE_ASSIST / KEYCODE_ASSIST / KEYCODE_SEARCH (Android TV
 * remote mic/search buttons); the host starts listening. If the device
 * has no speech service, the panel opens with the error + text fallback.
 */
object JarvisAssistantBridge {
    val requests = MutableStateFlow(0)
    fun requestListening() { requests.value += 1 }
}

/**
 * Route asked for from the Music overlay assistant; MainActivity consumes
 * it when it comes to the front again.
 */
object JarvisRouteBridge {
    val pendingRoute = MutableStateFlow<String?>(null)
}

fun voiceLanguageTag(): String? = when (LocaleCache.localeTag.lowercase().take(2)) {
    "sk" -> "sk-SK"
    "cs" -> "cs-CZ"
    "de" -> "de-DE"
    "en" -> "en-US"
    else -> null
}

private enum class AssistantPhase { IDLE, LISTENING, THINKING, SPEAKING, ERROR }

/**
 * Floating Jarvis assistant entry point (phone + TV).
 *
 * Tap: opens the assistant panel immediately (so there is always visible
 * feedback and a text-input fallback) and starts listening when the mic
 * permission and a speech-recognition service are available. The panel and
 * the floating pill show the live state ("Počúvam…"), the live transcript,
 * errors, and the reply; the reply is also spoken via on-device TTS.
 * Long-press: opens the panel without listening.
 *
 * App commands run on-device with [VoiceCommandParser]. A free-form question
 * is sent to a cloud AI only through [AiChatClient], which itself enforces
 * the user's own key + recorded per-provider consent; otherwise nothing
 * leaves the device (speech recognition uses the device speech service,
 * as disclosed in the help/privacy text).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun JarvisVoiceHost(
    currentRoute: String?,
    onNavigateRoute: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** Where the assistant was opened from; plain commands follow it. */
    assistantContext: AssistantContext = AssistantContext.APP,
    /**
     * False where the floating head would cover content (YouTube, detail,
     * player, settings on a phone): the host stays composed so the panel
     * and listening still work, opened from that screen's header button
     * or the TV remote microphone instead of the floating head.
     */
    floatingButtonVisible: Boolean = true,
    /**
     * Overlay mode (Music, a separate activity): no floating head, the
     * panel opens at once and starts listening; closing it calls [onClose].
     */
    panelOnly: Boolean = false,
    onClose: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf(AssistantPhase.IDLE) }
    var transcript by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf<String?>(null) }
    var showPanel by remember { mutableStateOf(panelOnly) }
    var assistantText by remember { mutableStateOf("") }
    var rmsLevel by remember { mutableFloatStateOf(0f) }
    val listening = phase == AssistantPhase.LISTENING
    val speaking = phase == AssistantPhase.SPEAKING

    // ---- strings (read in composition; captured by the callbacks below) ----
    val listeningText = stringResource(R.string.jarvis_assistant_listening)
    val speakingText = stringResource(R.string.jarvis_assistant_speaking)
    val thinkingText = stringResource(R.string.jarvis_assistant_thinking)
    val idleText = stringResource(R.string.jarvis_assistant_idle)
    val unavailableText = stringResource(R.string.jarvis_voice_unavailable)
    val permissionText = stringResource(R.string.jarvis_assistant_error_permission)
    val noMatchText = stringResource(R.string.jarvis_assistant_error_no_match)
    val networkText = stringResource(R.string.jarvis_assistant_error_network)
    val audioText = stringResource(R.string.jarvis_assistant_error_audio)
    val busyText = stringResource(R.string.jarvis_assistant_error_busy)
    val genericErrorTemplate = stringResource(R.string.jarvis_assistant_error_generic)
    val ttsUnavailableText = stringResource(R.string.jarvis_assistant_tts_unavailable)
    val replyOpenTemplate = stringResource(R.string.jarvis_assistant_reply_open)
    val replySearchTemplate = stringResource(R.string.jarvis_assistant_reply_search)
    val replyPlayText = stringResource(R.string.jarvis_assistant_reply_play)
    val replyPauseText = stringResource(R.string.jarvis_assistant_reply_pause)
    val replyDoneTemplate = stringResource(R.string.jarvis_assistant_reply_done)
    val unknownHintTemplate = stringResource(R.string.jarvis_assistant_reply_unknown)
    val replyMusicSearchTemplate = stringResource(R.string.jarvis_assistant_reply_music_search)
    val replyPlayQueryTemplate = stringResource(R.string.jarvis_assistant_reply_play_query)
    val replyRecommendMusicText = stringResource(R.string.jarvis_assistant_reply_recommend_music)
    val replyRecommendYoutubeText = stringResource(R.string.jarvis_assistant_reply_recommend_youtube)
    val replyChannelTemplate = stringResource(R.string.jarvis_assistant_reply_channel)
    val helpText = stringResource(R.string.jarvis_voice_help)

    // ---- TTS (lazy; created on first reply so idle cost is zero) ----
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    var pendingSpeech by remember { mutableStateOf<String?>(null) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    // Re-apply voice choice/pitch/rate when Settings changed them.
    var appliedVoiceVersion by remember { mutableStateOf(-1) }
    fun applyVoice(engine: TextToSpeech) {
        val version = com.nuvio.tv.jarvis.extras.ExtrasPrefs.version.value
        if (version == appliedVoiceVersion) return
        appliedVoiceVersion = version
        JarvisVoice.apply(context, engine, voiceLanguageTag())
    }

    fun speakNow(engine: TextToSpeech, text: String) {
        applyVoice(engine)
        phase = AssistantPhase.SPEAKING
        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis-assistant")
        if (result == TextToSpeech.ERROR) {
            phase = AssistantPhase.IDLE
            reply = "$text\n$ttsUnavailableText"
        }
    }

    fun speak(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val engine = tts
        if (engine != null && ttsReady) {
            speakNow(engine, clean)
            return
        }
        pendingSpeech = clean
        if (engine == null) {
            var created: TextToSpeech? = null
            created = TextToSpeech(context.applicationContext) { status ->
                mainHandler.post {
                    val engineNow = created
                    if (status == TextToSpeech.SUCCESS && engineNow != null) {
                        val tag = voiceLanguageTag()
                        val langResult = if (tag != null) {
                            engineNow.language = Locale.forLanguageTag(tag)
                        } else {
                            TextToSpeech.LANG_AVAILABLE
                        }
                        // Male Jarvis voice + pitch/rate tuning (Settings).
                        appliedVoiceVersion = -1
                        applyVoice(engineNow)
                        engineNow.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                mainHandler.post { phase = AssistantPhase.SPEAKING }
                            }
                            override fun onDone(utteranceId: String?) {
                                mainHandler.post {
                                    if (phase == AssistantPhase.SPEAKING) phase = AssistantPhase.IDLE
                                }
                            }
                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                mainHandler.post {
                                    if (phase == AssistantPhase.SPEAKING) phase = AssistantPhase.IDLE
                                }
                            }
                            override fun onError(utteranceId: String?, errorCode: Int) {
                                mainHandler.post {
                                    if (phase == AssistantPhase.SPEAKING) phase = AssistantPhase.IDLE
                                }
                            }
                        })
                        ttsReady = true
                        val pending = pendingSpeech
                        pendingSpeech = null
                        if (pending != null) {
                            if (langResult == TextToSpeech.LANG_MISSING_DATA ||
                                langResult == TextToSpeech.LANG_NOT_SUPPORTED
                            ) {
                                // Still try the default voice; keep the text reply visible.
                                reply = "$pending\n$ttsUnavailableText"
                            }
                            speakNow(engineNow, pending)
                        }
                    } else {
                        ttsReady = false
                        pendingSpeech?.let { reply = "$it\n$ttsUnavailableText" }
                        pendingSpeech = null
                        if (phase == AssistantPhase.SPEAKING) phase = AssistantPhase.IDLE
                    }
                }
            }
            tts = created
        }
    }

    fun stopSpeaking() {
        pendingSpeech = null
        runCatching { tts?.stop() }
        if (phase == AssistantPhase.SPEAKING) phase = AssistantPhase.IDLE
    }

    /** Show [text] as the reply and speak it. */
    fun respond(text: String) {
        reply = text
        speak(text)
    }

    fun showError(text: String) {
        phase = AssistantPhase.ERROR
        reply = text
        showPanel = true // text fallback must be visible, never a silent failure
        speak(text)
    }

    // ---- command execution ----
    fun destinationLabel(destination: VoiceDestination): String = when (destination) {
        VoiceDestination.HOME -> "Home"
        VoiceDestination.LIVE_TV -> "Live TV"
        VoiceDestination.SPORTS -> "Sport"
        VoiceDestination.CALENDAR -> "Calendar"
        VoiceDestination.ON_DEMAND -> "On Demand"
        VoiceDestination.RECORDINGS -> "Recordings"
        VoiceDestination.DOWNLOADS -> "Downloads"
        VoiceDestination.SETTINGS -> "Settings"
        VoiceDestination.SEARCH -> "Search"
        VoiceDestination.MUSIC -> "Music"
        VoiceDestination.LIBRARY -> "Library"
        VoiceDestination.DISCOVER -> "Discover"
        VoiceDestination.APPS -> "Apps"
        VoiceDestination.COLLECTIONS -> "Collections"
        VoiceDestination.ACCOUNT -> "Account"
        VoiceDestination.PROFILES -> "Profiles"
        VoiceDestination.PODCASTS -> "Podcasts"
        VoiceDestination.YOUTUBE -> "YouTube"
        VoiceDestination.EXTRAS -> "Jarvis"
        VoiceDestination.STATISTICS -> "Statistics"
        VoiceDestination.PLAYBACK_SETTINGS -> "Playback settings"
        VoiceDestination.THEME_SETTINGS -> "Appearance"
        VoiceDestination.ABOUT -> "About"
        VoiceDestination.ADDONS -> "Addons"
        VoiceDestination.PLUGINS -> "Plugins"
        VoiceDestination.TRACKING -> "Trakt"
        VoiceDestination.WATCH_PARTY -> "Watch Party"
        VoiceDestination.LIVE_TV_SETTINGS -> "Live TV settings"
        VoiceDestination.MULTIVIEW -> "Multiview"
    }

    fun execute(command: VoiceCommand, heard: String) {
        val activity = context as? Activity
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        fun mediaKey(code: Int) {
            activity?.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            activity?.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }
        // A command that leaves the panel: in overlay mode (Music) the
        // overlay activity then finishes, after a beat so the spoken
        // reply is not cut off; reopening the panel cancels the close.
        fun dismissPanel() {
            showPanel = false
            if (panelOnly) {
                scope.launch {
                    delay(1_500)
                    if (!showPanel) onClose?.invoke()
                }
            }
        }
        // Playback follows the place: YouTube has no media session, so its
        // screen consumes bridge commands; Music is another activity, so
        // the key goes to its media session; in the app the key goes to
        // the current activity's player, as before.
        fun playback(code: Int, youtubeCommand: YoutubeAssistantCommand) {
            when (assistantContext) {
                AssistantContext.YOUTUBE ->
                    VoiceSearchBridge.pendingYoutubeCommand.value = youtubeCommand
                AssistantContext.MUSIC -> {
                    audio?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                    audio?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
                }
                AssistantContext.APP -> mediaKey(code)
            }
            if (panelOnly) dismissPanel()
        }
        when (command) {
            VoiceCommand.Play, VoiceCommand.Resume -> {
                playback(KeyEvent.KEYCODE_MEDIA_PLAY, YoutubeAssistantCommand.PLAY)
                respond(replyPlayText)
            }
            VoiceCommand.Pause -> {
                playback(KeyEvent.KEYCODE_MEDIA_PAUSE, YoutubeAssistantCommand.PAUSE)
                respond(replyPauseText)
            }
            VoiceCommand.Stop -> {
                playback(KeyEvent.KEYCODE_MEDIA_STOP, YoutubeAssistantCommand.PAUSE)
                respond(replyDoneTemplate.format(heard))
            }
            VoiceCommand.Next -> {
                playback(KeyEvent.KEYCODE_MEDIA_NEXT, YoutubeAssistantCommand.NEXT_RELATED)
                respond(replyDoneTemplate.format(heard))
            }
            VoiceCommand.Previous -> {
                playback(KeyEvent.KEYCODE_MEDIA_PREVIOUS, YoutubeAssistantCommand.PREVIOUS)
                respond(replyDoneTemplate.format(heard))
            }
            VoiceCommand.SeekBack -> {
                playback(KeyEvent.KEYCODE_MEDIA_REWIND, YoutubeAssistantCommand.SEEK_BACK)
                respond(replyDoneTemplate.format(heard))
            }
            VoiceCommand.SeekForward -> {
                playback(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, YoutubeAssistantCommand.SEEK_FORWARD)
                respond(replyDoneTemplate.format(heard))
            }
            VoiceCommand.VolumeUp -> {
                audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                respond(replyDoneTemplate.format(heard))
            }
            VoiceCommand.VolumeDown -> {
                audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                respond(replyDoneTemplate.format(heard))
            }
            VoiceCommand.MuteToggle -> {
                audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
                respond(replyDoneTemplate.format(heard))
            }
            VoiceCommand.Help -> {
                showPanel = true
                respond(helpText)
            }
            VoiceCommand.ToggleSubtitles -> {
                dismissPanel()
                mediaKey(KeyEvent.KEYCODE_CAPTIONS)
                respond(replyDoneTemplate.format(heard))
            }
            VoiceCommand.ToggleAudioTrack -> {
                dismissPanel()
                mediaKey(KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK)
                respond(replyDoneTemplate.format(heard))
            }
            VoiceCommand.ChannelUp -> {
                mediaKey(KeyEvent.KEYCODE_CHANNEL_UP)
                respond(replyDoneTemplate.format(heard))
            }
            VoiceCommand.ChannelDown -> {
                mediaKey(KeyEvent.KEYCODE_CHANNEL_DOWN)
                respond(replyDoneTemplate.format(heard))
            }
            is VoiceCommand.LiveTvChannel -> {
                // Search screen shows Live TV channel/program results for
                // this name; the user picks the exact channel (no guessing).
                com.nuvio.tv.livetv.ui.LiveTvSearchBridge.pending.value = command.name
                dismissPanel()
                onNavigateRoute(VoiceDestination.SEARCH.route)
                respond(replyChannelTemplate.format(command.name))
            }
            VoiceCommand.Back -> {
                dismissPanel()
                onBack()
                respond(replyDoneTemplate.format(heard))
            }
            is VoiceCommand.Navigate -> {
                if (command.destination == VoiceDestination.EXTRAS) {
                    com.nuvio.tv.jarvis.extras.ExtrasPrefs.openExtrasSection.value = true
                }
                dismissPanel()
                // Already in Music (overlay): "open Music" just closes.
                val alreadyInMusic = panelOnly &&
                    command.destination == VoiceDestination.MUSIC
                if (!alreadyInMusic) onNavigateRoute(command.destination.route)
                respond(replyOpenTemplate.format(destinationLabel(command.destination)))
            }
            is VoiceCommand.Search -> {
                dismissPanel()
                when (command.scope) {
                    SearchScope.YOUTUBE -> {
                        VoiceSearchBridge.pendingYoutubeQuery.value = command.query
                        if (assistantContext != AssistantContext.YOUTUBE) {
                            onNavigateRoute(VoiceDestination.YOUTUBE.route)
                        }
                        respond(replySearchTemplate.format(command.query))
                    }
                    SearchScope.MUSIC -> {
                        // Music (OpenTune) consumes the query through its
                        // Links bridge and runs the search there.
                        com.opentune.ui.Links.searchFor(command.query)
                        if (assistantContext != AssistantContext.MUSIC) {
                            onNavigateRoute(VoiceDestination.MUSIC.route)
                        }
                        respond(replyMusicSearchTemplate.format(command.query))
                    }
                    else -> {
                        VoiceSearchBridge.pendingQuery.value = command.query
                        onNavigateRoute(VoiceDestination.SEARCH.route)
                        respond(replySearchTemplate.format(command.query))
                    }
                }
            }
            is VoiceCommand.PlayQuery -> {
                dismissPanel()
                when (command.scope) {
                    SearchScope.MUSIC -> {
                        // Best match plays, radio/autoplay follows it.
                        com.opentune.ui.Links.playSearch(command.query)
                        if (assistantContext != AssistantContext.MUSIC) {
                            onNavigateRoute(VoiceDestination.MUSIC.route)
                        }
                    }
                    SearchScope.YOUTUBE -> {
                        VoiceSearchBridge.pendingYoutubePlayQuery.value = command.query
                        if (assistantContext != AssistantContext.YOUTUBE) {
                            onNavigateRoute(VoiceDestination.YOUTUBE.route)
                        }
                    }
                    else -> {
                        VoiceSearchBridge.pendingQuery.value = command.query
                        onNavigateRoute(VoiceDestination.SEARCH.route)
                    }
                }
                respond(replyPlayQueryTemplate.format(command.query))
            }
            is VoiceCommand.Recommend -> {
                dismissPanel()
                when (command.scope) {
                    SearchScope.MUSIC -> {
                        if (command.moodQuery != null) {
                            // Mood pick plays at once (best match + radio).
                            com.opentune.ui.Links.playSearch(command.moodQuery)
                        } else if (assistantContext != AssistantContext.MUSIC) {
                            // Music home is its recommendations page.
                            onNavigateRoute(VoiceDestination.MUSIC.route)
                        }
                        respond(replyRecommendMusicText)
                    }
                    SearchScope.YOUTUBE -> {
                        // Blank = back to the home feed (its recommendations).
                        VoiceSearchBridge.pendingYoutubeQuery.value =
                            command.moodQuery.orEmpty()
                        if (assistantContext != AssistantContext.YOUTUBE) {
                            onNavigateRoute(VoiceDestination.YOUTUBE.route)
                        }
                        respond(replyRecommendYoutubeText)
                    }
                    else -> {
                        onNavigateRoute(VoiceDestination.DISCOVER.route)
                        respond(replyOpenTemplate.format(destinationLabel(VoiceDestination.DISCOVER)))
                    }
                }
            }
            is VoiceCommand.Unknown -> {
                // Free-form question: BYO-AI only, and only with the user's
                // own key + recorded consent (enforced again in AiChatClient).
                if (AiAssistantStore.hasKey(context) && AiAssistantStore.hasConsent(context)) {
                    phase = AssistantPhase.THINKING
                    reply = thinkingText
                    scope.launch {
                        when (val result = AiChatClient.ask(context, heard)) {
                            is AiChatClient.Result.Ok -> respond(result.text)
                            is AiChatClient.Result.Error ->
                                showError(unknownHintTemplate.format(heard))
                        }
                    }
                } else {
                    phase = AssistantPhase.ERROR
                    respond(unknownHintTemplate.format(heard))
                }
            }
        }
    }

    fun handleInput(raw: String) {
        val heard = raw.trim()
        if (heard.isEmpty()) return
        transcript = heard
        execute(VoiceCommandParser.parse(heard, assistantContext), heard)
    }

    // ---- speech recognition ----
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }

    fun stopListening(cancel: Boolean = true) {
        runCatching { if (cancel) recognizer?.cancel() else recognizer?.stopListening() }
        rmsLevel = 0f
        if (phase == AssistantPhase.LISTENING) phase = AssistantPhase.IDLE
    }

    fun startListening() {
        stopSpeaking() // never listen to our own TTS
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            showError(unavailableText)
            return
        }
        val rec = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also { recognizer = it }
        runCatching { rec.cancel() }
        transcript = ""
        reply = null
        phase = AssistantPhase.LISTENING
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                phase = AssistantPhase.LISTENING
            }
            override fun onBeginningOfSpeech() {
                phase = AssistantPhase.LISTENING
            }
            override fun onRmsChanged(rmsdB: Float) {
                rmsLevel = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                rmsLevel = 0f
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                if (partial.isNotBlank()) transcript = partial
            }
            override fun onResults(results: Bundle?) {
                rmsLevel = 0f
                if (phase == AssistantPhase.LISTENING) phase = AssistantPhase.IDLE
                val heard = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                if (heard.isBlank()) showError(noMatchText) else handleInput(heard)
            }
            override fun onError(error: Int) {
                rmsLevel = 0f
                // ERROR_CLIENT also fires when we cancel on purpose (stop/close).
                if (error == SpeechRecognizer.ERROR_CLIENT && phase != AssistantPhase.LISTENING) return
                showError(
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> noMatchText
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                        SpeechRecognizer.ERROR_SERVER,
                        11 -> networkText // ERROR_SERVER_DISCONNECTED (API 31+)
                        SpeechRecognizer.ERROR_AUDIO -> audioText
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> permissionText
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> busyText
                        12, 13 -> unavailableText // ERROR_LANGUAGE_* (API 31+)
                        else -> genericErrorTemplate.format(error)
                    }
                )
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            voiceLanguageTag()?.let {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, it)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, it)
            }
        }
        runCatching { rec.startListening(intent) }
            .onFailure { showError(genericErrorTemplate.format(SpeechRecognizer.ERROR_CLIENT)) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startListening() else showError(permissionText)
    }

    fun requestListening() {
        showPanel = true // immediate visible feedback + text fallback, always
        if (listening) {
            stopListening()
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startListening()
        } else {
            phase = AssistantPhase.IDLE
            reply = permissionText
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Overlay mode (Music header button): panel is already open, start
    // listening at once so one tap is enough to speak a command.
    LaunchedEffect(panelOnly) {
        if (panelOnly) requestListening()
    }

    // Android TV remote microphone/search button (see JarvisAssistantBridge).
    val remoteRequests by JarvisAssistantBridge.requests.collectAsState()
    var seenRemoteRequests by remember { mutableStateOf(remoteRequests) }
    LaunchedEffect(remoteRequests) {
        if (remoteRequests != seenRemoteRequests) {
            seenRemoteRequests = remoteRequests
            if (speaking) stopSpeaking() else requestListening()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recognizer?.destroy() }
            runCatching { tts?.stop(); tts?.shutdown() }
        }
    }

    // Safety net: a recognizer that never calls back must not spin forever.
    LaunchedEffect(phase) {
        if (phase == AssistantPhase.LISTENING) {
            delay(20_000)
            if (phase == AssistantPhase.LISTENING) {
                stopListening()
                showError(noMatchText)
            }
        }
    }

    // Hide on auth/splash routes where navigation is not ready.
    // (Overlay mode has no route; it is always ready.)
    if (!panelOnly &&
        (currentRoute == null || currentRoute.startsWith("auth") || currentRoute == "splash")
    ) return

    val statusText = when (phase) {
        AssistantPhase.LISTENING -> listeningText
        AssistantPhase.THINKING -> thinkingText
        AssistantPhase.SPEAKING -> speakingText
        AssistantPhase.ERROR, AssistantPhase.IDLE -> reply ?: idleText
    }
    val active = listening || speaking || phase == AssistantPhase.THINKING

    // Pulsing ring while listening/speaking so the state is visible at a glance.
    val pulseTransition = rememberInfiniteTransition(label = "jarvisAssistantPulse")
    val pulse by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (active) 1.35f else 1f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "jarvisAssistantPulseScale",
    )

    // The floating head + status bubble: only where they cover nothing.
    // Elsewhere the panel opens from the screen's header / remote mic.
    if (floatingButtonVisible && !panelOnly) Column(
        modifier = modifier, horizontalAlignment = Alignment.End
    ) {
        if (active || reply != null) {
            Box(
                Modifier
                    .padding(bottom = 8.dp)
                    .widthIn(max = 300.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xE6121316))
                    .clickable { showPanel = true }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Column {
                    Text(statusText, color = Color.White, fontSize = 14.sp)
                    if (listening && transcript.isNotBlank()) {
                        Text(transcript, color = Color(0xFFC9C7C2), fontSize = 13.sp)
                    }
                }
            }
        }
        Box(contentAlignment = Alignment.Center) {
            if (active) {
                Box(
                    Modifier
                        .size(56.dp)
                        .graphicsLayer { scaleX = pulse; scaleY = pulse }
                        .clip(CircleShape)
                        .background(
                            if (listening) Color(0x55B00020) else Color(0x553A7BD5)
                        )
                )
            }
            var fabFocused by remember { mutableStateOf(false) }
            Box(
                Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(if (listening) Color(0xFFB00020) else Color(0xFF24262B))
                    .border(
                        width = if (fabFocused) 3.dp else 0.dp,
                        color = if (fabFocused) Color.White else Color.Transparent,
                        shape = CircleShape
                    )
                    .onFocusChanged { fabFocused = it.isFocused }
                    .focusable()
                    .onKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown &&
                            (event.key == Key.DirectionCenter || event.key == Key.Enter ||
                                event.key == Key.NumPadEnter)
                        ) {
                            if (speaking) stopSpeaking() else requestListening()
                            true
                        } else {
                            false
                        }
                    }
                    .combinedClickable(
                        onClick = { if (speaking) stopSpeaking() else requestListening() },
                        onLongClick = { showPanel = true },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                // Assistant avatar: the same animated Jarvis head as everywhere.
                JarvisLogo(
                    modifier = Modifier.size(42.dp),
                    contentDescription = stringResource(R.string.jarvis_assistant_title),
                    active = active
                )
            }
        }
    }

    if (showPanel) {
        AlertDialog(
            onDismissRequest = {
                stopListening()
                showPanel = false
                if (panelOnly) onClose?.invoke()
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    JarvisLogo(modifier = Modifier.size(40.dp), active = active)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.jarvis_assistant_title))
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 560.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    // Live status: listening / thinking / speaking / error / idle.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(12.dp)
                                .graphicsLayer {
                                    val s = if (active) pulse else 1f
                                    scaleX = s; scaleY = s
                                }
                                .clip(CircleShape)
                                .background(
                                    when (phase) {
                                        AssistantPhase.LISTENING -> Color(0xFFB00020)
                                        AssistantPhase.THINKING,
                                        AssistantPhase.SPEAKING -> Color(0xFF3A7BD5)
                                        AssistantPhase.ERROR -> Color(0xFFFF9800)
                                        AssistantPhase.IDLE -> Color(0xFF6B6B6B)
                                    }
                                )
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(statusText, fontSize = 15.sp)
                    }
                    if (listening) {
                        Spacer(Modifier.height(8.dp))
                        // Mic level bar driven by onRmsChanged.
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(0xFF2A2C31))
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(rmsLevel.coerceAtLeast(0.04f))
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Color(0xFFB00020))
                            )
                        }
                    }
                    if (transcript.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.jarvis_voice_heard, transcript),
                            fontSize = 14.sp,
                            color = Color(0xFFC9C7C2)
                        )
                    }
                    if (reply != null && phase != AssistantPhase.IDLE && phase != AssistantPhase.ERROR) {
                        Spacer(Modifier.height(8.dp))
                        Text(reply!!, fontSize = 14.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    // Text fallback: always available, mic or not.
                    OutlinedTextField(
                        value = assistantText,
                        onValueChange = { assistantText = it },
                        label = { Text(stringResource(R.string.jarvis_assistant_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { requestListening() }) {
                            Text(
                                stringResource(
                                    if (listening) R.string.jarvis_assistant_mic_stop
                                    else R.string.jarvis_assistant_mic_start
                                )
                            )
                        }
                        TextButton(
                            enabled = assistantText.isNotBlank(),
                            onClick = {
                                val raw = assistantText
                                assistantText = ""
                                handleInput(raw)
                            }
                        ) { Text(stringResource(R.string.jarvis_assistant_send)) }
                    }
                    Spacer(Modifier.height(8.dp))
                    // Recommendation chips follow the place: music moods in
                    // Music, feed/next in YouTube, film moods in the app.
                    when (assistantContext) {
                        AssistantContext.MUSIC -> {
                            Text(
                                stringResource(R.string.jarvis_assistant_music_moods),
                                fontSize = 15.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AssistantChip(stringResource(R.string.jarvis_mood_relax)) {
                                    handleInput("hudba na relax")
                                }
                                AssistantChip(stringResource(R.string.jarvis_mood_workout)) {
                                    handleInput("hudba na cvicenie")
                                }
                                AssistantChip(stringResource(R.string.jarvis_mood_party)) {
                                    handleInput("hudba na party")
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AssistantChip(stringResource(R.string.jarvis_chip_next_song)) {
                                    handleInput("dalsia pesnicka")
                                }
                                AssistantChip(stringResource(R.string.jarvis_chip_recommend)) {
                                    handleInput("odporuc hudbu")
                                }
                            }
                        }
                        AssistantContext.YOUTUBE -> {
                            Text(
                                stringResource(R.string.jarvis_assistant_youtube_picks),
                                fontSize = 15.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AssistantChip(stringResource(R.string.jarvis_chip_recommend)) {
                                    handleInput("odporuc video")
                                }
                                AssistantChip(stringResource(R.string.jarvis_chip_next_video)) {
                                    handleInput("dalsie video")
                                }
                            }
                        }
                        AssistantContext.APP -> {
                            Text(
                                stringResource(R.string.jarvis_assistant_tonight),
                                fontSize = 15.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AssistantChip(stringResource(R.string.jarvis_mood_action)) {
                                    execute(VoiceCommand.Search("action"), "action")
                                }
                                AssistantChip(stringResource(R.string.jarvis_mood_comedy)) {
                                    execute(VoiceCommand.Search("comedy"), "comedy")
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AssistantChip(stringResource(R.string.jarvis_mood_fairy)) {
                                    execute(VoiceCommand.Search("rozprávka"), "rozprávka")
                                }
                                AssistantChip(stringResource(R.string.jarvis_mood_christmas)) {
                                    execute(VoiceCommand.Search("vianočný"), "vianočný")
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistantChip("Music") { handleInput("music") }
                        AssistantChip("YouTube") { handleInput("youtube") }
                        AssistantChip("Live TV") { handleInput("live tv") }
                        AssistantChip("Home") { handleInput("home") }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.jarvis_voice_help), fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.jarvis_assistant_privacy),
                        fontSize = 12.sp,
                        color = Color(0xFFA3A19C)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    stopListening()
                    showPanel = false
                    if (panelOnly) onClose?.invoke()
                }) {
                    Text(stringResource(R.string.jarvis_voice_close))
                }
            },
        )
    }
}

@Composable
private fun AssistantChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF121316))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(label, color = Color.White, fontSize = 14.sp)
    }
}
