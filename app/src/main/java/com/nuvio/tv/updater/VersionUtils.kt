package com.nuvio.tv.updater

internal data class SemanticVersion(
    val major: Long,
    val minor: Long,
    val patch: Long,
    val prerelease: List<String>
) : Comparable<SemanticVersion> {
    override fun compareTo(other: SemanticVersion): Int {
        compareValues(major, other.major).takeIf { it != 0 }?.let { return it }
        compareValues(minor, other.minor).takeIf { it != 0 }?.let { return it }
        compareValues(patch, other.patch).takeIf { it != 0 }?.let { return it }

        if (prerelease.isEmpty() && other.prerelease.isEmpty()) return 0
        if (prerelease.isEmpty()) return 1
        if (other.prerelease.isEmpty()) return -1

        val sharedSize = minOf(prerelease.size, other.prerelease.size)
        for (index in 0 until sharedSize) {
            comparePrereleaseIdentifier(
                prerelease[index],
                other.prerelease[index]
            ).takeIf { it != 0 }?.let { return it }
        }
        return compareValues(prerelease.size, other.prerelease.size)
    }

    private fun comparePrereleaseIdentifier(left: String, right: String): Int {
        val leftNumeric = left.all(Char::isDigit)
        val rightNumeric = right.all(Char::isDigit)

        if (leftNumeric && rightNumeric) {
            val normalizedLeft = left.trimStart('0').ifEmpty { "0" }
            val normalizedRight = right.trimStart('0').ifEmpty { "0" }
            compareValues(normalizedLeft.length, normalizedRight.length)
                .takeIf { it != 0 }
                ?.let { return it }
            return normalizedLeft.compareTo(normalizedRight)
        }
        if (leftNumeric) return -1
        if (rightNumeric) return 1
        return left.compareTo(right)
    }
}

internal object VersionUtils {
    private val versionPattern = Regex(
        "^(\\d+)\\.(\\d+)\\.(\\d+)" +
            "(?:-([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?" +
            "(?:\\+[0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*)?$"
    )

    fun normalize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.trim().removePrefix("v").removePrefix("V")
    }

    fun parse(raw: String?): SemanticVersion? {
        // Our release tags/names carry prefixes ("jarvis-nuvio-1.2.0-beta.6.123-abc1234",
        // "Nuvio Jarvis 1.2.0-beta.6.123 (abc1234)"): extract the semver core.
        val normalized = normalize(raw)
        val extracted = Regex("\\d+\\.\\d+\\.\\d+(?:-[0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*)?")
            .find(normalized)?.value ?: normalized
        val match = versionPattern.matchEntire(extracted) ?: return null
        // Legacy tags embedded the git hash in the prerelease part:
        // "jarvis-nuvio-1.2.0-beta.6-ff4b00a" parsed as prerelease
        // [beta, 6, ff4b00a], and semver ranks an alphanumeric identifier
        // above a numeric one — so that ancient build sorted NEWER than
        // every beta.6.<run> release and the updater kept offering it
        // (stuck ff4b00a banner, downgrade installs). A trailing hex hash
        // identifier is build metadata, not a version step: drop it, so
        // beta.6-ff4b00a == beta.6 < beta.6.144.
        val prerelease = match.groupValues[4]
            .takeIf(String::isNotEmpty)
            ?.split('.')
            .orEmpty()
            .let { ids ->
                val last = ids.lastOrNull()
                if (ids.size >= 2 && last != null && last.length >= 7 &&
                    last.all { it in '0'..'9' || it in 'a'..'f' } &&
                    last.any { it in 'a'..'f' }
                ) ids.dropLast(1) else ids
            }
        return SemanticVersion(
            major = match.groupValues[1].toLongOrNull() ?: return null,
            minor = match.groupValues[2].toLongOrNull() ?: return null,
            patch = match.groupValues[3].toLongOrNull() ?: return null,
            prerelease = prerelease
        )
    }

    fun isPrerelease(raw: String?): Boolean = parse(raw)?.prerelease?.isNotEmpty() == true

    fun isRemoteNewer(remote: String?, local: String?): Boolean {
        val remoteVersion = parse(remote) ?: return false
        val localVersion = parse(local) ?: return false
        return remoteVersion > localVersion
    }
}
