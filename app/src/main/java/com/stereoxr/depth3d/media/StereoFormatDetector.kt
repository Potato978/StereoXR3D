package com.stereoxr.depth3d.media

import com.stereoxr.depth3d.core.model.StereoInputFormat

/**
 * Detects stereo format from filename/URL hints and video aspect ratio.
 * Supports SBS (half/full), Over-Under (OU / TAB / TB), and falls back to AI 2D->3D.
 */
object StereoFormatDetector {

    private val sbsTokens = listOf("half-sbs", "half_sbs", "hsbs", "full-sbs", "fsbs", "sbs", "side-by-side", "sidebyside")
    private val ouTokens = listOf("over-under", "over_under", "top-bottom", "top_bottom", "hou", "tab", "ou", "tb")

    fun detect(sourceName: String?, videoWidth: Int, videoHeight: Int): StereoInputFormat {
        val lower = sourceName.orEmpty().lowercase()

        if (sbsTokens.any { token -> Regex("(^|[^a-z0-9])${Regex.escape(token)}([^a-z0-9]|$)").containsMatchIn(lower) }) {
            return StereoInputFormat.SBS
        }
        if (ouTokens.any { token -> Regex("(^|[^a-z0-9])${Regex.escape(token)}([^a-z0-9]|$)").containsMatchIn(lower) }) {
            return StereoInputFormat.OU
        }

        if (videoWidth > 0 && videoHeight > 0) {
            val aspect = videoWidth.toFloat() / videoHeight.toFloat()
            if (aspect >= 3.0f) return StereoInputFormat.SBS
            if (aspect <= 0.98f && lower.contains("3d")) return StereoInputFormat.OU
        }

        return StereoInputFormat.AI_2D_TO_3D
    }

    fun formatAspectLabel(width: Int, height: Int): String {
        if (width <= 0 || height <= 0) return "Auto"
        val aspect = width.toFloat() / height.toFloat()
        return when {
            aspect >= 3.0f -> "Full-SBS (${width}x${height})"
            aspect >= 2.2f -> "Ultrawide (${width}x${height})"
            aspect in 1.65f..1.9f -> "16:9 (${width}x${height})"
            aspect in 1.2f..1.5f -> "4:3 (${width}x${height})"
            aspect in 0.9f..1.1f -> "Square (${width}x${height})"
            else -> "Vertical (${width}x${height})"
        }
    }
}
