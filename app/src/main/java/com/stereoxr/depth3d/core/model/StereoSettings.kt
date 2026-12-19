package com.stereoxr.depth3d.core.model

enum class AppMode(val label: String) {
    BROWSER("Web Stream"),
    SCREEN_CAPTURE("Mirror Mode"),
    LOCAL_PLAYER("Local Media")
}

enum class DepthModelId(
    val displayName: String,
    val shortName: String,
    val fileName: String,
    val defaultInputSize: Int
) {
    DEPTH_ANYTHING_V2_SMALL_INT8(
        displayName = "Depth Anything V2 Small (INT8)",
        shortName = "DA-V2 INT8",
        fileName = "depth_anything_v2_vits_int8.onnx",
        defaultInputSize = 252 // Multiple of DINOv2 patch size 14 (18 * 14)
    ),
    MIDAS_V21_SMALL(
        displayName = "MiDaS v2.1 Small",
        shortName = "MiDaS Small",
        fileName = "midas_v21_small_256.onnx",
        defaultInputSize = 256
    )
}

enum class HardwareDelegate(val label: String) {
    NPU_QNN_NNAPI("NPU (QNN/NNAPI)"),
    GPU("GPU (OpenGL/Vulkan)"),
    CPU("CPU (Multi-thread)")
}

enum class SbsOutputMode(val label: String, val outputWidth: Int, val outputHeight: Int) {
    HALF_SBS("Half-SBS (1920x1080)", 1920, 1080),
    FULL_SBS("Full-SBS (3840x1080)", 3840, 1080)
}

enum class AspectRatioMode(val label: String, val shaderValue: Int) {
    FILL_16_9("16:9 Fill", 2),
    FIT("Fit (Auto)", 0),
    LOCK_16_9("16:9 Crop", 1)
}

enum class StereoInputFormat(val label: String, val shaderMode: Int) {
    AUTO("Auto", 0),
    AI_2D_TO_3D("2D → 3D AI", 0),
    MONO_2D("2D", 3),
    SBS("SBS", 1),
    OU("OU (TAB)", 2)
}

data class VideoResumeEntry(
    val positionMs: Long,
    val inputFormat: StereoInputFormat,
    val updatedAtMs: Long
)

data class StereoSettings(
    val activeMode: AppMode = AppMode.BROWSER,
    val modelId: DepthModelId = DepthModelId.DEPTH_ANYTHING_V2_SMALL_INT8,
    val delegate: HardwareDelegate = HardwareDelegate.NPU_QNN_NNAPI,
    val targetFps: Int = 30,
    val inferenceResolution: Int = 252, // Multiple of 14 for DA-V2; MiDaS uses 256 natively
    val temporalSmoothing: Float = 0.55f,
    val invertDepth: Boolean = false,
    val edgeBlurStrength: Float = 0.35f,
    val depthStrengthPercent: Float = 115f, // 0% to 200% (stronger visible default)
    val convergence: Float = 0.0f,          // -0.5 to 0.5
    val stereoShift: Float = 0.0f,          // -0.15 to 0.15 alignment shift for SBS/OU
    val mirrorCropY: Float = 0.5f,          // 0.0 = Top, 0.5 = Center, 1.0 = Bottom (16:9 crop)
    val swapEyes: Boolean = false,
    val aspectMode: AspectRatioMode = AspectRatioMode.FILL_16_9,
    val inputFormat: StereoInputFormat = StereoInputFormat.AUTO,
    val sbsOutputMode: SbsOutputMode = SbsOutputMode.HALF_SBS,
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
        if (bypassAiForNativeSbs) return StereoInputFormat.SBS.shaderMode
        val format = if (inputFormat == StereoInputFormat.AUTO) resolvedFormat else inputFormat
        return format.shaderMode
    }
}
