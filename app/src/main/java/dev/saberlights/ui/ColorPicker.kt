package dev.saberlights.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.saberlights.core.map.ColorSlot
import dev.saberlights.core.map.MapColors
import dev.saberlights.core.map.Rgb

fun Rgb.toColor() = Color(r, g, b)

/** Sección "Colores": interruptor, paletas y un muestrario editable por color. */
@OptIn(ExperimentalLayoutApi::class)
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
    /** Aspecto de la imagen en Crear: paletas y círculos, sin textos de más. */
    compact: Boolean = false,
) {
    var editing by remember { mutableStateOf<ColorSlot?>(null) }

    Row(
        Modifier.questMinHeight(64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Usar mis colores", color = Color.White, fontSize = 16.sp)
            if (!compact) {
                Text(
                    if (useCustom) "Se aplican a sables, luces y paredes." else "Se mantienen los colores del mapa.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = useCustom, onCheckedChange = onUseCustom, enabled = enabled, colors = glassSwitchColors())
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

    if (!useCustom && !compact) return

    Spacer(Modifier.height(12.dp))
    if (!compact) {
        Text("Paletas", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
    }
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MapColors.PRESETS.forEach { (name, preset) ->
            GlassPill(
                label = name,
                selected = useCustom && preset.serialize() == colors.serialize(),
                enabled = enabled,
                onClick = { onPreset(preset) },
            )
        }
    }

    Spacer(Modifier.height(12.dp))
    if (!compact) {
        Text("Toca un color para cambiarlo", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(8.dp))
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp),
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
                if (!compact) {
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
    }
    if (!compact) {
    Spacer(Modifier.height(6.dp))
    Text(
        "Luces A son las luces rojas del show y Luces B las azules. En los subidones se usa una versión más clara de cada una.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    }

    editing?.let { slot ->
        ColorDialog(
            title = slot.label,
            initial = colors[slot],
            onDismiss = { editing = null },
            onConfirm = { onColor(slot, it); editing = null },
        )
    }
}

/**
 * Tarjeta «Colores» de Crear, como la imagen de Jonathan: título pequeño
 * COLORES, interruptor «Colores de la carátula», paletas con degradado
 * (Clásico, Neón, Synthwave, Fuego, Carátula y, deslizando, el resto de
 * paletas propias y las por defecto de Beat Saber) y filas tocables por color
 * con su código hex. Al activar el interruptor, sables, luces y paredes
 * toman los colores detectados de la carátula; al desactivarlo vuelven
 * los manuales o la paleta elegida.
 */
@Composable
fun ColorsCard(
    useCustom: Boolean,
    colors: MapColors,
    enabled: Boolean,
    onUseCustom: (Boolean) -> Unit,
    onPreset: (MapColors) -> Unit,
    onColor: (ColorSlot, Rgb) -> Unit,
    coverColors: MapColors? = null,
    help: String? = null,
) {
    var editing by remember { mutableStateOf<ColorSlot?>(null) }
    // Colores manuales guardados al activar los de la carátula, para
    // restaurarlos tal cual al desactivar el interruptor.
    var manualBackup by remember(coverColors) {
        mutableStateOf<Pair<Boolean, MapColors>?>(null)
    }
    val coverApplied = coverColors != null && useCustom &&
        colors.serialize() == coverColors.serialize()

    fun setCoverColors(on: Boolean) {
        if (on) {
            coverColors?.let {
                if (manualBackup == null) manualBackup = useCustom to colors
                onPreset(it)
            }
        } else {
            val backup = manualBackup
            if (backup != null) {
                if (backup.first) onPreset(backup.second) else onUseCustom(false)
                manualBackup = null
            } else {
                onUseCustom(false)
            }
        }
    }

    GlassCard(Modifier.fillMaxWidth(), postCard = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "COLORES",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.weight(1f),
            )
            if (help != null) HelpButton("Colores", help)
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.questMinHeight(64.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Colores de la carátula",
                    fontSize = 16.sp,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (coverColors != null) {
                        "Se aplican a sables, luces y paredes."
                    } else {
                        "Elige una carátula para usar sus colores."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = coverApplied,
                onCheckedChange = { setCoverColors(it) },
                enabled = enabled && coverColors != null,
                colors = glassSwitchColors(),
                modifier = Modifier.questMinHeight(56.dp),
            )
        }

        Spacer(Modifier.height(10.dp))
        Text("Paletas", fontSize = 15.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MapColors.PRESETS.take(4).forEach { (name, preset) ->
                PaletteCard(
                    name = name,
                    gradient = listOf(preset.saberLeft.toColor(), preset.saberRight.toColor()),
                    selected = useCustom && preset.serialize() == colors.serialize(),
                    enabled = enabled,
                    onClick = { manualBackup = null; onPreset(preset) },
                )
            }
            PaletteCard(
                name = "Carátula",
                gradient = if (coverColors != null) {
                    listOf(coverColors.saberLeft.toColor(), coverColors.saberRight.toColor())
                } else {
                    listOf(Color(0xFF5A4A3A), Color(0xFF3A5A7A))
                },
                selected = coverApplied,
                enabled = enabled && coverColors != null,
                onClick = { setCoverColors(true) },
            )
            // Resto de paletas propias y las por defecto de Beat Saber,
            // en la misma fila para deslizar y elegir rápido.
            MapColors.PRESETS.drop(4).forEach { (name, preset) ->
                PaletteCard(
                    name = name,
                    gradient = listOf(preset.saberLeft.toColor(), preset.saberRight.toColor()),
                    selected = useCustom && preset.serialize() == colors.serialize(),
                    enabled = enabled,
                    onClick = { manualBackup = null; onPreset(preset) },
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            "Toca un color para cambiarlo",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ColorSlot.entries.forEach { slot ->
                val shape = RoundedCornerShape(8.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = if (LocalQuestUi.current) 68.dp else 52.dp)
                        .clip(shape)
                        .background(ProtoPill)
                        .border(1.dp, ProtoDivider, shape)
                        .clickable(enabled = enabled) { editing = slot }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(if (LocalQuestUi.current) 42.dp else 32.dp)
                            .clip(CircleShape)
                            .background(colors[slot].toColor())
                            .border(1.5.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(
                        slot.label,
                        fontSize = 15.sp,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            colors[slot].hex,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    editing?.let { slot ->
        ColorDialog(
            title = slot.label,
            initial = colors[slot],
            onDismiss = { editing = null },
            onConfirm = { manualBackup = null; onColor(slot, it); editing = null },
        )
    }
}

/** Tarjeta pequeña de paleta: degradado arriba y nombre debajo. */
@Composable
private fun PaletteCard(
    name: String,
    gradient: List<Color>,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(if (LocalQuestUi.current) 100.dp else 76.dp)
            .heightIn(min = if (LocalQuestUi.current) 100.dp else 80.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(ProtoPill)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MintGreen else ProtoDivider,
                shape = shape,
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(8.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (LocalQuestUi.current) 48.dp else 36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Brush.horizontalGradient(gradient))
        )
        Spacer(Modifier.height(6.dp))
        Text(
            name,
            fontSize = if (name.length > 10) 12.sp else 14.sp,
            color = Color.White,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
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
