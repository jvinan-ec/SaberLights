package dev.saberlights.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.unit.sp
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
                fontSize = if (quest) 20.sp else 17.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            HelpButton("Escenario", help)
        }
        Spacer(Modifier.height(10.dp))
        if (selected != null) {
            val preview = rememberEnvironmentPreview(selected.previewEnvironment)
            val shape = RoundedCornerShape(18.dp)
            Box(
                Modifier.fillMaxWidth().aspectRatio(if (quest) 2.4f else 2.0f)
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
                // Sin etiqueta «ESCENARIO ACTUAL» dentro de la foto: el
                // nombre ya está arriba en «Escenario: …» (pedido de Jonathan).
                selected.badge?.let { badge ->
                    Text(
                        badge,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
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
                        .fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    items(options, key = { it.id ?: "keep" }) { option ->
                        val isSel = option.id == current
                        val thumb = rememberEnvironmentPreview(option.previewEnvironment)
                        val tShape = RoundedCornerShape(10.dp)
                        Box(
                            Modifier.width(if (quest) 110.dp else 74.dp)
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
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
                .background(Color(0xFF20242E).copy(alpha = 0.85f))
                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(50))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                "Intensidad de luces",
                color = Color.White,
                fontWeight = FontWeight.Medium,
                fontSize = if (quest) 17.sp else 13.sp,
                lineHeight = if (quest) 20.sp else 16.sp,
                modifier = Modifier.weight(1.15f),
            )
            Intensity.entries.forEach { i ->
                val sel = intensity == i
                val pShape = RoundedCornerShape(50)
                Box(
                    Modifier.weight(0.85f)
                        .heightIn(min = if (quest) 56.dp else 38.dp)
                        .clip(pShape)
                        .background(
                            if (sel) Brush.horizontalGradient(
                                listOf(Color(0xFF5B4DFF), Color(0xFF9B6BFF))
                            ) else Brush.horizontalGradient(
                                listOf(Color(0xFF2A2F3A), Color(0xFF2A2F3A))
                            )
                        )
                        .border(
                            1.dp,
                            if (sel) Color(0xFFB7A6FF) else Color.White.copy(alpha = 0.10f),
                            pShape,
                        )
                        .clickable(enabled = intensityEnabled) { onIntensity(i) }
                        .padding(horizontal = 4.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (sel) "✓ ${i.label}" else i.label,
                        color = Color.White,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        fontSize = if (quest) 17.sp else 13.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        belowIntensity()
    }
}

/**
 * Bloque grande de escenario del prototipo: foto en grande arriba,
 * deslizando a los lados (o con las flechas) se elige otro escenario y
 * las miniaturas desplazables de abajo también eligen. Sin etiqueta
 * «ESCENARIO ACTUAL» dentro de la foto; el nombre va encima.
 */
@Composable
internal fun ScenarioHero(
    options: List<ScenarioOption>,
    current: String?,
    enabled: Boolean,
    onPick: (String?) -> Unit,
    detail: @Composable () -> Unit = {},
) {
    val selected = options.firstOrNull { it.id == current }
        ?: current?.let { ScenarioOption(it, EnvironmentCatalog.labelFor(it) ?: prettyEnv(it)) }
        ?: options.firstOrNull()
    val quest = LocalQuestUi.current
    val selectedIndex = options.indexOfFirst { it.id == current }.coerceAtLeast(0)
    fun move(delta: Int) {
        if (options.isEmpty()) return
        val next = (selectedIndex + delta).mod(options.size)
        onPick(options[next].id)
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Escenario: ${selected?.label ?: ""}",
                fontSize = if (quest) 20.sp else 16.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${selectedIndex + 1} / ${options.size}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = if (quest) 17.sp else 13.sp,
                maxLines = 1,
                softWrap = false,
            )
        }
        Spacer(Modifier.height(10.dp))
        if (selected != null) {
            val preview = rememberEnvironmentPreview(selected.previewEnvironment)
            val shape = RoundedCornerShape(14.dp)
            var drag by remember(selected.id) { mutableStateOf(0f) }
            Box(
                Modifier.fillMaxWidth().aspectRatio(if (quest) 2.6f else 2.15f)
                    .clip(shape)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF5B4DFF), Color(0xFF35B6E8))
                        )
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
                    .then(
                        if (enabled) Modifier.pointerInput(selected.id, options.size) {
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    when {
                                        drag < -70f -> move(1)
                                        drag > 70f -> move(-1)
                                    }
                                    drag = 0f
                                },
                                onDragCancel = { drag = 0f },
                            ) { _, amount -> drag += amount }
                        } else Modifier
                    ),
            ) {
                if (preview != null) {
                    Image(
                        bitmap = preview,
                        contentDescription = "Escenario: ${selected.label}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                selected.badge?.let { badge ->
                    Text(
                        badge,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                // Flechas laterales como en el prototipo.
                listOf(Alignment.CenterStart to -1, Alignment.CenterEnd to 1).forEach { (align, delta) ->
                    Box(
                        Modifier.align(align).padding(horizontal = 8.dp)
                            .size(if (quest) 58.dp else 42.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.42f))
                            .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50))
                            .clickable(enabled = enabled) { move(delta) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (delta < 0) "‹" else "›",
                            color = Color.White,
                            fontSize = if (quest) 34.sp else 26.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                // Puntos de paginación (ventana de 5 alrededor del elegido).
                Row(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    val from = (selectedIndex - 2).coerceIn(0, (options.size - 5).coerceAtLeast(0))
                    (from until minOf(from + 5, options.size)).forEach { i ->
                        Box(
                            Modifier.size(if (i == selectedIndex) 8.dp else 6.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (i == selectedIndex) Color.White
                                    else Color.White.copy(alpha = 0.45f)
                                )
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            val listState = rememberLazyListState()
            LaunchedEffect(selectedIndex) {
                if (selectedIndex > 0) listState.animateScrollToItem(selectedIndex)
            }
            LazyRow(
                state = listState,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(options, key = { it.id ?: "keep" }) { option ->
                    val isSel = option.id == current
                    val thumb = rememberEnvironmentPreview(option.previewEnvironment)
                    val tShape = RoundedCornerShape(10.dp)
                    Box(
                        Modifier.width(if (quest) 110.dp else 76.dp)
                            .aspectRatio(16f / 10f)
                            .clip(tShape)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xFF5B4DFF), Color(0xFF35B6E8))
                                )
                            )
                            .border(
                                width = if (isSel) 2.5.dp else 1.dp,
                                color = if (isSel) Color.White else Color.White.copy(alpha = 0.25f),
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
                        }
                        option.badge?.let { badge ->
                            Text(
                                badge.substringBefore(" ·"),
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)
                                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }
        }
        detail()
    }
}

/** Barra de intensidad de luces en una línea: etiqueta y tres pastillas. */
@Composable
internal fun IntensityRow(
    intensity: Intensity,
    enabled: Boolean,
    onIntensity: (Intensity) -> Unit,
) {
    val quest = LocalQuestUi.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
            .background(Color(0xFF20242E))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "Intensidad de luces",
            color = Color.White,
            fontWeight = FontWeight.Medium,
            fontSize = if (quest) 17.sp else 12.sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.weight(1.25f),
        )
        Intensity.entries.forEach { i ->
            val sel = intensity == i
            val pShape = RoundedCornerShape(50)
            Box(
                Modifier.weight(0.82f)
                    .heightIn(min = if (quest) 56.dp else 38.dp)
                    .clip(pShape)
                    .background(
                        if (sel) Brush.horizontalGradient(
                            listOf(Color(0xFF5B4DFF), Color(0xFF35B6E8))
                        ) else Brush.horizontalGradient(
                            listOf(Color(0xFF2A2F3A), Color(0xFF2A2F3A))
                        )
                    )
                    .border(
                        1.dp,
                        if (sel) Color(0xFF9BE7FF) else Color.White.copy(alpha = 0.10f),
                        pShape,
                    )
                    .clickable(enabled = enabled) { onIntensity(i) }
                    .padding(horizontal = 3.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (sel) "✓ ${i.label}" else i.label,
                    color = Color.White,
                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                    fontSize = if (quest) 17.sp else 12.sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
