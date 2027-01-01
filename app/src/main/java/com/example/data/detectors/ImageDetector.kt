package com.example.data.detectors

import com.example.data.DetectedMediaItem
import com.example.data.MediaCategory
import com.example.data.SocialPlatform
import com.example.data.UrlValidator
import java.util.Locale

class ImageDetector {
    private val supportedMimes = setOf(
        "image/jpeg",
        "image/jpg",
        "image/png",
        "image/webp",
        "image/gif"
    )

    fun matches(mimeType: String?, url: String): Boolean {
        val cleanMime = mimeType?.substringBefore(";")?.trim()?.lowercase(Locale.US).orEmpty()
        val ext = UrlValidator.extractExtension(url)?.lowercase(Locale.US)
        return cleanMime in supportedMimes || ext in UrlValidator.supportedImageExtensions
    }

    fun buildResult(metadata: DetectionMetadata): DetectionResult {
        val finalUrl = metadata.finalUrl.ifBlank { metadata.sourceUrl }
        val mime = UrlValidator.guessMimeType(finalUrl, metadata.contentType)
        val format = UrlValidator.formatBadge(mime, finalUrl)
        val title = metadata.suggestedFileName
            ?: metadata.title.ifBlank { UrlValidator.deriveTitleFromUrl(finalUrl) }
        val item = DetectedMediaItem(
            url = finalUrl,
            title = title,
            mimeType = mime,
            formatLabel = format,
            category = MediaCategory.IMAGE,
            contentLengthBytes = metadata.contentLengthBytes,
            thumbnailUrl = finalUrl,
            sourceHost = UrlValidator.hostOf(finalUrl),
            qualityHint = "Full Resolution",
            supportsRange = metadata.supportsRangeRequests
        )
        return DetectionResult(
            platformName = "Direct Image",
            platform = SocialPlatform.DIRECT_MEDIA,
            mediaType = DetectedMediaType.IMAGE,
            metadata = metadata.copy(title = title, contentType = mime, thumbnailUrl = finalUrl),
            isDownloadEligible = true,
            isPlaybackAvailable = true,
            explanationMessage = "Authorized direct image ($format) verified and ready to preview or download.",
            items = listOf(item)
        )
    }
}
