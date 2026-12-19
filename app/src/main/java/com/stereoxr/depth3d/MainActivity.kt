package com.stereoxr.depth3d

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.display.DisplayManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.stereoxr.depth3d.capture.ScreenCaptureService
import com.stereoxr.depth3d.capture.ShizukuHelper
import com.stereoxr.depth3d.core.data.SettingsRepository
import com.stereoxr.depth3d.core.model.DepthModelId
import com.stereoxr.depth3d.core.model.StereoSettings
import com.stereoxr.depth3d.core.model.TelemetryState
import com.stereoxr.depth3d.core.perf.ThermalMonitor
import com.stereoxr.depth3d.depth.DepthPipelineController
import com.stereoxr.depth3d.depth.ModelCatalog
import com.stereoxr.depth3d.depth.ModelDownloader
import com.stereoxr.depth3d.gl.SbsPresentation
import com.stereoxr.depth3d.gl.StereoDibrRenderer
import com.stereoxr.depth3d.media.LocalVideoPlayerController
import com.stereoxr.depth3d.media.WebFrameCaptureController
import com.stereoxr.depth3d.ui.screens.MainScreen
import com.stereoxr.depth3d.ui.theme.StereoXRTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var settingsRepository: SettingsRepository
    private lateinit var thermalMonitor: ThermalMonitor
    private lateinit var modelDownloader: ModelDownloader
    private lateinit var depthPipeline: DepthPipelineController
    private lateinit var previewRenderer: StereoDibrRenderer
    private lateinit var webController: WebFrameCaptureController
    private lateinit var videoController: LocalVideoPlayerController
    private lateinit var displayManager: DisplayManager

    private var externalPresentation: SbsPresentation? = null

    private val settingsState = MutableStateFlow(StereoSettings())
    private val telemetryState = MutableStateFlow(TelemetryState())
    private var selectedMediaUri by mutableStateOf<Uri?>(null)
    private var modelDownloaded by mutableStateOf(false)

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            ScreenCaptureService.start(
                context = this,
                resultCode = result.resultCode,
                data = result.data!!,
                targetFps = settingsState.value.captureTargetFps
            )
        } else {
            telemetryState.update { it.copy(statusBanner = "Screen capture permission canceled") }
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        launchMediaProjectionPrompt()
    }

    private val mediaPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val mime = contentResolver.getType(uri).orEmpty()
            if (mime.startsWith("image/")) {
                handleStaticImage(uri)
            } else {
                selectedMediaUri = uri
            }
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = refreshExternalDisplay()
        override fun onDisplayRemoved(displayId: Int) = refreshExternalDisplay()
        override fun onDisplayChanged(displayId: Int) = refreshExternalDisplay()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        settingsRepository = SettingsRepository(applicationContext)
        thermalMonitor = ThermalMonitor(applicationContext)
        modelDownloader = ModelDownloader(applicationContext)
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager

        previewRenderer = StereoDibrRenderer(this) { fps ->
            telemetryState.update { it.copy(renderFps = fps) }
        }

        depthPipeline = DepthPipelineController(
            context = applicationContext,
            onDepthReady = { colorFrame, depthMap ->
                previewRenderer.submitFrame(colorFrame, depthMap)
                externalPresentation?.submitFrame(colorFrame, depthMap)
                telemetryState.update {
                    it.copy(
                        inferenceTimeMs = depthMap.inferenceTimeMs,
                        activeDelegateLabel = depthMap.activeDelegate,
                        activeModelLabel = depthMap.activeModel
                    )
                }
            },
            onStatusMessage = { msg ->
                telemetryState.update { it.copy(statusBanner = msg) }
            }
        )

        webController = WebFrameCaptureController(
            onFrameCaptured = { frame ->
                depthPipeline.submitFrame(frame, settingsState.value)
            }
        )

        videoController = LocalVideoPlayerController(
            context = this,
            onFrameCaptured = { frame ->
                depthPipeline.submitFrame(frame, settingsState.value)
            }
        )

        ScreenCaptureService.frameListener = { frame ->
            depthPipeline.submitFrame(frame, settingsState.value)
        }

        lifecycleScope.launch {
            settingsRepository.settingsFlow.collect { loaded ->
                settingsState.value = loaded
                previewRenderer.updateSettings(loaded)
                externalPresentation?.updateSettings(loaded)
                modelDownloaded = ModelCatalog.isModelAvailable(applicationContext, loaded.modelId)
                depthPipeline.ensureConfigured(loaded)
            }
        }

        lifecycleScope.launch {
            ScreenCaptureService.isRunning.collect { running ->
                telemetryState.update { it.copy(isScreenCaptureRunning = running) }
            }
        }

        // Periodic thermal & Shizuku telemetry refresh
        lifecycleScope.launch {
            while (true) {
                val thermal = thermalMonitor.currentStatus()
                telemetryState.update {
                    it.copy(
                        thermalLevel = thermal.level,
                        thermalStatusLabel = thermal.label,
                        shizukuAvailable = ShizukuHelper.isShizukuRunning()
                    )
                }
                delay(1500L)
            }
        }

        displayManager.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        refreshExternalDisplay()

        setContent {
            StereoXRTheme {
                val settings by settingsState.collectAsState()
                val telemetry by telemetryState.collectAsState()

                MainScreen(
                    settings = settings,
                    telemetry = telemetry,
                    renderer = previewRenderer,
                    webController = webController,
                    videoController = videoController,
                    selectedMediaUri = selectedMediaUri,
                    isModelDownloaded = modelDownloaded,
                    onSettingsChange = { updated ->
                        settingsState.value = updated
                        previewRenderer.updateSettings(updated)
                        externalPresentation?.updateSettings(updated)
                        modelDownloaded = ModelCatalog.isModelAvailable(applicationContext, updated.modelId)
                        depthPipeline.ensureConfigured(updated)
                        lifecycleScope.launch { settingsRepository.save(updated) }
                    },
                    onStartScreenCapture = { requestScreenCapture() },
                    onStopScreenCapture = { ScreenCaptureService.stop(this) },
                    onPickLocalMedia = {
                        mediaPickerLauncher.launch(arrayOf("video/*", "image/*"))
                    },
                    onDownloadModel = { modelId -> triggerModelDownload(modelId) },
                    onRequestShizuku = { ShizukuHelper.requestPermissionIfNeeded() }
                )
            }
        }
    }

    private fun handleStaticImage(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }.getOrNull()?.let { bitmap ->
                val scaled = Bitmap.createScaledBitmap(
                    bitmap,
                    bitmap.width.coerceAtMost(960),
                    bitmap.height.coerceAtMost(540),
                    true
                )
                depthPipeline.submitFrame(scaled, settingsState.value)
            }
        }
    }

    private fun requestScreenCapture() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        launchMediaProjectionPrompt()
    }

    private fun launchMediaProjectionPrompt() {
        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjectionLauncher.launch(projectionManager.createScreenCaptureIntent())
    }

    private fun triggerModelDownload(modelId: DepthModelId) {
        lifecycleScope.launch {
            modelDownloader.download(modelId) { progress, status ->
                telemetryState.update {
                    it.copy(
                        modelDownloadProgress = progress,
                        modelDownloadStatus = status
                    )
                }
            }.onSuccess {
                modelDownloaded = true
                depthPipeline.forceReload(settingsState.value)
            }
        }
    }

    private fun refreshExternalDisplay() {
        val displays = displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
        val xrDisplay: Display? = displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }

        if (xrDisplay != null) {
            if (externalPresentation?.display?.displayId != xrDisplay.displayId) {
                externalPresentation?.dismiss()
                externalPresentation = SbsPresentation(this, xrDisplay).apply {
                    show()
                    updateSettings(settingsState.value)
                }
            }
            telemetryState.update {
                it.copy(
                    isExternalDisplayConnected = true,
                    externalDisplayName = xrDisplay.name ?: "External XR Display"
                )
            }
        } else {
            externalPresentation?.dismiss()
            externalPresentation = null
            telemetryState.update {
                it.copy(
                    isExternalDisplayConnected = false,
                    externalDisplayName = "None"
                )
            }
        }
    }

    override fun onDestroy() {
        ScreenCaptureService.frameListener = null
        displayManager.unregisterDisplayListener(displayListener)
        externalPresentation?.dismiss()
        externalPresentation = null
        depthPipeline.close()
        videoController.close()
        super.onDestroy()
    }
}
