package com.example.data.detectors

import com.example.data.DetectedMediaItem
import com.example.data.MediaCategory
import com.example.data.SocialPlatform
import com.example.data.UrlValidator
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.TimeUnit

enum class DetectedMediaType(val label: String) {
    VIDEO("Video"),
    AUDIO("Audio"),
    IMAGE("Image"),
    YOUTUBE_VIDEO("YouTube Video"),
    YOUTUBE_SHORTS("YouTube Shorts"),
    WEBPAGE("Webpage"),
    UNKNOWN("Unsupported")
}

data class DetectionMetadata(
    val title: String,
    val authorOrChannel: String? = null,
    val thumbnailUrl: String? = null,
    val description: String? = null,
    val contentType: String? = null,
    val contentLengthBytes: Long = -1L,
    val supportsRangeRequests: Boolean = false,
    val suggestedFileName: String? = null,
    val sourceUrl: String = "",
    val finalUrl: String = "",
    val metadataSource: String = "HTTP Probe"
)

data class YouTubeVideoInfo(
    val videoId: String,
    val title: String,
    val channelName: String?,
    val thumbnailUrl: String,
    val watchUrl: String,
    val embedUrl: String,
    val isShorts: Boolean = false,
    val durationLabel: String? = null,
    val viewCountLabel: String? = null,
    val dataSource: String = "oEmbed"
)

data class DetectionError(
    val code: String,
    val userMessage: String,
    val isExpiredOrMissing: Boolean = false,
    val isNetworkError: Boolean = false,
    val isUnsupportedFormat: Boolean = false
)

data class DetectionResult(
    val platformName: String,
    val platform: SocialPlatform,
    val mediaType: DetectedMediaType,
    val metadata: DetectionMetadata,
    val isDownloadEligible: Boolean,
    val isPlaybackAvailable: Boolean,
    val errorInfo: DetectionError? = null,
    val explanationMessage: String? = null,
    val items: List<DetectedMediaItem> = emptyList(),
    val youtubeInfo: YouTubeVideoInfo? = null
) {
    val isDirectFile: Boolean
        get() = isDownloadEligible && items.size == 1
}

enum class InspectionStepStatus {
    PENDING,
    RUNNING,
    COMPLETED,
    WARNING,
    FAILED
}

data class InspectionStep(
    val index: Int,
    val title: String,
    val detail: String,
    val status: InspectionStepStatus
)

/**
 * Shared OkHttp client factory enforcing safe redirect validation (SSRF + HTTPS),
 * strict timeouts, and no private-network access on every redirect hop.
 */
object HttpSafetyClient {
    const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 ClipFetch/2.0"

    private val redirectSafetyInterceptor = Interceptor { chain ->
        var request = chain.request()
        var response = chain.proceed(request)
        var redirectCount = 0
        val maxRedirects = 5

        while (response.code in listOf(301, 302, 303, 307, 308) && redirectCount < maxRedirects) {
            val location = response.header("Location") ?: break
            val nextUrl = UrlValidator.resolveRelative(request.url.toString(), location)
                ?: run {
                    response.close()
                    throw SecurityException("Blocked redirect to an unsafe or invalid URL.")
                }
            if (!nextUrl.startsWith("https://", ignoreCase = true)) {
                response.close()
                throw SecurityException("Blocked redirect to non-HTTPS destination.")
            }
            if (!isPublicResolvableHost(nextUrl)) {
                response.close()
                throw SecurityException("Blocked redirect to a private or local network address.")
            }
            response.close()
            request = request.newBuilder().url(nextUrl).build()
            response = chain.proceed(request)
            redirectCount++
        }

        if (redirectCount >= maxRedirects && response.code in listOf(301, 302, 303, 307, 308)) {
            response.close()
            throw IOException("Too many redirects while checking this link.")
        }
        response
    }

    val defaultClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(redirectSafetyInterceptor)
            .build()
    }

    fun isPublicResolvableHost(url: String): Boolean {
        return try {
            val host = URI(url).host ?: return false
            if (UrlValidator.isBlockedHost(host)) return false
            val addresses = InetAddress.getAllByName(host)
            addresses.isNotEmpty() && addresses.none { UrlValidator.isPrivateAddress(it) }
        } catch (_: Exception) {
            false
        }
    }

    fun readCappedBody(resp: Response, maxBytes: Long = 512 * 1024L): String {
        val source = resp.body?.source() ?: return ""
        source.request(maxBytes)
        val count = minOf(source.buffer.size, maxBytes)
        return source.buffer.readByteArray(count).toString(Charsets.UTF_8)
    }

    fun mapCategory(mediaType: DetectedMediaType): MediaCategory = when (mediaType) {
        DetectedMediaType.VIDEO, DetectedMediaType.YOUTUBE_VIDEO, DetectedMediaType.YOUTUBE_SHORTS -> MediaCategory.VIDEO
        DetectedMediaType.AUDIO -> MediaCategory.AUDIO
        DetectedMediaType.IMAGE -> MediaCategory.IMAGE
        else -> MediaCategory.OTHER
    }
}
