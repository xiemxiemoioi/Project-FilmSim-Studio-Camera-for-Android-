package com.filmsim.studio.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.example.R

/**
 * 2x2 Native Android Home Screen Widget:
 * Large tactile classic crimson shutter button launching straight into ready-to-shoot Live View.
 */
class QuickShutterWidget : AppWidgetProvider() {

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
            val launchIntent = WidgetUpdater.createLaunchPendingIntent(
                context = context,
                requestCode = 4301
            )
            appWidgetIds.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.widget_quick_shutter)
                views.setOnClickPendingIntent(R.id.widget_shutter_root, launchIntent)
                views.setOnClickPendingIntent(R.id.widget_shutter_button, launchIntent)
                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }
    }
}
