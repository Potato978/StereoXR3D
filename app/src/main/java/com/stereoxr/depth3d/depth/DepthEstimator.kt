package com.stereoxr.depth3d.depth

import android.graphics.Bitmap
import com.stereoxr.depth3d.core.model.DepthModelId
import com.stereoxr.depth3d.core.model.HardwareDelegate
import java.io.Closeable

data class DepthMap(
    val values: FloatArray, // Normalized [0.0f = far, 1.0f = near], row-major
    val width: Int,
    val height: Int,
    val inferenceTimeMs: Float,
    val activeDelegate: String,
    val activeModel: String
)

interface DepthEstimator : Closeable {
    val modelId: DepthModelId
    val activeDelegateLabel: String
    val activeModelLabel: String
    val isFallback: Boolean

    fun initialize(
        requestedDelegate: HardwareDelegate,
        inputResolution: Int
    ): Result<Unit>

    fun estimate(frame: Bitmap): DepthMap
}
