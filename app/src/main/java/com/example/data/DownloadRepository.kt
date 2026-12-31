package com.example.data

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class DownloadRepository(
    private val context: Context,
    private val downloadDao: DownloadDao,
    private val bookmarkDao: BookmarkDao
) {
    private val downloadManager =
        context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    val allDownloads: Flow<List<DownloadRecord>> = downloadDao.observeAll()
    val bookmarks: Flow<List<BookmarkEntity>> = bookmarkDao.observeAll()

    suspend fun enqueueDownload(
        item: DetectedMediaItem,
        wifiOnly: Boolean
    ): Result<Long> = withContext(Dispatchers.IO) {
        val safeUrl = UrlValidator.normalizeUrl(item.url)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid download URL"))
        if (!safeUrl.startsWith("https://", ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException("Only HTTPS downloads are allowed"))
        }

        try {
            val fileName = UrlValidator.sanitizeFileName(item.title, item.mimeType, safeUrl)
            val request = DownloadManager.Request(safeUrl.toUri()).apply {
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
            val record = DownloadRecord(
                systemDownloadId = sysId,
                title = item.title.ifBlank { fileName },
                fileName = fileName,
                sourceUrl = safeUrl,
                localUri = null,
                mimeType = item.mimeType,
                formatLabel = item.formatLabel,
                category = item.category.name,
                status = DownloadStatus.QUEUED.name,
                bytesDownloaded = 0L,
                totalBytes = item.contentLengthBytes,
                thumbnailUrl = item.thumbnailUrl
            )
            val rowId = downloadDao.insert(record)
            Result.success(rowId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Refreshes active downloads from Android DownloadManager and returns titles of newly completed items.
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

                        val mappedStatus = when (dmStatus) {
                            DownloadManager.STATUS_SUCCESSFUL -> DownloadStatus.COMPLETED
                            DownloadManager.STATUS_FAILED -> DownloadStatus.FAILED
                            DownloadManager.STATUS_PAUSED -> DownloadStatus.PAUSED
                            DownloadManager.STATUS_RUNNING -> DownloadStatus.DOWNLOADING
                            else -> DownloadStatus.QUEUED
                        }

                        // Always prefer content:// URI from getUriForDownloadedFile to avoid FileUriExposedException
                        val localUri = if (mappedStatus == DownloadStatus.COMPLETED) {
                            downloadManager.getUriForDownloadedFile(sysId)?.toString()
                                ?: cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI))
                        } else {
                            record.localUri
                        }

                        val failReason = if (mappedStatus == DownloadStatus.FAILED) {
                            mapFailureReason(reasonCode)
                        } else {
                            null
                        }

                        val updated = record.copy(
                            status = mappedStatus.name,
                            bytesDownloaded = if (downloaded > 0) downloaded else record.bytesDownloaded,
                            totalBytes = if (total > 0) total else record.totalBytes,
                            localUri = localUri,
                            failureReason = failReason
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
                                failureReason = "Removed from system download queue"
                            )
                        )
                    }
            } catch (_: Exception) {
                // Keep UI resilient against transient DownloadManager query issues
            }
            completedTitles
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
                // PickVisualMedia URIs may not grant persistable permission, safe to continue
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
                thumbnailUrl = if (category == MediaCategory.IMAGE || category == MediaCategory.VIDEO) uri.toString() else null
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
            sourceHost = UrlValidator.hostOf(record.sourceUrl)
        )
        // Enqueue replacement first so the original record isn't lost if enqueue fails
        val newResult = enqueueDownload(item, wifiOnly)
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

    private fun mapFailureReason(code: Int): String = when (code) {
        DownloadManager.ERROR_CANNOT_RESUME -> "Download cannot resume"
        DownloadManager.ERROR_DEVICE_NOT_FOUND -> "Storage unavailable"
        DownloadManager.ERROR_FILE_ALREADY_EXISTS -> "File already exists"
        DownloadManager.ERROR_HTTP_DATA_ERROR -> "Network data error"
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Not enough storage space"
        DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "Too many redirects"
        DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> "Server rejected request"
        else -> "Download failed (code $code)"
    }
}
