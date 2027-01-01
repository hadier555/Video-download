package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.detectors.DetectionResult
import com.example.data.detectors.InspectionStep
import com.example.data.detectors.InspectionStepStatus
import com.example.ui.InspectionUiState
import com.example.ui.components.openMediaExternally
import com.example.ui.components.shareMediaOrLink
import com.example.ui.theme.AmberGold
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RoseError
import com.example.ui.theme.brandGradientBrush

@Composable
fun LinkInspectorScreen(
    urlInput: String,
    inspectionState: InspectionUiState,
    steps: List<InspectionStep>,
    onUrlChange: (String) -> Unit,
    onInspect: (String?) -> Unit,
    onOpenBrowser: (String) -> Unit,
    onSaveBookmark: (String, String) -> Unit,
    onOpenYouTubePreview: (DetectionResult) -> Unit,
    onOpenMediaPreview: (DetectionResult) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("inspector_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                        Text(
                            text = "Link Inspector",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "5-step URL validation & platform detector",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Input Card
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 3.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)
                                )
                            ),
                            RoundedCornerShape(24.dp)
                        )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = onUrlChange,
                            placeholder = { Text("https://example.com/video.mp4 or YouTube URL…") },
                            leadingIcon = {
                                Icon(Icons.Rounded.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            },
                            trailingIcon = {
                                if (urlInput.isNotEmpty()) {
                                    IconButton(onClick = { onUrlChange("") }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear URL")
                                    }
                                } else {
                                    IconButton(
                                        onClick = {
                                            clipboard.getText()?.text?.trim()?.takeIf { it.isNotEmpty() }?.let {
                                                onUrlChange(it)
                                            }
                                        }
                                    ) {
                                        Icon(
                                            Icons.Rounded.ContentPaste,
                                            contentDescription = "Paste link",
                                            tint = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go
                            ),
                            keyboardActions = KeyboardActions(onGo = { onInspect(null) }),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("inspector_url_input")
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { onInspect(null) },
                            shape = RoundedCornerShape(15.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                            contentPadding = PaddingValues(0.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .background(
                                    brandGradientBrush(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.secondary
                                    )
                                )
                                .testTag("inspector_run_btn")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Inspect Link", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // 5-Step Progress Pipeline
            if (steps.isNotEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Inspection Pipeline",
                                style = MaterialTheme.typography.titleMedium
                            )
                            steps.forEach { step ->
                                InspectionStepRow(step = step)
                            }
                        }
                    }
                }
            }

            // Outcome Card (Error or Unsupported Website or quick re-open buttons)
            when (inspectionState) {
                is InspectionUiState.Error -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = RoseError.copy(alpha = 0.08f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, RoseError.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = RoseError)
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = inspectionState.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                is InspectionUiState.Success -> {
                    val result = inspectionState.result
                    item {
                        AnimatedVisibility(visible = true) {
                            when {
                                result.errorInfo != null -> {
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = RoseError.copy(alpha = 0.08f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(1.dp, RoseError.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = RoseError)
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Text(
                                                    text = result.platformName,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = RoseError,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = result.errorInfo.userMessage,
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                            Spacer(modifier = Modifier.height(12.dp))
                                            OutlinedButton(
                                                onClick = { onOpenBrowser(result.metadata.finalUrl.ifBlank { result.metadata.sourceUrl }) },
                                                modifier = Modifier.height(48.dp)
                                            ) {
                                                Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Open Website")
                                            }
                                        }
                                    }
                                }

                                result.youtubeInfo != null -> {
                                    ResultShortcutCard(
                                        badge = result.platform.badgeLabel,
                                        accent = Color(result.platform.accentHex),
                                        title = result.metadata.title,
                                        subtitle = result.metadata.authorOrChannel ?: "Official YouTube Video",
                                        message = result.explanationMessage.orEmpty(),
                                        thumbnailUrl = result.metadata.thumbnailUrl,
                                        primaryLabel = "Open YouTube Preview",
                                        onPrimary = { onOpenYouTubePreview(result) },
                                        onOpenWebsite = { onOpenBrowser(result.metadata.finalUrl) },
                                        onBookmark = { onSaveBookmark(result.metadata.finalUrl, result.metadata.title) },
                                        onShare = { shareMediaOrLink(context, result.metadata.title, result.metadata.finalUrl) }
                                    )
                                }

                                result.isDownloadEligible -> {
                                    ResultShortcutCard(
                                        badge = result.items.firstOrNull()?.formatLabel ?: "MEDIA",
                                        accent = MaterialTheme.colorScheme.primary,
                                        title = result.metadata.title,
                                        subtitle = result.platformName,
                                        message = result.explanationMessage ?: "Ready for preview or download.",
                                        thumbnailUrl = result.metadata.thumbnailUrl,
                                        primaryLabel = "Open Media Preview",
                                        onPrimary = { onOpenMediaPreview(result) },
                                        onOpenWebsite = { onOpenBrowser(result.metadata.finalUrl) },
                                        onBookmark = { onSaveBookmark(result.metadata.finalUrl, result.metadata.title) },
                                        onShare = { shareMediaOrLink(context, result.metadata.title, result.metadata.finalUrl) }
                                    )
                                }

                                else -> {
                                    // Unsupported website card — NO download button!
                                    Surface(
                                        shape = RoundedCornerShape(22.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        shadowElevation = 2.dp,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(1.dp, AmberGold.copy(alpha = 0.4f), RoundedCornerShape(22.dp))
                                            .testTag("unsupported_website_card")
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(AmberGold.copy(alpha = 0.14f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = AmberGold)
                                                }
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Column {
                                                    Text(
                                                        text = result.platformName,
                                                        style = MaterialTheme.typography.titleMedium
                                                    )
                                                    Text(
                                                        text = "Download not supported",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = AmberGold,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(10.dp))
                                            Text(
                                                text = result.explanationMessage
                                                    ?: "This link does not expose an authorized directly downloadable media file.",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(modifier = Modifier.height(14.dp))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Button(
                                                    onClick = { onOpenBrowser(result.metadata.finalUrl.ifBlank { result.metadata.sourceUrl }) },
                                                    shape = RoundedCornerShape(14.dp),
                                                    modifier = Modifier
                                                        .weight(1.2f)
                                                        .height(48.dp)
                                                        .testTag("unsupported_open_website_btn")
                                                ) {
                                                    Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text("Open Website")
                                                }
                                                FilledTonalButton(
                                                    onClick = {
                                                        openMediaExternally(
                                                            context,
                                                            result.metadata.finalUrl.ifBlank { result.metadata.sourceUrl },
                                                            ""
                                                        )
                                                    },
                                                    shape = RoundedCornerShape(14.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                ) {
                                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text("External")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                else -> Unit
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun InspectionStepRow(step: InspectionStep) {
    val iconColor = when (step.status) {
        InspectionStepStatus.COMPLETED -> EmeraldSuccess
        InspectionStepStatus.RUNNING -> MaterialTheme.colorScheme.secondary
        InspectionStepStatus.WARNING -> AmberGold
        InspectionStepStatus.FAILED -> RoseError
        InspectionStepStatus.PENDING -> MaterialTheme.colorScheme.outline
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(iconColor.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            when (step.status) {
                InspectionStepStatus.RUNNING -> CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = iconColor
                )
                InspectionStepStatus.COMPLETED -> Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(18.dp)
                )
                InspectionStepStatus.WARNING -> Icon(
                    Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(18.dp)
                )
                InspectionStepStatus.FAILED -> Icon(
                    Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(18.dp)
                )
                InspectionStepStatus.PENDING -> Text(
                    text = step.index.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = iconColor,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Step ${step.index}: ${step.title}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = step.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ResultShortcutCard(
    badge: String,
    accent: Color,
    title: String,
    subtitle: String,
    message: String,
    thumbnailUrl: String?,
    primaryLabel: String,
    onPrimary: () -> Unit,
    onOpenWebsite: () -> Unit,
    onBookmark: () -> Unit,
    onShare: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.3f), RoundedCornerShape(22.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = thumbnailUrl,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Surface(shape = RoundedCornerShape(6.dp), color = accent.copy(alpha = 0.14f)) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (message.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(text = message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = onPrimary,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(primaryLabel)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenWebsite,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Website", maxLines = 1)
                }
                IconButton(onClick = onBookmark) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Bookmark")
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share")
                }
            }
        }
    }
}
