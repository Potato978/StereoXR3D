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
import com.stereoxr.depth3d.core.model.HardwareDelegate
import com.stereoxr.depth3d.core.model.SbsOutputMode
import com.stereoxr.depth3d.core.model.StereoSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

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
        val SWAP_EYES = booleanPreferencesKey("swap_eyes")
        val ASPECT_MODE = stringPreferencesKey("aspect_mode")
        val SBS_OUTPUT_MODE = stringPreferencesKey("sbs_output_mode")
        val BYPASS_NATIVE_SBS = booleanPreferencesKey("bypass_native_sbs")
        val SHOW_HUD = booleanPreferencesKey("show_hud")
        val DESKTOP_MODE = booleanPreferencesKey("desktop_mode")
        val CAPTURE_FPS = intPreferencesKey("capture_fps")
        val PREFER_SHIZUKU = booleanPreferencesKey("prefer_shizuku")
        val LAST_URL = stringPreferencesKey("last_url")
        val PRESET_NAME = stringPreferencesKey("preset_name")
    }

    val settingsFlow: Flow<StereoSettings> = context.stereoDataStore.data.map { prefs ->
        StereoSettings(
            activeMode = prefs[Keys.ACTIVE_MODE].toEnumOrDefault(AppMode.BROWSER),
            modelId = prefs[Keys.MODEL_ID].toEnumOrDefault(DepthModelId.DEPTH_ANYTHING_V2_SMALL_INT8),
            delegate = prefs[Keys.DELEGATE].toEnumOrDefault(HardwareDelegate.NPU_QNN_NNAPI),
            targetFps = prefs[Keys.TARGET_FPS] ?: 30,
            inferenceResolution = prefs[Keys.INFERENCE_RES] ?: 384,
            temporalSmoothing = prefs[Keys.TEMPORAL_SMOOTHING] ?: 0.65f,
            invertDepth = prefs[Keys.INVERT_DEPTH] ?: false,
            edgeBlurStrength = prefs[Keys.EDGE_BLUR] ?: 0.45f,
            depthStrengthPercent = prefs[Keys.DEPTH_STRENGTH] ?: 100f,
            convergence = prefs[Keys.CONVERGENCE] ?: 0.0f,
            swapEyes = prefs[Keys.SWAP_EYES] ?: false,
            aspectMode = prefs[Keys.ASPECT_MODE].toEnumOrDefault(AspectRatioMode.LOCK_16_9),
            sbsOutputMode = prefs[Keys.SBS_OUTPUT_MODE].toEnumOrDefault(SbsOutputMode.HALF_SBS),
            bypassAiForNativeSbs = prefs[Keys.BYPASS_NATIVE_SBS] ?: false,
            showPerformanceHud = prefs[Keys.SHOW_HUD] ?: true,
            desktopSiteMode = prefs[Keys.DESKTOP_MODE] ?: true,
            captureTargetFps = prefs[Keys.CAPTURE_FPS] ?: 60,
            preferShizukuCapture = prefs[Keys.PREFER_SHIZUKU] ?: true,
            lastBrowserUrl = prefs[Keys.LAST_URL] ?: "https://www.youtube.com",
            activePresetName = prefs[Keys.PRESET_NAME] ?: "Custom"
        )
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
            prefs[Keys.SWAP_EYES] = settings.swapEyes
            prefs[Keys.ASPECT_MODE] = settings.aspectMode.name
            prefs[Keys.SBS_OUTPUT_MODE] = settings.sbsOutputMode.name
            prefs[Keys.BYPASS_NATIVE_SBS] = settings.bypassAiForNativeSbs
            prefs[Keys.SHOW_HUD] = settings.showPerformanceHud
            prefs[Keys.DESKTOP_MODE] = settings.desktopSiteMode
            prefs[Keys.CAPTURE_FPS] = settings.captureTargetFps
            prefs[Keys.PREFER_SHIZUKU] = settings.preferShizukuCapture
            prefs[Keys.LAST_URL] = settings.lastBrowserUrl
            prefs[Keys.PRESET_NAME] = settings.activePresetName
        }
    }

    private inline fun <reified T : Enum<T>> String?.toEnumOrDefault(default: T): T {
        if (this == null) return default
        return runCatching { enumValueOf<T>(this) }.getOrDefault(default)
    }
}
