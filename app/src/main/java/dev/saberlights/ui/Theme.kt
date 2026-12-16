package dev.saberlights.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Colores de los sables: rojo y azul sobre fondo oscuro. */
val SaberRed = Color(0xFFFF3B4E)
val SaberBlue = Color(0xFF3B9CFF)

private val Scheme = darkColorScheme(
    primary = SaberBlue,
    onPrimary = Color.White,
    secondary = SaberRed,
    onSecondary = Color.White,
    background = Color(0xFF0B0D14),
    onBackground = Color(0xFFE8EAF2),
    surface = Color(0xFF151925),
    onSurface = Color(0xFFE8EAF2),
    surfaceVariant = Color(0xFF1E2333),
    onSurfaceVariant = Color(0xFFA9B0C4),
    error = Color(0xFFFF6B6B),
)

@Composable
fun SaberLightsTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}
