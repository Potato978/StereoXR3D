package com.stereoxr.depth3d.depth

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.os.SystemClock
import com.stereoxr.depth3d.core.model.DepthModelId
import com.stereoxr.depth3d.core.model.HardwareDelegate
import java.io.File
import java.nio.FloatBuffer
import java.util.Collections

class OnnxDepthEstimator(
    private val modelFile: File,
    override val modelId: DepthModelId
) : DepthEstimator {

    private var ortEnv: OrtEnvironment? = null
    private var session: OrtSession? = null
    private var inputName: String = "pixel_values"
    private var inputSize: Int = modelId.defaultInputSize
    private var scaledBitmap: Bitmap? = null
    private var pixelBuffer: IntArray = IntArray(0)
    private var chwBuffer: FloatArray = FloatArray(0)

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

        inputSize = inputResolution.coerceIn(128, 518)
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
        allocateScratchBuffers(inputSize)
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
                // ONNX Runtime Mobile standard AAR uses NNAPI/CPU; try NNAPI GPU path safely before CPU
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

    private fun allocateScratchBuffers(size: Int) {
        val count = size * size
        if (pixelBuffer.size != count) {
            pixelBuffer = IntArray(count)
            chwBuffer = FloatArray(3 * count)
        }
        scaledBitmap?.recycle()
        scaledBitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    }

    override fun estimate(frame: Bitmap): DepthMap {
        val env = ortEnv ?: error("ONNX Runtime environment not initialized")
        val ortSession = session ?: error("ONNX session not initialized")
        val startMs = SystemClock.elapsedRealtimeNanos()

        val size = inputSize
        val count = size * size
        val inputBitmap = Bitmap.createScaledBitmap(frame, size, size, true)
        inputBitmap.getPixels(pixelBuffer, 0, size, 0, 0, size, size)
        if (inputBitmap !== frame) {
            inputBitmap.recycle()
        }

        val mean = descriptor.mean
        val std = descriptor.std
        val inv255 = 1f / 255f
        for (i in 0 until count) {
            val argb = pixelBuffer[i]
            val r = ((argb shr 16) and 0xFF) * inv255
            val g = ((argb shr 8) and 0xFF) * inv255
            val b = (argb and 0xFF) * inv255
            chwBuffer[i] = (r - mean[0]) / std[0]
            chwBuffer[count + i] = (g - mean[1]) / std[1]
            chwBuffer[2 * count + i] = (b - mean[2]) / std[2]
        }

        val shape = longArrayOf(1L, 3L, size.toLong(), size.toLong())
        val tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(chwBuffer), shape)

        val outputDepth = FloatArray(count)
        tensor.use { inputTensor ->
            ortSession.run(Collections.singletonMap(inputName, inputTensor)).use { results ->
                val rawValue = results[0].value
                flattenToDepth(rawValue, outputDepth)
            }
        }

        normalizeMinMax(outputDepth)
        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - startMs) / 1_000_000f

        return DepthMap(
            values = outputDepth,
            width = size,
            height = size,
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

    private fun normalizeMinMax(values: FloatArray) {
        var minVal = Float.POSITIVE_INFINITY
        var maxVal = Float.NEGATIVE_INFINITY
        for (v in values) {
            if (v.isFinite()) {
                if (v < minVal) minVal = v
                if (v > maxVal) maxVal = v
            }
        }
        val range = (maxVal - minVal).takeIf { it > 1e-5f } ?: 1f
        for (i in values.indices) {
            val raw = values[i]
            values[i] = if (raw.isFinite()) ((raw - minVal) / range).coerceIn(0f, 1f) else 0.5f
        }
    }

    override fun close() {
        runCatching { session?.close() }
        session = null
        scaledBitmap?.recycle()
        scaledBitmap = null
        ortEnv = null
    }
}
