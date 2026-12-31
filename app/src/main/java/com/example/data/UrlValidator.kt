package com.example.data

import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.net.toUri
import java.net.InetAddress
import java.net.URI
import java.util.Locale

object UrlValidator {

    private val videoExtensions = setOf("mp4", "webm", "mkv", "mov", "m4v", "3gp", "avi", "ogv")
    private val audioExtensions = setOf("mp3", "m4a", "wav", "ogg", "aac", "flac", "opus")
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

    fun extractFirstHttpUrl(rawText: String): String? {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return null
        val urlRegex = Regex("""https?://[^\s<>"'()]+""", RegexOption.IGNORE_CASE)
        val found = urlRegex.find(trimmed)?.value
        if (found != null) return normalizeUrl(found)
        if (!trimmed.contains(" ") && trimmed.contains(".")) {
            return normalizeUrl("https://$trimmed")
        }
        return null
    }

    fun normalizeUrl(raw: String): String? {
        val candidate = raw.trim()
        if (candidate.isEmpty()) return null
        val withScheme = if (candidate.startsWith("http://", ignoreCase = true) ||
            candidate.startsWith("https://", ignoreCase = true)
        ) {
            candidate
        } else if (!candidate.contains("://")) {
            "https://$candidate"
        } else {
            return null
        }

        return try {
            val uri = URI(withScheme)
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
            if (scheme != "https" && scheme != "http") return null
            val host = uri.host?.lowercase(Locale.US) ?: return null
            if (host.isBlank() || isBlockedHost(host)) return null
            uri.toString()
        } catch (_: Exception) {
            null
        }
    }

    fun isSafeWebUrl(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        return try {
            val uri = raw.toUri()
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
            if (scheme != "https" && scheme != "http") return false
            val host = uri.host?.lowercase(Locale.US) ?: return false
            host.isNotBlank() && !isBlockedHost(host)
        } catch (_: Exception) {
            false
        }
    }

    fun isBlockedHost(host: String): Boolean {
        val lower = host.lowercase(Locale.US).trim('[', ']')
        if (lower == "localhost" || lower.endsWith(".local") || lower.endsWith(".localhost")) {
            return true
        }
        if (lower == "169.254.169.254" || lower == "0.0.0.0" || lower == "::1") {
            return true
        }
        return try {
            if (lower.matches(Regex("""^\d{1,3}(\.\d{1,3}){3}$"""))) {
                val parts = lower.split(".").map { it.toInt() }
                if (parts.any { it !in 0..255 }) return true
                val addr = InetAddress.getByName(lower)
                addr.isLoopbackAddress ||
                    addr.isSiteLocalAddress ||
                    addr.isLinkLocalAddress ||
                    addr.isAnyLocalAddress ||
                    addr.isMulticastAddress
            } else {
                false
            }
        } catch (_: Exception) {
            true
        }
    }

    fun detectPlatform(url: String): SocialPlatform {
        val host = hostOf(url).lowercase(Locale.US)
        val path = try {
            URI(url).path?.lowercase(Locale.US).orEmpty()
        } catch (_: Exception) {
            url.lowercase(Locale.US)
        }
        return when {
            isDirectMediaUrl(url) -> SocialPlatform.DIRECT_MEDIA
            host == "youtu.be" || host.endsWith("youtube.com") || host.endsWith("youtube-nocookie.com") -> {
                if (path.startsWith("/shorts/") || path == "/shorts") {
                    SocialPlatform.YOUTUBE_SHORTS
                } else {
                    SocialPlatform.YOUTUBE
                }
            }
            host.endsWith("tiktok.com") -> SocialPlatform.TIKTOK
            host.endsWith("instagram.com") || host == "instagr.am" -> SocialPlatform.INSTAGRAM
            host.endsWith("facebook.com") || host == "fb.watch" || host == "fb.com" -> SocialPlatform.FACEBOOK
            host == "x.com" || host.endsWith(".x.com") || host.endsWith("twitter.com") -> SocialPlatform.X_TWITTER
            host.endsWith("vimeo.com") -> SocialPlatform.VIMEO
            host.endsWith("dailymotion.com") || host == "dai.ly" -> SocialPlatform.DAILYMOTION
            host.endsWith("pinterest.com") || host == "pin.it" -> SocialPlatform.PINTEREST
            else -> SocialPlatform.WEB_PAGE
        }
    }

    fun isDirectMediaUrl(url: String): Boolean {
        val ext = extractExtension(url) ?: return false
        return ext in videoExtensions || ext in audioExtensions || ext in imageExtensions
    }

    fun extractExtension(url: String): String? {
        val cleanPath = try {
            URI(url).path ?: url
        } catch (_: Exception) {
            url.substringBefore("?").substringBefore("#")
        }
        val dotIndex = cleanPath.lastIndexOf('.')
        val slashIndex = cleanPath.lastIndexOf('/')
        if (dotIndex <= slashIndex || dotIndex == cleanPath.lastIndex) return null
        val ext = cleanPath.substring(dotIndex + 1).lowercase(Locale.US)
        return ext.takeIf { it.length in 2..5 && it.all(Char::isLetterOrDigit) }
    }

    fun guessMimeType(url: String, serverMime: String? = null): String {
        val cleanServer = serverMime?.substringBefore(";")?.trim()?.lowercase(Locale.US)
        if (!cleanServer.isNullOrBlank() &&
            cleanServer != "application/octet-stream" &&
            !cleanServer.startsWith("text/html")
        ) {
            return cleanServer
        }
        val ext = extractExtension(url)
        if (ext != null) {
            val mapped = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            if (!mapped.isNullOrBlank()) return mapped
            return when (ext) {
                "mp4", "m4v" -> "video/mp4"
                "webm" -> "video/webm"
                "mkv" -> "video/x-matroska"
                "mov" -> "video/quicktime"
                "mp3" -> "audio/mpeg"
                "m4a" -> "audio/mp4"
                "wav" -> "audio/wav"
                "ogg" -> "audio/ogg"
                "opus" -> "audio/opus"
                "flac" -> "audio/flac"
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "webp" -> "image/webp"
                "gif" -> "image/gif"
                else -> "application/octet-stream"
            }
        }
        return cleanServer ?: "application/octet-stream"
    }

    fun categorize(mimeType: String, url: String): MediaCategory {
        val lowerMime = mimeType.lowercase(Locale.US)
        val ext = extractExtension(url)
        return when {
            lowerMime.startsWith("video/") || ext in videoExtensions -> MediaCategory.VIDEO
            lowerMime.startsWith("audio/") || ext in audioExtensions -> MediaCategory.AUDIO
            lowerMime.startsWith("image/") || ext in imageExtensions -> MediaCategory.IMAGE
            else -> MediaCategory.OTHER
        }
    }

    fun formatBadge(mimeType: String, url: String): String {
        val ext = extractExtension(url)
        if (!ext.isNullOrBlank()) return ext.uppercase(Locale.US)
        val sub = mimeType.substringAfter("/", "").substringBefore(";").trim().uppercase(Locale.US)
        return when (sub) {
            "MPEG" -> "MP3"
            "QUICKTIME" -> "MOV"
            "X-MATROSKA" -> "MKV"
            "JPEG" -> "JPG"
            "" -> "FILE"
            else -> sub.take(5)
        }
    }

    fun deriveTitleFromUrl(url: String): String {
        val path = try {
            URI(url).path ?: ""
        } catch (_: Exception) {
            url.substringBefore("?")
        }
        val rawName = path.substringAfterLast("/").ifBlank { "media_file" }
        val decoded = Uri.decode(rawName)
        val withoutExt = decoded.substringBeforeLast(".")
            .replace(Regex("""[_+\-]+"""), " ")
            .trim()
        return withoutExt.ifBlank { "Media File" }.take(64)
    }

    fun sanitizeFileName(title: String, mimeType: String, url: String): String {
        val ext = extractExtension(url)
            ?: MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
            ?: when (categorize(mimeType, url)) {
                MediaCategory.VIDEO -> "mp4"
                MediaCategory.AUDIO -> "mp3"
                MediaCategory.IMAGE -> "jpg"
                MediaCategory.OTHER -> "bin"
            }
        val cleanBase = title
            .replace(Regex("""[^a-zA-Z0-9._\- ]"""), "")
            .trim()
            .replace(Regex("""\s+"""), "_")
            .trim('.', '_')
            .take(56)
            .ifBlank { "clipfetch_media" }
        val finalBase = if (cleanBase.lowercase(Locale.US).endsWith(".$ext")) {
            cleanBase
        } else {
            "$cleanBase.$ext"
        }
        return finalBase
    }

    fun hostOf(url: String): String {
        return try {
            URI(url).host?.removePrefix("www.") ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    fun resolveRelative(baseUrl: String, relativeOrAbsolute: String): String? {
        val trimmed = relativeOrAbsolute.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("data:", true) || trimmed.startsWith("javascript:", true) ||
            trimmed.startsWith("blob:", true)
        ) {
            return null
        }
        return try {
            val resolved = URI(baseUrl).resolve(trimmed).toString()
            normalizeUrl(resolved)
        } catch (_: Exception) {
            null
        }
    }

    fun toBrowserUrlOrSearch(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return "https://archive.org/details/movies"
        if (!trimmed.contains(" ") && (trimmed.contains(".") || trimmed.startsWith("http", true))) {
            normalizeUrl(trimmed)?.let { return it }
        }
        val encoded = Uri.encode(trimmed)
        return "https://duckduckgo.com/?q=$encoded"
    }
}
