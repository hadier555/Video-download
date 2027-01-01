package com.example.data.detectors

import com.example.data.DetectedMediaItem
import com.example.data.MediaCategory
import com.example.data.SocialPlatform
import com.example.data.UrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Orchestrates the 5-step Link Inspection pipeline across modular detectors:
 * 1. Validate URL
 * 2. Identify Platform
 * 3. Retrieve Permitted Metadata
 * 4. Check Download Eligibility
 * 5. Return Structured DetectionResult
 */
class MediaDetectionEngine(
    private val client: OkHttpClient = HttpSafetyClient.defaultClient,
    private val youTubeDetector: YouTubeDetector = YouTubeDetector(client),
    private val directMediaDetector: DirectMediaDetector = DirectMediaDetector(client),
    private val unsupportedWebsiteDetector: UnsupportedWebsiteDetector = UnsupportedWebsiteDetector(client),
    private val hostSafetyCheck: (String) -> Boolean = { HttpSafetyClient.isPublicResolvableHost(it) }
) {
    suspend fun inspect(
        rawInput: String,
        onStepUpdate: (List<InspectionStep>) -> Unit = {}
    ): Result<DetectionResult> = withContext(Dispatchers.IO) {
        val steps = mutableListOf(
            InspectionStep(1, "Validate URL", "Checking link syntax and HTTPS security", InspectionStepStatus.RUNNING),
            InspectionStep(2, "Identify Platform", "Matching website and media detector", InspectionStepStatus.PENDING),
            InspectionStep(3, "Retrieve Metadata", "Fetching permitted title, type, and size", InspectionStepStatus.PENDING),
            InspectionStep(4, "Check Eligibility", "Verifying download & playback rules", InspectionStepStatus.PENDING),
            InspectionStep(5, "Prepare Preview", "Building the appropriate interface", InspectionStepStatus.PENDING)
        )
        fun emit() = onStepUpdate(steps.toList())
        emit()

        // STEP 1: Validate URL
        val extracted = UrlValidator.extractFirstHttpUrl(rawInput)
        if (extracted == null) {
            steps[0] = steps[0].copy(detail = "Invalid or unsafe URL", status = InspectionStepStatus.FAILED)
            emit()
            return@withContext Result.failure(
                IllegalArgumentException("Please enter a valid http:// or https:// media or website URL.")
            )
        }

        val normalized = if (extracted.startsWith("http://", ignoreCase = true)) {
            UrlValidator.upgradeToHttps(extracted)
        } else {
            extracted
        }

        if (!normalized.startsWith("https://", ignoreCase = true)) {
            steps[0] = steps[0].copy(detail = "HTTPS required for safe downloads", status = InspectionStepStatus.FAILED)
            emit()
            return@withContext Result.failure(
                IllegalArgumentException("For your security, only HTTPS links are supported.")
            )
        }

        if (UrlValidator.isBlockedHost(UrlValidator.hostOf(normalized)) || !hostSafetyCheck(normalized)) {
            steps[0] = steps[0].copy(detail = "Blocked private or unreachable host", status = InspectionStepStatus.FAILED)
            emit()
            return@withContext Result.failure(
                SecurityException("Could not safely resolve host. Localhost, private network addresses, and unreachable domains are blocked.")
            )
        }

        steps[0] = steps[0].copy(detail = "Valid public HTTPS URL", status = InspectionStepStatus.COMPLETED)
        steps[1] = steps[1].copy(status = InspectionStepStatus.RUNNING)
        emit()

        // STEP 2: Identify Platform
        val platform = UrlValidator.detectPlatform(normalized)
        steps[1] = steps[1].copy(
            detail = "Detected ${platform.displayName}",
            status = InspectionStepStatus.COMPLETED
        )
        steps[2] = steps[2].copy(status = InspectionStepStatus.RUNNING)
        emit()

        // STEP 3: Retrieve Permitted Metadata
        if (YouTubeDetector.isYouTubeUrl(normalized)) {
            val ytResult = youTubeDetector.detect(normalized)
            val failed = ytResult.errorInfo != null
            steps[2] = steps[2].copy(
                detail = if (failed) "Invalid YouTube ID" else "Loaded via ${ytResult.metadata.metadataSource}",
                status = if (failed) InspectionStepStatus.FAILED else InspectionStepStatus.COMPLETED
            )
            steps[3] = steps[3].copy(
                detail = if (failed) "Cannot play invalid link" else "Official playback only (no download)",
                status = if (failed) InspectionStepStatus.FAILED else InspectionStepStatus.WARNING
            )
            steps[4] = steps[4].copy(
                detail = if (failed) "Showing error details" else "Opening YouTube Preview",
                status = if (failed) InspectionStepStatus.FAILED else InspectionStepStatus.COMPLETED
            )
            emit()
            return@withContext Result.success(ytResult)
        }

        if (platform.isRestrictedByPolicy) {
            val restricted = unsupportedWebsiteDetector.buildRestrictedPlatformResult(normalized, platform)
            steps[2] = steps[2].copy(detail = "Public preview retrieved", status = InspectionStepStatus.COMPLETED)
            steps[3] = steps[3].copy(detail = "Direct download not supported", status = InspectionStepStatus.WARNING)
            steps[4] = steps[4].copy(detail = "Showing website options", status = InspectionStepStatus.COMPLETED)
            emit()
            return@withContext Result.success(restricted)
        }

        // Probe directly downloadable media headers safely
        when (val probe = directMediaDetector.inspect(normalized)) {
            is DirectMediaDetector.ProbeOutcome.DirectMedia -> {
                val res = probe.result
                steps[2] = steps[2].copy(
                    detail = "${res.metadata.contentType ?: "Media"} • ${res.metadata.metadataSource}",
                    status = InspectionStepStatus.COMPLETED
                )
                steps[3] = steps[3].copy(
                    detail = "Eligible for authorized download",
                    status = InspectionStepStatus.COMPLETED
                )
                steps[4] = steps[4].copy(detail = "Opening Supported Media Preview", status = InspectionStepStatus.COMPLETED)
                emit()
                return@withContext Result.success(res)
            }

            is DirectMediaDetector.ProbeOutcome.Error -> {
                val res = probe.result
                steps[2] = steps[2].copy(
                    detail = res.errorInfo?.code ?: "Probe error",
                    status = InspectionStepStatus.FAILED
                )
                steps[3] = steps[3].copy(detail = "Not downloadable", status = InspectionStepStatus.FAILED)
                steps[4] = steps[4].copy(detail = "Showing error details", status = InspectionStepStatus.FAILED)
                emit()
                return@withContext Result.success(res)
            }

            is DirectMediaDetector.ProbeOutcome.Webpage,
            DirectMediaDetector.ProbeOutcome.NotDirectMedia -> {
                val pageResult = inspectStaticHtmlPage(normalized, platform)
                steps[2] = steps[2].copy(
                    detail = if (pageResult.items.isNotEmpty()) {
                        "Found ${pageResult.items.size} direct media link(s)"
                    } else {
                        "Webpage scanned (no direct files)"
                    },
                    status = InspectionStepStatus.COMPLETED
                )
                steps[3] = steps[3].copy(
                    detail = if (pageResult.isDownloadEligible) "Direct media eligible" else "Website only",
                    status = if (pageResult.isDownloadEligible) InspectionStepStatus.COMPLETED else InspectionStepStatus.WARNING
                )
                steps[4] = steps[4].copy(detail = "Ready to review", status = InspectionStepStatus.COMPLETED)
                emit()
                return@withContext Result.success(pageResult)
            }
        }
    }

    private fun inspectStaticHtmlPage(url: String, platform: SocialPlatform): DetectionResult {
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
                    return unsupportedWebsiteDetector.buildUnsupportedPageResult(
                        url = finalUrl,
                        platform = platform,
                        title = UrlValidator.hostOf(finalUrl),
                        thumbnailUrl = null,
                        customMessage = "Could not load this page (HTTP ${resp.code}). The link may be expired or require login."
                    )
                }
                val html = HttpSafetyClient.readCappedBody(resp, 512 * 1024L)
                val title = UnsupportedWebsiteDetector.extractMeta(html, "og:title")
                    ?: UnsupportedWebsiteDetector.extractTitle(html)
                    ?: UrlValidator.hostOf(finalUrl)
                val ogImage = UnsupportedWebsiteDetector.extractMeta(html, "og:image")
                    ?.let { UrlValidator.resolveRelative(finalUrl, it) }

                val foundUrls = linkedSetOf<String>()
                Regex(
                    """<meta[^>]+(?:property|name)=["'](?:og:video(?::url|:secure_url)?|og:audio(?::url|:secure_url)?|twitter:player:stream)["'][^>]+content=["']([^"']+)["']""",
                    RegexOption.IGNORE_CASE
                ).findAll(html).forEach { match ->
                    UrlValidator.resolveRelative(finalUrl, match.groupValues[1])?.let { foundUrls.add(it) }
                }
                Regex(
                    """<(?:video|audio|source)[^>]+src=["']([^"']+)["']""",
                    RegexOption.IGNORE_CASE
                ).findAll(html).forEach { match ->
                    UrlValidator.resolveRelative(finalUrl, match.groupValues[1])?.let { foundUrls.add(it) }
                }
                Regex(
                    """https?://[^"'<>\s\\]+?\.(?:mp4|webm|mov|mp3|m4a|wav|ogg)(?:\?[^"'<>\s\\]*)?""",
                    RegexOption.IGNORE_CASE
                ).findAll(html).forEach { match ->
                    val cleaned = match.value.replace("\\/", "/")
                    UrlValidator.normalizeUrl(cleaned)?.let { foundUrls.add(it) }
                }

                val items = foundUrls
                    .filter { it.startsWith("https://", true) }
                    .take(24)
                    .mapIndexed { index, mediaUrl ->
                        val mime = UrlValidator.guessMimeType(mediaUrl)
                        val category = UrlValidator.categorize(mime, mediaUrl)
                        val baseTitle = UrlValidator.deriveTitleFromUrl(mediaUrl)
                        DetectedMediaItem(
                            url = mediaUrl,
                            title = if (baseTitle.equals("Media File", true)) "$title #${index + 1}" else baseTitle,
                            mimeType = mime,
                            formatLabel = UrlValidator.formatBadge(mime, mediaUrl),
                            category = category,
                            contentLengthBytes = -1L,
                            thumbnailUrl = if (category == MediaCategory.IMAGE) mediaUrl else ogImage,
                            sourceHost = UrlValidator.hostOf(mediaUrl),
                            qualityHint = if (category == MediaCategory.VIDEO) "Detected Video" else "Detected Audio"
                        )
                    }

                if (items.isEmpty()) {
                    unsupportedWebsiteDetector.buildUnsupportedPageResult(
                        url = finalUrl,
                        platform = platform,
                        title = title,
                        thumbnailUrl = ogImage
                    )
                } else {
                    DetectionResult(
                        platformName = UrlValidator.hostOf(finalUrl).ifBlank { platform.displayName },
                        platform = platform,
                        mediaType = if (items.first().category == MediaCategory.AUDIO) DetectedMediaType.AUDIO else DetectedMediaType.VIDEO,
                        metadata = DetectionMetadata(
                            title = title,
                            thumbnailUrl = ogImage,
                            sourceUrl = url,
                            finalUrl = finalUrl,
                            metadataSource = "HTML Media Tags"
                        ),
                        isDownloadEligible = true,
                        isPlaybackAvailable = true,
                        explanationMessage = "Found ${items.size} direct media URLs on this page.",
                        items = items
                    )
                }
            }
        } catch (e: Exception) {
            unsupportedWebsiteDetector.buildUnsupportedPageResult(
                url = url,
                platform = platform,
                title = UrlValidator.hostOf(url),
                thumbnailUrl = null,
                customMessage = "Could not inspect this webpage (${e.message ?: "network error"})."
            )
        }
    }
}
