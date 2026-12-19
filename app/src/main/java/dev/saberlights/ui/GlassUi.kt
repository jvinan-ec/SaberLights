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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Piezas del prototipo nuevo de Jonathan: una sola columna continua sobre
 * negro casi puro, bloques planos separados por líneas finas, verde menta
 * como acento y solo Colores como tarjeta interior tipo publicación.
 * Sustituye por completo el aspecto azul marino «cristal» anterior; el
 * nombre GlassCard se conserva para no tocar las llamadas existentes.
 */

val ProtoBackground = Color(0xFF0B0D10)
val ProtoHeader = Color(0xFF0D0F12)
val ProtoBlock = Color(0xFF0E1013)
val ProtoPostCard = Color(0xFF171A1F)
val ProtoDivider = Color(0xFF1E2228)
val ProtoPill = Color(0xFF1B1E24)
val GlassBorder = ProtoDivider
val MintGreen = Color(0xFF7CF2B0)
val MintDark = Color(0xFF06281A)
val GlassCardColor = ProtoPostCard
val GlassPillColor = ProtoPill
val GlassSelected = MintGreen

/**
 * Bloque plano a todo el ancho, sin sombra ni esquinas de tarjeta
 * flotante: fondo negro y línea fina inferior, como las franjas del
 * prototipo. Con [postCard] el contenido va dentro de una tarjeta
 * interior gris muy oscura con borde fino (la tarjeta inferior de la
 * imagen, usada en Colores).
 */
@Composable
internal fun GlassCard(
    modifier: Modifier = Modifier,
    postCard: Boolean = false,
    content: @Composable () -> Unit,
) {
    val quest = LocalQuestUi.current
    Box(modifier.background(ProtoBlock)) {
        if (postCard) {
            val shape = RoundedCornerShape(12.dp)
            Box(
                Modifier.fillMaxWidth()
                    .padding(horizontal = if (quest) 24.dp else 14.dp, vertical = if (quest) 20.dp else 14.dp)
                    .clip(shape)
                    .background(ProtoPostCard)
                    .border(1.dp, ProtoDivider, shape),
            ) {
                Column(
                    Modifier.padding(
                        horizontal = if (quest) 22.dp else 16.dp,
                        vertical = if (quest) 20.dp else 16.dp,
                    )
                ) { content() }
            }
        } else {
            Column(
                Modifier.padding(
                    horizontal = if (quest) 28.dp else 18.dp,
                    vertical = if (quest) 22.dp else 16.dp,
                )
            ) { content() }
        }
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp)
                .background(ProtoDivider)
        )
    }
}

/** Título de bloque, blanco y directo, como los rótulos del prototipo. */
@Composable
internal fun GlassTitle(title: String, help: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            fontSize = if (LocalQuestUi.current) 21.sp else 17.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.weight(1f),
        )
        if (help != null) HelpButton(title, help)
    }
    Spacer(Modifier.height(10.dp))
}

/**
 * Pastilla de elección del prototipo: oscura con borde fino y, al estar
 * elegida, verde menta con texto oscuro. Objetivo grande en Quest.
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
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier
            .heightIn(min = if (LocalQuestUi.current) 60.dp else 42.dp)
            .clip(shape)
            .background(if (selected) MintGreen else ProtoPill)
            .border(1.dp, if (selected) MintGreen else ProtoDivider, shape)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (dot != null) {
            Box(
                Modifier.size(10.dp).clip(CircleShape).background(dot)
                    .border(1.dp, Color.Black.copy(alpha = 0.25f), CircleShape)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label,
            color = if (selected) MintDark else Color.White,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            fontSize = if (LocalQuestUi.current) 17.sp else 14.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Botón principal verde menta tipo «Post» del prototipo. */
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
            .height(if (LocalQuestUi.current) 68.dp else 54.dp)
            .clip(shape)
            .background(if (enabled) MintGreen else Color(0xFF23272E))
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (enabled) MintDark else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
            fontSize = if (LocalQuestUi.current) 20.sp else 16.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}
