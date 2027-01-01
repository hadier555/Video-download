package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppPreferences
import com.example.data.BookmarkEntity
import com.example.data.ClipFetchDatabase
import com.example.data.DetectedMediaItem
import com.example.data.DownloadRecord
import com.example.data.DownloadRepository
import com.example.data.DownloadStatus
import com.example.data.MediaCategory
import com.example.data.MediaLinkAnalyzer
import com.example.data.PreferencesRepository
import com.example.data.UrlValidator
import com.example.data.detectors.DetectionResult
import com.example.data.detectors.InspectionStep
import com.example.data.detectors.YouTubeVideoInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class AppTab(val route: String, val label: String) {
    HOME("home", "Home"),
    BROWSER("browser", "Browser"),
    DOWNLOADS("downloads", "Downloads"),
    VAULT("vault", "History"),
    SAFE_LOCK("safelock", "Safe Lock")
}

sealed class SecondaryScreen {
    data object LinkInspector : SecondaryScreen()
    data class YouTubePreview(val info: YouTubeVideoInfo) : SecondaryScreen()
    data class SupportedMediaPreview(val result: DetectionResult) : SecondaryScreen()
    data object Settings : SecondaryScreen()
    data object About : SecondaryScreen()
}

enum class VaultSort(val label: String) {
    NEWEST("Newest"),
    NAME("Name"),
    SIZE("Size")
}

enum class DownloadsFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    DONE("Completed")
}

sealed class InspectionUiState {
    data object Idle : InspectionUiState()
    data object Loading : InspectionUiState()
    data class Success(val result: DetectionResult) : InspectionUiState()
    data class Error(val message: String) : InspectionUiState()
}

data class PlayerTarget(
    val uriString: String,
    val title: String,
    val category: MediaCategory,
    val formatLabel: String,
    val sourceUrl: String,
    val thumbnailUrl: String? = null,
    val isRemoteStream: Boolean = false
)

data class BrowserTabInfo(
    val id: String = java.util.UUID.randomUUID().toString(),
    val url: String = "https://archive.org/details/movies",
    val title: String = "Internet Archive",
    val isIncognito: Boolean = false
)

data class BrowserHistoryItem(
    val url: String,
    val title: String,
    val visitedAt: Long = System.currentTimeMillis()
)

data class BrowserUiState(
    val currentUrl: String = "https://archive.org/details/movies",
    val addressInput: String = "https://archive.org/details/movies",
    val pageTitle: String = "Internet Archive",
    val loadProgress: Int = 0,
    val isLoading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val errorMessage: String? = null,
    val detectedMedia: List<DetectedMediaItem> = emptyList(),
    val pendingLoadUrl: String? = null,
    val showDetectedSheet: Boolean = false,
    val desktopMode: Boolean = false,
    val isIncognito: Boolean = false,
    val tabs: List<BrowserTabInfo> = listOf(BrowserTabInfo()),
    val activeTabIndex: Int = 0,
    val sessionHistory: List<BrowserHistoryItem> = emptyList()
)

class ClipFetchViewModel(application: Application) : AndroidViewModel(application) {

    private val database = ClipFetchDatabase.getInstance(application)
    private val downloadRepository = DownloadRepository(
        context = application,
        downloadDao = database.downloadDao(),
        bookmarkDao = database.bookmarkDao()
    )
    private val preferencesRepository = PreferencesRepository(application)
    private val analyzer = MediaLinkAnalyzer()

    val preferences: StateFlow<AppPreferences> = preferencesRepository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    // Eagerly collect so polling always sees active Room rows immediately
    val allDownloads: StateFlow<List<DownloadRecord>> = downloadRepository.allDownloads
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val bookmarks: StateFlow<List<BookmarkEntity>> = downloadRepository.bookmarks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _currentTab = MutableStateFlow(AppTab.HOME)
    val currentTab: StateFlow<AppTab> = _currentTab.asStateFlow()

    private val _secondaryStack = MutableStateFlow<List<SecondaryScreen>>(emptyList())
    val secondaryStack: StateFlow<List<SecondaryScreen>> = _secondaryStack.asStateFlow()

    private val _urlInput = MutableStateFlow("")
    val urlInput: StateFlow<String> = _urlInput.asStateFlow()

    private val _inspectionState = MutableStateFlow<InspectionUiState>(InspectionUiState.Idle)
    val inspectionState: StateFlow<InspectionUiState> = _inspectionState.asStateFlow()

    private val _inspectionSteps = MutableStateFlow<List<InspectionStep>>(emptyList())
    val inspectionSteps: StateFlow<List<InspectionStep>> = _inspectionSteps.asStateFlow()

    private val _browserState = MutableStateFlow(BrowserUiState())
    val browserState: StateFlow<BrowserUiState> = _browserState.asStateFlow()

    private val _activePlayer = MutableStateFlow<PlayerTarget?>(null)
    val activePlayer: StateFlow<PlayerTarget?> = _activePlayer.asStateFlow()

    private val _vaultCategory = MutableStateFlow<MediaCategory?>(null)
    val vaultCategory: StateFlow<MediaCategory?> = _vaultCategory.asStateFlow()

    private val _vaultSearch = MutableStateFlow("")
    val vaultSearch: StateFlow<String> = _vaultSearch.asStateFlow()

    private val _vaultSort = MutableStateFlow(VaultSort.NEWEST)
    val vaultSort: StateFlow<VaultSort> = _vaultSort.asStateFlow()

    private val _vaultGridMode = MutableStateFlow(false)
    val vaultGridMode: StateFlow<Boolean> = _vaultGridMode.asStateFlow()

    private val _downloadsFilter = MutableStateFlow(DownloadsFilter.ALL)
    val downloadsFilter: StateFlow<DownloadsFilter> = _downloadsFilter.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    val activeDownloadCount: StateFlow<Int> = allDownloads
        .map { list ->
            list.count {
                it.downloadStatus == DownloadStatus.QUEUED ||
                    it.downloadStatus == DownloadStatus.DOWNLOADING ||
                    it.downloadStatus == DownloadStatus.PAUSED
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    init {
        startDownloadStatusPolling()
    }

    private fun startDownloadStatusPolling() {
        viewModelScope.launch {
            while (isActive) {
                val snapshot = allDownloads.value
                val hasActive = snapshot.any {
                    it.systemDownloadId > 0L && (
                        it.downloadStatus == DownloadStatus.QUEUED ||
                            it.downloadStatus == DownloadStatus.DOWNLOADING ||
                            it.downloadStatus == DownloadStatus.PAUSED
                        )
                }
                if (hasActive) {
                    val finishedNow = downloadRepository.refreshStatuses(snapshot)
                    if (finishedNow.isNotEmpty()) {
                        _snackbarMessage.value = if (finishedNow.size == 1) {
                            "Download completed: ${finishedNow.first()}"
                        } else {
                            "${finishedNow.size} downloads completed"
                        }
                    }
                    delay(1000L)
                } else {
                    delay(2000L)
                }
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _secondaryStack.value = emptyList()
        _currentTab.value = tab
    }

    fun pushScreen(screen: SecondaryScreen) {
        _secondaryStack.value = _secondaryStack.value + screen
    }

    fun popScreen() {
        val current = _secondaryStack.value
        if (current.isNotEmpty()) {
            _secondaryStack.value = current.dropLast(1)
        }
    }

    fun openLinkInspector() {
        _secondaryStack.value = listOf(SecondaryScreen.LinkInspector)
    }

    fun openSettingsScreen() {
        pushScreen(SecondaryScreen.Settings)
    }

    fun openAboutScreen() {
        pushScreen(SecondaryScreen.About)
    }

    fun openYouTubePreview(result: DetectionResult) {
        val info = result.youtubeInfo ?: return
        pushScreen(SecondaryScreen.YouTubePreview(info))
    }

    fun openMediaPreview(result: DetectionResult) {
        if (!result.isDownloadEligible || result.items.isEmpty()) return
        pushScreen(SecondaryScreen.SupportedMediaPreview(result))
    }

    fun updateUrlInput(value: String) {
        _urlInput.value = value
        if (_inspectionState.value is InspectionUiState.Error) {
            _inspectionState.value = InspectionUiState.Idle
        }
    }

    fun notifyMessage(message: String) {
        _snackbarMessage.value = message
    }

    fun handleIncomingSharedText(sharedText: String?) {
        if (sharedText.isNullOrBlank()) return
        val extracted = UrlValidator.extractFirstHttpUrl(sharedText) ?: return
        _currentTab.value = AppTab.HOME
        _urlInput.value = extracted
        analyzeLink(extracted)
    }

    fun analyzeLink(rawOverride: String? = null) {
        val target = (rawOverride ?: _urlInput.value).trim()
        if (target.isBlank()) {
            _snackbarMessage.value = "Paste a media or webpage link first"
            return
        }
        if (rawOverride != null) _urlInput.value = target
        _inspectionState.value = InspectionUiState.Loading
        _inspectionSteps.value = emptyList()
        _secondaryStack.value = listOf(SecondaryScreen.LinkInspector)

        viewModelScope.launch {
            val result = analyzer.inspectStructured(target) { updatedSteps ->
                _inspectionSteps.value = updatedSteps
            }
            result.fold(
                onSuccess = { detection ->
                    _inspectionState.value = InspectionUiState.Success(detection)
                    // Automatically transition to the right dedicated preview screen
                    when {
                        detection.youtubeInfo != null -> {
                            _secondaryStack.value = listOf(
                                SecondaryScreen.LinkInspector,
                                SecondaryScreen.YouTubePreview(detection.youtubeInfo)
                            )
                        }
                        detection.isDownloadEligible && detection.items.isNotEmpty() -> {
                            _secondaryStack.value = listOf(
                                SecondaryScreen.LinkInspector,
                                SecondaryScreen.SupportedMediaPreview(detection)
                            )
                        }
                    }
                },
                onFailure = { err ->
                    _inspectionState.value = InspectionUiState.Error(
                        err.message ?: "Unable to inspect this link."
                    )
                }
            )
        }
    }

    fun startDownload(
        item: DetectedMediaItem,
        customTitle: String? = null,
        platformName: String = "Direct Media"
    ) {
        val finalItem = if (!customTitle.isNullOrBlank()) {
            item.copy(title = customTitle.trim())
        } else {
            item
        }
        viewModelScope.launch {
            val wifiOnly = preferences.value.wifiOnlyDownloads
            downloadRepository.enqueueDownload(
                item = finalItem,
                wifiOnly = wifiOnly,
                platformName = platformName
            ).fold(
                onSuccess = {
                    _secondaryStack.value = emptyList()
                    _browserState.value = _browserState.value.copy(showDetectedSheet = false)
                    _snackbarMessage.value = "Queued: ${finalItem.title}"
                    _currentTab.value = AppTab.DOWNLOADS
                    downloadRepository.refreshStatuses(allDownloads.value)
                },
                onFailure = { err ->
                    _snackbarMessage.value = err.message ?: "Download could not start."
                }
            )
        }
    }

    fun downloadAll(items: List<DetectedMediaItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val wifiOnly = preferences.value.wifiOnlyDownloads
            var queued = 0
            var lastError: String? = null
            items.take(10).forEach { item ->
                val res = downloadRepository.enqueueDownload(item, wifiOnly)
                if (res.isSuccess) {
                    queued++
                } else {
                    lastError = res.exceptionOrNull()?.message
                }
            }
            _secondaryStack.value = emptyList()
            _browserState.value = _browserState.value.copy(showDetectedSheet = false)
            if (queued > 0) {
                _snackbarMessage.value = "Queued $queued download(s)"
                _currentTab.value = AppTab.DOWNLOADS
            } else {
                _snackbarMessage.value = lastError ?: "Could not queue selected links"
            }
        }
    }

    fun streamItem(item: DetectedMediaItem) {
        if (!UrlValidator.isSafeWebUrl(item.url)) {
            _snackbarMessage.value = "Cannot preview unsupported URL."
            return
        }
        _browserState.value = _browserState.value.copy(showDetectedSheet = false)
        _activePlayer.value = PlayerTarget(
            uriString = item.url,
            title = item.title,
            category = item.category,
            formatLabel = item.formatLabel,
            sourceUrl = item.url,
            thumbnailUrl = item.thumbnailUrl,
            isRemoteStream = true
        )
    }

    fun playRecord(record: DownloadRecord) {
        val uriStr = record.localUri?.takeIf { it.isNotBlank() } ?: record.sourceUrl
        _activePlayer.value = PlayerTarget(
            uriString = uriStr,
            title = record.title,
            category = record.mediaCategory,
            formatLabel = record.formatLabel,
            sourceUrl = record.sourceUrl,
            thumbnailUrl = record.thumbnailUrl,
            isRemoteStream = record.localUri.isNullOrBlank()
        )
    }

    fun closePlayer() {
        _activePlayer.value = null
    }

    fun cancelDownload(record: DownloadRecord) {
        viewModelScope.launch {
            downloadRepository.cancelDownload(record)
            _snackbarMessage.value = "Canceled ${record.title}"
        }
    }

    fun retryDownload(record: DownloadRecord) {
        viewModelScope.launch {
            downloadRepository.retryDownload(record, preferences.value.wifiOnlyDownloads).fold(
                onSuccess = { _snackbarMessage.value = "Retrying ${record.title}" },
                onFailure = { _snackbarMessage.value = "Retry failed: ${it.message}" }
            )
        }
    }

    fun deleteDownload(record: DownloadRecord, removeSystemFile: Boolean = true) {
        viewModelScope.launch {
            downloadRepository.deleteRecord(record, removeSystemFile)
            _snackbarMessage.value = "Removed ${record.title}"
        }
    }

    fun clearFinishedDownloads() {
        viewModelScope.launch {
            downloadRepository.clearFinished()
            _snackbarMessage.value = "Cleared completed & failed items"
        }
    }

    fun importLocalMedia(uri: Uri) {
        viewModelScope.launch {
            downloadRepository.importLocalUri(uri).fold(
                onSuccess = {
                    _snackbarMessage.value = "Added to Download History"
                    _secondaryStack.value = emptyList()
                    _currentTab.value = AppTab.VAULT
                },
                onFailure = {
                    _snackbarMessage.value = "Could not import selected media"
                }
            )
        }
    }

    // Browser actions
    fun openInBrowser(url: String) {
        val safeUrl = UrlValidator.toBrowserUrlOrSearch(url)
        _secondaryStack.value = emptyList()
        _currentTab.value = AppTab.BROWSER
        _browserState.value = _browserState.value.copy(
            currentUrl = safeUrl,
            addressInput = safeUrl,
            pendingLoadUrl = safeUrl,
            errorMessage = null,
            detectedMedia = emptyList()
        )
    }

    fun updateBrowserAddressInput(value: String) {
        _browserState.value = _browserState.value.copy(addressInput = value)
    }

    fun submitBrowserAddress() {
        val safeUrl = UrlValidator.toBrowserUrlOrSearch(_browserState.value.addressInput)
        _browserState.value = _browserState.value.copy(
            addressInput = safeUrl,
            currentUrl = safeUrl,
            pendingLoadUrl = safeUrl,
            errorMessage = null,
            detectedMedia = emptyList()
        )
    }

    fun consumePendingBrowserLoad() {
        _browserState.value = _browserState.value.copy(pendingLoadUrl = null)
    }

    fun onBrowserPageStarted(url: String) {
        _browserState.value = _browserState.value.copy(
            currentUrl = url,
            addressInput = url,
            isLoading = true,
            errorMessage = null,
            detectedMedia = emptyList()
        )
    }

    fun onBrowserPageFinished(url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {
        val current = _browserState.value
        val resolvedTitle = title?.ifBlank { UrlValidator.hostOf(url) } ?: UrlValidator.hostOf(url)
        val updatedTabs = current.tabs.mapIndexed { idx, tab ->
            if (idx == current.activeTabIndex) tab.copy(url = url, title = resolvedTitle) else tab
        }
        val updatedHistory = if (!current.isIncognito && url.startsWith("https://", true)) {
            val deduped = current.sessionHistory.filterNot { it.url == url }
            (listOf(BrowserHistoryItem(url = url, title = resolvedTitle)) + deduped).take(50)
        } else {
            current.sessionHistory
        }
        _browserState.value = current.copy(
            currentUrl = url,
            addressInput = url,
            pageTitle = resolvedTitle,
            isLoading = false,
            loadProgress = 100,
            canGoBack = canGoBack,
            canGoForward = canGoForward,
            tabs = updatedTabs,
            sessionHistory = updatedHistory
        )
    }

    fun newBrowserTab(isIncognito: Boolean = false, startUrl: String = "https://duckduckgo.com") {
        val current = _browserState.value
        val safeUrl = UrlValidator.toBrowserUrlOrSearch(startUrl)
        val newTab = BrowserTabInfo(
            url = safeUrl,
            title = if (isIncognito) "Private Tab" else UrlValidator.hostOf(safeUrl).ifBlank { "New Tab" },
            isIncognito = isIncognito
        )
        val updatedTabs = current.tabs + newTab
        val newIndex = updatedTabs.lastIndex
        _browserState.value = current.copy(
            tabs = updatedTabs,
            activeTabIndex = newIndex,
            currentUrl = safeUrl,
            addressInput = safeUrl,
            pageTitle = newTab.title,
            isIncognito = isIncognito,
            pendingLoadUrl = safeUrl,
            detectedMedia = emptyList(),
            errorMessage = null
        )
    }

    fun switchBrowserTab(index: Int) {
        val current = _browserState.value
        val tab = current.tabs.getOrNull(index) ?: return
        _browserState.value = current.copy(
            activeTabIndex = index,
            currentUrl = tab.url,
            addressInput = tab.url,
            pageTitle = tab.title,
            isIncognito = tab.isIncognito,
            pendingLoadUrl = tab.url,
            detectedMedia = emptyList(),
            errorMessage = null
        )
    }

    fun closeBrowserTab(index: Int) {
        val current = _browserState.value
        if (current.tabs.size <= 1) {
            newBrowserTab(isIncognito = false)
            _browserState.value = _browserState.value.copy(
                tabs = listOf(_browserState.value.tabs.last()),
                activeTabIndex = 0
            )
            return
        }
        val remaining = current.tabs.filterIndexed { i, _ -> i != index }
        val nextIndex = index.coerceAtMost(remaining.lastIndex)
        val nextTab = remaining[nextIndex]
        _browserState.value = current.copy(
            tabs = remaining,
            activeTabIndex = nextIndex,
            currentUrl = nextTab.url,
            addressInput = nextTab.url,
            pageTitle = nextTab.title,
            isIncognito = nextTab.isIncognito,
            pendingLoadUrl = nextTab.url,
            detectedMedia = emptyList(),
            errorMessage = null
        )
    }

    fun toggleBrowserDesktopMode() {
        val next = !_browserState.value.desktopMode
        _browserState.value = _browserState.value.copy(desktopMode = next)
        _snackbarMessage.value = if (next) "Desktop site mode ON" else "Mobile site mode ON"
    }

    fun clearBrowserSessionHistory() {
        _browserState.value = _browserState.value.copy(sessionHistory = emptyList())
        _snackbarMessage.value = "Browser cache, cookies & history cleared"
    }

    fun onBrowserError(description: String) {
        _browserState.value = _browserState.value.copy(
            isLoading = false,
            errorMessage = description
        )
    }

    fun onBrowserProgress(progress: Int, canGoBack: Boolean, canGoForward: Boolean) {
        _browserState.value = _browserState.value.copy(
            loadProgress = progress,
            isLoading = progress < 100,
            canGoBack = canGoBack,
            canGoForward = canGoForward
        )
    }

    fun onBrowserMediaDetected(rawUrl: String, serverMime: String? = null) {
        if (!preferences.value.browserAutoSniff) return
        val normalized = UrlValidator.normalizeUrl(rawUrl) ?: return
        if (!normalized.startsWith("https://", ignoreCase = true)) return
        val currentList = _browserState.value.detectedMedia
        if (currentList.any { it.url == normalized }) return

        val mime = UrlValidator.guessMimeType(normalized, serverMime)
        val cat = UrlValidator.categorize(mime, normalized)
        if (cat == MediaCategory.IMAGE || cat == MediaCategory.OTHER) return

        val item = DetectedMediaItem(
            url = normalized,
            title = UrlValidator.deriveTitleFromUrl(normalized),
            mimeType = mime,
            formatLabel = UrlValidator.formatBadge(mime, normalized),
            category = cat,
            contentLengthBytes = -1L,
            sourceHost = UrlValidator.hostOf(normalized),
            qualityHint = if (cat == MediaCategory.VIDEO) "Detected Video" else "Detected Audio"
        )
        _browserState.value = _browserState.value.copy(
            detectedMedia = (listOf(item) + currentList).take(20)
        )
    }

    fun setBrowserDetectedSheetVisible(visible: Boolean) {
        _browserState.value = _browserState.value.copy(showDetectedSheet = visible)
    }

    fun saveLinkBookmark(url: String, title: String) {
        viewModelScope.launch {
            downloadRepository.saveBookmark(url, title)
            _snackbarMessage.value = "Bookmarked: $title"
        }
    }

    fun toggleCurrentPageBookmark() {
        val state = _browserState.value
        val existing = bookmarks.value.any { it.url == state.currentUrl }
        viewModelScope.launch {
            if (existing) {
                downloadRepository.removeBookmark(state.currentUrl)
                _snackbarMessage.value = "Bookmark removed"
            } else {
                downloadRepository.saveBookmark(state.currentUrl, state.pageTitle)
                _snackbarMessage.value = "Bookmarked ${state.pageTitle}"
            }
        }
    }

    fun removeBookmark(url: String) {
        viewModelScope.launch {
            downloadRepository.removeBookmark(url)
            _snackbarMessage.value = "Bookmark deleted"
        }
    }

    // History & Downloads filters
    fun setVaultCategory(category: MediaCategory?) {
        _vaultCategory.value = category
    }

    fun setVaultSearch(query: String) {
        _vaultSearch.value = query
    }

    fun setVaultSort(sort: VaultSort) {
        _vaultSort.value = sort
    }

    fun toggleVaultGridMode() {
        _vaultGridMode.value = !_vaultGridMode.value
    }

    fun setDownloadsFilter(filter: DownloadsFilter) {
        _downloadsFilter.value = filter
    }

    // Settings
    fun setDarkMode(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setDarkMode(enabled) }
    }

    fun setWifiOnly(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setWifiOnlyDownloads(enabled) }
    }

    fun setAutoSniff(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setBrowserAutoSniff(enabled) }
    }

    fun setAutoPlay(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAutoPlayNext(enabled) }
    }

    fun setCustomStorageFolder(uri: Uri) {
        val context = getApplication<Application>()
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: Exception) {
            // Temporary access only on some document providers
        }
        val readableName = uri.lastPathSegment
            ?.substringAfter(":")
            ?.ifBlank { "Selected Folder" }
            ?: "Selected Folder"
        viewModelScope.launch {
            preferencesRepository.setCustomFolder(uri.toString(), readableName)
            _snackbarMessage.value = "Storage folder allowed: $readableName"
        }
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }
}
