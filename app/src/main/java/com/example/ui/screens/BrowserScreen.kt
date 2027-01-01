package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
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
import com.example.safelock.ui.SafeLockTokens
import com.example.ui.BrowserUiState
import com.example.ui.theme.EmeraldSuccess
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.json.JSONArray
import org.json.JSONTokener

private const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

@OptIn(ExperimentalMaterial3Api::class)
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
    onNewTab: (Boolean) -> Unit = {},
    onSwitchTab: (Int) -> Unit = {},
    onCloseTab: (Int) -> Unit = {},
    onToggleDesktopMode: () -> Unit = {},
    onClearHistory: () -> Unit = {},
    onOpenSafeLock: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var defaultUserAgent by remember { mutableStateOf<String?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    var showTabsSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }

    val isBookmarked = remember(bookmarks, state.currentUrl) {
        bookmarks.any { it.url == state.currentUrl }
    }
    val isHttps = state.currentUrl.startsWith("https://", ignoreCase = true)
    val detectedPlatform = remember(state.currentUrl) {
        UrlValidator.detectPlatform(state.currentUrl)
    }

    BackHandler(enabled = showFindBar || state.canGoBack) {
        if (showFindBar) {
            showFindBar = false
            webViewRef?.clearMatches()
        } else {
            webViewRef?.goBack()
        }
    }

    LaunchedEffect(state.pendingLoadUrl) {
        val target = state.pendingLoadUrl ?: return@LaunchedEffect
        if (UrlValidator.isSafeWebUrl(target)) {
            webViewRef?.loadUrl(target)
        }
        onPendingLoadConsumed()
    }

    LaunchedEffect(state.desktopMode, state.isIncognito) {
        webViewRef?.let { wv ->
            val mobileUa = defaultUserAgent ?: wv.settings.userAgentString
            wv.settings.userAgentString = if (state.desktopMode) DESKTOP_USER_AGENT else mobileUa
            wv.settings.useWideViewPort = true
            wv.settings.loadWithOverviewMode = true
            CookieManager.getInstance().setAcceptCookie(!state.isIncognito)
            wv.settings.saveFormData = !state.isIncognito
            wv.settings.cacheMode = if (state.isIncognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
        }
    }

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
                if (state.isIncognito) {
                    wv.clearCache(true)
                    wv.clearHistory()
                }
                wv.stopLoading()
                wv.destroy()
            }
            webViewRef = null
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Omnibox Header (Deep Navy accent tint when in Private/Incognito tab)
        Surface(
            color = if (state.isIncognito) SafeLockTokens.MidnightIndigo else MaterialTheme.colorScheme.surface,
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
                            contentDescription = stringResource(R.string.cd_back),
                            tint = if (state.isIncognito) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                    }

                    OutlinedTextField(
                        value = state.addressInput,
                        onValueChange = onAddressChange,
                        placeholder = {
                            Text(
                                text = if (state.isIncognito) "Private search or URL" else stringResource(R.string.browser_hint),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (state.isIncognito) Icons.Rounded.VisibilityOff else Icons.Rounded.Lock,
                                contentDescription = if (state.isIncognito) "Private tab" else if (isHttps) "HTTPS Secure" else "Unsecured",
                                tint = when {
                                    state.isIncognito -> SafeLockTokens.CyanGlow
                                    isHttps -> EmeraldSuccess
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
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
                            focusedTextColor = if (state.isIncognito) Color.White else MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = if (state.isIncognito) Color.White else MaterialTheme.colorScheme.onSurface,
                            focusedContainerColor = if (state.isIncognito) SafeLockTokens.DeepNavy else MaterialTheme.colorScheme.surfaceContainer,
                            unfocusedContainerColor = if (state.isIncognito) SafeLockTokens.DeepNavy else MaterialTheme.colorScheme.surfaceContainer,
                            focusedBorderColor = if (state.isIncognito) SafeLockTokens.CyanGlow else MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                        ),
                        trailingIcon = {
                            if (state.isLoading) {
                                IconButton(onClick = { webViewRef?.stopLoading() }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Stop loading", modifier = Modifier.size(18.dp))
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

                    // Multi-Tab Badge Button
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showTabsSheet = true }
                            .testTag("browser_tabs_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .border(
                                    width = 1.8.dp,
                                    color = if (state.isIncognito) SafeLockTokens.CyanGlow else MaterialTheme.colorScheme.onSurface,
                                    shape = RoundedCornerShape(6.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = state.tabs.size.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (state.isIncognito) SafeLockTokens.CyanGlow else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    // Overflow Menu (Incognito, Desktop, Find, History, Clear, Share, Safe Lock)
                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.testTag("browser_menu_btn")
                        ) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                contentDescription = "Browser menu",
                                tint = if (state.isIncognito) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("New Tab") },
                                leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                                onClick = { showMenu = false; onNewTab(false) }
                            )
                            DropdownMenuItem(
                                text = { Text("New Private Tab") },
                                leadingIcon = { Icon(Icons.Rounded.VisibilityOff, contentDescription = null) },
                                onClick = { showMenu = false; onNewTab(true) }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isBookmarked) "Remove Bookmark" else "Bookmark Page") },
                                leadingIcon = {
                                    Icon(
                                        if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                        contentDescription = null
                                    )
                                },
                                onClick = { showMenu = false; onToggleBookmark() }
                            )
                            DropdownMenuItem(
                                text = { Text(if (state.desktopMode) "Mobile Site" else "Desktop Site") },
                                leadingIcon = { Icon(Icons.Rounded.DesktopWindows, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    onToggleDesktopMode()
                                    webViewRef?.reload()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Find in Page") },
                                leadingIcon = { Icon(Icons.Rounded.FindInPage, contentDescription = null) },
                                onClick = { showMenu = false; showFindBar = true }
                            )
                            DropdownMenuItem(
                                text = { Text("History") },
                                leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null) },
                                onClick = { showMenu = false; showHistorySheet = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Share Page") },
                                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, state.currentUrl)
                                    }
                                    context.startActivity(Intent.createChooser(share, "Share link"))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Clear Data & Cookies") },
                                leadingIcon = { Icon(Icons.Rounded.DeleteSweep, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    webViewRef?.clearCache(true)
                                    webViewRef?.clearHistory()
                                    CookieManager.getInstance().removeAllCookies(null)
                                    onClearHistory()
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Open Safe Lock Vault", fontWeight = FontWeight.Bold) },
                                leadingIcon = { Icon(Icons.Rounded.Shield, contentDescription = null, tint = SafeLockTokens.ElectricBlue) },
                                onClick = { showMenu = false; onOpenSafeLock() }
                            )
                        }
                    }
                }

                // Optional Find-in-Page Bar
                AnimatedVisibility(visible = showFindBar) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = findQuery,
                            onValueChange = { q ->
                                findQuery = q
                                if (q.isBlank()) webViewRef?.clearMatches() else webViewRef?.findAllAsync(q)
                            },
                            placeholder = { Text("Find on page...") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { webViewRef?.findNext(false) }) {
                            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match")
                        }
                        IconButton(onClick = { webViewRef?.findNext(true) }) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match")
                        }
                        IconButton(onClick = {
                            showFindBar = false
                            findQuery = ""
                            webViewRef?.clearMatches()
                        }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close find")
                        }
                    }
                }

                // Quick-Access Shortcuts & Bookmarks Strip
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
                        color = if (state.isIncognito) SafeLockTokens.CyanGlow else MaterialTheme.colorScheme.primary,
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
                        defaultUserAgent = settings.userAgentString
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
                                if (!url.isNullOrBlank()) onPageStarted(url)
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
                                    view?.post { onMediaDetected(reqUrl, null) }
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
                            Icons.Rounded.WifiOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Could not load page", style = MaterialTheme.typography.titleLarge)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            state.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = { webViewRef?.reload() }) { Text("Try Again") }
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
                if (state.detectedMedia.isNotEmpty()) onShowDetectedSheet() else onInspectCurrentPage(state.currentUrl)
            },
            onDownloadClick = {
                webViewRef?.let { scanDomForMedia(it, onMediaDetected) }
                if (state.detectedMedia.isNotEmpty()) onShowDetectedSheet() else onInspectCurrentPage(state.currentUrl)
            }
        )
    }

    // Multi-Tab Switcher Bottom Sheet
    if (showTabsSheet) {
        ModalBottomSheet(onDismissRequest = { showTabsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Tabs (${state.tabs.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showTabsSheet = false; onNewTab(true) }) {
                            Icon(Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Private")
                        }
                        Button(onClick = { showTabsSheet = false; onNewTab(false) }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("New")
                        }
                    }
                }

                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(state.tabs, key = { _, t -> t.id }) { idx, tab ->
                        val active = idx == state.activeTabIndex
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = when {
                                tab.isIncognito -> SafeLockTokens.MidnightIndigo
                                active -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceContainer
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    showTabsSheet = false
                                    onSwitchTab(idx)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    if (tab.isIncognito) Icons.Rounded.VisibilityOff else Icons.Rounded.Public,
                                    contentDescription = null,
                                    tint = if (tab.isIncognito) SafeLockTokens.CyanGlow else MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        tab.title,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (tab.isIncognito) Color.White else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        tab.url,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (tab.isIncognito) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onCloseTab(idx) }) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Close tab",
                                        tint = if (tab.isIncognito) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }

    // Session History Bottom Sheet
    if (showHistorySheet) {
        ModalBottomSheet(onDismissRequest = { showHistorySheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Browsing History", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    TextButton(onClick = {
                        webViewRef?.clearHistory()
                        onClearHistory()
                    }) { Text("Clear") }
                }
                if (state.sessionHistory.isEmpty()) {
                    Text(
                        "No recent browsing history (Private tabs are never recorded).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.sessionHistory, key = { it.url + it.visitedAt }) { item ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        showHistorySheet = false
                                        onOpenBookmark(item.url)
                                    }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        item.url,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }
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
        targetValue = if (hasMedia) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        label = "detector_bg"
    )

    Surface(
        color = containerBg,
        shadowElevation = 8.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (hasMedia) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.outlineVariant
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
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
                            if (hasMedia) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                            else MaterialTheme.colorScheme.surfaceContainer
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Radar,
                        contentDescription = "Video detector",
                        tint = if (hasMedia) MaterialTheme.colorScheme.primary.copy(alpha = radarAlpha)
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (hasMedia) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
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

            Box(
                modifier = Modifier
                    .scale(pulseScale)
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
                        )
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
