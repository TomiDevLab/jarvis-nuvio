package com.nuvio.tv.jarvis.voice

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.nuvio.tv.LocaleCache
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.JarvisLogo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/** Pending voice search query consumed by SearchScreen. */
object VoiceSearchBridge {
    val pendingQuery = MutableStateFlow<String?>(null)
}

fun voiceLanguageTag(): String? = when (LocaleCache.localeTag.lowercase().take(2)) {
    "sk" -> "sk-SK"
    "cs" -> "cs-CZ"
    "de" -> "de-DE"
    "en" -> "en-US"
    else -> null
}

/**
 * Floating mic entry point (phone + TV). Tap: listen in the selected app
 * language (sk-SK/cs-CZ/de-DE/en-US). Long-press: help with example commands.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun JarvisVoiceHost(
    currentRoute: String?,
    onNavigateRoute: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var listening by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var showHelp by remember { mutableStateOf(false) }
    val recognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
    }
    DisposableEffect(recognizer) { onDispose { recognizer?.destroy() } }

    val heardTemplate = stringResource(R.string.jarvis_voice_heard)
    val unknownTemplate = stringResource(R.string.jarvis_voice_unknown)
    val unavailableText = stringResource(R.string.jarvis_voice_unavailable)

    fun execute(command: VoiceCommand, heard: String) {
        val activity = context as? Activity
        fun mediaKey(code: Int) {
            activity?.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            activity?.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        when (command) {
            VoiceCommand.Play, VoiceCommand.Resume -> mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
            VoiceCommand.Pause -> mediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
            VoiceCommand.Stop -> mediaKey(KeyEvent.KEYCODE_MEDIA_STOP)
            VoiceCommand.Next -> mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
            VoiceCommand.Previous -> mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            VoiceCommand.SeekBack -> mediaKey(KeyEvent.KEYCODE_MEDIA_REWIND)
            VoiceCommand.SeekForward -> mediaKey(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
            VoiceCommand.VolumeUp -> audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            VoiceCommand.VolumeDown -> audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            VoiceCommand.MuteToggle -> audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
            VoiceCommand.Back -> onBack()
            is VoiceCommand.Navigate -> {
                if (command.destination == VoiceDestination.EXTRAS) {
                    com.nuvio.tv.jarvis.extras.ExtrasPrefs.openExtrasSection.value = true
                }
                onNavigateRoute(command.destination.route)
            }
            is VoiceCommand.Search -> {
                VoiceSearchBridge.pendingQuery.value = command.query
                onNavigateRoute(VoiceDestination.SEARCH.route)
            }
            is VoiceCommand.Unknown -> {
                feedback = unknownTemplate.format(heard)
                return
            }
        }
        feedback = heardTemplate.format(heard)
    }

    fun startListening() {
        val rec = recognizer
        if (rec == null) {
            Toast.makeText(context, unavailableText, Toast.LENGTH_LONG).show()
            return
        }
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                listening = false
                val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (heard.isNotBlank()) execute(VoiceCommandParser.parse(heard), heard)
            }
            override fun onError(error: Int) { listening = false }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            voiceLanguageTag()?.let {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, it)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, it)
            }
        }
        listening = true
        runCatching { rec.startListening(intent) }.onFailure { listening = false }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) startListening() }

    LaunchedEffect(feedback) {
        if (feedback != null) { delay(3500); feedback = null }
    }

    // Hide on auth/splash routes where navigation is not ready.
    if (currentRoute == null || currentRoute.startsWith("auth") || currentRoute == "splash") return

    Column(modifier = modifier, horizontalAlignment = Alignment.End) {
        feedback?.let {
            Box(
                Modifier
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xE6121316))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) { Text(it, color = Color.White, fontSize = 14.sp) }
        }
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(if (listening) Color(0xFFB00020) else Color(0xFF24262B))
                .combinedClickable(
                    onClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                            PackageManager.PERMISSION_GRANTED
                        ) startListening()
                        else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onLongClick = { showHelp = true },
                ),
            contentAlignment = Alignment.Center,
        ) {
            // Assistant avatar: the same animated Jarvis head as everywhere.
            JarvisLogo(
                modifier = Modifier.size(42.dp),
                contentDescription = stringResource(R.string.jarvis_voice_title),
                active = listening
            )
        }
    }

    if (showHelp) {
        // Jarvis assistant: text commands + quick actions + mood picks.
        // Everything runs on-device with the same parser as voice; no data
        // leaves the device. A cloud AI provider (own key, explicit consent)
        // is a later stage and is not wired up here.
        var assistantText by remember { mutableStateOf("") }
        fun runAssistant(raw: String) {
            val command = VoiceCommandParser.parse(raw)
            if (command is VoiceCommand.Unknown) {
                feedback = unknownTemplate.format(raw)
            } else {
                showHelp = false
                execute(command, raw)
            }
        }
        AlertDialog(
            onDismissRequest = { showHelp = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    JarvisLogo(modifier = Modifier.size(40.dp), active = listening)
                    Spacer(Modifier.size(10.dp))
                    Text(stringResource(R.string.jarvis_assistant_title))
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState())
                ) {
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
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = {
                            if (assistantText.isNotBlank()) runAssistant(assistantText)
                        }) { Text(stringResource(R.string.jarvis_assistant_send)) }
                    }
                    Text(
                        stringResource(R.string.jarvis_assistant_tonight),
                        color = Color.White,
                        fontSize = 15.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistantChip(stringResource(R.string.jarvis_mood_action)) {
                            showHelp = false
                            execute(VoiceCommand.Search("action"), "action")
                        }
                        AssistantChip(stringResource(R.string.jarvis_mood_comedy)) {
                            showHelp = false
                            execute(VoiceCommand.Search("comedy"), "comedy")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistantChip(stringResource(R.string.jarvis_mood_fairy)) {
                            showHelp = false
                            execute(VoiceCommand.Search("rozprávka"), "rozprávka")
                        }
                        AssistantChip(stringResource(R.string.jarvis_mood_christmas)) {
                            showHelp = false
                            execute(VoiceCommand.Search("vianočný"), "vianočný")
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistantChip("Music") { runAssistant("music") }
                        AssistantChip("Live TV") { runAssistant("live tv") }
                        AssistantChip("Home") { runAssistant("home") }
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
                TextButton(onClick = { showHelp = false }) {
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
