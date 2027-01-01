package com.example.data

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.OpenableColumns
import androidx.core.net.toUri
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.detectors.YouTubeDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

class DownloadRepository(
    private val context: Context,
    private val downloadDao: DownloadDao,
    private val bookmarkDao: BookmarkDao
) {
    private val downloadManager =
        context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    val allDownloads: Flow<List<DownloadRecord>> = downloadDao.observeAll()
    val bookmarks: Flow<List<BookmarkEntity>> = bookmarkDao.observeAll()

    companion object {
        const val MIN_FREE_STORAGE_BUFFER_BYTES = 10L * 1024L * 1024L // 10 MB safety headroom
        const val SYNC_WORK_NAME = "clipfetch_download_sync"

        fun hasEnoughStorage(requiredBytes: Long, availableBytes: Long): Boolean {
            if (availableBytes <= 0L) return true // Unknown StatFs — let DownloadManager enforce
            if (requiredBytes <= 0L) return availableBytes > MIN_FREE_STORAGE_BUFFER_BYTES
            return availableBytes > (requiredBytes + MIN_FREE_STORAGE_BUFFER_BYTES)
        }

        fun calculateSpeedAndEta(
            previousBytes: Long,
            previousTimestampMs: Long,
            currentBytes: Long,
            currentTimestampMs: Long,
            totalBytes: Long
        ): Pair<Long, Long> {
            val deltaTimeMs = currentTimestampMs - previousTimestampMs
            val deltaBytes = currentBytes - previousBytes
            if (deltaTimeMs < 250L || deltaBytes <= 0L) return 0L to -1L
            val speed = (deltaBytes * 1000L) / deltaTimeMs
            val eta = if (totalBytes > currentBytes && speed > 0L) {
                (totalBytes - currentBytes) / speed
            } else {
                -1L
            }
            return speed to eta
        }
    }

    suspend fun enqueueDownload(
        item: DetectedMediaItem,
        wifiOnly: Boolean,
        platformName: String = "Direct Media",
        allowDuplicateIfCompleted: Boolean = false
    ): Result<Long> = withContext(Dispatchers.IO) {
        val rawUrl = item.url.trim()
        val safeUrl = UrlValidator.normalizeUrl(rawUrl)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid or unsafe download URL."))

        if (YouTubeDetector.isYouTubeUrl(safeUrl)) {
            return@withContext Result.failure(
                UnsupportedOperationException(YouTubeDetector.OFFICIAL_MESSAGE)
            )
        }

        val httpsUrl = if (safeUrl.startsWith("http://", ignoreCase = true)) {
            UrlValidator.upgradeToHttps(safeUrl)
        } else {
            safeUrl
        }
        if (!httpsUrl.startsWith("https://", ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException("Only secure HTTPS downloads are supported."))
        }

        // Prevent accidental duplicate active downloads
        val activeDup = downloadDao.findActiveByUrl(httpsUrl)
        if (activeDup != null) {
            return@withContext Result.failure(
                IllegalStateException("This file is already in your Downloads queue (${activeDup.downloadStatus.label}).")
            )
        }
        if (!allowDuplicateIfCompleted) {
            val completedDup = downloadDao.findCompletedByUrl(httpsUrl)
            if (completedDup != null) {
                return@withContext Result.failure(
                    IllegalStateException("Already downloaded as \"${completedDup.fileName}\". Open it from History or delete it first.")
                )
            }
        }

        // Pre-flight storage space check when file size is known
        val freeBytes = readAvailableStorageBytes()
        if (!hasEnoughStorage(item.contentLengthBytes, freeBytes)) {
            val needed = if (item.contentLengthBytes > 0L) formatFileSize(item.contentLengthBytes) else "more space"
            return@withContext Result.failure(
                IllegalStateException("Not enough storage space. Need $needed, available ${formatFileSize(freeBytes)}.")
            )
        }

        try {
            val fileName = UrlValidator.sanitizeFileName(item.title, item.mimeType, httpsUrl)
            val request = DownloadManager.Request(httpsUrl.toUri()).apply {
                setTitle(item.title.ifBlank { fileName })
                setDescription("Downloading via ClipFetch")
                setMimeType(item.mimeType)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setAllowedOverMetered(!wifiOnly)
                setAllowedOverRoaming(true)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setDestinationInExternalPublicDir(
                        Environment.DIRECTORY_DOWNLOADS,
                        "ClipFetch/$fileName"
                    )
                } else {
                    val dir = when (item.category) {
                        MediaCategory.VIDEO -> Environment.DIRECTORY_MOVIES
                        MediaCategory.AUDIO -> Environment.DIRECTORY_MUSIC
                        MediaCategory.IMAGE -> Environment.DIRECTORY_PICTURES
                        MediaCategory.OTHER -> Environment.DIRECTORY_DOWNLOADS
                    }
                    setDestinationInExternalFilesDir(context, dir, fileName)
                }
            }

            val sysId = downloadManager.enqueue(request)
            val now = System.currentTimeMillis()
            val record = DownloadRecord(
                systemDownloadId = sysId,
                title = item.title.ifBlank { fileName },
                fileName = fileName,
                sourceUrl = httpsUrl,
                localUri = null,
                mimeType = item.mimeType,
                formatLabel = item.formatLabel,
                category = item.category.name,
                status = DownloadStatus.QUEUED.name,
                bytesDownloaded = 0L,
                totalBytes = item.contentLengthBytes,
                thumbnailUrl = item.thumbnailUrl,
                supportsRange = item.supportsRange,
                platformName = platformName,
                statusNote = if (wifiOnly) "Queued (Wi-Fi only)" else "Queued",
                createdAt = now,
                lastUpdatedAt = now
            )
            val rowId = downloadDao.insert(record)
            scheduleBackgroundSync()
            Result.success(rowId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Refreshes active downloads from Android DownloadManager, computes real speed/ETA,
     * validates completed files are non-empty, and returns titles of newly completed items.
     */
    suspend fun refreshStatuses(currentRecords: List<DownloadRecord>): List<String> =
        withContext(Dispatchers.IO) {
            val completedTitles = mutableListOf<String>()
            val ids = currentRecords
                .filter {
                    it.systemDownloadId > 0L && (
                        it.downloadStatus == DownloadStatus.QUEUED ||
                            it.downloadStatus == DownloadStatus.DOWNLOADING ||
                            it.downloadStatus == DownloadStatus.PAUSED
                        )
                }
                .map { it.systemDownloadId }
            if (ids.isEmpty()) return@withContext emptyList()

            try {
                val now = System.currentTimeMillis()
                val query = DownloadManager.Query().setFilterById(*ids.toLongArray())
                val foundIds = mutableSetOf<Long>()
                downloadManager.query(query)?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val sysId = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID))
                        foundIds.add(sysId)
                        val record = currentRecords.firstOrNull { it.systemDownloadId == sysId } ?: continue
                        val dmStatus = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                        val downloaded = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                        val total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                        val reasonCode = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))

                        var mappedStatus = when (dmStatus) {
                            DownloadManager.STATUS_SUCCESSFUL -> DownloadStatus.COMPLETED
                            DownloadManager.STATUS_FAILED -> DownloadStatus.FAILED
                            DownloadManager.STATUS_PAUSED -> DownloadStatus.PAUSED
                            DownloadManager.STATUS_RUNNING -> DownloadStatus.DOWNLOADING
                            else -> DownloadStatus.QUEUED
                        }

                        val resolvedTotal = if (total > 0L) total else record.totalBytes
                        val resolvedDownloaded = if (downloaded > 0L) downloaded else record.bytesDownloaded

                        // Prefer content:// URI from getUriForDownloadedFile to avoid FileUriExposedException
                        var localUri = if (mappedStatus == DownloadStatus.COMPLETED) {
                            downloadManager.getUriForDownloadedFile(sysId)?.toString()
                                ?: cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI))
                        } else {
                            record.localUri
                        }

                        var failReason: String? = null
                        var statusNote: String? = null

                        if (mappedStatus == DownloadStatus.COMPLETED) {
                            // Verify file is not an empty 0-byte download
                            val verifiedSize = verifyFileSize(localUri, resolvedDownloaded)
                            if (verifiedSize == 0L) {
                                mappedStatus = DownloadStatus.FAILED
                                localUri = null
                                failReason = "Downloaded file was empty (0 bytes). The link may be expired or blocked."
                            } else {
                                statusNote = "Saved to Downloads/ClipFetch"
                            }
                        } else if (mappedStatus == DownloadStatus.FAILED) {
                            failReason = mapFailureReason(reasonCode)
                        } else if (mappedStatus == DownloadStatus.PAUSED) {
                            statusNote = mapPausedReason(reasonCode)
                        } else if (mappedStatus == DownloadStatus.DOWNLOADING) {
                            statusNote = if (record.supportsRange) "Resumable transfer" else "Downloading"
                        }

                        val (speed, eta) = if (mappedStatus == DownloadStatus.DOWNLOADING) {
                            val calc = calculateSpeedAndEta(
                                previousBytes = record.bytesDownloaded,
                                previousTimestampMs = record.lastUpdatedAt,
                                currentBytes = resolvedDownloaded,
                                currentTimestampMs = now,
                                totalBytes = resolvedTotal
                            )
                            if (calc.first > 0L) calc else (record.speedBytesPerSec to record.etaSeconds)
                        } else {
                            0L to -1L
                        }

                        val updated = record.copy(
                            status = mappedStatus.name,
                            bytesDownloaded = resolvedDownloaded,
                            totalBytes = resolvedTotal,
                            localUri = localUri,
                            failureReason = failReason,
                            statusNote = statusNote,
                            speedBytesPerSec = speed,
                            etaSeconds = eta,
                            lastUpdatedAt = if (resolvedDownloaded != record.bytesDownloaded || mappedStatus != record.downloadStatus) {
                                now
                            } else {
                                record.lastUpdatedAt
                            }
                        )
                        if (updated != record) {
                            downloadDao.update(updated)
                            if (mappedStatus == DownloadStatus.COMPLETED &&
                                record.downloadStatus != DownloadStatus.COMPLETED
                            ) {
                                completedTitles.add(record.title)
                            }
                        }
                    }
                }

                // Mark records missing from DownloadManager (canceled externally) as failed
                currentRecords
                    .filter { it.systemDownloadId in ids && it.systemDownloadId !in foundIds }
                    .forEach { orphan ->
                        downloadDao.update(
                            orphan.copy(
                                status = DownloadStatus.FAILED.name,
                                failureReason = "Removed or canceled from system download manager",
                                speedBytesPerSec = 0L,
                                etaSeconds = -1L,
                                lastUpdatedAt = now
                            )
                        )
                    }
            } catch (_: Exception) {
                // Keep UI resilient against transient DownloadManager query issues
            }
            completedTitles
        }

    suspend fun cancelDownload(record: DownloadRecord) = withContext(Dispatchers.IO) {
        if (record.systemDownloadId > 0L) {
            try {
                downloadManager.remove(record.systemDownloadId)
            } catch (_: Exception) {
                // Already removed
            }
        }
        downloadDao.update(
            record.copy(
                status = DownloadStatus.FAILED.name,
                failureReason = "Canceled by user",
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                statusNote = null,
                lastUpdatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun importLocalUri(uri: Uri): Result<Long> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            try {
                resolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
                // PickVisualMedia URIs may not grant persistable permission
            }
            var displayName = "Imported Media"
            var sizeBytes = -1L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) cursor.getString(nameIdx)?.let { displayName = it }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            val mime = resolver.getType(uri) ?: UrlValidator.guessMimeType(displayName)
            val category = UrlValidator.categorize(mime, displayName)
            val record = DownloadRecord(
                systemDownloadId = -1L,
                title = displayName.substringBeforeLast(".").ifBlank { displayName },
                fileName = displayName,
                sourceUrl = uri.toString(),
                localUri = uri.toString(),
                mimeType = mime,
                formatLabel = UrlValidator.formatBadge(mime, displayName),
                category = category.name,
                status = DownloadStatus.LOCAL.name,
                bytesDownloaded = maxOf(sizeBytes, 0L),
                totalBytes = sizeBytes,
                thumbnailUrl = if (category == MediaCategory.IMAGE || category == MediaCategory.VIDEO) uri.toString() else null,
                platformName = "Imported"
            )
            val id = downloadDao.insert(record)
            Result.success(id)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun retryDownload(record: DownloadRecord, wifiOnly: Boolean): Result<Long> {
        val item = DetectedMediaItem(
            url = record.sourceUrl,
            title = record.title,
            mimeType = record.mimeType,
            formatLabel = record.formatLabel,
            category = record.mediaCategory,
            contentLengthBytes = record.totalBytes,
            thumbnailUrl = record.thumbnailUrl,
            sourceHost = UrlValidator.hostOf(record.sourceUrl),
            supportsRange = record.supportsRange
        )
        // Enqueue replacement first so original record isn't lost if enqueue fails
        val newResult = enqueueDownload(
            item = item,
            wifiOnly = wifiOnly,
            platformName = record.platformName,
            allowDuplicateIfCompleted = true
        )
        if (newResult.isSuccess) {
            deleteRecord(record, removeSystemFile = true)
        }
        return newResult
    }

    suspend fun deleteRecord(record: DownloadRecord, removeSystemFile: Boolean = false) =
        withContext(Dispatchers.IO) {
            if (removeSystemFile && record.systemDownloadId > 0L) {
                try {
                    downloadManager.remove(record.systemDownloadId)
                } catch (_: Exception) {
                    // Already removed
                }
            }
            downloadDao.deleteById(record.id)
        }

    suspend fun clearFinished() = withContext(Dispatchers.IO) {
        downloadDao.clearFinishedRecords()
    }

    suspend fun saveBookmark(url: String, title: String) = withContext(Dispatchers.IO) {
        if (UrlValidator.isSafeWebUrl(url)) {
            bookmarkDao.upsert(BookmarkEntity(url = url, title = title.ifBlank { UrlValidator.hostOf(url) }))
        }
    }

    suspend fun removeBookmark(url: String) = withContext(Dispatchers.IO) {
        bookmarkDao.delete(url)
    }

    fun scheduleBackgroundSync() {
        try {
            val request = OneTimeWorkRequestBuilder<DownloadSyncWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setInitialDelay(4, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                SYNC_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        } catch (_: Exception) {
            // Safe if WorkManager isn't initialized in unit tests
        }
    }

    private fun readAvailableStorageBytes(): Long = try {
        val stat = StatFs(Environment.getExternalStorageDirectory().path)
        stat.availableBytes
    } catch (_: Exception) {
        -1L
    }

    private fun verifyFileSize(localUri: String?, reportedBytes: Long): Long {
        if (localUri.isNullOrBlank()) return reportedBytes
        return try {
            val uri = localUri.toUri()
            when (uri.scheme?.lowercase()) {
                "content" -> {
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                        afd.length.takeIf { it >= 0L } ?: reportedBytes
                    } ?: reportedBytes
                }
                "file" -> {
                    val file = File(uri.path ?: return reportedBytes)
                    if (file.exists()) file.length() else reportedBytes
                }
                else -> reportedBytes
            }
        } catch (_: Exception) {
            reportedBytes
        }
    }

    private fun mapPausedReason(code: Int): String = when (code) {
        DownloadManager.PAUSED_QUEUED_FOR_WIFI -> "Waiting for Wi-Fi connection"
        DownloadManager.PAUSED_WAITING_FOR_NETWORK -> "Waiting for network connection"
        DownloadManager.PAUSED_WAITING_TO_RETRY -> "Interrupted — retrying automatically"
        else -> "Paused by system"
    }

    private fun mapFailureReason(code: Int): String = when (code) {
        DownloadManager.ERROR_CANNOT_RESUME -> "Server does not support resuming this interrupted download"
        DownloadManager.ERROR_DEVICE_NOT_FOUND -> "Device storage unavailable"
        DownloadManager.ERROR_FILE_ALREADY_EXISTS -> "A file with this name already exists"
        DownloadManager.ERROR_HTTP_DATA_ERROR -> "Network connection was interrupted"
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Not enough storage space on device"
        DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "Link redirected too many times"
        DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> "Server rejected the download (link may be expired)"
        else -> "Download failed (error $code)"
    }
}
