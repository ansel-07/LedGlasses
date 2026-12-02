package dev.ledglasses.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val LedBlue = Color(0xFF5B8CFF)
val LedOff = Color(0xFF1A2030)

private val colors = darkColorScheme(
    primary = LedBlue,
    onPrimary = Color(0xFF041A4D),
    primaryContainer = Color(0xFF1D3A78),
    onPrimaryContainer = Color(0xFFDCE4FF),
    secondary = Color(0xFF9DB7F5),
    onSecondary = Color(0xFF0E2350),
    secondaryContainer = Color(0xFF243150),
    onSecondaryContainer = Color(0xFFDCE4FF),
    tertiary = Color(0xFF7FD8C6),
    background = Color(0xFF0A0D13),
    onBackground = Color(0xFFE2E5EE),
    surface = Color(0xFF0A0D13),
    onSurface = Color(0xFFE2E5EE),
    surfaceVariant = Color(0xFF1B2130),
    onSurfaceVariant = Color(0xFFB2B9C9),
    surfaceContainerLowest = Color(0xFF070A0F),
    surfaceContainerLow = Color(0xFF0F131B),
    surfaceContainer = Color(0xFF131824),
    surfaceContainerHigh = Color(0xFF192030),
    surfaceContainerHighest = Color(0xFF20283A),
    outline = Color(0xFF3A4356),
    outlineVariant = Color(0xFF262E3F),
    error = Color(0xFFFFB4AB),
)

@Composable
fun LedGlassesTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
