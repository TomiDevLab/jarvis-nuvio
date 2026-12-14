package com.nuvio.tv.ui.screens.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.jarvis.extras.AiAssistantStore
import com.nuvio.tv.jarvis.extras.AiChatClient
import com.nuvio.tv.jarvis.extras.AiProvider
import com.nuvio.tv.jarvis.extras.DayNight
import com.nuvio.tv.jarvis.extras.ExtrasBackup
import com.nuvio.tv.jarvis.extras.ExtrasPrefs
import com.nuvio.tv.jarvis.extras.PremiereNotifications
import com.nuvio.tv.jarvis.extras.StorageUsage
import com.nuvio.tv.jarvis.features.JarvisPrefs
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings → Jarvis extras: simple TV menu, large text, day/night theme by
 * time, premiere notifications, storage overview, one-tap settings
 * backup/restore (no credentials) and the BYO-AI key entry with consent.
 */
@Composable
fun JarvisExtrasSettingsContent(initialFocusRequester: FocusRequester? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    val backupDone = stringResource(R.string.jarvis_extras_backup_done)
    val backupFailed = stringResource(R.string.jarvis_extras_backup_failed)

    var simpleMenu by remember {
        mutableStateOf(ExtrasPrefs.getBoolean(context, ExtrasPrefs.SIMPLE_MENU))
    }
    var largeText by remember {
        mutableStateOf(JarvisPrefs.get(context, JarvisPrefs.LARGE_TEXT))
    }
    var dayNight by remember {
        mutableStateOf(ExtrasPrefs.getBoolean(context, ExtrasPrefs.DAY_NIGHT_AUTO))
    }
    var dayStart by remember {
        mutableIntStateOf(ExtrasPrefs.getInt(context, ExtrasPrefs.DAY_START_HOUR, 7))
    }
    var nightStart by remember {
        mutableIntStateOf(ExtrasPrefs.getInt(context, ExtrasPrefs.NIGHT_START_HOUR, 19))
    }
    var dayTheme by remember {
        mutableStateOf(
            DayNight.themeByName(
                ExtrasPrefs.getString(context, ExtrasPrefs.DAY_THEME, AppTheme.WHITE.name),
                AppTheme.WHITE
            )
        )
    }
    var nightTheme by remember {
        mutableStateOf(
            DayNight.themeByName(
                ExtrasPrefs.getString(context, ExtrasPrefs.NIGHT_THEME, AppTheme.OCEAN.name),
                AppTheme.OCEAN
            )
        )
    }
    var premiere by remember {
        mutableStateOf(ExtrasPrefs.getBoolean(context, ExtrasPrefs.PREMIERE_NOTIFICATIONS))
    }
    var premiereLead by remember {
        mutableIntStateOf(ExtrasPrefs.getInt(context, ExtrasPrefs.PREMIERE_LEAD_HOURS, 1))
    }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            premiere = false
            ExtrasPrefs.setBoolean(context, ExtrasPrefs.PREMIERE_NOTIFICATIONS, false)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(ExtrasBackup.exportJson(context).toByteArray(Charsets.UTF_8))
                    } ?: error("no output stream")
                }.isSuccess
            }
            status = if (ok) backupDone else backupFailed
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val restored = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)?.use { input ->
                        input.readBytes().toString(Charsets.UTF_8)
                    } ?: error("no input stream")
                    ExtrasBackup.importJson(context, text)
                }.getOrNull()
            }
            status = if (restored != null) {
                context.getString(R.string.jarvis_extras_backup_imported, restored)
            } else backupFailed
            // Reflect imported values in this screen.
            simpleMenu = ExtrasPrefs.getBoolean(context, ExtrasPrefs.SIMPLE_MENU)
            dayNight = ExtrasPrefs.getBoolean(context, ExtrasPrefs.DAY_NIGHT_AUTO)
            premiere = ExtrasPrefs.getBoolean(context, ExtrasPrefs.PREMIERE_NOTIFICATIONS)
        }
    }

    // Storage is measured off the main thread; null until ready.
    var storage by remember { mutableStateOf<StorageUsage.Snapshot?>(null) }
    LaunchedEffect(Unit) {
        storage = withContext(Dispatchers.IO) { StorageUsage.snapshot(context) }
    }

    // AI assistant state.
    var aiProvider by remember { mutableStateOf(AiAssistantStore.provider(context)) }
    var aiHasKey by remember { mutableStateOf(AiAssistantStore.hasKey(context)) }
    var aiConsent by remember { mutableStateOf(AiAssistantStore.hasConsent(context)) }
    var showKeyDialog by remember { mutableStateOf(false) }
    var showAskDialog by remember { mutableStateOf(false) }
    var aiAnswer by remember { mutableStateOf<String?>(null) }
    var aiBusy by remember { mutableStateOf(false) }

    if (showKeyDialog) {
        var keyText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showKeyDialog = false },
            title = { Text(stringResource(R.string.jarvis_extras_ai_key)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                    Text(stringResource(R.string.jarvis_extras_ai_consent_note))
                    OutlinedTextField(
                        value = keyText,
                        onValueChange = { keyText = it },
                        label = {
                            Text(
                                stringResource(R.string.jarvis_extras_ai_key_hint) +
                                    if (aiProvider.keyHint.isNotEmpty()) {
                                        " (${aiProvider.keyHint})"
                                    } else ""
                            )
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = keyText.isNotBlank(),
                    onClick = {
                        if (AiAssistantStore.saveKey(context, keyText)) {
                            aiHasKey = true
                        }
                        keyText = ""
                        showKeyDialog = false
                    }
                ) { Text(stringResource(R.string.jarvis_extras_ai_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showKeyDialog = false }) {
                    Text(stringResource(R.string.jarvis_extras_ai_cancel))
                }
            }
        )
    }

    if (showAskDialog) {
        var prompt by remember { mutableStateOf("") }
        val waiting = stringResource(R.string.jarvis_extras_ai_waiting)
        val errorText = stringResource(R.string.jarvis_extras_ai_error)
        AlertDialog(
            onDismissRequest = { showAskDialog = false },
            title = { Text(stringResource(R.string.jarvis_extras_ai_ask)) },
            text = {
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text(stringResource(R.string.jarvis_extras_ai_ask_hint)) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = prompt.isNotBlank() && !aiBusy,
                    onClick = {
                        val question = prompt
                        showAskDialog = false
                        aiBusy = true
                        aiAnswer = waiting
                        scope.launch {
                            aiAnswer = when (val r = AiChatClient.ask(context, question)) {
                                is AiChatClient.Result.Ok -> r.text
                                is AiChatClient.Result.Error -> errorText
                            }
                            aiBusy = false
                        }
                    }
                ) { Text(stringResource(R.string.jarvis_extras_ai_send)) }
            },
            dismissButton = {
                TextButton(onClick = { showAskDialog = false }) {
                    Text(stringResource(R.string.jarvis_extras_ai_cancel))
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        item {
            SettingsDetailHeader(
                title = stringResource(R.string.jarvis_extras_title),
                subtitle = stringResource(R.string.jarvis_extras_subtitle)
            )
        }
        item {
            SettingsGroupCard(modifier = Modifier.fillMaxWidth()) {
                SettingsToggleRow(
                    title = stringResource(R.string.jarvis_extras_simple_menu),
                    subtitle = stringResource(R.string.jarvis_extras_simple_menu_sub),
                    checked = simpleMenu,
                    onToggle = {
                        simpleMenu = !simpleMenu
                        ExtrasPrefs.setBoolean(context, ExtrasPrefs.SIMPLE_MENU, simpleMenu)
                    },
                    modifier = if (initialFocusRequester != null) {
                        Modifier.focusRequester(initialFocusRequester)
                    } else Modifier
                )
                SettingsToggleRow(
                    title = stringResource(R.string.jarvis_large_text),
                    subtitle = stringResource(R.string.jarvis_extras_large_text_sub),
                    checked = largeText,
                    onToggle = {
                        largeText = !largeText
                        JarvisPrefs.set(context, JarvisPrefs.LARGE_TEXT, largeText)
                    }
                )
                SettingsNote(stringResource(R.string.jarvis_extras_widget_note))
            }
        }
        item {
            SettingsGroupCard(modifier = Modifier.fillMaxWidth()) {
                SettingsToggleRow(
                    title = stringResource(R.string.jarvis_extras_day_night),
                    subtitle = stringResource(R.string.jarvis_extras_day_night_sub),
                    checked = dayNight,
                    onToggle = {
                        dayNight = !dayNight
                        ExtrasPrefs.setBoolean(context, ExtrasPrefs.DAY_NIGHT_AUTO, dayNight)
                    }
                )
                if (dayNight) {
                    SettingsActionRow(
                        title = stringResource(R.string.jarvis_extras_day_start),
                        subtitle = null,
                        value = stringResource(R.string.jarvis_extras_hour_value, dayStart),
                        onClick = {
                            dayStart = (dayStart + 1) % 24
                            ExtrasPrefs.setInt(context, ExtrasPrefs.DAY_START_HOUR, dayStart)
                        }
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.jarvis_extras_night_start),
                        subtitle = null,
                        value = stringResource(R.string.jarvis_extras_hour_value, nightStart),
                        onClick = {
                            nightStart = (nightStart + 1) % 24
                            ExtrasPrefs.setInt(context, ExtrasPrefs.NIGHT_START_HOUR, nightStart)
                        }
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.jarvis_extras_day_theme),
                        subtitle = null,
                        value = dayTheme.displayName,
                        onClick = {
                            dayTheme = AppTheme.entries[
                                (dayTheme.ordinal + 1) % AppTheme.entries.size
                            ]
                            ExtrasPrefs.setString(context, ExtrasPrefs.DAY_THEME, dayTheme.name)
                        }
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.jarvis_extras_night_theme),
                        subtitle = null,
                        value = nightTheme.displayName,
                        onClick = {
                            nightTheme = AppTheme.entries[
                                (nightTheme.ordinal + 1) % AppTheme.entries.size
                            ]
                            ExtrasPrefs.setString(context, ExtrasPrefs.NIGHT_THEME, nightTheme.name)
                        }
                    )
                }
            }
        }
        item {
            SettingsGroupCard(modifier = Modifier.fillMaxWidth()) {
                SettingsToggleRow(
                    title = stringResource(R.string.jarvis_extras_premiere),
                    subtitle = stringResource(R.string.jarvis_extras_premiere_sub),
                    checked = premiere,
                    onToggle = {
                        premiere = !premiere
                        ExtrasPrefs.setBoolean(
                            context, ExtrasPrefs.PREMIERE_NOTIFICATIONS, premiere
                        )
                        if (premiere && Build.VERSION.SDK_INT >= 33 &&
                            !PremiereNotifications.canNotify(context)
                        ) {
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                )
                if (premiere) {
                    SettingsActionRow(
                        title = stringResource(R.string.jarvis_extras_premiere_lead),
                        subtitle = null,
                        value = stringResource(
                            R.string.jarvis_extras_premiere_lead_value, premiereLead
                        ),
                        onClick = {
                            premiereLead = when (premiereLead) {
                                0 -> 1; 1 -> 3; 3 -> 6; 6 -> 12; 12 -> 24; else -> 0
                            }
                            ExtrasPrefs.setInt(
                                context, ExtrasPrefs.PREMIERE_LEAD_HOURS, premiereLead
                            )
                        }
                    )
                }
            }
        }
        item {
            SettingsGroupCard(
                modifier = Modifier.fillMaxWidth(),
                title = stringResource(R.string.jarvis_extras_storage),
                subtitle = stringResource(R.string.jarvis_extras_storage_sub)
            ) {
                val s = storage
                if (s != null) {
                    SettingsActionRow(
                        title = stringResource(R.string.jarvis_extras_storage_app),
                        subtitle = null, value = StorageUsage.label(s.appTotalBytes),
                        onClick = {
                            scope.launch {
                                storage = withContext(Dispatchers.IO) {
                                    StorageUsage.snapshot(context)
                                }
                            }
                        }
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.jarvis_extras_storage_external),
                        subtitle = null, value = StorageUsage.label(s.externalFilesBytes),
                        onClick = {}
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.jarvis_extras_storage_files),
                        subtitle = null, value = StorageUsage.label(s.appFilesBytes),
                        onClick = {}
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.jarvis_extras_storage_cache),
                        subtitle = null, value = StorageUsage.label(s.cacheBytes),
                        onClick = {}
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.jarvis_extras_storage_free),
                        subtitle = null,
                        value = StorageUsage.label(s.deviceFreeBytes) + " / " +
                            StorageUsage.label(s.deviceTotalBytes),
                        onClick = {}
                    )
                }
            }
        }
        item {
            SettingsGroupCard(
                modifier = Modifier.fillMaxWidth(),
                title = stringResource(R.string.jarvis_extras_backup),
                subtitle = stringResource(R.string.jarvis_extras_backup_sub)
            ) {
                SettingsActionRow(
                    title = stringResource(R.string.jarvis_extras_backup_export),
                    subtitle = status, value = null,
                    onClick = { exportLauncher.launch(ExtrasBackup.FILE_NAME) }
                )
                SettingsActionRow(
                    title = stringResource(R.string.jarvis_extras_backup_import),
                    subtitle = null, value = null,
                    onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) }
                )
            }
        }
        item {
            // Assistant voice: male Jarvis by default, pitch/rate tuning, test.
            var voiceMode by remember {
                mutableStateOf(com.nuvio.tv.jarvis.voice.JarvisVoice.mode(context))
            }
            var voicePitch by remember {
                mutableStateOf(com.nuvio.tv.jarvis.voice.JarvisVoice.pitch(context))
            }
            var voiceRate by remember {
                mutableStateOf(com.nuvio.tv.jarvis.voice.JarvisVoice.rate(context))
            }
            val sampleText = stringResource(R.string.jarvis_voice_sample)
            // What the device engine really offers (male sk voice or fallback).
            var voiceStatus by remember { mutableStateOf<String?>(null) }
            val voiceFoundText = stringResource(R.string.jarvis_voice_found)
            val voiceFallbackText = stringResource(R.string.jarvis_voice_fallback_active)
            val voiceTestFailedText = stringResource(R.string.jarvis_voice_test_failed)
            val voiceGoogleOnlyText = stringResource(R.string.jarvis_voice_google_only)
            LaunchedEffect(voiceMode) {
                com.nuvio.tv.jarvis.voice.JarvisVoice.probe(
                    context, com.nuvio.tv.jarvis.voice.voiceLanguageTag()
                ) { applied, unavailable ->
                    voiceStatus = when {
                        unavailable != null -> voiceGoogleOnlyText
                        applied?.voiceName != null -> "$voiceFoundText ${applied.voiceName}"
                        applied != null && !applied.maleFound -> voiceFallbackText
                        else -> null
                    }
                }
            }
            SettingsGroupCard(
                modifier = Modifier.fillMaxWidth(),
                title = stringResource(R.string.jarvis_voice_settings_title),
                subtitle = stringResource(R.string.jarvis_voice_settings_sub)
            ) {
                SettingsActionRow(
                    title = stringResource(R.string.jarvis_voice_choice),
                    subtitle = null,
                    value = stringResource(
                        when (voiceMode) {
                            com.nuvio.tv.jarvis.voice.JarvisVoiceMode.JARVIS_MALE ->
                                R.string.jarvis_voice_male
                            com.nuvio.tv.jarvis.voice.JarvisVoiceMode.FEMALE ->
                                R.string.jarvis_voice_female
                            com.nuvio.tv.jarvis.voice.JarvisVoiceMode.DEVICE_DEFAULT ->
                                R.string.jarvis_voice_default
                        }
                    ),
                    onClick = {
                        val modes = com.nuvio.tv.jarvis.voice.JarvisVoiceMode.entries
                        voiceMode = modes[(voiceMode.ordinal + 1) % modes.size]
                        com.nuvio.tv.jarvis.voice.JarvisVoice.setMode(context, voiceMode)
                    }
                )
                SettingsActionRow(
                    title = stringResource(R.string.jarvis_voice_pitch),
                    subtitle = null,
                    value = "%.2f".format(voicePitch),
                    onClick = {
                        voicePitch = when {
                            voicePitch < 0.8f -> 0.85f
                            voicePitch < 0.9f -> 0.95f
                            voicePitch < 1.0f -> 1.0f
                            voicePitch < 1.1f -> 1.1f
                            else -> 0.75f
                        }
                        com.nuvio.tv.jarvis.voice.JarvisVoice.setPitch(context, voicePitch)
                    }
                )
                SettingsActionRow(
                    title = stringResource(R.string.jarvis_voice_rate),
                    subtitle = null,
                    value = "%.2f".format(voiceRate),
                    onClick = {
                        voiceRate = when {
                            voiceRate < 0.9f -> 0.95f
                            voiceRate < 1.0f -> 1.0f
                            voiceRate < 1.1f -> 1.1f
                            voiceRate < 1.2f -> 1.2f
                            else -> 0.85f
                        }
                        com.nuvio.tv.jarvis.voice.JarvisVoice.setRate(context, voiceRate)
                    }
                )
                SettingsActionRow(
                    title = stringResource(R.string.jarvis_voice_test),
                    subtitle = voiceStatus, value = null,
                    onClick = {
                        com.nuvio.tv.jarvis.voice.JarvisVoice.speakSample(
                            context, sampleText,
                            com.nuvio.tv.jarvis.voice.voiceLanguageTag()
                        ) { spoken, applied, unavailable ->
                            voiceStatus = when {
                                unavailable != null -> voiceGoogleOnlyText
                                !spoken -> voiceTestFailedText
                                applied?.voiceName != null ->
                                    "$voiceFoundText ${applied.voiceName}"
                                applied != null && !applied.maleFound -> voiceFallbackText
                                else -> voiceStatus
                            }
                        }
                    }
                )
                SettingsActionRow(
                    title = stringResource(R.string.jarvis_voice_open_tts_settings),
                    subtitle = stringResource(R.string.jarvis_voice_open_tts_settings_sub),
                    value = null,
                    onClick = {
                        // Download a male Slovak voice in the system TTS settings.
                        val intents = listOf(
                            android.content.Intent("com.android.settings.TTS_SETTINGS"),
                            android.content.Intent(
                                android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA
                            ),
                            android.content.Intent(android.provider.Settings.ACTION_SETTINGS)
                        )
                        intents.any { intent ->
                            runCatching {
                                context.startActivity(
                                    intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }.isSuccess
                        }
                    }
                )
                SettingsNote(stringResource(R.string.jarvis_voice_fallback_note))
            }
        }
        item {
            SettingsGroupCard(
                modifier = Modifier.fillMaxWidth(),
                title = stringResource(R.string.jarvis_extras_ai),
                subtitle = stringResource(R.string.jarvis_extras_ai_sub)
            ) {
                SettingsActionRow(
                    title = stringResource(R.string.jarvis_extras_ai_provider),
                    subtitle = null, value = aiProvider.displayName,
                    onClick = {
                        aiProvider = AiProvider.entries[
                            (aiProvider.ordinal + 1) % AiProvider.entries.size
                        ]
                        AiAssistantStore.setProvider(context, aiProvider)
                        aiConsent = AiAssistantStore.hasConsent(context)
                    }
                )
                SettingsActionRow(
                    title = stringResource(R.string.jarvis_extras_ai_enter),
                    subtitle = stringResource(
                        if (aiHasKey) R.string.jarvis_extras_ai_key_saved
                        else R.string.jarvis_extras_ai_key_none
                    ),
                    value = null,
                    onClick = { showKeyDialog = true }
                )
                if (aiHasKey) {
                    SettingsActionRow(
                        title = stringResource(R.string.jarvis_extras_ai_clear),
                        subtitle = null, value = null,
                        onClick = {
                            AiAssistantStore.clearKey(context)
                            aiHasKey = false
                            aiConsent = false
                        }
                    )
                }
                SettingsToggleRow(
                    title = stringResource(R.string.jarvis_extras_ai_consent),
                    subtitle = null,
                    checked = aiConsent,
                    onToggle = {
                        aiConsent = !aiConsent
                        if (aiConsent) AiAssistantStore.recordConsent(context)
                        else AiAssistantStore.revokeConsent(context)
                    }
                )
                SettingsNote(stringResource(R.string.jarvis_extras_ai_consent_note))
                SettingsActionRow(
                    title = stringResource(R.string.jarvis_extras_ai_ask),
                    subtitle = null, value = null,
                    onClick = { showAskDialog = true }
                )
                aiAnswer?.let { SettingsNote(it) }
            }
        }
    }
}
