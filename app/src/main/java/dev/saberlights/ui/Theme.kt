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
    primary = Color(0xFF5B8CFF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2B3F7E),
    onPrimaryContainer = Color(0xFFDCE6FF),
    secondary = SaberRed,
    onSecondary = Color.White,
    background = Color(0xFF070D1F),
    onBackground = Color(0xFFE9EDFA),
    surface = Color(0xFF0E1730),
    onSurface = Color(0xFFE9EDFA),
    surfaceVariant = Color(0xFF1C2747),
    onSurfaceVariant = Color(0xFF9AA6C7),
    outline = Color(0xFF2E3B63),
    outlineVariant = Color(0xFF2A3757),
    surfaceContainerLowest = Color(0xFF070D1F),
    surfaceContainerLow = Color(0xFF0D1529),
    surfaceContainer = Color(0xFF111A33),
    surfaceContainerHigh = Color(0xFF16213F),
    surfaceContainerHighest = Color(0xFF1C2747),
    surfaceBright = Color(0xFF24335C),
    surfaceDim = Color(0xFF0A1226),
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
