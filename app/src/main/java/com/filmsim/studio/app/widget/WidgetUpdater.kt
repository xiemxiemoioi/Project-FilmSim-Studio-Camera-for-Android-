package com.filmsim.studio.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.example.MainActivity
import com.filmsim.studio.app.data.CameraMode
import com.filmsim.studio.app.data.CaptureMode

object WidgetUpdater {
    const val EXTRA_LAUNCH_MODE = "com.filmsim.studio.extra.LAUNCH_MODE"
    const val EXTRA_CAPTURE_MODE = "com.filmsim.studio.extra.CAPTURE_MODE"
    const val EXTRA_DIRECT_CAMERA = "com.filmsim.studio.extra.DIRECT_CAMERA"

    fun createLaunchPendingIntent(
        context: Context,
        requestCode: Int,
        cameraMode: CameraMode? = null,
        captureMode: CaptureMode? = null
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_DIRECT_CAMERA, true)
            cameraMode?.let { putExtra(EXTRA_LAUNCH_MODE, it.name) }
            captureMode?.let { putExtra(EXTRA_CAPTURE_MODE, it.name) }
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun refreshAllWidgets(context: Context) {
        val manager = AppWidgetManager.getInstance(context)

        val quickLaunchIds = manager.getAppWidgetIds(ComponentName(context, QuickLaunchWidget::class.java))
        if (quickLaunchIds.isNotEmpty()) {
            QuickLaunchWidget.updateAll(context, manager, quickLaunchIds)
        }

        val filmStripIds = manager.getAppWidgetIds(ComponentName(context, FilmStripWidget::class.java))
        if (filmStripIds.isNotEmpty()) {
            FilmStripWidget.updateAll(context, manager, filmStripIds)
        }

        val shutterIds = manager.getAppWidgetIds(ComponentName(context, QuickShutterWidget::class.java))
        if (shutterIds.isNotEmpty()) {
            QuickShutterWidget.updateAll(context, manager, shutterIds)
        }
    }
}
