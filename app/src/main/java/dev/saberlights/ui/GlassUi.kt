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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Piezas del aspecto «cristal» que Jonathan pidió con su imagen de
 * referencia (fondo azul marino, tarjetas redondeadas con borde suave y
 * leve transparencia, pastillas para elegir y poco texto). Nacen para la
 * pantalla Crear y quedan reutilizables para ir aplicándolas por partes
 * al resto de pantallas.
 */

val GlassBorder = Color(0xFF46598C)
val GlassCardColor = Color(0xFF17223F)
val GlassPillColor = Color(0xFF1E2947)
val GlassSelected = Color(0xFF34348F)

/** Tarjeta cristal: fondo azulado semitransparente, borde suave y esquinas redondas. */
@Composable
internal fun GlassCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier
            .shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = 0.55f), spotColor = Color.Black.copy(alpha = 0.55f))
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF182444).copy(alpha = 0.97f), Color(0xFF0E1730).copy(alpha = 0.97f))
                )
            )
            .border(1.2.dp, Color.White.copy(alpha = 0.22f), shape),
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
            fontSize = if (LocalQuestUi.current) 20.sp else 17.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.weight(1f),
        )
        if (help != null) HelpButton(title, help)
    }
    Spacer(Modifier.height(8.dp))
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
            .heightIn(min = if (LocalQuestUi.current) 60.dp else 40.dp)
            .clip(shape)
            .background(
                if (selected) {
                    Brush.horizontalGradient(listOf(Color(0xFF2B2B7A), GlassSelected))
                } else {
                    Brush.horizontalGradient(listOf(GlassPillColor, GlassPillColor))
                }
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) Color(0xFF8B7CFF) else Color.White.copy(alpha = 0.18f),
                shape = shape,
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (dot != null) {
            Box(
                Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dot)
                    .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label,
            color = Color.White,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            fontSize = if (LocalQuestUi.current) 17.sp else 14.sp,
            maxLines = 1,
            softWrap = false,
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
            .height(if (LocalQuestUi.current) 68.dp else 56.dp)
            .clip(shape)
            .background(
                if (enabled) {
                    Brush.horizontalGradient(listOf(Color(0xFF2F6BFF), Color(0xFF6A4DFF)))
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
