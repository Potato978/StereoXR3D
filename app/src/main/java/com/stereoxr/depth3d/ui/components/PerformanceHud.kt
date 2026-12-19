package com.stereoxr.depth3d.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stereoxr.depth3d.core.model.TelemetryState
import com.stereoxr.depth3d.ui.theme.XrAmber
import com.stereoxr.depth3d.ui.theme.XrCyan
import com.stereoxr.depth3d.ui.theme.XrEmerald
import com.stereoxr.depth3d.ui.theme.XrOutline
import com.stereoxr.depth3d.ui.theme.XrRose
import com.stereoxr.depth3d.ui.theme.XrSurfaceGlass
import com.stereoxr.depth3d.ui.theme.XrTextPrimary
import com.stereoxr.depth3d.ui.theme.XrTextSecondary
import java.util.Locale

@Composable
fun PerformanceHud(
    telemetry: TelemetryState,
    modifier: Modifier = Modifier
) {
    val thermalColor = when {
        telemetry.thermalLevel >= 4 -> XrRose
        telemetry.thermalLevel >= 2 -> XrAmber
        else -> XrEmerald
    }

    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(XrSurfaceGlass)
            .border(1.dp, XrOutline, shape)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HudMetric("FPS", String.format(Locale.US, "%.1f", telemetry.renderFps), XrCyan)
            HudMetric("AI", String.format(Locale.US, "%.1f ms", telemetry.inferenceTimeMs), XrTextPrimary)
            HudMetric("THERM", telemetry.thermalStatusLabel, thermalColor)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${telemetry.activeDelegateLabel} · ${telemetry.activeModelLabel}",
                color = XrTextSecondary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
            if (telemetry.isExternalDisplayConnected) {
                Text(
                    text = "● XR OUT",
                    color = XrEmerald,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
private fun HudMetric(label: String, value: String, valueColor: Color) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = XrTextSecondary,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace
        )
    }
}
