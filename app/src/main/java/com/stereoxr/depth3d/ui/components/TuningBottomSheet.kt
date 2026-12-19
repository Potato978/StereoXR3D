package com.stereoxr.depth3d.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stereoxr.depth3d.core.model.AspectRatioMode
import com.stereoxr.depth3d.core.model.DepthModelId
import com.stereoxr.depth3d.core.model.HardwareDelegate
import com.stereoxr.depth3d.core.model.SbsOutputMode
import com.stereoxr.depth3d.core.model.StereoInputFormat
import com.stereoxr.depth3d.core.model.StereoPresets
import com.stereoxr.depth3d.core.model.StereoSettings
import com.stereoxr.depth3d.core.model.TelemetryState
import com.stereoxr.depth3d.ui.theme.XrCyan
import com.stereoxr.depth3d.ui.theme.XrEmerald
import com.stereoxr.depth3d.ui.theme.XrOutline
import com.stereoxr.depth3d.ui.theme.XrSurfaceGlass
import com.stereoxr.depth3d.ui.theme.XrTextPrimary
import com.stereoxr.depth3d.ui.theme.XrTextSecondary
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TuningBottomSheet(
    settings: StereoSettings,
    telemetry: TelemetryState,
    isModelDownloaded: Boolean,
    onSettingsChange: (StereoSettings) -> Unit,
    onToggleXrealUsbMode: (Boolean) -> Unit,
    onDownloadModel: (DepthModelId) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = XrSurfaceGlass,
        contentColor = XrTextPrimary,
        scrimColor = Color(0x55000000),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Live 3D & AI Tuning",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            // XREAL Air 2 / Air 2 Pro / One USB Mode Switching
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x66182233), RoundedCornerShape(12.dp))
                    .border(1.dp, XrOutline, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "XREAL Glasses USB 3D Mode",
                            color = XrTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = telemetry.xrealUsbModelName,
                            color = if (telemetry.xrealUsbConnected) XrEmerald else XrTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = settings.xrealUsb3dMode,
                        onCheckedChange = { enable3d ->
                            onToggleXrealUsbMode(enable3d)
                        }
                    )
                }
                Text(
                    text = telemetry.xrealUsbStatus,
                    color = XrTextSecondary,
                    fontSize = 11.sp
                )
            }

            // Quick Presets
            Text("Presets", color = XrTextSecondary, fontSize = 12.sp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StereoPresets.all.forEach { preset ->
                    FilterChip(
                        selected = settings.activePresetName == preset.name,
                        onClick = { onSettingsChange(preset.apply(settings)) },
                        label = { Text(preset.name, fontSize = 12.sp) }
                    )
                }
            }

            HorizontalDivider(color = XrOutline)

            // Input Format & Stereoscopic Output
            Text("Input Format & Output", color = XrCyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StereoInputFormat.entries.forEach { format ->
                    FilterChip(
                        selected = settings.inputFormat == format,
                        onClick = { onSettingsChange(settings.copy(inputFormat = format)) },
                        label = { Text(format.label, fontSize = 12.sp) }
                    )
                }
            }
            Text(
                text = "Active format: ${telemetry.detectedFormatLabel} · Aspect: ${telemetry.videoAspectLabel}",
                color = XrTextSecondary,
                fontSize = 11.sp
            )

            LabeledSlider(
                label = "3D Intensity / Separation",
                valueText = "${settings.depthStrengthPercent.toInt()}%",
                value = settings.depthStrengthPercent,
                range = 0f..200f,
                onValueChange = {
                    onSettingsChange(settings.copy(depthStrengthPercent = it, activePresetName = "Custom"))
                }
            )

            LabeledSlider(
                label = "Convergence (Zero-Parallax)",
                valueText = String.format(Locale.US, "%+.2f", settings.convergence),
                value = settings.convergence,
                range = -0.5f..0.5f,
                onValueChange = {
                    onSettingsChange(settings.copy(convergence = it, activePresetName = "Custom"))
                }
            )

            LabeledSlider(
                label = "SBS / OU Alignment Shift",
                valueText = String.format(Locale.US, "%+.3f", settings.stereoShift),
                value = settings.stereoShift,
                range = -0.15f..0.15f,
                onValueChange = {
                    onSettingsChange(settings.copy(stereoShift = it, activePresetName = "Custom"))
                }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Swap Eyes (L/R)", fontSize = 13.sp)
                Switch(
                    checked = settings.swapEyes,
                    onCheckedChange = { onSettingsChange(settings.copy(swapEyes = it)) }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Native SBS Bypass (Skip AI)", fontSize = 13.sp)
                Switch(
                    checked = settings.bypassAiForNativeSbs,
                    onCheckedChange = { onSettingsChange(settings.copy(bypassAiForNativeSbs = it)) }
                )
            }

            Text("Output Mode", color = XrTextSecondary, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SbsOutputMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.sbsOutputMode == mode,
                        onClick = { onSettingsChange(settings.copy(sbsOutputMode = mode)) },
                        label = { Text(mode.label, fontSize = 11.sp) }
                    )
                }
            }

            Text("Aspect Ratio Lock", color = XrTextSecondary, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AspectRatioMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.aspectMode == mode,
                        onClick = { onSettingsChange(settings.copy(aspectMode = mode)) },
                        label = { Text(mode.label, fontSize = 12.sp) }
                    )
                }
            }

            HorizontalDivider(color = XrOutline)

            // AI Depth Engine
            Text("AI Depth Engine", color = XrCyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DepthModelId.entries.forEach { model ->
                    FilterChip(
                        selected = settings.modelId == model,
                        onClick = {
                            onSettingsChange(
                                settings.copy(
                                    modelId = model,
                                    inferenceResolution = model.defaultInputSize,
                                    activePresetName = "Custom"
                                )
                            )
                        },
                        label = { Text(model.shortName, fontSize = 12.sp) }
                    )
                }
            }

            // Runtime Model Download Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x66182233), RoundedCornerShape(12.dp))
                    .border(1.dp, XrOutline, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isModelDownloaded) "Weights ready locally" else "Weights not downloaded (Fallback active)",
                        color = if (isModelDownloaded) XrEmerald else XrTextSecondary,
                        fontSize = 12.sp
                    )
                    Button(
                        onClick = { onDownloadModel(settings.modelId) },
                        colors = ButtonDefaults.buttonColors(containerColor = XrCyan)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null)
                        Spacer(Modifier.padding(start = 4.dp))
                        Text(if (isModelDownloaded) "Re-download" else "Download", fontSize = 12.sp)
                    }
                }
                if (telemetry.modelDownloadProgress > 0f && telemetry.modelDownloadProgress < 1f) {
                    LinearProgressIndicator(
                        progress = { telemetry.modelDownloadProgress },
                        modifier = Modifier.fillMaxWidth(),
                        color = XrCyan
                    )
                }
                Text(
                    text = telemetry.modelDownloadStatus,
                    color = XrTextSecondary,
                    fontSize = 11.sp
                )
            }

            Text("Hardware Acceleration Delegate", color = XrTextSecondary, fontSize = 12.sp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HardwareDelegate.entries.forEach { del ->
                    FilterChip(
                        selected = settings.delegate == del,
                        onClick = { onSettingsChange(settings.copy(delegate = del)) },
                        label = { Text(del.label, fontSize = 11.sp) }
                    )
                }
            }

            Text("Target Inference FPS", color = XrTextSecondary, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 30, 60).forEach { fps ->
                    FilterChip(
                        selected = settings.targetFps == fps,
                        onClick = { onSettingsChange(settings.copy(targetFps = fps)) },
                        label = { Text("$fps fps", fontSize = 12.sp) }
                    )
                }
            }

            Text("Inference Resolution (DA-V2 snaps to 14px patches; MiDaS fixed 256px)", color = XrTextSecondary, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(252, 392, 518).forEach { res ->
                    FilterChip(
                        selected = settings.inferenceResolution == res,
                        onClick = { onSettingsChange(settings.copy(inferenceResolution = res)) },
                        label = { Text("${res}px", fontSize = 12.sp) }
                    )
                }
            }

            LabeledSlider(
                label = "Temporal Smoothing (EMA)",
                valueText = String.format(Locale.US, "%.2f", settings.temporalSmoothing),
                value = settings.temporalSmoothing,
                range = 0f..0.95f,
                onValueChange = {
                    onSettingsChange(settings.copy(temporalSmoothing = it, activePresetName = "Custom"))
                }
            )

            LabeledSlider(
                label = "Edge Blur / Hole-Fill",
                valueText = String.format(Locale.US, "%.2f", settings.edgeBlurStrength),
                value = settings.edgeBlurStrength,
                range = 0f..1f,
                onValueChange = {
                    onSettingsChange(settings.copy(edgeBlurStrength = it, activePresetName = "Custom"))
                }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Invert Depth Map", fontSize = 13.sp)
                Switch(
                    checked = settings.invertDepth,
                    onCheckedChange = { onSettingsChange(settings.copy(invertDepth = it)) }
                )
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, fontSize = 13.sp, color = XrTextPrimary)
            Text(valueText, fontSize = 12.sp, color = XrCyan, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = XrCyan,
                activeTrackColor = XrCyan
            )
        )
    }
}
