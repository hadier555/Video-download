package com.example.ui.components

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.DownloadStatus
import com.example.data.MediaCategory
import com.example.ui.theme.AmberGold
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RoseError

@Composable
fun FormatBadge(
    text: String,
    category: MediaCategory,
    modifier: Modifier = Modifier
) {
    val accent = when (category) {
        MediaCategory.VIDEO -> MaterialTheme.colorScheme.primary
        MediaCategory.AUDIO -> MaterialTheme.colorScheme.secondary
        MediaCategory.IMAGE -> EmeraldSuccess
        MediaCategory.OTHER -> AmberGold
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = accent.copy(alpha = 0.16f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = accent,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
        )
    }
}

@Composable
fun StatusPill(
    status: DownloadStatus,
    modifier: Modifier = Modifier
) {
    val color = when (status) {
        DownloadStatus.COMPLETED, DownloadStatus.LOCAL -> EmeraldSuccess
        DownloadStatus.DOWNLOADING -> MaterialTheme.colorScheme.secondary
        DownloadStatus.QUEUED -> AmberGold
        DownloadStatus.PAUSED -> MaterialTheme.colorScheme.onSurfaceVariant
        DownloadStatus.FAILED -> RoseError
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(RoundedCornerShape(50))
                .background(color)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold
        )
    }
}

fun categoryIcon(category: MediaCategory): ImageVector = when (category) {
    MediaCategory.VIDEO -> Icons.Rounded.Videocam
    MediaCategory.AUDIO -> Icons.Rounded.Audiotrack
    MediaCategory.IMAGE -> Icons.Rounded.Image
    MediaCategory.OTHER -> Icons.Rounded.Description
}

@Composable
fun MediaThumbnail(
    thumbnailUrl: String?,
    category: MediaCategory,
    modifier: Modifier = Modifier,
    size: Dp = 62.dp,
    cornerRadius: Dp = 14.dp
) {
    val gradientColors = when (category) {
        MediaCategory.VIDEO -> listOf(
            MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
            MaterialTheme.colorScheme.surfaceContainerHigh
        )
        MediaCategory.AUDIO -> listOf(
            MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f),
            MaterialTheme.colorScheme.surfaceContainerHigh
        )
        MediaCategory.IMAGE -> listOf(
            EmeraldSuccess.copy(alpha = 0.25f),
            MaterialTheme.colorScheme.surfaceContainerHigh
        )
        MediaCategory.OTHER -> listOf(
            AmberGold.copy(alpha = 0.25f),
            MaterialTheme.colorScheme.surfaceContainerHigh
        )
    }
    val iconTint = when (category) {
        MediaCategory.VIDEO -> MaterialTheme.colorScheme.primary
        MediaCategory.AUDIO -> MaterialTheme.colorScheme.secondary
        MediaCategory.IMAGE -> EmeraldSuccess
        MediaCategory.OTHER -> AmberGold
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(Brush.linearGradient(gradientColors)),
        contentAlignment = Alignment.Center
    ) {
        if (category == MediaCategory.AUDIO && thumbnailUrl.isNullOrBlank()) {
            val previewPainter = if (LocalInspectionMode.current) {
                painterResource(R.drawable.img_audio_art)
            } else null
            AsyncImage(
                model = R.drawable.img_audio_art,
                contentDescription = "Audio artwork",
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (!thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = categoryIcon(category),
                contentDescription = category.label,
                tint = iconTint,
                modifier = Modifier.size(size * 0.44f)
            )
        }
    }
}

fun shareMediaOrLink(
    context: Context,
    title: String,
    uriOrUrl: String,
    mimeType: String = "text/plain"
) {
    try {
        val intent = if (uriOrUrl.startsWith("content://")) {
            Intent(Intent.ACTION_SEND).apply {
                type = mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uriOrUrl.toUri())
                putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "$title\n$uriOrUrl")
            }
        }
        context.startActivity(Intent.createChooser(intent, "Share via"))
    } catch (_: Exception) {
        // Ignore if no compatible share target exists
    }
}

fun openMediaExternally(context: Context, uriString: String, mimeType: String) {
    try {
        val uri = uriString.toUri()
        // Avoid FileUriExposedException on Android 7+ by ignoring raw file:// URIs
        if (uri.scheme.equals("file", ignoreCase = true)) return
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Open with"))
    } catch (_: Exception) {
        // Fallback if no app can handle this MIME type
    }
}

@Composable
fun SectionHeaderRow(
    title: String,
    modifier: Modifier = Modifier,
    trailingLabel: String? = null
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        if (!trailingLabel.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = trailingLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.5.dp)
                )
            }
        }
    }
}
