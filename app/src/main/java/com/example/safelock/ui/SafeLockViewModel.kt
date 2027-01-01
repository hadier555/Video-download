package com.example.safelock.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.safelock.data.SafeLockDatabase
import com.example.safelock.data.SafeLockRepository
import com.example.safelock.data.VaultFileCategory
import com.example.safelock.data.VaultFileEntity
import com.example.safelock.data.VaultFileSort
import com.example.safelock.data.VaultImportProgress
import com.example.safelock.security.AutoLockTimeout
import com.example.safelock.security.BiometricHelper
import com.example.safelock.security.CredentialStore
import com.example.safelock.security.LockCredentialType
import com.example.safelock.security.SafeLockSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.crypto.SecretKey

sealed class SafeLockRoute {
    data object Dashboard : SafeLockRoute()
    data class Category(val category: VaultFileCategory?) : SafeLockRoute() // null = All Files
    data class PhotoViewer(val initialFileId: String) : SafeLockRoute()
    data class VideoPlayer(val file: VaultFileEntity) : SafeLockRoute()
    data class DocumentPreview(val file: VaultFileEntity) : SafeLockRoute()
    data object Settings : SafeLockRoute()
}

data class ActiveDecryptedFile(
    val entity: VaultFileEntity,
    val file: File
)

class SafeLockViewModel(application: Application) : AndroidViewModel(application) {

    private val credentialStore = CredentialStore(application)
    private val database = SafeLockDatabase.getInstance(application)
    val repository = SafeLockRepository(application, database.vaultFileDao())

    private val _settings = MutableStateFlow(credentialStore.readSettings())
    val settings: StateFlow<SafeLockSettings> = _settings.asStateFlow()

    // In-memory unlocked session key only; never persisted in plaintext
    private var sessionDek: SecretKey? = null
    private var lastBackgroundTimestampMs: Long = 0L

    private val _isUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _isAuthenticating = MutableStateFlow(false)
    val isAuthenticating: StateFlow<Boolean> = _isAuthenticating.asStateFlow()

    private val _lockoutSeconds = MutableStateFlow(0)
    val lockoutSeconds: StateFlow<Int> = _lockoutSeconds.asStateFlow()

    private val _pendingRecoveryKeyDisplay = MutableStateFlow<String?>(null)
    val pendingRecoveryKeyDisplay: StateFlow<String?> = _pendingRecoveryKeyDisplay.asStateFlow()

    private val _routeStack = MutableStateFlow<List<SafeLockRoute>>(listOf(SafeLockRoute.Dashboard))
    val routeStack: StateFlow<List<SafeLockRoute>> = _routeStack.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sortMode = MutableStateFlow(VaultFileSort.DATE)
    val sortMode: StateFlow<VaultFileSort> = _sortMode.asStateFlow()

    private val _importProgress = MutableStateFlow<VaultImportProgress?>(null)
    val importProgress: StateFlow<VaultImportProgress?> = _importProgress.asStateFlow()

    private val _activeDecrypted = MutableStateFlow<ActiveDecryptedFile?>(null)
    val activeDecrypted: StateFlow<ActiveDecryptedFile?> = _activeDecrypted.asStateFlow()

    private val _isDecrypting = MutableStateFlow(false)
    val isDecrypting: StateFlow<Boolean> = _isDecrypting.asStateFlow()

    private val _thumbnailCache = MutableStateFlow<Map<String, ByteArray>>(emptyMap())
    val thumbnailCache: StateFlow<Map<String, ByteArray>> = _thumbnailCache.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _availableStorageBytes = MutableStateFlow(repository.availableStorageBytes())
    val availableStorageBytes: StateFlow<Long> = _availableStorageBytes.asStateFlow()

    val isBiometricAvailable: Boolean
        get() = BiometricHelper.isBiometricAvailable(getApplication())

    val vaultFiles: StateFlow<List<VaultFileEntity>> = repository.allFiles
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val activeRoute: SafeLockRoute
        get() = _routeStack.value.lastOrNull() ?: SafeLockRoute.Dashboard

    init {
        // Wipe any stale decrypted temporary files left behind if app was killed mid-preview
        viewModelScope.launch(Dispatchers.IO) {
            repository.clearTempDecryptedFiles(secureOverwrite = _settings.value.secureDeleteOverwrite)
        }
        refreshLockoutTimer()
    }

    private fun refreshLockoutTimer() {
        val remaining = credentialStore.remainingLockoutSeconds()
        _lockoutSeconds.value = remaining
        if (remaining > 0) {
            viewModelScope.launch {
                while (true) {
                    val left = credentialStore.remainingLockoutSeconds()
                    _lockoutSeconds.value = left
                    if (left <= 0) break
                    delay(1000L)
                }
            }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun clearAuthError() {
        _authError.value = null
    }

    fun completeInitialSetup(
        type: LockCredentialType,
        secret: String,
        enableBiometric: Boolean = false
    ) {
        if (_isAuthenticating.value) return
        _isAuthenticating.value = true
        _authError.value = null
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.Default) {
                    runCatching {
                        val recKey = credentialStore.initializeVault(
                            type,
                            secret,
                            enableBiometric && isBiometricAvailable
                        )
                        val dek = credentialStore.unwrapVaultKeyWithKeystore()
                        recKey to dek
                    }
                }
                result.fold(
                    onSuccess = { (recoveryKey, dek) ->
                        _settings.value = credentialStore.readSettings()
                        sessionDek = dek
                        _pendingRecoveryKeyDisplay.value = recoveryKey
                        _authError.value = null
                        _statusMessage.value = "4-digit Safe Lock created!"
                    },
                    onFailure = { err ->
                        _authError.value = "Could not create lock: ${err.message ?: "encryption error"}"
                    }
                )
            } finally {
                _isAuthenticating.value = false
            }
        }
    }

    fun confirmRecoveryKeySaved() {
        _pendingRecoveryKeyDisplay.value = null
        _isUnlocked.value = sessionDek != null
        _routeStack.value = listOf(SafeLockRoute.Dashboard)
        refreshStorageInfo()
    }

    fun unlockWithCredential(secret: String) {
        if (secret.isBlank()) {
            _authError.value = "Enter your PIN or password."
            return
        }
        val remaining = credentialStore.remainingLockoutSeconds()
        if (remaining > 0) {
            _lockoutSeconds.value = remaining
            _authError.value = "Too many wrong attempts. Wait ${remaining}s."
            return
        }
        if (_isAuthenticating.value) return
        _isAuthenticating.value = true
        viewModelScope.launch {
            try {
                val (ok, dek) = withContext(Dispatchers.Default) {
                    val valid = credentialStore.verifyCredential(secret)
                    val unwrapped = if (valid) credentialStore.unwrapVaultKeyWithKeystore() else null
                    valid to unwrapped
                }
                if (ok) {
                    if (dek != null) {
                        sessionDek = dek
                        _isUnlocked.value = true
                        _authError.value = null
                        _settings.value = credentialStore.readSettings()
                        refreshStorageInfo()
                    } else {
                        _authError.value = "Keystore key unavailable. Use your Recovery Key to restore access."
                    }
                } else {
                    _settings.value = credentialStore.readSettings()
                    val left = credentialStore.remainingLockoutSeconds()
                    _lockoutSeconds.value = left
                    _authError.value = if (left > 0) {
                        "Incorrect code. Locked for ${left}s."
                    } else {
                        "Incorrect code. Please try again."
                    }
                }
            } finally {
                _isAuthenticating.value = false
            }
        }
    }

    fun unlockWithBiometricSuccess() {
        val dek = credentialStore.unwrapVaultKeyWithKeystore()
        if (dek != null) {
            sessionDek = dek
            _isUnlocked.value = true
            _authError.value = null
            refreshStorageInfo()
        } else {
            _authError.value = "Could not unlock encryption key. Use your Recovery Key."
        }
    }

    fun recoverWithKeyAndResetCredential(
        recoveryKeyInput: String,
        newType: LockCredentialType,
        newSecret: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val dek = withContext(Dispatchers.Default) {
                credentialStore.verifyAndUnwrapWithRecoveryKey(recoveryKeyInput)
            }
            if (dek == null) {
                onResult(false, "Recovery key did not match. Encrypted files remain locked.")
                return@launch
            }
            withContext(Dispatchers.Default) {
                credentialStore.updateCredential(newType, newSecret)
            }
            sessionDek = dek
            _settings.value = credentialStore.readSettings()
            _isUnlocked.value = true
            _authError.value = null
            _routeStack.value = listOf(SafeLockRoute.Dashboard)
            refreshStorageInfo()
            onResult(true, "Access restored and new credential saved.")
        }
    }

    fun lockNow() {
        closeActiveDecrypted()
        sessionDek = null
        _isUnlocked.value = false
        _thumbnailCache.value = emptyMap()
        _routeStack.value = listOf(SafeLockRoute.Dashboard)
        _searchQuery.value = ""
        viewModelScope.launch(Dispatchers.IO) {
            repository.clearTempDecryptedFiles(secureOverwrite = _settings.value.secureDeleteOverwrite)
        }
    }

    fun onAppBackgrounded() {
        if (_isUnlocked.value) {
            lastBackgroundTimestampMs = System.currentTimeMillis()
        }
    }

    fun onAppForegrounded() {
        if (!_isUnlocked.value || lastBackgroundTimestampMs == 0L) return
        val timeout = _settings.value.autoLockTimeout
        if (timeout == AutoLockTimeout.NEVER_WHILE_OPEN) {
            lastBackgroundTimestampMs = 0L
            return
        }
        val elapsed = System.currentTimeMillis() - lastBackgroundTimestampMs
        lastBackgroundTimestampMs = 0L
        if (elapsed >= timeout.durationMs) {
            lockNow()
        }
    }

    // Navigation inside Safe Lock
    fun openCategory(category: VaultFileCategory?) {
        _searchQuery.value = ""
        _routeStack.value = _routeStack.value + SafeLockRoute.Category(category)
    }

    fun openSettings() {
        _routeStack.value = _routeStack.value + SafeLockRoute.Settings
    }

    fun openPhotoViewer(file: VaultFileEntity) {
        _routeStack.value = _routeStack.value + SafeLockRoute.PhotoViewer(file.id)
        decryptFileForPreview(file)
    }

    fun openVideoPlayer(file: VaultFileEntity) {
        _routeStack.value = _routeStack.value + SafeLockRoute.VideoPlayer(file)
        decryptFileForPreview(file)
    }

    fun openDocumentPreview(file: VaultFileEntity) {
        _routeStack.value = _routeStack.value + SafeLockRoute.DocumentPreview(file)
        decryptFileForPreview(file)
    }

    fun popRoute() {
        val current = _routeStack.value
        val popped = current.lastOrNull()
        if (popped is SafeLockRoute.PhotoViewer ||
            popped is SafeLockRoute.VideoPlayer ||
            popped is SafeLockRoute.DocumentPreview
        ) {
            closeActiveDecrypted()
        }
        if (current.size > 1) {
            _routeStack.value = current.dropLast(1)
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun cycleSortMode() {
        val entries = VaultFileSort.entries
        _sortMode.value = entries[(_sortMode.value.ordinal + 1) % entries.size]
    }

    fun refreshStorageInfo() {
        _availableStorageBytes.value = repository.availableStorageBytes()
    }

    // Import & encryption
    fun importFiles(uris: List<Uri>, forcedCategory: VaultFileCategory? = null) {
        val dek = sessionDek
        if (dek == null) {
            _statusMessage.value = "Unlock Safe Lock first to import files."
            return
        }
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val summary = repository.importUris(
                uris = uris,
                dataKey = dek,
                forcedCategory = forcedCategory,
                onProgress = { prog -> _importProgress.value = prog }
            )
            _importProgress.value = null
            refreshStorageInfo()
            _statusMessage.value = buildString {
                if (summary.importedCount > 0) append("Encrypted ${summary.importedCount} file(s)")
                if (summary.duplicateCount > 0) {
                    if (isNotEmpty()) append(" • ")
                    append("${summary.duplicateCount} duplicate skipped")
                }
                if (summary.failedCount > 0) {
                    if (isNotEmpty()) append(" • ")
                    append("${summary.failedCount} failed")
                    summary.lastError?.let { append(": $it") }
                }
            }.ifBlank { "No files imported" }
        }
    }

    fun loadThumbnail(entity: VaultFileEntity) {
        if (entity.thumbnailFileName == null) return
        if (_thumbnailCache.value.containsKey(entity.id)) return
        val dek = sessionDek ?: return
        viewModelScope.launch {
            val bytes = repository.decryptThumbnailBytes(entity, dek) ?: return@launch
            _thumbnailCache.value = _thumbnailCache.value + (entity.id to bytes)
        }
    }

    fun decryptFileForPreview(entity: VaultFileEntity) {
        val dek = sessionDek ?: return
        closeActiveDecrypted()
        _isDecrypting.value = true
        viewModelScope.launch {
            repository.decryptToTempFile(entity, dek).fold(
                onSuccess = { file ->
                    _activeDecrypted.value = ActiveDecryptedFile(entity, file)
                },
                onFailure = { err ->
                    _statusMessage.value = "Decryption failed: ${err.message ?: "corrupted or wrong key"}"
                }
            )
            _isDecrypting.value = false
        }
    }

    fun closeActiveDecrypted() {
        val prev = _activeDecrypted.value
        _activeDecrypted.value = null
        if (prev != null) {
            val overwrite = _settings.value.secureDeleteOverwrite
            viewModelScope.launch(Dispatchers.IO) {
                com.example.safelock.security.VaultCrypto.secureDelete(prev.file, overwrite = overwrite)
            }
        }
    }

    fun exportFile(entity: VaultFileEntity, destinationUri: Uri) {
        val dek = sessionDek ?: run {
            _statusMessage.value = "Unlock Safe Lock before exporting files."
            return
        }
        viewModelScope.launch {
            repository.exportToUri(entity, destinationUri, dek).fold(
                onSuccess = { bytes ->
                    _statusMessage.value = "Exported ${entity.displayName} (${formatBytes(bytes)})"
                },
                onFailure = { err ->
                    _statusMessage.value = "Export failed: ${err.message}"
                }
            )
        }
    }

    fun renameFile(entity: VaultFileEntity, newName: String) {
        viewModelScope.launch {
            repository.renameFile(entity.id, newName)
            _statusMessage.value = "Renamed to $newName"
        }
    }

    fun deleteFile(entity: VaultFileEntity) {
        viewModelScope.launch {
            if (_activeDecrypted.value?.entity?.id == entity.id) {
                closeActiveDecrypted()
            }
            repository.deleteFile(entity, secureOverwrite = _settings.value.secureDeleteOverwrite)
            _thumbnailCache.value = _thumbnailCache.value - entity.id
            refreshStorageInfo()
            _statusMessage.value = "Deleted ${entity.displayName}"
        }
    }

    // Settings updates
    fun changeCredential(
        currentSecret: String,
        newType: LockCredentialType,
        newSecret: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) {
                credentialStore.verifyCredential(currentSecret)
            }
            if (!ok) {
                onResult(false, "Current PIN or password is incorrect.")
                return@launch
            }
            withContext(Dispatchers.Default) {
                credentialStore.updateCredential(newType, newSecret)
            }
            _settings.value = credentialStore.readSettings()
            onResult(true, "Updated to ${newType.label}.")
        }
    }

    fun rotateRecoveryKey(currentSecret: String, onResult: (String?, String) -> Unit) {
        val dek = sessionDek ?: run {
            onResult(null, "Unlock vault first.")
            return
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) {
                credentialStore.verifyCredential(currentSecret)
            }
            if (!ok) {
                onResult(null, "Current PIN or password is incorrect.")
                return@launch
            }
            val newKey = withContext(Dispatchers.Default) {
                credentialStore.rotateRecoveryKey(dek)
            }
            onResult(newKey, "New recovery key generated. Save it securely.")
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        credentialStore.setBiometricEnabled(enabled && isBiometricAvailable)
        _settings.value = credentialStore.readSettings()
    }

    fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        credentialStore.setAutoLockTimeout(timeout)
        _settings.value = credentialStore.readSettings()
    }

    fun setLockEntireAppOnLaunch(enabled: Boolean) {
        credentialStore.setLockEntireAppOnLaunch(enabled)
        _settings.value = credentialStore.readSettings()
    }

    fun setSecureDeleteOverwrite(enabled: Boolean) {
        credentialStore.setSecureDeleteOverwrite(enabled)
        _settings.value = credentialStore.readSettings()
    }

    fun setBlockScreenshots(enabled: Boolean) {
        credentialStore.setBlockScreenshots(enabled)
        _settings.value = credentialStore.readSettings()
    }

    fun resetEntireVaultAfterLostCredentials() {
        viewModelScope.launch {
            closeActiveDecrypted()
            repository.wipeAllVaultData()
            credentialStore.wipeCredentials()
            sessionDek = null
            _isUnlocked.value = false
            _thumbnailCache.value = emptyMap()
            _pendingRecoveryKeyDisplay.value = null
            _settings.value = credentialStore.readSettings()
            _routeStack.value = listOf(SafeLockRoute.Dashboard)
            refreshStorageInfo()
            _statusMessage.value = "Vault reset complete. You can create a new lock."
        }
    }

    override fun onCleared() {
        super.onCleared()
        repository.clearTempDecryptedFiles(secureOverwrite = true)
        sessionDek = null
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(java.util.Locale.US, "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(java.util.Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(java.util.Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}
