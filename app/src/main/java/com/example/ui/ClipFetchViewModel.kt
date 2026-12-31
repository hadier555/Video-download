package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AnalysisResult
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
    VAULT("vault", "Vault")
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

sealed class AnalysisUiState {
    data object Idle : AnalysisUiState()
    data object Loading : AnalysisUiState()
    data class Success(val result: AnalysisResult) : AnalysisUiState()
    data class Error(val message: String) : AnalysisUiState()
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
    val showDetectedSheet: Boolean = false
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

    // Eagerly collect so download polling always sees active DB rows immediately
    val allDownloads: StateFlow<List<DownloadRecord>> = downloadRepository.allDownloads
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val bookmarks: StateFlow<List<BookmarkEntity>> = downloadRepository.bookmarks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _currentTab = MutableStateFlow(AppTab.HOME)
    val currentTab: StateFlow<AppTab> = _currentTab.asStateFlow()

    private val _urlInput = MutableStateFlow("")
    val urlInput: StateFlow<String> = _urlInput.asStateFlow()

    private val _analysisState = MutableStateFlow<AnalysisUiState>(AnalysisUiState.Idle)
    val analysisState: StateFlow<AnalysisUiState> = _analysisState.asStateFlow()

    private val _showAnalysisSheet = MutableStateFlow(false)
    val showAnalysisSheet: StateFlow<Boolean> = _showAnalysisSheet.asStateFlow()

    private val _browserState = MutableStateFlow(BrowserUiState())
    val browserState: StateFlow<BrowserUiState> = _browserState.asStateFlow()

    private val _activePlayer = MutableStateFlow<PlayerTarget?>(null)
    val activePlayer: StateFlow<PlayerTarget?> = _activePlayer.asStateFlow()

    private val _showSettingsSheet = MutableStateFlow(false)
    val showSettingsSheet: StateFlow<Boolean> = _showSettingsSheet.asStateFlow()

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
                            "Saved to Vault: ${finishedNow.first()}"
                        } else {
                            "${finishedNow.size} downloads completed"
                        }
                    }
                    delay(1000L)
                } else {
                    delay(1800L)
                }
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _currentTab.value = tab
    }

    fun updateUrlInput(value: String) {
        _urlInput.value = value
        if (_analysisState.value is AnalysisUiState.Error) {
            _analysisState.value = AnalysisUiState.Idle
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
        _analysisState.value = AnalysisUiState.Loading
        _showAnalysisSheet.value = true

        viewModelScope.launch {
            val result = analyzer.analyze(target)
            result.fold(
                onSuccess = { analysis ->
                    _analysisState.value = AnalysisUiState.Success(analysis)
                },
                onFailure = { err ->
                    _analysisState.value = AnalysisUiState.Error(
                        err.message ?: "Unable to analyze this link."
                    )
                }
            )
        }
    }

    fun dismissAnalysisSheet() {
        _showAnalysisSheet.value = false
    }

    fun startDownload(item: DetectedMediaItem, customTitle: String? = null) {
        val finalItem = if (!customTitle.isNullOrBlank()) {
            item.copy(title = customTitle.trim())
        } else {
            item
        }
        viewModelScope.launch {
            val wifiOnly = preferences.value.wifiOnlyDownloads
            downloadRepository.enqueueDownload(finalItem, wifiOnly).fold(
                onSuccess = {
                    _showAnalysisSheet.value = false
                    _browserState.value = _browserState.value.copy(showDetectedSheet = false)
                    _snackbarMessage.value = "Queued: ${finalItem.title}"
                    _currentTab.value = AppTab.DOWNLOADS
                    downloadRepository.refreshStatuses(allDownloads.value)
                },
                onFailure = { err ->
                    _snackbarMessage.value = "Download failed: ${err.message ?: "Invalid URL"}"
                }
            )
        }
    }

    fun downloadAll(items: List<DetectedMediaItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val wifiOnly = preferences.value.wifiOnlyDownloads
            var queued = 0
            items.take(10).forEach { item ->
                if (downloadRepository.enqueueDownload(item, wifiOnly).isSuccess) {
                    queued++
                }
            }
            _showAnalysisSheet.value = false
            _browserState.value = _browserState.value.copy(showDetectedSheet = false)
            if (queued > 0) {
                _snackbarMessage.value = "Queued $queued downloads"
                _currentTab.value = AppTab.DOWNLOADS
            } else {
                _snackbarMessage.value = "Could not queue selected links"
            }
        }
    }

    fun streamItem(item: DetectedMediaItem) {
        if (!UrlValidator.isSafeWebUrl(item.url)) {
            _snackbarMessage.value = "Cannot stream unsupported URL."
            return
        }
        _showAnalysisSheet.value = false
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
                    _snackbarMessage.value = "Added to Vault"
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
        _browserState.value = _browserState.value.copy(
            currentUrl = url,
            addressInput = url,
            pageTitle = title?.ifBlank { UrlValidator.hostOf(url) } ?: UrlValidator.hostOf(url),
            isLoading = false,
            loadProgress = 100,
            canGoBack = canGoBack,
            canGoForward = canGoForward
        )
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

    // Vault & Queue filter actions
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

    // Settings actions
    fun setSettingsVisible(visible: Boolean) {
        _showSettingsSheet.value = visible
    }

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
            // Some document providers allow temporary access only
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
