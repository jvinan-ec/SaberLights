package dev.saberlights.ui

import android.graphics.BitmapFactory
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import dev.saberlights.android.CoverSearchClient
import dev.saberlights.core.CoverCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Carátula tocable junto al audio: al pulsarla se abre la ventana flotante
 * de búsqueda. El distintivo ✎ indica que se puede tocar para cambiarla.
 */
@Composable
internal fun TappableCover(
    cover: ByteArray?,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Si no es null, play/pausa en el centro de la carátula (Crear). */
    playing: Boolean? = null,
    onPlayToggle: (() -> Unit)? = null,
    showEditBadge: Boolean = true,
    /** Carátula circular con borde degradado, como el avatar del prototipo. */
    circular: Boolean = false,
) {
    Box(
        modifier
            .then(
                if (circular) Modifier.border(
                    width = 3.dp,
                    brush = Brush.linearGradient(
                        listOf(Color(0xFF6257E8), Color(0xFF55D6E8))
                    ),
                    shape = CircleShape,
                ) else Modifier
            )
            .padding(if (circular) 3.dp else 0.dp)
            .clip(if (circular) CircleShape else RoundedCornerShape(6.dp))
            .clickable(enabled = enabled && playing == null, onClick = onClick),
    ) {
        CoverBytesImage(cover, Modifier.matchParentSize())
        if (playing != null && onPlayToggle != null) {
            // Play/pausa en el centro: tocar la carátula reproduce o pausa.
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(if (LocalQuestUi.current) 64.dp else 48.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.38f))
                    .clickable(enabled = enabled, onClick = onPlayToggle),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (playing) "⏸" else "▶",
                    color = Color.White,
                    fontSize = if (LocalQuestUi.current) 32.sp else 26.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        if (showEditBadge) Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp)
                .size(if (LocalQuestUi.current) 40.dp else 30.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "✎",
                color = MaterialTheme.colorScheme.onPrimary,
                fontSize = if (LocalQuestUi.current) 20.sp else 16.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/**
 * Buscador de carátulas en ventana flotante (ficha instalada y Crear mapas):
 * título/artista editables, mosaico de resultados de Deezer/iTunes, vista
 * previa grande junto a la actual y botón para usarla. La imagen elegida
 * se descarga y valida aquí; [onApply] recibe ya el JPEG 512×512, así que
 * si la descarga falla no se toca nada. Al aplicarla, la ventana se cierra.
 */
@Composable
internal fun CoverSearchDialog(
    resetKey: String,
    initialTitle: String,
    initialArtist: String,
    currentCover: ByteArray?,
    applyLabel: String,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onApply: (ByteArray, CoverCandidate) -> Unit,
    extraActionLabel: String? = null,
    onExtraAction: (() -> Unit)? = null,
    // En Crear, la misma ventana edita título y artista: cada tecla se
    // guarda automáticamente en la canción (sin botón Guardar) y la
    // búsqueda usa esos mismos campos. En Modificar van a null y los
    // campos solo sirven para buscar, como hasta ahora.
    onTitleChange: ((String) -> Unit)? = null,
    onArtistChange: ((String) -> Unit)? = null,
    dialogTitle: String = "Buscar carátula",
) {
    var title by remember(resetKey) { mutableStateOf(initialTitle) }
    var artist by remember(resetKey) { mutableStateOf(initialArtist) }
    var searching by remember(resetKey) { mutableStateOf(false) }
    var searched by remember(resetKey) { mutableStateOf(false) }
    var results by remember(resetKey) { mutableStateOf<List<CoverCandidate>>(emptyList()) }
    var selected by remember(resetKey) { mutableStateOf<CoverCandidate?>(null) }
    var applying by remember(resetKey) { mutableStateOf(false) }
    var error by remember(resetKey) { mutableStateOf<String?>(null) }
    // Solo 4 carátulas cada vez; «>» pasa a las siguientes (pedido de Jonathan).
    var page by remember(resetKey) { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val quest = LocalQuestUi.current

    AlertDialog(
        onDismissRequest = { if (!applying) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.fillMaxWidth(if (quest) 0.92f else 0.96f).padding(12.dp),
        title = { Text(dialogTitle) },
        text = {
          Column(Modifier.verticalScroll(rememberScrollState())) {
            Hint(
                if (onTitleChange != null) {
                    "Escribe el título y el artista una sola vez: se guardan " +
                        "automáticamente en la canción y la búsqueda de " +
                        "carátula en Deezer e iTunes usa esos mismos datos. " +
                        "Al elegir una carátula se descarga y se recorta a " +
                        "cuadrado 512×512 sin deformarla."
                } else {
                    "Busca la portada en Deezer e iTunes por título y artista " +
                        "(puedes corregirlos antes de buscar). Al elegir una se " +
                        "descarga y se recorta a cuadrado 512×512 sin deformarla."
                }
            )
            Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = title, onValueChange = { title = it; onTitleChange?.invoke(it) }, label = { Text("Título") },
            singleLine = true, enabled = enabled && !searching && !applying,
            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = artist, onValueChange = { artist = it; onArtistChange?.invoke(it) }, label = { Text("Artista") },
            singleLine = true, enabled = enabled && !searching && !applying,
            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                searching = true
                searched = false
                error = null
                selected = null
                page = 0
                val t = title
                val a = artist
                scope.launch {
                    try {
                        results = withContext(Dispatchers.IO) { CoverSearchClient.search(t, a) }
                        searched = true
                    } catch (e: Exception) {
                        results = emptyList()
                        error = e.message ?: "No se pudo buscar la carátula."
                    } finally {
                        searching = false
                    }
                }
            },
            enabled = enabled && !searching && !applying &&
                (title.isNotBlank() || artist.isNotBlank()),
            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
        ) { Text(if (searching) "Buscando…" else "Buscar") }

        if (searching) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Text("Buscando en Deezer e iTunes…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error)
        }

        if (searched && results.isEmpty() && !searching) {
            Spacer(Modifier.height(8.dp))
            Hint(
                "Sin resultados para ese título y artista. Prueba a quitar " +
                    "«(remix)», «feat.» o el nombre del álbum, o busca solo por artista."
            )
        }

        if (results.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                "Toca una carátula para verla grande",
                style = MaterialTheme.typography.labelLarge,
            )
            Spacer(Modifier.height(6.dp))
            val pageSize = 4
            val pages = (results.size + pageSize - 1) / pageSize
            val safePage = page.coerceIn(0, pages - 1)
            val pageItems = results.drop(safePage * pageSize).take(pageSize)
            val columns = 2
            pageItems.chunked(columns).forEach { rowItems ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowItems.forEach { candidate ->
                        CoverCandidateCard(
                            candidate = candidate,
                            isSelected = candidate.id == selected?.id,
                            modifier = Modifier.weight(1f),
                            onClick = { selected = candidate; error = null },
                        )
                    }
                    repeat(columns - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(8.dp))
            }
            if (pages > 1) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = { page = (safePage - 1).coerceAtLeast(0) },
                        enabled = safePage > 0,
                        modifier = Modifier.size(if (quest) 72.dp else 56.dp),
                    ) { Text("<", fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                    Text(
                        "${safePage + 1} / $pages",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = { page = (safePage + 1).coerceAtMost(pages - 1) },
                        enabled = safePage < pages - 1,
                        modifier = Modifier.size(if (quest) 72.dp else 56.dp),
                    ) { Text(">", fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }

        selected?.let { candidate ->
            Spacer(Modifier.height(6.dp))
            Text(
                listOf(candidate.album, candidate.artist)
                    .filter { it.isNotBlank() }.joinToString(" · ") +
                    " · ${candidate.source}",
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    CoverBytesImage(currentCover, Modifier.fillMaxWidth().aspectRatio(1f))
                    Spacer(Modifier.height(4.dp))
                    Text("Actual", style = MaterialTheme.typography.bodySmall)
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    CandidateImage(candidate, large = true, Modifier.fillMaxWidth().aspectRatio(1f))
                    Spacer(Modifier.height(4.dp))
                    Text("Nueva", style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    applying = true
                    error = null
                    scope.launch {
                        try {
                            val jpeg = withContext(Dispatchers.IO) {
                                CoverSearchClient.downloadAsCoverJpeg(candidate)
                            }
                            onApply(jpeg, candidate)
                            onDismiss()
                        } catch (e: Exception) {
                            error = e.message ?: "No se pudo descargar la carátula elegida."
                        } finally {
                            applying = false
                        }
                    }
                },
                enabled = enabled && !applying && !searching,
                modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
            ) { Text(if (applying) "Descargando…" else applyLabel) }
        }
        if (extraActionLabel != null && onExtraAction != null) {
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = { onExtraAction(); onDismiss() },
                enabled = enabled && !applying && !searching,
                modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
            ) { Text(extraActionLabel) }
        }
          }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !applying,
                modifier = Modifier.questMinHeight(56.dp),
            ) { Text("Cerrar") }
        },
    )
}

@Composable
private fun CoverCandidateCard(
    candidate: CoverCandidate,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (isSelected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surface
            )
            .clickable(onClick = onClick)
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        CandidateImage(candidate, large = false, Modifier.fillMaxWidth().aspectRatio(1f))
        Text(
            candidate.album.ifBlank { candidate.title },
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            listOf(candidate.artist, candidate.source)
                .filter { it.isNotBlank() }.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Imagen remota de un resultado (miniatura o grande), con marcador ♫. */
@Composable
private fun CandidateImage(candidate: CoverCandidate, large: Boolean, modifier: Modifier = Modifier) {
    var bytes by remember(candidate.id, large) { mutableStateOf<ByteArray?>(null) }
    LaunchedEffect(candidate.id, large) {
        bytes = withContext(Dispatchers.IO) {
            if (large) {
                runCatching { CoverSearchClient.downloadAsCoverJpeg(candidate) }.getOrNull()
                    ?: CoverSearchClient.thumbnail(candidate)
            } else {
                CoverSearchClient.thumbnail(candidate)
            }
        }
    }
    CoverBytesImage(bytes, modifier)
}

@Composable
private fun CoverBytesImage(bytes: ByteArray?, modifier: Modifier = Modifier) {
    val bitmap = remember(bytes) { decodeCoverBytes(bytes, 512) }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = "Carátula",
            modifier = modifier.clip(RoundedCornerShape(10.dp)),
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(
            modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Brush.linearGradient(listOf(SaberRed, SaberBlue))),
            contentAlignment = Alignment.Center,
        ) {
            Text("♫", fontSize = 36.sp, color = MaterialTheme.colorScheme.onPrimary)
        }
    }
}

private fun decodeCoverBytes(bytes: ByteArray?, maxSize: Int): ImageBitmap? {
    if (bytes == null || bytes.isEmpty()) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxSize &&
            bounds.outHeight / (sample * 2) >= maxSize
        ) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    } catch (e: Exception) {
        null
    }
}
