package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.filmsim.studio.app.FilmSimRoot
import com.filmsim.studio.app.WidgetLaunchRequest
import com.filmsim.studio.app.widget.WidgetUpdater

class MainActivity : ComponentActivity() {

    private var pendingWidgetLaunch by mutableStateOf<WidgetLaunchRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        applyImmersiveFullscreen()
        handleLaunchIntent(intent)
        setContent {
            FilmSimRoot(
                widgetLaunchRequest = pendingWidgetLaunch,
                onWidgetRequestConsumed = { pendingWidgetLaunch = null }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveFullscreen()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun applyImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun handleLaunchIntent(intent: Intent?) {
        if (intent == null) return
        val directCamera = intent.getBooleanExtra(WidgetUpdater.EXTRA_DIRECT_CAMERA, false)
        val modeName = intent.getStringExtra(WidgetUpdater.EXTRA_LAUNCH_MODE)
        val captureName = intent.getStringExtra(WidgetUpdater.EXTRA_CAPTURE_MODE)
        if (directCamera || modeName != null || captureName != null) {
            pendingWidgetLaunch = WidgetLaunchRequest(
                timestampMs = System.currentTimeMillis(),
                cameraModeName = modeName,
                captureModeName = captureName,
                directToCamera = directCamera
            )
        }
    }
}
