package com.stereoxr.depth3d.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val XrBackground = Color(0xFF07090D)
val XrSurface = Color(0xFF10151E)
val XrSurfaceGlass = Color(0xCC121926)
val XrOutline = Color(0x337DD3FC)
val XrCyan = Color(0xFF38BDF8)
val XrIndigo = Color(0xFF818CF8)
val XrEmerald = Color(0xFF34D399)
val XrAmber = Color(0xFFFBBF24)
val XrRose = Color(0xFFFB7185)
val XrTextPrimary = Color(0xFFE5EDF7)
val XrTextSecondary = Color(0xFF94A3B8)

private val StereoXrColorScheme = darkColorScheme(
    primary = XrCyan,
    onPrimary = Color(0xFF04131E),
    secondary = XrIndigo,
    onSecondary = Color(0xFF0B0E24),
    tertiary = XrEmerald,
    background = XrBackground,
    onBackground = XrTextPrimary,
    surface = XrSurface,
    onSurface = XrTextPrimary,
    surfaceVariant = Color(0xFF182233),
    onSurfaceVariant = XrTextSecondary,
    outline = XrOutline,
    error = XrRose
)

@Composable
fun StereoXRTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = StereoXrColorScheme,
        typography = Typography(),
        content = content
    )
}
