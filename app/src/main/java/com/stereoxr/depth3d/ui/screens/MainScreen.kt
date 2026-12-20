package com.stereoxr.depth3d.ui.screens

import android.net.Uri
import android.view.TextureView
import android.view.View
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.stereoxr.depth3d.capture.ShizukuHelper
import com.stereoxr.depth3d.core.model.AppMode
import com.stereoxr.depth3d.core.model.DepthModelId
import com.stereoxr.depth3d.core.model.GlassesDisplayMode
import com.stereoxr.depth3d.core.model.StereoSettings
import com.stereoxr.depth3d.core.model.TelemetryState
import com.stereoxr.depth3d.core.model.VideoResumeEntry
import com.stereoxr.depth3d.gl.StereoDibrRenderer
import com.stereoxr.depth3d.media.LocalVideoItem
import com.stereoxr.depth3d.media.LocalVideoPlayerController
import com.stereoxr.depth3d.media.PlaybackUiState
import com.stereoxr.depth3d.media.WebFrameCaptureController
import com.stereoxr.depth3d.ui.components.PerformanceHud
import com.stereoxr.depth3d.ui.components.StereoPreviewSurface
import com.stereoxr.depth3d.ui.components.TopGlassesBar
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
import kotlin.math.abs

@Composable
fun MainScreen(
    settings: StereoSettings,
    telemetry: TelemetryState,
    playback: PlaybackUiState,
    deviceVideos: List<LocalVideoItem>,
    continueWatching: List<VideoResumeEntry>,
    hasVideoPermission: Boolean,
    recentStreams: List<String>,
    renderer: StereoDibrRenderer,
    webController: WebFrameCaptureController,
    videoController: LocalVideoPlayerController,
    selectedMediaUri: Uri?,
    isModelDownloaded: Boolean,
    onSettingsChange: (StereoSettings) -> Unit,
    onSelectGlassesDisplayMode: (GlassesDisplayMode) -> Unit,
    onToggleXrealUsbMode: (Boolean) -> Unit,
    onRequestVideoPermission: () -> Unit,
    onStartScreenCapture: () -> Unit,
    onStopScreenCapture: () -> Unit,
    onPickLocalMedia: () -> Unit,
    onOpenLibraryVideo: (LocalVideoItem) -> Unit,
    onResumeEntry: (VideoResumeEntry) -> Unit,
    onPlayNetworkStream: (String) -> Unit,
    onDownloadModel: (DepthModelId) -> Unit,
    onRequestShizuku: () -> Unit
) {
    var showTuningSheet by remember { mutableStateOf(false) }
    var urlInput by remember(settings.lastBrowserUrl) { mutableStateOf(settings.lastBrowserUrl) }
    var streamUrlInput by remember { mutableStateOf("") }
    var customFullscreenView by remember { mutableStateOf<View?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(settings.activeMode, settings.targetFps) {
        when (settings.activeMode) {
            AppMode.STREAM -> {
                videoController.stopCapture()
                webController.startCapture(settings.targetFps)
            }
            AppMode.LIBRARY -> {
                webController.stopCapture()
                videoController.startCapture(settings.targetFps)
            }
            AppMode.MIRROR, AppMode.REMOTE -> {
                webController.stopCapture()
            }
        }
    }

    LaunchedEffect(selectedMediaUri) {
        if (selectedMediaUri != null) {
            videoController.startCapture(settings.targetFps)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webController.stopCapture()
            videoController.stopCapture()
        }
    }

    Scaffold(
        containerColor = XrBackground,
        floatingActionButton = {
            if (settings.activeMode != AppMode.REMOTE) {
                FloatingActionButton(
                    onClick = { showTuningSheet = true },
                    containerColor = XrCyan,
                    contentColor = Color(0xFF04131E),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = "Spatial Tuning")
                }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = Color(0xFF0C1018),
                tonalElevation = 0.dp
            ) {
                val navItems = listOf(
                    Triple(AppMode.LIBRARY, "Library", Icons.Default.VideoLibrary),
                    Triple(AppMode.STREAM, "Stream", Icons.Default.Language),
                    Triple(AppMode.MIRROR, "Mirror", Icons.Default.Cast),
                    Triple(AppMode.REMOTE, "Remote", Icons.Default.TouchApp)
                )
                navItems.forEach { (mode, label, icon) ->
                    NavigationBarItem(
                        selected = settings.activeMode == mode,
                        onClick = { onSettingsChange(settings.copy(activeMode = mode)) },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = XrCyan,
                            selectedTextColor = XrCyan,
                            unselectedIconColor = XrTextSecondary,
                            unselectedTextColor = XrTextSecondary,
                            indicatorColor = Color(0x2238BDF8)
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        if (settings.activeMode == AppMode.REMOTE) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                TouchpadRemoteOverlay(
                    playback = playback,
                    showGlassInfo = settings.showGlassInfoOverlay,
                    onTogglePlayPause = { videoController.togglePlayPause() },
                    onSeekBy = { delta -> videoController.seekBy(delta) },
                    onSeekTo = { target -> videoController.seekTo(target) },
                    onToggleGlassInfo = {
                        onSettingsChange(settings.copy(showGlassInfoOverlay = !settings.showGlassInfoOverlay))
                    },
                    onClose = { onSettingsChange(settings.copy(activeMode = AppMode.LIBRARY)) }
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TopGlassesBar(
                    telemetry = telemetry,
                    activeDisplayMode = settings.glassesDisplayMode,
                    hudVisible = settings.showPerformanceHud,
                    onSelectDisplayMode = onSelectGlassesDisplayMode,
                    onToggleHud = {
                        onSettingsChange(settings.copy(showPerformanceHud = !settings.showPerformanceHud))
                    }
                )

                // Compact live SBS preview strip
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black)
                        .border(1.dp, XrOutline, RoundedCornerShape(18.dp))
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
                        text = "${telemetry.detectedFormatLabel} · ${settings.sbsOutputMode.shortLabel}",
                        color = Color(0xDDFFFFFF),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .background(Color(0x99000000), RoundedCornerShape(8.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }

                // Tab Body
                when (settings.activeMode) {
                    AppMode.LIBRARY -> LibraryTabContent(
                        deviceVideos = deviceVideos,
                        continueWatching = continueWatching,
                        hasVideoPermission = hasVideoPermission,
                        videoController = videoController,
                        onRequestPermission = onRequestVideoPermission,
                        onPickFile = onPickLocalMedia,
                        onOpenVideo = onOpenLibraryVideo,
                        onResumeEntry = onResumeEntry,
                        modifier = Modifier.weight(1f)
                    )

                    AppMode.STREAM -> StreamTabContent(
                        urlInput = urlInput,
                        streamUrlInput = streamUrlInput,
                        recentStreams = recentStreams,
                        desktopMode = settings.desktopSiteMode,
                        customFullscreenView = customFullscreenView,
                        onUrlChange = { urlInput = it },
                        onStreamUrlChange = { streamUrlInput = it },
                        onPlayStream = { url ->
                            if (url.isNotBlank()) onPlayNetworkStream(url)
                        },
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
                        onClearCookies = { webController.clearCookiesAndSiteData() },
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

                    AppMode.MIRROR -> MirrorTabContent(
                        settings = settings,
                        telemetry = telemetry,
                        onSettingsChange = onSettingsChange,
                        onStartCapture = onStartScreenCapture,
                        onStopCapture = onStopScreenCapture,
                        onRequestShizuku = onRequestShizuku,
                        modifier = Modifier.weight(1f)
                    )

                    AppMode.REMOTE -> Unit
                }

                telemetry.statusBanner?.let { banner ->
                    Text(
                        text = banner,
                        color = XrTextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF11161F))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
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
private fun LibraryTabContent(
    deviceVideos: List<LocalVideoItem>,
    continueWatching: List<VideoResumeEntry>,
    hasVideoPermission: Boolean,
    videoController: LocalVideoPlayerController,
    onRequestPermission: () -> Unit,
    onPickFile: () -> Unit,
    onOpenVideo: (LocalVideoItem) -> Unit,
    onResumeEntry: (VideoResumeEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Hidden/compact TextureView surface keeping ExoPlayer video frames flowing
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
        ) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).also { tv -> videoController.attachTextureView(tv) }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Media Library",
                color = XrTextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Button(
                onClick = onPickFile,
                colors = ButtonDefaults.buttonColors(containerColor = XrCyan),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Browse Files", fontSize = 12.sp)
            }
        }

        if (continueWatching.isNotEmpty()) {
            Text(
                text = "Continue Watching",
                color = XrCyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                continueWatching.forEach { entry ->
                    Column(
                        modifier = Modifier
                            .width(170.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF11161F))
                            .border(1.dp, XrOutline, RoundedCornerShape(16.dp))
                            .clickable { onResumeEntry(entry) }
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = entry.title,
                            color = XrTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        LinearProgressIndicator(
                            progress = { entry.progressFraction },
                            modifier = Modifier.fillMaxWidth(),
                            color = XrCyan,
                            trackColor = Color(0xFF1E293B)
                        )
                        FormatBadge(label = entry.inputFormat.label)
                    }
                }
            }
        }

        if (!hasVideoPermission) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF11161F))
                    .border(1.dp, XrOutline, RoundedCornerShape(18.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Allow Video Library Access",
                    color = XrTextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Scan local movies & SBS/OU clips automatically, or tap Browse Files above anytime.",
                    color = XrTextSecondary,
                    fontSize = 12.sp
                )
                OutlinedButton(onClick = onRequestPermission) {
                    Text("Grant Permission", fontSize = 12.sp)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(deviceVideos, key = { it.uri.toString() }) { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF11161F))
                        .border(1.dp, XrOutline, RoundedCornerShape(16.dp))
                        .clickable { onOpenVideo(item) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = item.title,
                            color = XrTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${item.width}x${item.height} · ${formatDuration(item.durationMs)}",
                            color = XrTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    FormatBadge(label = item.detectedFormat.label)
                }
            }
        }
    }
}

@Composable
private fun StreamTabContent(
    urlInput: String,
    streamUrlInput: String,
    recentStreams: List<String>,
    desktopMode: Boolean,
    customFullscreenView: View?,
    onUrlChange: (String) -> Unit,
    onStreamUrlChange: (String) -> Unit,
    onPlayStream: (String) -> Unit,
    onLoadUrl: (String) -> Unit,
    onToggleDesktop: () -> Unit,
    onClearCookies: () -> Unit,
    onCreateWebView: (WebView) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Direct network stream bar (HTTP/HTTPS/DLNA/SMB)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = streamUrlInput,
                onValueChange = onStreamUrlChange,
                singleLine = true,
                placeholder = { Text("Direct stream URL (HTTP/HLS/DASH/DLNA)", fontSize = 11.sp) },
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = { onPlayStream(streamUrlInput) },
                colors = ButtonDefaults.buttonColors(containerColor = XrCyan),
                shape = RoundedCornerShape(12.dp)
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
                    val label = url.substringAfterLast('/').take(20).ifBlank { url.take(20) }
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

        // Built-in WebView toolbar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = urlInput,
                onValueChange = onUrlChange,
                singleLine = true,
                placeholder = { Text("https://www.youtube.com", fontSize = 11.sp) },
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onToggleDesktop) {
                Icon(
                    imageVector = Icons.Default.DesktopWindows,
                    contentDescription = "Desktop Site",
                    tint = if (desktopMode) XrCyan else XrTextSecondary
                )
            }
            IconButton(onClick = onClearCookies) {
                Icon(
                    imageVector = Icons.Default.DeleteSweep,
                    contentDescription = "Clear Cookies & Site Data",
                    tint = XrRose
                )
            }
            Button(
                onClick = { onLoadUrl(urlInput) },
                colors = ButtonDefaults.buttonColors(containerColor = XrCyan),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Go", fontSize = 11.sp)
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
                .clip(RoundedCornerShape(16.dp))
                .background(XrSurface)
                .border(1.dp, XrOutline, RoundedCornerShape(16.dp))
        ) {
            if (customFullscreenView != null) {
                AndroidView(factory = { customFullscreenView }, modifier = Modifier.fillMaxSize())
            } else {
                AndroidView(
                    factory = { WebView(context).also(onCreateWebView) },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun MirrorTabContent(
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
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF11161F))
            .border(1.dp, XrOutline, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Mirror Mode (16:9 Pre-Crop → 3D)",
            color = XrTextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Crops your phone screen to exact 16:9 before AI depth so your XREAL Air 2 fills 100% edge-to-edge.",
            color = XrTextSecondary,
            fontSize = 12.sp
        )

        // Visual 16:9 Crop Position strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(46.dp)
                    .height(92.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF07090D))
                    .border(1.dp, XrOutline, RoundedCornerShape(8.dp))
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    val topWeight = settings.mirrorCropY.coerceIn(0.01f, 0.99f)
                    val bottomWeight = (1f - topWeight).coerceIn(0.01f, 0.99f)
                    Spacer(Modifier.weight(topWeight))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.32f)
                            .background(XrCyan.copy(alpha = 0.45f))
                            .border(1.dp, XrCyan)
                    )
                    Spacer(Modifier.weight(bottomWeight))
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Crop Position", color = XrTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Slider(
                    value = settings.mirrorCropY,
                    onValueChange = { onSettingsChange(settings.copy(mirrorCropY = it)) },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(thumbColor = XrCyan, activeTrackColor = XrCyan)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Top" to 0f, "Center" to 0.5f, "Bottom" to 1f).forEach { (label, frac) ->
                        FilterChip(
                            selected = abs(settings.mirrorCropY - frac) < 0.1f,
                            onClick = { onSettingsChange(settings.copy(mirrorCropY = frac)) },
                            label = { Text(label, fontSize = 11.sp) }
                        )
                    }
                }
            }
        }

        // Capture FPS + Shizuku badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(30, 60).forEach { fps ->
                FilterChip(
                    selected = settings.captureTargetFps == fps,
                    onClick = { onSettingsChange(settings.copy(captureTargetFps = fps)) },
                    label = { Text("$fps fps", fontSize = 12.sp) }
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = if (telemetry.shizukuAvailable) "Shizuku ON" else "Standard Cast",
                color = if (telemetry.shizukuAvailable) XrEmerald else XrTextSecondary,
                fontSize = 11.sp
            )
        }
        if (telemetry.shizukuAvailable && !ShizukuHelper.hasShizukuPermission()) {
            OutlinedButton(onClick = onRequestShizuku) {
                Text("Authorize Shizuku", fontSize = 12.sp)
            }
        }

        Spacer(Modifier.weight(1f))

        Button(
            onClick = if (telemetry.isScreenCaptureRunning) onStopCapture else onStartCapture,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (telemetry.isScreenCaptureRunning) XrRose else XrCyan
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Icon(
                imageVector = if (telemetry.isScreenCaptureRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                contentDescription = null
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (telemetry.isScreenCaptureRunning) "Stop Mirror Mode" else "Start Mirror Mode",
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun FormatBadge(label: String) {
    Text(
        text = label,
        color = XrCyan,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0x2238BDF8))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return if (min >= 60L) {
        String.format("%d:%02d:%02d", min / 60L, min % 60L, sec)
    } else {
        String.format("%02d:%02d", min, sec)
    }
}
