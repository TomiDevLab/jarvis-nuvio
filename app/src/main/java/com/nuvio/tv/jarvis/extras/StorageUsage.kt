package com.nuvio.tv.jarvis.extras

import android.content.Context
import android.os.StatFs
import java.io.File

/**
 * Storage usage for the download manager overview. Downloads and recordings
 * themselves already have their own manager screens with per-item sizes and
 * free-space readouts; this adds the one-place total: app files, cache,
 * external files (where downloads/recordings usually live) and device free.
 */
object StorageUsage {
    data class Snapshot(
        val appFilesBytes: Long,
        val cacheBytes: Long,
        val externalFilesBytes: Long,
        val deviceFreeBytes: Long,
        val deviceTotalBytes: Long
    ) {
        val appTotalBytes: Long get() = appFilesBytes + cacheBytes + externalFilesBytes
    }

    fun snapshot(context: Context): Snapshot {
        val stat = runCatching { StatFs(context.filesDir.absolutePath) }.getOrNull()
        return Snapshot(
            appFilesBytes = dirSize(context.filesDir),
            cacheBytes = dirSize(context.cacheDir) + dirSize(context.externalCacheDir),
            externalFilesBytes = context.getExternalFilesDirs(null)
                .filterNotNull().sumOf { dirSize(it) },
            deviceFreeBytes = stat?.availableBytes ?: 0L,
            deviceTotalBytes = stat?.totalBytes ?: 0L
        )
    }

    fun dirSize(file: File?): Long {
        if (file == null || !file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { dirSize(it) } ?: 0L
    }

    fun label(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val units = listOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = -1
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return if (value >= 100) "%.0f %s".format(value, units[unit])
        else "%.1f %s".format(value, units[unit])
    }
}
