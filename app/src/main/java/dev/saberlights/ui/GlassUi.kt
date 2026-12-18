package dev.saberlights.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Piezas del aspecto «cristal» que Jonathan pidió con su imagen de
 * referencia (fondo azul marino, tarjetas redondeadas con borde suave y
 * leve transparencia, pastillas para elegir y poco texto). Nacen para la
 * pantalla Crear y quedan reutilizables para ir aplicándolas por partes
 * al resto de pantallas.
 */

val GlassBorder = Color(0xFF3A4A73)
val GlassCardColor = Color(0xFF1A2340)
val GlassPillColor = Color(0xFF232E52)
val GlassSelected = Color(0xFF3D5AFE)

/** Tarjeta cristal: fondo azulado semitransparente, borde suave y esquinas redondas. */
@Composable
internal fun GlassCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(GlassCardColor.copy(alpha = 0.92f), Color(0xFF141C36).copy(alpha = 0.92f))
                )
            )
            .border(1.dp, GlassBorder.copy(alpha = 0.65f), shape),
    ) {
        Column(Modifier.padding(if (LocalQuestUi.current) 18.dp else 14.dp)) { content() }
    }
}

/** Título de tarjeta, claro y sin mayúsculas gritonas. */
@Composable
internal fun GlassTitle(title: String, help: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (help != null) HelpButton(title, help)
    }
    Spacer(Modifier.height(10.dp))
}

/**
 * Pastilla de elección: borde suave, relleno azul con brillo al estar
 * elegida y punto de color opcional (dificultades). Objetivo grande en
 * Quest para el láser.
 */
@Composable
internal fun GlassPill(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    dot: Color? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .questMinHeight(if (LocalQuestUi.current) 64.dp else 48.dp)
            .clip(shape)
            .background(
                if (selected) {
                    Brush.horizontalGradient(listOf(GlassSelected, Color(0xFF5E35B1)))
                } else {
                    Brush.horizontalGradient(listOf(GlassPillColor, GlassPillColor))
                }
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) Color(0xFF8FA8FF) else GlassBorder.copy(alpha = 0.7f),
                shape = shape,
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (dot != null) {
            Box(
                Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(dot)
                    .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
            )
            Spacer(Modifier.width(7.dp))
        }
        Text(
            label,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** Botón principal grande con degradado azul, como el «Crear mapa» de la imagen. */
@Composable
internal fun GlassPrimaryButton(
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .fillMaxWidth()
            .height(if (LocalQuestUi.current) 72.dp else 60.dp)
            .clip(shape)
            .background(
                if (enabled) {
                    Brush.horizontalGradient(listOf(Color(0xFF2962FF), Color(0xFF5E35B1)))
                } else {
                    Brush.horizontalGradient(listOf(Color(0xFF2A3352), Color(0xFF2A3352)))
                }
            )
            .border(1.dp, if (enabled) Color(0xFF8FA8FF) else GlassBorder, shape)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (enabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium,
        )
    }
}
