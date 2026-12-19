package com.stereoxr.depth3d.depth

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.SystemClock
import com.stereoxr.depth3d.core.model.DepthModelId
import com.stereoxr.depth3d.core.model.HardwareDelegate
import kotlin.math.abs

/**
 * Ultra-fast, zero-allocation deterministic fallback estimator operating on a 64x36
 * (16:9) grid with GL_LINEAR hardware upscaling in the DIBR shader.
 *
 * Produces a genuinely layered, full-range [0.0..1.0] depth map combining:
 * - Strong vertical ground/perspective ramp (top far -> bottom near)
 * - Radial foreground subject dome
 * - Luminance/contrast pop and horizontal edge structure
 */
class FallbackHeuristicDepthEstimator(
    override val modelId: DepthModelId = DepthModelId.MIDAS_V21_SMALL
) : DepthEstimator {

    private var gridW: Int = 64
    private var gridH: Int = 36
    private var scaledBitmap: Bitmap = Bitmap.createBitmap(gridW, gridH, Bitmap.Config.ARGB_8888)
    private var scaledCanvas: Canvas = Canvas(scaledBitmap)
    private var pixelBuffer: IntArray = IntArray(gridW * gridH)
    private var depthOutput: FloatArray = FloatArray(gridW * gridH)
    private val srcRect = Rect()
    private val dstRect = Rect(0, 0, gridW, gridH)

    override var activeDelegateLabel: String = "CPU (Fast Fallback)"
        private set

    override val activeModelLabel: String = "Heuristic 3D"
    override val isFallback: Boolean = true

    override fun initialize(
        requestedDelegate: HardwareDelegate,
        inputResolution: Int
    ): Result<Unit> {
        // Keep a crisp 16:9 low-overhead grid so fallback runs in <1ms per frame
        gridW = when {
            inputResolution <= 256 -> 64
            inputResolution <= 384 -> 80
            else -> 96
        }
        gridH = (gridW * 9 / 16).coerceAtLeast(36)
        val count = gridW * gridH
        if (pixelBuffer.size != count) {
            pixelBuffer = IntArray(count)
            depthOutput = FloatArray(count)
            scaledBitmap.recycle()
            scaledBitmap = Bitmap.createBitmap(gridW, gridH, Bitmap.Config.ARGB_8888)
            scaledCanvas = Canvas(scaledBitmap)
            dstRect.set(0, 0, gridW, gridH)
        }
        activeDelegateLabel = "CPU (Fast Fallback)"
        return Result.success(Unit)
    }

    override fun estimate(frame: Bitmap): DepthMap {
        val startNanos = SystemClock.elapsedRealtimeNanos()
        val w = gridW
        val h = gridH
        srcRect.set(0, 0, frame.width, frame.height)
        scaledCanvas.drawBitmap(frame, srcRect, dstRect, null)
        scaledBitmap.getPixels(pixelBuffer, 0, w, 0, 0, w, h)

        val invW = 1f / (w - 1).coerceAtLeast(1)
        val invH = 1f / (h - 1).coerceAtLeast(1)
        val inv255 = 1f / 255f

        var minVal = Float.POSITIVE_INFINITY
        var maxVal = Float.NEGATIVE_INFINITY

        for (y in 0 until h) {
            val v = y * invH // 0 = top (far), 1 = bottom (near)
            val groundPrior = v * v * 0.72f + v * 0.28f
            val rowOffset = y * w
            val dy = v - 0.56f
            val dy2 = dy * dy
            for (x in 0 until w) {
                val u = x * invW
                val idx = rowOffset + x
                val c = pixelBuffer[idx]
                val r = ((c shr 16) and 0xFF) * inv255
                val g = ((c shr 8) and 0xFF) * inv255
                val b = (c and 0xFF) * inv255
                val luma = 0.299f * r + 0.587f * g + 0.114f * b

                val leftIdx = if (x > 0) idx - 1 else idx
                val lc = pixelBuffer[leftIdx]
                val lluma = (0.299f * ((lc shr 16) and 0xFF) +
                    0.587f * ((lc shr 8) and 0xFF) +
                    0.114f * (lc and 0xFF)) * inv255
                val edgeCue = abs(luma - lluma)

                val dx = u - 0.5f
                val dome = (1f - (dx * dx * 2.2f + dy2 * 2.4f)).coerceIn(0f, 1f)

                val raw = groundPrior * 0.52f + dome * 0.30f + luma * 0.12f + edgeCue * 0.06f
                depthOutput[idx] = raw
                if (raw < minVal) minVal = raw
                if (raw > maxVal) maxVal = raw
            }
        }

        // Min-max contrast stretch to guaranteed [0.0, 1.0] full depth range
        val range = (maxVal - minVal).takeIf { it > 1e-4f } ?: 1f
        val invRange = 1f / range
        for (i in depthOutput.indices) {
            depthOutput[i] = ((depthOutput[i] - minVal) * invRange).coerceIn(0f, 1f)
        }

        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - startNanos) / 1_000_000f
        return DepthMap(
            values = depthOutput,
            width = w,
            height = h,
            inferenceTimeMs = elapsedMs,
            activeDelegate = activeDelegateLabel,
            activeModel = activeModelLabel
        )
    }

    override fun close() {
        if (!scaledBitmap.isRecycled) {
            scaledBitmap.recycle()
        }
    }
}
