package dev.saberlights.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.saberlights.core.map.ColorSlot
import dev.saberlights.core.map.MapColors
import dev.saberlights.core.map.Rgb

fun Rgb.toColor() = Color(r, g, b)

/** Sección "Colores": interruptor, paletas y un muestrario editable por color. */
@Composable
fun ColorSection(
    useCustom: Boolean,
    colors: MapColors,
    enabled: Boolean,
    onUseCustom: (Boolean) -> Unit,
    onPreset: (MapColors) -> Unit,
    onColor: (ColorSlot, Rgb) -> Unit,
    /** Paleta propuesta desde la carátula elegida; null si no hay. */
    coverColors: MapColors? = null,
    onUseCoverColors: (() -> Unit)? = null,
    /** Vuelve a los colores manuales de antes de aplicar los de la carátula. */
    onRestoreManualColors: (() -> Unit)? = null,
) {
    var editing by remember { mutableStateOf<ColorSlot?>(null) }

    Row(
        Modifier.questMinHeight(64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Usar mis colores")
            Text(
                if (useCustom) "Se aplican a sables, luces y paredes." else "Se mantienen los colores del mapa.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = useCustom, onCheckedChange = onUseCustom, enabled = enabled)
    }

    if (coverColors != null && onUseCoverColors != null) {
        val applied = useCustom && colors.serialize() == coverColors.serialize()
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(72.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(coverColors.saberLeft.toColor(), coverColors.saberRight.toColor())
                        )
                    )
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Colores de la carátula", fontWeight = FontWeight.SemiBold)
                Text(
                    if (applied) "Aplicados a sables y luces." else "A juego con la portada elegida.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (!applied) {
            androidx.compose.material3.Button(
                onClick = onUseCoverColors,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().questMinHeight(56.dp),
            ) { Text("Usar colores de la carátula") }
        } else if (onRestoreManualColors != null) {
            androidx.compose.material3.OutlinedButton(
                onClick = onRestoreManualColors,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().questMinHeight(56.dp),
            ) { Text("Volver a mis colores manuales") }
        }
    }

    if (!useCustom) return

    Spacer(Modifier.height(12.dp))
    Text("Paletas", style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.height(6.dp))
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MapColors.PRESETS.forEach { (name, preset) ->
            val selected = preset.serialize() == colors.serialize()
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                GlassPill(
                    label = name,
                    selected = selected,
                    enabled = enabled,
                    dot = preset.saberRight.toColor(),
                    onClick = { onPreset(preset) },
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .width(56.dp)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Brush.horizontalGradient(listOf(preset.saberLeft.toColor(), preset.saberRight.toColor())))
                )
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    Text("Toca un color para cambiarlo", style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.height(8.dp))
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ColorSlot.entries.forEach { slot ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = enabled) { editing = slot }
                    .padding(4.dp),
            ) {
                Box(
                    Modifier
                        .size(if (LocalQuestUi.current) 56.dp else 44.dp)
                        .clip(CircleShape)
                        .background(colors[slot].toColor())
                        .border(1.5.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                )
                Spacer(Modifier.height(4.dp))
                Text(slot.label, style = MaterialTheme.typography.labelSmall)
                Text(
                    colors[slot].hex,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    Text(
        "Luces A son las luces rojas del show y Luces B las azules. En los subidones se usa una versión más clara de cada una.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    editing?.let { slot ->
        ColorDialog(
            title = slot.label,
            initial = colors[slot],
            onDismiss = { editing = null },
            onConfirm = { onColor(slot, it); editing = null },
        )
    }
}

/** Diálogo con tono, saturación y brillo, más campo hexadecimal. */
@Composable
private fun ColorDialog(title: String, initial: Rgb, onDismiss: () -> Unit, onConfirm: (Rgb) -> Unit) {
    val hsv = remember { initial.toHsv() }
    var h by remember { mutableFloatStateOf(hsv[0]) }
    var s by remember { mutableFloatStateOf(hsv[1]) }
    var v by remember { mutableFloatStateOf(hsv[2]) }
    var hexText by remember { mutableStateOf(initial.hex) }
    val current = Rgb.fromHsv(h, s, v)

    fun syncHex() { hexText = Rgb.fromHsv(h, s, v).hex }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(current.toColor())
                )
                Spacer(Modifier.height(4.dp))
                Text("Tono", style = MaterialTheme.typography.labelMedium)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Brush.horizontalGradient((0..6).map { Rgb.fromHsv(it * 60f, 1f, 1f).toColor() }))
                )
                Slider(modifier = Modifier.questMinHeight(56.dp), value = h, onValueChange = { h = it; syncHex() }, valueRange = 0f..359f, colors = sliderColors(current))
                Text("Saturación", style = MaterialTheme.typography.labelMedium)
                Slider(modifier = Modifier.questMinHeight(56.dp), value = s, onValueChange = { s = it; syncHex() }, colors = sliderColors(current))
                Text("Brillo", style = MaterialTheme.typography.labelMedium)
                Slider(modifier = Modifier.questMinHeight(56.dp), value = v, onValueChange = { v = it; syncHex() }, colors = sliderColors(current))
                OutlinedTextField(
                    value = hexText,
                    onValueChange = { t ->
                        hexText = t
                        Rgb.fromHex(t)?.toHsv()?.let { n -> h = n[0]; s = n[1]; v = n[2] }
                    },
                    label = { Text("Código (#RRGGBB)") },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(current) }, modifier = Modifier.questMinHeight(56.dp)) { Text("Aplicar", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.questMinHeight(56.dp)) { Text("Cancelar") } },
    )
}

@Composable
private fun sliderColors(c: Rgb) = SliderDefaults.colors(
    thumbColor = c.toColor(),
    activeTrackColor = c.toColor(),
)
