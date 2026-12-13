package com.nuvio.tv.jarvis.sources

import com.nuvio.tv.jarvis.accounts.SecureAccountStore
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Webshare.cz with the user's own account.
 *
 * Login follows the service's own API flow (salt → sha1(md5crypt(password,
 * salt)) → token `wst`); the token and credentials live only in
 * [SecureAccountStore] (Keystore-encrypted, device-only, never synced).
 * Requests are rate-limited (one API call at a time, minimum interval,
 * short search cache) and time out instead of hanging the stream list.
 * No bundled account or content.
 */
@Singleton
class WebshareClient @Inject constructor(
    private val store: SecureAccountStore,
    baseClient: OkHttpClient
) {
    private val client: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    private val mutex = Mutex()
    private var lastRequestAtMs = 0L
    private val searchCache = mutableMapOf<String, Pair<Long, List<WebshareFile>>>()
    private val folderCache = mutableMapOf<String, Pair<Long, WebshareFolder>>()

    fun hasCredentials(): Boolean =
        store.has(SERVICE, "username") && store.has(SERVICE, "password")

    /** Verifies the stored credentials; returns null on success, else a SK error. */
    suspend fun login(): String? = mutex.withLock {
        val username = store.get("$SERVICE.username")?.trim().orEmpty()
        val password = store.get("$SERVICE.password").orEmpty()
        if (username.isEmpty() || password.isEmpty()) return "Chýba meno alebo heslo."
        val saltXml = post("salt", mapOf("username_or_email" to username))
            ?: return "Webshare neodpovedá (sieť/timeout)."
        val salt = WebshareXml.tag(saltXml, "salt")
            ?: return "Webshare nevrátil salt — skontroluj meno/e-mail."
        val loginXml = post(
            "login",
            mapOf(
                "username_or_email" to username,
                "password" to Md5Crypt.hexDigest("SHA-1", Md5Crypt.crypt(password, salt)),
                "digest" to Md5Crypt.hexDigest("MD5", password),
                "keep_logged_in" to "1"
            )
        ) ?: return "Webshare neodpovedá (sieť/timeout)."
        val token = WebshareXml.tag(loginXml, "token")
        if (!WebshareXml.isOk(loginXml) || token.isNullOrBlank()) {
            return WebshareXml.tag(loginXml, "message")
                ?: "Prihlásenie zlyhalo — skontroluj meno a heslo."
        }
        store.put("$SERVICE.token", token)
        null
    }

    fun logout() {
        store.remove("$SERVICE.token")
    }

    /** Search results (video files first); empty on any failure. */
    suspend fun search(query: String, limit: Int = 25): List<WebshareFile> {
        val cacheKey = query.lowercase()
        synchronized(searchCache) {
            searchCache[cacheKey]?.let { (at, files) ->
                if (System.currentTimeMillis() - at < CACHE_MS) return files
            }
        }
        val files = mutex.withLock { searchLocked(query, limit, retryLogin = true) }
        synchronized(searchCache) {
            searchCache[cacheKey] = System.currentTimeMillis() to files
        }
        return files
    }

    private suspend fun searchLocked(query: String, limit: Int, retryLogin: Boolean): List<WebshareFile> {
        var token = store.get("$SERVICE.token")
        if (token.isNullOrBlank() && hasCredentials()) {
            loginLocked()
            token = store.get("$SERVICE.token")
        }
        val params = mutableMapOf(
            "what" to query,
            "category" to "video",
            "sort" to "rating",
            "limit" to limit.toString(),
            "offset" to "0"
        )
        if (!token.isNullOrBlank()) params["wst"] = token
        val xml = post("search", params) ?: return emptyList()
        if (!WebshareXml.isOk(xml)) {
            if (retryLogin && hasCredentials()) {
                store.remove("$SERVICE.token")
                return searchLocked(query, limit, retryLogin = false)
            }
            return emptyList()
        }
        return WebshareXml.parseSearch(xml)
            .filter { JarvisSourceLabels.isVideoFile(it.name) }
    }

    /**
     * Public folder listing (`/api/folder/`). Works without login for a
     * public folder; the user's own token is sent when they are logged in.
     * Cached and rate-limited like search. Null on any failure. The app
     * only lists names/sizes — it never downloads or runs folder content.
     */
    suspend fun folder(ident: String): WebshareFolder? {
        synchronized(folderCache) {
            folderCache[ident]?.let { (at, folder) ->
                if (System.currentTimeMillis() - at < CACHE_MS) return folder
            }
        }
        val folder = mutex.withLock {
            val params = mutableMapOf("ident" to ident)
            store.get("$SERVICE.token")?.takeIf { it.isNotBlank() }
                ?.let { params["wst"] = it }
            post("folder", params)?.let { WebshareXml.parseFolder(ident, it) }
        }
        if (folder != null) {
            synchronized(folderCache) {
                folderCache[ident] = System.currentTimeMillis() to folder
            }
        }
        return folder
    }

    /** Direct playback/download link for one file, or null. Requires login. */
    suspend fun fileLink(ident: String): String? = mutex.withLock {
        var token = store.get("$SERVICE.token")
        if (token.isNullOrBlank()) {
            if (!hasCredentials()) return@withLock null
            loginLocked()
            token = store.get("$SERVICE.token") ?: return@withLock null
        }
        val xml = post(
            "file_link",
            mapOf(
                "ident" to ident,
                "wst" to token,
                "download_type" to "video_stream",
                "device_uuid" to "jarvis-nuvio"
            )
        ) ?: return@withLock null
        if (!WebshareXml.isOk(xml)) return@withLock null
        WebshareXml.tag(xml, "link")?.takeIf { it.startsWith("http") }
    }

    /** Login without re-taking [mutex] (callers already hold it). */
    private suspend fun loginLocked() {
        val username = store.get("$SERVICE.username")?.trim().orEmpty()
        val password = store.get("$SERVICE.password").orEmpty()
        if (username.isEmpty() || password.isEmpty()) return
        val salt = post("salt", mapOf("username_or_email" to username))
            ?.let { WebshareXml.tag(it, "salt") } ?: return
        val xml = post(
            "login",
            mapOf(
                "username_or_email" to username,
                "password" to Md5Crypt.hexDigest("SHA-1", Md5Crypt.crypt(password, salt)),
                "digest" to Md5Crypt.hexDigest("MD5", password),
                "keep_logged_in" to "1"
            )
        ) ?: return
        WebshareXml.tag(xml, "token")?.takeIf { WebshareXml.isOk(xml) && it.isNotBlank() }
            ?.let { store.put("$SERVICE.token", it) }
    }

    private suspend fun post(endpoint: String, params: Map<String, String>): String? {
        // Respect the service: serialized calls with a minimum interval.
        val waitMs = MIN_INTERVAL_MS - (System.currentTimeMillis() - lastRequestAtMs)
        if (waitMs > 0) delay(waitMs)
        lastRequestAtMs = System.currentTimeMillis()
        val body = FormBody.Builder().apply {
            params.forEach { (key, value) -> add(key, value) }
        }.build()
        val request = Request.Builder()
            .url("https://webshare.cz/api/$endpoint/")
            .header("Accept", "text/xml; charset=UTF-8")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", "https://webshare.cz/")
            .post(body)
            .build()
        return withContext(Dispatchers.IO) {
            runCatching {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) null else response.body?.string()
                }
            }.getOrNull()
        }
    }

    companion object {
        const val SERVICE = "webshare"
        private const val MIN_INTERVAL_MS = 800L
        private const val CACHE_MS = 10 * 60 * 1000L
    }
}
