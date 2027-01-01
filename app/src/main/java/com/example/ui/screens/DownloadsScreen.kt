package com.example.ui.screens

import android.app.DownloadManager
import android.content.Intent
import android.os.Environment
import android.os.StatFs
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.DownloadRecord
import com.example.data.DownloadStatus
import com.example.data.formatEta
import com.example.data.formatFileSize
import com.example.data.formatSpeed
import com.example.ui.DownloadsFilter
import com.example.ui.components.FormatBadge
import com.example.ui.components.MediaThumbnail
import com.example.ui.components.StatusPill
import com.example.ui.components.openMediaExternally
import com.example.ui.components.shareMediaOrLink
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.OrchidSecondary
import com.example.ui.theme.RoseError

private data class StorageStats(
    val totalBytes: Long,
    val freeBytes: Long
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) {
            ((totalBytes - freeBytes).toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

private fun readDeviceStorage(): StorageStats {
    return try {
        val stat = StatFs(Environment.getExternalStorageDirectory().path)
        StorageStats(
            totalBytes = stat.totalBytes,
            freeBytes = stat.availableBytes
        )
    } catch (_: Exception) {
        StorageStats(0L, 0L)
    }
}

@Composable
fun DownloadsScreen(
    downloads: List<DownloadRecord>,
    selectedFilter: DownloadsFilter,
    customFolderLabel: String?,
    onFilterChange: (DownloadsFilter) -> Unit,
    onAllowStorageFolder: () -> Unit,
    onPlay: (DownloadRecord) -> Unit,
    onCancel: (DownloadRecord) -> Unit,
    onRetry: (DownloadRecord) -> Unit,
    onDelete: (DownloadRecord) -> Unit,
    onClearFinished: () -> Unit,
    onGoHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val storageStats = remember { readDeviceStorage() }
    var pendingDelete by remember { mutableStateOf<DownloadRecord?>(null) }

    val queueRecords = remember(downloads) {
        downloads.filter { it.downloadStatus != DownloadStatus.LOCAL }
    }
    val active = remember(queueRecords) {
        queueRecords.filter {
            it.downloadStatus == DownloadStatus.QUEUED ||
                it.downloadStatus == DownloadStatus.DOWNLOADING ||
                it.downloadStatus == DownloadStatus.PAUSED
        }
    }
    val completed = remember(queueRecords) {
        queueRecords.filter { it.downloadStatus == DownloadStatus.COMPLETED }
    }
    val finished = remember(queueRecords) {
        queueRecords.filter {
            it.downloadStatus == DownloadStatus.COMPLETED ||
                it.downloadStatus == DownloadStatus.FAILED
        }
    }
    val totalSavedBytes = remember(completed) {
        completed.sumOf { if (it.totalBytes > 0) it.totalBytes else maxOf(it.bytesDownloaded, 0L) }
    }

    val visibleRecords = remember(queueRecords, selectedFilter) {
        when (selectedFilter) {
            DownloadsFilter.ALL -> queueRecords
            DownloadsFilter.ACTIVE -> active
            DownloadsFilter.DONE -> finished
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Downloads",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "Saved directly to your device storage",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (finished.isNotEmpty()) {
                    TextButton(
                        onClick = onClearFinished,
                        modifier = Modifier.testTag("clear_finished_btn")
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clear")
                    }
                }
            }

            // Real Device Storage & Access Card
            StorageAccessCard(
                stats = storageStats,
                folderLabel = customFolderLabel ?: "Downloads/ClipFetch",
                onAllowFolder = onAllowStorageFolder,
                onOpenSystemDownloads = {
                    try {
                        val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        // Ignore if no Downloads app is present
                    }
                },
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            Spacer(modifier = Modifier.height(12.dp))

            if (queueRecords.isEmpty()) {
                EmptyDownloadsState(onGoHome = onGoHome)
            } else {
                // Summary Stats Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QueueStatCard(
                        label = "Active",
                        value = active.size.toString(),
                        accent = OrchidSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    QueueStatCard(
                        label = "Downloaded",
                        value = completed.size.toString(),
                        accent = EmeraldSuccess,
                        modifier = Modifier.weight(1f)
                    )
                    QueueStatCard(
                        label = "Saved Size",
                        value = if (totalSavedBytes > 0L) formatFileSize(totalSavedBytes) else "0 KB",
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1.2f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Filter Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DownloadsFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = { onFilterChange(filter) },
                            label = { Text(filter.label) },
                            modifier = Modifier.testTag("queue_filter_${filter.name.lowercase()}")
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(visibleRecords, key = { it.id }) { record ->
                        DownloadQueueCard(
                            record = record,
                            onPlay = { onPlay(record) },
                            onOpenExternal = {
                                openMediaExternally(
                                    context,
                                    record.localUri ?: record.sourceUrl,
                                    record.mimeType
                                )
                            },
                            onCancel = { onCancel(record) },
                            onRetry = { onRetry(record) },
                            onDelete = { pendingDelete = record },
                            onShare = {
                                shareMediaOrLink(
                                    context,
                                    record.title,
                                    record.localUri ?: record.sourceUrl,
                                    record.mimeType
                                )
                            }
                        )
                    }
                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }

        pendingDelete?.let { target ->
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text("Delete download?") },
                text = { Text("Remove \"${target.title}\" from Downloads and device storage?") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            onDelete(target)
                            pendingDelete = null
                        }
                    ) {
                        Text("Delete", color = RoseError)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
private fun StorageAccessCard(
    stats: StorageStats,
    folderLabel: String,
    onAllowFolder: () -> Unit,
    onOpenSystemDownloads: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Storage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Device Storage",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Folder: $folderLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(EmeraldSuccess.copy(alpha = 0.14f))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = EmeraldSuccess,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Allowed",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldSuccess,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (stats.totalBytes > 0L) {
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { stats.usedFraction },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                )
                Spacer(modifier = Modifier.height(5.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${formatFileSize(stats.freeBytes)} free",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${formatFileSize(stats.totalBytes)} total",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onAllowFolder,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("allow_storage_folder_btn")
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Allow Folder")
                }
                OutlinedButton(
                    onClick = onOpenSystemDownloads,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("open_system_downloads_btn")
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open Files")
                }
            }
        }
    }
}

@Composable
private fun QueueStatCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = accent,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DownloadQueueCard(
    record: DownloadRecord,
    onPlay: () -> Unit,
    onOpenExternal: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit
) {
    val isActive = record.downloadStatus == DownloadStatus.QUEUED ||
        record.downloadStatus == DownloadStatus.DOWNLOADING ||
        record.downloadStatus == DownloadStatus.PAUSED
    val isDone = record.downloadStatus == DownloadStatus.COMPLETED
    val isFailed = record.downloadStatus == DownloadStatus.FAILED

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .clickable(enabled = isDone) { onPlay() }
            .testTag("download_card_${record.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MediaThumbnail(
                    thumbnailUrl = record.thumbnailUrl,
                    category = record.mediaCategory,
                    size = 58.dp,
                    cornerRadius = 14.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FormatBadge(text = record.formatLabel, category = record.mediaCategory)
                        StatusPill(status = record.downloadStatus)
                    }
                }
            }

            if (isActive) {
                Spacer(modifier = Modifier.height(12.dp))
                if (record.totalBytes > 0L) {
                    LinearProgressIndicator(
                        progress = { record.progressFraction },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50))
                    )
                } else {
                    LinearProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50))
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val bytesText = if (record.totalBytes > 0L) {
                        "${formatFileSize(record.bytesDownloaded)} / ${formatFileSize(record.totalBytes)}"
                    } else if (record.bytesDownloaded > 0L) {
                        formatFileSize(record.bytesDownloaded)
                    } else {
                        record.statusNote ?: "Connecting…"
                    }
                    Text(
                        text = bytesText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (record.totalBytes > 0L) {
                        Text(
                            text = "${(record.progressFraction * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                val speedText = formatSpeed(record.speedBytesPerSec)
                val etaText = formatEta(record.etaSeconds)
                val metaLine = buildString {
                    if (speedText.isNotBlank()) append(speedText)
                    if (etaText.isNotBlank()) {
                        if (isNotEmpty()) append(" • ")
                        append(etaText)
                    }
                    if (isEmpty() && !record.statusNote.isNullOrBlank()) {
                        append(record.statusNote)
                    }
                }
                if (metaLine.isNotBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            if (isFailed && !record.failureReason.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = record.failureReason,
                    style = MaterialTheme.typography.bodySmall,
                    color = RoseError
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (record.totalBytes > 0L) formatFileSize(record.totalBytes) else record.fileName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isActive) {
                        IconButton(onClick = onCancel) {
                            Icon(
                                Icons.Rounded.Cancel,
                                contentDescription = "Cancel download",
                                tint = RoseError
                            )
                        }
                    }
                    if (isDone) {
                        IconButton(onClick = onPlay) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = EmeraldSuccess)
                        }
                        IconButton(onClick = onOpenExternal) {
                            Icon(
                                Icons.Rounded.FolderOpen,
                                contentDescription = "Open file",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = onShare) {
                            Icon(
                                Icons.Rounded.Share,
                                contentDescription = stringResource(R.string.cd_share),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (isFailed) {
                        IconButton(onClick = onRetry) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.cd_retry),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_delete),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyDownloadsState(onGoHome: () -> Unit) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_empty_vault)
    } else null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        AsyncImage(
            model = R.drawable.img_empty_vault,
            contentDescription = stringResource(R.string.cd_empty_vault),
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth(0.68f)
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(24.dp))
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = stringResource(R.string.downloads_empty_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.downloads_empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(18.dp))
        Button(
            onClick = onGoHome,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .height(48.dp)
                .testTag("empty_downloads_home_btn")
        ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Download Media")
        }
    }
}
