package dev.saberlights.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.saberlights.core.Trim

/**
 * Sección «Recortar música» de Crear mapas: quedarse solo con el trozo que
 * se quiere jugar. Marcadores de inicio y fin sobre la barra, tiempos
 * editables, botones para marcar desde la posición actual del reproductor,
 * fundido corto y «Escuchar recorte». El archivo original no se toca: el
 * recorte solo afecta al mapa creado.
 */
@Composable
internal fun TrimSection(
    st: CreateState,
    enabled: Boolean,
    playerPositionMs: Int,
    onEnabled: (Boolean) -> Unit,
    onRange: (Double, Double) -> Unit,
    onFade: (Double) -> Unit,
    onListenTrim: () -> Unit,
    /** En Crear el interruptor vive en su tarjeta junto a BPM; aquí solo el detalle. */
    showSwitch: Boolean = true,
) {
    val quest = LocalQuestUi.current
    Section(
        "Recortar música",
        help = "Quédate solo con el trozo que quieres jugar: quita una intro larga " +
            "o deja solo el estribillo. Mueve los marcadores o escribe los tiempos " +
            "(minutos:segundos), escucha el trozo y crea el mapa solo de esa parte. " +
            "El fundido hace que no empiece ni acabe de golpe.\n\n" +
            "Tu archivo original no se toca nunca: el recorte solo afecta al mapa creado.",
    ) {
        if (showSwitch) {
            SwitchRow(
                checked = st.trimEnabled, enabled = enabled, onToggle = onEnabled,
                title = "Recortar antes de crear",
                detail = "El mapa llevará solo el trozo elegido, con sus notas y luces.",
            )
        }
        if (!st.trimEnabled) return@Section

        Spacer(Modifier.height(8.dp))
        // Marcadores de inicio y fin sobre la canción entera.
        var dragging by remember(st.sourceUri) { mutableStateOf<Pair<Float, Float>?>(null) }
        val start = dragging?.first ?: st.trimStartSec.toFloat()
        val end = dragging?.second ?: st.trimEndSec.toFloat()
        RangeSlider(
            value = start..end,
            onValueChange = { dragging = it.start to it.endInclusive },
            onValueChangeFinished = {
                dragging?.let { onRange(it.first.toDouble(), it.second.toDouble()) }
                dragging = null
            },
            valueRange = 0f..st.durationSec.toFloat().coerceAtLeast(1f),
            enabled = enabled && st.durationSec > 0,
            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Desde ${Trim.formatTime(start.toDouble())}",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Hasta ${Trim.formatTime(end.toDouble())}",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Trozo resultante: ${Trim.formatTime((end - start).toDouble().coerceAtLeast(0.0))} " +
                "de ${Trim.formatTime(st.durationSec)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(10.dp))
        // Tiempos editables y marcado desde la posición del reproductor.
        Row(verticalAlignment = Alignment.CenterVertically) {
            TrimTimeField(
                label = "Inicio",
                sec = st.trimStartSec,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onCommit = { onRange(it, st.trimEndSec) },
            )
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                onClick = { onRange(playerPositionMs / 1000.0, st.trimEndSec) },
                enabled = enabled,
                modifier = Modifier.questMinHeight(64.dp),
            ) { Text("Inicio = posición actual") }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TrimTimeField(
                label = "Fin",
                sec = st.trimEndSec,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onCommit = { onRange(st.trimStartSec, it) },
            )
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                onClick = { onRange(st.trimStartSec, playerPositionMs / 1000.0) },
                enabled = enabled,
                modifier = Modifier.questMinHeight(64.dp),
            ) { Text("Fin = posición actual") }
        }
        Spacer(Modifier.height(6.dp))
        Hint("Posición actual del reproductor: ${Trim.formatTime(playerPositionMs / 1000.0)}")

        Spacer(Modifier.height(10.dp))
        Text("Fundido al entrar y salir", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(6.dp))
        Row {
            listOf(0.0 to "Sin fundido", 1.0 to "1 s", 2.0 to "2 s").forEach { (sec, label) ->
                val selected = st.trimFadeSec == sec
                OutlinedButton(
                    onClick = { onFade(sec) },
                    enabled = enabled,
                    colors = if (selected) {
                        androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                        )
                    } else {
                        androidx.compose.material3.ButtonDefaults.outlinedButtonColors()
                    },
                    modifier = Modifier.questMinHeight(56.dp),
                ) { Text(label) }
                Spacer(Modifier.width(8.dp))
            }
        }

        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onListenTrim,
            enabled = enabled && st.trimError == null,
            modifier = Modifier.fillMaxWidth().questMinHeight(if (quest) 64.dp else 56.dp),
        ) { Text("▶ Escuchar recorte") }

        st.trimError?.let { error ->
            Spacer(Modifier.height(8.dp))
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(6.dp))
        Hint("Tu archivo original no se modifica: el recorte solo entra en el mapa creado.")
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
            imeAction = androidx.compose.ui.text.input.ImeAction.Done,
        ),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(
            onDone = {
                val parsed = Trim.parseTime(text)
                if (parsed == null) invalid = true else onCommit(parsed)
            },
        ),
        modifier = modifier.questMinHeight(64.dp),
    )
}
