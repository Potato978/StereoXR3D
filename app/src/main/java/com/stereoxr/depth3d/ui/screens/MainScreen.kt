package com.stereoxr.depth3d.ui.screens

import android.net.Uri
import android.view.TextureView
import android.view.View
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.stereoxr.depth3d.capture.ShizukuHelper
import com.stereoxr.depth3d.core.model.AppMode
import com.stereoxr.depth3d.core.model.DepthModelId
import com.stereoxr.depth3d.core.model.StereoSettings
import com.stereoxr.depth3d.core.model.TelemetryState
import com.stereoxr.depth3d.gl.StereoDibrRenderer
import com.stereoxr.depth3d.media.LocalVideoPlayerController
import com.stereoxr.depth3d.media.PlaybackUiState
import com.stereoxr.depth3d.media.WebFrameCaptureController
import com.stereoxr.depth3d.ui.components.PerformanceHud
import com.stereoxr.depth3d.ui.components.StereoPreviewSurface
import com.stereoxr.depth3d.ui.components.TouchpadRemoteOverlay
import com.stereoxr.depth3d.ui.components.TuningBottomSheet
import com.stereoxr.depth3d.ui.theme.XrBackground
import com.stereoxr.depth3d.ui.theme.XrCyan
import com.stereoxr.depth3d.ui.theme.XrEmerald
import com.stereoxr.depth3d.ui.theme.XrOutline
import com.stereoxr.depth3d.ui.theme.XrRose
import com.stereoxr.depth3d.ui.theme.XrSurface
import com.stereoxr.depth3d.ui.theme.XrTextPrimary
import com.stereoxr.depth3d.ui.theme.XrTextSecondary

@Composable
fun MainScreen(
    settings: StereoSettings,
    telemetry: TelemetryState,
    playback: PlaybackUiState,
    recentStreams: List<String>,
    renderer: StereoDibrRenderer,
    webController: WebFrameCaptureController,
    videoController: LocalVideoPlayerController,
    selectedMediaUri: Uri?,
    isModelDownloaded: Boolean,
    onSettingsChange: (StereoSettings) -> Unit,
    onToggleXrealUsbMode: (Boolean) -> Unit,
    onStartScreenCapture: () -> Unit,
    onStopScreenCapture: () -> Unit,
    onPickLocalMedia: () -> Unit,
    onPlayNetworkStream: (String) -> Unit,
    onDownloadModel: (DepthModelId) -> Unit,
    onRequestShizuku: () -> Unit
) {
    var showTuningSheet by remember { mutableStateOf(false) }
    var showRemoteOverlay by remember { mutableStateOf(false) }
    var urlInput by remember(settings.lastBrowserUrl) { mutableStateOf(settings.lastBrowserUrl) }
    var streamUrlInput by remember { mutableStateOf("") }
    var customFullscreenView by remember { mutableStateOf<View?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(settings.activeMode, settings.targetFps) {
        when (settings.activeMode) {
            AppMode.BROWSER -> {
                videoController.stopCapture()
                webController.startCapture(settings.targetFps)
            }
            AppMode.LOCAL_PLAYER -> {
                webController.stopCapture()
                videoController.startCapture(settings.targetFps)
            }
            AppMode.SCREEN_CAPTURE -> {
                webController.stopCapture()
                videoController.stopCapture()
            }
        }
    }

    LaunchedEffect(selectedMediaUri) {
        if (selectedMediaUri != null) {
            videoController.loadUri(selectedMediaUri)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webController.stopCapture()
            videoController.stopCapture()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = XrBackground,
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { showTuningSheet = true },
                    containerColor = XrCyan,
                    contentColor = Color(0xFF04131E)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = "Live 3D Tuning")
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header & Mode Switcher
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "StereoXR 3D",
                            color = XrTextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (telemetry.isExternalDisplayConnected) {
                                "XR Glasses: ${telemetry.externalDisplayName}"
                            } else if (telemetry.xrealUsbConnected) {
                                "USB: ${telemetry.xrealUsbModelName}"
                            } else {
                                "No external XR display (Preview mode)"
                            },
                            color = if (telemetry.isExternalDisplayConnected || telemetry.xrealUsbConnected) {
                                XrEmerald
                            } else {
                                XrTextSecondary
                            },
                            fontSize = 11.sp
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { showRemoteOverlay = true }) {
                            Icon(
                                imageVector = Icons.Default.TouchApp,
                                contentDescription = "Open Touchpad Remote",
                                tint = XrCyan
                            )
                        }
                        IconButton(
                            onClick = {
                                onSettingsChange(settings.copy(showPerformanceHud = !settings.showPerformanceHud))
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Speed,
                                contentDescription = "Toggle Performance HUD",
                                tint = if (settings.showPerformanceHud) XrCyan else XrTextSecondary
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.activeMode == mode,
                            onClick = { onSettingsChange(settings.copy(activeMode = mode)) },
                            label = { Text(mode.label, fontSize = 12.sp) }
                        )
                    }
                }

                // Live Stereoscopic SBS Output Preview + Optional HUD Overlay
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .background(Color.Black, RoundedCornerShape(14.dp))
                        .border(1.dp, XrOutline, RoundedCornerShape(14.dp))
                ) {
                    StereoPreviewSurface(
                        renderer = renderer,
                        settings = settings,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (settings.showPerformanceHud || settings.showGlassInfoOverlay) {
                        PerformanceHud(
                            telemetry = telemetry,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                        )
                    }
                    Text(
                        text = "${telemetry.detectedFormatLabel} · ${settings.sbsOutputMode.label}",
                        color = Color(0xCCFFFFFF),
                        fontSize = 10.sp,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .background(Color(0x88000000), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                // Mode-specific Content Area
                when (settings.activeMode) {
                    AppMode.BROWSER -> {
                        BrowserModePanel(
                            urlInput = urlInput,
                            desktopMode = settings.desktopSiteMode,
                            customFullscreenView = customFullscreenView,
                            onUrlChange = { urlInput = it },
                            onLoadUrl = { targetUrl ->
                                val normalized = if (targetUrl.startsWith("http://") || targetUrl.startsWith("https://")) {
                                    targetUrl
                                } else {
                                    "https://$targetUrl"
                                }
                                urlInput = normalized
                                onSettingsChange(settings.copy(lastBrowserUrl = normalized))
                                webViewRef?.loadUrl(normalized)
                            },
                            onToggleDesktop = {
                                val next = !settings.desktopSiteMode
                                onSettingsChange(settings.copy(desktopSiteMode = next))
                                webController.setDesktopMode(next)
                            },
                            onCreateWebView = { view ->
                                webViewRef = view
                                webController.configure(
                                    webView = view,
                                    initialUrl = settings.lastBrowserUrl,
                                    enableDesktop = settings.desktopSiteMode
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    AppMode.SCREEN_CAPTURE -> {
                        ScreenCaptureModePanel(
                            settings = settings,
                            telemetry = telemetry,
                            onSettingsChange = onSettingsChange,
                            onStartCapture = onStartScreenCapture,
                            onStopCapture = onStopScreenCapture,
                            onRequestShizuku = onRequestShizuku,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    AppMode.LOCAL_PLAYER -> {
                        LocalPlayerModePanel(
                            selectedMediaUri = selectedMediaUri,
                            streamUrlInput = streamUrlInput,
                            recentStreams = recentStreams,
                            bypassNativeSbs = settings.bypassAiForNativeSbs,
                            videoController = videoController,
                            onStreamUrlChange = { streamUrlInput = it },
                            onPlayStream = { url ->
                                if (url.isNotBlank()) {
                                    onPlayNetworkStream(url)
                                }
                            },
                            onToggleBypass = {
                                onSettingsChange(settings.copy(bypassAiForNativeSbs = it))
                            },
                            onPickMedia = onPickLocalMedia,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                telemetry.statusBanner?.let { banner ->
                    Text(
                        text = banner,
                        color = XrTextSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(XrSurface, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        if (showRemoteOverlay) {
            TouchpadRemoteOverlay(
                playback = playback,
                showGlassInfo = settings.showGlassInfoOverlay,
                onTogglePlayPause = { videoController.togglePlayPause() },
                onSeekBy = { delta -> videoController.seekBy(delta) },
                onSeekTo = { target -> videoController.seekTo(target) },
                onToggleGlassInfo = {
                    onSettingsChange(settings.copy(showGlassInfoOverlay = !settings.showGlassInfoOverlay))
                },
                onClose = { showRemoteOverlay = false }
            )
        }
    }

    if (showTuningSheet) {
        TuningBottomSheet(
            settings = settings,
            telemetry = telemetry,
            isModelDownloaded = isModelDownloaded,
            onSettingsChange = onSettingsChange,
            onToggleXrealUsbMode = onToggleXrealUsbMode,
            onDownloadModel = onDownloadModel,
            onDismiss = { showTuningSheet = false }
        )
    }
}

@Composable
private fun BrowserModePanel(
    urlInput: String,
    desktopMode: Boolean,
    customFullscreenView: View?,
    onUrlChange: (String) -> Unit,
    onLoadUrl: (String) -> Unit,
    onToggleDesktop: () -> Unit,
    onCreateWebView: (WebView) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = urlInput,
                onValueChange = onUrlChange,
                singleLine = true,
                placeholder = { Text("https://www.youtube.com", fontSize = 12.sp) },
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = { onLoadUrl(urlInput) },
                colors = ButtonDefaults.buttonColors(containerColor = XrCyan)
            ) {
                Text("Go", fontSize = 12.sp)
            }
            IconButton(onClick = onToggleDesktop) {
                Icon(
                    imageVector = Icons.Default.DesktopWindows,
                    contentDescription = "Toggle Desktop Site",
                    tint = if (desktopMode) XrCyan else XrTextSecondary
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = urlInput.contains("youtube", ignoreCase = true),
                onClick = { onLoadUrl("https://www.youtube.com") },
                label = { Text("YouTube", fontSize = 11.sp) }
            )
            FilterChip(
                selected = urlInput.contains("crunchyroll", ignoreCase = true),
                onClick = { onLoadUrl("https://www.crunchyroll.com") },
                label = { Text("Crunchyroll", fontSize = 11.sp) }
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(XrSurface, RoundedCornerShape(12.dp))
                .border(1.dp, XrOutline, RoundedCornerShape(12.dp))
        ) {
            if (customFullscreenView != null) {
                AndroidView(factory = { customFullscreenView }, modifier = Modifier.fillMaxSize())
            } else {
                AndroidView(
                    factory = {
                        WebView(context).also(onCreateWebView)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun ScreenCaptureModePanel(
    settings: StereoSettings,
    telemetry: TelemetryState,
    onSettingsChange: (StereoSettings) -> Unit,
    onStartCapture: () -> Unit,
    onStopCapture: () -> Unit,
    onRequestShizuku: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(XrSurface, RoundedCornerShape(14.dp))
            .border(1.dp, XrOutline, RoundedCornerShape(14.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "System Screen Capture (MediaProjection)",
            color = XrTextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "Captures any app or game in real time and outputs Side-by-Side 3D to your XREAL glasses.",
            color = XrTextSecondary,
            fontSize = 12.sp
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(30, 60).forEach { fps ->
                FilterChip(
                    selected = settings.captureTargetFps == fps,
                    onClick = { onSettingsChange(settings.copy(captureTargetFps = fps)) },
                    label = { Text("$fps fps", fontSize = 12.sp) }
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val posLabel = when {
                settings.mirrorCropY < 0.25f -> "Top"
                settings.mirrorCropY > 0.75f -> "Bottom"
                else -> "Center"
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("16:9 Crop Position (before 3D)", color = XrTextPrimary, fontSize = 12.sp)
                Text(posLabel, color = XrCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            Slider(
                value = settings.mirrorCropY,
                onValueChange = { onSettingsChange(settings.copy(mirrorCropY = it)) },
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(thumbColor = XrCyan, activeTrackColor = XrCyan)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Top" to 0f, "Center" to 0.5f, "Bottom" to 1f).forEach { (label, frac) ->
                    FilterChip(
                        selected = kotlin.math.abs(settings.mirrorCropY - frac) < 0.1f,
                        onClick = { onSettingsChange(settings.copy(mirrorCropY = frac)) },
                        label = { Text(label, fontSize = 11.sp) }
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0x55182233), RoundedCornerShape(10.dp))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = ShizukuHelper.statusSummary(),
                color = if (telemetry.shizukuAvailable) XrEmerald else XrTextSecondary,
                fontSize = 12.sp
            )
            if (telemetry.shizukuAvailable && !ShizukuHelper.hasShizukuPermission()) {
                OutlinedButton(onClick = onRequestShizuku) {
                    Text("Authorize Shizuku", fontSize = 12.sp)
                }
            }
        }

        Spacer(Modifier.weight(1f))

        Button(
            onClick = if (telemetry.isScreenCaptureRunning) onStopCapture else onStartCapture,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (telemetry.isScreenCaptureRunning) XrRose else XrCyan
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = if (telemetry.isScreenCaptureRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                contentDescription = null
            )
            Text(
                text = if (telemetry.isScreenCaptureRunning) "Stop Screen Capture" else "Start Live Screen Capture",
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
}

@Composable
private fun LocalPlayerModePanel(
    selectedMediaUri: Uri?,
    streamUrlInput: String,
    recentStreams: List<String>,
    bypassNativeSbs: Boolean,
    videoController: LocalVideoPlayerController,
    onStreamUrlChange: (String) -> Unit,
    onPlayStream: (String) -> Unit,
    onToggleBypass: (Boolean) -> Unit,
    onPickMedia: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = streamUrlInput,
                onValueChange = onStreamUrlChange,
                singleLine = true,
                placeholder = { Text("HTTP/HTTPS/HLS/DASH/DLNA stream URL", fontSize = 11.sp) },
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = { onPlayStream(streamUrlInput) },
                colors = ButtonDefaults.buttonColors(containerColor = XrCyan)
            ) {
                Text("Play", fontSize = 12.sp)
            }
        }

        if (recentStreams.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                recentStreams.forEach { url ->
                    val label = url.substringAfterLast('/').take(22).ifBlank { url.take(22) }
                    FilterChip(
                        selected = false,
                        onClick = {
                            onStreamUrlChange(url)
                            onPlayStream(url)
                        },
                        label = { Text(label, fontSize = 10.sp) }
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onPickMedia,
                colors = ButtonDefaults.buttonColors(containerColor = XrCyan)
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null)
                Text("Open Video / Image", modifier = Modifier.padding(start = 6.dp), fontSize = 12.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Native SBS", color = XrTextSecondary, fontSize = 11.sp)
                Switch(
                    checked = bypassNativeSbs,
                    onCheckedChange = onToggleBypass
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(XrSurface, RoundedCornerShape(12.dp))
                .border(1.dp, XrOutline, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).also { tv ->
                        videoController.attachTextureView(tv)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            if (selectedMediaUri == null && streamUrlInput.isBlank()) {
                Text(
                    text = "Open a local video/image or paste a network stream URL above.",
                    color = XrTextSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }
}
