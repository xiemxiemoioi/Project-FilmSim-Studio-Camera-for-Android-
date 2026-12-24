package com.filmsim.studio.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.filmsim.studio.app.gl.CubeLutData
import com.filmsim.studio.app.gl.UniversalLutParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class BatchLutImportResult(
    val imported: List<FilmPreset>,
    val failedCount: Int
)

class LutRepository(private val context: Context) {

    private val lutsDir: File by lazy { File(context.filesDir, "luts") }
    private val metadataFile: File by lazy { File(lutsDir, "custom_luts.json") }
    private val lutCache = ConcurrentHashMap<String, CubeLutData>()

    private fun ensureLutsDir(): File {
        val dir = lutsDir
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private val _customPresets = MutableStateFlow<List<FilmPreset>>(emptyList())
    val customPresets: StateFlow<List<FilmPreset>> = _customPresets.asStateFlow()

    suspend fun loadSavedLuts(): List<FilmPreset> = withContext(Dispatchers.IO) {
        ensureLutsDir()
        if (!metadataFile.exists()) {
            _customPresets.value = emptyList()
            return@withContext emptyList()
        }
        val list = mutableListOf<FilmPreset>()
        runCatching {
            val array = JSONArray(metadataFile.readText())
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val isRecipe = obj.optBoolean("isCustomRecipe", false)
                val path = obj.optString("cubeFilePath", "")
                if (isRecipe) {
                    val catName = obj.optString("category", LutCategory.MINE.name)
                    val category = runCatching { LutCategory.valueOf(catName) }.getOrDefault(LutCategory.MINE)
                    val paramsObj = obj.optJSONObject("shaderParams")
                    list.add(
                        FilmPreset(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            shortLabel = obj.optString("shortLabel", "USR"),
                            category = category,
                            taglineKey = "custom_recipe",
                            accentHex = obj.optLong("accentHex", 0xFFFFD400),
                            shaderParams = decodeShaderParams(paramsObj),
                            cubeFilePath = null,
                            lutFormatLabel = "CUSTOM FILM",
                            isCoreNine = false,
                            isCustomRecipe = true
                        )
                    )
                } else if (path.isNotEmpty() && File(path).exists()) {
                    val savedFormat = obj.optString("lutFormatLabel", "").ifBlank {
                        inferFormatBadgeFromPath(path)
                    }
                    list.add(
                        FilmPreset(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            shortLabel = obj.optString("shortLabel", "LUT"),
                            category = LutCategory.MINE,
                            taglineKey = "custom_lut",
                            accentHex = obj.optLong("accentHex", 0xFFE61938),
                            shaderParams = FilmShaderParams(
                                contrast = 1.0f,
                                saturation = 1.0f,
                                grain = 0.02f,
                                vignette = 0.04f
                            ),
                            cubeFilePath = path,
                            lutFormatLabel = savedFormat,
                            isCoreNine = false,
                            isCustomRecipe = false
                        )
                    )
                }
            }
        }
        _customPresets.value = list
        list
    }

    suspend fun createCustomRecipe(
        name: String,
        shortLabel: String,
        category: LutCategory,
        accentHex: Long,
        shaderParams: FilmShaderParams
    ): FilmPreset = withContext(Dispatchers.IO) {
        val cleanName = name.trim().take(26).ifBlank { "My Film" }
        val cleanShort = shortLabel.trim().filter { it.isLetterOrDigit() }.take(4).uppercase()
            .ifBlank { cleanName.filter { it.isLetterOrDigit() }.take(3).uppercase().ifBlank { "USR" } }
        val uuid = UUID.randomUUID().toString()
        val preset = FilmPreset(
            id = "recipe_$uuid",
            name = cleanName,
            shortLabel = cleanShort,
            category = category,
            taglineKey = "custom_recipe",
            accentHex = accentHex,
            shaderParams = shaderParams,
            cubeFilePath = null,
            lutFormatLabel = "CUSTOM FILM",
            isCoreNine = false,
            isCustomRecipe = true
        )
        val updated = _customPresets.value + preset
        persistMetadata(updated)
        _customPresets.value = updated
        preset
    }

    suspend fun importCubeLut(uri: Uri): Result<FilmPreset> = withContext(Dispatchers.IO) {
        val batch = importMultipleCubeLuts(listOf(uri)) { _, _ -> }
        val first = batch.imported.firstOrNull()
        if (first != null) Result.success(first)
        else Result.failure(IllegalArgumentException("Invalid LUT file"))
    }

    suspend fun importMultipleCubeLuts(
        uris: List<Uri>,
        onProgress: (completed: Int, total: Int) -> Unit
    ): BatchLutImportResult = withContext(Dispatchers.IO) {
        val total = uris.size
        if (total == 0) return@withContext BatchLutImportResult(emptyList(), 0)

        val doneCounter = AtomicInteger(0)
        val results = coroutineScope {
            uris.map { uri ->
                async(Dispatchers.IO) {
                    val outcome = parseAndCopySingleCube(uri)
                    val done = doneCounter.incrementAndGet()
                    onProgress(done, total)
                    outcome
                }
            }.awaitAll()
        }

        val succeeded = results.mapNotNull { it.getOrNull() }
        val failed = results.size - succeeded.size

        if (succeeded.isNotEmpty()) {
            val updated = _customPresets.value + succeeded
            persistMetadata(updated)
            _customPresets.value = updated
        }
        BatchLutImportResult(imported = succeeded, failedCount = failed)
    }

    private fun parseAndCopySingleCube(uri: Uri): Result<FilmPreset> = runCatching {
        val displayName = resolveDisplayName(uri) ?: "Custom.cube"
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Unable to read selected file")

        val parsedBundle = UniversalLutParser.parseBytes(rawBytes, displayName).getOrThrow()
        val parsed = parsedBundle.lutData
        val formatBadge = parsedBundle.format.badge

        val ext = displayName.substringAfterLast('.', "").lowercase()
        val safeExt = when {
            ext.isNotEmpty() && ext.length <= 6 && ext.all { it.isLetterOrDigit() } -> ext
            parsedBundle.format == com.filmsim.studio.app.gl.LutFileFormat.NIKON_NP3 -> "np3"
            parsedBundle.format == com.filmsim.studio.app.gl.LutFileFormat.HALD_IMAGE -> "png"
            else -> "cube"
        }

        val uuid = UUID.randomUUID().toString()
        val destFile = File(ensureLutsDir(), "$uuid.$safeExt")
        destFile.writeBytes(rawBytes)

        val presetName = parsed.title.take(28).ifBlank { "Custom LUT" }
        val shortCode = presetName.filter { it.isLetterOrDigit() }.take(3).uppercase().ifEmpty { "LUT" }
        val accentHex = when (parsedBundle.format) {
            com.filmsim.studio.app.gl.LutFileFormat.NIKON_NP3 -> 0xFFFFE600
            com.filmsim.studio.app.gl.LutFileFormat.LIGHTROOM_XMP -> 0xFF38A1F3
            com.filmsim.studio.app.gl.LutFileFormat.HALD_IMAGE -> 0xFF34D399
            com.filmsim.studio.app.gl.LutFileFormat.ADOBE_LOOK -> 0xFFA855F7
            com.filmsim.studio.app.gl.LutFileFormat.PANASONIC_VLT -> 0xFFFB923C
            else -> 0xFFE61938
        }
        val preset = FilmPreset(
            id = "custom_$uuid",
            name = presetName,
            shortLabel = shortCode,
            category = LutCategory.MINE,
            taglineKey = "custom_lut",
            accentHex = accentHex,
            shaderParams = FilmShaderParams(
                contrast = 1.0f,
                saturation = 1.0f,
                grain = 0.02f,
                vignette = 0.04f
            ),
            cubeFilePath = destFile.absolutePath,
            lutFormatLabel = formatBadge,
            isCoreNine = false,
            isCustomRecipe = false
        )
        lutCache[destFile.absolutePath] = parsed
        preset
    }

    suspend fun deleteCustomLut(presetId: String) = withContext(Dispatchers.IO) {
        val current = _customPresets.value
        val target = current.firstOrNull { it.id == presetId } ?: return@withContext
        target.cubeFilePath?.let { path ->
            lutCache.remove(path)
            runCatching { File(path).delete() }
        }
        val updated = current.filterNot { it.id == presetId }
        persistMetadata(updated)
        _customPresets.value = updated
    }

    /**
     * Zero-I/O RAM lookup safe to call from the Main Thread.
     */
    fun getCachedLutFast(cubeFilePath: String?): CubeLutData? {
        if (cubeFilePath.isNullOrBlank()) return null
        return lutCache[cubeFilePath]
    }

    /**
     * Non-blocking LUT file read (Dispatchers.IO) + heavy 3D LUT parsing (Dispatchers.Default).
     * Never blocks the Main Thread.
     */
    suspend fun getParsedLutAsync(cubeFilePath: String?): CubeLutData? {
        if (cubeFilePath.isNullOrBlank()) return null
        lutCache[cubeFilePath]?.let { return it }
        val fileBytes = withContext(Dispatchers.IO) {
            val file = File(cubeFilePath)
            if (!file.exists()) null else runCatching { file.readBytes() to file.name }.getOrNull()
        } ?: return null
        val parsed = withContext(Dispatchers.Default) {
            UniversalLutParser.parseBytes(fileBytes.first, fileBytes.second).getOrNull()?.lutData
        } ?: return null
        lutCache[cubeFilePath] = parsed
        return parsed
    }

    /**
     * Silently warms the in-memory cache for all remaining custom .cube/.np3 LUTs in background
     * after the launch intro completes so switching colors in the LUT drawer is instantaneous.
     */
    suspend fun preloadRemainingLuts(excludePath: String?) = withContext(Dispatchers.IO) {
        val snapshot = _customPresets.value
        for (preset in snapshot) {
            val path = preset.cubeFilePath
            if (path.isNullOrBlank() || path == excludePath || lutCache.containsKey(path)) continue
            yield()
            getParsedLutAsync(path)
        }
    }

    fun getParsedLut(cubeFilePath: String?): CubeLutData? {
        if (cubeFilePath.isNullOrBlank()) return null
        lutCache[cubeFilePath]?.let { return it }
        val file = File(cubeFilePath)
        if (!file.exists()) return null
        val parsed = UniversalLutParser.parseFile(file).getOrNull()?.lutData ?: return null
        lutCache[cubeFilePath] = parsed
        return parsed
    }

    private fun inferFormatBadgeFromPath(path: String): String {
        return when (path.substringAfterLast('.', "").lowercase()) {
            "np3", "ncp", "ncc" -> "NIKON NP3"
            "3dl" -> "3D .3DL"
            "look" -> "ADOBE .LOOK"
            "csp" -> "CINE .CSP"
            "vlt" -> "LUMIX .VLT"
            "xmp" -> "LR .XMP"
            "png", "jpg", "jpeg", "webp", "bmp" -> "HALD PNG"
            "lut", "mga" -> "LUT"
            else -> "3D .CUBE"
        }
    }

    private fun encodeShaderParams(p: FilmShaderParams): JSONObject = JSONObject()
        .put("contrast", p.contrast.toDouble())
        .put("saturation", p.saturation.toDouble())
        .put("shadowLift", p.shadowLift.toDouble())
        .put("highlightRolloff", p.highlightRolloff.toDouble())
        .put("colorChrome", p.colorChrome.toDouble())
        .put("grain", p.grain.toDouble())
        .put("halation", p.halation.toDouble())
        .put("vignette", p.vignette.toDouble())
        .put("monochrome", p.monochrome.toDouble())
        .put("sepiaAmount", p.sepiaAmount.toDouble())
        .put("shadowTintR", p.shadowTintR.toDouble())
        .put("shadowTintG", p.shadowTintG.toDouble())
        .put("shadowTintB", p.shadowTintB.toDouble())
        .put("shadowTintMix", p.shadowTintMix.toDouble())
        .put("highlightTintR", p.highlightTintR.toDouble())
        .put("highlightTintG", p.highlightTintG.toDouble())
        .put("highlightTintB", p.highlightTintB.toDouble())
        .put("highlightTintMix", p.highlightTintMix.toDouble())
        .put("matrixR", p.matrixR.toDouble())
        .put("matrixG", p.matrixG.toDouble())
        .put("matrixB", p.matrixB.toDouble())

    private fun decodeShaderParams(obj: JSONObject?): FilmShaderParams {
        if (obj == null) return FilmShaderParams()
        return FilmShaderParams(
            contrast = obj.optDouble("contrast", 1.0).toFloat(),
            saturation = obj.optDouble("saturation", 1.0).toFloat(),
            shadowLift = obj.optDouble("shadowLift", 0.0).toFloat(),
            highlightRolloff = obj.optDouble("highlightRolloff", 0.12).toFloat(),
            colorChrome = obj.optDouble("colorChrome", 0.0).toFloat(),
            grain = obj.optDouble("grain", 0.03).toFloat(),
            halation = obj.optDouble("halation", 0.0).toFloat(),
            vignette = obj.optDouble("vignette", 0.06).toFloat(),
            monochrome = obj.optDouble("monochrome", 0.0).toFloat(),
            sepiaAmount = obj.optDouble("sepiaAmount", 0.0).toFloat(),
            shadowTintR = obj.optDouble("shadowTintR", 0.0).toFloat(),
            shadowTintG = obj.optDouble("shadowTintG", 0.0).toFloat(),
            shadowTintB = obj.optDouble("shadowTintB", 0.0).toFloat(),
            shadowTintMix = obj.optDouble("shadowTintMix", 0.0).toFloat(),
            highlightTintR = obj.optDouble("highlightTintR", 1.0).toFloat(),
            highlightTintG = obj.optDouble("highlightTintG", 1.0).toFloat(),
            highlightTintB = obj.optDouble("highlightTintB", 1.0).toFloat(),
            highlightTintMix = obj.optDouble("highlightTintMix", 0.0).toFloat(),
            matrixR = obj.optDouble("matrixR", 1.0).toFloat(),
            matrixG = obj.optDouble("matrixG", 1.0).toFloat(),
            matrixB = obj.optDouble("matrixB", 1.0).toFloat()
        )
    }

    private fun persistMetadata(presets: List<FilmPreset>) {
        val arr = JSONArray()
        presets.forEach { preset ->
            val obj = JSONObject()
                .put("id", preset.id)
                .put("name", preset.name)
                .put("shortLabel", preset.shortLabel)
                .put("category", preset.category.name)
                .put("accentHex", preset.accentHex)
                .put("cubeFilePath", preset.cubeFilePath ?: "")
                .put("lutFormatLabel", preset.lutFormatLabel ?: "3D .CUBE")
                .put("isCustomRecipe", preset.isCustomRecipe)
            if (preset.isCustomRecipe) {
                obj.put("shaderParams", encodeShaderParams(preset.shaderParams))
            }
            arr.put(obj)
        }
        ensureLutsDir()
        metadataFile.writeText(arr.toString(2))
    }

    private fun resolveDisplayName(uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx)
                }
            }
        return uri.lastPathSegment
    }
}
