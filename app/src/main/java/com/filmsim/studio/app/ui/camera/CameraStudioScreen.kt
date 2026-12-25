package com.filmsim.studio.app.ui.camera

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.filmsim.studio.app.data.CameraMode
import com.filmsim.studio.app.data.MediaCaptureType
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.components.FilmstripLutSheet
import com.filmsim.studio.app.ui.components.NikonZColors
import com.filmsim.studio.app.ui.theme.FilmColors
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.filmsim.studio.app.ui.theme.SpaceGroteskFontFamily

@Composable
fun CameraStudioScreen(
    state: FilmSimUiState,
    viewModel: FilmSimViewModel
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val strings = LocalAppStrings.current

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onCameraPermissionResult(granted, lifecycleOwner)
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onAudioPermissionResult(granted)
    }

    // Multi-format LUT batch importer (.np3, .ncp, .cube, .3dl, .look, .csp, .vlt, .lut, .xmp, Hald PNG)
    val batchCubeLutLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importMultipleCubeLuts(uris)
        }
    }

    // Zero-permission SAF picker for custom mechanical shutter audio (.wav / .mp3)
    val customShutterAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importCustomShutterAudio(uri)
        }
    }

    // Android 10–15+ Scoped Storage MediaStore delete consent launcher
    val mediaDeleteConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.onSystemDeleteApproved()
        } else {
            viewModel.onSystemDeleteCancelled()
        }
    }

    LaunchedEffect(state.pendingDeleteConsent) {
        val pending = state.pendingDeleteConsent ?: return@LaunchedEffect
        runCatching {
            mediaDeleteConsentLauncher.launch(
                IntentSenderRequest.Builder(pending.intentSender).build()
            )
        }.onFailure {
            viewModel.onSystemDeleteCancelled()
        }
    }

    val onSelectMediaType: (MediaCaptureType) -> Unit = { type ->
        if (type == MediaCaptureType.VIDEO) {
            val audioOk = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            viewModel.onAudioPermissionResult(audioOk)
            if (!audioOk) {
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
        viewModel.setMediaCaptureType(type)
    }

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.onCameraPermissionResult(true, lifecycleOwner)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
        val audioOk = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.onAudioPermissionResult(audioOk)
    }

    DisposableEffect(lifecycleOwner) {
        viewModel.attachCameraLifecycle(lifecycleOwner)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.setCameraLifecycleResumed(true)
                Lifecycle.Event.ON_PAUSE -> viewModel.setCameraLifecycleResumed(false)
                Lifecycle.Event.ON_STOP -> {
                    viewModel.setCameraLifecycleResumed(false)
                    viewModel.stopRecordingIfActive()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            viewModel.setCameraLifecycleResumed(false)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060609))
    ) {
        // Front-camera subtle fill light border ring
        if (state.settings.fillLightEnabled && state.isFrontCamera) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(16.dp, Color(0xFFFFF6E8))
            )
        }

        // 1. STUDIO PRO 3-BAY LANDSCAPE CAMERA WORKSPACE
        UnifiedCameraWorkspace(
            state = state,
            glEngine = viewModel.glEngine,
            onSelectBody = viewModel::setCameraMode,
            onCycleFlash = viewModel::cycleFlashMode,
            onCycleGrid = viewModel::cycleGridMode,
            onCycleTimer = viewModel::cycleTimerMode,
            onOpenSettings = { viewModel.setSettingsDialogVisible(true) },
            onStepPreset = viewModel::stepPreset,
            onIntensityChange = viewModel::setIntensity,
            onOpenLutTab = viewModel::openOrToggleLutSheetTab,
            onCloseLutSheet = viewModel::closeLutDrawer,
            onEvChange = { ev -> viewModel.setEvOffset(ev, triggerHaptic = false) },
            onSelectMediaType = onSelectMediaType,
            onCycleVideoQuality = viewModel::cycleVideoQuality,
            onSelectLens = viewModel::selectLens,
            onTapFocus = viewModel::tapToFocusInView,
            onClearFocusRing = viewModel::clearFocusRing,
            onOriginalHoldChange = viewModel::setOriginalCompare,
            onOpenReloadRoll = { viewModel.setReloadRollDialogVisible(true) },
            onOpenGallery = viewModel::openRecentMediaFullscreen,
            onSwitchCamera = viewModel::switchCameraLens,
            onShutter = viewModel::onPrimaryShutterAction
        )

        // 2. SAFE-AREA FLOATING TOASTS, QUEUE BADGE, PERMISSION PILL & BOTTOM FILMSTRIP LUT SHEET
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
        ) {
            // Non-blocking compact Save / Status Toast Pill (below top exposure pill inside viewfinder)
            AnimatedVisibility(
                visible = state.statusBannerMessage != null && !state.isRecordingVideo,
                enter = fadeIn(tween(160)),
                exit = fadeOut(tween(180)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 48.dp, start = 156.dp, end = 170.dp)
            ) {
                state.statusBannerMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = OledMonoStyle.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier
                            .testTag("compact_save_toast_pill")
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xD40D0E14))
                            .border(0.9.dp, NikonZColors.YellowPrimary.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            // Compact Processing Queue Pill (offset clear of right bay)
            AnimatedVisibility(
                visible = state.pendingCaptureCount > 0,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 172.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xC80D0E14))
                        .border(0.8.dp, FilmColors.OledAmber.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                        .testTag("capture_queue_badge"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        color = FilmColors.OledAmber,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(11.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${strings.processingQueueLabel} (${state.pendingCaptureCount})",
                        style = OledMonoStyle.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                        color = FilmColors.OledAmber
                    )
                }
            }

            // Camera Permission Prompt Pill when user declined permission
            if (!state.hasCameraPermission) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 62.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("grant_camera_permission_pill")
                        .clip(RoundedCornerShape(20.dp))
                        .background(FilmColors.Crimson.copy(alpha = 0.92f))
                        .clickable { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.CameraAlt,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.grantCameraPermission,
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = Color.White
                    )
                }
            }

            // Wide Translucent Bottom Filmstrip LUT & Color Adjust Sheet
            // Sits cleanly clear of the right shutter column so live capture stays instant!
            if (state.isLutDrawerOpen) {
                BackHandler(onBack = viewModel::closeLutDrawer)
            }
            AnimatedVisibility(
                visible = state.isLutDrawerOpen,
                enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(180)) { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    // Clear of left Tools+Aspect capsules (~110dp) and right Shutter stack (~118dp)
                    .padding(start = 112.dp, end = 118.dp, bottom = 10.dp)
            ) {
                FilmstripLutSheet(
                    activeTab = state.activeLutSheetTab,
                    activePresetId = state.activePreset.id,
                    selectedCategory = state.selectedCategory,
                    presets = state.filteredPresets,
                    intensity = state.settings.intensity,
                    wbKelvinEnabled = state.settings.wbKelvinEnabled,
                    wbKelvin = state.settings.wbKelvin,
                    toneTemp = state.settings.toneTemp,
                    toneTint = state.settings.toneTint,
                    quickContrast = state.settings.quickContrast,
                    quickHighlights = state.settings.quickHighlights,
                    quickShadows = state.settings.quickShadows,
                    quickSaturation = state.settings.quickSaturation,
                    evOffset = state.settings.evOffset,
                    hardwareEvRange = state.hardwareEvRange,
                    batchImportProgress = state.batchImportProgress,
                    onSelectTab = viewModel::setLutSheetTab,
                    onSelectCategory = viewModel::setCategory,
                    onSelectPreset = { id -> viewModel.selectPreset(id, showToastCard = false) },
                    onIntensityChange = viewModel::setIntensity,
                    onKelvinChange = viewModel::setWbKelvin,
                    onKelvinAuto = viewModel::setWbKelvinAuto,
                    onTonePadChange = viewModel::setTonePad,
                    onTonePadReset = viewModel::resetTonePad,
                    onContrastChange = viewModel::setQuickContrast,
                    onHighlightsChange = viewModel::setQuickHighlights,
                    onShadowsChange = viewModel::setQuickShadows,
                    onSaturationChange = viewModel::setQuickSaturation,
                    onEvChange = { ev -> viewModel.setEvOffset(ev, triggerHaptic = false) },
                    onResetAllAdjustments = viewModel::resetAllColorAdjustments,
                    onManageColorsClick = { viewModel.setManageColorsDialogVisible(true) },
                    onBatchImportClick = { batchCubeLutLauncher.launch(arrayOf("*/*")) },
                    onClose = viewModel::closeLutDrawer
                )
            }
        }

        // Virtual Camera Power Button Standby Overlay (only when explicitly enabled in Settings)
        val supportsPowerStandby = state.settings.activeCameraMode == CameraMode.X100VI ||
            state.settings.activeCameraMode == CameraMode.MEDIUM_FORMAT
        if (state.settings.virtualPowerButtonEnabled && supportsPowerStandby && !state.isCameraPoweredOn) {
            VirtualCameraPowerStandbyOverlay(
                isBooting = state.isCameraBooting,
                bodyLabel = state.settings.activeCameraMode.badge,
                hintText = strings.powerStandbyHint,
                onPowerButtonClick = viewModel::wakeCameraWithPowerButton
            )
        }

        // Full-Screen Media Viewer (default on thumbnail tap) OR Grid & Diptych Overlay
        when (state.galleryViewMode) {
            GalleryViewMode.FULLSCREEN -> {
                FullScreenMediaViewer(
                    photos = state.recentPhotos,
                    initialIndex = state.galleryInitialIndex,
                    onClose = viewModel::closeGallery,
                    onOpenGrid = viewModel::openGalleryGrid,
                    onRequestDelete = viewModel::requestDeleteMedia
                )
            }
            GalleryViewMode.GRID -> {
                GalleryAndDiptychSheet(
                    photos = state.recentPhotos,
                    onOpenPhotoFullscreen = viewModel::openFullscreenAtIndex,
                    onStitchDiptych = viewModel::stitchAndSaveDiptych,
                    onDismiss = viewModel::closeGallery
                )
            }
            GalleryViewMode.CLOSED -> Unit
        }

        // Studio Settings Modal (Language, Changelog, Watermark, Quality, Manage Colors)
        if (state.showSettingsDialog) {
            SettingsModalOverlay(
                state = state,
                onSetJpegQuality = viewModel::setJpegQuality,
                onSelectVideoStabilizationMode = viewModel::setVideoStabilizationMode,
                onSelectVideoQuality = viewModel::setVideoQuality,
                onSelectShutterSoundMode = viewModel::setShutterSoundMode,
                onImportCustomShutterAudio = {
                    customShutterAudioLauncher.launch(
                        arrayOf("audio/wav", "audio/x-wav", "audio/mpeg", "audio/*")
                    )
                },
                onToggleQuartzDate = viewModel::toggleQuartzDate,
                onToggleVirtualPower = viewModel::setVirtualPowerButtonEnabled,
                onSelectDefaultLaunchMode = viewModel::setDefaultLaunchMode,
                onSelectWatermarkStyle = viewModel::setWatermarkStyle,
                onCustomDeviceNameChange = viewModel::setCustomDeviceName,
                onOpenChangelog = {
                    viewModel.setSettingsDialogVisible(false)
                    viewModel.setChangelogDialogVisible(true)
                },
                onOpenWidgetsGuide = {
                    viewModel.setSettingsDialogVisible(false)
                    viewModel.setWidgetsDialogVisible(true)
                },
                onOpenManageColors = {
                    viewModel.setSettingsDialogVisible(false)
                    viewModel.setManageColorsDialogVisible(true)
                },
                onDeleteCustomLut = viewModel::deleteCustomLut,
                onSelectLanguage = viewModel::selectLanguage,
                onDismiss = { viewModel.setSettingsDialogVisible(false) }
            )
        }

        // Manage Default Film Colors & Create Custom Color Recipe Dialog
        if (state.showManageColorsDialog) {
            ManageFilmColorsDialog(
                hiddenDefaultIds = state.settings.hiddenDefaultPresetIds,
                customPresets = state.customPresets,
                onHideDefault = viewModel::deleteOrHidePreset,
                onRestoreDefault = viewModel::restoreDefaultPreset,
                onRestoreAllDefaults = viewModel::restoreAllDefaultPresets,
                onDeleteCustom = viewModel::deleteOrHidePreset,
                onCreateCustomRecipe = viewModel::createCustomFilmRecipe,
                onImportLutFiles = {
                    viewModel.setManageColorsDialogVisible(false)
                    batchCubeLutLauncher.launch(arrayOf("*/*"))
                },
                onDismiss = { viewModel.setManageColorsDialogVisible(false) }
            )
        }

        // Changelog Dialog (accessible via Settings)
        if (state.showChangelogDialog) {
            ChangelogDialog(
                onDismiss = { viewModel.setChangelogDialogVisible(false) }
            )
        }

        // Home Screen Widgets Guide & Pinning Dialog
        if (state.showWidgetsDialog) {
            WidgetsGuideDialog(
                onPinRequested = { msg -> viewModel.notifyBanner(msg) },
                onDismiss = { viewModel.setWidgetsDialogVisible(false) }
            )
        }

        // Half-Frame Roll Reload Dialog (36 or 72 shots)
        if (state.showReloadRollDialog) {
            ReloadFilmRollDialog(
                onSelectCapacity = viewModel::reloadFilmRoll,
                onDismiss = { viewModel.setReloadRollDialogVisible(false) }
            )
        }
    }
}
