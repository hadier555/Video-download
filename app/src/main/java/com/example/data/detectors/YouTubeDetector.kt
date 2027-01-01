package com.example.data.detectors

import com.example.BuildConfig
import com.example.data.SocialPlatform
import com.example.data.UrlValidator
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

/**
 * Official YouTube integration using only YouTube Data API v3 (when YOUTUBE_API_KEY
 * is configured via BuildConfig / Secrets panel) and YouTube's official oEmbed API.
 *
 * Strictly complies with YouTube Terms of Service:
 * - Never scrapes YouTube HTML pages
 * - Never extracts internal streaming URLs
 * - Never downloads or converts YouTube audiovisual content
 */
class YouTubeDetector(
    private val client: OkHttpClient = HttpSafetyClient.defaultClient,
    private val apiKeyProvider: () -> String = { resolveYouTubeApiKey() }
) {
    companion object {
        const val OFFICIAL_MESSAGE =
            "YouTube videos cannot be downloaded through this official integration. You can watch this video using YouTube."

        private val videoIdRegex = Regex("^[A-Za-z0-9_-]{11}$")

        fun resolveYouTubeApiKey(): String {
            return try {
                val raw = BuildConfig.YOUTUBE_API_KEY.trim()
                if (raw.isBlank() || raw == "MY_YOUTUBE_API_KEY") "" else raw
            } catch (_: Exception) {
                ""
            }
        }

        fun isYouTubeUrl(url: String): Boolean {
            val host = UrlValidator.hostOf(url).lowercase(Locale.US)
            return host == "youtu.be" ||
                host.endsWith("youtube.com") ||
                host.endsWith("youtube-nocookie.com")
        }

        fun isShortsUrl(url: String): Boolean {
            return try {
                val path = URI(url).path?.lowercase(Locale.US).orEmpty()
                path.startsWith("/shorts/") || path == "/shorts"
            } catch (_: Exception) {
                url.contains("/shorts/", ignoreCase = true)
            }
        }

        /**
         * Extracts and strictly validates an 11-character YouTube video ID from official URL patterns:
         * - youtube.com/watch?v=VIDEO_ID
         * - youtu.be/VIDEO_ID
         * - youtube.com/shorts/VIDEO_ID
         * - youtube.com/embed/VIDEO_ID
         * - youtube.com/live/VIDEO_ID
         * - youtube-nocookie.com/embed/VIDEO_ID
         */
        fun extractVideoId(rawUrl: String): String? {
            return try {
                val uri = URI(rawUrl)
                val host = uri.host?.lowercase(Locale.US)?.removePrefix("www.") ?: return null
                val pathSegments = uri.path.orEmpty().trim('/').split('/').filter { it.isNotBlank() }

                val candidate = when {
                    host == "youtu.be" -> pathSegments.firstOrNull()
                    host.endsWith("youtube.com") || host.endsWith("youtube-nocookie.com") -> {
                        val first = pathSegments.firstOrNull()?.lowercase(Locale.US)
                        when {
                            first == "shorts" || first == "embed" || first == "live" || first == "v" ->
                                pathSegments.getOrNull(1)
                            first == "watch" || pathSegments.isEmpty() -> {
                                parseQueryParam(uri.rawQuery, "v")
                            }
                            else -> parseQueryParam(uri.rawQuery, "v")
                        }
                    }
                    else -> null
                }?.trim()

                candidate?.takeIf { videoIdRegex.matches(it) }
            } catch (_: Exception) {
                null
            }
        }

        fun formatIsoDuration(iso: String?): String? {
            if (iso.isNullOrBlank()) return null
            val match = Regex("""PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?""").find(iso) ?: return null
            val hours = match.groupValues[1].toIntOrNull() ?: 0
            val minutes = match.groupValues[2].toIntOrNull() ?: 0
            val seconds = match.groupValues[3].toIntOrNull() ?: 0
            return if (hours > 0) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%d:%02d", minutes, seconds)
            }
        }

        private fun formatViewCount(raw: String?): String? {
            val count = raw?.toLongOrNull() ?: return null
            return when {
                count >= 1_000_000_000L -> String.format(Locale.US, "%.1fB views", count / 1_000_000_000.0)
                count >= 1_000_000L -> String.format(Locale.US, "%.1fM views", count / 1_000_000.0)
                count >= 1_000L -> String.format(Locale.US, "%.1fK views", count / 1_000.0)
                else -> "$count views"
            }
        }

        private fun parseQueryParam(rawQuery: String?, key: String): String? {
            if (rawQuery.isNullOrBlank()) return null
            return rawQuery.split('&')
                .mapNotNull { pair ->
                    val idx = pair.indexOf('=')
                    if (idx <= 0) null
                    else pair.substring(0, idx) to pair.substring(idx + 1)
                }
                .firstOrNull { it.first == key }
                ?.second
                ?.let {
                    try {
                        URLDecoder.decode(it, "UTF-8")
                    } catch (_: Exception) {
                        it
                    }
                }
        }
    }

    fun detect(url: String): DetectionResult {
        val shorts = isShortsUrl(url)
        val platform = if (shorts) SocialPlatform.YOUTUBE_SHORTS else SocialPlatform.YOUTUBE
        val videoId = extractVideoId(url)

        if (videoId == null) {
            return DetectionResult(
                platformName = platform.displayName,
                platform = platform,
                mediaType = DetectedMediaType.UNKNOWN,
                metadata = DetectionMetadata(
                    title = "Invalid YouTube Link",
                    sourceUrl = url,
                    finalUrl = url,
                    metadataSource = "Validator"
                ),
                isDownloadEligible = false,
                isPlaybackAvailable = false,
                errorInfo = DetectionError(
                    code = "INVALID_YOUTUBE_ID",
                    userMessage = "This YouTube link is missing a valid 11-character video ID. Please copy a complete watch, Shorts, or youtu.be link."
                ),
                explanationMessage = OFFICIAL_MESSAGE
            )
        }

        val watchUrl = if (shorts) {
            "https://www.youtube.com/shorts/$videoId"
        } else {
            "https://www.youtube.com/watch?v=$videoId"
        }
        val embedUrl = "https://www.youtube-nocookie.com/embed/$videoId?enablejsapi=1&playsinline=1&rel=0"
        val defaultThumb = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

        val apiKey = apiKeyProvider()
        val videoInfo = fetchFromDataApiV3(videoId, watchUrl, embedUrl, shorts, defaultThumb, apiKey)
            ?: fetchFromOEmbed(videoId, watchUrl, embedUrl, shorts, defaultThumb)
            ?: YouTubeVideoInfo(
                videoId = videoId,
                title = if (shorts) "YouTube Short ($videoId)" else "YouTube Video ($videoId)",
                channelName = null,
                thumbnailUrl = defaultThumb,
                watchUrl = watchUrl,
                embedUrl = embedUrl,
                isShorts = shorts,
                dataSource = "Video ID"
            )

        return DetectionResult(
            platformName = platform.displayName,
            platform = platform,
            mediaType = if (shorts) DetectedMediaType.YOUTUBE_SHORTS else DetectedMediaType.YOUTUBE_VIDEO,
            metadata = DetectionMetadata(
                title = videoInfo.title,
                authorOrChannel = videoInfo.channelName,
                thumbnailUrl = videoInfo.thumbnailUrl,
                sourceUrl = url,
                finalUrl = watchUrl,
                metadataSource = videoInfo.dataSource
            ),
            isDownloadEligible = false,
            isPlaybackAvailable = true,
            explanationMessage = OFFICIAL_MESSAGE,
            items = emptyList(),
            youtubeInfo = videoInfo
        )
    }

    private fun fetchFromDataApiV3(
        videoId: String,
        watchUrl: String,
        embedUrl: String,
        isShorts: Boolean,
        defaultThumb: String,
        apiKey: String
    ): YouTubeVideoInfo? {
        if (apiKey.isBlank()) return null
        val apiUrl = "https://www.googleapis.com/youtube/v3/videos" +
            "?part=snippet,contentDetails,statistics&id=${URLEncoder.encode(videoId, "UTF-8")}&key=${URLEncoder.encode(apiKey, "UTF-8")}"
        return try {
            val req = Request.Builder()
                .url(apiUrl)
                .get()
                .header("User-Agent", HttpSafetyClient.USER_AGENT)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = HttpSafetyClient.readCappedBody(resp, 128 * 1024L)
                val items = JSONObject(body).optJSONArray("items") ?: return null
                if (items.length() == 0) return null
                val entry = items.getJSONObject(0)
                val snippet = entry.optJSONObject("snippet") ?: return null
                val thumbs = snippet.optJSONObject("thumbnails")
                val bestThumb = thumbs?.optJSONObject("maxres")?.optString("url")
                    ?: thumbs?.optJSONObject("standard")?.optString("url")
                    ?: thumbs?.optJSONObject("high")?.optString("url")
                    ?: thumbs?.optJSONObject("medium")?.optString("url")
                    ?: defaultThumb
                val contentDetails = entry.optJSONObject("contentDetails")
                val statistics = entry.optJSONObject("statistics")

                YouTubeVideoInfo(
                    videoId = videoId,
                    title = snippet.optString("title").ifBlank { "YouTube Video" },
                    channelName = snippet.optString("channelTitle").takeIf { it.isNotBlank() },
                    thumbnailUrl = bestThumb.takeIf { it.startsWith("https://", true) } ?: defaultThumb,
                    watchUrl = watchUrl,
                    embedUrl = embedUrl,
                    isShorts = isShorts,
                    durationLabel = formatIsoDuration(contentDetails?.optString("duration")),
                    viewCountLabel = formatViewCount(statistics?.optString("viewCount")),
                    dataSource = "YouTube Data API v3"
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchFromOEmbed(
        videoId: String,
        watchUrl: String,
        embedUrl: String,
        isShorts: Boolean,
        defaultThumb: String
    ): YouTubeVideoInfo? {
        val oEmbedUrl = "https://www.youtube.com/oembed?url=${URLEncoder.encode(watchUrl, "UTF-8")}&format=json"
        return try {
            val req = Request.Builder()
                .url(oEmbedUrl)
                .get()
                .header("User-Agent", HttpSafetyClient.USER_AGENT)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = HttpSafetyClient.readCappedBody(resp, 64 * 1024L)
                val json = JSONObject(body)
                val title = json.optString("title").takeIf { it.isNotBlank() } ?: return null
                val author = json.optString("author_name").takeIf { it.isNotBlank() }
                val thumb = json.optString("thumbnail_url")
                    .takeIf { it.startsWith("https://", true) } ?: defaultThumb
                YouTubeVideoInfo(
                    videoId = videoId,
                    title = title,
                    channelName = author,
                    thumbnailUrl = thumb,
                    watchUrl = watchUrl,
                    embedUrl = embedUrl,
                    isShorts = isShorts,
                    dataSource = "YouTube oEmbed"
                )
            }
        } catch (_: Exception) {
            null
        }
    }
}
