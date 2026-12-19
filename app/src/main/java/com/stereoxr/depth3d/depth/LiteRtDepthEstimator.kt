package com.stereoxr.depth3d.depth

import android.graphics.Bitmap
import com.stereoxr.depth3d.core.model.DepthModelId
import com.stereoxr.depth3d.core.model.HardwareDelegate
import java.io.File

/**
 * Optional LiteRT / TFLite descriptor adapter.
 *
 * Uses runtime availability probing so the project builds cleanly without native
 * libc++_shared collisions against onnxruntime-android. When LiteRT runtime classes
 * are added on the classpath, this adapter can be activated directly for .tflite weights.
 */
class LiteRtDepthEstimator(
    private val modelFile: File,
    override val modelId: DepthModelId
) : DepthEstimator {

    override var activeDelegateLabel: String = "LiteRT unavailable"
        private set

    override val activeModelLabel: String = "${modelId.shortName} (LiteRT)"
    override val isFallback: Boolean = false

    override fun initialize(
        requestedDelegate: HardwareDelegate,
        inputResolution: Int
    ): Result<Unit> = runCatching {
        check(modelFile.exists()) { "LiteRT model missing: ${modelFile.name}" }
        val hasLiteRt = runCatching {
            Class.forName("org.tensorflow.lite.Interpreter")
            true
        }.getOrDefault(false)
        check(hasLiteRt) {
            "LiteRT runtime AAR not bundled in this build; falling back to ONNX/Heuristic engine."
        }
        activeDelegateLabel = when (requestedDelegate) {
            HardwareDelegate.NPU_QNN_NNAPI -> "LiteRT (NNAPI)"
            HardwareDelegate.GPU -> "LiteRT (GPU)"
            HardwareDelegate.CPU -> "LiteRT (CPU)"
        }
    }

    override fun estimate(frame: Bitmap): DepthMap {
        error("LiteRT interpreter session is not active; DepthPipelineController will use fallback.")
    }

    override fun close() = Unit
}
