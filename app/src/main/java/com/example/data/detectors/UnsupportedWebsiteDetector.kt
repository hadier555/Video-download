package com.example.data.detectors

import com.example.data.SocialPlatform
import com.example.data.UrlValidator
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Handles restricted social websites (TikTok, Instagram, Facebook, X/Twitter)
 * and general webpages that do not expose authorized direct media downloads.
 */
class UnsupportedWebsiteDetector(
    private val client: OkHttpClient = HttpSafetyClient.defaultClient
) {
    fun buildRestrictedPlatformResult(url: String, platform: SocialPlatform): DetectionResult {
        val pageMeta = fetchPublicOpenGraph(url, platform.displayName)
        val explanation = when (platform) {
            SocialPlatform.TIKTOK,
            SocialPlatform.INSTAGRAM,
            SocialPlatform.FACEBOOK,
            SocialPlatform.X_TWITTER ->
                "${platform.displayName} does not allow third-party direct video downloading due to platform restrictions and access controls. You can open this link on the website or official app, or bookmark it."
            else ->
                "This website does not provide an authorized direct media file download. You can open it in the built-in Browser or official website."
        }
        return DetectionResult(
            platformName = platform.displayName,
            platform = platform,
            mediaType = DetectedMediaType.WEBPAGE,
            metadata = pageMeta.copy(
                title = pageMeta.title.ifBlank { platform.displayName },
                sourceUrl = url,
                finalUrl = pageMeta.finalUrl.ifBlank { url }
            ),
            isDownloadEligible = false,
            isPlaybackAvailable = false,
            explanationMessage = explanation,
            items = emptyList()
        )
    }

    fun buildUnsupportedPageResult(
        url: String,
        platform: SocialPlatform,
        title: String?,
        thumbnailUrl: String?,
        customMessage: String? = null
    ): DetectionResult {
        val host = UrlValidator.hostOf(url).ifBlank { platform.displayName }
        return DetectionResult(
            platformName = if (platform == SocialPlatform.WEB_PAGE) host else platform.displayName,
            platform = platform,
            mediaType = DetectedMediaType.WEBPAGE,
            metadata = DetectionMetadata(
                title = title?.ifBlank { host } ?: host,
                thumbnailUrl = thumbnailUrl,
                sourceUrl = url,
                finalUrl = url,
                metadataSource = "OpenGraph"
            ),
            isDownloadEligible = false,
            isPlaybackAvailable = false,
            explanationMessage = customMessage
                ?: "No authorized directly downloadable MP4, WebM, MOV, MP3, M4A, WAV, OGG, or image file was found on this webpage. You can open the website to view it directly.",
            items = emptyList()
        )
    }

    private fun fetchPublicOpenGraph(url: String, fallbackTitle: String): DetectionMetadata {
        return try {
            val req = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", HttpSafetyClient.USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
                .build()
            client.newCall(req).execute().use { resp ->
                val finalUrl = resp.request.url.toString()
                if (!resp.isSuccessful) {
                    return DetectionMetadata(title = fallbackTitle, sourceUrl = url, finalUrl = finalUrl)
                }
                val html = HttpSafetyClient.readCappedBody(resp, 256 * 1024L)
                val ogTitle = extractMeta(html, "og:title")
                    ?: extractTitle(html)
                    ?: fallbackTitle
                val ogImage = extractMeta(html, "og:image")
                    ?.let { UrlValidator.resolveRelative(finalUrl, it) }
                val ogDesc = extractMeta(html, "og:description")
                DetectionMetadata(
                    title = ogTitle,
                    thumbnailUrl = ogImage,
                    description = ogDesc,
                    sourceUrl = url,
                    finalUrl = finalUrl,
                    metadataSource = "OpenGraph"
                )
            }
        } catch (_: Exception) {
            DetectionMetadata(title = fallbackTitle, sourceUrl = url, finalUrl = url)
        }
    }

    companion object {
        fun extractTitle(html: String): String? =
            Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(html)
                ?.groupValues?.getOrNull(1)
                ?.replace(Regex("""\s+"""), " ")
                ?.trim()
                ?.take(80)
                ?.ifBlank { null }

        fun extractMeta(html: String, property: String): String? =
            Regex(
                """<meta[^>]+(?:property|name)=["']${Regex.escape(property)}["'][^>]+content=["']([^"']+)["']""",
                RegexOption.IGNORE_CASE
            ).find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
    }
}
