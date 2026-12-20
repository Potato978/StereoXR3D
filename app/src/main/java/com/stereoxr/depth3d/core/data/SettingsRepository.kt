package com.stereoxr.depth3d.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.stereoxr.depth3d.core.model.AppMode
import com.stereoxr.depth3d.core.model.AspectRatioMode
import com.stereoxr.depth3d.core.model.DepthModelId
import com.stereoxr.depth3d.core.model.GlassesDisplayMode
import com.stereoxr.depth3d.core.model.HardwareDelegate
import com.stereoxr.depth3d.core.model.SbsOutputMode
import com.stereoxr.depth3d.core.model.StereoInputFormat
import com.stereoxr.depth3d.core.model.StereoSettings
import com.stereoxr.depth3d.core.model.VideoResumeEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.stereoDataStore: DataStore<Preferences> by preferencesDataStore(name = "stereoxr_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val ACTIVE_MODE = stringPreferencesKey("active_mode")
        val MODEL_ID = stringPreferencesKey("model_id")
        val DELEGATE = stringPreferencesKey("delegate")
        val TARGET_FPS = intPreferencesKey("target_fps")
        val INFERENCE_RES = intPreferencesKey("inference_res")
        val TEMPORAL_SMOOTHING = floatPreferencesKey("temporal_smoothing")
        val INVERT_DEPTH = booleanPreferencesKey("invert_depth")
        val EDGE_BLUR = floatPreferencesKey("edge_blur")
        val DEPTH_STRENGTH = floatPreferencesKey("depth_strength")
        val CONVERGENCE = floatPreferencesKey("convergence")
        val STEREO_SHIFT = floatPreferencesKey("stereo_shift")
        val MIRROR_CROP_Y = floatPreferencesKey("mirror_crop_y")
        val SWAP_EYES = booleanPreferencesKey("swap_eyes")
        val ASPECT_MODE = stringPreferencesKey("aspect_mode")
        val INPUT_FORMAT = stringPreferencesKey("input_format")
        val SBS_OUTPUT_MODE = stringPreferencesKey("sbs_output_mode")
        val GLASSES_DISPLAY_MODE = stringPreferencesKey("glasses_display_mode")
        val AUTO_FULL_SBS = booleanPreferencesKey("auto_full_sbs")
        val BYPASS_NATIVE_SBS = booleanPreferencesKey("bypass_native_sbs")
        val SHOW_HUD = booleanPreferencesKey("show_hud")
        val SHOW_GLASS_INFO = booleanPreferencesKey("show_glass_info")
        val DESKTOP_MODE = booleanPreferencesKey("desktop_mode")
        val CAPTURE_FPS = intPreferencesKey("capture_fps")
        val PREFER_SHIZUKU = booleanPreferencesKey("prefer_shizuku")
        val LAST_URL = stringPreferencesKey("last_url")
        val PRESET_NAME = stringPreferencesKey("preset_name")
        val XREAL_USB_3D = booleanPreferencesKey("xreal_usb_3d")
        val RESUME_MAP_JSON = stringPreferencesKey("resume_map_json")
        val RECENT_STREAMS_JSON = stringPreferencesKey("recent_streams_json")
    }

    val settingsFlow: Flow<StereoSettings> = context.stereoDataStore.data.map { prefs ->
        StereoSettings(
            activeMode = prefs[Keys.ACTIVE_MODE].toEnumOrDefault(AppMode.LIBRARY),
            modelId = prefs[Keys.MODEL_ID].toEnumOrDefault(DepthModelId.MIDAS_V21_SMALL),
            delegate = prefs[Keys.DELEGATE].toEnumOrDefault(HardwareDelegate.NPU_QNN_NNAPI),
            targetFps = prefs[Keys.TARGET_FPS] ?: 30,
            inferenceResolution = prefs[Keys.INFERENCE_RES] ?: 252,
            temporalSmoothing = prefs[Keys.TEMPORAL_SMOOTHING] ?: 0.55f,
            invertDepth = prefs[Keys.INVERT_DEPTH] ?: false,
            edgeBlurStrength = prefs[Keys.EDGE_BLUR] ?: 0.35f,
            depthStrengthPercent = prefs[Keys.DEPTH_STRENGTH] ?: 115f,
            convergence = prefs[Keys.CONVERGENCE] ?: 0.0f,
            stereoShift = prefs[Keys.STEREO_SHIFT] ?: 0.0f,
            mirrorCropY = prefs[Keys.MIRROR_CROP_Y] ?: 0.5f,
            swapEyes = prefs[Keys.SWAP_EYES] ?: false,
            aspectMode = prefs[Keys.ASPECT_MODE].toEnumOrDefault(AspectRatioMode.FILL_16_9),
            inputFormat = prefs[Keys.INPUT_FORMAT].toEnumOrDefault(StereoInputFormat.AUTO),
            sbsOutputMode = prefs[Keys.SBS_OUTPUT_MODE].toEnumOrDefault(SbsOutputMode.HALF_SBS),
            glassesDisplayMode = prefs[Keys.GLASSES_DISPLAY_MODE].toEnumOrDefault(GlassesDisplayMode.HALF_SBS),
            autoFullSbsOnConnect = prefs[Keys.AUTO_FULL_SBS] ?: false,
            bypassAiForNativeSbs = prefs[Keys.BYPASS_NATIVE_SBS] ?: false,
            showPerformanceHud = prefs[Keys.SHOW_HUD] ?: true,
            showGlassInfoOverlay = prefs[Keys.SHOW_GLASS_INFO] ?: false,
            desktopSiteMode = prefs[Keys.DESKTOP_MODE] ?: true,
            captureTargetFps = prefs[Keys.CAPTURE_FPS] ?: 60,
            preferShizukuCapture = prefs[Keys.PREFER_SHIZUKU] ?: true,
            lastBrowserUrl = prefs[Keys.LAST_URL] ?: "https://www.youtube.com",
            activePresetName = prefs[Keys.PRESET_NAME] ?: "Custom",
            xrealUsb3dMode = prefs[Keys.XREAL_USB_3D] ?: false
        )
    }

    val recentStreamsFlow: Flow<List<String>> = context.stereoDataStore.data.map { prefs ->
        decodeStringList(prefs[Keys.RECENT_STREAMS_JSON])
    }

    val continueWatchingFlow: Flow<List<VideoResumeEntry>> = context.stereoDataStore.data.map { prefs ->
        decodeResumeList(prefs[Keys.RESUME_MAP_JSON])
    }

    suspend fun save(settings: StereoSettings) {
        context.stereoDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_MODE] = settings.activeMode.name
            prefs[Keys.MODEL_ID] = settings.modelId.name
            prefs[Keys.DELEGATE] = settings.delegate.name
            prefs[Keys.TARGET_FPS] = settings.targetFps
            prefs[Keys.INFERENCE_RES] = settings.inferenceResolution
            prefs[Keys.TEMPORAL_SMOOTHING] = settings.temporalSmoothing
            prefs[Keys.INVERT_DEPTH] = settings.invertDepth
            prefs[Keys.EDGE_BLUR] = settings.edgeBlurStrength
            prefs[Keys.DEPTH_STRENGTH] = settings.depthStrengthPercent
            prefs[Keys.CONVERGENCE] = settings.convergence
            prefs[Keys.STEREO_SHIFT] = settings.stereoShift
            prefs[Keys.MIRROR_CROP_Y] = settings.mirrorCropY
            prefs[Keys.SWAP_EYES] = settings.swapEyes
            prefs[Keys.ASPECT_MODE] = settings.aspectMode.name
            prefs[Keys.INPUT_FORMAT] = settings.inputFormat.name
            prefs[Keys.SBS_OUTPUT_MODE] = settings.sbsOutputMode.name
            prefs[Keys.GLASSES_DISPLAY_MODE] = settings.glassesDisplayMode.name
            prefs[Keys.AUTO_FULL_SBS] = settings.autoFullSbsOnConnect
            prefs[Keys.BYPASS_NATIVE_SBS] = settings.bypassAiForNativeSbs
            prefs[Keys.SHOW_HUD] = settings.showPerformanceHud
            prefs[Keys.SHOW_GLASS_INFO] = settings.showGlassInfoOverlay
            prefs[Keys.DESKTOP_MODE] = settings.desktopSiteMode
            prefs[Keys.CAPTURE_FPS] = settings.captureTargetFps
            prefs[Keys.PREFER_SHIZUKU] = settings.preferShizukuCapture
            prefs[Keys.LAST_URL] = settings.lastBrowserUrl
            prefs[Keys.PRESET_NAME] = settings.activePresetName
            prefs[Keys.XREAL_USB_3D] = settings.xrealUsb3dMode
        }
    }

    suspend fun saveVideoResume(
        mediaKey: String,
        title: String,
        positionMs: Long,
        durationMs: Long,
        format: StereoInputFormat
    ) {
        if (mediaKey.isBlank()) return
        context.stereoDataStore.edit { prefs ->
            val obj = runCatching { JSONObject(prefs[Keys.RESUME_MAP_JSON] ?: "{}") }
                .getOrDefault(JSONObject())
            val entry = JSONObject().apply {
                put("title", title.ifBlank { mediaKey.substringAfterLast('/') })
                put("pos", positionMs.coerceAtLeast(0L))
                put("dur", durationMs.coerceAtLeast(0L))
                put("fmt", format.name)
                put("ts", System.currentTimeMillis())
            }
            obj.put(mediaKey, entry)
            prefs[Keys.RESUME_MAP_JSON] = obj.toString()
        }
    }

    suspend fun loadVideoResume(mediaKey: String): VideoResumeEntry? {
        if (mediaKey.isBlank()) return null
        val prefs = context.stereoDataStore.data.first()
        val raw = prefs[Keys.RESUME_MAP_JSON] ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            if (!obj.has(mediaKey)) return null
            val entry = obj.getJSONObject(mediaKey)
            VideoResumeEntry(
                mediaKey = mediaKey,
                title = entry.optString("title", mediaKey.substringAfterLast('/')),
                positionMs = entry.optLong("pos", 0L),
                durationMs = entry.optLong("dur", 0L),
                inputFormat = entry.optString("fmt", StereoInputFormat.AUTO.name)
                    .toEnumOrDefault(StereoInputFormat.AUTO),
                updatedAtMs = entry.optLong("ts", 0L)
            )
        }.getOrNull()
    }

    suspend fun addRecentStreamUrl(url: String) {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return
        context.stereoDataStore.edit { prefs ->
            val existing = decodeStringList(prefs[Keys.RECENT_STREAMS_JSON]).toMutableList()
            existing.remove(trimmed)
            existing.add(0, trimmed)
            val arr = JSONArray()
            existing.take(MAX_RECENT_STREAMS).forEach { arr.put(it) }
            prefs[Keys.RECENT_STREAMS_JSON] = arr.toString()
        }
    }

    private fun decodeResumeList(json: String?): List<VideoResumeEntry> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val obj = JSONObject(json)
            val list = mutableListOf<VideoResumeEntry>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val entry = obj.optJSONObject(key) ?: continue
                list.add(
                    VideoResumeEntry(
                        mediaKey = key,
                        title = entry.optString("title", key.substringAfterLast('/')),
                        positionMs = entry.optLong("pos", 0L),
                        durationMs = entry.optLong("dur", 0L),
                        inputFormat = entry.optString("fmt", StereoInputFormat.AUTO.name)
                            .toEnumOrDefault(StereoInputFormat.AUTO),
                        updatedAtMs = entry.optLong("ts", 0L)
                    )
                )
            }
            list.sortedByDescending { it.updatedAtMs }.take(MAX_CONTINUE_WATCHING)
        }.getOrDefault(emptyList())
    }

    private fun decodeStringList(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            List(arr.length()) { idx -> arr.optString(idx) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    private inline fun <reified T : Enum<T>> String?.toEnumOrDefault(default: T): T {
        if (this == null) return default
        return runCatching { enumValueOf<T>(this) }.getOrDefault(default)
    }

    companion object {
        private const val MAX_RECENT_STREAMS = 8
        private const val MAX_CONTINUE_WATCHING = 10
    }
}
