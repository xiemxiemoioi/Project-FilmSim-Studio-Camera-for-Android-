package com.filmsim.studio.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.RemoteViews
import com.example.R
import com.filmsim.studio.app.data.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 4x2 Native Android Home Screen Widget:
 * Displays the most recently captured FilmSim photo (URI persisted in DataStore, auto-updated
 * after every capture via AppWidgetManager.updateAppWidget) plus a compact EXIF footer.
 */
class FilmStripWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                updateAllSync(context, appWidgetManager, appWidgetIds)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        fun updateAll(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                updateAllSync(context, appWidgetManager, appWidgetIds)
            }
        }

        private suspend fun updateAllSync(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            val settings = runCatching { AppPreferences(context).settingsFlow.first() }.getOrNull()
            val uriStr = settings?.lastCapturedUri.orEmpty()
            val filmName = settings?.lastCapturedFilmName?.ifBlank { "PROVIA" } ?: "PROVIA"
            val exifSummary = settings?.lastCapturedExif?.ifBlank {
                "24mm · f/1.8 · 1/250s · ISO 200"
            } ?: "24mm · f/1.8 · 1/250s · ISO 200"

            val decodedThumb = if (uriStr.isNotBlank()) {
                decodeBoundedThumbnail(context, Uri.parse(uriStr), maxDim = 560)
            } else {
                null
            }

            val launchIntent = WidgetUpdater.createLaunchPendingIntent(
                context = context,
                requestCode = 4201
            )

            appWidgetIds.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.widget_film_strip)
                views.setTextViewText(R.id.widget_film_name, filmName.uppercase())
                views.setTextViewText(R.id.widget_film_exif, exifSummary)
                if (decodedThumb != null) {
                    views.setImageViewBitmap(R.id.widget_film_photo, decodedThumb)
                } else {
                    views.setImageViewResource(
                        R.id.widget_film_photo,
                        R.drawable.img_sample_film_scene_1797883708106
                    )
                }
                views.setOnClickPendingIntent(R.id.widget_film_strip_root, launchIntent)
                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }

        private fun decodeBoundedThumbnail(context: Context, uri: Uri, maxDim: Int): Bitmap? {
            return runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                var sample = 1
                while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                }
            }.getOrNull()
        }
    }
}
