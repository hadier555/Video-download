package com.example.data.detectors

import com.example.data.DetectedMediaItem
import com.example.data.MediaCategory
import com.example.data.SocialPlatform
import com.example.data.UrlValidator
import java.util.Locale

class VideoDetector {
    private val supportedMimes = setOf(
        "video/mp4",
        "video/webm",
        "video/quicktime",
        "video/x-mp4"
    )

    fun matches(mimeType: String?, url: String): Boolean {
        val cleanMime = mimeType?.substringBefore(";")?.trim()?.lowercase(Locale.US).orEmpty()
        val ext = UrlValidator.extractExtension(url)?.lowercase(Locale.US)
        return cleanMime in supportedMimes || ext in UrlValidator.supportedVideoExtensions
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
            category = MediaCategory.VIDEO,
            contentLengthBytes = metadata.contentLengthBytes,
            thumbnailUrl = metadata.thumbnailUrl,
            sourceHost = UrlValidator.hostOf(metadata.finalUrl.ifBlank { metadata.sourceUrl }),
            qualityHint = when {
                metadata.supportsRangeRequests -> "Resumable Video"
                metadata.contentLengthBytes > 25_000_000L -> "HD Video"
                else -> "Direct Video"
            },
            supportsRange = metadata.supportsRangeRequests
        )
        return DetectionResult(
            platformName = "Direct Video",
            platform = SocialPlatform.DIRECT_MEDIA,
            mediaType = DetectedMediaType.VIDEO,
            metadata = metadata.copy(title = title, contentType = mime),
            isDownloadEligible = true,
            isPlaybackAvailable = true,
            explanationMessage = "Authorized direct video file ($format) verified and ready to stream or download.",
            items = listOf(item)
        )
    }
}
