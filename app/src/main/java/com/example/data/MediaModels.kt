package com.example.data

import java.util.Locale

enum class MediaCategory(val label: String) {
    VIDEO("Video"),
    AUDIO("Audio"),
    IMAGE("Image"),
    OTHER("File")
}

enum class DownloadStatus(val label: String) {
    QUEUED("Queued"),
    DOWNLOADING("Downloading"),
    PAUSED("Paused"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    LOCAL("Imported")
}

enum class SocialPlatform(
    val displayName: String,
    val badgeLabel: String,
    val accentHex: Long,
    val isRestrictedByPolicy: Boolean
) {
    YOUTUBE("YouTube Video", "YT", 0xFFEF4444, true),
    YOUTUBE_SHORTS("YouTube Shorts", "SHORTS", 0xFFFF0033, true),
    TIKTOK("TikTok Video", "TIKTOK", 0xFF18181B, true),
    INSTAGRAM("Instagram Reel / Post", "IG", 0xFFE1306C, true),
    FACEBOOK("Facebook Video / Reel", "FB", 0xFF1877F2, true),
    X_TWITTER("X / Twitter", "X", 0xFF0F172A, true),
    VIMEO("Vimeo", "VIMEO", 0xFF0EA5E9, false),
    DAILYMOTION("Dailymotion", "DM", 0xFF2563EB, false),
    PINTEREST("Pinterest", "PIN", 0xFFE60023, false),
    DIRECT_MEDIA("Direct Media", "DIRECT", 0xFF6D28D9, false),
    WEB_PAGE("Web Video Page", "WEB", 0xFF7C3AED, false)
}

data class PlatformLinkInfo(
    val platform: SocialPlatform,
    val title: String,
    val author: String? = null,
    val thumbnailUrl: String? = null,
    val officialNote: String
)

data class DetectedMediaItem(
    val url: String,
    val title: String,
    val mimeType: String,
    val formatLabel: String,
    val category: MediaCategory,
    val contentLengthBytes: Long = -1L,
    val thumbnailUrl: String? = null,
    val sourceHost: String = "",
    val qualityHint: String = "Original",
    val supportsRange: Boolean = false
)

data class AnalysisResult(
    val pageTitle: String,
    val originalUrl: String,
    val items: List<DetectedMediaItem>,
    val isDirectFile: Boolean,
    val platformInfo: PlatformLinkInfo? = null
)

data class OpenMediaHub(
    val id: String,
    val name: String,
    val tagline: String,
    val url: String,
    val accentColorHex: Long,
    val categoryBadge: String
)

data class PlatformShortcut(
    val id: String,
    val name: String,
    val badge: String,
    val url: String,
    val accentHex: Long,
    val supportsDirectSave: Boolean
)

data class SampleMediaPreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val badge: String,
    val url: String,
    val thumbnailUrl: String?,
    val category: MediaCategory
)

object OpenMediaCatalog {
    val platformShortcuts = listOf(
        PlatformShortcut("yt", "YouTube", "YT", "https://m.youtube.com/", 0xFFEF4444, false),
        PlatformShortcut("shorts", "Shorts", "9:16", "https://m.youtube.com/shorts", 0xFFFF0033, false),
        PlatformShortcut("tiktok", "TikTok", "TT", "https://www.tiktok.com/", 0xFF1E1B2E, false),
        PlatformShortcut("ig", "Instagram", "IG", "https://www.instagram.com/", 0xFFE1306C, false),
        PlatformShortcut("fb", "Facebook", "FB", "https://m.facebook.com/watch/", 0xFF1877F2, false),
        PlatformShortcut("archive", "Direct MP4", "MP4", "https://archive.org/details/movies", 0xFF7C3AED, true)
    )

    val samplePresets = listOf(
        SampleMediaPreset(
            id = "sample_bunny",
            label = "Big Buck Bunny",
            subtitle = "HD Short Film",
            badge = "MP4",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
            thumbnailUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/BigBuckBunny.jpg",
            category = MediaCategory.VIDEO
        ),
        SampleMediaPreset(
            id = "sample_elephants",
            label = "Elephants Dream",
            subtitle = "Blender Open Movie",
            badge = "MP4",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
            thumbnailUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/ElephantsDream.jpg",
            category = MediaCategory.VIDEO
        ),
        SampleMediaPreset(
            id = "sample_sintel",
            label = "Sintel Trailer",
            subtitle = "Open Cinema Clip",
            badge = "MP4",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
            thumbnailUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/Sintel.jpg",
            category = MediaCategory.VIDEO
        ),
        SampleMediaPreset(
            id = "sample_audio",
            label = "SoundHelix Track",
            subtitle = "Demo Stereo Audio",
            badge = "MP3",
            url = "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3",
            thumbnailUrl = null,
            category = MediaCategory.AUDIO
        ),
        SampleMediaPreset(
            id = "sample_image",
            label = "Tears of Steel",
            subtitle = "HD Poster Frame",
            badge = "JPG",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/TearsOfSteel.jpg",
            thumbnailUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/TearsOfSteel.jpg",
            category = MediaCategory.IMAGE
        )
    )

    val hubs = listOf(
        OpenMediaHub(
            id = "archive",
            name = "Internet Archive",
            tagline = "Public movies & audio",
            url = "https://archive.org/details/movies",
            accentColorHex = 0xFF7C3AED,
            categoryBadge = "Direct"
        ),
        OpenMediaHub(
            id = "wikimedia",
            name = "Wikimedia Commons",
            tagline = "Open video & photos",
            url = "https://commons.wikimedia.org/wiki/Main_Page",
            accentColorHex = 0xFF0EA5E9,
            categoryBadge = "CC"
        ),
        OpenMediaHub(
            id = "pexels",
            name = "Pexels Videos",
            tagline = "Free HD stock clips",
            url = "https://www.pexels.com/videos/",
            accentColorHex = 0xFF10B981,
            categoryBadge = "HD"
        ),
        OpenMediaHub(
            id = "pixabay",
            name = "Pixabay Audio",
            tagline = "Royalty-free music",
            url = "https://pixabay.com/music/",
            accentColorHex = 0xFFF59E0B,
            categoryBadge = "MP3"
        ),
        OpenMediaHub(
            id = "mixkit",
            name = "Mixkit Clips",
            tagline = "Creators video vault",
            url = "https://mixkit.co/free-stock-video/",
            accentColorHex = 0xFFC026D3,
            categoryBadge = "Free"
        ),
        OpenMediaHub(
            id = "blender",
            name = "Blender Open",
            tagline = "Open animated films",
            url = "https://studio.blender.org/films/",
            accentColorHex = 0xFF6366F1,
            categoryBadge = "4K"
        )
    )
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "Unknown size"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}

fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

fun formatSpeed(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return ""
    val kb = bytesPerSec / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB/s", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB/s", kb)
        else -> "$bytesPerSec B/s"
    }
}

fun formatEta(seconds: Long): String {
    if (seconds <= 0L) return ""
    val hrs = seconds / 3600
    val mins = (seconds % 3600) / 60
    val secs = seconds % 60
    return when {
        hrs > 0 -> "${hrs}h ${mins}m left"
        mins > 0 -> "${mins}m ${secs}s left"
        else -> "${secs}s left"
    }
}

