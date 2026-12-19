package com.stereoxr.depth3d.depth

import android.graphics.Bitmap
import android.os.SystemClock
import com.stereoxr.depth3d.core.model.DepthModelId
import com.stereoxr.depth3d.core.model.HardwareDelegate
import kotlin.math.abs

/**
 * Deterministic lightweight fallback estimator used whenever AI model weights are not
 * downloaded yet or an NPU/GPU delegate fails to initialize.
 *
 * Combines a vertical ground-plane perspective prior, radial center focus prior, and
 * frame luminance/edge cue so live SBS 3D rendering can be tested smoothly without crashing.
 */
class FallbackHeuristicDepthEstimator(
    override val modelId: DepthModelId = DepthModelId.MIDAS_V21_SMALL
) : DepthEstimator {

    private var gridSize: Int = 96
    private var pixelBuffer: IntArray = IntArray(gridSize * gridSize)

    override var activeDelegateLabel: String = "CPU (Fallback)"
        private set

    override val activeModelLabel: String = "Heuristic Fallback"
    override val isFallback: Boolean = true

    override fun initialize(
        requestedDelegate: HardwareDelegate,
        inputResolution: Int
    ): Result<Unit> {
        gridSize = when {
            inputResolution <= 256 -> 64
            inputResolution <= 384 -> 96
            else -> 112
        }
        val count = gridSize * gridSize
        if (pixelBuffer.size != count) {
            pixelBuffer = IntArray(count)
        }
        activeDelegateLabel = "CPU (Fallback)"
        return Result.success(Unit)
    }

    override fun estimate(frame: Bitmap): DepthMap {
        val startNanos = SystemClock.elapsedRealtimeNanos()
        val size = gridSize
        val count = size * size
        val depth = FloatArray(count)

        val scaled = Bitmap.createScaledBitmap(frame, size, size, true)
        scaled.getPixels(pixelBuffer, 0, size, 0, 0, size, size)
        if (scaled !== frame) {
            scaled.recycle()
        }

        val invSize = 1f / (size - 1).coerceAtLeast(1)
        val inv255 = 1f / 255f

        for (y in 0 until size) {
            val v = y * invSize // 0 top (far sky), 1 bottom (near foreground)
            val rowOffset = y * size
            for (x in 0 until size) {
                val u = x * invSize
                val idx = rowOffset + x
                val c = pixelBuffer[idx]
                val r = ((c shr 16) and 0xFF) * inv255
                val g = ((c shr 8) and 0xFF) * inv255
                val b = (c and 0xFF) * inv255
                val luma = 0.299f * r + 0.587f * g + 0.114f * b

                // Simple horizontal gradient proxy for foreground subject edges
                val leftIdx = if (x > 0) idx - 1 else idx
                val lc = pixelBuffer[leftIdx]
                val lluma = (0.299f * ((lc shr 16) and 0xFF) +
                    0.587f * ((lc shr 8) and 0xFF) +
                    0.114f * (lc and 0xFF)) * inv255
                val edgeCue = abs(luma - lluma).coerceIn(0f, 1f)

                val centerPrior = 1f - ((u - 0.5f) * (u - 0.5f) + (v - 0.5f) * (v - 0.5f)) * 1.4f
                val groundPrior = v * 0.65f + 0.15f
                val estimate = (groundPrior * 0.50f + centerPrior.coerceIn(0f, 1f) * 0.30f + luma * 0.12f + edgeCue * 0.08f)
                depth[idx] = estimate.coerceIn(0f, 1f)
            }
        }

        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - startNanos) / 1_000_000f
        return DepthMap(
            values = depth,
            width = size,
            height = size,
            inferenceTimeMs = elapsedMs,
            activeDelegate = activeDelegateLabel,
            activeModel = activeModelLabel
        )
    }

    override fun close() = Unit
}
