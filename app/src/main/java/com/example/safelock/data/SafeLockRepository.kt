package com.example.safelock.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import com.example.safelock.security.VaultCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.UUID
import javax.crypto.SecretKey

data class VaultImportProgress(
    val currentIndex: Int,
    val totalFiles: Int,
    val currentFileName: String,
    val bytesCopied: Long,
    val totalBytes: Long
) {
    val fraction: Float
        get() = when {
            totalFiles <= 0 -> 0f
            totalBytes > 0L -> ((currentIndex - 1) + (bytesCopied.toFloat() / totalBytes).coerceIn(0f, 1f)) / totalFiles
            else -> currentIndex.toFloat() / totalFiles
        }.coerceIn(0f, 1f)
}

data class VaultImportSummary(
    val importedCount: Int,
    val duplicateCount: Int,
    val failedCount: Int,
    val lastError: String? = null
)

class SafeLockRepository(
    context: Context,
    private val dao: VaultFileDao
) {
    private val appContext = context.applicationContext

    val vaultDir: File = File(appContext.filesDir, "safelock_vault").apply {
        if (!exists()) mkdirs()
        // Prevent any media scanners from touching private directory
        File(this, ".nomedia").apply {
            if (!exists()) try { createNewFile() } catch (_: Exception) {}
        }
    }

    val tempDir: File = File(appContext.cacheDir, "safelock_tmp").apply {
        if (!exists()) mkdirs()
    }

    val allFiles: Flow<List<VaultFileEntity>> = dao.observeAll()

    companion object {
        const val STORAGE_BUFFER_BYTES = 15L * 1024 * 1024 // 15 MB safety margin
        private val documentExtensions = setOf("pdf", "doc", "docx", "txt", "xls", "xlsx", "ppt", "pptx", "zip", "csv", "rtf")
        private val photoExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp")
        private val videoExtensions = setOf("mp4", "mkv", "mov", "webm", "m4v", "avi", "3gp")

        fun classifyCategory(mimeType: String?, fileName: String): VaultFileCategory {
            val mime = mimeType?.lowercase(Locale.US).orEmpty()
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
            return when {
                mime.startsWith("image/") || ext in photoExtensions -> VaultFileCategory.PHOTO
                mime.startsWith("video/") || ext in videoExtensions -> VaultFileCategory.VIDEO
                ext in documentExtensions ||
                    mime == "application/pdf" ||
                    mime.startsWith("text/") ||
                    mime.contains("word") ||
                    mime.contains("excel") ||
                    mime.contains("spreadsheet") ||
                    mime.contains("powerpoint") ||
                    mime.contains("presentation") ||
                    mime == "application/zip" -> VaultFileCategory.DOCUMENT
                else -> VaultFileCategory.OTHER
            }
        }

        fun hasEnoughSpace(requiredBytes: Long, availableBytes: Long): Boolean {
            if (requiredBytes <= 0L) return availableBytes > STORAGE_BUFFER_BYTES
            return availableBytes > requiredBytes + STORAGE_BUFFER_BYTES
        }
    }

    fun availableStorageBytes(): Long {
        return try {
            val stat = StatFs(appContext.filesDir.absolutePath)
            stat.availableBytes
        } catch (_: Exception) {
            Long.MAX_VALUE
        }
    }

    fun clearTempDecryptedFiles(secureOverwrite: Boolean = true) {
        try {
            tempDir.listFiles()?.forEach { file ->
                VaultCrypto.secureDelete(file, overwrite = secureOverwrite)
            }
        } catch (_: Exception) {
            // Best effort temp wipe
        }
    }

    suspend fun importUris(
        uris: List<Uri>,
        dataKey: SecretKey,
        forcedCategory: VaultFileCategory? = null,
        onProgress: (VaultImportProgress) -> Unit = {}
    ): VaultImportSummary = withContext(Dispatchers.IO) {
        var imported = 0
        var duplicates = 0
        var failed = 0
        var lastError: String? = null

        uris.forEachIndexed { idx, uri ->
            val meta = queryUriMetadata(uri)
            val displayName = meta.first
            val knownSize = meta.second
            val mimeType = appContext.contentResolver.getType(uri)
                ?: guessMimeFromName(displayName)
            val category = forcedCategory ?: classifyCategory(mimeType, displayName)

            val encFileName = "${UUID.randomUUID()}.slk"
            val partFile = File(vaultDir, "$encFileName.part")
            val finalFile = File(vaultDir, encFileName)

            try {
                val available = availableStorageBytes()
                if (!hasEnoughSpace(knownSize, available)) {
                    throw IOException("Not enough private storage space to encrypt '$displayName'.")
                }

                onProgress(
                    VaultImportProgress(
                        currentIndex = idx + 1,
                        totalFiles = uris.size,
                        currentFileName = displayName,
                        bytesCopied = 0L,
                        totalBytes = knownSize
                    )
                )

                val input = appContext.contentResolver.openInputStream(uri)
                    ?: throw IOException("Unable to open selected file '$displayName'.")

                val encResult = input.use { inStream ->
                    FileOutputStream(partFile).use { outStream ->
                        VaultCrypto.encryptStream(
                            input = inStream,
                            output = outStream,
                            dataKey = dataKey,
                            totalBytesHint = knownSize,
                            onProgress = { copied, total ->
                                onProgress(
                                    VaultImportProgress(
                                        currentIndex = idx + 1,
                                        totalFiles = uris.size,
                                        currentFileName = displayName,
                                        bytesCopied = copied,
                                        totalBytes = total
                                    )
                                )
                            }
                        )
                    }
                }

                // Prevent duplicate imports by comparing plaintext SHA-256
                val existing = dao.findByHash(encResult.sha256Hex)
                if (existing != null) {
                    VaultCrypto.secureDelete(partFile, overwrite = false)
                    duplicates++
                    return@forEachIndexed
                }

                if (!partFile.renameTo(finalFile)) {
                    throw IOException("Could not finalize encrypted file on disk.")
                }

                // Extract duration and encrypted thumbnail for photos & videos
                var durationMs = 0L
                var thumbFileName: String? = null
                if (category == VaultFileCategory.PHOTO || category == VaultFileCategory.VIDEO) {
                    val (thumbBytes, dur) = extractThumbnailAndDuration(uri, category)
                    durationMs = dur
                    if (thumbBytes != null && thumbBytes.isNotEmpty()) {
                        val candidateThumbName = "th_${UUID.randomUUID()}.slk"
                        val thumbFile = File(vaultDir, candidateThumbName)
                        try {
                            val encThumb = VaultCrypto.encryptBytes(thumbBytes, dataKey)
                            thumbFile.writeBytes(encThumb)
                            thumbFileName = candidateThumbName
                        } catch (_: Exception) {
                            thumbFile.delete()
                        }
                    }
                }

                dao.insert(
                    VaultFileEntity(
                        id = UUID.randomUUID().toString(),
                        displayName = displayName,
                        mimeType = mimeType,
                        category = category.name,
                        encryptedFileName = encFileName,
                        thumbnailFileName = thumbFileName,
                        sizeBytes = encResult.plaintextBytes,
                        encryptedSizeBytes = encResult.encryptedBytes,
                        durationMs = durationMs,
                        sha256Hash = encResult.sha256Hex
                    )
                )
                imported++
            } catch (e: Exception) {
                if (partFile.exists()) VaultCrypto.secureDelete(partFile, overwrite = false)
                if (finalFile.exists()) VaultCrypto.secureDelete(finalFile, overwrite = false)
                failed++
                lastError = e.message ?: "Failed to import '$displayName'."
            }
        }

        VaultImportSummary(
            importedCount = imported,
            duplicateCount = duplicates,
            failedCount = failed,
            lastError = lastError
        )
    }

    /**
     * Decrypts a vault entry into a private temporary file inside cacheDir/safelock_tmp/
     * for in-app viewing or playback. Caller MUST delete via [clearTempDecryptedFiles] on close.
     */
    suspend fun decryptToTempFile(entity: VaultFileEntity, dataKey: SecretKey): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encFile = resolveConfinedFile(vaultDir, entity.encryptedFileName)
                if (!encFile.exists()) throw IOException("Encrypted vault file is missing.")
                val ext = entity.displayName.substringAfterLast('.', "").take(8)
                    .replace(Regex("""[^a-zA-Z0-9]"""), "")
                    .ifBlank { "bin" }
                val tmpFile = File(tempDir, "view_${UUID.randomUUID()}.$ext")
                try {
                    FileInputStream(encFile).use { inStream ->
                        FileOutputStream(tmpFile).use { outStream ->
                            VaultCrypto.decryptStream(inStream, outStream, dataKey)
                        }
                    }
                    tmpFile
                } catch (e: Exception) {
                    VaultCrypto.secureDelete(tmpFile, overwrite = true)
                    throw e
                }
            }
        }

    suspend fun decryptThumbnailBytes(entity: VaultFileEntity, dataKey: SecretKey): ByteArray? =
        withContext(Dispatchers.IO) {
            val thumbName = entity.thumbnailFileName ?: return@withContext null
            try {
                val file = resolveConfinedFile(vaultDir, thumbName)
                if (!file.exists()) return@withContext null
                VaultCrypto.decryptBytes(file.readBytes(), dataKey)
            } catch (_: Exception) {
                null
            }
        }

    /**
     * Decrypts and exports a private vault entry directly to a user-chosen SAF destination URI.
     */
    suspend fun exportToUri(entity: VaultFileEntity, targetUri: Uri, dataKey: SecretKey): Result<Long> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encFile = resolveConfinedFile(vaultDir, entity.encryptedFileName)
                if (!encFile.exists()) throw IOException("Encrypted vault file is missing.")
                val out = appContext.contentResolver.openOutputStream(targetUri)
                    ?: throw IOException("Unable to write to the selected export destination.")
                FileInputStream(encFile).use { inStream ->
                    out.use { outStream ->
                        VaultCrypto.decryptStream(inStream, outStream, dataKey)
                    }
                }
            }
        }

    suspend fun renameFile(id: String, newName: String) = withContext(Dispatchers.IO) {
        val clean = newName
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .trim()
            .take(120)
        if (clean.isNotBlank()) {
            dao.rename(id, clean)
        }
    }

    suspend fun deleteFile(entity: VaultFileEntity, secureOverwrite: Boolean = true) =
        withContext(Dispatchers.IO) {
            try {
                val file = resolveConfinedFile(vaultDir, entity.encryptedFileName)
                VaultCrypto.secureDelete(file, overwrite = secureOverwrite)
            } catch (_: Exception) {
                // Keep deleting metadata
            }
            entity.thumbnailFileName?.let { thumb ->
                try {
                    val thumbFile = resolveConfinedFile(vaultDir, thumb)
                    VaultCrypto.secureDelete(thumbFile, overwrite = secureOverwrite)
                } catch (_: Exception) {}
            }
            dao.deleteById(entity.id)
        }

    suspend fun wipeAllVaultData() = withContext(Dispatchers.IO) {
        clearTempDecryptedFiles(secureOverwrite = true)
        vaultDir.listFiles()?.forEach { file ->
            if (file.name != ".nomedia") {
                VaultCrypto.secureDelete(file, overwrite = false)
            }
        }
        dao.deleteAll()
    }

    private fun resolveConfinedFile(baseDir: File, fileName: String): File {
        val baseCanonical = baseDir.canonicalFile
        val target = File(baseCanonical, fileName).canonicalFile
        if (!target.path.startsWith(baseCanonical.path + File.separator)) {
            throw SecurityException("Blocked invalid vault file path.")
        }
        return target
    }

    private fun queryUriMetadata(uri: Uri): Pair<String, Long> {
        var name = "private_file_${System.currentTimeMillis()}"
        var size = -1L
        try {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        name = cursor.getString(nameIdx)
                            .substringAfterLast('/')
                            .substringAfterLast('\\')
                            .ifBlank { name }
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx)
                    }
                }
            }
        } catch (_: Exception) {
            // Fallback to generated name
        }
        return name to size
    }

    private fun extractThumbnailAndDuration(uri: Uri, category: VaultFileCategory): Pair<ByteArray?, Long> {
        return try {
            if (category == VaultFileCategory.PHOTO) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                appContext.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, 360, 360)
                val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val bmp = appContext.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
                val bytes = bmp?.let { compressJpeg(it, 75) }
                bmp?.recycle()
                bytes to 0L
            } else {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(appContext, uri)
                    val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: 0L
                    val frame = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.getFrameAtTime(0L)
                    val scaled = frame?.let { scaleDown(it, 360) }
                    val bytes = scaled?.let { compressJpeg(it, 72) }
                    if (scaled !== frame) scaled?.recycle()
                    frame?.recycle()
                    bytes to duration
                } finally {
                    try { retriever.release() } catch (_: Exception) {}
                }
            }
        } catch (_: Exception) {
            null to 0L
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqW: Int, reqH: Int): Int {
        var inSampleSize = 1
        if (height > reqH || width > reqW) {
            val halfH = height / 2
            val halfW = width / 2
            while ((halfH / inSampleSize) >= reqH && (halfW / inSampleSize) >= reqW) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private fun scaleDown(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = minOf(maxDim.toFloat() / w, maxDim.toFloat() / h)
        return Bitmap.createScaledBitmap(
            bitmap,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    private fun compressJpeg(bitmap: Bitmap, quality: Int): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return out.toByteArray()
    }

    private fun guessMimeFromName(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase(Locale.US)) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "mp4" -> "video/mp4"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "mkv" -> "video/x-matroska"
            "pdf" -> "application/pdf"
            "txt" -> "text/plain"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "zip" -> "application/zip"
            else -> "application/octet-stream"
        }
    }
}
