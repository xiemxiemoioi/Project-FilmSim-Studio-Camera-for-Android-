package com.filmsim.studio.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.example.R
import com.filmsim.studio.app.data.CameraMode
import com.filmsim.studio.app.data.CaptureMode

/**
 * 4x1 Native Android Home Screen Widget:
 * 4 direct launch triggers -> XPAN (65:24), X100VI (3:2), X HALF (2:3), FAST Burst.
 */
class QuickLaunchWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        updateAll(context, appWidgetManager, appWidgetIds)
    }

    companion object {
        fun updateAll(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            appWidgetIds.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.widget_quick_launch)

                views.setOnClickPendingIntent(
                    R.id.widget_btn_xpan,
                    WidgetUpdater.createLaunchPendingIntent(
                        context = context,
                        requestCode = 4101,
                        cameraMode = CameraMode.XPAN
                    )
                )
                views.setOnClickPendingIntent(
                    R.id.widget_btn_x100vi,
                    WidgetUpdater.createLaunchPendingIntent(
                        context = context,
                        requestCode = 4102,
                        cameraMode = CameraMode.X100VI
                    )
                )
                views.setOnClickPendingIntent(
                    R.id.widget_btn_xhalf,
                    WidgetUpdater.createLaunchPendingIntent(
                        context = context,
                        requestCode = 4103,
                        cameraMode = CameraMode.X_HALF
                    )
                )
                views.setOnClickPendingIntent(
                    R.id.widget_btn_fast,
                    WidgetUpdater.createLaunchPendingIntent(
                        context = context,
                        requestCode = 4104,
                        cameraMode = CameraMode.X100VI,
                        captureMode = CaptureMode.FAST
                    )
                )

                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }
    }
}
