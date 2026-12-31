package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.DetectedMediaItem
import com.example.data.DownloadStatus
import com.example.ui.AppTab
import com.example.ui.ClipFetchViewModel
import com.example.ui.VaultSort
import com.example.ui.components.AnalysisResultSheet
import com.example.ui.components.BrowserDetectedMediaSheet
import com.example.ui.components.SettingsSheet
import com.example.ui.screens.BrowserScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MediaPlayerScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.theme.ClipFetchTheme

class MainActivity : ComponentActivity() {

    private val viewModel: ClipFetchViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShareIntent(intent)

        setContent {
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
            ClipFetchTheme(darkTheme = prefs.darkMode) {
                ClipFetchApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            viewModel.handleIncomingSharedText(text)
        }
    }
}

private data class NavDestination(
    val tab: AppTab,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val navDestinations = listOf(
    NavDestination(AppTab.HOME, Icons.Rounded.Home, Icons.Outlined.Home),
    NavDestination(AppTab.BROWSER, Icons.Rounded.Public, Icons.Outlined.Public),
    NavDestination(AppTab.DOWNLOADS, Icons.Rounded.Download, Icons.Outlined.Download),
    NavDestination(AppTab.VAULT, Icons.Rounded.Folder, Icons.Outlined.Folder)
)

@Composable
fun ClipFetchApp(viewModel: ClipFetchViewModel) {
    val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
    val urlInput by viewModel.urlInput.collectAsStateWithLifecycle()
    val analysisState by viewModel.analysisState.collectAsStateWithLifecycle()
    val showAnalysisSheet by viewModel.showAnalysisSheet.collectAsStateWithLifecycle()
    val allDownloads by viewModel.allDownloads.collectAsStateWithLifecycle()
    val activeDownloadCount by viewModel.activeDownloadCount.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val browserState by viewModel.browserState.collectAsStateWithLifecycle()
    val activePlayer by viewModel.activePlayer.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val showSettings by viewModel.showSettingsSheet.collectAsStateWithLifecycle()
    val vaultCategory by viewModel.vaultCategory.collectAsStateWithLifecycle()
    val vaultSearch by viewModel.vaultSearch.collectAsStateWithLifecycle()
    val vaultSort by viewModel.vaultSort.collectAsStateWithLifecycle()
    val vaultGridMode by viewModel.vaultGridMode.collectAsStateWithLifecycle()
    val downloadsFilter by viewModel.downloadsFilter.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* DownloadManager still works gracefully even if notifications denied */ }

    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.importLocalMedia(uri)
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) viewModel.setCustomStorageFolder(uri)
    }

    val ensureNotificationAndDownload: (DetectedMediaItem, String?) -> Unit =
        { item, customTitle ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            viewModel.startDownload(item, customTitle)
        }

    val ensureNotificationAndDownloadAll: (List<DetectedMediaItem>) -> Unit = { items ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        viewModel.downloadAll(items)
    }

    val launchMediaImport = {
        mediaPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
        )
    }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackbar()
    }

    BackHandler(enabled = activePlayer == null && currentTab != AppTab.HOME) {
        viewModel.selectTab(AppTab.HOME)
    }

    val activeDownloadsList = remember(allDownloads) {
        allDownloads.filter {
            it.downloadStatus == DownloadStatus.QUEUED ||
                it.downloadStatus == DownloadStatus.DOWNLOADING ||
                it.downloadStatus == DownloadStatus.PAUSED
        }
    }
    val completedVaultList = remember(allDownloads) {
        allDownloads.filter {
            it.downloadStatus == DownloadStatus.COMPLETED ||
                it.downloadStatus == DownloadStatus.LOCAL
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useNavRail) {
                        Box {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                tonalElevation = 0.dp
                            ) {
                                navDestinations.forEach { dest ->
                                    val selected = currentTab == dest.tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { viewModel.selectTab(dest.tab) },
                                        label = { Text(dest.tab.label) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                        ),
                                        icon = {
                                            NavTabIcon(
                                                dest = dest,
                                                selected = selected,
                                                activeBadgeCount = if (dest.tab == AppTab.DOWNLOADS) activeDownloadCount else 0
                                            )
                                        },
                                        modifier = Modifier.testTag("nav_${dest.tab.route}")
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            navDestinations.forEach { dest ->
                                val selected = currentTab == dest.tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(dest.tab) },
                                    label = { Text(dest.tab.label) },
                                    icon = {
                                        NavTabIcon(
                                            dest = dest,
                                            selected = selected,
                                            activeBadgeCount = if (dest.tab == AppTab.DOWNLOADS) activeDownloadCount else 0
                                        )
                                    },
                                    modifier = Modifier.testTag("rail_${dest.tab.route}")
                                )
                            }
                        }
                    }

                    Crossfade(
                        targetState = currentTab,
                        label = "tab_crossfade",
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.background)
                    ) { tab ->
                        when (tab) {
                            AppTab.HOME -> HomeScreen(
                                urlInput = urlInput,
                                activeDownloads = activeDownloadsList,
                                recentVaultItems = completedVaultList,
                                onUrlChange = viewModel::updateUrlInput,
                                onAnalyzeClick = { override -> viewModel.analyzeLink(override) },
                                onOpenHub = { url -> viewModel.openInBrowser(url) },
                                onOpenDownloadsTab = { viewModel.selectTab(AppTab.DOWNLOADS) },
                                onPlayVaultItem = viewModel::playRecord,
                                onImportLocalClick = launchMediaImport,
                                onSettingsClick = { viewModel.setSettingsVisible(true) },
                                onNotify = viewModel::notifyMessage
                            )

                            AppTab.BROWSER -> BrowserScreen(
                                state = browserState,
                                bookmarks = bookmarks,
                                autoSniffEnabled = preferences.browserAutoSniff,
                                onAddressChange = viewModel::updateBrowserAddressInput,
                                onAddressSubmit = viewModel::submitBrowserAddress,
                                onPendingLoadConsumed = viewModel::consumePendingBrowserLoad,
                                onPageStarted = viewModel::onBrowserPageStarted,
                                onPageFinished = viewModel::onBrowserPageFinished,
                                onPageError = viewModel::onBrowserError,
                                onProgressChanged = viewModel::onBrowserProgress,
                                onMediaDetected = viewModel::onBrowserMediaDetected,
                                onInspectCurrentPage = { url -> viewModel.analyzeLink(url) },
                                onToggleBookmark = viewModel::toggleCurrentPageBookmark,
                                onRemoveBookmark = viewModel::removeBookmark,
                                onOpenBookmark = viewModel::openInBrowser,
                                onShowDetectedSheet = { viewModel.setBrowserDetectedSheetVisible(true) }
                            )

                            AppTab.DOWNLOADS -> DownloadsScreen(
                                downloads = allDownloads,
                                selectedFilter = downloadsFilter,
                                customFolderLabel = preferences.customFolderLabel,
                                onFilterChange = viewModel::setDownloadsFilter,
                                onAllowStorageFolder = { folderPickerLauncher.launch(null) },
                                onPlay = viewModel::playRecord,
                                onRetry = viewModel::retryDownload,
                                onDelete = { viewModel.deleteDownload(it, removeSystemFile = true) },
                                onClearFinished = viewModel::clearFinishedDownloads,
                                onGoHome = { viewModel.selectTab(AppTab.HOME) }
                            )

                            AppTab.VAULT -> VaultScreen(
                                allDownloads = allDownloads,
                                selectedCategory = vaultCategory,
                                searchQuery = vaultSearch,
                                sort = vaultSort,
                                isGridMode = vaultGridMode,
                                onCategorySelect = viewModel::setVaultCategory,
                                onSearchChange = viewModel::setVaultSearch,
                                onCycleSort = {
                                    val entries = VaultSort.entries
                                    val next = entries[(vaultSort.ordinal + 1) % entries.size]
                                    viewModel.setVaultSort(next)
                                },
                                onToggleGridMode = viewModel::toggleVaultGridMode,
                                onPlay = viewModel::playRecord,
                                onDelete = { viewModel.deleteDownload(it, removeSystemFile = true) },
                                onImportLocal = launchMediaImport
                            )
                        }
                    }
                }
            }
        }

        if (showAnalysisSheet) {
            AnalysisResultSheet(
                state = analysisState,
                onDismiss = viewModel::dismissAnalysisSheet,
                onDownload = ensureNotificationAndDownload,
                onDownloadAll = ensureNotificationAndDownloadAll,
                onStream = viewModel::streamItem,
                onOpenInBrowser = viewModel::openInBrowser,
                onSaveBookmark = viewModel::saveLinkBookmark
            )
        }

        if (browserState.showDetectedSheet) {
            BrowserDetectedMediaSheet(
                items = browserState.detectedMedia,
                onDismiss = { viewModel.setBrowserDetectedSheetVisible(false) },
                onDownload = { item -> ensureNotificationAndDownload(item, null) },
                onDownloadAll = ensureNotificationAndDownloadAll,
                onStream = viewModel::streamItem
            )
        }

        if (showSettings) {
            SettingsSheet(
                preferences = preferences,
                onDismiss = { viewModel.setSettingsVisible(false) },
                onDarkModeChange = viewModel::setDarkMode,
                onWifiOnlyChange = viewModel::setWifiOnly,
                onAutoSniffChange = viewModel::setAutoSniff,
                onAutoPlayChange = viewModel::setAutoPlay
            )
        }

        activePlayer?.let { target ->
            MediaPlayerScreen(
                target = target,
                onClose = viewModel::closePlayer,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun NavTabIcon(
    dest: NavDestination,
    selected: Boolean,
    activeBadgeCount: Int
) {
    val iconVector = if (selected) dest.selectedIcon else dest.unselectedIcon
    if (activeBadgeCount > 0) {
        BadgedBox(
            badge = {
                Badge(containerColor = MaterialTheme.colorScheme.secondary) {
                    Text(activeBadgeCount.toString())
                }
            }
        ) {
            Icon(imageVector = iconVector, contentDescription = dest.tab.label)
        }
    } else {
        Icon(imageVector = iconVector, contentDescription = dest.tab.label)
    }
}
