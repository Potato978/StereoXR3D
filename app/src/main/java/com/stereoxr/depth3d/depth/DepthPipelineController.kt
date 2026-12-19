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
import java.util.concurrent.atomic.AtomicReference

/**
 * Decoupled 60fps color + async single-slot latest-frame-wins AI depth pipeline.
 *
 * Color frames are ALWAYS forwarded to the GL renderer immediately so the glasses never
 * stutter waiting for AI depth inference. Depth runs on a background worker that drops
 * stale frames instead of queuing them.
 */
class DepthPipelineController(
    private val context: Context,
    private val onColorReady: (colorFrame: Bitmap) -> Unit,
    private val onDepthReady: (depthMap: DepthMap) -> Unit,
    private val onStatusMessage: (String?) -> Unit
) : Closeable {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val smoother = DepthTemporalSmoother()
    private val isWorkerRunning = AtomicBoolean(false)
    private val latestFrameSlot = AtomicReference<Bitmap?>(null)
    private val latestSettingsSlot = AtomicReference(StereoSettings())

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

    private var smoothMin = 0.0f
    private var smoothMax = 1.0f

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
            smoothMin = 0.0f
            smoothMax = 1.0f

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
                    onStatusMessage("Delegate/model error; using fast fallback")
                }
            } else {
                onStatusMessage("${modelId.shortName} weights not found — using Fast Heuristic 3D")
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
        // 1. IMMEDIATELY forward color frame to GL renderer (never wait on AI depth!)
        onColorReady(frame)

        // 2. Skip depth entirely when native SBS / OU / 2D bypass is active
        if (settings.bypassAiForNativeSbs ||
            settings.inputFormat.name == "SBS" ||
            settings.inputFormat.name == "OU" ||
            settings.inputFormat.name == "MONO_2D"
        ) {
            return
        }

        ensureConfigured(settings)

        // 3. Respect target AI FPS cap and use single-slot latest-frame-wins mailbox
        val minIntervalMs = (1000L / settings.targetFps.coerceIn(15, 60)).coerceAtLeast(16L)
        val now = SystemClock.elapsedRealtime()
        if (now - lastInferenceStartMs < minIntervalMs) return

        latestSettingsSlot.set(settings)
        latestFrameSlot.set(frame)

        if (isWorkerRunning.compareAndSet(false, true)) {
            lastInferenceStartMs = now
            scope.launch { drainDepthWorker() }
        }
    }

    private fun drainDepthWorker() {
        try {
            while (true) {
                val frame = latestFrameSlot.getAndSet(null) ?: break
                if (frame.isRecycled) continue
                val settings = latestSettingsSlot.get()
                lastInferenceStartMs = SystemClock.elapsedRealtime()

                try {
                    val rawDepth = synchronized(lock) {
                        estimator.estimate(frame)
                    }
                    normalizeWithEmaStretch(rawDepth.values)
                    val smoothedValues = smoother.smooth(
                        current = rawDepth.values,
                        width = rawDepth.width,
                        height = rawDepth.height,
                        smoothingFactor = settings.temporalSmoothing
                    )
                    onDepthReady(rawDepth.copy(values = smoothedValues))
                } catch (t: Throwable) {
                    onStatusMessage("Fallback triggered: ${t.javaClass.simpleName}")
                    val fallback = FallbackHeuristicDepthEstimator(settings.modelId)
                    fallback.initialize(HardwareDelegate.CPU, settings.inferenceResolution)
                    val recovered = fallback.estimate(frame)
                    synchronized(lock) {
                        estimator.close()
                        estimator = fallback
                    }
                    onDepthReady(recovered)
                }
            }
        } finally {
            isWorkerRunning.set(false)
            // Catch any frame that arrived right as the loop exited
            if (latestFrameSlot.get() != null && isWorkerRunning.compareAndSet(false, true)) {
                scope.launch { drainDepthWorker() }
            }
        }
    }

    private fun normalizeWithEmaStretch(values: FloatArray) {
        if (values.isEmpty()) return
        var minVal = Float.POSITIVE_INFINITY
        var maxVal = Float.NEGATIVE_INFINITY
        for (v in values) {
            if (v.isFinite()) {
                if (v < minVal) minVal = v
                if (v > maxVal) maxVal = v
            }
        }
        if (!minVal.isFinite() || !maxVal.isFinite()) return
        // Smooth EMA bounds prevent pumping/flicker while guaranteeing full 0..1 dynamic range
        smoothMin = smoothMin * 0.7f + minVal * 0.3f
        smoothMax = smoothMax * 0.7f + maxVal * 0.3f
        val range = (smoothMax - smoothMin).takeIf { it > 1e-4f } ?: 1f
        val invRange = 1f / range
        for (i in values.indices) {
            val raw = values[i]
            values[i] = if (raw.isFinite()) ((raw - smoothMin) * invRange).coerceIn(0f, 1f) else 0.5f
        }
    }

    override fun close() {
        latestFrameSlot.set(null)
        synchronized(lock) {
            estimator.close()
        }
        scope.cancel()
    }
}
