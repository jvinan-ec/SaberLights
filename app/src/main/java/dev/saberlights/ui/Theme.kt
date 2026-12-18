package dev.saberlights.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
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
    background = Color(0xFF0D1428),
    onBackground = Color(0xFFE9EDFA),
    surface = Color(0xFF18213E),
    onSurface = Color(0xFFE9EDFA),
    surfaceVariant = Color(0xFF232E52),
    onSurfaceVariant = Color(0xFFA7B2D4),
    outline = Color(0xFF3A4A73),
    outlineVariant = Color(0xFF2A3757),
    error = Color(0xFFFF6B6B),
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
    MaterialTheme(colorScheme = Scheme, shapes = GlassShapes, content = content)
}
