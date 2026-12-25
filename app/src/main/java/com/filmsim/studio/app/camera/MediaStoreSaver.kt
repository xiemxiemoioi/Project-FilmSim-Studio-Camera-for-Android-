package com.filmsim.studio.app.camera

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.filmsim.studio.app.data.CapturedPhoto
import com.filmsim.studio.app.data.TelemetryState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class MediaDeleteResult {
    data object Deleted : MediaDeleteResult()
    data class RequiresUserConsent(val intentSender: IntentSender) : MediaDeleteResult()
    data class Failed(val reason: String) : MediaDeleteResult()
}

/**
 * Pure-Kotlin deterministic gallery list operations (newest-first merge, safe post-delete index).
 */
object GalleryMediaListUtils {
    /**
     * Merges a freshly-loaded MediaStore list with in-memory recently captured items so an item
     * saved moments ago is NEVER lost during MediaStore indexing latency, deduplicating by URI
     * and sorting strictly newest-first.
     */
    fun mergeNewestFirst(
        inMemory: List<CapturedPhoto>,
        fromMediaStore: List<CapturedPhoto>,
        deletedUris: Set<String> = emptySet(),
        maxItems: Int = 80
    ): List<CapturedPhoto> {
        val byUri = LinkedHashMap<String, CapturedPhoto>()
        // Prefer MediaStore entries first (canonical duration/metadata), then keep brand-new in-memory captures
        // whose dateTakenMs is newer or not yet returned by MediaStore.
        for (item in fromMediaStore) {
            if (item.uriString !in deletedUris) {
                byUri[item.uriString] = item
            }
        }
        for (item in inMemory) {
            if (item.uriString !in deletedUris) {
                val existing = byUri[item.uriString]
                if (existing == null) {
                    byUri[item.uriString] = item
                } else if (item.dateTakenMs > existing.dateTakenMs) {
                    // Preserve exact millisecond timestamp for just-captured burst shots
                    byUri[item.uriString] = existing.copy(
                        dateTakenMs = item.dateTakenMs,
                        filmName = item.filmName.ifBlank { existing.filmName }
                    )
                }
            }
        }
        return byUri.values
            .sortedByDescending { it.dateTakenMs }
            .take(maxItems)
    }

    /**
     * Removes [deletedUri] from [current] and returns `(remainingList, nextIndexOrNull)`.
     * Returns `null` for nextIndex when the last item was removed so the viewer auto-closes cleanly.
     */
    fun removeAndComputeNextIndex(
        current: List<CapturedPhoto>,
        deletedUri: String,
        currentIndex: Int
    ): Pair<List<CapturedPhoto>, Int?> {
        val remaining = current.filterNot { it.uriString == deletedUri }
        if (remaining.isEmpty()) return remaining to null
        val safeNext = currentIndex.coerceIn(0, remaining.lastIndex)
        return remaining to safeNext
    }
}

class MediaStoreSaver(private val context: Context) {

    suspend fun saveBitmapToGallery(
        bitmap: Bitmap,
        presetName: String,
        jpegQuality: Int,
        telemetry: TelemetryState,
        isHalfFrame: Boolean,
        customPrefix: String = "FILMSIM"
    ): Result<CapturedPhoto> = withContext(Dispatchers.IO) {
        runCatching {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
            val tag = if (isHalfFrame) "HALF" else "FULL"
            val fileName = "${customPrefix}_${tag}_$timestamp.jpg"

            // Write to temporary file first so ExifInterface works cleanly across all API levels
            val tempFile = File(context.cacheDir, fileName)
            FileOutputStream(tempFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(80, 100), fos)
            }

            // Stamp EXIF metadata
            runCatching {
                val exif = ExifInterface(tempFile.absolutePath)
                val exifDate = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date())
                exif.setAttribute(ExifInterface.TAG_DATETIME, exifDate)
                exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, exifDate)
                exif.setAttribute(ExifInterface.TAG_SOFTWARE, "FilmSim Studio")
                exif.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, presetName)
                exif.setAttribute(ExifInterface.TAG_MAKE, "FilmSim Studio")
                exif.setAttribute(ExifInterface.TAG_MODEL, if (isHalfFrame) "X half" else "X100VI")
                exif.setAttribute(ExifInterface.TAG_F_NUMBER, String.format(Locale.US, "%.1f", telemetry.aperture))
                exif.setAttribute(
                    ExifInterface.TAG_EXPOSURE_TIME,
                    String.format(Locale.US, "%.6f", 1.0 / telemetry.shutterDenominator.coerceAtLeast(1))
                )
                exif.setAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, telemetry.iso.toString())
                exif.saveAttributes()
            }

            val uri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/FilmSimStudio")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val inserted = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("MediaStore insert returned null")

                resolver.openOutputStream(inserted)?.use { out ->
                    tempFile.inputStream().use { input -> input.copyTo(out) }
                } ?: error("Failed to open MediaStore output stream")

                val doneValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(inserted, doneValues, null, null)
                tempFile.delete()
                inserted
            } else {
                // Scoped fallback inside app-private gallery folder for API 26-28 (zero WRITE_EXTERNAL_STORAGE!)
                val localDir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "FilmSimStudio")
                    .apply { mkdirs() }
                val dest = File(localDir, fileName)
                tempFile.copyTo(dest, overwrite = true)
                tempFile.delete()
                Uri.fromFile(dest)
            }

            CapturedPhoto(
                uriString = uri.toString(),
                displayName = fileName,
                dateTakenMs = System.currentTimeMillis(),
                filmName = presetName,
                isHalfFrame = isHalfFrame
            )
        }
    }

    suspend fun saveVideoFileToGallery(
        tempVideoFile: File,
        presetName: String,
        durationMs: Long,
        isHalfFrame: Boolean
    ): Result<CapturedPhoto> = withContext(Dispatchers.IO) {
        runCatching {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val safePreset = presetName
                .replace(Regex("[^A-Za-z0-9]+"), "_")
                .trim('_')
                .take(16)
                .ifBlank { "FILM" }
            val fileName = "FILMSIM_VID_${safePreset}_$timestamp.mp4"

            val uri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/FilmSimStudio")
                    put(MediaStore.Video.Media.DURATION, durationMs)
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val inserted = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("MediaStore video insert returned null")

                resolver.openOutputStream(inserted)?.use { out ->
                    tempVideoFile.inputStream().use { input -> input.copyTo(out) }
                } ?: error("Failed to open MediaStore video output stream")

                val doneValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(inserted, doneValues, null, null)
                runCatching { tempVideoFile.delete() }
                inserted
            } else {
                val localDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "FilmSimStudio")
                    .apply { mkdirs() }
                val dest = File(localDir, fileName)
                tempVideoFile.copyTo(dest, overwrite = true)
                runCatching { tempVideoFile.delete() }
                Uri.fromFile(dest)
            }

            CapturedPhoto(
                uriString = uri.toString(),
                displayName = fileName,
                dateTakenMs = System.currentTimeMillis(),
                filmName = presetName,
                isHalfFrame = isHalfFrame,
                isVideo = true,
                durationMs = durationMs
            )
        }
    }

    suspend fun loadRecentStudioPhotos(): List<CapturedPhoto> = withContext(Dispatchers.IO) {
        val photos = mutableListOf<CapturedPhoto>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.DATE_TAKEN,
                MediaStore.Images.Media.RELATIVE_PATH
            )
            val selection = "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
            val selectionArgs = arrayOf("%FilmSimStudio%")
            val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC, ${MediaStore.Images.Media._ID} DESC"

            runCatching {
                context.contentResolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    sortOrder
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                    val takenCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                    var count = 0
                    while (cursor.moveToNext() && count < 60) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol) ?: "FILMSIM.jpg"
                        val dateSec = cursor.getLong(dateCol)
                        val dateTaken = if (takenCol >= 0) cursor.getLong(takenCol) else 0L
                        val effectiveMs = if (dateTaken > 0L) dateTaken else dateSec * 1000L + (id % 1000L)
                        val contentUri = ContentUris.withAppendedId(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                            id
                        )
                        val filmTag = readFilmDescription(contentUri) ?: "FILM SIM"
                        photos.add(
                            CapturedPhoto(
                                uriString = contentUri.toString(),
                                displayName = name,
                                dateTakenMs = effectiveMs,
                                filmName = filmTag,
                                isHalfFrame = name.contains("_HALF_", ignoreCase = true)
                            )
                        )
                        count++
                    }
                }
            }
            runCatching {
                val videoProj = arrayOf(
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.DATE_ADDED,
                    MediaStore.Video.Media.DATE_TAKEN,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.RELATIVE_PATH
                )
                val videoSel = "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
                val videoArgs = arrayOf("%FilmSimStudio%")
                val videoSort = "${MediaStore.Video.Media.DATE_ADDED} DESC, ${MediaStore.Video.Media._ID} DESC"
                context.contentResolver.query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    videoProj,
                    videoSel,
                    videoArgs,
                    videoSort
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                    val takenCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_TAKEN)
                    val durCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                    var count = 0
                    while (cursor.moveToNext() && count < 40) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol) ?: "FILMSIM_VID.mp4"
                        val dateSec = cursor.getLong(dateCol)
                        val dateTaken = if (takenCol >= 0) cursor.getLong(takenCol) else 0L
                        val effectiveMs = if (dateTaken > 0L) dateTaken else dateSec * 1000L + (id % 1000L)
                        val durMs = if (durCol >= 0) cursor.getLong(durCol) else 0L
                        val contentUri = ContentUris.withAppendedId(
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                            id
                        )
                        photos.add(
                            CapturedPhoto(
                                uriString = contentUri.toString(),
                                displayName = name,
                                dateTakenMs = effectiveMs,
                                filmName = extractPresetFromVideoName(name),
                                isHalfFrame = false,
                                isVideo = true,
                                durationMs = durMs
                            )
                        )
                        count++
                    }
                }
            }
        } else {
            val localDir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "FilmSimStudio")
            localDir.listFiles()
                ?.filter { it.extension.equals("jpg", ignoreCase = true) }
                ?.sortedByDescending { it.lastModified() }
                ?.take(60)
                ?.forEach { file ->
                    val uri = Uri.fromFile(file)
                    photos.add(
                        CapturedPhoto(
                            uriString = uri.toString(),
                            displayName = file.name,
                            dateTakenMs = file.lastModified(),
                            filmName = readFilmDescription(uri) ?: "FILM SIM",
                            isHalfFrame = file.name.contains("_HALF_", ignoreCase = true)
                        )
                    )
                }
            val moviesDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "FilmSimStudio")
            moviesDir.listFiles()
                ?.filter { it.extension.equals("mp4", ignoreCase = true) }
                ?.sortedByDescending { it.lastModified() }
                ?.take(40)
                ?.forEach { file ->
                    val uri = Uri.fromFile(file)
                    photos.add(
                        CapturedPhoto(
                            uriString = uri.toString(),
                            displayName = file.name,
                            dateTakenMs = file.lastModified(),
                            filmName = extractPresetFromVideoName(file.name),
                            isHalfFrame = false,
                            isVideo = true,
                            durationMs = 0L
                        )
                    )
                }
        }
        photos.sortedByDescending { it.dateTakenMs }.take(80)
    }

    private fun extractPresetFromVideoName(fileName: String): String {
        val base = fileName.substringBeforeLast('.')
        if (base.startsWith("FILMSIM_VID_", ignoreCase = true)) {
            val rest = base.removePrefix("FILMSIM_VID_")
            val parts = rest.split('_')
            if (parts.size > 2) {
                return parts.dropLast(2).joinToString(" ").ifBlank { "FILM VIDEO" }
            }
        }
        return "FILM VIDEO"
    }

    /**
     * Permanently deletes a photo or video from Android MediaStore (Scoped Storage Android 10–15+)
     * or app-private legacy storage (API 26–28):
     * - First tries direct `contentResolver.delete(uri, null, null)` (succeeds silently for items
     *   captured by the current app install).
     * - On `SecurityException` / `RecoverableSecurityException` (or silent `rows == 0` when the row
     *   still exists from a prior install), falls back to `MediaStore.createDeleteRequest` (API 30+)
     *   or `RecoverableSecurityException.userAction` (API 29) so Android prompts and deletes cleanly.
     */
    suspend fun deleteMediaItem(uriString: String): MediaDeleteResult = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull()
            ?: return@withContext MediaDeleteResult.Failed("Invalid URI")

        if (uri.scheme.equals("file", ignoreCase = true)) {
            val path = uri.path ?: return@withContext MediaDeleteResult.Failed("Missing file path")
            val file = File(path)
            return@withContext if (!file.exists() || file.delete()) {
                MediaDeleteResult.Deleted
            } else {
                MediaDeleteResult.Failed("Unable to delete local file")
            }
        }

        val resolver = context.contentResolver
        try {
            val rows = resolver.delete(uri, null, null)
            if (rows > 0) {
                return@withContext MediaDeleteResult.Deleted
            }
            // Some Android 11+ OEMs return 0 instead of throwing SecurityException for non-owned rows
            val stillExists = runCatching {
                resolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { c ->
                    c.moveToFirst()
                } ?: false
            }.getOrDefault(false)
            if (!stillExists) {
                return@withContext MediaDeleteResult.Deleted
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val pending = MediaStore.createDeleteRequest(resolver, listOf(uri))
                return@withContext MediaDeleteResult.RequiresUserConsent(pending.intentSender)
            }
            MediaDeleteResult.Failed("Unable to delete media item")
        } catch (sec: SecurityException) {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                    runCatching {
                        val pending = MediaStore.createDeleteRequest(resolver, listOf(uri))
                        MediaDeleteResult.RequiresUserConsent(pending.intentSender)
                    }.getOrElse { err ->
                        MediaDeleteResult.Failed(err.message ?: "Delete request failed")
                    }
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && sec is RecoverableSecurityException -> {
                    MediaDeleteResult.RequiresUserConsent(sec.userAction.actionIntent.intentSender)
                }
                else -> MediaDeleteResult.Failed(sec.message ?: "Permission denied")
            }
        } catch (t: Throwable) {
            MediaDeleteResult.Failed(t.message ?: "Delete failed")
        }
    }

    suspend fun createAndSaveDiptych(
        leftUriString: String,
        rightUriString: String,
        jpegQuality: Int,
        telemetry: TelemetryState
    ): Result<CapturedPhoto> = withContext(Dispatchers.IO) {
        runCatching {
            val leftBmp = decodeUriBounded(Uri.parse(leftUriString), 1600)
                ?: error("Unable to decode first image")
            val rightBmp = decodeUriBounded(Uri.parse(rightUriString), 1600)
                ?: error("Unable to decode second image")

            try {
                val frameH = 1800
                val frameW = 1200 // 2:3 vertical panel each
                val border = 42
                val divider = 28

                val outW = border * 2 + frameW * 2 + divider
                val outH = border * 2 + frameH

                val diptych = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(diptych)
                canvas.drawColor(Color.parseColor("#0D0C10"))

                drawCenterCropped(
                    canvas, leftBmp,
                    Rect(border, border, border + frameW, border + frameH)
                )
                drawCenterCropped(
                    canvas, rightBmp,
                    Rect(border + frameW + divider, border, border + frameW * 2 + divider, border + frameH)
                )

                val saved = saveBitmapToGallery(
                    bitmap = diptych,
                    presetName = "X HALF DIPTYCH",
                    jpegQuality = jpegQuality,
                    telemetry = telemetry,
                    isHalfFrame = false,
                    customPrefix = "DIPTYCH"
                ).getOrThrow()
                diptych.recycle()
                saved
            } finally {
                leftBmp.recycle()
                rightBmp.recycle()
            }
        }
    }

    suspend fun decodeUriForGrading(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        decodeUriBounded(uri, 2048)
    }

    private fun decodeUriBounded(uri: Uri, maxEdge: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sample = 1
            val largest = maxOf(bounds.outWidth, bounds.outHeight)
            while (largest / sample > maxEdge) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
        }.getOrNull()
    }

    private fun drawCenterCropped(canvas: Canvas, src: Bitmap, dst: Rect) {
        val dstAspect = dst.width().toFloat() / dst.height().toFloat()
        val srcAspect = src.width.toFloat() / src.height.toFloat()
        val srcRect = if (srcAspect > dstAspect) {
            val cropW = (src.height * dstAspect).toInt()
            val left = (src.width - cropW) / 2
            Rect(left, 0, left + cropW, src.height)
        } else {
            val cropH = (src.width / dstAspect).toInt()
            val top = (src.height - cropH) / 2
            Rect(0, top, src.width, top + cropH)
        }
        canvas.drawBitmap(src, srcRect, dst, null)
    }

    private fun readFilmDescription(uri: Uri): String? {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION)
            }
        }.getOrNull()
    }
}
