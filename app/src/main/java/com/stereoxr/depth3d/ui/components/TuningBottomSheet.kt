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
        containerColor = Color(0xEE11161F),
        contentColor = XrTextPrimary,
        scrimColor = Color(0x66000000),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Spatial Tuning",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            // Section 1: Presets
            SectionCard(title = "Presets") {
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
            }

            // Section 2: 3D Effect
            SectionCard(title = "3D Effect") {
                LabeledSlider(
                    label = "Depth Intensity",
                    valueText = "${settings.depthStrengthPercent.toInt()}%",
                    value = settings.depthStrengthPercent,
                    range = 0f..200f,
                    onValueChange = {
                        onSettingsChange(settings.copy(depthStrengthPercent = it, activePresetName = "Custom"))
                    }
                )
                LabeledSlider(
                    label = "Convergence",
                    valueText = String.format(Locale.US, "%+.2f", settings.convergence),
                    value = settings.convergence,
                    range = -0.5f..0.5f,
                    onValueChange = {
                        onSettingsChange(settings.copy(convergence = it, activePresetName = "Custom"))
                    }
                )
                LabeledSlider(
                    label = "SBS / OU Shift",
                    valueText = String.format(Locale.US, "%+.3f", settings.stereoShift),
                    value = settings.stereoShift,
                    range = -0.15f..0.15f,
                    onValueChange = {
                        onSettingsChange(settings.copy(stereoShift = it, activePresetName = "Custom"))
                    }
                )
                LabeledSlider(
                    label = "EMA Smoothing",
                    valueText = String.format(Locale.US, "%.2f", settings.temporalSmoothing),
                    value = settings.temporalSmoothing,
                    range = 0f..0.95f,
                    onValueChange = {
                        onSettingsChange(settings.copy(temporalSmoothing = it, activePresetName = "Custom"))
                    }
                )
                LabeledSlider(
                    label = "Edge Fill",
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
                    Text("Invert Depth Map", fontSize = 13.sp)
                    Switch(
                        checked = settings.invertDepth,
                        onCheckedChange = { onSettingsChange(settings.copy(invertDepth = it)) }
                    )
                }
            }

            // Section 3: Stereo Format & XREAL Glasses
            SectionCard(title = "Stereo Format & Glasses") {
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SbsOutputMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.sbsOutputMode == mode,
                            onClick = { onSettingsChange(settings.copy(sbsOutputMode = mode)) },
                            label = { Text(mode.label, fontSize = 11.sp) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AspectRatioMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.aspectMode == mode,
                            onClick = { onSettingsChange(settings.copy(aspectMode = mode)) },
                            label = { Text(mode.label, fontSize = 11.sp) }
                        )
                    }
                }
                HorizontalDivider(color = XrOutline)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-switch to Full-SBS on connect", fontSize = 13.sp)
                        Text(
                            text = telemetry.xrealUsbStatus,
                            color = XrTextSecondary,
                            fontSize = 10.sp
                        )
                    }
                    Switch(
                        checked = settings.autoFullSbsOnConnect,
                        onCheckedChange = {
                            onSettingsChange(settings.copy(autoFullSbsOnConnect = it))
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("XREAL USB 3D Signal", fontSize = 13.sp)
                    Switch(
                        checked = settings.xrealUsb3dMode,
                        onCheckedChange = { onToggleXrealUsbMode(it) }
                    )
                }
            }

            // Section 4: AI Engine
            SectionCard(title = "AI Engine") {
                Text(
                    text = "Tip: Heuristic 3D (Fastest) needs no download; MiDaS v2.1 (Fast) runs smoother on CPU than DA-V2 (Quality).",
                    color = XrTextSecondary,
                    fontSize = 11.sp
                )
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
                            label = { Text("${model.shortName} (${model.speedTag})", fontSize = 11.sp) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isModelDownloaded) "Weights ready locally" else "Heuristic 3D (Fastest) active",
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(252, 392, 518).forEach { res ->
                        FilterChip(
                            selected = settings.inferenceResolution == res,
                            onClick = { onSettingsChange(settings.copy(inferenceResolution = res)) },
                            label = { Text("${res}px", fontSize = 11.sp) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 60).forEach { fps ->
                        FilterChip(
                            selected = settings.targetFps == fps,
                            onClick = { onSettingsChange(settings.copy(targetFps = fps)) },
                            label = { Text("$fps fps", fontSize = 11.sp) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0B0F17), RoundedCornerShape(18.dp))
            .border(1.dp, XrOutline, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            color = XrCyan,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
        content()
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
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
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
