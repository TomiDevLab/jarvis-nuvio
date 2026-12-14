@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.debrid.DebridProviders
import com.nuvio.tv.data.local.DebridSettingsDataStore
import com.nuvio.tv.data.mediaserver.ServerConnection
import com.nuvio.tv.domain.model.AuthState
import com.nuvio.tv.domain.model.DebridSettings
import com.nuvio.tv.jarvis.accounts.AccountKind
import com.nuvio.tv.jarvis.accounts.AccountService
import com.nuvio.tv.jarvis.accounts.AccountServices
import com.nuvio.tv.jarvis.accounts.MusicAccounts
import com.nuvio.tv.jarvis.accounts.SecureAccountStore
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.jarvis.addons.JarvisAddonUrl
import com.nuvio.tv.jarvis.sources.WebshareClient
import com.nuvio.tv.jarvis.sources.JarvisSourceLabels
import com.nuvio.tv.jarvis.sources.WebshareFolder
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Settings → Účty: one page with the connected state of every account the
 * user asked for, plus the CZ/SK stream sources. Existing integrations
 * (Trakt, Simkl, Real-Debrid, Premiumize, Jellyfin, Plex, Nuvio, and the
 * Music sign-ins YouTube / YouTube Music / Spotify) expose their real
 * state and flows here instead of being duplicated; the rest
 * use encrypted-on-device token/credential entry or an honest link-only
 * limit note (see AccountServices). Nothing is synced or bundled.
 */
@HiltViewModel
class AccountsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val store: SecureAccountStore,
    private val webshare: WebshareClient,
    private val addonRepository: AddonRepository,
    private val debridSettings: DebridSettingsDataStore,
    private val authManager: AuthManager
) : ViewModel() {
    val storeVersion: StateFlow<Long> = store.version
    val debrid: StateFlow<DebridSettings?> = MutableStateFlow<DebridSettings?>(null).also { flow ->
        viewModelScope.launch { debridSettings.settings.collect { flow.value = it } }
    }
    val authState: StateFlow<AuthState> = authManager.authState

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    /**
     * Loads the real Music sign-in state (YouTube / YouTube Music / Spotify)
     * and deletes the unused token copies an earlier version of this page
     * stored for them — the connection now lives in Music, so nothing
     * credential-shaped for these three stays in the token store.
     */
    fun ensureMusicAccounts() {
        MusicAccounts.ensureState(context)
        val legacy = MusicAccounts.serviceIds.filter { store.has(it, "token") }
        if (legacy.isNotEmpty()) {
            legacy.forEach { store.clearService(it) }
            _status.value = "Staré nepoužívané tokeny (YouTube, YouTube Music, " +
                "Spotify) boli zmazané zo zariadenia; prihlásenie je teraz v Music."
        }
    }

    fun isStored(service: AccountService): Boolean =
        service.fields.isNotEmpty() && service.fields.all { store.has(service.id, it.key) }

    fun storedValue(serviceId: String, field: String): String =
        store.get("$serviceId.$field").orEmpty()

    fun save(service: AccountService, values: Map<String, String>) {
        values.forEach { (field, value) ->
            if (value.isNotBlank()) store.put("${service.id}.$field", value.trim())
        }
        if (service.kind == AccountKind.ADDON_MANIFEST) {
            val manifestUrl = store.get("${service.id}.manifest_url").orEmpty()
            val baseUrl = JarvisAddonUrl.normalize(manifestUrl)
            if (baseUrl == null) {
                _status.value = "${service.name}: manifest odkaz nie je platná URL."
            } else {
                _status.value = "${service.name}: inštalujem addon…"
                viewModelScope.launch {
                    when (val result = addonRepository.fetchAddon(baseUrl)) {
                        is NetworkResult.Success -> {
                            addonRepository.addAddon(baseUrl)
                            _status.value = "${service.name}: addon nainštalovaný " +
                                "(${result.data.displayName}). Katalógy/streamy nájdeš " +
                                "v Addonoch a na Home."
                        }
                        is NetworkResult.Error ->
                            _status.value = "${service.name}: addon sa nepodarilo " +
                                "načítať (${result.message}). Skontroluj, či tvoja " +
                                "aplikácia beží a manifest odkaz sedí; odkaz zostáva " +
                                "uložený šifrovane v zariadení."
                        NetworkResult.Loading -> Unit
                    }
                }
            }
        } else if (service.id == "webshare") {
            _status.value = "Prihlasujem do Webshare.cz…"
            viewModelScope.launch {
                val error = webshare.login()
                _status.value = error ?: "Webshare.cz: prihlásené vlastným účtom."
            }
        } else {
            _status.value = "${service.name}: uložené šifrovane v zariadení."
        }
    }

    fun disconnect(service: AccountService) {
        when (service.id) {
            "webshare" -> {
                webshare.logout()
                store.clearService(service.id)
            }
            "realdebrid" -> viewModelScope.launch {
                debridSettings.setProviderApiKey(DebridProviders.REAL_DEBRID_ID, "")
            }
            "premiumize" -> viewModelScope.launch {
                debridSettings.setProviderApiKey(DebridProviders.PREMIUMIZE_ID, "")
            }
            "nuvio" -> viewModelScope.launch { authManager.signOut() }
            "spotify" -> {
                MusicAccounts.disconnectSpotify(context)
                store.clearService(service.id)
            }
            "youtube_music", "youtube" -> {
                MusicAccounts.disconnectYouTubeMusic()
                // The Google account is shared: clear both rows' leftovers.
                store.clearService("youtube_music")
                store.clearService("youtube")
            }
            else -> {
                if (service.kind == AccountKind.ADDON_MANIFEST) {
                    JarvisAddonUrl.normalize(
                        store.get("${service.id}.manifest_url").orEmpty()
                    )?.let { baseUrl ->
                        viewModelScope.launch { addonRepository.removeAddon(baseUrl) }
                    }
                }
                store.clearService(service.id)
            }
        }
        _status.value = when (service.id) {
            "youtube" -> "Google účet odhlásený a zmazaný zo zariadenia " +
                "(platí aj pre YouTube Music)."
            "youtube_music" -> if (MusicAccounts.youtubeMusicSignedIn.value) {
                "Aktívny účet zmazaný zo zariadenia; Music prepla na ďalší uložený účet."
            } else {
                "YouTube Music: odpojené, údaje z zariadenia zmazané."
            }
            else -> "${service.name}: odpojené, údaje z zariadenia zmazané."
        }
    }

    /** Public Luna Webshare folder listing (no login needed, cached). */
    suspend fun lunaFolder(): WebshareFolder? =
        runCatching { webshare.folder(WebshareFolder.LUNA_IDENT) }.getOrNull()

    fun saveDebridKey(serviceId: String, key: String) {
        val providerId = when (serviceId) {
            "realdebrid" -> DebridProviders.REAL_DEBRID_ID
            "premiumize" -> DebridProviders.PREMIUMIZE_ID
            else -> return
        }
        viewModelScope.launch { debridSettings.setProviderApiKey(providerId, key.trim()) }
        _status.value = "API kľúč uložený v zariadení."
    }
}

@Composable
internal fun AccountsSettingsContent(
    initialFocusRequester: FocusRequester?,
    onNavigateToAuthQrSignIn: () -> Unit,
    viewModel: AccountsViewModel = hiltViewModel(),
    traktViewModel: TraktViewModel = hiltViewModel(),
    simklViewModel: SimklSettingsViewModel = hiltViewModel(),
    mediaServersViewModel: MediaServersViewModel = hiltViewModel()
) {
    // Re-read encrypted-store state after every save/disconnect.
    val storeVersion by viewModel.storeVersion.collectAsStateWithLifecycle()
    val debrid by viewModel.debrid.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val traktState by traktViewModel.uiState.collectAsStateWithLifecycle()
    val simklState by simklViewModel.uiState.collectAsStateWithLifecycle()
    val serversState by mediaServersViewModel.uiState.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val ytmSignedIn by MusicAccounts.youtubeMusicSignedIn.collectAsStateWithLifecycle()
    val ytmAccount by MusicAccounts.youtubeMusicAccount.collectAsStateWithLifecycle()
    val spotifyConnected by MusicAccounts.spotifyConnected.collectAsStateWithLifecycle()
    val spotifyProblem by MusicAccounts.spotifyProblem.collectAsStateWithLifecycle()

    // Returning from the Google/Spotify sign-in page must show the new state.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.ensureMusicAccounts()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var selected by remember { mutableStateOf<AccountService?>(null) }
    var serverSignIn by remember { mutableStateOf<ServerSignInRequest?>(null) }

    fun connected(service: AccountService): Boolean? = when (service.id) {
        "trakt" -> traktState.mode == TraktConnectionMode.CONNECTED
        "simkl" -> simklState.mode.name == "CONNECTED"
        "realdebrid" -> !debrid?.realDebridApiKey.isNullOrBlank()
        "premiumize" -> !debrid?.premiumizeApiKey.isNullOrBlank()
        "jellyfin", "plex" -> serversState.connections.any { it.providerId == service.id }
        "nuvio" -> authState is AuthState.FullAccount
        "spotify" -> spotifyConnected
        "youtube_music", "youtube" -> ytmSignedIn
        else -> if (service.kind == AccountKind.LINK_ONLY) null else viewModel.isStored(service)
    }

    fun detail(service: AccountService): String = when (service.id) {
        "trakt" -> traktState.username?.let { "Prihlásený ako $it" } ?: service.limitNoteSk
        "simkl" -> simklState.username?.let { "Prihlásený ako $it" } ?: service.limitNoteSk
        "jellyfin", "plex" -> serversState.connections
            .filter { it.providerId == service.id }
            .takeIf { it.isNotEmpty() }
            ?.joinToString { "${it.name} (${it.userName})" }
            ?: service.limitNoteSk
        "nuvio" -> (authState as? AuthState.FullAccount)?.email ?: service.limitNoteSk
        "spotify" -> if (spotifyConnected) {
            "Pripojené v Music (playlisty a Canvas)"
        } else {
            if (spotifyProblem != null) {
                "Odpojené: Spotify prihlásenie už neplatí, pripoj účet znova."
            } else {
                service.limitNoteSk
            }
        }
        "youtube_music" -> ytmAccount?.let {
            "Prihlásený ako ${it.name}" + if (it.email.isNotBlank()) " (${it.email})" else ""
        } ?: service.limitNoteSk
        "youtube" -> if (ytmSignedIn) {
            "Google účet pripojený v Music" +
                (ytmAccount?.name?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") +
                "; modul YouTube funguje bez účtu"
        } else {
            service.limitNoteSk
        }
        else -> service.limitNoteSk
    }

    // Reading storeVersion subscribes this page to encrypted-store writes,
    // so connected states refresh after save/disconnect.
    val storeRefreshKey = storeVersion
    check(storeRefreshKey >= 0)

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SettingsDetailHeader(
            title = "Účty",
            subtitle = "Vlastné účty a zdroje. Údaje a tokeny zostávajú šifrovane len " +
                "v tomto zariadení (Keystore), nikdy sa nesynchronizujú ani nepribaľujú."
        )
        status?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = JarvisTextPrimary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
        SettingsGroupCard(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            val listState = rememberLazyListState()
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    // Bottom room so the last card can scroll clear of the floating head (TV).
                    contentPadding = PaddingValues(bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item(key = "accounts_sources_label") {
                        ServerSectionLabel("Zdroje streamov (CZ/SK)")
                    }
                    items(AccountServices.sources, key = { "source_${it.id}" }) { service ->
                        AccountRow(
                            service = service,
                            connected = connected(service),
                            detail = detail(service),
                            icon = Icons.Default.CloudDownload,
                            modifier = if (service == AccountServices.sources.first()) {
                                initialFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier
                            } else {
                                Modifier
                            },
                            onClick = { selected = service }
                        )
                    }
                    item(key = "accounts_label") { ServerSectionLabel("Účty a služby") }
                    items(AccountServices.accounts, key = { "account_${it.id}" }) { service ->
                        AccountRow(
                            service = service,
                            connected = connected(service),
                            detail = detail(service),
                            icon = if (service.kind == AccountKind.LINK_ONLY) {
                                Icons.Default.Link
                            } else {
                                Icons.Default.Person
                            },
                            onClick = { selected = service }
                        )
                    }
                }
                SettingsVerticalScrollIndicators(state = listState)
            }
        }
    }

    selected?.let { service ->
        AccountDialog(
            service = service,
            connected = connected(service),
            viewModel = viewModel,
            traktState = traktState,
            simklState = simklState,
            serverConnections = serversState.connections.filter { it.providerId == service.id },
            onTraktConnect = { traktViewModel.onConnectClick() },
            onTraktDisconnect = { traktViewModel.onDisconnectClick() },
            onSimklConnect = { simklViewModel.onConnect() },
            onSimklDisconnect = { simklViewModel.onDisconnect() },
            onServerConnect = {
                val provider = mediaServersViewModel.providers.firstOrNull { it.id == service.id }
                if (provider != null) {
                    selected = null
                    serverSignIn = ServerSignInRequest(provider)
                }
            },
            onServerDisconnect = {
                serversState.connections
                    .filter { it.providerId == service.id }
                    .forEach { mediaServersViewModel.remove(it.id) }
            },
            onNuvioConnect = {
                selected = null
                onNavigateToAuthQrSignIn()
            },
            onDismiss = { selected = null }
        )
    }

    serverSignIn?.let { request ->
        ServerSignInRoute(
            request = request,
            viewModel = mediaServersViewModel,
            onConnected = { serverSignIn = null },
            onDismiss = { serverSignIn = null }
        )
    }
}

@Composable
private fun AccountRow(
    service: AccountService,
    connected: Boolean?,
    detail: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    SettingsActionRow(
        title = service.name,
        subtitle = detail,
        value = when (connected) {
            true -> "Pripojené"
            false -> "Nepripojené"
            null -> "Len odkaz"
        },
        onClick = onClick,
        leadingIcon = icon,
        modifier = modifier
    )
}

@Composable
private fun AccountDialog(
    service: AccountService,
    connected: Boolean?,
    viewModel: AccountsViewModel,
    traktState: TraktUiState,
    simklState: SimklSettingsUiState,
    serverConnections: List<ServerConnection>,
    onTraktConnect: () -> Unit,
    onTraktDisconnect: () -> Unit,
    onSimklConnect: () -> Unit,
    onSimklDisconnect: () -> Unit,
    onServerConnect: () -> Unit,
    onServerDisconnect: () -> Unit,
    onNuvioConnect: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    fun openWeb() {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(service.connectUrl)))
        }
    }
    val values = remember(service.id) {
        service.fields.associate { field ->
            field.key to mutableStateOf(
                if (field.secret) "" else viewModel.storedValue(service.id, field.key)
            )
        }
    }
    var debridKey by remember(service.id) { mutableStateOf("") }

    NuvioDialog(
        onDismiss = onDismiss,
        title = service.name,
        subtitle = when (connected) {
            true -> "Pripojené"
            false -> "Nepripojené"
            null -> "Len odkaz na oficiálny web"
        },
        width = 560.dp,
        suppressFirstKeyUp = false
    ) {
        Text(
            text = service.limitNoteSk,
            style = MaterialTheme.typography.bodyMedium,
            color = JarvisTextSecondary
        )

        when {
            service.id in MusicAccounts.serviceIds -> {
                SettingsDialogActionRow {
                    SettingsDialogActionButton(text = "Otvoriť web", onClick = { openWeb() })
                    if (connected == true) {
                        SettingsDialogActionButton(
                            text = if (service.id == "youtube") {
                                "Odhlásiť Google účet"
                            } else {
                                "Odpojiť"
                            },
                            onClick = { viewModel.disconnect(service); onDismiss() }
                        )
                    }
                    SettingsDialogActionButton(
                        text = when (service.id) {
                            "spotify" -> if (connected == true) {
                                "Prihlásiť iný účet"
                            } else {
                                "Pripojiť Spotify"
                            }
                            "youtube" -> if (connected == true) {
                                "Prihlásiť iný Google účet"
                            } else {
                                "Prihlásiť Google účet"
                            }
                            else -> if (connected == true) {
                                "Prihlásiť iný účet"
                            } else {
                                "Prihlásiť sa cez Google"
                            }
                        },
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    if (service.id == "spotify") {
                                        MusicAccounts.spotifyConnectIntent(context)
                                    } else {
                                        MusicAccounts.youtubeMusicSignInIntent(context)
                                    }
                                )
                            }
                            onDismiss()
                        },
                        primary = true
                    )
                }
            }
            service.id == "trakt" -> {
                if (traktState.mode == TraktConnectionMode.AWAITING_APPROVAL) {
                    Text(
                        text = "Otvor ${traktState.verificationUrl ?: "trakt.tv/activate"} " +
                            "a zadaj kód: ${traktState.deviceUserCode ?: "…"}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = JarvisTextPrimary
                    )
                }
                traktState.errorMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.Error)
                }
                SettingsDialogActionRow {
                    SettingsDialogActionButton(text = "Otvoriť web", onClick = { openWeb() })
                    if (connected == true) {
                        SettingsDialogActionButton(
                            text = "Odpojiť",
                            onClick = { onTraktDisconnect(); onDismiss() }
                        )
                    } else {
                        SettingsDialogActionButton(
                            text = "Pripojiť",
                            onClick = onTraktConnect,
                            primary = true
                        )
                    }
                }
            }
            service.id == "simkl" -> {
                if (simklState.userCode != null) {
                    Text(
                        text = "Otvor ${simklState.verificationUri ?: "simkl.com"} " +
                            "a zadaj kód: ${simklState.userCode}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = JarvisTextPrimary
                    )
                }
                simklState.errorMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.Error)
                }
                SettingsDialogActionRow {
                    SettingsDialogActionButton(text = "Otvoriť web", onClick = { openWeb() })
                    if (connected == true) {
                        SettingsDialogActionButton(
                            text = "Odpojiť",
                            onClick = { onSimklDisconnect(); onDismiss() }
                        )
                    } else {
                        SettingsDialogActionButton(
                            text = "Pripojiť",
                            onClick = onSimklConnect,
                            primary = true
                        )
                    }
                }
            }
            service.id == "jellyfin" || service.id == "plex" -> {
                serverConnections.forEach { connection ->
                    Text(
                        text = "${connection.name} · ${connection.address} · ${connection.userName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = JarvisTextPrimary
                    )
                }
                SettingsDialogActionRow {
                    SettingsDialogActionButton(text = "Otvoriť web", onClick = { openWeb() })
                    if (connected == true) {
                        SettingsDialogActionButton(
                            text = "Odpojiť",
                            onClick = { onServerDisconnect(); onDismiss() }
                        )
                    }
                    SettingsDialogActionButton(
                        text = "Pripojiť server",
                        onClick = onServerConnect,
                        primary = true
                    )
                }
            }
            service.id == "nuvio" -> {
                SettingsDialogActionRow {
                    SettingsDialogActionButton(text = "Otvoriť web", onClick = { openWeb() })
                    if (connected == true) {
                        SettingsDialogActionButton(
                            text = "Odhlásiť",
                            onClick = { viewModel.disconnect(service); onDismiss() }
                        )
                    } else {
                        SettingsDialogActionButton(
                            text = "Prihlásiť",
                            onClick = onNuvioConnect,
                            primary = true
                        )
                    }
                }
            }
            service.id == "realdebrid" || service.id == "premiumize" -> {
                AccountTextField(
                    label = if (connected == true) "Nový API kľúč (nahradí uložený)" else "API kľúč",
                    value = debridKey,
                    secret = true,
                    onValueChange = { debridKey = it }
                )
                SettingsDialogActionRow {
                    SettingsDialogActionButton(text = "Otvoriť web", onClick = { openWeb() })
                    if (connected == true) {
                        SettingsDialogActionButton(
                            text = "Odpojiť",
                            onClick = { viewModel.disconnect(service); onDismiss() }
                        )
                    }
                    SettingsDialogActionButton(
                        text = "Uložiť",
                        onClick = {
                            if (debridKey.isNotBlank()) viewModel.saveDebridKey(service.id, debridKey)
                            onDismiss()
                        },
                        primary = true
                    )
                }
            }
            service.kind == AccountKind.LINK_ONLY -> {
                SettingsDialogActionRow {
                    SettingsDialogActionButton(
                        text = "Otvoriť oficiálny web",
                        onClick = { openWeb() },
                        primary = true
                    )
                }
            }
            else -> {
                service.fields.forEach { field ->
                    val state = values.getValue(field.key)
                    AccountTextField(
                        label = if (field.secret && connected == true) {
                            "${field.labelSk} (uložené; vyplň len pri zmene)"
                        } else {
                            field.labelSk
                        },
                        value = state.value,
                        secret = field.secret,
                        onValueChange = { state.value = it }
                    )
                }
                if (service.id == "luna") {
                    LunaFolderBrowser(
                        viewModel = viewModel,
                        onOpenFile = { ident ->
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://webshare.cz/#/file/$ident/")
                                    )
                                )
                            }
                        }
                    )
                }
                SettingsDialogActionRow {
                    SettingsDialogActionButton(text = "Otvoriť web", onClick = { openWeb() })
                    if (connected == true) {
                        SettingsDialogActionButton(
                            text = "Odpojiť",
                            onClick = { viewModel.disconnect(service); onDismiss() }
                        )
                    }
                    SettingsDialogActionButton(
                        text = when {
                            service.id == "webshare" -> "Uložiť a prihlásiť"
                            service.kind == AccountKind.ADDON_MANIFEST ->
                                "Uložiť a nainštalovať addon"
                            else -> "Uložiť"
                        },
                        onClick = {
                            viewModel.save(
                                service,
                                values.mapValues { it.value.value }
                            )
                            onDismiss()
                        },
                        primary = true
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountTextField(
    label: String,
    value: String,
    secret: Boolean,
    onValueChange: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = JarvisTextSecondary
        )
        // Plain island box, not a clickable Card: a tap must reach the
        // text field (focus + keyboard), not be consumed by the wrapper.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(JarvisGlassFillStrong)
                .border(NuvioTheme.spacing.hairline, JarvisGlassBorder, RoundedCornerShape(10.dp))
        ) {
            Box(modifier = Modifier.padding(14.dp)) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (secret) KeyboardType.Password else KeyboardType.Text
                    ),
                    visualTransformation = if (secret) {
                        PasswordVisualTransformation()
                    } else {
                        VisualTransformation.None
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = NuvioTheme.colors.TextPrimary,
                        textDirection = TextDirection.Content
                    ),
                    cursorBrush = SolidColor(NuvioTheme.colors.Primary)
                )
            }
        }
    }
}

/**
 * Browsing/searching the public Luna Webshare folder inside the app.
 * Listing only (name + size, cached, rate-limited in WebshareClient);
 * tapping a file opens its Webshare page — the app never downloads or
 * runs anything from the folder.
 */
@Composable
private fun LunaFolderBrowser(
    viewModel: AccountsViewModel,
    onOpenFile: (String) -> Unit
) {
    var folder by remember { mutableStateOf<WebshareFolder?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        folder = viewModel.lunaFolder()
        loaded = true
    }
    Column(
        modifier = Modifier
            .heightIn(max = 280.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Webshare priečinok" +
                (folder?.name?.let { " – $it" } ?: "") +
                " (verejný, bez prihlásenia)",
            style = MaterialTheme.typography.labelLarge,
            color = JarvisTextSecondary
        )
        when {
            !loaded -> Text(
                text = "Načítavam obsah priečinka…",
                style = MaterialTheme.typography.bodyMedium,
                color = JarvisTextSecondary
            )
            folder == null -> Text(
                text = "Obsah priečinka sa nepodarilo načítať (sieť/Webshare). " +
                    "Priečinok otvoríš tlačidlom Otvoriť web.",
                style = MaterialTheme.typography.bodyMedium,
                color = JarvisTextSecondary
            )
            else -> {
                AccountTextField(
                    label = "Hľadať v priečinku",
                    value = query,
                    secret = false,
                    onValueChange = { query = it }
                )
                val files = folder!!.search(query)
                if (files.isEmpty()) {
                    Text(
                        text = "Nič sa nenašlo.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = JarvisTextSecondary
                    )
                }
                files.forEach { file ->
                    val size = JarvisSourceLabels.humanSize(file.sizeBytes)
                    SettingsDialogActionRow(
                        horizontalAlignment = androidx.compose.ui.Alignment.Start
                    ) {
                        SettingsDialogActionButton(
                            text = file.name + if (size.isNotBlank()) " · $size" else "",
                            onClick = { onOpenFile(file.ident) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
