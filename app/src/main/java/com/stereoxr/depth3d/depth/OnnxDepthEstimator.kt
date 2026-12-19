package com.stereoxr.depth3d.depth

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.SystemClock
import com.stereoxr.depth3d.core.model.DepthModelId
import com.stereoxr.depth3d.core.model.HardwareDelegate
import java.io.File
import java.nio.FloatBuffer
import java.util.Collections

/**
 * ONNX Runtime Android depth estimator.
 *
 * Official model rules enforced:
 * - Depth Anything V2 Small (DINOv2 backbone, patch size 14): input H and W are snapped
 *   to exact multiples of 14 in ~16:9 ratio (e.g. 252x140, 392x224, 518x294) to prevent
 *   ONNX reshape errors and minimize mobile inference latency.
 * - MiDaS v2.1 Small: fixed 256x256 input.
 * - ImageNet normalization: (x / 255.0 - mean) / std with
 *   mean = [0.485, 0.456, 0.406], std = [0.229, 0.224, 0.225].
 * - Output is relative inverse depth (larger = nearer) in [1, H, W] or [1, 1, H, W].
 */
class OnnxDepthEstimator(
    private val modelFile: File,
    override val modelId: DepthModelId
) : DepthEstimator {

    private var ortEnv: OrtEnvironment? = null
    private var session: OrtSession? = null
    private var inputName: String = "pixel_values"
    private var inputWidth: Int = modelId.defaultInputSize
    private var inputHeight: Int = modelId.defaultInputSize
    private var scaledBitmap: Bitmap? = null
    private var scaledCanvas: Canvas? = null
    private var pixelBuffer: IntArray = IntArray(0)
    private var chwBuffer: FloatArray = FloatArray(0)
    private var chwFloatBuffer: FloatBuffer? = null
    private var outputDepth: FloatArray = FloatArray(0)
    private val srcRect = Rect()
    private val dstRect = Rect()

    override var activeDelegateLabel: String = "CPU"
        private set

    override val activeModelLabel: String = modelId.shortName
    override val isFallback: Boolean = false

    private val descriptor: ModelDescriptor = ModelCatalog.descriptors.getValue(modelId)

    override fun initialize(
        requestedDelegate: HardwareDelegate,
        inputResolution: Int
    ): Result<Unit> = runCatching {
        close()
        require(modelFile.exists() && modelFile.length() > 1024L) {
            "Model file missing: ${modelFile.absolutePath}"
        }

        val (w, h) = resolveInputDimensions(inputResolution)
        inputWidth = w
        inputHeight = h

        val env = OrtEnvironment.getEnvironment()
        ortEnv = env

        val options = OrtSession.SessionOptions().apply {
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
        }

        activeDelegateLabel = configureDelegateWithFallback(options, requestedDelegate)

        val createdSession = env.createSession(modelFile.absolutePath, options)
        session = createdSession
        inputName = createdSession.inputNames.firstOrNull() ?: "pixel_values"
        allocateScratchBuffers(inputWidth, inputHeight)
    }

    private fun resolveInputDimensions(requested: Int): Pair<Int, Int> {
        return when (modelId) {
            DepthModelId.DEPTH_ANYTHING_V2_SMALL_INT8 -> {
                // Snap width and height strictly to multiples of DINOv2 patch size 14 (~16:9 ratio)
                val snappedW = snapToMultipleOf14(requested.coerceIn(140, 518))
                val snappedH = snapToMultipleOf14((snappedW * 9 / 16).coerceAtLeast(140))
                snappedW to snappedH
            }
            DepthModelId.MIDAS_V21_SMALL -> {
                // MiDaS v2.1 Small expects 256x256
                256 to 256
            }
        }
    }

    private fun snapToMultipleOf14(value: Int): Int {
        val patch = descriptor.patchSize.coerceAtLeast(1)
        val rounded = ((value + patch / 2) / patch) * patch
        return rounded.coerceAtLeast(patch * 10)
    }

    private fun configureDelegateWithFallback(
        options: OrtSession.SessionOptions,
        requested: HardwareDelegate
    ): String {
        return when (requested) {
            HardwareDelegate.NPU_QNN_NNAPI -> {
                runCatching {
                    options.addNnapi()
                    "NPU (NNAPI)"
                }.getOrElse {
                    runCatching {
                        options.addCPU(true)
                        "CPU (NNAPI fallback)"
                    }.getOrDefault("CPU")
                }
            }

            HardwareDelegate.GPU -> {
                runCatching {
                    options.addNnapi()
                    "GPU/NNAPI"
                }.getOrElse {
                    "CPU (GPU fallback)"
                }
            }

            HardwareDelegate.CPU -> {
                runCatching {
                    options.addCPU(true)
                }
                "CPU (Multi-thread)"
            }
        }
    }

    private fun allocateScratchBuffers(w: Int, h: Int) {
        val count = w * h
        if (pixelBuffer.size != count) {
            pixelBuffer = IntArray(count)
            chwBuffer = FloatArray(3 * count)
            chwFloatBuffer = FloatBuffer.wrap(chwBuffer)
            outputDepth = FloatArray(count)
        }
        scaledBitmap?.recycle()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        scaledBitmap = bmp
        scaledCanvas = Canvas(bmp)
        dstRect.set(0, 0, w, h)
    }

    override fun estimate(frame: Bitmap): DepthMap {
        val env = ortEnv ?: error("ONNX Runtime environment not initialized")
        val ortSession = session ?: error("ONNX session not initialized")
        val bmp = scaledBitmap ?: error("Scratch bitmap not allocated")
        val canvas = scaledCanvas ?: error("Scratch canvas not allocated")
        val fb = chwFloatBuffer ?: error("CHW buffer not allocated")
        val startMs = SystemClock.elapsedRealtimeNanos()

        val w = inputWidth
        val h = inputHeight
        val count = w * h
        srcRect.set(0, 0, frame.width, frame.height)
        canvas.drawBitmap(frame, srcRect, dstRect, null)
        bmp.getPixels(pixelBuffer, 0, w, 0, 0, w, h)

        val mean = descriptor.mean
        val std = descriptor.std
        val rInvStd = 1f / (255f * std[0])
        val gInvStd = 1f / (255f * std[1])
        val bInvStd = 1f / (255f * std[2])
        val rOff = -mean[0] / std[0]
        val gOff = -mean[1] / std[1]
        val bOff = -mean[2] / std[2]

        for (i in 0 until count) {
            val argb = pixelBuffer[i]
            chwBuffer[i] = ((argb shr 16) and 0xFF) * rInvStd + rOff
            chwBuffer[count + i] = ((argb shr 8) and 0xFF) * gInvStd + gOff
            chwBuffer[2 * count + i] = (argb and 0xFF) * bInvStd + bOff
        }

        fb.rewind()
        val shape = longArrayOf(1L, 3L, h.toLong(), w.toLong())
        val tensor = OnnxTensor.createTensor(env, fb, shape)

        tensor.use { inputTensor ->
            ortSession.run(Collections.singletonMap(inputName, inputTensor)).use { results ->
                flattenToDepth(results[0].value, outputDepth)
            }
        }

        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - startMs) / 1_000_000f
        return DepthMap(
            values = outputDepth,
            width = w,
            height = h,
            inferenceTimeMs = elapsedMs,
            activeDelegate = activeDelegateLabel,
            activeModel = activeModelLabel
        )
    }

    private fun flattenToDepth(value: Any?, target: FloatArray) {
        var idx = 0
        fun recurse(node: Any?) {
            if (idx >= target.size || node == null) return
            when (node) {
                is FloatArray -> {
                    val copyLen = minOf(node.size, target.size - idx)
                    System.arraycopy(node, 0, target, idx, copyLen)
                    idx += copyLen
                }
                is Array<*> -> {
                    for (item in node) {
                        recurse(item)
                        if (idx >= target.size) return
                    }
                }
            }
        }
        recurse(value)
    }

    override fun close() {
        runCatching { session?.close() }
        session = null
        scaledBitmap?.recycle()
        scaledBitmap = null
        scaledCanvas = null
        ortEnv = null
    }
}
