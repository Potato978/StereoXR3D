package com.stereoxr.depth3d.core.model

data class StereoPreset(
    val name: String,
    val description: String,
    val apply: (StereoSettings) -> StereoSettings
)

object StereoPresets {
    val ANIME_SHARP = StereoPreset(
        name = "Anime / Sharp",
        description = "Crisp line separation, strong 3D pop, fast 256px",
        apply = { current ->
            current.copy(
                modelId = DepthModelId.DEPTH_ANYTHING_V2_SMALL_INT8,
                targetFps = 30,
                inferenceResolution = 252,
                temporalSmoothing = 0.40f,
                edgeBlurStrength = 0.20f,
                depthStrengthPercent = 135f,
                convergence = 0.04f,
                aspectMode = AspectRatioMode.FILL_16_9,
                invertDepth = false,
                activePresetName = "Anime / Sharp"
            )
        }
    )

    val LIVE_ACTION_SMOOTH = StereoPreset(
        name = "Live Action / Smooth",
        description = "Stable EMA smoothing, gentle disocclusion hole-fill",
        apply = { current ->
            current.copy(
                modelId = DepthModelId.DEPTH_ANYTHING_V2_SMALL_INT8,
                targetFps = 30,
                inferenceResolution = 252,
                temporalSmoothing = 0.72f,
                edgeBlurStrength = 0.55f,
                depthStrengthPercent = 115f,
                convergence = 0.0f,
                aspectMode = AspectRatioMode.FILL_16_9,
                invertDepth = false,
                activePresetName = "Live Action / Smooth"
            )
        }
    )

    val LOW_POWER_30 = StereoPreset(
        name = "Low-Power 30fps",
        description = "MiDaS Small 256px, capped 30fps for cooler thermals",
        apply = { current ->
            current.copy(
                modelId = DepthModelId.MIDAS_V21_SMALL,
                targetFps = 30,
                captureTargetFps = 30,
                inferenceResolution = 256,
                temporalSmoothing = 0.65f,
                edgeBlurStrength = 0.35f,
                depthStrengthPercent = 100f,
                convergence = 0.0f,
                aspectMode = AspectRatioMode.FILL_16_9,
                invertDepth = false,
                activePresetName = "Low-Power 30fps"
            )
        }
    )

    val all: List<StereoPreset> = listOf(ANIME_SHARP, LIVE_ACTION_SMOOTH, LOW_POWER_30)
}
