package dev.saberlights.ui

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.saberlights.android.MusicTrackDetails
import dev.saberlights.core.MusicLibraryLogic
import dev.saberlights.core.MusicTrack
import kotlinx.coroutines.launch

/**
 * «Música»: las canciones del dispositivo de las carpetas elegidas en
 * Ajustes → Biblioteca, en lista con carátula, buscador e índice alfabético
 * lateral. Al tocar una canción empieza a sonar automáticamente y se
 * despliega su reproductor con el botón «Crear mapa», que la lleva a Crear
 * mapas ya seleccionada. Tocar de nuevo la misma canción pausa/reanuda sin
 * reiniciarla ni plegar la fila.
 *
 * No confundir con «Mis músicas», que son los mapas instalados en
 * CustomLevels.
 */
@Composable
fun MusicTab(
    vm: MusicViewModel,
    onCreateMap: (MusicTrack, MusicTrackDetails?) -> Unit,
    onGoSettings: () -> Unit,
) {
    val st by vm.state.collectAsStateWithLifecycle()
    val quest = LocalQuestUi.current

    var query by remember { mutableStateOf("") }
    var selectedUri by remember { mutableStateOf<String?>(null) }
    // Cada toque sobre la canción ya seleccionada pausa/reanuda su audio.
    var toggleSignal by remember { mutableStateOf(0) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val visible = remember(st.tracks, query) { MusicLibraryLogic.filter(st.tracks, query) }
    val index = remember(visible) { MusicLibraryLogic.alphabetIndex(visible) }
    val letters = remember(visible) { MusicLibraryLogic.indexLetters(visible) }

    Column(
        Modifier.fillMaxSize().background(ProtoBackground)
            .padding(horizontal = if (quest) 28.dp else 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (st.loading) {
            Hint("Leyendo tu biblioteca guardada…")
            return@Column
        }

        if (st.folders.isEmpty()) {
            Section("Música del dispositivo") {
                Text(
                    "Todavía no has elegido ninguna carpeta de música.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Hint(
                    "Elige tu carpeta de música (por ejemplo «Musica» en el móvil o " +
                        "«Descargas» en las Quest) y la app la escaneará una vez; " +
                        "después la lista se guarda y no hay que reescanear al abrir."
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onGoSettings,
                    modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                ) { Text("Elegir carpeta en Ajustes → Biblioteca") }
            }
            return@Column
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Buscar título, artista o carpeta") },
                singleLine = true,
                modifier = Modifier.weight(1f).questMinHeight(64.dp),
            )
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                onClick = vm::scan,
                enabled = !st.scanning,
                modifier = Modifier.questMinHeight(56.dp),
            ) { Text("Volver a escanear") }
        }

        Text(
            buildString {
                append("${visible.size} de ${st.tracks.size} canciones")
                append(" · ${st.folders.size} ")
                append(if (st.folders.size == 1) "carpeta elegida" else "carpetas elegidas")
                if (st.scanPending && !st.scanning) append(" · cambios sin escanear")
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (st.scanning) {
            val progress = st.scanProgress
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (progress == null) {
                            "Escaneando tus carpetas…"
                        } else {
                            "${progress.tracksFound} canciones · ${progress.foldersScanned} carpetas · ${progress.currentFolder}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = vm::cancelScan,
                        modifier = Modifier.questMinHeight(56.dp),
                    ) { Text("Cancelar") }
                }
            }
        }

        st.error?.let { ErrorCard(it, vm::dismissMessage) }
        st.notice?.let { Hint(it) }

        when {
            st.tracks.isEmpty() && !st.scanning -> {
                Section("Sin canciones escaneadas") {
                    Hint(
                        if (st.lastScanAt == 0L) {
                            "Tus carpetas están elegidas pero aún no se han escaneado."
                        } else {
                            "No se encontró audio admitido (mp3, ogg, m4a, wav, flac…) " +
                                "en las carpetas elegidas."
                        }
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = vm::scan,
                        modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                    ) { Text("Guardar y escanear") }
                }
            }
            visible.isEmpty() -> Hint("Ninguna canción coincide con la búsqueda.")
            else -> Row(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    items(visible, key = { it.uri }) { track ->
                        MusicTrackRow(
                            track = track,
                            details = st.details[track.uri],
                            cover = if (track.uri in st.details) vm.coverFor(track) else null,
                            expanded = selectedUri == track.uri,
                            toggleSignal = toggleSignal,
                            onToggle = {
                                if (selectedUri == track.uri) {
                                    // Misma canción: pausa/reanuda, sin reiniciar.
                                    toggleSignal++
                                } else {
                                    // Canción nueva: se selecciona y suena sola.
                                    selectedUri = track.uri
                                }
                            },
                            onVisible = { vm.loadDetails(track) },
                            onCreateMap = { onCreateMap(track, st.details[track.uri]) },
                        )
                    }
                }
                // Índice alfabético lateral, solo con listas largas.
                if (visible.size > 40 && letters.size > 1) {
                    Spacer(Modifier.width(4.dp))
                    Column(
                        Modifier
                            .width(if (quest) 56.dp else 32.dp)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        letters.forEach { letter ->
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(if (quest) 44.dp else 26.dp)
                                    .clickable {
                                        val target = index[letter] ?: return@clickable
                                        scope.launch { listState.animateScrollToItem(target) }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    letter.toString(),
                                    fontSize = if (quest) 18.sp else 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Fila de canción estilo Poweramp: carátula, título, artista/álbum,
 * duración y formato. Al tocarla empieza a sonar automáticamente;
 * desplegada muestra el reproductor con barra deslizable y el botón
 * «Crear mapa».
 */
@Composable
private fun MusicTrackRow(
    track: MusicTrack,
    details: MusicTrackDetails?,
    cover: android.graphics.Bitmap?,
    expanded: Boolean,
    toggleSignal: Int,
    onToggle: () -> Unit,
    onVisible: () -> Unit,
    onCreateMap: () -> Unit,
) {
    val quest = LocalQuestUi.current
    // Metadatos y carátula solo cuando la fila se ve, nunca en el escaneo.
    LaunchedEffect(track.uri) { onVisible() }

    val title = details?.title ?: track.title
    val subtitle = listOfNotNull(
        details?.artist ?: track.artist,
        details?.album,
    ).joinToString(" · ").ifEmpty { track.folder }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (expanded) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(if (quest) 14.dp else 10.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .questMinHeight(72.dp)
                    .clickable(onClick = onToggle),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrackCover(track, cover, Modifier.size(if (quest) 72.dp else 56.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        title,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = if (expanded) 3 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        MusicLibraryLogic.formatDuration(details?.durationMs),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        track.format,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (expanded) {
                Spacer(Modifier.height(10.dp))
                // Suena automáticamente al seleccionarla. Solo suena esta
                // canción: al elegir otra o salir de la sección, este
                // reproductor se libera.
                AudioPlayerRow(
                    Uri.parse(track.uri),
                    caption = track.fileName,
                    autoPlay = true,
                    toggleSignal = toggleSignal,
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onCreateMap,
                    modifier = Modifier.fillMaxWidth().height(if (quest) 64.dp else 52.dp),
                ) { Text("Crear mapa con esta canción", fontSize = 16.sp) }
            }
        }
    }
}

/** Carátula incrustada si la hay; si no, marcador con el formato. */
@Composable
private fun TrackCover(
    track: MusicTrack,
    cover: android.graphics.Bitmap?,
    modifier: Modifier = Modifier,
) {
    if (cover != null) {
        Image(
            bitmap = cover.asImageBitmap(),
            contentDescription = "Carátula de ${track.title}",
            modifier = modifier.clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(
            modifier
                .clip(RoundedCornerShape(8.dp))
                .background(Brush.linearGradient(listOf(SaberRed, SaberBlue))),
            contentAlignment = Alignment.Center,
        ) {
            Text("♫", fontSize = 26.sp, color = MaterialTheme.colorScheme.onPrimary)
        }
    }
}
