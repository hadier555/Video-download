package com.example.data

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class MediaLinkAnalyzer {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun analyze(rawInput: String): Result<AnalysisResult> = withContext(Dispatchers.IO) {
        val normalized = UrlValidator.extractFirstHttpUrl(rawInput)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Please enter a valid http:// or https:// video or webpage link.")
            )

        if (!normalized.startsWith("https://", ignoreCase = true)) {
            return@withContext Result.failure(
                IllegalArgumentException("For secure downloads, please use an https:// link.")
            )
        }

        if (!isPublicResolvableHost(normalized)) {
            return@withContext Result.failure(
                SecurityException("Links pointing to private or local networks are not allowed.")
            )
        }

        val platform = UrlValidator.detectPlatform(normalized)

        try {
            // Fast path for recognized restricted social platforms: fetch real public metadata (title/author/thumbnail)
            if (platform.isRestrictedByPolicy) {
                val info = fetchPlatformMetadata(normalized, platform)
                return@withContext Result.success(
                    AnalysisResult(
                        pageTitle = info.title,
                        originalUrl = normalized,
                        items = emptyList(),
                        isDirectFile = false,
                        platformInfo = info
                    )
                )
            }

            // Direct media probe via HTTP HEAD
            val probeResult = probeMediaHeaders(normalized)
            if (probeResult != null) {
                return@withContext Result.success(
                    AnalysisResult(
                        pageTitle = probeResult.title,
                        originalUrl = normalized,
                        items = listOf(probeResult),
                        isDirectFile = true,
                        platformInfo = PlatformLinkInfo(
                            platform = SocialPlatform.DIRECT_MEDIA,
                            title = probeResult.title,
                            thumbnailUrl = probeResult.thumbnailUrl,
                            officialNote = "Direct HTTPS media file ready to stream or save."
                        )
                    )
                )
            }

            if (UrlValidator.isDirectMediaUrl(normalized)) {
                val mime = UrlValidator.guessMimeType(normalized)
                val cat = UrlValidator.categorize(mime, normalized)
                val item = DetectedMediaItem(
                    url = normalized,
                    title = UrlValidator.deriveTitleFromUrl(normalized),
                    mimeType = mime,
                    formatLabel = UrlValidator.formatBadge(mime, normalized),
                    category = cat,
                    contentLengthBytes = -1L,
                    thumbnailUrl = if (cat == MediaCategory.IMAGE) normalized else null,
                    sourceHost = UrlValidator.hostOf(normalized),
                    qualityHint = if (cat == MediaCategory.VIDEO) "Direct Stream" else "Original"
                )
                return@withContext Result.success(
                    AnalysisResult(
                        pageTitle = item.title,
                        originalUrl = normalized,
                        items = listOf(item),
                        isDirectFile = true
                    )
                )
            }

            val htmlResult = fetchAndParseHtml(normalized, platform)
            Result.success(htmlResult)
        } catch (e: IOException) {
            if (platform.isRestrictedByPolicy) {
                val fallbackInfo = PlatformLinkInfo(
                    platform = platform,
                    title = platform.displayName,
                    officialNote = restrictedPlatformMessage(platform)
                )
                Result.success(
                    AnalysisResult(
                        pageTitle = fallbackInfo.title,
                        originalUrl = normalized,
                        items = emptyList(),
                        isDirectFile = false,
                        platformInfo = fallbackInfo
                    )
                )
            } else if (UrlValidator.isDirectMediaUrl(normalized)) {
                val mime = UrlValidator.guessMimeType(normalized)
                val cat = UrlValidator.categorize(mime, normalized)
                val item = DetectedMediaItem(
                    url = normalized,
                    title = UrlValidator.deriveTitleFromUrl(normalized),
                    mimeType = mime,
                    formatLabel = UrlValidator.formatBadge(mime, normalized),
                    category = cat,
                    contentLengthBytes = -1L,
                    thumbnailUrl = if (cat == MediaCategory.IMAGE) normalized else null,
                    sourceHost = UrlValidator.hostOf(normalized),
                    qualityHint = "Direct Link"
                )
                Result.success(
                    AnalysisResult(
                        pageTitle = item.title,
                        originalUrl = normalized,
                        items = listOf(item),
                        isDirectFile = true
                    )
                )
            } else {
                Result.failure(
                    IOException("Could not reach link (${e.message ?: "network error"}). Check the URL and internet connection.")
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun fetchPlatformMetadata(url: String, platform: SocialPlatform): PlatformLinkInfo {
        val encoded = Uri.encode(url)
        val oEmbedUrl = when (platform) {
            SocialPlatform.YOUTUBE, SocialPlatform.YOUTUBE_SHORTS ->
                "https://www.youtube.com/oembed?url=$encoded&format=json"
            SocialPlatform.TIKTOK ->
                "https://www.tiktok.com/oembed?url=$encoded"
            else -> null
        }

        if (oEmbedUrl != null) {
            try {
                val req = Request.Builder()
                    .url(oEmbedUrl)
                    .get()
                    .header("User-Agent", "Mozilla/5.0 (Android) ClipFetch/1.0")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val bodyStr = resp.body?.string()?.take(64 * 1024).orEmpty()
                        val json = JSONObject(bodyStr)
                        val title = json.optString("title").takeIf { it.isNotBlank() } ?: platform.displayName
                        val author = json.optString("author_name").takeIf { it.isNotBlank() }
                        val thumb = json.optString("thumbnail_url")
                            .takeIf { it.startsWith("https://", true) }
                        return PlatformLinkInfo(
                            platform = platform,
                            title = title,
                            author = author,
                            thumbnailUrl = thumb,
                            officialNote = restrictedPlatformMessage(platform)
                        )
                    }
                }
            } catch (_: Exception) {
                // Fall through to OpenGraph fallback
            }
        }

        // OpenGraph fallback for Instagram, Facebook, X/Twitter, etc.
        return try {
            val req = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 ClipFetch/1.0")
                .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
                .build()
            client.newCall(req).execute().use { resp ->
                val html = readCappedHtml(resp)
                val ogTitle = extractMetaContent(html, "og:title")
                    ?: extractHtmlTitle(html)
                    ?: platform.displayName
                val ogImage = extractMetaContent(html, "og:image")
                    ?.let { UrlValidator.resolveRelative(url, it) }
                PlatformLinkInfo(
                    platform = platform,
                    title = ogTitle,
                    thumbnailUrl = ogImage,
                    officialNote = restrictedPlatformMessage(platform)
                )
            }
        } catch (_: Exception) {
            PlatformLinkInfo(
                platform = platform,
                title = platform.displayName,
                officialNote = restrictedPlatformMessage(platform)
            )
        }
    }

    private fun restrictedPlatformMessage(platform: SocialPlatform): String =
        "${platform.displayName} restricts direct file downloads outside its official app/site. " +
            "You can bookmark this link, open it in the built-in Browser, open in the official app, or share it. " +
            "Direct HTTPS MP4/MP3/image links and open media sites download directly."

    private fun probeMediaHeaders(url: String): DetectedMediaItem? {
        val headReq = Request.Builder()
            .url(url)
            .head()
            .header("User-Agent", "Mozilla/5.0 (Android) ClipFetch/1.0")
            .build()

        try {
            client.newCall(headReq).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val finalUrl = resp.request.url.toString()
                if (!UrlValidator.isSafeWebUrl(finalUrl)) return null
                val contentType = resp.header("Content-Type")?.lowercase() ?: ""
                val isMediaMime = contentType.startsWith("video/") ||
                    contentType.startsWith("audio/") ||
                    contentType.startsWith("image/")
                val isDirectExt = UrlValidator.isDirectMediaUrl(finalUrl)
                if (!isMediaMime && !isDirectExt) return null

                val length = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                val mime = UrlValidator.guessMimeType(finalUrl, contentType)
                val category = UrlValidator.categorize(mime, finalUrl)
                val dispositionTitle = parseContentDispositionFilename(resp.header("Content-Disposition"))
                val title = dispositionTitle ?: UrlValidator.deriveTitleFromUrl(finalUrl)
                return DetectedMediaItem(
                    url = finalUrl,
                    title = title,
                    mimeType = mime,
                    formatLabel = UrlValidator.formatBadge(mime, finalUrl),
                    category = category,
                    contentLengthBytes = length,
                    thumbnailUrl = if (category == MediaCategory.IMAGE) finalUrl else null,
                    sourceHost = UrlValidator.hostOf(finalUrl),
                    qualityHint = when (category) {
                        MediaCategory.VIDEO -> if (length > 20_000_000L) "HD Original" else "Standard"
                        MediaCategory.AUDIO -> "Original Audio"
                        MediaCategory.IMAGE -> "Full Resolution"
                        MediaCategory.OTHER -> "Original"
                    }
                )
            }
        } catch (_: Exception) {
            return null
        }
    }

    private fun fetchAndParseHtml(url: String, platform: SocialPlatform): AnalysisResult {
        val req = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 ClipFetch/1.0")
            .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
            .build()

        client.newCall(req).execute().use { resp ->
            val finalUrl = resp.request.url.toString()
            if (!UrlValidator.isSafeWebUrl(finalUrl)) {
                throw SecurityException("Redirected to a disallowed host.")
            }
            if (!resp.isSuccessful) {
                throw IOException("Server returned HTTP ${resp.code}.")
            }

            val contentType = resp.header("Content-Type")?.lowercase() ?: ""
            if (contentType.startsWith("video/") || contentType.startsWith("audio/") || contentType.startsWith("image/")) {
                val mime = UrlValidator.guessMimeType(finalUrl, contentType)
                val category = UrlValidator.categorize(mime, finalUrl)
                val item = DetectedMediaItem(
                    url = finalUrl,
                    title = UrlValidator.deriveTitleFromUrl(finalUrl),
                    mimeType = mime,
                    formatLabel = UrlValidator.formatBadge(mime, finalUrl),
                    category = category,
                    contentLengthBytes = resp.header("Content-Length")?.toLongOrNull() ?: -1L,
                    thumbnailUrl = if (category == MediaCategory.IMAGE) finalUrl else null,
                    sourceHost = UrlValidator.hostOf(finalUrl)
                )
                return AnalysisResult(
                    pageTitle = item.title,
                    originalUrl = finalUrl,
                    items = listOf(item),
                    isDirectFile = true
                )
            }

            val html = readCappedHtml(resp)
            val title = extractMetaContent(html, "og:title")
                ?: extractHtmlTitle(html)
                ?: UrlValidator.hostOf(finalUrl)
            val ogImage = extractMetaContent(html, "og:image")
                ?.let { UrlValidator.resolveRelative(finalUrl, it) }

            val foundUrls = linkedSetOf<String>()
            val metaRegex = Regex(
                """<meta[^>]+(?:property|name)=["'](?:og:video(?::url|:secure_url)?|og:audio(?::url|:secure_url)?|twitter:player:stream)["'][^>]+content=["']([^"']+)["']""",
                RegexOption.IGNORE_CASE
            )
            metaRegex.findAll(html).forEach { match ->
                UrlValidator.resolveRelative(finalUrl, match.groupValues[1])?.let { foundUrls.add(it) }
            }

            val tagSrcRegex = Regex(
                """<(?:video|audio|source)[^>]+src=["']([^"']+)["']""",
                RegexOption.IGNORE_CASE
            )
            tagSrcRegex.findAll(html).forEach { match ->
                UrlValidator.resolveRelative(finalUrl, match.groupValues[1])?.let { foundUrls.add(it) }
            }

            val directMediaRegex = Regex(
                """https?://[^"'<>\s\\]+?\.(?:mp4|webm|mkv|mov|mp3|m4a|wav|ogg|flac)(?:\?[^"'<>\s\\]*)?""",
                RegexOption.IGNORE_CASE
            )
            directMediaRegex.findAll(html).forEach { match ->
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
                        qualityHint = when (category) {
                            MediaCategory.VIDEO -> "Detected Video"
                            MediaCategory.AUDIO -> "Detected Audio"
                            MediaCategory.IMAGE -> "Image Asset"
                            MediaCategory.OTHER -> "File"
                        }
                    )
                }

            val platformInfo = if (items.isEmpty()) {
                PlatformLinkInfo(
                    platform = platform,
                    title = title.ifBlank { "Webpage" },
                    thumbnailUrl = ogImage,
                    officialNote = "No direct MP4/MP3 stream was found in static page HTML. Open in the built-in Browser to detect dynamic HTML5 streams."
                )
            } else {
                null
            }

            return AnalysisResult(
                pageTitle = title.ifBlank { "Webpage" },
                originalUrl = finalUrl,
                items = items,
                isDirectFile = false,
                platformInfo = platformInfo
            )
        }
    }

    private fun readCappedHtml(resp: okhttp3.Response): String {
        val bodyBytes = resp.body?.source()?.let { source ->
            source.request(512 * 1024L)
            val count = minOf(source.buffer.size, 512 * 1024L)
            source.buffer.readByteArray(count)
        } ?: ByteArray(0)
        return bodyBytes.toString(Charsets.UTF_8)
    }

    private fun extractHtmlTitle(html: String): String? =
        Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)
            ?.groupValues?.getOrNull(1)
            ?.replace(Regex("""\s+"""), " ")
            ?.trim()
            ?.take(80)
            ?.ifBlank { null }

    private fun extractMetaContent(html: String, property: String): String? {
        val pattern = Regex(
            """<meta[^>]+(?:property|name)=["']${Regex.escape(property)}["'][^>]+content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        return pattern.find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun parseContentDispositionFilename(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val match = Regex("""filename\*?=(?:UTF-8'')?["']?([^"';]+)""", RegexOption.IGNORE_CASE)
            .find(header)
        return match?.groupValues?.getOrNull(1)?.substringBeforeLast(".")?.trim()?.take(64)
    }

    private fun isPublicResolvableHost(url: String): Boolean {
        return try {
            val host = java.net.URI(url).host ?: return false
            if (UrlValidator.isBlockedHost(host)) return false
            val addresses = java.net.InetAddress.getAllByName(host)
            addresses.isNotEmpty() && addresses.none { addr ->
                addr.isLoopbackAddress ||
                    addr.isSiteLocalAddress ||
                    addr.isLinkLocalAddress ||
                    addr.isAnyLocalAddress ||
                    addr.isMulticastAddress
            }
        } catch (_: Exception) {
            true
        }
    }
}
