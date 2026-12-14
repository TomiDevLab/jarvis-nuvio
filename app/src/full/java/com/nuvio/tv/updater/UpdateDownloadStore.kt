package com.nuvio.tv.updater

import android.content.Context
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.updater.model.AppUpdate
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps the downloaded update APK in app storage and remembers which release it belongs to, so a download made in the
 * background can be installed later, from the banner or by the idle install job.
 */
@Singleton
class UpdateDownloadStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val updatePreferences: UpdatePreferences,
    private val apkDownloader: ApkDownloader
) {
    // Files storage instead of cache, which the system may clear before the update is installed.
    private val updatesDir: File get() = File(context.filesDir, "updates")

    // The banner and the background job can ask for the same download; the second one waits and reuses the file.
    private val downloadMutex = Mutex()

    fun destinationFor(update: AppUpdate): File {
        // Asset names are identical across releases (JarvisNuvio-arm64-v8a.apk), so the
        // release tag must be part of the file name: a stale APK from an older release
        // (possibly with the pre-rename package identity) can then never be reused.
        val safeTag = update.tag.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val safeName = update.assetName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(updatesDir, "$safeTag-$safeName")
    }

    /** Returns the already downloaded APK for this release, or null when it is missing or incomplete. */
    suspend fun downloadedFileFor(update: AppUpdate): File? {
        val (tag, path) = updatePreferences.downloadedUpdate.first() ?: return null
        if (tag != update.tag) return null
        val file = File(path)
        val expectedSize = update.assetSizeBytes
        val candidate = file.takeIf { it.exists() && (expectedSize == null || it.length() == expectedSize) }
            ?: return null
        // Self-heal: a cached file that does not update this exact app (wrong package,
        // signature or not newer) is discarded so a fresh copy is downloaded instead of
        // showing "update belongs to another app" forever.
        return if (runCatching { ApkInstaller.verifyUpdateApk(context, candidate) }.isSuccess) {
            candidate
        } else {
            candidate.delete()
            updatePreferences.setDownloadedUpdate(null, null)
            null
        }
    }

    /** Returns the downloaded APK when it is for a version newer than the installed one. */
    suspend fun pendingInstall(): Pair<String, File>? {
        val (tag, path) = updatePreferences.downloadedUpdate.first() ?: return null
        val file = File(path)
        if (!file.exists() || !VersionUtils.isRemoteNewer(tag, BuildConfig.VERSION_NAME)) return null
        return tag to file
    }

    suspend fun download(
        update: AppUpdate,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit = { _, _ -> }
    ): Result<File> = downloadMutex.withLock {
        downloadedFileFor(update)?.let { return@withLock Result.success(it) }
        val destination = destinationFor(update)
        var result = apkDownloader.download(update.assetUrl, destination, update.assetSha256, onProgress)
        // Verify identity right after download; on mismatch discard and retry once fresh.
        if (result.isSuccess && runCatching { ApkInstaller.verifyUpdateApk(context, destination) }.isFailure) {
            destination.delete()
            result = apkDownloader.download(update.assetUrl, destination, update.assetSha256, onProgress)
            if (result.isSuccess) {
                runCatching { ApkInstaller.verifyUpdateApk(context, destination) }
                    .onFailure { error ->
                        destination.delete()
                        return@withLock Result.failure(error)
                    }
            }
        }
        result.onSuccess { file ->
            updatesDir.listFiles()?.filter { it != file }?.forEach { it.delete() }
            updatePreferences.setDownloadedUpdate(update.tag, file.absolutePath)
        }
    }

    /** Drops the downloaded APK once it is installed, outdated, or no longer wanted. */
    suspend fun clear() {
        updatesDir.deleteRecursively()
        updatePreferences.setDownloadedUpdate(null, null)
    }

    /**
     * Startup purge of stale update state: a downloaded APK that is not
     * newer than the installed app (including legacy hash-tagged builds
     * like ff4b00a), is missing, or does not verify as an update of this
     * exact app is deleted with its banner state, so the next check
     * starts clean and offers the real latest release.
     */
    suspend fun clearIfInstalled() {
        val (tag, path) = updatePreferences.downloadedUpdate.first() ?: run {
            // No recorded download: any orphan files are stale leftovers.
            updatesDir.listFiles()?.forEach { it.delete() }
            return
        }
        val file = File(path)
        val stale = !VersionUtils.isRemoteNewer(tag, BuildConfig.VERSION_NAME) ||
            !file.exists() ||
            runCatching { ApkInstaller.verifyUpdateApk(context, file) }.isFailure
        if (stale) clear()
    }
}
