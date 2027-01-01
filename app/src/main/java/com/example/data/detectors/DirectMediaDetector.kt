package com.example.data.detectors

import com.example.data.SocialPlatform
import com.example.data.UrlValidator
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.Locale

/**
 * Validates authorized directly downloadable media URLs via HEAD probe
 * with a safe `Range: bytes=0-0` GET fallback when servers block HEAD
 * or omit Content-Length / Accept-Ranges / Content-Disposition headers.
 */
class DirectMediaDetector(
    private val client: OkHttpClient = HttpSafetyClient.defaultClient,
    private val videoDetector: VideoDetector = VideoDetector(),
    private val audioDetector: AudioDetector = AudioDetector(),
    private val imageDetector: ImageDetector = ImageDetector()
) {
    sealed class ProbeOutcome {
        data class DirectMedia(val result: DetectionResult) : ProbeOutcome()
        data class Webpage(
            val finalUrl: String,
            val contentType: String
        ) : ProbeOutcome()
        data class Error(val result: DetectionResult) : ProbeOutcome()
        data object NotDirectMedia : ProbeOutcome()
    }

    fun inspect(url: String): ProbeOutcome {
        val headOutcome = tryProbe(url, useRangeGet = false)
        return when (headOutcome) {
            is ProbeOutcome.DirectMedia -> headOutcome
            is ProbeOutcome.Webpage -> headOutcome
            is ProbeOutcome.Error -> {
                // Retry with Range GET if server returned 405 Method Not Allowed or 403 on HEAD
                val code = headOutcome.result.errorInfo?.code
                if (code == "HTTP_405" || code == "HTTP_403") {
                    tryProbe(url, useRangeGet = true)
                } else {
                    headOutcome
                }
            }
            ProbeOutcome.NotDirectMedia -> {
                // Some CDNs return vague headers on HEAD; try single-byte Range GET if URL looks like media
                if (UrlValidator.isDirectMediaUrl(url)) {
                    tryProbe(url, useRangeGet = true)
                } else {
                    ProbeOutcome.NotDirectMedia
                }
            }
        }
    }

    private fun tryProbe(url: String, useRangeGet: Boolean): ProbeOutcome {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", HttpSafetyClient.USER_AGENT)
        val req = if (useRangeGet) {
            builder.get().header("Range", "bytes=0-0").build()
        } else {
            builder.head().build()
        }

        return try {
            client.newCall(req).execute().use { resp ->
                val finalUrl = resp.request.url.toString()
                if (!UrlValidator.isSafeWebUrl(finalUrl)) {
                    return ProbeOutcome.Error(
                        errorResult(
                            url = url,
                            finalUrl = finalUrl,
                            code = "UNSAFE_REDIRECT",
                            message = "This link redirected to an unsafe or private address and was blocked."
                        )
                    )
                }

                when (resp.code) {
                    404, 410 -> return ProbeOutcome.Error(
                        errorResult(
                            url = url,
                            finalUrl = finalUrl,
                            code = "HTTP_${resp.code}",
                            message = "This media link has expired or no longer exists (HTTP ${resp.code}).",
                            isExpired = true
                        )
                    )
                    401, 403 -> return ProbeOutcome.Error(
                        errorResult(
                            url = url,
                            finalUrl = finalUrl,
                            code = "HTTP_${resp.code}",
                            message = "Access denied (HTTP ${resp.code}). The link may require login, authorization, or may have expired.",
                            isExpired = resp.code == 403
                        )
                    )
                    405 -> return ProbeOutcome.Error(
                        errorResult(
                            url = url,
                            finalUrl = finalUrl,
                            code = "HTTP_405",
                            message = "Server rejected HEAD probe (HTTP 405)."
                        )
                    )
                    !in 200..299 -> return ProbeOutcome.Error(
                        errorResult(
                            url = url,
                            finalUrl = finalUrl,
                            code = "HTTP_${resp.code}",
                            message = "Server returned an unexpected error (HTTP ${resp.code})."
                        )
                    )
                }

                val rawContentType = resp.header("Content-Type")?.substringBefore(";")?.trim()?.lowercase(Locale.US).orEmpty()
                if (rawContentType.startsWith("text/html") || rawContentType.startsWith("application/xhtml")) {
                    return ProbeOutcome.Webpage(finalUrl = finalUrl, contentType = rawContentType)
                }

                val contentLength = resolveContentLength(resp)
                val supportsRange = resp.code == 206 ||
                    resp.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
                val dispositionTitle = UrlValidator.parseContentDispositionFilename(resp.header("Content-Disposition"))
                val mime = UrlValidator.guessMimeType(finalUrl, rawContentType)
                val title = dispositionTitle ?: UrlValidator.deriveTitleFromUrl(finalUrl)

                val metadata = DetectionMetadata(
                    title = title,
                    contentType = mime,
                    contentLengthBytes = contentLength,
                    supportsRangeRequests = supportsRange,
                    suggestedFileName = dispositionTitle,
                    sourceUrl = url,
                    finalUrl = finalUrl,
                    metadataSource = if (useRangeGet) "HTTP Range Probe" else "HTTP HEAD Probe"
                )

                val isZeroLengthKnown = contentLength == 0L
                if (isZeroLengthKnown) {
                    return ProbeOutcome.Error(
                        errorResult(
                            url = url,
                            finalUrl = finalUrl,
                            code = "EMPTY_RESPONSE",
                            message = "The server reported an empty 0-byte file. The link may be broken or expired.",
                            isExpired = true
                        )
                    )
                }

                when {
                    videoDetector.matches(mime, finalUrl) ->
                        ProbeOutcome.DirectMedia(videoDetector.buildResult(metadata))
                    audioDetector.matches(mime, finalUrl) ->
                        ProbeOutcome.DirectMedia(audioDetector.buildResult(metadata))
                    imageDetector.matches(mime, finalUrl) ->
                        ProbeOutcome.DirectMedia(imageDetector.buildResult(metadata))
                    rawContentType.startsWith("application/") && !UrlValidator.isDirectMediaUrl(finalUrl) ->
                        ProbeOutcome.Error(
                            errorResult(
                                url = url,
                                finalUrl = finalUrl,
                                code = "UNSUPPORTED_FORMAT",
                                message = "Unsupported file format ($rawContentType). Supported formats: MP4, WebM, MOV, MP3, M4A, WAV, OGG, JPG, PNG, WEBP, GIF.",
                                isUnsupported = true
                            )
                        )
                    rawContentType.startsWith("video/") || rawContentType.startsWith("audio/") || rawContentType.startsWith("image/") ->
                        ProbeOutcome.Error(
                            errorResult(
                                url = url,
                                finalUrl = finalUrl,
                                code = "UNSUPPORTED_FORMAT",
                                message = "Media type '$rawContentType' is not supported. Supported: MP4, WebM, MOV, MP3, M4A, WAV, OGG, JPG, JPEG, PNG, WEBP, GIF.",
                                isUnsupported = true
                            )
                        )
                    else -> ProbeOutcome.NotDirectMedia
                }
            }
        } catch (e: SecurityException) {
            ProbeOutcome.Error(
                errorResult(
                    url = url,
                    finalUrl = url,
                    code = "SECURITY_BLOCK",
                    message = e.message ?: "Blocked unsafe redirect or network address."
                )
            )
        } catch (e: IOException) {
            ProbeOutcome.Error(
                errorResult(
                    url = url,
                    finalUrl = url,
                    code = "NETWORK_ERROR",
                    message = "Network error while checking this URL: ${e.message ?: "connection timed out or interrupted"}",
                    isNetwork = true
                )
            )
        }
    }

    private fun resolveContentLength(resp: Response): Long {
        if (resp.code == 206) {
            val contentRange = resp.header("Content-Range")
            val totalStr = contentRange?.substringAfter("/", "")?.trim()
            val total = totalStr?.toLongOrNull()
            if (total != null && total >= 0L) return total
        }
        return resp.header("Content-Length")?.toLongOrNull() ?: -1L
    }

    private fun errorResult(
        url: String,
        finalUrl: String,
        code: String,
        message: String,
        isExpired: Boolean = false,
        isNetwork: Boolean = false,
        isUnsupported: Boolean = false
    ): DetectionResult = DetectionResult(
        platformName = "Direct Media",
        platform = SocialPlatform.DIRECT_MEDIA,
        mediaType = DetectedMediaType.UNKNOWN,
        metadata = DetectionMetadata(
            title = UrlValidator.deriveTitleFromUrl(finalUrl),
            sourceUrl = url,
            finalUrl = finalUrl,
            metadataSource = "Validation"
        ),
        isDownloadEligible = false,
        isPlaybackAvailable = false,
        errorInfo = DetectionError(
            code = code,
            userMessage = message,
            isExpiredOrMissing = isExpired,
            isNetworkError = isNetwork,
            isUnsupportedFormat = isUnsupported
        ),
        explanationMessage = message
    )
}
