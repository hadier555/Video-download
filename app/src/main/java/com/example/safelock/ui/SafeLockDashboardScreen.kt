package com.example.safelock.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.safelock.data.VaultFileCategory
import com.example.safelock.data.VaultFileEntity
import com.example.safelock.data.VaultImportProgress

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SafeLockDashboardScreen(
    files: List<VaultFileEntity>,
    availableStorageBytes: Long,
    importProgress: VaultImportProgress?,
    onOpenCategory: (VaultFileCategory?) -> Unit,
    onImportPhotos: () -> Unit,
    onImportVideos: () -> Unit,
    onImportDocuments: () -> Unit,
    onImportOtherFiles: () -> Unit,
    onLockNow: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddSheet by remember { mutableStateOf(false) }

    val photosCount = remember(files) { files.count { it.fileCategory == VaultFileCategory.PHOTO } }
    val videosCount = remember(files) { files.count { it.fileCategory == VaultFileCategory.VIDEO } }
    val docsCount = remember(files) { files.count { it.fileCategory == VaultFileCategory.DOCUMENT } }
    val othersCount = remember(files) { files.count { it.fileCategory == VaultFileCategory.OTHER } }
    val totalUsedBytes = remember(files) { files.sumOf { it.encryptedSizeBytes } }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Safe Lock",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Your Privacy, Your Control.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onLockNow,
                        modifier = Modifier.testTag("safelock_lock_now_btn")
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = "Lock vault now")
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("safelock_settings_btn")
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Safe Lock settings")
                    }
                }
            }

            // Premium Hero Shield Banner
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(SafeLockTokens.heroGradient())
                        .border(1.dp, SafeLockTokens.CyanGlow.copy(alpha = 0.35f), RoundedCornerShape(28.dp))
                        .padding(20.dp)
                ) {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.safe_lock_shield_1798772180207),
                                contentDescription = "Safe Lock shield emblem",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .border(1.dp, SafeLockTokens.CyanGlow.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = SafeLockTokens.EmeraldShield,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        "AES-256-GCM Protected",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SafeLockTokens.EmeraldShield,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    "${files.size} Private File${if (files.size == 1) "" else "s"}",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    "Encrypted storage: ${formatBytes(totalUsedBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.8f)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        val denom = (totalUsedBytes + availableStorageBytes).coerceAtLeast(1L).toFloat()
                        LinearProgressIndicator(
                            progress = { (totalUsedBytes.toFloat() / denom).coerceIn(0.02f, 1f) },
                            color = SafeLockTokens.CyanGlow,
                            trackColor = Color.White.copy(alpha = 0.16f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50))
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Vault: ${formatBytes(totalUsedBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.72f)
                            )
                            Text(
                                "Free: ${formatBytes(availableStorageBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = SafeLockTokens.CyanGlow
                            )
                        }
                    }
                }
            }

            // Live Import Encryption Progress Card
            item {
                AnimatedVisibility(visible = importProgress != null) {
                    importProgress?.let { prog ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    "Encrypting ${prog.currentIndex}/${prog.totalFiles}: ${prog.currentFileName}",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { prog.fraction },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                            }
                        }
                    }
                }
            }

            // 2x2 Vault Category Grid
            item {
                Text(
                    "Private Vault Categories",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    VaultCategoryCard(
                        title = "Photos",
                        subtitle = "$photosCount private",
                        icon = Icons.Rounded.PhotoLibrary,
                        accent = SafeLockTokens.VibrantPurple,
                        onClick = { onOpenCategory(VaultFileCategory.PHOTO) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("safelock_card_photos")
                    )
                    VaultCategoryCard(
                        title = "Videos",
                        subtitle = "$videosCount private",
                        icon = Icons.Rounded.VideoLibrary,
                        accent = SafeLockTokens.ElectricBlue,
                        onClick = { onOpenCategory(VaultFileCategory.VIDEO) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("safelock_card_videos")
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    VaultCategoryCard(
                        title = "Documents",
                        subtitle = "$docsCount private",
                        icon = Icons.Rounded.Description,
                        accent = SafeLockTokens.CyanGlow,
                        onClick = { onOpenCategory(VaultFileCategory.DOCUMENT) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("safelock_card_documents")
                    )
                    VaultCategoryCard(
                        title = "Other Files",
                        subtitle = "$othersCount private",
                        icon = Icons.Rounded.FolderZip,
                        accent = SafeLockTokens.EmeraldShield,
                        onClick = { onOpenCategory(VaultFileCategory.OTHER) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("safelock_card_other")
                    )
                }
            }

            // Quick Access: Browse All Encrypted Files
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onOpenCategory(null) }
                        .testTag("safelock_browse_all_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(SafeLockTokens.accentGradient()),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = Color.White)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Private File Manager", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "Search, sort, rename, export, or securely delete all ${files.size} files",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Floating Add (+) Button
        FloatingActionButton(
            onClick = { showAddSheet = true },
            containerColor = SafeLockTokens.ElectricBlue,
            contentColor = Color.White,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("safelock_add_fab")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Add private file")
        }
    }

    if (showAddSheet) {
        ModalBottomSheet(onDismissRequest = { showAddSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Import into Safe Lock",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Selected files are encrypted locally with AES-256-GCM inside private app storage.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                ImportOptionRow(
                    title = "Import Photos",
                    subtitle = "Select one or multiple photos via Android Photo Picker",
                    icon = Icons.Rounded.PhotoLibrary,
                    accent = SafeLockTokens.VibrantPurple,
                    onClick = {
                        showAddSheet = false
                        onImportPhotos()
                    },
                    testTag = "safelock_import_photos"
                )
                ImportOptionRow(
                    title = "Import Videos",
                    subtitle = "Encrypt videos with thumbnail previews & built-in player",
                    icon = Icons.Rounded.VideoLibrary,
                    accent = SafeLockTokens.ElectricBlue,
                    onClick = {
                        showAddSheet = false
                        onImportVideos()
                    },
                    testTag = "safelock_import_videos"
                )
                ImportOptionRow(
                    title = "Import Documents",
                    subtitle = "PDF, DOC, DOCX, TXT, XLS, XLSX, PPT, ZIP",
                    icon = Icons.Rounded.Description,
                    accent = SafeLockTokens.CyanGlow,
                    onClick = {
                        showAddSheet = false
                        onImportDocuments()
                    },
                    testTag = "safelock_import_docs"
                )
                ImportOptionRow(
                    title = "Import Other Files",
                    subtitle = "Any supported private file via Storage Access Framework",
                    icon = Icons.Rounded.FolderZip,
                    accent = SafeLockTokens.EmeraldShield,
                    onClick = {
                        showAddSheet = false
                        onImportOtherFiles()
                    },
                    testTag = "safelock_import_other"
                )
                Spacer(modifier = Modifier.height(18.dp))
            }
        }
    }
}

@Composable
private fun VaultCategoryCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        modifier = modifier
            .border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ImportOptionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
