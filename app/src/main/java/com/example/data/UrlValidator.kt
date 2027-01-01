package com.example.data

import android.net.Uri
import android.webkit.MimeTypeMap
import java.net.InetAddress
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

object UrlValidator {

    val supportedVideoExtensions = setOf("mp4", "webm", "mov")
    val supportedAudioExtensions = setOf("mp3", "m4a", "wav", "ogg")
    val supportedImageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif")

    private val allVideoExtensions = supportedVideoExtensions + setOf("mkv", "m4v", "3gp", "avi", "ogv")
    private val allAudioExtensions = supportedAudioExtensions + setOf("aac", "flac", "opus")
    private val allImageExtensions = supportedImageExtensions + setOf("bmp")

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

    fun upgradeToHttps(url: String): String =
        if (url.startsWith("http://", ignoreCase = true)) {
            "https://" + url.substring(7)
        } else {
            url
        }

    fun isSafeWebUrl(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        return try {
            val uri = URI(raw)
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
            if (scheme != "https" && scheme != "http") return false
            val host = uri.host?.lowercase(Locale.US) ?: return false
            host.isNotBlank() && !isBlockedHost(host)
        } catch (_: Exception) {
            false
        }
    }

    fun isSafeHttpsUrl(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        return try {
            val uri = URI(raw)
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
            if (scheme != "https") return false
            val host = uri.host?.lowercase(Locale.US) ?: return false
            host.isNotBlank() && !isBlockedHost(host)
        } catch (_: Exception) {
            false
        }
    }

    fun isBlockedHost(host: String): Boolean {
        val lower = host.lowercase(Locale.US).trim('[', ']')
        if (lower.isBlank()) return true
        if (lower == "localhost" ||
            lower.endsWith(".local") ||
            lower.endsWith(".localhost") ||
            lower.endsWith(".internal")
        ) {
            return true
        }
        if (lower == "169.254.169.254" || lower == "0.0.0.0" || lower == "::1" || lower == "::") {
            return true
        }
        // Check IPv4-mapped IPv6 addresses like ::ffff:127.0.0.1
        val normalizedIp = if (lower.startsWith("::ffff:")) lower.removePrefix("::ffff:") else lower
        return try {
            if (normalizedIp.matches(Regex("""^\d{1,3}(\.\d{1,3}){3}$"""))) {
                val parts = normalizedIp.split(".").map { it.toInt() }
                if (parts.any { it !in 0..255 }) return true
                // Block CGNAT 100.64.0.0/10 and unspecified 0.0.0.0/8
                if (parts[0] == 0) return true
                if (parts[0] == 100 && parts[1] in 64..127) return true
                val addr = InetAddress.getByName(normalizedIp)
                isPrivateAddress(addr)
            } else if (normalizedIp.contains(":")) {
                val addr = InetAddress.getByName(normalizedIp)
                isPrivateAddress(addr)
            } else {
                false
            }
        } catch (_: Exception) {
            true
        }
    }

    fun isPrivateAddress(addr: InetAddress): Boolean {
        val bytes = addr.address
        val isUniqueLocalIpv6 = bytes.size == 16 && ((bytes[0].toInt() and 0xFE) == 0xFC)
        val isCgnat = bytes.size == 4 &&
            (bytes[0].toInt() and 0xFF) == 100 &&
            (bytes[1].toInt() and 0xFF) in 64..127
        val isUnspecifiedIpv4 = bytes.size == 4 && (bytes[0].toInt() and 0xFF) == 0
        return addr.isLoopbackAddress ||
            addr.isSiteLocalAddress ||
            addr.isLinkLocalAddress ||
            addr.isAnyLocalAddress ||
            addr.isMulticastAddress ||
            isUniqueLocalIpv6 ||
            isCgnat ||
            isUnspecifiedIpv4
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
        return ext in allVideoExtensions || ext in allAudioExtensions || ext in allImageExtensions
    }

    fun isSupportedMediaExtension(ext: String?): Boolean {
        val clean = ext?.lowercase(Locale.US) ?: return false
        return clean in supportedVideoExtensions ||
            clean in supportedAudioExtensions ||
            clean in supportedImageExtensions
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
            !cleanServer.startsWith("text/html") &&
            !cleanServer.startsWith("application/xhtml")
        ) {
            return cleanServer
        }
        val ext = extractExtension(url)
        if (ext != null) {
            val mapped = try {
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            } catch (_: Exception) {
                null
            }
            if (!mapped.isNullOrBlank()) return mapped
            return mimeForExtension(ext)
        }
        return cleanServer ?: "application/octet-stream"
    }

    fun mimeForExtension(ext: String): String = when (ext.lowercase(Locale.US)) {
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

    fun extensionForMime(mimeType: String): String? {
        val clean = mimeType.substringBefore(";").trim().lowercase(Locale.US)
        return when (clean) {
            "video/mp4", "video/x-mp4" -> "mp4"
            "video/webm" -> "webm"
            "video/quicktime" -> "mov"
            "video/x-matroska" -> "mkv"
            "audio/mpeg", "audio/mp3" -> "mp3"
            "audio/mp4", "audio/x-m4a", "audio/aac" -> "m4a"
            "audio/wav", "audio/x-wav", "audio/wave" -> "wav"
            "audio/ogg", "application/ogg" -> "ogg"
            "image/jpeg", "image/jpg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            else -> try {
                MimeTypeMap.getSingleton().getExtensionFromMimeType(clean)
            } catch (_: Exception) {
                null
            }
        }
    }

    fun categorize(mimeType: String, url: String): MediaCategory {
        val lowerMime = mimeType.substringBefore(";").trim().lowercase(Locale.US)
        val ext = extractExtension(url)
        return when {
            lowerMime.startsWith("video/") -> MediaCategory.VIDEO
            lowerMime.startsWith("audio/") || lowerMime == "application/ogg" -> MediaCategory.AUDIO
            lowerMime.startsWith("image/") -> MediaCategory.IMAGE
            ext in allVideoExtensions -> MediaCategory.VIDEO
            ext in allAudioExtensions -> MediaCategory.AUDIO
            ext in allImageExtensions -> MediaCategory.IMAGE
            else -> MediaCategory.OTHER
        }
    }

    fun formatBadge(mimeType: String, url: String): String {
        val fromMime = extensionForMime(mimeType)
        if (!fromMime.isNullOrBlank() && fromMime != "bin") {
            return fromMime.uppercase(Locale.US)
        }
        val ext = extractExtension(url)
        if (!ext.isNullOrBlank() && isSupportedMediaExtension(ext)) return ext.uppercase(Locale.US)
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
        val decoded = try {
            Uri.decode(rawName)
        } catch (_: Exception) {
            rawName
        }
        val withoutExt = decoded.substringBeforeLast(".")
            .replace(Regex("""[_+\-]+"""), " ")
            .trim()
        return withoutExt.ifBlank { "Media File" }.take(64)
    }

    /**
     * Resolves a safe filename prioritizing the server MIME type so scripts like
     * `/download.php?id=123` returning `video/mp4` are saved as `.mp4` instead of `.php`.
     */
    fun sanitizeFileName(title: String, mimeType: String, url: String): String {
        val mimeExt = extensionForMime(mimeType)
        val urlExt = extractExtension(url)?.takeIf { isSupportedMediaExtension(it) }
        val ext = mimeExt?.takeIf { it.isNotBlank() }
            ?: urlExt
            ?: when (categorize(mimeType, url)) {
                MediaCategory.VIDEO -> "mp4"
                MediaCategory.AUDIO -> "mp3"
                MediaCategory.IMAGE -> "jpg"
                MediaCategory.OTHER -> "bin"
            }

        val cleanBase = title
            .replace(Regex("""\.\.+"""), ".")
            .replace(Regex("""[\\/:*?"<>|]"""), " ")
            .replace(Regex("""[^a-zA-Z0-9._\- ]"""), "")
            .trim()
            .replace(Regex("""\s+"""), "_")
            .trim('.', '_')
            .take(56)
            .ifBlank { "clipfetch_media" }

        val knownTrailing = extractExtension("https://x.com/$cleanBase")
        val stripped = if (knownTrailing != null && knownTrailing != ext &&
            knownTrailing in setOf("php", "asp", "aspx", "jsp", "html", "htm")
        ) {
            cleanBase.substringBeforeLast(".").ifBlank { "clipfetch_media" }
        } else {
            cleanBase
        }

        return if (stripped.lowercase(Locale.US).endsWith(".$ext")) {
            stripped
        } else {
            "$stripped.$ext"
        }
    }

    /**
     * Parses Content-Disposition supporting both RFC 5987 `filename*=UTF-8''...`
     * and standard `filename="..."` headers while stripping path separators.
     */
    fun parseContentDispositionFilename(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val rfc5987 = Regex("""filename\*\s*=\s*(?:UTF-8|utf-8)''([^;\r\n]+)""")
            .find(header)?.groupValues?.getOrNull(1)?.trim()
        val rawName = if (!rfc5987.isNullOrBlank()) {
            try {
                URLDecoder.decode(rfc5987, "UTF-8")
            } catch (_: Exception) {
                rfc5987
            }
        } else {
            Regex("""filename\s*=\s*(?:"([^"]+)"|'([^']+)'|([^;\r\n]+))""", RegexOption.IGNORE_CASE)
                .find(header)
                ?.let { match ->
                    match.groupValues[1].ifBlank { match.groupValues[2] }.ifBlank { match.groupValues[3] }
                }
                ?.trim()
        } ?: return null

        val baseName = rawName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("""[\\/:*?"<>|]"""), "")
            .trim()
        return baseName.substringBeforeLast(".").ifBlank { baseName }.take(64).ifBlank { null }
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
