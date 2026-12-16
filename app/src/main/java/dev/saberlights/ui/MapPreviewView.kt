package dev.saberlights.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.saberlights.core.map.DifficultyRef
import dev.saberlights.core.map.MapColors
import dev.saberlights.core.mapping.MapDifficulty
import dev.saberlights.core.preview.MapPreview
import dev.saberlights.core.preview.PreviewRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Tarjeta «Vista previa»: elige una dificultad y muestra la imagen de todo el mapa.
 * Por defecto, la dificultad más alta.
 */
@Composable
internal fun MapPreviewSection(previews: List<MapPreview>, colors: MapColors, subtitle: String? = null) {
    if (previews.isEmpty()) return
    var selected by remember(previews) { mutableIntStateOf(previews.lastIndex) }
    val p = previews[selected.coerceIn(0, previews.lastIndex)]

    Section("Vista previa") {
        subtitle?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
        }
        if (previews.size > 1) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                previews.forEachIndexed { i, pv ->
                    FilterChip(
                        selected = i == selected,
                        onClick = { selected = i },
                        label = { Text(difficultyName(pv.ref)) },
                        modifier = Modifier.questMinHeight(52.dp),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        val counts = listOf(
            p.notes.size to "notas", p.bombs.size to "bombas", p.walls.size to "paredes",
            p.arcs.size to "arcos", p.chains.size to "cadenas",
        ).filter { it.first > 0 }.joinToString(" · ") { "${it.first} ${it.second}" }
        Text(
            counts.ifEmpty { "Sin notas" },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        PreviewImage(p, colors)
    }
}

@Composable
private fun PreviewImage(p: MapPreview, colors: MapColors) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widthPx = constraints.maxWidth
        if (widthPx <= 0 || widthPx == Int.MAX_VALUE) return@BoxWithConstraints
        val density = LocalDensity.current.density
        val heightPx = PreviewRenderer.heightFor(p, widthPx, density)
        val heightDp = with(LocalDensity.current) { heightPx.toDp() }
        val bitmap by produceState<ImageBitmap?>(null, p, colors, widthPx, density) {
            value = withContext(Dispatchers.Default) {
                val img = PreviewRenderer.render(p, colors, widthPx, density)
                Bitmap.createBitmap(img.pixels, img.width, img.height, Bitmap.Config.ARGB_8888).asImageBitmap()
            }
        }
        Column {
            val b = bitmap
            if (b == null || b.width != widthPx) {
                Box(
                    Modifier.fillMaxWidth().height(minOf(heightDp, 240.dp)).background(Color(0xFF121419)),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator(Modifier.size(28.dp)) }
            } else {
                Image(
                    bitmap = b,
                    contentDescription = "Vista previa del mapa: ${p.notes.size} notas",
                    modifier = Modifier.fillMaxWidth().height(heightDp),
                    contentScale = ContentScale.FillBounds,
                )
            }
            Spacer(Modifier.height(8.dp))
            Legend(PreviewRenderer.barsPerLine(widthPx / density))
        }
    }
}

@Composable
private fun Legend(barsPerLine: Int) {
    val style = MaterialTheme.typography.bodySmall
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("Cada línea son $barsPerLine compases; el número es el compás donde empieza. Arriba, la franja de luces.", style = style, color = color)
        Text("Los 4 carriles son las 4 columnas de la rejilla (arriba, la mano izquierda). La altura en el carril es la fila.", style = style, color = color)
        Text("Flecha: dirección del corte · círculo gris: bomba · bloque: pared (rayada: agacharse) · curva: arco · puntos: cadena.", style = style, color = color)
    }
}

private fun difficultyName(ref: DifficultyRef): String {
    val name = MapDifficulty.entries.firstOrNull { it.key.equals(ref.difficulty, ignoreCase = true) }?.label ?: ref.difficulty
    return if (ref.characteristic == "Standard") name else "$name (${ref.characteristic})"
}
