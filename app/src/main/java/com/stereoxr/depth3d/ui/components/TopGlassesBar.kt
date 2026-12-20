package com.stereoxr.depth3d.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stereoxr.depth3d.core.model.GlassesDisplayMode
import com.stereoxr.depth3d.core.model.TelemetryState
import com.stereoxr.depth3d.ui.theme.XrCyan
import com.stereoxr.depth3d.ui.theme.XrEmerald
import com.stereoxr.depth3d.ui.theme.XrOutline
import com.stereoxr.depth3d.ui.theme.XrTextPrimary
import com.stereoxr.depth3d.ui.theme.XrTextSecondary

/**
 * Persistent top Spatial Cinema glasses bar:
 * - Shows exact detected glasses name + live connection indicator dot
 * - Segmented 2D | H-SBS | F-SBS mode pills (triggers USB permission automatically if needed)
 * - Compact HUD toggle
 */
@Composable
fun TopGlassesBar(
    telemetry: TelemetryState,
    activeDisplayMode: GlassesDisplayMode,
    hudVisible: Boolean,
    onSelectDisplayMode: (GlassesDisplayMode) -> Unit,
    onToggleHud: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isConnected = telemetry.isExternalDisplayConnected || telemetry.xrealUsbConnected
    val labelText = when {
        telemetry.xrealUsbConnected -> telemetry.xrealUsbModelName
        telemetry.isExternalDisplayConnected -> telemetry.externalDisplayName
        else -> "No Glasses"
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF11161F))
            .border(1.dp, XrOutline, RoundedCornerShape(18.dp))
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Status dot + glasses name
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (isConnected) XrEmerald else Color(0xFF475569))
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = labelText,
                color = if (isConnected) XrTextPrimary else XrTextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Segmented 2D | H-SBS | F-SBS pills
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF07090D))
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            GlassesDisplayMode.entries.forEach { mode ->
                val selected = activeDisplayMode == mode
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) XrCyan else Color.Transparent)
                        .clickable { onSelectDisplayMode(mode) }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.label,
                        color = if (selected) Color(0xFF04131E) else XrTextSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        // Compact HUD toggle
        IconButton(
            onClick = onToggleHud,
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Speed,
                contentDescription = "Toggle HUD",
                tint = if (hudVisible) XrCyan else XrTextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
