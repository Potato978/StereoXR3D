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
import android.view.WindowManager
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
import com.stereoxr.depth3d.core.model.GlassesDisplayMode
import com.stereoxr.depth3d.core.model.SbsOutputMode
import com.stereoxr.depth3d.core.model.StereoInputFormat
import com.stereoxr.depth3d.core.model.StereoSettings
import com.stereoxr.depth3d.core.model.TelemetryState
import com.stereoxr.depth3d.core.model.VideoResumeEntry
import com.stereoxr.depth3d.core.perf.ThermalMonitor
import com.stereoxr.depth3d.depth.DepthPipelineController
import com.stereoxr.depth3d.depth.ModelCatalog
import com.stereoxr.depth3d.depth.ModelDownloader
import com.stereoxr.depth3d.gl.SbsPresentation
import com.stereoxr.depth3d.gl.StereoDibrRenderer
import com.stereoxr.depth3d.media.LocalLibraryRepository
import com.stereoxr.depth3d.media.LocalVideoItem
import com.stereoxr.depth3d.media.LocalVideoPlayerController
import com.stereoxr.depth3d.media.StereoFormatDetector
import com.stereoxr.depth3d.media.WebFrameCaptureController
import com.stereoxr.depth3d.ui.screens.MainScreen
import com.stereoxr.depth3d.ui.theme.StereoXRTheme
import com.stereoxr.depth3d.usb.XrealUsbController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var settingsRepository: SettingsRepository
    private lateinit var libraryRepository: LocalLibraryRepository
    private lateinit var thermalMonitor: ThermalMonitor
    private lateinit var modelDownloader: ModelDownloader
    private lateinit var depthPipeline: DepthPipelineController
    private lateinit var previewRenderer: StereoDibrRenderer
    private lateinit var webController: WebFrameCaptureController
    private lateinit var videoController: LocalVideoPlayerController
    private lateinit var xrealUsbController: XrealUsbController
    private lateinit var displayManager: DisplayManager

    private var externalPresentation: SbsPresentation? = null

    private val settingsState = MutableStateFlow(StereoSettings())
    private val telemetryState = MutableStateFlow(TelemetryState())
    private val recentStreamsState = MutableStateFlow<List<String>>(emptyList())
    private val continueWatchingState = MutableStateFlow<List<VideoResumeEntry>>(emptyList())
    private val deviceVideosState = MutableStateFlow<List<LocalVideoItem>>(emptyList())
    private var selectedMediaUri by mutableStateOf<Uri?>(null)
    private var modelDownloaded by mutableStateOf(false)
    private var hasVideoPermission by mutableStateOf(false)
    private var currentSourceName: String? = null

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            ScreenCaptureService.cropYFraction = settingsState.value.mirrorCropY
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

    private val videoPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasVideoPermission = granted
        if (granted) {
            refreshDeviceLibrary()
        }
    }

    private val mediaPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val mime = contentResolver.getType(uri).orEmpty()
            currentSourceName = uri.lastPathSegment ?: uri.toString()
            if (mime.startsWith("image/")) {
                handleStaticImage(uri)
            } else {
                openVideoWithResume(uri, currentSourceName ?: "Video")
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
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        settingsRepository = SettingsRepository(applicationContext)
        libraryRepository = LocalLibraryRepository(applicationContext)
        thermalMonitor = ThermalMonitor(applicationContext)
        modelDownloader = ModelDownloader(applicationContext)
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager

        hasVideoPermission = checkVideoLibraryPermission()
        if (hasVideoPermission) {
            refreshDeviceLibrary()
        }

        previewRenderer = StereoDibrRenderer(this) { fps ->
            telemetryState.update { it.copy(renderFps = fps) }
        }

        depthPipeline = DepthPipelineController(
            context = applicationContext,
            onColorReady = { colorFrame ->
                previewRenderer.submitColorFrame(colorFrame)
                externalPresentation?.submitColorFrame(colorFrame)
            },
            onDepthReady = { depthMap ->
                previewRenderer.submitDepthMap(depthMap)
                externalPresentation?.submitDepthMap(depthMap)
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
            },
            onVideoSizeDetected = { w, h ->
                applyDetectedFormat(currentSourceName, w, h)
            }
        )

        xrealUsbController = XrealUsbController(
            context = applicationContext,
            onStateChanged = { usbSnap ->
                telemetryState.update {
                    it.copy(
                        xrealUsbConnected = usbSnap.connected,
                        xrealUsbModelName = usbSnap.modelName,
                        xrealUsbStatus = usbSnap.statusMessage
                    )
                }
            },
            onPermissionNewlyGranted = {
                if (settingsState.value.autoFullSbsOnConnect) {
                    applyGlassesDisplayMode(GlassesDisplayMode.FULL_SBS)
                }
            }
        )
        xrealUsbController.start()

        ScreenCaptureService.frameListener = { frame ->
            depthPipeline.submitFrame(frame, settingsState.value)
        }

        lifecycleScope.launch {
            settingsRepository.settingsFlow.collect { loaded ->
                settingsState.value = loaded
                ScreenCaptureService.cropYFraction = loaded.mirrorCropY
                previewRenderer.updateSettings(loaded)
                externalPresentation?.updateSettings(loaded)
                modelDownloaded = ModelCatalog.isModelAvailable(applicationContext, loaded.modelId)
                depthPipeline.ensureConfigured(loaded)
            }
        }

        lifecycleScope.launch {
            settingsRepository.recentStreamsFlow.collect { list ->
                recentStreamsState.value = list
            }
        }

        lifecycleScope.launch {
            settingsRepository.continueWatchingFlow.collect { list ->
                continueWatchingState.value = list
            }
        }

        lifecycleScope.launch {
            ScreenCaptureService.isRunning.collect { running ->
                telemetryState.update { it.copy(isScreenCaptureRunning = running) }
            }
        }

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

                val pb = videoController.playbackState.value
                if (pb.currentMediaKey.isNotBlank() && pb.positionMs > 2_000L) {
                    settingsRepository.saveVideoResume(
                        mediaKey = pb.currentMediaKey,
                        title = currentSourceName ?: pb.currentMediaKey.substringAfterLast('/'),
                        positionMs = pb.positionMs,
                        durationMs = pb.durationMs,
                        format = settingsState.value.inputFormat
                    )
                }
                delay(2000L)
            }
        }

        displayManager.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        refreshExternalDisplay()

        setContent {
            StereoXRTheme {
                val settings by settingsState.collectAsState()
                val telemetry by telemetryState.collectAsState()
                val playback by videoController.playbackState.collectAsState()
                val recentStreams by recentStreamsState.collectAsState()
                val continueWatching by continueWatchingState.collectAsState()
                val deviceVideos by deviceVideosState.collectAsState()

                MainScreen(
                    settings = settings,
                    telemetry = telemetry,
                    playback = playback,
                    deviceVideos = deviceVideos,
                    continueWatching = continueWatching,
                    hasVideoPermission = hasVideoPermission,
                    recentStreams = recentStreams,
                    renderer = previewRenderer,
                    webController = webController,
                    videoController = videoController,
                    selectedMediaUri = selectedMediaUri,
                    isModelDownloaded = modelDownloaded,
                    onSettingsChange = { updated ->
                        settingsState.value = updated
                        ScreenCaptureService.cropYFraction = updated.mirrorCropY
                        previewRenderer.updateSettings(updated)
                        externalPresentation?.updateSettings(updated)
                        modelDownloaded = ModelCatalog.isModelAvailable(applicationContext, updated.modelId)
                        depthPipeline.ensureConfigured(updated)
                        lifecycleScope.launch { settingsRepository.save(updated) }
                        if (updated.inputFormat != StereoInputFormat.AUTO) {
                            previewRenderer.updateResolvedFormat(updated.inputFormat)
                            externalPresentation?.updateResolvedFormat(updated.inputFormat)
                            telemetryState.update { it.copy(detectedFormatLabel = updated.inputFormat.label) }
                        }
                    },
                    onSelectGlassesDisplayMode = { mode ->
                        applyGlassesDisplayMode(mode)
                    },
                    onToggleXrealUsbMode = { enable3d ->
                        val targetMode = if (enable3d) GlassesDisplayMode.HALF_SBS else GlassesDisplayMode.MONO_2D
                        applyGlassesDisplayMode(targetMode)
                    },
                    onRequestVideoPermission = { requestVideoLibraryPermission() },
                    onStartScreenCapture = { requestScreenCapture() },
                    onStopScreenCapture = { ScreenCaptureService.stop(this) },
                    onPickLocalMedia = {
                        mediaPickerLauncher.launch(arrayOf("video/*", "image/*"))
                    },
                    onOpenLibraryVideo = { item ->
                        currentSourceName = item.title
                        openVideoWithResume(item.uri, item.title)
                    },
                    onResumeEntry = { entry ->
                        val uri = Uri.parse(entry.mediaKey)
                        currentSourceName = entry.title
                        if (entry.mediaKey.startsWith("http://") || entry.mediaKey.startsWith("https://")) {
                            openNetworkStreamWithResume(entry.mediaKey)
                        } else {
                            openVideoWithResume(uri, entry.title)
                        }
                    },
                    onPlayNetworkStream = { url ->
                        openNetworkStreamWithResume(url)
                    },
                    onDownloadModel = { modelId -> triggerModelDownload(modelId) },
                    onRequestShizuku = { ShizukuHelper.requestPermissionIfNeeded() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        xrealUsbController.checkAndAutoPrompt()
        val granted = checkVideoLibraryPermission()
        if (granted && !hasVideoPermission) {
            hasVideoPermission = true
            refreshDeviceLibrary()
        }
    }

    private fun applyGlassesDisplayMode(mode: GlassesDisplayMode) {
        val enable3d = mode != GlassesDisplayMode.MONO_2D
        val outputMode = if (mode == GlassesDisplayMode.FULL_SBS) {
            SbsOutputMode.FULL_SBS
        } else {
            SbsOutputMode.HALF_SBS
        }
        val usbSnap = xrealUsbController.setDisplayMode(enable3d)
        val updated = settingsState.value.copy(
            glassesDisplayMode = mode,
            sbsOutputMode = outputMode,
            xrealUsb3dMode = enable3d
        )
        settingsState.value = updated
        previewRenderer.updateSettings(updated)
        externalPresentation?.updateSettings(updated)
        telemetryState.update {
            it.copy(
                xrealUsbConnected = usbSnap.connected,
                xrealUsbModelName = usbSnap.modelName,
                xrealUsbStatus = usbSnap.statusMessage,
                statusBanner = usbSnap.statusMessage
            )
        }
        lifecycleScope.launch { settingsRepository.save(updated) }
    }

    private fun checkVideoLibraryPermission(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestVideoLibraryPermission() {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        videoPermissionLauncher.launch(perm)
    }

    private fun refreshDeviceLibrary() {
        lifecycleScope.launch {
            deviceVideosState.value = libraryRepository.loadDeviceVideos()
        }
    }

    private fun openVideoWithResume(uri: Uri, title: String) {
        lifecycleScope.launch {
            val saved = settingsRepository.loadVideoResume(uri.toString())
            if (saved != null && saved.inputFormat != StereoInputFormat.AUTO) {
                val updated = settingsState.value.copy(inputFormat = saved.inputFormat)
                settingsState.value = updated
                previewRenderer.updateSettings(updated)
                externalPresentation?.updateSettings(updated)
            }
            selectedMediaUri = uri
            videoController.loadUri(uri, startPositionMs = saved?.positionMs ?: 0L)
            applyDetectedFormat(title, 0, 0)
            telemetryState.update { it.copy(statusBanner = "Playing: $title") }
        }
    }

    private fun openNetworkStreamWithResume(url: String) {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return
        currentSourceName = trimmed
        lifecycleScope.launch {
            settingsRepository.addRecentStreamUrl(trimmed)
            val saved = settingsRepository.loadVideoResume(trimmed)
            videoController.loadNetworkStream(trimmed, startPositionMs = saved?.positionMs ?: 0L)
            applyDetectedFormat(trimmed, 0, 0)
            telemetryState.update { it.copy(statusBanner = "Streaming: ${trimmed.take(48)}") }
        }
    }

    private fun applyDetectedFormat(sourceName: String?, width: Int, height: Int) {
        val detected = StereoFormatDetector.detect(sourceName, width, height)
        val aspectLabel = StereoFormatDetector.formatAspectLabel(width, height)
        if (settingsState.value.inputFormat == StereoInputFormat.AUTO) {
            previewRenderer.updateResolvedFormat(detected)
            externalPresentation?.updateResolvedFormat(detected)
        }
        val activeLabel = if (settingsState.value.inputFormat == StereoInputFormat.AUTO) {
            "Auto (${detected.label})"
        } else {
            settingsState.value.inputFormat.label
        }
        telemetryState.update {
            it.copy(
                detectedFormatLabel = activeLabel,
                videoAspectLabel = aspectLabel
            )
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
                applyDetectedFormat(uri.lastPathSegment, scaled.width, scaled.height)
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
                if (settingsState.value.autoFullSbsOnConnect) {
                    applyGlassesDisplayMode(GlassesDisplayMode.FULL_SBS)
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
        xrealUsbController.close()
        depthPipeline.close()
        videoController.close()
        super.onDestroy()
    }
}
