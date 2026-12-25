package com.filmsim.studio.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.filmSimDataStore: DataStore<Preferences> by preferencesDataStore(name = "filmsim_studio_prefs")

class AppPreferences(private val context: Context) {

    private object Keys {
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val ACTIVE_PRESET_ID = stringPreferencesKey("active_preset_id")
        val ACTIVE_CAMERA_MODE = stringPreferencesKey("active_camera_mode")
        val DEFAULT_LAUNCH_MODE = stringPreferencesKey("default_launch_mode")
        val CAPTURE_MODE = stringPreferencesKey("capture_mode")
        val INTENSITY = floatPreferencesKey("intensity")
        val TONE_TEMP = floatPreferencesKey("tone_temp")
        val TONE_TINT = floatPreferencesKey("tone_tint")
        val EV_OFFSET = floatPreferencesKey("ev_offset")
        val FLASH_MODE = stringPreferencesKey("flash_mode")
        val GRID_MODE = stringPreferencesKey("grid_mode")
        val WATERMARK_ENABLED = booleanPreferencesKey("watermark_enabled")
        val WATERMARK_STYLE = stringPreferencesKey("watermark_style")
        val CUSTOM_DEVICE_NAME = stringPreferencesKey("custom_device_name")
        val VIRTUAL_POWER_BUTTON = booleanPreferencesKey("virtual_power_button")
        val QUARTZ_DATE_ENABLED = booleanPreferencesKey("quartz_date_enabled")
        val SHUTTER_SOUND_ENABLED = booleanPreferencesKey("shutter_sound_enabled")
        val QUICK_CAPTURE_ENABLED = booleanPreferencesKey("quick_capture_enabled")
        val NIGHT_MODE_ENABLED = booleanPreferencesKey("night_mode_enabled")
        val FILL_LIGHT_ENABLED = booleanPreferencesKey("fill_light_enabled")
        val SHOW_OSD = booleanPreferencesKey("show_osd")
        val JPEG_QUALITY = intPreferencesKey("jpeg_quality")
        val ROLL_SHOT_COUNT = intPreferencesKey("roll_shot_count")
        val ROLL_CAPACITY = intPreferencesKey("roll_capacity")
        val LAST_CAPTURED_URI = stringPreferencesKey("last_captured_uri")
        val LAST_CAPTURED_FILM = stringPreferencesKey("last_captured_film")
        val LAST_CAPTURED_EXIF = stringPreferencesKey("last_captured_exif")
        val HIDDEN_DEFAULT_PRESET_IDS = stringSetPreferencesKey("hidden_default_preset_ids")
        val TIMER_MODE = stringPreferencesKey("timer_mode")
        val QUICK_CONTRAST = floatPreferencesKey("quick_contrast")
        val QUICK_HIGHLIGHTS = floatPreferencesKey("quick_highlights")
        val QUICK_SHADOWS = floatPreferencesKey("quick_shadows")
        val QUICK_SATURATION = floatPreferencesKey("quick_saturation")
        val WB_KELVIN_ENABLED = booleanPreferencesKey("wb_kelvin_enabled")
        val WB_KELVIN = intPreferencesKey("wb_kelvin")
        val SHUTTER_SOUND_MODE = stringPreferencesKey("shutter_sound_mode")
        val CUSTOM_SHUTTER_AUDIO_PATH = stringPreferencesKey("custom_shutter_audio_path")
        val CUSTOM_SHUTTER_AUDIO_NAME = stringPreferencesKey("custom_shutter_audio_name")
        val VIDEO_STABILIZATION_MODE = stringPreferencesKey("video_stabilization_mode")
        val VIDEO_QUALITY = stringPreferencesKey("video_quality")
    }

    val settingsFlow: Flow<AppSettings> = context.filmSimDataStore.data.map { prefs ->
        AppSettings(
            languageCode = prefs[Keys.LANGUAGE_CODE] ?: "vi",
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            activePresetId = prefs[Keys.ACTIVE_PRESET_ID] ?: "provia",
            activeCameraMode = prefs[Keys.ACTIVE_CAMERA_MODE]
                ?.let { runCatching { CameraMode.valueOf(it) }.getOrNull() }
                ?.takeIf { it.isShootingBody }
                ?: CameraMode.X100VI,
            defaultLaunchMode = prefs[Keys.DEFAULT_LAUNCH_MODE]
                ?.let { runCatching { CameraMode.valueOf(it) }.getOrNull() }
                ?.takeIf { it.isShootingBody }
                ?: CameraMode.X100VI,
            captureMode = prefs[Keys.CAPTURE_MODE]
                ?.let { runCatching { CaptureMode.valueOf(it) }.getOrNull() }
                ?: CaptureMode.STANDARD,
            intensity = prefs[Keys.INTENSITY] ?: 0.90f,
            toneTemp = prefs[Keys.TONE_TEMP] ?: 0.0f,
            toneTint = prefs[Keys.TONE_TINT] ?: 0.0f,
            evOffset = prefs[Keys.EV_OFFSET] ?: 0.0f,
            flashMode = prefs[Keys.FLASH_MODE]
                ?.let { runCatching { FlashMode.valueOf(it) }.getOrNull() }
                ?: FlashMode.AUTO,
            gridMode = prefs[Keys.GRID_MODE]
                ?.let { runCatching { GridMode.valueOf(it) }.getOrNull() }
                ?: GridMode.THIRDS,
            watermarkEnabled = prefs[Keys.WATERMARK_ENABLED] ?: false,
            watermarkStyle = prefs[Keys.WATERMARK_STYLE]
                ?.let { runCatching { WatermarkStyle.valueOf(it) }.getOrNull() }
                ?: WatermarkStyle.LUNA,
            customDeviceName = prefs[Keys.CUSTOM_DEVICE_NAME] ?: "",
            virtualPowerButtonEnabled = prefs[Keys.VIRTUAL_POWER_BUTTON] ?: false,
            quartzDateEnabled = prefs[Keys.QUARTZ_DATE_ENABLED] ?: true,
            shutterSoundEnabled = prefs[Keys.SHUTTER_SOUND_ENABLED] ?: true,
            quickCaptureEnabled = prefs[Keys.QUICK_CAPTURE_ENABLED] ?: false,
            nightModeEnabled = prefs[Keys.NIGHT_MODE_ENABLED] ?: false,
            fillLightEnabled = prefs[Keys.FILL_LIGHT_ENABLED] ?: false,
            showOsd = prefs[Keys.SHOW_OSD] ?: true,
            jpegQuality = prefs[Keys.JPEG_QUALITY] ?: 94,
            rollShotCount = prefs[Keys.ROLL_SHOT_COUNT] ?: 1,
            rollCapacity = prefs[Keys.ROLL_CAPACITY] ?: 72,
            lastCapturedUri = prefs[Keys.LAST_CAPTURED_URI] ?: "",
            lastCapturedFilmName = prefs[Keys.LAST_CAPTURED_FILM] ?: "PROVIA",
            lastCapturedExif = prefs[Keys.LAST_CAPTURED_EXIF] ?: "24mm · f/1.8 · 1/250s · ISO 200",
            hiddenDefaultPresetIds = prefs[Keys.HIDDEN_DEFAULT_PRESET_IDS] ?: emptySet(),
            timerMode = prefs[Keys.TIMER_MODE]
                ?.let { runCatching { TimerMode.valueOf(it) }.getOrNull() }
                ?: TimerMode.OFF,
            quickContrast = prefs[Keys.QUICK_CONTRAST] ?: 0f,
            quickHighlights = prefs[Keys.QUICK_HIGHLIGHTS] ?: 0f,
            quickShadows = prefs[Keys.QUICK_SHADOWS] ?: 0f,
            quickSaturation = prefs[Keys.QUICK_SATURATION] ?: 0f,
            wbKelvinEnabled = prefs[Keys.WB_KELVIN_ENABLED] ?: false,
            wbKelvin = (prefs[Keys.WB_KELVIN] ?: 5500).coerceIn(2500, 10000),
            shutterSoundMode = prefs[Keys.SHUTTER_SOUND_MODE]
                ?.let { runCatching { ShutterSoundMode.valueOf(it) }.getOrNull() }
                ?: if (prefs[Keys.SHUTTER_SOUND_ENABLED] == false) ShutterSoundMode.OFF else ShutterSoundMode.NIKON_MECHANICAL,
            customShutterAudioPath = prefs[Keys.CUSTOM_SHUTTER_AUDIO_PATH] ?: "",
            customShutterAudioName = prefs[Keys.CUSTOM_SHUTTER_AUDIO_NAME] ?: "",
            videoStabilizationMode = prefs[Keys.VIDEO_STABILIZATION_MODE]
                ?.let { runCatching { VideoStabilizationMode.valueOf(it) }.getOrNull() }
                ?: VideoStabilizationMode.STANDARD,
            videoQuality = prefs[Keys.VIDEO_QUALITY]
                ?.let { runCatching { VideoQuality.valueOf(it) }.getOrNull() }
                ?: VideoQuality.FHD_60
        )
    }

    suspend fun setLanguage(code: String) {
        context.filmSimDataStore.edit { it[Keys.LANGUAGE_CODE] = code }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.filmSimDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setActivePreset(presetId: String) {
        context.filmSimDataStore.edit { it[Keys.ACTIVE_PRESET_ID] = presetId }
    }

    suspend fun setCameraMode(mode: CameraMode) {
        context.filmSimDataStore.edit { it[Keys.ACTIVE_CAMERA_MODE] = mode.name }
    }

    suspend fun setDefaultLaunchMode(mode: CameraMode) {
        context.filmSimDataStore.edit { it[Keys.DEFAULT_LAUNCH_MODE] = mode.name }
    }

    suspend fun setCaptureMode(mode: CaptureMode) {
        context.filmSimDataStore.edit {
            it[Keys.CAPTURE_MODE] = mode.name
            it[Keys.QUICK_CAPTURE_ENABLED] = (mode == CaptureMode.FAST)
        }
    }

    suspend fun setIntensity(value: Float) {
        context.filmSimDataStore.edit { it[Keys.INTENSITY] = value.coerceIn(0f, 1f) }
    }

    suspend fun setTonePad(temp: Float, tint: Float) {
        context.filmSimDataStore.edit {
            it[Keys.TONE_TEMP] = temp.coerceIn(-1f, 1f)
            it[Keys.TONE_TINT] = tint.coerceIn(-1f, 1f)
        }
    }

    suspend fun setEvOffset(ev: Float) {
        context.filmSimDataStore.edit { it[Keys.EV_OFFSET] = ev.coerceIn(-3f, 3f) }
    }

    suspend fun setFlashMode(mode: FlashMode) {
        context.filmSimDataStore.edit { it[Keys.FLASH_MODE] = mode.name }
    }

    suspend fun setGridMode(mode: GridMode) {
        context.filmSimDataStore.edit { it[Keys.GRID_MODE] = mode.name }
    }

    suspend fun setWatermarkEnabled(enabled: Boolean) {
        context.filmSimDataStore.edit { it[Keys.WATERMARK_ENABLED] = enabled }
    }

    suspend fun setWatermarkStyle(style: WatermarkStyle) {
        context.filmSimDataStore.edit { it[Keys.WATERMARK_STYLE] = style.name }
    }

    suspend fun setCustomDeviceName(name: String) {
        context.filmSimDataStore.edit { it[Keys.CUSTOM_DEVICE_NAME] = name.trim().take(36) }
    }

    suspend fun setVirtualPowerButtonEnabled(enabled: Boolean) {
        context.filmSimDataStore.edit { it[Keys.VIRTUAL_POWER_BUTTON] = enabled }
    }

    suspend fun setQuartzDateEnabled(enabled: Boolean) {
        context.filmSimDataStore.edit { it[Keys.QUARTZ_DATE_ENABLED] = enabled }
    }

    suspend fun setShutterSoundEnabled(enabled: Boolean) {
        context.filmSimDataStore.edit {
            it[Keys.SHUTTER_SOUND_ENABLED] = enabled
            it[Keys.SHUTTER_SOUND_MODE] = if (enabled) ShutterSoundMode.NIKON_MECHANICAL.name else ShutterSoundMode.OFF.name
        }
    }

    suspend fun setShutterSoundMode(mode: ShutterSoundMode) {
        context.filmSimDataStore.edit {
            it[Keys.SHUTTER_SOUND_MODE] = mode.name
            it[Keys.SHUTTER_SOUND_ENABLED] = (mode != ShutterSoundMode.OFF)
        }
    }

    suspend fun setCustomShutterAudio(path: String, displayName: String) {
        context.filmSimDataStore.edit {
            it[Keys.CUSTOM_SHUTTER_AUDIO_PATH] = path
            it[Keys.CUSTOM_SHUTTER_AUDIO_NAME] = displayName
            if (path.isNotBlank()) {
                it[Keys.SHUTTER_SOUND_MODE] = ShutterSoundMode.CUSTOM.name
                it[Keys.SHUTTER_SOUND_ENABLED] = true
            }
        }
    }

    suspend fun setQuickCaptureEnabled(enabled: Boolean) {
        context.filmSimDataStore.edit {
            it[Keys.QUICK_CAPTURE_ENABLED] = enabled
            if (enabled) {
                it[Keys.CAPTURE_MODE] = CaptureMode.FAST.name
                it[Keys.NIGHT_MODE_ENABLED] = false
            }
        }
    }

    suspend fun setNightModeEnabled(enabled: Boolean) {
        context.filmSimDataStore.edit {
            it[Keys.NIGHT_MODE_ENABLED] = enabled
            if (enabled) it[Keys.QUICK_CAPTURE_ENABLED] = false
        }
    }

    suspend fun setFillLightEnabled(enabled: Boolean) {
        context.filmSimDataStore.edit { it[Keys.FILL_LIGHT_ENABLED] = enabled }
    }

    suspend fun setShowOsd(show: Boolean) {
        context.filmSimDataStore.edit { it[Keys.SHOW_OSD] = show }
    }

    suspend fun setJpegQuality(quality: Int) {
        context.filmSimDataStore.edit { it[Keys.JPEG_QUALITY] = quality.coerceIn(80, 100) }
    }

    suspend fun setLastCapturedWidgetData(uri: String, filmName: String, exifSummary: String) {
        context.filmSimDataStore.edit {
            it[Keys.LAST_CAPTURED_URI] = uri
            it[Keys.LAST_CAPTURED_FILM] = filmName
            it[Keys.LAST_CAPTURED_EXIF] = exifSummary
        }
    }

    suspend fun incrementRollShot() {
        context.filmSimDataStore.edit { prefs ->
            val cap = prefs[Keys.ROLL_CAPACITY] ?: 72
            val current = prefs[Keys.ROLL_SHOT_COUNT] ?: 1
            prefs[Keys.ROLL_SHOT_COUNT] = if (current >= cap) 1 else current + 1
        }
    }

    suspend fun reloadRoll(capacity: Int) {
        context.filmSimDataStore.edit {
            it[Keys.ROLL_CAPACITY] = if (capacity == 36) 36 else 72
            it[Keys.ROLL_SHOT_COUNT] = 1
        }
    }

    suspend fun resetCameraDefaults() {
        context.filmSimDataStore.edit {
            it[Keys.ACTIVE_PRESET_ID] = "provia"
            it[Keys.CAPTURE_MODE] = CaptureMode.STANDARD.name
            it[Keys.INTENSITY] = 0.90f
            it[Keys.TONE_TEMP] = 0.0f
            it[Keys.TONE_TINT] = 0.0f
            it[Keys.EV_OFFSET] = 0.0f
            it[Keys.FLASH_MODE] = FlashMode.AUTO.name
            it[Keys.GRID_MODE] = GridMode.THIRDS.name
            it[Keys.WATERMARK_ENABLED] = false
            it[Keys.WATERMARK_STYLE] = WatermarkStyle.LUNA.name
            it[Keys.QUARTZ_DATE_ENABLED] = true
            it[Keys.QUICK_CAPTURE_ENABLED] = false
            it[Keys.NIGHT_MODE_ENABLED] = false
            it[Keys.FILL_LIGHT_ENABLED] = false
            it[Keys.SHOW_OSD] = true
            it[Keys.TIMER_MODE] = TimerMode.OFF.name
            it[Keys.QUICK_CONTRAST] = 0f
            it[Keys.QUICK_HIGHLIGHTS] = 0f
            it[Keys.QUICK_SHADOWS] = 0f
            it[Keys.QUICK_SATURATION] = 0f
            it[Keys.WB_KELVIN_ENABLED] = false
            it[Keys.WB_KELVIN] = 5500
            it[Keys.SHUTTER_SOUND_ENABLED] = true
            it[Keys.SHUTTER_SOUND_MODE] = ShutterSoundMode.NIKON_MECHANICAL.name
            it[Keys.VIDEO_STABILIZATION_MODE] = VideoStabilizationMode.STANDARD.name
            it[Keys.VIDEO_QUALITY] = VideoQuality.FHD_60.name
        }
    }

    suspend fun setVideoStabilizationMode(mode: VideoStabilizationMode) {
        context.filmSimDataStore.edit { it[Keys.VIDEO_STABILIZATION_MODE] = mode.name }
    }

    suspend fun setVideoQuality(quality: VideoQuality) {
        context.filmSimDataStore.edit { it[Keys.VIDEO_QUALITY] = quality.name }
    }

    suspend fun setWbKelvin(enabled: Boolean, kelvin: Int) {
        context.filmSimDataStore.edit {
            it[Keys.WB_KELVIN_ENABLED] = enabled
            it[Keys.WB_KELVIN] = kelvin.coerceIn(2500, 10000)
        }
    }

    suspend fun setTimerMode(mode: TimerMode) {
        context.filmSimDataStore.edit { it[Keys.TIMER_MODE] = mode.name }
    }

    suspend fun setQuickTone(contrast: Float, highlights: Float, shadows: Float, saturation: Float = 0f) {
        context.filmSimDataStore.edit {
            it[Keys.QUICK_CONTRAST] = contrast.coerceIn(-1f, 1f)
            it[Keys.QUICK_HIGHLIGHTS] = highlights.coerceIn(-1f, 1f)
            it[Keys.QUICK_SHADOWS] = shadows.coerceIn(-1f, 1f)
            it[Keys.QUICK_SATURATION] = saturation.coerceIn(-1f, 1f)
        }
    }

    suspend fun hideDefaultPreset(presetId: String) {
        context.filmSimDataStore.edit { prefs ->
            val current = prefs[Keys.HIDDEN_DEFAULT_PRESET_IDS] ?: emptySet()
            prefs[Keys.HIDDEN_DEFAULT_PRESET_IDS] = current + presetId
        }
    }

    suspend fun restoreDefaultPreset(presetId: String) {
        context.filmSimDataStore.edit { prefs ->
            val current = prefs[Keys.HIDDEN_DEFAULT_PRESET_IDS] ?: emptySet()
            prefs[Keys.HIDDEN_DEFAULT_PRESET_IDS] = current - presetId
        }
    }

    suspend fun restoreAllDefaultPresets() {
        context.filmSimDataStore.edit { prefs ->
            prefs[Keys.HIDDEN_DEFAULT_PRESET_IDS] = emptySet()
        }
    }
}
