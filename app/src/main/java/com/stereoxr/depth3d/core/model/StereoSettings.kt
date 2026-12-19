package com.stereoxr.depth3d.core.model

enum class AppMode(val label: String) {
    BROWSER("Web Stream"),
    SCREEN_CAPTURE("Screen Capture"),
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
        defaultInputSize = 384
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
    FIT("Fit", 0),
    LOCK_16_9("16:9", 1),
    STRETCH("Stretch", 2)
}

data class StereoSettings(
    val activeMode: AppMode = AppMode.BROWSER,
    val modelId: DepthModelId = DepthModelId.DEPTH_ANYTHING_V2_SMALL_INT8,
    val delegate: HardwareDelegate = HardwareDelegate.NPU_QNN_NNAPI,
    val targetFps: Int = 30,
    val inferenceResolution: Int = 384,
    val temporalSmoothing: Float = 0.65f,
    val invertDepth: Boolean = false,
    val edgeBlurStrength: Float = 0.45f,
    val depthStrengthPercent: Float = 100f, // 0% to 200%
    val convergence: Float = 0.0f,          // -0.5 to 0.5
    val swapEyes: Boolean = false,
    val aspectMode: AspectRatioMode = AspectRatioMode.LOCK_16_9,
    val sbsOutputMode: SbsOutputMode = SbsOutputMode.HALF_SBS,
    val bypassAiForNativeSbs: Boolean = false,
    val showPerformanceHud: Boolean = true,
    val desktopSiteMode: Boolean = true,
    val captureTargetFps: Int = 60,
    val preferShizukuCapture: Boolean = true,
    val lastBrowserUrl: String = "https://www.youtube.com",
    val activePresetName: String = "Custom"
)
