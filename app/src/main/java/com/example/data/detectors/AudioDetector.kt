package com.example.data.detectors

import com.example.data.DetectedMediaItem
import com.example.data.MediaCategory
import com.example.data.SocialPlatform
import com.example.data.UrlValidator
import java.util.Locale

class AudioDetector {
    private val supportedMimes = setOf(
        "audio/mpeg",
        "audio/mp3",
        "audio/mp4",
        "audio/x-m4a",
        "audio/aac",
        "audio/wav",
        "audio/x-wav",
        "audio/wave",
        "audio/ogg",
        "application/ogg"
    )

    fun matches(mimeType: String?, url: String): Boolean {
        val cleanMime = mimeType?.substringBefore(";")?.trim()?.lowercase(Locale.US).orEmpty()
        val ext = UrlValidator.extractExtension(url)?.lowercase(Locale.US)
        return cleanMime in supportedMimes || ext in UrlValidator.supportedAudioExtensions
    }

    fun buildResult(metadata: DetectionMetadata): DetectionResult {
        val mime = UrlValidator.guessMimeType(metadata.finalUrl.ifBlank { metadata.sourceUrl }, metadata.contentType)
        val format = UrlValidator.formatBadge(mime, metadata.finalUrl.ifBlank { metadata.sourceUrl })
        val title = metadata.suggestedFileName
            ?: metadata.title.ifBlank { UrlValidator.deriveTitleFromUrl(metadata.finalUrl) }
        val item = DetectedMediaItem(
            url = metadata.finalUrl.ifBlank { metadata.sourceUrl },
            title = title,
            mimeType = mime,
            formatLabel = format,
            category = MediaCategory.AUDIO,
            contentLengthBytes = metadata.contentLengthBytes,
            thumbnailUrl = metadata.thumbnailUrl,
            sourceHost = UrlValidator.hostOf(metadata.finalUrl.ifBlank { metadata.sourceUrl }),
            qualityHint = if (metadata.supportsRangeRequests) "Resumable Audio" else "Direct Audio",
            supportsRange = metadata.supportsRangeRequests
        )
        return DetectionResult(
            platformName = "Direct Audio",
            platform = SocialPlatform.DIRECT_MEDIA,
            mediaType = DetectedMediaType.AUDIO,
            metadata = metadata.copy(title = title, contentType = mime),
            isDownloadEligible = true,
            isPlaybackAvailable = true,
            explanationMessage = "Authorized direct audio file ($format) verified and ready to play or download.",
            items = listOf(item)
        )
    }
}
