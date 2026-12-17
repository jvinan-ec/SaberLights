package dev.saberlights.ui

import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.saberlights.android.CustomLevelsStatus
import dev.saberlights.android.InstalledSong
import dev.saberlights.core.LibraryLogic
import dev.saberlights.core.LibrarySort

/**
 * «Mis músicas»: mosaico de carátulas de las canciones instaladas en
 * CustomLevels, con buscador, filtros, ordenación y aviso de duplicadas.
 * Tocar una canción abre su ficha en Modificar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryTab(vm: MainViewModel, onSong: (InstalledSong) -> Unit, onGoSettings: () -> Unit) {
    val st by vm.state.collectAsStateWithLifecycle()
    val quest = LocalQuestUi.current
    val accessible = st.customLevels is CustomLevelsStatus.Accessible

    LaunchedEffect(accessible) { if (accessible) vm.loadLibrary() }

    var query by remember { mutableStateOf("") }
    var difficulty by remember { mutableStateOf<String?>(null) }
    var onlyDuplicates by remember { mutableStateOf(false) }
    var sort by remember { mutableStateOf(LibrarySort.TITLE) }

    val library = st.library
    val duplicates = remember(library) {
        library?.let { LibraryLogic.duplicateFolders(it.map { song -> song.info }) } ?: emptySet()
    }
    val visible = remember(library, query, difficulty, onlyDuplicates, sort) {
        if (library == null) emptyList()
        else {
            val byFolder = library.associateBy { it.folderName }
            LibraryLogic.filter(library.map { it.info }, query, difficulty, onlyDuplicates, sort)
                .mapNotNull { byFolder[it.folderName] }
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!accessible) {
            Section("Mis músicas") {
                Text(
                    if (st.customLevels is CustomLevelsStatus.Inaccessible) {
                        "La carpeta CustomLevels recordada ya no está accesible."
                    } else {
                        "Todavía no has elegido la carpeta CustomLevels."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onGoSettings,
                    modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                ) { Text("Elegirla en Ajustes") }
            }
            return@Column
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Buscar título o artista") },
                singleLine = true,
                modifier = Modifier.weight(1f).questMinHeight(64.dp),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                onClick = { vm.loadLibrary(force = true) },
                enabled = !st.libraryLoading,
                modifier = Modifier.questMinHeight(56.dp),
            ) { Text("Actualizar") }
        }

        if (library != null && library.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = difficulty == null,
                    onClick = { difficulty = null },
                    label = { Text("Todas") },
                    modifier = Modifier.questMinHeight(52.dp),
                )
                LibraryLogic.presentDifficulties(library.map { it.info }).forEach { key ->
                    FilterChip(
                        selected = difficulty == key,
                        onClick = { difficulty = if (difficulty == key) null else key },
                        label = { Text(LibraryLogic.difficultyLabel(key)) },
                        modifier = Modifier.questMinHeight(52.dp),
                    )
                }
                if (duplicates.isNotEmpty()) {
                    FilterChip(
                        selected = onlyDuplicates,
                        onClick = { onlyDuplicates = !onlyDuplicates },
                        label = { Text("Solo duplicadas (${duplicates.size})") },
                        modifier = Modifier.questMinHeight(52.dp),
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Orden:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LibrarySort.entries.forEach { option ->
                    FilterChip(
                        selected = sort == option,
                        onClick = { sort = option },
                        label = { Text(option.label) },
                        modifier = Modifier.questMinHeight(52.dp),
                    )
                }
            }
            Text(
                buildString {
                    append("${visible.size} de ${library.size} canciones")
                    if (duplicates.isNotEmpty()) append(" · ${duplicates.size} duplicadas")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        when {
            st.libraryLoading && library == null -> {
                Column(
                    Modifier.fillMaxWidth().padding(top = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(32.dp))
                    Text("Leyendo tus canciones…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            st.libraryError != null && library == null -> {
                ErrorCard(st.libraryError.orEmpty()) { vm.loadLibrary(force = true) }
                Hint("Toca el aviso para reintentar, o revisa la carpeta en Ajustes.")
            }
            library != null && library.isEmpty() -> {
                Hint("No hay canciones con Info.dat en la carpeta CustomLevels elegida.")
            }
            library != null && visible.isEmpty() -> {
                Hint("Ninguna canción coincide con la búsqueda o los filtros.")
            }
            library != null -> {
                if (st.libraryLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = if (quest) 200.dp else 150.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    items(visible, key = { it.folderName }) { song ->
                        SongCard(
                            song = song,
                            isDuplicate = song.folderName in duplicates,
                            onClick = { onSong(song) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SongCard(song: InstalledSong, isDuplicate: Boolean, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box {
                CoverImage(song, Modifier.fillMaxWidth().aspectRatio(1f))
                if (isDuplicate) {
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("Duplicada", color = MaterialTheme.colorScheme.onSecondary, fontSize = 11.sp)
                    }
                }
            }
            Text(
                song.info.displayTitle,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val author = song.author?.takeIf { it.isNotBlank() }
            if (author != null) {
                Text(
                    author,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (song.info.difficulties.isNotEmpty()) {
                Text(
                    song.info.difficulties.joinToString(" · ") { LibraryLogic.difficultyLabel(it) },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Carátula decodificada a tamaño de mosaico, o marcador si no hay. */
@Composable
internal fun CoverImage(song: InstalledSong, modifier: Modifier = Modifier) {
    val bitmap = remember(song.folderName, song.cover) { decodeCover(song.cover, 384) }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = "Carátula de ${song.info.displayTitle}",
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
            Text("♫", fontSize = 44.sp, color = MaterialTheme.colorScheme.onPrimary)
        }
    }
}

private fun decodeCover(bytes: ByteArray?, maxSize: Int): ImageBitmap? {
    if (bytes == null || bytes.isEmpty()) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxSize && bounds.outHeight / (sample * 2) >= maxSize) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    } catch (e: Exception) {
        null
    }
}

/**
 * Ficha de la canción abierta en Modificar: carátula, datos, dificultades y
 * escuchar el audio antes de tocar nada. La vista previa va debajo.
 */
@Composable
internal fun SongFicha(st: UiState) {
    val summary = st.summary ?: return
    Section("Canción") {
        Row(verticalAlignment = Alignment.Top) {
            val ficha = st.ficha
            if (ficha != null) {
                CoverImage(ficha, Modifier.size(if (LocalQuestUi.current) 128.dp else 96.dp))
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    summary.songName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (summary.songAuthor.isNotBlank()) {
                    Text(summary.songAuthor, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    "${fmtBpm(summary.bpm)} BPM · entorno ${prettyEnv(summary.environment)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    if (st.sourceIsFolder) {
                        "Carpeta ${st.songFolderName ?: ""} · se guarda en el sitio, sin .zip"
                    } else {
                        "Archivo .zip${st.sourceName?.let { " $it" } ?: ""}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (summary.difficulties.isNotEmpty()) {
                    Text(
                        summary.difficulties.joinToString(" · ") { it.ref.label },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        st.audioUri?.let { uri ->
            Spacer(Modifier.height(10.dp))
            AudioPlayerRow(uri)
        }
    }
}

/** Escuchar el audio del mapa: play/pausa simple, se libera al salir. */
@Composable
private fun AudioPlayerRow(uri: Uri) {
    val context = LocalContext.current
    var playing by remember(uri) { mutableStateOf(false) }
    var prepared by remember(uri) { mutableStateOf(false) }
    var failed by remember(uri) { mutableStateOf(false) }
    val player = remember(uri) { MediaPlayer() }

    DisposableEffect(uri) {
        try {
            player.setDataSource(context, uri)
            player.setOnPreparedListener { prepared = true }
            player.setOnCompletionListener { playing = false }
            player.setOnErrorListener { _, _, _ -> failed = true; playing = false; true }
            player.prepareAsync()
        } catch (e: Exception) {
            failed = true
        }
        onDispose {
            try {
                player.stop()
            } catch (e: Exception) {
                // Ya estaba parado o sin preparar: se libera igual.
            }
            player.release()
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(
            onClick = {
                try {
                    if (playing) {
                        player.pause()
                        playing = false
                    } else if (prepared) {
                        player.start()
                        playing = true
                    }
                } catch (e: Exception) {
                    failed = true
                }
            },
            enabled = prepared && !failed,
            modifier = Modifier.questMinHeight(56.dp),
        ) {
            Text(
                when {
                    failed -> "No se pudo reproducir"
                    !prepared -> "Preparando audio…"
                    playing -> "⏸ Pausa"
                    else -> "▶ Escuchar"
                }
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            "Audio del mapa, tal como está instalado.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
