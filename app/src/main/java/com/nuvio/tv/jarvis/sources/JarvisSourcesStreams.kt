package com.nuvio.tv.jarvis.sources

import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamBehaviorHints
import com.nuvio.tv.jarvis.accounts.AccountKind
import com.nuvio.tv.jarvis.accounts.AccountServices
import com.nuvio.tv.jarvis.accounts.SecureAccountStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Adds the user's CZ/SK sources to the stream list, next to addon streams.
 *
 * Only sources the user connected in Settings → Účty take part, so no
 * unexpected traffic or rows appear for everyone else. Webshare.cz results
 * are real streams (quality/dubbing labels from the file name; direct link
 * resolved for the best few, the rest open the file page). Kra.sk /
 * SKTorrent / Torrent.sk / Hellspy publish no usable API, so each
 * contributes one honest search-link entry that opens its web search —
 * never a fake stream. Nokturno/Luna are addon servers the user runs
 * themselves; once their manifest is installed their catalogs/streams
 * arrive through the normal addon system, so they add no row here. The
 * public Luna Webshare folder is listed for browsing in Settings → Účty;
 * if it ever holds video files matching the title and Luna is connected,
 * those files are offered here like other Webshare results.
 * A failure or timeout here never blocks or breaks the addon streams:
 * the extra flow emits empty first and is bounded by [TIMEOUT_MS].
 */
@Singleton
class JarvisSourcesStreams @Inject constructor(
    private val store: SecureAccountStore,
    private val webshare: WebshareClient
) {
    fun withJarvisSources(
        source: Flow<NetworkResult<List<AddonStreams>>>,
        title: String,
        year: String?,
        season: Int?,
        episode: Int?
    ): Flow<NetworkResult<List<AddonStreams>>> {
        if (title.isBlank() || connectedSourceIds().isEmpty()) return source
        val query = JarvisSourceLabels.searchQuery(title, year, season, episode)
        val extra = flow {
            emit(emptyList<AddonStreams>())
            val groups = withTimeoutOrNull(TIMEOUT_MS) {
                runCatching { loadGroups(query, title) }.getOrDefault(emptyList())
            }.orEmpty()
            if (groups.isNotEmpty()) emit(groups)
        }
        return flow {
            emitAll(
                combine(source, extra) { result, groups ->
                    when {
                        groups.isEmpty() -> result
                        result is NetworkResult.Success ->
                            NetworkResult.Success(result.data + groups)
                        result is NetworkResult.Error -> NetworkResult.Success(groups)
                        else -> result
                    }
                }
            )
        }
    }

    private fun connectedSourceIds(): List<String> =
        AccountServices.sources
            .filter { service -> service.fields.all { store.has(service.id, it.key) } }
            .map { it.id }

    private suspend fun loadGroups(query: String, title: String): List<AddonStreams> {
        val connected = connectedSourceIds()
        val groups = mutableListOf<AddonStreams>()
        if ("webshare" in connected) {
            webshareGroup(query)?.let(groups::add)
        }
        if ("luna" in connected) {
            lunaFolderGroup(title)?.let(groups::add)
        }
        for (service in AccountServices.sources) {
            // Only link-only sources get a web-search row. Webshare returns
            // real streams above; Nokturno/Luna arrive via the addon system.
            if (service.kind != AccountKind.SOURCE_LINK || service.id !in connected) continue
            groups += AddonStreams(
                addonName = service.name,
                addonLogo = null,
                streams = listOf(
                    Stream(
                        name = "${service.name} – hľadať na webe",
                        title = query,
                        description = "Bez verejného API: otvorí hľadanie „$query“ na ${service.name} " +
                            "(prihlásenie vlastným účtom prebehne na webe).",
                        url = null,
                        ytId = null,
                        infoHash = null,
                        fileIdx = null,
                        externalUrl = JarvisSourceLabels.webSearchUrl(service.id, query),
                        behaviorHints = null,
                        addonName = service.name,
                        addonLogo = null
                    )
                )
            )
        }
        return groups
    }

    private suspend fun webshareGroup(query: String): AddonStreams? {
        val files = webshare.search(query)
        if (files.isEmpty()) {
            // Search failed or found nothing: still offer the web search link
            // instead of silently pretending the source does not exist.
            return AddonStreams(
                addonName = "Webshare.cz",
                addonLogo = null,
                streams = listOf(
                    Stream(
                        name = "Webshare.cz – hľadať na webe",
                        title = query,
                        description = "Hľadanie cez API nič nevrátilo; otvorí hľadanie „$query“ na Webshare.cz.",
                        url = null,
                        ytId = null,
                        infoHash = null,
                        fileIdx = null,
                        externalUrl = JarvisSourceLabels.webSearchUrl("webshare", query),
                        behaviorHints = null,
                        addonName = "Webshare.cz",
                        addonLogo = null
                    )
                )
            )
        }
        return AddonStreams(
            addonName = "Webshare.cz",
            addonLogo = null,
            streams = webshareStreams("Webshare.cz", files)
        )
    }

    /**
     * Video files from the public Luna Webshare folder matching the title.
     * The folder currently holds Luna app builds, not videos, so this is
     * normally empty and adds no row; browsing it lives in Settings → Účty.
     */
    private suspend fun lunaFolderGroup(title: String): AddonStreams? {
        val folder = runCatching { webshare.folder(WebshareFolder.LUNA_IDENT) }
            .getOrNull() ?: return null
        val matches = folder.matchingVideos(title)
        if (matches.isEmpty()) return null
        val name = folder.name?.let { "Webshare priečinok – $it" } ?: "Webshare priečinok"
        return AddonStreams(
            addonName = name,
            addonLogo = null,
            streams = webshareStreams(name, matches)
        )
    }

    private suspend fun webshareStreams(
        sourceName: String,
        files: List<WebshareFile>
    ): List<Stream> {
        val ranked = files.sortedWith(
            compareByDescending<WebshareFile> {
                JarvisSourceLabels.labelsFor(it.name).qualityValue
            }.thenByDescending { it.sizeBytes }
        ).take(MAX_RESULTS)
        return ranked.mapIndexed { index, file ->
            val labels = JarvisSourceLabels.labelsFor(file.name)
            // Direct links only for the best few: each one is an API call
            // against the user's account and the service's limits.
            val directUrl = if (index < MAX_DIRECT_LINKS) {
                runCatching { webshare.fileLink(file.ident) }.getOrNull()
            } else {
                null
            }
            val size = JarvisSourceLabels.humanSize(file.sizeBytes)
            Stream(
                name = listOf(sourceName, labels.display().ifBlank { null }, size.ifBlank { null })
                    .filterNotNull().joinToString(" · "),
                title = file.name,
                description = listOf(
                    labels.display().ifBlank { null },
                    size.ifBlank { null },
                    if (directUrl == null) "otvorí stránku súboru na Webshare.cz" else null
                ).filterNotNull().joinToString(" · ").ifBlank { null },
                url = directUrl,
                ytId = null,
                infoHash = null,
                fileIdx = null,
                externalUrl = if (directUrl == null) {
                    "https://webshare.cz/#/file/${file.ident}/"
                } else {
                    null
                },
                behaviorHints = StreamBehaviorHints(
                    notWebReady = null,
                    bingeGroup = null,
                    countryWhitelist = null,
                    proxyHeaders = null,
                    filename = file.name,
                    videoSize = file.sizeBytes.takeIf { it > 0 }
                ),
                addonName = sourceName,
                addonLogo = null,
                quality = labels.quality,
                qualityValue = labels.qualityValue
            )
        }
    }

    private companion object {
        const val TIMEOUT_MS = 20_000L
        const val MAX_RESULTS = 15
        const val MAX_DIRECT_LINKS = 6
    }
}
