package com.stereoxr.depth3d.depth

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.stereoxr.depth3d.core.model.DepthModelId
import com.stereoxr.depth3d.core.model.HardwareDelegate
import com.stereoxr.depth3d.core.model.StereoSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean

class DepthPipelineController(
    private val context: Context,
    private val onDepthReady: (colorFrame: Bitmap, depthMap: DepthMap) -> Unit,
    private val onStatusMessage: (String?) -> Unit
) : Closeable {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val smoother = DepthTemporalSmoother()
    private val isBusy = AtomicBoolean(false)

    @Volatile
    private var estimator: DepthEstimator = FallbackHeuristicDepthEstimator()

    @Volatile
    private var currentModelId: DepthModelId? = null

    @Volatile
    private var currentDelegate: HardwareDelegate? = null

    @Volatile
    private var currentResolution: Int = -1

    @Volatile
    private var lastInferenceStartMs: Long = 0L

    private val lock = Any()

    fun ensureConfigured(settings: StereoSettings) {
        if (currentModelId == settings.modelId &&
            currentDelegate == settings.delegate &&
            currentResolution == settings.inferenceResolution
        ) {
            return
        }

        scope.launch {
            reloadEstimator(
                modelId = settings.modelId,
                delegate = settings.delegate,
                resolution = settings.inferenceResolution
            )
        }
    }

    fun forceReload(settings: StereoSettings) {
        scope.launch {
            reloadEstimator(
                modelId = settings.modelId,
                delegate = settings.delegate,
                resolution = settings.inferenceResolution
            )
        }
    }

    private fun reloadEstimator(
        modelId: DepthModelId,
        delegate: HardwareDelegate,
        resolution: Int
    ) {
        synchronized(lock) {
            estimator.close()
            smoother.reset()

            val modelFile = ModelCatalog.resolveModelFile(context, modelId)
            val descriptor = ModelCatalog.descriptors.getValue(modelId)

            val candidate: DepthEstimator? = if (modelFile.exists() && modelFile.length() > 1024L) {
                when (descriptor.format) {
                    ModelFormat.ONNX -> OnnxDepthEstimator(modelFile, modelId)
                    ModelFormat.LITERT_TFLITE -> LiteRtDepthEstimator(modelFile, modelId)
                }
            } else {
                null
            }

            if (candidate != null) {
                val initResult = candidate.initialize(delegate, resolution)
                if (initResult.isSuccess) {
                    estimator = candidate
                    currentModelId = modelId
                    currentDelegate = delegate
                    currentResolution = resolution
                    onStatusMessage("${modelId.shortName} active on ${candidate.activeDelegateLabel}")
                    return
                } else {
                    candidate.close()
                    onStatusMessage("Delegate/model error; using safe fallback")
                }
            } else {
                onStatusMessage("${modelId.shortName} weights not found — using Heuristic Fallback")
            }

            val fallback = FallbackHeuristicDepthEstimator(modelId)
            fallback.initialize(HardwareDelegate.CPU, resolution)
            estimator = fallback
            currentModelId = modelId
            currentDelegate = delegate
            currentResolution = resolution
        }
    }

    fun submitFrame(frame: Bitmap, settings: StereoSettings) {
        ensureConfigured(settings)

        if (settings.bypassAiForNativeSbs) {
            val bypassDepth = DepthMap(
                values = FloatArray(1) { 0.5f },
                width = 1,
                height = 1,
                inferenceTimeMs = 0f,
                activeDelegate = "Bypass",
                activeModel = "Native SBS"
            )
            onDepthReady(frame, bypassDepth)
            return
        }

        val minIntervalMs = (1000L / settings.targetFps.coerceIn(15, 60)).coerceAtLeast(16L)
        val now = SystemClock.elapsedRealtime()
        if (now - lastInferenceStartMs < minIntervalMs) return
        if (!isBusy.compareAndSet(false, true)) return

        lastInferenceStartMs = now
        val safeCopy = frame.copy(Bitmap.Config.ARGB_8888, false)
        if (safeCopy == null) {
            isBusy.set(false)
            return
        }

        scope.launch {
            try {
                val rawDepth = synchronized(lock) {
                    estimator.estimate(safeCopy)
                }
                val smoothedValues = smoother.smooth(
                    current = rawDepth.values,
                    width = rawDepth.width,
                    height = rawDepth.height,
                    smoothingFactor = settings.temporalSmoothing
                )
                onDepthReady(
                    safeCopy,
                    rawDepth.copy(values = smoothedValues)
                )
            } catch (t: Throwable) {
                onStatusMessage("Inference fallback triggered: ${t.javaClass.simpleName}")
                val fallback = FallbackHeuristicDepthEstimator(settings.modelId)
                fallback.initialize(HardwareDelegate.CPU, settings.inferenceResolution)
                val recovered = fallback.estimate(safeCopy)
                synchronized(lock) {
                    estimator.close()
                    estimator = fallback
                }
                onDepthReady(safeCopy, recovered)
            } finally {
                isBusy.set(false)
            }
        }
    }

    override fun close() {
        synchronized(lock) {
            estimator.close()
        }
        scope.cancel()
    }
}
