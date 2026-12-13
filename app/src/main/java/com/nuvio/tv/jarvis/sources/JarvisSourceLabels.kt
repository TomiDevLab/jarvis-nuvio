package com.nuvio.tv.jarvis.sources

import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Pure helpers for the CZ/SK sources: quality/dubbing labels read from a
 * file name (nothing is invented — a label only appears when the name says
 * so), search queries/URLs, Webshare XML parsing and the md5crypt hash the
 * Webshare login expects.
 */
object JarvisSourceLabels {

    data class Labels(
        val quality: String?,
        val qualityValue: Int,
        val dubbing: String?,
        val subtitles: String?,
        val hdr: Boolean
    ) {
        /** e.g. "1080p · CZ dabing · HDR"; empty when the name says nothing. */
        fun display(): String = listOfNotNull(
            quality,
            dubbing,
            subtitles,
            if (hdr) "HDR" else null
        ).joinToString(" · ")
    }

    fun labelsFor(fileName: String): Labels {
        val name = fileName.lowercase()
        val quality = when {
            Regex("""\b(2160p|4k|uhd)\b""").containsMatchIn(name) -> "4K" to 2160
            "1080p" in name -> "1080p" to 1080
            "720p" in name -> "720p" to 720
            "576p" in name -> "576p" to 576
            "480p" in name -> "480p" to 480
            "360p" in name -> "360p" to 360
            else -> null to -1
        }
        val czDub = Regex("""\b(cz|cesky|český|ceske|české)[ ._-]*(dabing|dub|dab)\b""").containsMatchIn(name) ||
            Regex("""\b(dabing|dub)[ ._-]*(cz|cesky|český)\b""").containsMatchIn(name)
        val skDub = Regex("""\b(sk|slovensky|slovenský|slovenske|slovenské)[ ._-]*(dabing|dub|dab)\b""").containsMatchIn(name) ||
            Regex("""\b(dabing|dub)[ ._-]*(sk|slovensky|slovenský)\b""").containsMatchIn(name)
        val anyDub = czDub || skDub ||
            Regex("""\b(cz|sk)[ ._-]*dab\b""").containsMatchIn(name) ||
            "dabing" in name
        val dubbing = when {
            czDub && skDub -> "CZ/SK dabing"
            czDub -> "CZ dabing"
            skDub -> "SK dabing"
            anyDub -> "CZ/SK dabing"
            else -> null
        }
        val subtitles = when {
            Regex("""\b(cz|sk|ceske|české|slovenske|slovenské)[ ._-]*(titulky|subs|sub)\b""").containsMatchIn(name) ||
                Regex("""\b(titulky|subs)[ ._-]*(cz|sk)\b""").containsMatchIn(name) -> "CZ/SK titulky"
            "titulky" in name -> "titulky"
            else -> null
        }
        val hdr = Regex("""\b(hdr10\+?|hdr|dolby[ ._-]*vision|dv)\b""").containsMatchIn(name)
        return Labels(quality.first, quality.second, dubbing, subtitles, hdr)
    }

    fun isVideoFile(fileName: String): Boolean =
        fileName.substringAfterLast('.', "").lowercase() in
            setOf("mkv", "mp4", "avi", "mov", "m4v", "webm", "ts", "wmv", "mpg", "mpeg")

    /** "Title 2024" for a movie, "Title S01E02" for an episode. */
    fun searchQuery(title: String, year: String?, season: Int?, episode: Int?): String {
        val base = title.trim()
        return when {
            season != null && episode != null ->
                "$base S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}"
            !year.isNullOrBlank() -> "$base ${year.trim()}"
            else -> base
        }
    }

    /**
     * Prefilled web search for the link-only sources. These services publish
     * no usable API, so the stream entry opens their own search in the
     * browser; the exact path is best-effort and the UI/docs say so.
     */
    fun webSearchUrl(serviceId: String, query: String): String {
        val encoded = URLEncoder.encode(query, "UTF-8")
        return when (serviceId) {
            "webshare" -> "https://webshare.cz/#/search?what=$encoded"
            "kra" -> "https://kra.sk/browse.php?search=$encoded"
            "sktorrent" -> "https://sktorrent.eu/torrent/browse.php?search=$encoded"
            "torrent" -> "https://www.torrent.sk/browse.php?search=$encoded"
            "hellspy" -> "https://hellspy.to/search/?q=$encoded"
            "nokturno" -> "https://nokturno.stream/"
            "luna" -> "https://webshare.cz/#/folder/${WebshareFolder.LUNA_IDENT}/"
            else -> "https://webshare.cz/#/search?what=$encoded"
        }
    }

    fun humanSize(bytes: Long): String = when {
        bytes <= 0 -> ""
        bytes >= 1_073_741_824L -> "%.1f GB".format(bytes / 1_073_741_824.0)
        bytes >= 1_048_576L -> "%.0f MB".format(bytes / 1_048_576.0)
        else -> "%.0f kB".format(bytes / 1024.0)
    }
}

data class WebshareFile(
    val ident: String,
    val name: String,
    val sizeBytes: Long,
    val type: String?
)

/**
 * A public Webshare folder listing (`/api/folder/`, works without login;
 * the user's own token is sent when available). Used for the Luna folder
 * the user pointed at: browsing/searching its catalog in-app and, when a
 * folder ever holds video files, offering matching ones as streams.
 * Nothing is downloaded or executed by the app.
 */
data class WebshareFolder(
    val ident: String,
    val name: String?,
    val files: List<WebshareFile>
) {
    /** Case/diacritics-insensitive name search inside the folder. */
    fun search(query: String): List<WebshareFile> {
        val needle = normalize(query)
        if (needle.isBlank()) return files
        return files.filter { normalize(it.name).contains(needle) }
    }

    /** Video files whose name contains every significant title token. */
    fun matchingVideos(title: String): List<WebshareFile> {
        val tokens = normalize(title).split(' ').filter { it.length >= 3 }
        if (tokens.isEmpty()) return emptyList()
        return files.filter { file ->
            JarvisSourceLabels.isVideoFile(file.name) &&
                tokens.all { token -> normalize(file.name).contains(token) }
        }
    }

    companion object {
        /** Luna: Absolute Cinema folder the user shared. */
        const val LUNA_IDENT = "KyN6eDiLNF"

        fun normalize(text: String): String =
            java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD)
                .replace(Regex("\\p{Mn}+"), "")
                .replace(Regex("[^a-z0-9]+"), " ")
                .trim()
    }
}

/** Defensive parsing of the Webshare XML API responses (no XML dependency). */
object WebshareXml {
    private val fileBlock = Regex("""<file>(.*?)</file>""", RegexOption.DOT_MATCHES_ALL)

    fun tag(xml: String, name: String): String? =
        Regex("""<$name>(.*?)</$name>""", RegexOption.DOT_MATCHES_ALL)
            .find(xml)?.groupValues?.get(1)?.trim()?.let(::unescape)
            ?.takeIf { it.isNotEmpty() }

    fun isOk(xml: String): Boolean = tag(xml, "status")?.equals("OK", ignoreCase = true) == true

    fun parseSearch(xml: String): List<WebshareFile> =
        fileBlock.findAll(xml).mapNotNull { match ->
            val block = match.groupValues[1]
            val ident = tag(block, "ident") ?: return@mapNotNull null
            val name = tag(block, "name") ?: return@mapNotNull null
            WebshareFile(
                ident = ident,
                name = name,
                sizeBytes = tag(block, "size")?.toLongOrNull() ?: 0L,
                type = tag(block, "type")
            )
        }.toList()

    /** `/api/folder/` response: folder name/total plus the same file blocks. */
    fun parseFolder(ident: String, xml: String): WebshareFolder? {
        if (!isOk(xml)) return null
        // The folder <name> precedes the first <file> block.
        val head = xml.substringBefore("<file>")
        return WebshareFolder(
            ident = ident,
            name = tag(head, "name"),
            files = parseSearch(xml)
        )
    }

    private fun unescape(text: String): String = text
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&amp;", "&")
}

/**
 * Unix md5crypt ($1$) — the hash Webshare's login expects:
 * `password = sha1(md5crypt(password, salt))`, `digest = md5(password)`.
 * Implemented from the public algorithm; verified against a generated
 * test vector in JarvisSourceLabelsTest.
 */
object Md5Crypt {
    private const val MAGIC = "\$1\$"
    private const val ITOA64 = "./0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"

    fun crypt(password: String, saltRaw: String): String {
        val salt = saltRaw.removePrefix(MAGIC).substringBefore('$').take(8)
        val pw = password.toByteArray(Charsets.UTF_8)
        val saltBytes = salt.toByteArray(Charsets.UTF_8)
        val magic = MAGIC.toByteArray(Charsets.UTF_8)

        val md = MessageDigest.getInstance("MD5")
        // Alternate sum: MD5(password + salt + password)
        md.update(pw); md.update(saltBytes); md.update(pw)
        val alt = md.digest()

        md.reset()
        md.update(pw); md.update(magic); md.update(saltBytes)
        var remaining = pw.size
        while (remaining > 0) {
            md.update(alt, 0, minOf(remaining, alt.size))
            remaining -= alt.size
        }
        var bits = pw.size
        while (bits > 0) {
            if (bits and 1 == 1) md.update(0.toByte()) else md.update(pw, 0, 1)
            bits = bits shr 1
        }
        var digest = md.digest()

        repeat(1000) { round ->
            md.reset()
            if (round % 2 == 1) md.update(pw) else md.update(digest)
            if (round % 3 != 0) md.update(saltBytes)
            if (round % 7 != 0) md.update(pw)
            if (round % 2 == 1) md.update(digest) else md.update(pw)
            digest = md.digest()
        }

        val out = StringBuilder(MAGIC).append(salt).append('$')
        fun encode(a: Int, b: Int, c: Int, count: Int) {
            var value = ((digest[a].toInt() and 0xff) shl 16) or
                ((digest[b].toInt() and 0xff) shl 8) or
                (digest[c].toInt() and 0xff)
            repeat(count) {
                out.append(ITOA64[value and 0x3f])
                value = value shr 6
            }
        }
        encode(0, 6, 12, 4)
        encode(1, 7, 13, 4)
        encode(2, 8, 14, 4)
        encode(3, 9, 15, 4)
        encode(4, 10, 5, 4)
        var last = digest[11].toInt() and 0xff
        repeat(2) {
            out.append(ITOA64[last and 0x3f])
            last = last shr 6
        }
        return out.toString()
    }

    fun hexDigest(algorithm: String, text: String): String =
        MessageDigest.getInstance(algorithm)
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
