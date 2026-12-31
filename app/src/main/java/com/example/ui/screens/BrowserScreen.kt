package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.data.BookmarkEntity
import com.example.data.OpenMediaCatalog
import com.example.data.SocialPlatform
import com.example.data.UrlValidator
import com.example.ui.BrowserUiState
import com.example.ui.theme.EmeraldSuccess
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.json.JSONArray
import org.json.JSONTokener

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    state: BrowserUiState,
    bookmarks: List<BookmarkEntity>,
    autoSniffEnabled: Boolean,
    onAddressChange: (String) -> Unit,
    onAddressSubmit: () -> Unit,
    onPendingLoadConsumed: () -> Unit,
    onPageStarted: (String) -> Unit,
    onPageFinished: (String, String?, Boolean, Boolean) -> Unit,
    onPageError: (String) -> Unit,
    onProgressChanged: (Int, Boolean, Boolean) -> Unit,
    onMediaDetected: (String, String?) -> Unit,
    onInspectCurrentPage: (String) -> Unit,
    onToggleBookmark: () -> Unit,
    onRemoveBookmark: (String) -> Unit,
    onOpenBookmark: (String) -> Unit,
    onShowDetectedSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val isBookmarked = remember(bookmarks, state.currentUrl) {
        bookmarks.any { it.url == state.currentUrl }
    }
    val isHttps = state.currentUrl.startsWith("https://", ignoreCase = true)
    val detectedPlatform = remember(state.currentUrl) {
        UrlValidator.detectPlatform(state.currentUrl)
    }

    BackHandler(enabled = state.canGoBack) {
        webViewRef?.goBack()
    }

    LaunchedEffect(state.pendingLoadUrl) {
        val target = state.pendingLoadUrl ?: return@LaunchedEffect
        if (UrlValidator.isSafeWebUrl(target)) {
            webViewRef?.loadUrl(target)
        }
        onPendingLoadConsumed()
    }

    // Periodic safe DOM scan so dynamically loaded videos/audio get detected while scrolling or playing
    LaunchedEffect(autoSniffEnabled, state.currentUrl) {
        if (!autoSniffEnabled) return@LaunchedEffect
        while (isActive) {
            delay(2500L)
            webViewRef?.let { wv ->
                scanDomForMedia(wv, onMediaDetected)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                wv.stopLoading()
                wv.destroy()
            }
            webViewRef = null
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Omnibox Header
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { webViewRef?.goBack() },
                        enabled = state.canGoBack,
                        modifier = Modifier.testTag("browser_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }

                    OutlinedTextField(
                        value = state.addressInput,
                        onValueChange = onAddressChange,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.browser_hint),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = if (isHttps) "HTTPS Secure" else "Unsecured",
                                tint = if (isHttps) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go
                        ),
                        keyboardActions = KeyboardActions(onGo = { onAddressSubmit() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                        ),
                        trailingIcon = {
                            if (state.isLoading) {
                                IconButton(onClick = { webViewRef?.stopLoading() }) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Stop loading",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else {
                                IconButton(onClick = { webViewRef?.reload() }) {
                                    Icon(
                                        Icons.Rounded.Refresh,
                                        contentDescription = stringResource(R.string.cd_reload),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("browser_address_input")
                    )

                    IconButton(
                        onClick = onToggleBookmark,
                        modifier = Modifier.testTag("browser_bookmark_btn")
                    ) {
                        Icon(
                            imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = stringResource(R.string.cd_bookmark),
                            tint = if (isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { webViewRef?.goForward() },
                        enabled = state.canGoForward,
                        modifier = Modifier.testTag("browser_forward_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = stringResource(R.string.cd_forward)
                        )
                    }
                }

                // Shortcuts & Saved Bookmarks strip
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(bookmarks, key = { "bm_${it.url}" }) { bm ->
                        BookmarkChip(
                            label = bm.title.take(18),
                            onOpen = { onOpenBookmark(bm.url) },
                            onRemove = { onRemoveBookmark(bm.url) }
                        )
                    }

                    items(OpenMediaCatalog.platformShortcuts, key = { "plat_${it.id}" }) { p ->
                        QuickBrowserChip(
                            label = p.name,
                            accent = Color(p.accentHex),
                            onClick = { onOpenBookmark(p.url) }
                        )
                    }

                    items(OpenMediaCatalog.hubs, key = { "hub_${it.id}" }) { hub ->
                        QuickBrowserChip(
                            label = hub.name,
                            accent = Color(hub.accentColorHex),
                            onClick = { onOpenBookmark(hub.url) }
                        )
                    }
                }

                if (state.isLoading) {
                    LinearProgressIndicator(
                        progress = { (state.loadProgress / 100f).coerceIn(0.05f, 1f) },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                    )
                }
            }
        }

        // WebView Area
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.setSupportMultipleWindows(false)
                        settings.mediaPlaybackRequiresUserGesture = true
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                onProgressChanged(
                                    newProgress,
                                    view?.canGoBack() == true,
                                    view?.canGoForward() == true
                                )
                                if (newProgress == 100 && autoSniffEnabled && view != null) {
                                    scanDomForMedia(view, onMediaDetected)
                                }
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val target = request?.url?.toString() ?: return true
                                return !UrlValidator.isSafeWebUrl(target)
                            }

                            override fun onReceivedSslError(
                                view: WebView?,
                                handler: SslErrorHandler?,
                                error: SslError?
                            ) {
                                handler?.cancel()
                                onPageError("Blocked insecure SSL certificate on this page.")
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    onPageError(error?.description?.toString() ?: "Failed to load webpage.")
                                }
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                if (!url.isNullOrBlank()) {
                                    onPageStarted(url)
                                }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                if (!url.isNullOrBlank()) {
                                    onPageFinished(
                                        url,
                                        view?.title,
                                        view?.canGoBack() == true,
                                        view?.canGoForward() == true
                                    )
                                }
                                if (autoSniffEnabled && view != null) {
                                    scanDomForMedia(view, onMediaDetected)
                                }
                            }

                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val reqUrl = request?.url?.toString()
                                if (autoSniffEnabled && reqUrl != null &&
                                    reqUrl.startsWith("https://", true) &&
                                    UrlValidator.isDirectMediaUrl(reqUrl)
                                ) {
                                    view?.post {
                                        onMediaDetected(reqUrl, null)
                                    }
                                }
                                return super.shouldInterceptRequest(view, request)
                            }
                        }

                        setDownloadListener { url, _, _, mimetype, _ ->
                            if (url.startsWith("https://", true) && UrlValidator.isSafeWebUrl(url)) {
                                onMediaDetected(url, mimetype)
                                onShowDetectedSheet()
                            }
                        }

                        loadUrl(state.currentUrl)
                        webViewRef = this
                    }
                }
            )

            // Clean Inline Error Overlay
            if (!state.errorMessage.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier.padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WifiOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Could not load page",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = { webViewRef?.reload() }) {
                            Text("Try Again")
                        }
                    }
                }
            }
        }

        // VidMate-style Persistent Bottom Video Detector & Download Dock
        VideoDetectorBottomBar(
            detectedCount = state.detectedMedia.size,
            autoSniffEnabled = autoSniffEnabled,
            platform = detectedPlatform,
            onScanClick = {
                webViewRef?.let { scanDomForMedia(it, onMediaDetected) }
                if (state.detectedMedia.isNotEmpty()) {
                    onShowDetectedSheet()
                } else {
                    onInspectCurrentPage(state.currentUrl)
                }
            },
            onDownloadClick = {
                webViewRef?.let { scanDomForMedia(it, onMediaDetected) }
                if (state.detectedMedia.isNotEmpty()) {
                    onShowDetectedSheet()
                } else {
                    onInspectCurrentPage(state.currentUrl)
                }
            }
        )
    }
}

@Composable
private fun VideoDetectorBottomBar(
    detectedCount: Int,
    autoSniffEnabled: Boolean,
    platform: SocialPlatform,
    onScanClick: () -> Unit,
    onDownloadClick: () -> Unit
) {
    val hasMedia = detectedCount > 0
    val pulseTransition = rememberInfiniteTransition(label = "detector_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (hasMedia) 1.045f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dl_btn_scale"
    )
    val radarAlpha by pulseTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "radar_alpha"
    )

    val statusText = when {
        hasMedia -> "$detectedCount video/audio detected"
        platform.isRestrictedByPolicy -> "${platform.displayName} link"
        autoSniffEnabled -> "Video detector active"
        else -> "Auto-detect paused"
    }
    val subtitleText = when {
        hasMedia -> "Tap Download to save offline"
        platform.isRestrictedByPolicy -> "Tap Download to preview or bookmark"
        autoSniffEnabled -> "Play a video or tap to scan page"
        else -> "Enable in Settings for auto scan"
    }

    val containerBg by animateColorAsState(
        targetValue = if (hasMedia) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        label = "detector_bg"
    )

    Surface(
        color = containerBg,
        shadowElevation = 8.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (hasMedia) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Left Status & Scan tap area
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onScanClick)
                    .padding(vertical = 4.dp)
                    .testTag("browser_detector_status"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (hasMedia) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Radar,
                        contentDescription = "Video detector",
                        tint = if (hasMedia) {
                            MaterialTheme.colorScheme.primary.copy(alpha = radarAlpha)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (hasMedia) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Prominent VidMate-style Download Button
            Box(
                modifier = Modifier
                    .scale(pulseScale)
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        if (hasMedia) {
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.secondary
                                )
                            )
                        } else {
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                    MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                    )
                    .clickable(onClick = onDownloadClick)
                    .padding(horizontal = 18.dp)
                    .testTag("browser_download_bar_btn"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "Download",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = if (hasMedia) "Download ($detectedCount)" else "Download",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

private fun scanDomForMedia(webView: WebView, onMediaDetected: (String, String?) -> Unit) {
    val js = """
        (function(){
          var out = [];
          var seen = {};
          function add(u){
            if (!u || typeof u !== 'string') return;
            if (u.indexOf('https://') !== 0) return;
            if (seen[u]) return;
            seen[u] = true;
            out.push(u);
          }
          var els = document.querySelectorAll('video, audio, source');
          for (var i = 0; i < els.length; i++) {
            add(els[i].currentSrc || els[i].src || '');
          }
          var metas = document.querySelectorAll('meta[property="og:video"], meta[property="og:video:secure_url"], meta[property="og:audio"], meta[name="twitter:player:stream"]');
          for (var j = 0; j < metas.length; j++) {
            add(metas[j].getAttribute('content') || '');
          }
          var links = document.querySelectorAll('a[href]');
          var re = /\.(mp4|webm|mov|mkv|mp3|m4a|wav|ogg)(\?|#|$)/i;
          for (var k = 0; k < links.length; k++) {
            var h = links[k].href || '';
            if (re.test(h)) add(h);
          }
          return JSON.stringify(out.slice(0, 24));
        })();
    """.trimIndent()
    webView.evaluateJavascript(js) { rawJson ->
        if (rawJson.isNullOrBlank() || rawJson == "null") return@evaluateJavascript
        try {
            val decoded = JSONTokener(rawJson).nextValue()
            val arr = when (decoded) {
                is String -> JSONArray(decoded)
                is JSONArray -> decoded
                else -> return@evaluateJavascript
            }
            for (i in 0 until arr.length()) {
                val url = arr.optString(i)
                if (url.startsWith("https://", true)) {
                    onMediaDetected(url, null)
                }
            }
        } catch (_: Exception) {
            // Ignore malformed DOM script output
        }
    }
}

@Composable
private fun BookmarkChip(
    label: String,
    onOpen: () -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
        modifier = Modifier
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 10.dp, end = 4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier
                    .clickable(onClick = onOpen)
                    .padding(vertical = 6.dp)
            )
            Spacer(modifier = Modifier.width(2.dp))
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(28.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Remove bookmark",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun QuickBrowserChip(
    label: String,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}
