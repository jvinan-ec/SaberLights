package dev.saberlights.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Colores de los sables: rojo y azul sobre fondo oscuro. */
val SaberRed = Color(0xFFFF3B4E)
val SaberBlue = Color(0xFF3B9CFF)

/**
 * Tema del prototipo nuevo de Jonathan: negro casi puro, bloques oscuros
 * separados por líneas finas y verde menta como único acento. Nada del
 * azul marino «cristal» anterior.
 */
private val Scheme = darkColorScheme(
    primary = Color(0xFF7CF2B0),
    onPrimary = Color(0xFF06281A),
    primaryContainer = Color(0xFF173B2A),
    onPrimaryContainer = Color(0xFFD9FFE8),
    secondary = Color(0xFF7CF2B0),
    onSecondary = Color(0xFF06281A),
    secondaryContainer = Color(0xFF173B2A),
    onSecondaryContainer = Color(0xFFB7FFD2),
    tertiary = Color(0xFF55D6E8),
    onTertiary = Color(0xFF062A33),
    tertiaryContainer = Color(0xFF17333B),
    onTertiaryContainer = Color(0xFFC9F4FF),
    background = Color(0xFF0B0D10),
    onBackground = Color(0xFFF2F4F5),
    surface = Color(0xFF111318),
    onSurface = Color(0xFFF2F4F5),
    surfaceVariant = Color(0xFF1B1E24),
    onSurfaceVariant = Color(0xFF9AA1AA),
    outline = Color(0xFF2A2F37),
    outlineVariant = Color(0xFF1E2228),
    surfaceContainerLowest = Color(0xFF0B0D10),
    surfaceContainerLow = Color(0xFF0E1013),
    surfaceContainer = Color(0xFF14171C),
    surfaceContainerHigh = Color(0xFF171A1F),
    surfaceContainerHighest = Color(0xFF20242B),
    surfaceBright = Color(0xFF262B33),
    surfaceDim = Color(0xFF0B0D10),
    inverseSurface = Color(0xFFF2F4F5),
    inverseOnSurface = Color(0xFF101216),
    scrim = Color.Black,
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2B0A0A),
)

private val PrototypeShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

@Composable
fun SaberLightsTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, shapes = PrototypeShapes) {
        // Sin esta Surface, el color de contenido por defecto es negro y
        // los Text sin color explícito salían ilegibles sobre el fondo
        // oscuro (fallo visto en el móvil de Jonathan).
        Surface(color = Scheme.background, contentColor = Scheme.onBackground) {
            content()
        }
    }
}
