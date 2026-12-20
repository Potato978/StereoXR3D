package com.stereoxr.depth3d.core.model

enum class AppMode(val label: String) {
    LIBRARY("Library"),
    STREAM("Stream"),
    MIRROR("Mirror"),
    REMOTE("Remote")
}

enum class DepthModelId(
    val displayName: String,
    val shortName: String,
    val speedTag: String,
    val fileName: String,
    val defaultInputSize: Int
) {
    DEPTH_ANYTHING_V2_SMALL_INT8(
        displayName = "Depth Anything V2 Small (INT8)",
        shortName = "DA-V2 INT8",
        speedTag = "Quality",
        fileName = "depth_anything_v2_vits_int8.onnx",
        defaultInputSize = 252
    ),
    MIDAS_V21_SMALL(
        displayName = "MiDaS v2.1 Small",
        shortName = "MiDaS v2.1",
        speedTag = "Fast",
        fileName = "midas_v21_small_256.onnx",
        defaultInputSize = 256
    )
}

enum class HardwareDelegate(val label: String) {
    NPU_QNN_NNAPI("NPU (QNN/NNAPI)"),
    GPU("GPU (OpenGL/Vulkan)"),
    CPU("CPU (Multi-thread)")
}

enum class SbsOutputMode(val label: String, val shortLabel: String, val outputWidth: Int, val outputHeight: Int) {
    HALF_SBS("Half-SBS (1920x1080)", "H-SBS", 1920, 1080),
    FULL_SBS("Full-SBS (3840x1080)", "F-SBS", 3840, 1080)
}

enum class GlassesDisplayMode(val label: String) {
    MONO_2D("2D"),
    HALF_SBS("H-SBS"),
    FULL_SBS("F-SBS")
}

enum class AspectRatioMode(val label: String, val shaderValue: Int) {
    FILL_16_9("16:9 Fill", 2),
    FIT("Fit (Auto)", 0),
    LOCK_16_9("16:9 Crop", 1)
}

enum class StereoInputFormat(val label: String, val shaderMode: Int) {
    AUTO("Auto", 0),
    AI_2D_TO_3D("AI 3D", 0),
    MONO_2D("2D", 3),
    SBS("SBS", 1),
    OU("OU", 2)
}

data class VideoResumeEntry(
    val mediaKey: String,
    val title: String,
    val positionMs: Long,
    val durationMs: Long,
    val inputFormat: StereoInputFormat,
    val updatedAtMs: Long
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

data class StereoSettings(
    val activeMode: AppMode = AppMode.LIBRARY,
    val modelId: DepthModelId = DepthModelId.MIDAS_V21_SMALL,
    val delegate: HardwareDelegate = HardwareDelegate.NPU_QNN_NNAPI,
    val targetFps: Int = 30,
    val inferenceResolution: Int = 252,
    val temporalSmoothing: Float = 0.55f,
    val invertDepth: Boolean = false,
    val edgeBlurStrength: Float = 0.35f,
    val depthStrengthPercent: Float = 115f,
    val convergence: Float = 0.0f,
    val stereoShift: Float = 0.0f,
    val mirrorCropY: Float = 0.5f,
    val swapEyes: Boolean = false,
    val aspectMode: AspectRatioMode = AspectRatioMode.FILL_16_9,
    val inputFormat: StereoInputFormat = StereoInputFormat.AUTO,
    val sbsOutputMode: SbsOutputMode = SbsOutputMode.HALF_SBS,
    val glassesDisplayMode: GlassesDisplayMode = GlassesDisplayMode.HALF_SBS,
    val autoFullSbsOnConnect: Boolean = false,
    val bypassAiForNativeSbs: Boolean = false,
    val showPerformanceHud: Boolean = true,
    val showGlassInfoOverlay: Boolean = false,
    val desktopSiteMode: Boolean = true,
    val captureTargetFps: Int = 60,
    val preferShizukuCapture: Boolean = true,
    val lastBrowserUrl: String = "https://www.youtube.com",
    val activePresetName: String = "Custom",
    val xrealUsb3dMode: Boolean = false
) {
    fun effectiveShaderMode(resolvedFormat: StereoInputFormat): Int {
        if (glassesDisplayMode == GlassesDisplayMode.MONO_2D) return StereoInputFormat.MONO_2D.shaderMode
        if (bypassAiForNativeSbs) return StereoInputFormat.SBS.shaderMode
        val format = if (inputFormat == StereoInputFormat.AUTO) resolvedFormat else inputFormat
        return format.shaderMode
    }
}
