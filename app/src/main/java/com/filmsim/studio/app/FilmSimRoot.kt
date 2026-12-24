package com.filmsim.studio.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.filmsim.studio.app.i18n.AppLanguage
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.i18n.LocalizationManager
import com.filmsim.studio.app.ui.camera.CameraStudioScreen
import com.filmsim.studio.app.ui.camera.FilmSimViewModel
import com.filmsim.studio.app.ui.components.NikonZLandscapeLaunchSplash
import com.filmsim.studio.app.ui.theme.FilmSimTheme

data class WidgetLaunchRequest(
    val timestampMs: Long,
    val cameraModeName: String?,
    val captureModeName: String?,
    val directToCamera: Boolean
)

@Composable
fun FilmSimRoot(
    widgetLaunchRequest: WidgetLaunchRequest? = null,
    onWidgetRequestConsumed: () -> Unit = {},
    viewModel: FilmSimViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val currentLanguage = AppLanguage.fromCode(state.settings.languageCode)
    val strings = LocalizationManager.getStrings(currentLanguage.code)

    // Route direct Home Screen Widget triggers straight to the chosen camera body / capture mode
    LaunchedEffect(widgetLaunchRequest?.timestampMs) {
        if (widgetLaunchRequest != null) {
            if (widgetLaunchRequest.directToCamera) {
                viewModel.finishLaunchZIntro()
            }
            viewModel.applyWidgetLaunchIntent(
                modeName = widgetLaunchRequest.cameraModeName,
                captureModeName = widgetLaunchRequest.captureModeName,
                directToCamera = widgetLaunchRequest.directToCamera
            )
            onWidgetRequestConsumed()
        }
    }

    FilmSimTheme(isRtl = currentLanguage.isRtl) {
        CompositionLocalProvider(LocalAppStrings provides strings) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Mount live camera workspace immediately from frame 0 so CameraX & EGL14 warm up
                // in parallel while the 1.0s landscape Nikon Z intro plays on top!
                CameraStudioScreen(
                    state = state,
                    viewModel = viewModel
                )

                // Cold-launch 60 FPS landscape Nikon Z intro (~1.0s, tap anywhere to skip)
                if (state.showLaunchZIntro) {
                    NikonZLandscapeLaunchSplash(
                        onFinished = viewModel::finishLaunchZIntro
                    )
                }
            }
        }
    }
}
