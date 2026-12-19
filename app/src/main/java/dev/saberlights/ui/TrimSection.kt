package dev.saberlights.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.saberlights.core.Trim
import kotlin.math.abs

/**
 * Ventana flotante para modificar el audio, al tocar el icono ♫ de la
 * tarjeta de la canción en Crear. Aspecto glass como la tarjeta de música,
 * sin carátula: solo la onda («la pila») y los controles del recorte que ya
 * teníamos. Sin pista lineal: los marcadores de inicio y fin se mueven
 * sobre la propia onda, tocando o arrastrando.
 *
 * El archivo original no se toca: el recorte solo afecta al mapa creado.
 */
@Composable
internal fun TrimDialog(
    st: CreateState,
    enabled: Boolean,
    playerPositionMs: Int,
    onEnabled: (Boolean) -> Unit,
    onRange: (Double, Double) -> Unit,
    onFade: (Double) -> Unit,
    onListenTrim: () -> Unit,
    onPickOther: () -> Unit,
    onDismiss: () -> Unit,
) {
    val quest = LocalQuestUi.current
    Dialog(onDismissRequest = onDismiss) {
        GlassCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("♫", color = Color(0xFF8B7CFF), fontSize = if (quest) 30.sp else 24.sp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        st.title.ifBlank { "Sin título" },
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = if (quest) 22.sp else 19.sp,
                        maxLines = 1,
                    )
                    Text(
                        st.artist.ifBlank { "Artista desconocido" },
                        color = Color(0xFF9AA6C7),
                        fontSize = if (quest) 18.sp else 15.sp,
                        maxLines = 1,
                    )
                }
                Text(
                    Trim.formatTime(st.durationSec),
                    color = Color(0xFFC7D0EA),
                    fontSize = if (quest) 20.sp else 17.sp,
                )
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier
                        .size(if (quest) 56.dp else 44.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF232E52))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable(enabled = enabled) { onDismiss() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✕", color = Color.White, fontSize = if (quest) 24.sp else 19.sp)
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Recortar",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = if (quest) 20.sp else 17.sp,
                    )
                    Text(
                        "Quédate solo con el trozo que quieres jugar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = st.trimEnabled,
                    onCheckedChange = onEnabled,
                    enabled = enabled,
                    colors = glassSwitchColors(),
                    modifier = Modifier.questMinHeight(56.dp),
                )
            }

            Spacer(Modifier.height(10.dp))
            // La onda, como en la tarjeta de música: sin pista lineal.
            // Dentro del recorte brilla azul/violeta; fuera queda apagada.
            // Los marcadores se arrastran sobre la onda.
            var dragging by remember(st.sourceUri) { mutableStateOf<Pair<Float, Float>?>(null) }
            val start = dragging?.first ?: st.trimStartSec.toFloat()
            val end = dragging?.second ?: st.trimEndSec.toFloat()
            val duration = st.durationSec.toFloat().coerceAtLeast(1f)
            val positionFrac = (playerPositionMs / 1000f / duration).coerceIn(0f, 1f)
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(if (quest) 110.dp else 88.dp)
                    .pointerInput(st.durationSec, st.trimEnabled, enabled) {
                        if (!enabled || !st.trimEnabled) return@pointerInput
                        detectTapGestures { offset ->
                            val sec = (offset.x / size.width * duration).coerceIn(0f, duration)
                            // Tocar mueve el marcador más cercano.
                            if (abs(sec - start) <= abs(sec - end)) {
                                onRange(sec.toDouble(), end.toDouble())
                            } else {
                                onRange(start.toDouble(), sec.toDouble())
                            }
                        }
                    }
                    .pointerInput(st.durationSec, st.trimEnabled, enabled) {
                        if (!enabled || !st.trimEnabled) return@pointerInput
                        var moveStart = true
                        detectDragGestures(
                            onDragStart = { offset ->
                                val sec = offset.x / size.width * duration
                                moveStart = abs(sec - start) <= abs(sec - end)
                                dragging = start to end
                            },
                            onDragEnd = {
                                dragging?.let { onRange(it.first.toDouble(), it.second.toDouble()) }
                                dragging = null
                            },
                            onDragCancel = { dragging = null },
                        ) { change, _ ->
                            val sec = (change.position.x / size.width * duration)
                                .coerceIn(0f, duration)
                            val cur = dragging ?: (start to end)
                            dragging = if (moveStart) sec to cur.second else cur.first to sec
                        }
                    }
            ) {
                val bars = 48
                val gap = size.width / bars
                val barW = gap * 0.42f
                val startFrac = start / duration
                val endFrac = end / duration
                for (i in 0 until bars) {
                    val frac = i.toFloat() / bars
                    val hFrac = 0.25f + 0.75f *
                        abs(kotlin.math.sin(i * 1.7f) * kotlin.math.cos(i * 0.63f))
                    val h = size.height * hFrac
                    val inside = !st.trimEnabled || frac in startFrac..endFrac
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            if (inside) listOf(Color(0xFF7C8CFF), Color(0xFF4D6BFF))
                            else listOf(Color(0xFF39466B), Color(0xFF2A3554))
                        ),
                        topLeft = Offset(i * gap + (gap - barW) / 2, (size.height - h) / 2),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(barW / 2, barW / 2),
                    )
                }
                if (st.trimEnabled) {
                    // Marcadores de inicio y fin sobre la onda.
                    listOf(startFrac, endFrac).forEach { frac ->
                        val x = frac * size.width
                        drawLine(
                            color = Color(0xFFB7A8FF),
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = 4f,
                        )
                        drawCircle(
                            color = Color(0xFF8B7CFF),
                            radius = 11f,
                            center = Offset(x, size.height / 2),
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 5f,
                            center = Offset(x, size.height / 2),
                        )
                    }
                }
                // Posición actual del reproductor.
                val px = positionFrac * size.width
                drawLine(
                    color = Color.White.copy(alpha = 0.85f),
                    start = Offset(px, 0f),
                    end = Offset(px, size.height),
                    strokeWidth = 2.5f,
                )
            }

            if (st.trimEnabled) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Desde ${Trim.formatTime(start.toDouble())}",
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "Trozo: ${Trim.formatTime((end - start).toDouble().coerceAtLeast(0.0))}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text("Hasta ${Trim.formatTime(end.toDouble())}", color = Color.White)
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TrimTimeField(
                        label = "Inicio",
                        sec = st.trimStartSec,
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                        onCommit = { onRange(it, st.trimEndSec) },
                    )
                    TrimTimeField(
                        label = "Fin",
                        sec = st.trimEndSec,
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                        onCommit = { onRange(st.trimStartSec, it) },
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlassPill("Inicio = posición actual", selected = false, enabled = enabled) {
                        onRange(playerPositionMs / 1000.0, st.trimEndSec)
                    }
                    GlassPill("Fin = posición actual", selected = false, enabled = enabled) {
                        onRange(st.trimStartSec, playerPositionMs / 1000.0)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Fundido al entrar y salir",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.0 to "Sin fundido", 1.0 to "1 s", 2.0 to "2 s").forEach { (sec, label) ->
                        GlassPill(label, selected = st.trimFadeSec == sec, enabled = enabled) {
                            onFade(sec)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    GlassPrimaryButton(
                        label = "▶ Escuchar recorte",
                        enabled = enabled && st.trimError == null,
                        modifier = Modifier.fillMaxWidth(if (quest) 0.55f else 0.75f),
                        onClick = onListenTrim,
                    )
                }
                st.trimError?.let { error ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassPill("Elegir otra canción", selected = false, enabled = enabled) {
                    onPickOther()
                }
                GlassPill("✓ Listo", selected = true, enabled = enabled) { onDismiss() }
            }
            Spacer(Modifier.height(6.dp))
            Hint("Tu archivo original no se modifica: el recorte solo entra en el mapa creado.")
        }
    }
}

/** Campo de tiempo «minutos:segundos» que se confirma al salir o con Enter. */
@Composable
private fun TrimTimeField(
    label: String,
    sec: Double,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onCommit: (Double) -> Unit,
) {
    var text by remember(sec) { mutableStateOf(Trim.formatTime(sec)) }
    var invalid by remember(sec) { mutableStateOf(false) }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it; invalid = false },
        label = { Text("$label (min:seg)") },
        singleLine = true,
        enabled = enabled,
        isError = invalid,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(
            onDone = {
                val parsed = Trim.parseTime(text)
                if (parsed == null) invalid = true else onCommit(parsed)
            },
        ),
        modifier = modifier.questMinHeight(64.dp),
    )
}
