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
 * Tema «cristal» de la imagen de referencia de Jonathan: fondo azul
 * marino, superficies azuladas con borde suave y acento azul-violeta.
 * Se aplica a toda la app; las pantallas se van rehaciendo por partes
 * con las tarjetas de GlassUi.
 */
private val Scheme = darkColorScheme(
    primary = Color(0xFF7CF2B0),
    onPrimary = Color(0xFF06281A),
    primaryContainer = Color(0xFF2B3F7E),
    onPrimaryContainer = Color(0xFFDCE6FF),
    secondary = SaberRed,
    onSecondary = Color.White,
    background = Color(0xFF0B0D12),
    onBackground = Color(0xFFE9EDFA),
    surface = Color(0xFF15181F),
    onSurface = Color(0xFFE9EDFA),
    surfaceVariant = Color(0xFF20242E),
    onSurfaceVariant = Color(0xFFA7B0C2),
    outline = Color(0xFF343B4A),
    outlineVariant = Color(0xFF2A3757),
    surfaceContainerLowest = Color(0xFF0B0D12),
    surfaceContainerLow = Color(0xFF12151C),
    surfaceContainer = Color(0xFF171A21),
    surfaceContainerHigh = Color(0xFF1D212B),
    surfaceContainerHighest = Color(0xFF252B37),
    surfaceBright = Color(0xFF2B3242),
    surfaceDim = Color(0xFF0E1015),
    inverseSurface = Color(0xFFE9EDFA),
    inverseOnSurface = Color(0xFF111A33),
    scrim = Color.Black,
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2B0A0A),
)

private val GlassShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SaberLightsTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, shapes = GlassShapes) {
        // Sin esta Surface, el color de contenido por defecto es negro y
        // los Text sin color explícito salían ilegibles sobre el fondo
        // oscuro (fallo visto en el móvil de Jonathan).
        Surface(color = Scheme.background, contentColor = Scheme.onBackground) {
            content()
        }
    }
}
