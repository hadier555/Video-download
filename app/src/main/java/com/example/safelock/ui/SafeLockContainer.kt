package com.example.safelock.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.safelock.data.VaultFileCategory
import com.example.safelock.data.VaultFileEntity
import com.example.safelock.security.BiometricHelper

@Composable
fun SafeLockContainer(
    viewModel: SafeLockViewModel,
    activity: FragmentActivity,
    darkMode: Boolean,
    onDarkModeChange: (Boolean) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isUnlocked by viewModel.isUnlocked.collectAsStateWithLifecycle()
    val authError by viewModel.authError.collectAsStateWithLifecycle()
    val isAuthenticating by viewModel.isAuthenticating.collectAsStateWithLifecycle()
    val lockoutSeconds by viewModel.lockoutSeconds.collectAsStateWithLifecycle()
    val pendingRecoveryKey by viewModel.pendingRecoveryKeyDisplay.collectAsStateWithLifecycle()
    val routeStack by viewModel.routeStack.collectAsStateWithLifecycle()
    val vaultFiles by viewModel.vaultFiles.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val sortMode by viewModel.sortMode.collectAsStateWithLifecycle()
    val importProgress by viewModel.importProgress.collectAsStateWithLifecycle()
    val activeDecrypted by viewModel.activeDecrypted.collectAsStateWithLifecycle()
    val isDecrypting by viewModel.isDecrypting.collectAsStateWithLifecycle()
    val thumbnailCache by viewModel.thumbnailCache.collectAsStateWithLifecycle()
    val availableBytes by viewModel.availableStorageBytes.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    var pendingExportEntity by remember { mutableStateOf<VaultFileEntity?>(null) }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        onShowMessage(msg)
        viewModel.clearStatusMessage()
    }

    // Zero-permission Android Photo Picker launchers (multiple photos / videos)
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50)
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importFiles(uris, VaultFileCategory.PHOTO)
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importFiles(uris, VaultFileCategory.VIDEO)
    }

    // SAF multi-document picker (PDF, DOC, DOCX, TXT, XLS, XLSX, PPT, ZIP)
    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importFiles(uris, VaultFileCategory.DOCUMENT)
    }

    val otherFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importFiles(uris, null)
    }

    // SAF CreateDocument launcher for exporting decrypted private files safely
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { destinationUri ->
        val target = pendingExportEntity
        pendingExportEntity = null
        if (destinationUri != null && target != null) {
            viewModel.exportFile(target, destinationUri)
        }
    }

    val startExport: (VaultFileEntity) -> Unit = { entity ->
        pendingExportEntity = entity
        exportLauncher.launch(entity.displayName)
    }

    val triggerBiometric: () -> Unit = {
        BiometricHelper.promptUnlock(
            activity = activity,
            onSuccess = { viewModel.unlockWithBiometricSuccess() },
            onError = { err -> onShowMessage(err) }
        )
    }

    val importPhotos = {
        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    val importVideos = {
        videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
    }
    val importDocuments = {
        documentPicker.launch(
            arrayOf(
                "application/pdf",
                "text/plain",
                "application/msword",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.ms-excel",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-powerpoint",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                "application/zip"
            )
        )
    }
    val importOther = {
        otherFilePicker.launch(arrayOf("*/*"))
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (!settings.isSetupComplete || pendingRecoveryKey != null || !isUnlocked) {
            SafeLockAuthScreen(
                settings = settings,
                authError = authError,
                lockoutSeconds = lockoutSeconds,
                pendingRecoveryKey = pendingRecoveryKey,
                biometricAvailable = viewModel.isBiometricAvailable,
                isBusy = isAuthenticating,
                onSetupSubmit = viewModel::completeInitialSetup,
                onRecoveryKeyConfirmed = viewModel::confirmRecoveryKeySaved,
                onUnlockSubmit = viewModel::unlockWithCredential,
                onBiometricClick = triggerBiometric,
                onRecoverWithKey = viewModel::recoverWithKeyAndResetCredential,
                onResetVault = viewModel::resetEntireVaultAfterLostCredentials,
                onClearError = viewModel::clearAuthError
            )
        } else {
            val activeRoute = routeStack.lastOrNull() ?: SafeLockRoute.Dashboard
            when (activeRoute) {
                is SafeLockRoute.Dashboard -> SafeLockDashboardScreen(
                    files = vaultFiles,
                    availableStorageBytes = availableBytes,
                    importProgress = importProgress,
                    onOpenCategory = viewModel::openCategory,
                    onImportPhotos = importPhotos,
                    onImportVideos = importVideos,
                    onImportDocuments = importDocuments,
                    onImportOtherFiles = importOther,
                    onLockNow = viewModel::lockNow,
                    onOpenSettings = viewModel::openSettings
                )

                is SafeLockRoute.Category -> VaultCategoryScreen(
                    category = activeRoute.category,
                    allFiles = vaultFiles,
                    searchQuery = searchQuery,
                    sortMode = sortMode,
                    thumbnailCache = thumbnailCache,
                    importProgress = importProgress,
                    onSearchChange = viewModel::setSearchQuery,
                    onCycleSort = viewModel::cycleSortMode,
                    onRequestThumbnail = viewModel::loadThumbnail,
                    onOpenFile = { entity ->
                        when (entity.fileCategory) {
                            VaultFileCategory.PHOTO -> viewModel.openPhotoViewer(entity)
                            VaultFileCategory.VIDEO -> viewModel.openVideoPlayer(entity)
                            else -> viewModel.openDocumentPreview(entity)
                        }
                    },
                    onImportClick = {
                        when (activeRoute.category) {
                            VaultFileCategory.PHOTO -> importPhotos()
                            VaultFileCategory.VIDEO -> importVideos()
                            VaultFileCategory.DOCUMENT -> importDocuments()
                            else -> importOther()
                        }
                    },
                    onRenameFile = viewModel::renameFile,
                    onExportFile = startExport,
                    onDeleteFile = viewModel::deleteFile,
                    onBack = viewModel::popRoute
                )

                is SafeLockRoute.PhotoViewer -> VaultPhotoViewerScreen(
                    entity = vaultFiles.firstOrNull { it.id == activeRoute.initialFileId },
                    decryptedFile = activeDecrypted,
                    isDecrypting = isDecrypting,
                    onExport = startExport,
                    onDelete = viewModel::deleteFile,
                    onBack = viewModel::popRoute
                )

                is SafeLockRoute.VideoPlayer -> VaultVideoPlayerScreen(
                    entity = activeRoute.file,
                    decryptedFile = activeDecrypted,
                    isDecrypting = isDecrypting,
                    onExport = startExport,
                    onDelete = viewModel::deleteFile,
                    onBack = viewModel::popRoute
                )

                is SafeLockRoute.DocumentPreview -> VaultDocumentPreviewScreen(
                    entity = activeRoute.file,
                    decryptedFile = activeDecrypted,
                    isDecrypting = isDecrypting,
                    onExport = startExport,
                    onDelete = viewModel::deleteFile,
                    onBack = viewModel::popRoute
                )

                is SafeLockRoute.Settings -> SafeLockSettingsScreen(
                    settings = settings,
                    darkMode = darkMode,
                    biometricAvailable = viewModel.isBiometricAvailable,
                    usedBytes = vaultFiles.sumOf { it.encryptedSizeBytes },
                    availableBytes = availableBytes,
                    onDarkModeChange = onDarkModeChange,
                    onBiometricChange = viewModel::setBiometricEnabled,
                    onAutoLockChange = viewModel::setAutoLockTimeout,
                    onLockAppLaunchChange = viewModel::setLockEntireAppOnLaunch,
                    onSecureDeleteChange = viewModel::setSecureDeleteOverwrite,
                    onBlockScreenshotsChange = viewModel::setBlockScreenshots,
                    onChangeCredential = viewModel::changeCredential,
                    onRotateRecoveryKey = viewModel::rotateRecoveryKey,
                    onResetVault = viewModel::resetEntireVaultAfterLostCredentials,
                    onBack = viewModel::popRoute
                )
            }
        }
    }
}
