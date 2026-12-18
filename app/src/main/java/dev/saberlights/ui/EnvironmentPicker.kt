package dev.saberlights.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.saberlights.core.map.EnvironmentCatalog
import dev.saberlights.core.map.Rgb
import dev.saberlights.core.lights.Intensity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Una opción del selector de escenario: un entorno oficial, uno guardado de
 * la lista propia (con la imagen de su base y distintivo) o «mantener».
 */
internal data class ScenarioOption(
    val id: String?,
    val label: String,
    /** Entorno oficial cuya foto se muestra; null = sin foto (degradado). */
    val previewEnvironment: String? = id,
    /** Distintivo corto sobre la imagen («Chroma», «.plat · solo PC»…). */
    val badge: String? = null,
)

/** Las opciones oficiales: los 24 entornos con su foto. */
internal fun officialScenarioOptions(): List<ScenarioOption> =
    EnvironmentCatalog.ALL.map { ScenarioOption(it.id, it.label) }

/** Foto de vista previa de un entorno, desde las miniaturas empaquetadas. */
@Composable
internal fun rememberEnvironmentPreview(environmentId: String?): ImageBitmap? {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, environmentId) {
        value = if (environmentId == null) null else withContext(Dispatchers.IO) {
            try {
                val text = context.assets.open(EnvironmentCatalog.previewAsset(environmentId))
                    .bufferedReader().use { it.readText() }
                val bytes = Base64.decode(text, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        }
    }
    return bitmap
}

/** Degradado de reserva cuando un escenario no tiene foto. */
private fun fallbackBrush(seed: String): Brush {
    val hue = (seed.hashCode().mod(360)).toFloat()
    return Brush.horizontalGradient(
        listOf(
            Rgb.fromHsv(hue, 0.75f, 0.55f).toColor(),
            Rgb.fromHsv((hue + 70f) % 360f, 0.8f, 0.85f).toColor(),
        )
    )
}

/**
 * Tarjeta con la foto del escenario y su nombre encima: el usuario ve el
 * fondo que tendrá la música antes de elegirlo.
 */
@Composable
internal fun ScenarioPreviewCard(
    option: ScenarioOption,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val preview = rememberEnvironmentPreview(option.previewEnvironment)
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .clip(shape)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant,
                shape = shape,
            )
            .then(
                if (onClick != null) Modifier.clickable(enabled = enabled) { onClick() }
                else Modifier
            ),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            if (preview != null) {
                Image(
                    bitmap = preview,
                    contentDescription = "Vista previa de ${option.label}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    Modifier.fillMaxSize()
                        .background(fallbackBrush(option.previewEnvironment ?: option.label))
                )
            }
            // Velo inferior para que el nombre se lea sobre cualquier foto.
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                    )
                )
            )
            Column(
                Modifier.align(Alignment.BottomStart).padding(10.dp),
            ) {
                Text(
                    option.label,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleSmall,
                )
                option.badge?.let { badge ->
                    Text(
                        badge,
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            if (selected) {
                Text(
                    "✓",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/**
 * Selector de escenario visual: se ve la foto del elegido y al tocar
 * «Cambiar escenario» se abre un mosaico con la foto de cada opción.
 */
@Composable
internal fun EnvironmentPicker(
    options: List<ScenarioOption>,
    current: String?,
    enabled: Boolean,
    onPick: (String?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val selected = options.firstOrNull { it.id == current }
        ?: current?.let {
            ScenarioOption(it, EnvironmentCatalog.labelFor(it) ?: prettyEnv(it))
        }
        ?: options.firstOrNull()

    Column {
        if (selected != null) {
            ScenarioPreviewCard(
                option = selected,
                selected = true,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
                onClick = { open = true },
            )
            Spacer(Modifier.height(8.dp))
        }
        GlassPill("Cambiar escenario", selected = false, enabled = enabled) { open = true }
    }

    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Elige el escenario") },
            text = {
                Column {
                    Text(
                        "Así se verá el fondo de la música.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(if (LocalQuestUi.current) 3 else 2),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth().height(if (LocalQuestUi.current) 520.dp else 440.dp),
                    ) {
                        items(options, key = { it.id ?: "keep" }) { option ->
                            ScenarioPreviewCard(
                                option = option,
                                selected = option.id == current,
                                enabled = true,
                                onClick = { onPick(option.id); open = false },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { open = false },
                    modifier = Modifier.questMinHeight(56.dp),
                ) { Text("Cerrar") }
            },
        )
    }
}

/** Fila compacta con miniatura, para listas de escenarios guardados. */
@Composable
internal fun ScenarioThumbnailRow(
    option: ScenarioOption,
    detail: String,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ScenarioPreviewCard(
            option = option.copy(label = ""),
            selected = false,
            enabled = false,
            modifier = Modifier.weight(0.9f),
        )
        Spacer(Modifier.padding(horizontal = 6.dp))
        Column(Modifier.weight(1.4f)) {
            Text(option.label, fontWeight = FontWeight.SemiBold)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Tarjeta única Escenario + Intensidad de luces, como la imagen de
 * Jonathan: foto grande del escenario elegido con etiqueta cristal,
 * fila de miniaturas con desplazamiento horizontal para elegir entre
 * todos, barra con la intensidad y, debajo de ella, las filas extra
 * que pase Crear (dificultad y sables).
 */
@Composable
internal fun ScenarioLightsCard(
    options: List<ScenarioOption>,
    current: String?,
    enabled: Boolean,
    onPick: (String?) -> Unit,
    intensity: Intensity,
    intensityEnabled: Boolean,
    onIntensity: (Intensity) -> Unit,
    help: String,
    detail: @Composable () -> Unit = {},
    /** Filas bajo la intensidad de luces, dentro de la misma tarjeta. */
    belowIntensity: @Composable () -> Unit = {},
) {
    val selected = options.firstOrNull { it.id == current }
        ?: current?.let { ScenarioOption(it, EnvironmentCatalog.labelFor(it) ?: prettyEnv(it)) }
        ?: options.firstOrNull()
    val quest = LocalQuestUi.current
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Escenario: ${selected?.label ?: ""}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            HelpButton("Escenario", help)
        }
        Spacer(Modifier.height(12.dp))
        if (selected != null) {
            val preview = rememberEnvironmentPreview(selected.previewEnvironment)
            val shape = RoundedCornerShape(18.dp)
            Box(
                Modifier.fillMaxWidth().aspectRatio(if (quest) 2.4f else 2.1f)
                    .clip(shape)
                    .border(1.dp, Color.White.copy(alpha = 0.14f), shape),
            ) {
                if (preview != null) {
                    Image(
                        bitmap = preview,
                        contentDescription = "Escenario actual: ${selected.label}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        Modifier.fillMaxSize().background(
                            fallbackBrush(selected.previewEnvironment ?: selected.label)
                        )
                    )
                }
                Column(
                    Modifier.align(Alignment.TopCenter).padding(top = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF141E38).copy(alpha = 0.72f))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "ESCENARIO ACTUAL:",
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        selected.label,
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    selected.badge?.let {
                        Text(it, color = Color.White.copy(alpha = 0.85f),
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
                val listState = rememberLazyListState()
                val selectedIndex = options.indexOfFirst { it.id == current }
                LaunchedEffect(selectedIndex) {
                    if (selectedIndex > 0) listState.animateScrollToItem(selectedIndex)
                }
                LazyRow(
                    state = listState,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    items(options, key = { it.id ?: "keep" }) { option ->
                        val isSel = option.id == current
                        val thumb = rememberEnvironmentPreview(option.previewEnvironment)
                        val tShape = RoundedCornerShape(10.dp)
                        Box(
                            Modifier.width(if (quest) 110.dp else 82.dp)
                                .aspectRatio(16f / 10f)
                                .clip(tShape)
                                .border(
                                    width = if (isSel) 2.5.dp else 1.dp,
                                    color = if (isSel) Color.White
                                    else Color.White.copy(alpha = 0.25f),
                                    shape = tShape,
                                )
                                .clickable(enabled = enabled) { onPick(option.id) },
                        ) {
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb,
                                    contentDescription = option.label,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Box(
                                    Modifier.fillMaxSize().background(
                                        fallbackBrush(option.previewEnvironment ?: option.label)
                                    )
                                )
                            }
                            option.badge?.let { badge ->
                                Text(
                                    badge.substringBefore(" ·"),
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.align(Alignment.BottomStart)
                                        .padding(4.dp)
                                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        detail()
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
                .background(Color(0xFF1E2947).copy(alpha = 0.85f))
                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(50))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "💡 Intensidad de luces",
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1.2f),
            )
            Intensity.entries.forEach { i ->
                val sel = intensity == i
                val pShape = RoundedCornerShape(50)
                Box(
                    Modifier.weight(1f)
                        .questMinHeight(if (quest) 56.dp else 42.dp)
                        .clip(pShape)
                        .background(
                            if (sel) Brush.horizontalGradient(
                                listOf(Color(0xFF5B4DFF), Color(0xFF9B6BFF))
                            ) else Brush.horizontalGradient(
                                listOf(Color(0xFF2A3352), Color(0xFF2A3352))
                            )
                        )
                        .border(
                            1.dp,
                            if (sel) Color(0xFFB7A6FF) else Color.White.copy(alpha = 0.10f),
                            pShape,
                        )
                        .clickable(enabled = intensityEnabled) { onIntensity(i) }
                        .padding(horizontal = 8.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (sel) "✓ ${i.label}" else i.label,
                        color = Color.White,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        belowIntensity()
    }
}
