package com.stereoxr.depth3d.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stereoxr.depth3d.media.PlaybackUiState
import com.stereoxr.depth3d.ui.theme.XrCyan
import com.stereoxr.depth3d.ui.theme.XrOutline
import com.stereoxr.depth3d.ui.theme.XrTextPrimary
import com.stereoxr.depth3d.ui.theme.XrTextSecondary
import kotlin.math.abs

/**
 * Full-screen dark Phone-as-Touchpad remote designed for XREAL Air 2 / Air 2 Pro / One.
 * Supports:
 * - Single tap: Play/Pause
 * - Double-tap left/right edge or horizontal swipe: ±10s seek
 * - Long-press: Toggle quick info overlay on glasses
 * - Gentle dim/fade-out mode (keeps screen awake, wakes on first touch without unlocking)
 * - Precision scrubbing bar with speed readout (100% / 25% / 5%) when dragging vertically
 */
@Composable
fun TouchpadRemoteOverlay(
    playback: PlaybackUiState,
    showGlassInfo: Boolean,
    onTogglePlayPause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleGlassInfo: () -> Unit,
    onClose: () -> Unit
) {
    val view = LocalView.current
    var isDimmed by remember { mutableStateOf(false) }
    var feedbackBanner by remember { mutableStateOf("Tap: Play/Pause · Swipe/Double-tap: ±10s · Hold: Info") }
    var touchpadSize by remember { mutableStateOf(IntSize.Zero) }
    var scrubBarWidth by remember { mutableFloatStateOf(1f) }
    var dragAccumX by remember { mutableFloatStateOf(0f) }
    var scrubSpeedPercent by remember { mutableStateOf(100) }
    var verticalDragOffset by remember { mutableFloatStateOf(0f) }

    val contentAlpha by animateFloatAsState(
        targetValue = if (isDimmed) 0.06f else 1.0f,
        label = "remote_dim_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF020305))
            .pointerInput(isDimmed) {
                if (isDimmed) {
                    detectTapGestures(
                        onTap = {
                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            isDimmed = false
                        }
                    )
                }
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .alpha(contentAlpha)
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "XR Touchpad Remote",
                        color = XrTextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (showGlassInfo) "Glasses HUD: Visible" else "Glasses HUD: Hidden",
                        color = if (showGlassInfo) XrCyan else XrTextSecondary,
                        fontSize = 11.sp
                    )
                }
                Row {
                    IconButton(
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            isDimmed = true
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bedtime,
                            contentDescription = "Dim Phone Screen",
                            tint = XrCyan
                        )
                    }
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Remote",
                            tint = XrTextPrimary
                        )
                    }
                }
            }

            // Main Touchpad Surface
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(Color(0xFF0A0E16), RoundedCornerShape(22.dp))
                    .border(1.dp, XrOutline, RoundedCornerShape(22.dp))
                    .onSizeChanged { touchpadSize = it }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                onTogglePlayPause()
                                feedbackBanner = if (playback.isPlaying) "Paused" else "Playing"
                            },
                            onDoubleTap = { offset ->
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                val isRight = offset.x > touchpadSize.width * 0.5f
                                if (isRight) {
                                    onSeekBy(10_000L)
                                    feedbackBanner = "+10s"
                                } else {
                                    onSeekBy(-10_000L)
                                    feedbackBanner = "-10s"
                                }
                            },
                            onLongPress = {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                onToggleGlassInfo()
                                feedbackBanner = if (!showGlassInfo) "Glasses Info: ON" else "Glasses Info: OFF"
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { dragAccumX = 0f },
                            onHorizontalDrag = { _, dragAmount -> dragAccumX += dragAmount },
                            onDragEnd = {
                                if (abs(dragAccumX) > 65f) {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    if (dragAccumX > 0f) {
                                        onSeekBy(10_000L)
                                        feedbackBanner = "Swipe +10s"
                                    } else {
                                        onSeekBy(-10_000L)
                                        feedbackBanner = "Swipe -10s"
                                    }
                                }
                                dragAccumX = 0f
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = if (playback.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = XrCyan.copy(alpha = 0.7f),
                        modifier = Modifier.height(52.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = feedbackBanner,
                        color = XrTextSecondary,
                        fontSize = 13.sp
                    )
                }
            }

            // Quick Seek Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    onSeekBy(-10_000L)
                }) {
                    Icon(Icons.Default.Replay10, contentDescription = "Back 10s", tint = XrTextPrimary)
                }
                IconButton(onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    onTogglePlayPause()
                }) {
                    Icon(
                        if (playback.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = XrCyan
                    )
                }
                IconButton(onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    onSeekBy(10_000L)
                }) {
                    Icon(Icons.Default.Forward10, contentDescription = "Forward 10s", tint = XrTextPrimary)
                }
            }

            // Precision Scrubbing Bar (drag vertically above bar for 100% / 25% / 5% speed)
            val duration = playback.durationMs.coerceAtLeast(1L)
            val fraction = (playback.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatTimecode(playback.positionMs),
                        color = XrTextPrimary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "Scrub Speed: $scrubSpeedPercent%",
                        color = XrCyan,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = formatTimecode(playback.durationMs),
                        color = XrTextSecondary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .background(Color(0xFF141B29), RoundedCornerShape(10.dp))
                        .border(1.dp, XrOutline, RoundedCornerShape(10.dp))
                        .onSizeChanged { scrubBarWidth = it.width.toFloat().coerceAtLeast(1f) }
                        .pointerInput(duration) {
                            detectDragGestures(
                                onDragStart = {
                                    verticalDragOffset = 0f
                                    scrubSpeedPercent = 100
                                },
                                onDrag = { _, dragAmount ->
                                    verticalDragOffset += dragAmount.y
                                    val speed = when {
                                        verticalDragOffset < -160f -> 5
                                        verticalDragOffset < -70f -> 25
                                        else -> 100
                                    }
                                    if (speed != scrubSpeedPercent) {
                                        scrubSpeedPercent = speed
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    }
                                    val deltaFraction = (dragAmount.x / scrubBarWidth) * (speed / 100f)
                                    val deltaMs = (deltaFraction * duration).toLong()
                                    if (deltaMs != 0L) {
                                        onSeekBy(deltaMs)
                                    }
                                },
                                onDragEnd = {
                                    verticalDragOffset = 0f
                                    scrubSpeedPercent = 100
                                }
                            )
                        }
                        .pointerInput(duration) {
                            detectTapGestures { offset ->
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                val target = ((offset.x / scrubBarWidth).coerceIn(0f, 1f) * duration).toLong()
                                onSeekTo(target)
                            }
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(34.dp)
                            .background(XrCyan.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    )
                    Text(
                        text = "Drag sideways to scrub · Drag up for 25% / 5% precision",
                        color = XrTextSecondary,
                        fontSize = 10.sp,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        }

        if (isDimmed) {
            Text(
                text = "Screen dimmed · Tap anywhere to wake",
                color = Color(0x33FFFFFF),
                fontSize = 12.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp)
            )
        }
    }
}

private fun formatTimecode(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}
