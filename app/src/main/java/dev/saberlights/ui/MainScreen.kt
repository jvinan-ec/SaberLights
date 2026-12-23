package dev.saberlights.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.saberlights.android.CustomLevelsInstaller
import dev.saberlights.android.CustomLevelsStatus
import dev.saberlights.core.CustomLevelsPaths
import dev.saberlights.core.LyricsPosition
import dev.saberlights.core.LyricsEffect
import dev.saberlights.core.LyricsStyle
import dev.saberlights.core.lights.Intensity
import dev.saberlights.core.mapping.MapDifficulty

/** Opciones de entorno en Modificar: mantener el del mapa o uno de los 24 oficiales. */
private fun environmentOptions(): List<ScenarioOption> =
    listOf(ScenarioOption(null, "Mantener el del mapa", previewEnvironment = null)) +
        officialScenarioOptions()

/** Secciones de la app. El orden es el del menú de tres rayitas. */
internal enum class AppSection(val label: String, val glyph: String, val title: String, val help: String) {
    CREATE(
        "Crear", "＋", "Crear mapas",
        "Elige una canción (mp3, ogg, m4a, wav…) y la app detecta el ritmo y crea el mapa " +
            "completo: notas de las dificultades que elijas, show de luces, colores y portada.\n\n" +
            "Si has elegido la carpeta CustomLevels en Ajustes y la instalación automática está " +
            "activada, el mapa se instala solo en las Quest y el .zip temporal se borra. Si no, " +
            "guarda el .zip y descomprímelo a mano en una carpeta nueva dentro de CustomLevels.",
    ),
    MUSIC(
        "Música", "♪", "Música",
        "Las canciones de tu dispositivo, de las carpetas que elijas en " +
            "Ajustes → Biblioteca (por ejemplo tu carpeta «Musica» o «Descargas» " +
            "en las Quest), con sus subcarpetas.\n\n" +
            "Busca por título, artista o carpeta, o salta con el índice de letras " +
            "de la derecha. Toca una canción para escucharla con la barra " +
            "deslizable y pulsa «Crear mapa» para llevarla a Crear mapas ya " +
            "seleccionada, con su título y artista.\n\n" +
            "La lista se escanea una vez y queda guardada; si añades canciones " +
            "nuevas a tus carpetas, pulsa «Volver a escanear». No confundir con " +
            "«Mis músicas», que son los mapas ya instalados en CustomLevels.",
    ),
    MODIFY(
        "Modificar", "✎", "Modificar música",
        "Añade o sustituye el show de luces de un mapa que ya tengas, sin tocar sus notas.\n\n" +
            "Puedes abrir una canción de «Mis músicas», elegir la carpeta de una canción instalada " +
            "o abrir un mapa .zip (por ejemplo de BeatSage). Desde una carpeta, las luces se guardan " +
            "en el sitio, sin crear ningún .zip, y antes se guarda un respaldo de los originales " +
            "que puedes restaurar si no te gusta el resultado.\n\n" +
            "Solo se sustituyen las luces clásicas: notas, paredes, bombas y datos de mods se conservan.",
    ),
    SCENARIOS(
        "Escenarios", "◈", "Escenarios",
        "Tu lista propia de escenarios: los que copies de canciones de la comunidad " +
            "y los oficiales que guardes como favoritos.\n\n" +
            "Para copiar uno, abre la canción en Modificar y pulsa «Copiar este " +
            "escenario». Después puedes aplicarlo a otra canción instalada desde su " +
            "ficha o elegirlo al crear un mapa.\n\n" +
            "Un escenario de comunidad hecho con Chroma necesita el mod Chroma para " +
            "verse; sin él se juega con su entorno base oficial. Las plataformas " +
            ".plat son de PC: en Quest no tienen efecto.",
    ),
    LIBRARY(
        "Mis músicas", "♫", "Mis músicas",
        "Las canciones instaladas en tu carpeta CustomLevels, en mosaico con su carátula. " +
            "Busca por título o artista, filtra por dificultad o deja solo las duplicadas, " +
            "y ordena por título, artista o recientes.\n\n" +
            "Las que llevan la marca «Duplicada» comparten título y artista con otra carpeta. " +
            "Toca una canción para abrir su ficha en Modificar: escuchar el audio, ver la vista " +
            "previa del mapa y cambiar sus luces.",
    ),
    WIFI(
        "WiFi", "⇅", "Enviar a mis Quest",
        "Pasa mapas del móvil a las Quest por la WiFi de casa, sin cables y sin nube.\n\n" +
            "En las Quest abre esta sección y pulsa «Recibir mapas»: verás un código " +
            "de 6 dígitos. En el móvil elige el mapa, busca tus Quest y la primera " +
            "vez escribe ese código; después el emparejamiento queda guardado.\n\n" +
            "El mapa se instala solo en CustomLevels de las Quest. El receptor solo " +
            "escucha mientras esta pantalla está abierta y el código caduca al salir.",
    ),
    SETTINGS(
        "Ajustes", "⚙", "Ajustes",
        "La carpeta CustomLevels se elige una vez y la app la recuerda con permiso persistente. " +
            "Con la instalación automática activada, al crear un mapa el .zip se descomprime solo " +
            "dentro de ella y el zip temporal se borra.\n\n" +
            "En Biblioteca eliges las carpetas de música de tu dispositivo para la " +
            "sección «Música» y las escaneas. El estilo por defecto (intensidad y " +
            "colores) y los extras de Crear mapas se recuerdan " +
            "entre sesiones. En Actualizaciones puedes buscar e instalar la última versión " +
            "publicada en GitHub Releases.",
    ),
}

/**
 * Pantalla principal: navegación por secciones desde el menú de tres
 * rayitas del encabezado, sin barra inferior ni lateral.
 */
@Composable
fun MainScreen(vm: MainViewModel, createVm: CreateViewModel, musicVm: MusicViewModel, wifiVm: WifiViewModel, tab: Int, onTab: (Int) -> Unit) {
    val quest = isQuestDevice()
    val section = AppSection.entries.getOrElse(tab) { AppSection.CREATE }
    // Detectar si la carpeta CustomLevels recordada sigue accesible.
    LaunchedEffect(tab) { vm.refreshCustomLevels() }
    CompositionLocalProvider(LocalQuestUi provides quest) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .safeDrawingPadding()
        ) {
            val wide = quest || maxWidth >= 840.dp
            val content: @Composable () -> Unit = {
                when (section) {
                    AppSection.CREATE -> CreateTab(
                        createVm, vm,
                        onGoSettings = { onTab(AppSection.SETTINGS.ordinal) },
                        onSendWifi = { name, bytes ->
                            wifiVm.setPendingMap(name, bytes)
                            onTab(AppSection.WIFI.ordinal)
                        },
                    )
                    AppSection.MUSIC -> MusicTab(
                        musicVm,
                        onCreateMap = { track, details ->
                            createVm.pickAudio(
                                Uri.parse(track.uri),
                                titleHint = details?.title,
                                artistHint = details?.artist,
                            )
                            onTab(AppSection.CREATE.ordinal)
                        },
                        onGoSettings = { onTab(AppSection.SETTINGS.ordinal) },
                    )
                    AppSection.MODIFY -> ModifyTab(
                        vm,
                        onGoLibrary = { onTab(AppSection.LIBRARY.ordinal) },
                        onSendWifi = { name, bytes ->
                            wifiVm.setPendingMap(name, bytes)
                            onTab(AppSection.WIFI.ordinal)
                        },
                    )
                    AppSection.SCENARIOS -> ScenariosTab(vm)
                    AppSection.LIBRARY -> LibraryTab(
                        vm,
                        onSong = { song ->
                            vm.openSongFolder(song.ref, ficha = song)
                            onTab(AppSection.MODIFY.ordinal)
                        },
                        onGoSettings = { onTab(AppSection.SETTINGS.ordinal) },
                    )
                    AppSection.WIFI -> WifiTab(wifiVm, onGoSettings = { onTab(AppSection.SETTINGS.ordinal) })
                    AppSection.SETTINGS -> SettingsTab(vm, musicVm, wifiVm, createVm)
                }
            }
            // Sin barra inferior ni lateral: las secciones viven en el
            // menú de tres rayitas del encabezado, como el prototipo.
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.fillMaxHeight()
                        .widthIn(max = if (wide) 980.dp else 720.dp)
                        .fillMaxWidth()
                ) {
                    Header(section, onTab = onTab)
                    Box(Modifier.weight(1f)) { content() }
                }
            }
        }
    }
}

/** Encabezado del prototipo: título de la sección, ayuda y menú de secciones. */
@Composable
private fun Header(section: AppSection, onTab: (Int) -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().background(ProtoHeader)
            .padding(
                horizontal = if (LocalQuestUi.current) 28.dp else 18.dp,
                vertical = if (LocalQuestUi.current) 16.dp else 12.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (section == AppSection.CREATE) "⌂" else section.glyph,
            color = Color.White,
            fontSize = if (LocalQuestUi.current) 30.sp else 24.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            section.title,
            fontSize = if (LocalQuestUi.current) 28.sp else 21.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.weight(1f),
        )
        HelpButton(section.title, section.help)
        Box {
            Box(
                Modifier.size(if (LocalQuestUi.current) 64.dp else 48.dp)
                    .clickable { menuOpen = true },
                contentAlignment = Alignment.Center,
            ) {
                Text("☰", color = Color.White, fontSize = if (LocalQuestUi.current) 34.sp else 27.sp, fontWeight = FontWeight.Bold)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                AppSection.entries.forEach { s ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                "${s.glyph}  ${s.label}" + if (s == section) "  ✓" else "",
                                color = Color.White,
                                fontSize = if (LocalQuestUi.current) 20.sp else 16.sp,
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                        onClick = { menuOpen = false; onTab(s.ordinal) },
                    )
                }
            }
        }
    }
}

/** Icono ℹ️ que abre la ayuda en un diálogo, para mantener la pantalla limpia. */
@Composable
internal fun HelpButton(title: String, text: String) {
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier
            .size(if (LocalQuestUi.current) 56.dp else 44.dp)
            .clickable { open = true },
        contentAlignment = Alignment.Center,
    ) {
        // Círculo con borde y «i» clara, como en las imágenes objetivo
        // (el emoji ℹ️ salía como círculo gris macizo).
        Box(
            Modifier
                .size(if (LocalQuestUi.current) 40.dp else 30.dp)
                .border(1.5.dp, Color.White.copy(alpha = 0.75f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "i",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = if (LocalQuestUi.current) 22.sp else 17.sp,
            )
        }
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(text)
                }
            },
            confirmButton = {
                TextButton(onClick = { open = false }, modifier = Modifier.questMinHeight(56.dp)) {
                    Text("Entendido")
                }
            },
        )
    }
}

/** Columna con scroll para las secciones que no son el mosaico. */
@Composable
internal fun SectionColumn(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(ProtoBackground)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 20.dp),
        // Columna continua del prototipo: bloques pegados, sin huecos
        // entre tarjetas flotantes.
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) { content() }
}

/**
 * Dificultades de la canción instalada, en los dos modos (dos sables y un
 * solo sable): añadir las que falten, generadas con el audio y el BPM del
 * mapa, o quitar las que sobren, siempre con respaldo. Solo carpeta
 * instalada, no .zip. Los conjuntos especiales no se tocan.
 */
@Composable
private fun DifficultySection(st: UiState, vm: MainViewModel) {
    val summary = st.summary ?: return
    val plan = summary.difficultyPlan
    val enabled = st.busy == null
    val totalPresent = plan.present.size + plan.oneSaberPresent.size

    Section(
        "Dificultades",
        help = "Añade las dificultades que le falten al mapa, con dos sables o " +
            "con un solo sable: se generan con el audio y el BPM de la canción, " +
            "con tus extras de paredes, bombas, arcos y cadenas, y con luces. " +
            "Las que ya tienes no se tocan. También puedes quitar dificultades " +
            "que sobren. Todo se guarda en la misma carpeta con copia de " +
            "seguridad previa.",
    ) {
        if (plan.otherCharacteristics.isNotEmpty()) {
            Text(
                "Este mapa también trae conjuntos especiales (${plan.otherCharacteristics.joinToString(", ")}): " +
                    "no se tocan.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
            )
            Spacer(Modifier.height(8.dp))
        }
        Text("Dos sables", fontWeight = FontWeight.SemiBold)
        DifficultySetRows(
            keyPrefix = "standard",
            songFolderName = st.songFolderName,
            present = plan.present,
            missing = plan.missing,
            totalPresent = totalPresent,
            enabled = enabled,
            allPresentText = "El mapa ya tiene las cinco dificultades de dos sables.",
            onAdd = { vm.addDifficulties(it) },
            onRemove = { vm.removeDifficulties(it) },
        )
        Spacer(Modifier.height(12.dp))
        Text("Un solo sable", fontWeight = FontWeight.SemiBold)
        DifficultySetRows(
            keyPrefix = "onesaber",
            songFolderName = st.songFolderName,
            present = plan.oneSaberPresent,
            missing = plan.oneSaberMissing,
            totalPresent = totalPresent,
            enabled = enabled,
            allPresentText = "El mapa ya tiene las cinco dificultades de un solo sable.",
            onAdd = { vm.addDifficulties(it, oneSaber = true) },
            onRemove = { vm.removeDifficulties(it, oneSaber = true) },
        )
    }
}

/** Filas de un conjunto de dificultades (un modo) con añadir/quitar. */
@Composable
private fun DifficultySetRows(
    keyPrefix: String,
    songFolderName: String?,
    present: List<MapDifficulty>,
    missing: List<MapDifficulty>,
    totalPresent: Int,
    enabled: Boolean,
    allPresentText: String,
    onAdd: (Set<MapDifficulty>) -> Unit,
    onRemove: (Set<MapDifficulty>) -> Unit,
) {
    var toAdd by remember(keyPrefix, songFolderName, missing) {
        mutableStateOf<Set<MapDifficulty>>(emptySet())
    }
    var toRemove by remember(keyPrefix, songFolderName, present) {
        mutableStateOf<Set<MapDifficulty>>(emptySet())
    }
    var confirmRemove by remember(keyPrefix) { mutableStateOf(false) }
    val remainingAfterRemove = totalPresent - toRemove.size

    MapDifficulty.entries.forEach { d ->
        val isPresent = d in present
        val checked = if (isPresent) d in toRemove else d in toAdd
        fun toggle() {
            if (isPresent) {
                toRemove = if (checked) toRemove - d else toRemove + d
            } else {
                toAdd = if (checked) toAdd - d else toAdd + d
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .questMinHeight(64.dp)
                .clickable(enabled = enabled) { toggle() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = checked,
                onCheckedChange = { toggle() },
                enabled = enabled,
            )
            Column {
                Text(d.label)
                Text(
                    when {
                        isPresent && checked -> "En el mapa · se quitará"
                        isPresent -> "En el mapa"
                        checked -> "Falta · se añadirá"
                        else -> "Falta"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    if (missing.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { onAdd(toAdd) },
            enabled = enabled && toAdd.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
        ) { Text("Añadir seleccionadas") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { onAdd(missing.toSet()) },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
        ) { Text("Añadir todas las que faltan") }
    } else {
        Spacer(Modifier.height(8.dp))
        Text(
            allPresentText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (toRemove.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        if (remainingAfterRemove < 1) {
            Text(
                "Debe quedar al menos una dificultad: desmarca alguna para poder quitar el resto.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(8.dp))
        }
        OutlinedButton(
            onClick = { confirmRemove = true },
            enabled = enabled && remainingAfterRemove >= 1,
            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
        ) { Text("Quitar seleccionadas") }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Quitar dificultades") },
            text = {
                Text(
                    "Se quitarán ${toRemove.sortedBy { it.rank }.joinToString(", ") { it.label }} " +
                        "de la carpeta de la canción. Antes se guarda una copia de seguridad " +
                        "para poder restaurarlas."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    onRemove(toRemove)
                    toRemove = emptySet()
                }) { Text("Quitar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false }) { Text("Cancelar") }
            },
        )
    }
}

/**
 * Letra flotante en la canción instalada: buscar en LRCLIB, importar
 * .lrc o pegar, colores actual/siguiente y aplicar a las dificultades
 * existentes con respaldo. Necesita Chroma y Noodle Extensions.
 */
@Composable
private fun ModifyLyricsSection(st: UiState, vm: MainViewModel) {
    var pasteDialog by remember { mutableStateOf(false) }
    var colorDialog by remember { mutableStateOf<String?>(null) }
    val lyricsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) vm.importModifyLyrics(uri) }
    val busy = st.busy != null

    Section(
        "Letra flotante",
        help = "Añade o cambia la letra flotante de esta canción instalada sin tocar " +
            "sus notas ni sus luces. «Buscar letra» la busca sincronizada en LRCLIB " +
            "por título y artista y solo la aplica si la duración encaja con el audio; " +
            "si no, importa un .lrc o pégala a mano. Al aplicarla se guarda un respaldo " +
            "de los originales para poder restaurar. Necesita los mods Chroma y " +
            "Noodle Extensions en las Quest.",
    ) {
        Text(
            when {
                st.lyricLines.isNotEmpty() ->
                    "Letra lista: ${st.lyricLines.size} líneas" +
                        (st.lyricsSource?.let { " · $it" } ?: "") +
                        if (st.songHasLyrics) " (sustituirá la que ya tiene)" else ""
                st.songHasLyrics ->
                    "Esta canción ya tiene letra flotante. Busca, importa o pega otra para cambiarla."
                else ->
                    "La letra de la canción flotando arriba. Necesita Chroma y Noodle Extensions."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Text("Posición", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LyricsPosition.entries.forEach { pos ->
                GlassPill(
                    label = pos.label,
                    selected = st.lyricsPosition == pos,
                    enabled = !busy,
                    onClick = { vm.setModifyLyricsPosition(pos) },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("Estilo", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LyricsStyle.entries.forEach { styleOption ->
                GlassPill(
                    label = styleOption.label,
                    selected = st.lyricsStyle == styleOption,
                    enabled = !busy,
                    onClick = { vm.setModifyLyricsStyle(styleOption) },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("Efecto", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LyricsEffect.entries.forEach { effect ->
                GlassPill(
                    label = effect.label,
                    selected = st.lyricsEffect == effect,
                    enabled = !busy,
                    onClick = { vm.setModifyLyricsEffect(effect) },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Colores",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            GlassPill("Frase actual", selected = false, enabled = !busy) { colorDialog = "actual" }
            Box(
                Modifier.size(28.dp).clip(CircleShape)
                    .background(st.lyricsCurrentColor.toColor())
                    .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                    .clickable(enabled = !busy) { colorDialog = "actual" }
            )
            GlassPill("Siguiente", selected = false, enabled = !busy) { colorDialog = "siguiente" }
            Box(
                Modifier.size(28.dp).clip(CircleShape)
                    .background(st.lyricsNextColor.toColor())
                    .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                    .clickable(enabled = !busy) { colorDialog = "siguiente" }
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlassPill(
                label = if (st.lyricsSearching) "Buscando…" else "Buscar letra",
                selected = false,
                enabled = !busy && !st.lyricsSearching,
                onClick = vm::searchModifyLyrics,
            )
            GlassPill(
                label = "Importar .lrc",
                selected = false,
                enabled = !busy,
                onClick = { lyricsLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*")) },
            )
            GlassPill(
                label = "Pegar letra",
                selected = false,
                enabled = !busy,
                onClick = { pasteDialog = true },
            )
            if (st.lyricLines.isNotEmpty()) {
                GlassPill(
                    label = "Quitar letra lista",
                    selected = false,
                    enabled = !busy,
                    onClick = vm::clearModifyLyrics,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Ajuste de tiempo: " +
                    (if (st.lyricsOffsetSec > 0) "+" else "") +
                    String.format("%.1f", st.lyricsOffsetSec).replace('.', ',') + " s",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            GlassPill("−0,5 s", selected = false, enabled = !busy) { vm.shiftModifyLyricsOffset(-0.5) }
            Spacer(Modifier.width(8.dp))
            GlassPill("+0,5 s", selected = false, enabled = !busy) { vm.shiftModifyLyricsOffset(0.5) }
        }
        st.lyricsNotice?.let { notice ->
            Spacer(Modifier.height(8.dp))
            Text(
                notice,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = vm::applyLyricsToSong,
            enabled = !busy && st.lyricLines.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
        ) { Text(if (st.songHasLyrics) "Cambiar la letra de la canción" else "Aplicar letra a la canción") }
        if (st.songHasLyrics) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = vm::removeLyricsFromSong,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
            ) { Text("Quitar la letra de la canción") }
        }
    }

    if (colorDialog == "actual") {
        ColorDialog(
            title = "Color de la frase actual",
            initial = st.lyricsCurrentColor,
            onDismiss = { colorDialog = null },
            onConfirm = { vm.setModifyLyricsCurrentColor(it); colorDialog = null },
        )
    }
    if (colorDialog == "siguiente") {
        ColorDialog(
            title = "Color de la frase siguiente",
            initial = st.lyricsNextColor,
            onDismiss = { colorDialog = null },
            onConfirm = { vm.setModifyLyricsNextColor(it); colorDialog = null },
        )
    }
    if (pasteDialog) {
        var pasted by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pasteDialog = false },
            title = { Text("Pegar letra") },
            text = {
                Column {
                    Text(
                        "Pega la letra con tiempos LRC ([01:23.45] frase) o solo el texto: " +
                            "sin tiempos se reparte por la canción y luego ajustas el tiempo.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = pasted,
                        onValueChange = { pasted = it },
                        placeholder = { Text("[00:12.00] Primera frase…") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
                        minLines = 6,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.applyPastedModifyLyrics(pasted)
                        pasteDialog = false
                    },
                    enabled = pasted.isNotBlank(),
                    modifier = Modifier.questMinHeight(56.dp),
                ) { Text("Usar esta letra", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(
                    onClick = { pasteDialog = false },
                    modifier = Modifier.questMinHeight(56.dp),
                ) { Text("Cancelar") }
            },
        )
    }
}

/** Sección «Modificar música»: ficha de la canción y luces, desde carpeta o .zip. */
@Composable
private fun ModifyTab(vm: MainViewModel, onGoLibrary: () -> Unit, onSendWifi: (String, ByteArray) -> Unit) {
    val st by vm.state.collectAsStateWithLifecycle()

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.openZip(uri)
    }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.save(uri)
    }
    // Alternativa al selector de documentos, por si en Quest no responde bien.
    val openAltLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.openZip(uri)
    }
    // Carpeta de una canción suelta (fuera de CustomLevels o sin elegirla aún).
    val songFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) vm.openPickedSongFolder(uri) }
    val quest = LocalQuestUi.current
    var coverDialog by remember { mutableStateOf(false) }

    SectionColumn {
        Button(
            onClick = onGoLibrary,
            enabled = st.busy == null,
            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
        ) { Text("Elegir de Mis músicas") }
        OutlinedButton(
            onClick = { songFolderLauncher.launch(null) },
            enabled = st.busy == null,
            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
        ) { Text("Abrir carpeta de canción…") }
        OutlinedButton(
            onClick = { openLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
            enabled = st.busy == null,
            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
        ) { Text(if (st.summary == null) "Abrir mapa (.zip)" else "Abrir otro mapa (.zip)") }
        if (quest) {
            OutlinedButton(
                onClick = { openAltLauncher.launch("application/zip") },
                enabled = st.busy == null,
                modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
            ) { Text("Abrir con otro selector") }
        }

        st.error?.let { ErrorCard(it, vm::dismissError) }

        val summary = st.summary
        if (summary != null) {
            SongFicha(st, onCoverClick = if (st.sourceIsFolder && st.busy == null) ({ coverDialog = true }) else null)

            OutlinedButton(
                onClick = {
                    vm.currentMapZip()?.let { (name, bytes) -> onSendWifi(name, bytes) }
                },
                enabled = st.busy == null,
                modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
            ) { Text("Enviar a mis Quest por WiFi") }

            if (st.sourceIsFolder) {
                if (coverDialog) {
                    CoverSearchDialog(
                        resetKey = "modify-${st.songFolderName}-${summary.songName}-${summary.songAuthor}",
                        initialTitle = summary.songName,
                        initialArtist = summary.songAuthor,
                        currentCover = st.currentCover ?: st.ficha?.cover,
                        applyLabel = "Usar esta carátula",
                        enabled = st.busy == null,
                        onDismiss = { coverDialog = false },
                        onApply = vm::applyCover,
                    )
                }
                DifficultySection(st, vm)
                ModifyLyricsSection(st, vm)
            }

            if (st.sourceIsFolder && st.backupPath != null && st.results == null) {
                Section("Respaldo") {
                    Text(
                        "Hay un respaldo de los originales en ${st.backupPath}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = vm::restoreSongFolderBackup,
                        enabled = st.busy == null,
                        modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                    ) { Text("Restaurar original (respaldo)") }
                }
            }

            Section(
                "Luces",
                help = "Elige las dificultades a las que se les genera el show de luces. " +
                    "Las luces que ya tenga cada una se sustituyen; las notas no se tocan.",
            ) {
                summary.difficulties.forEach { d ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .questMinHeight(64.dp)
                            .clickable(enabled = st.busy == null) { vm.toggleDifficulty(d.ref.fileName) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = d.ref.fileName in st.selected,
                            onCheckedChange = { vm.toggleDifficulty(d.ref.fileName) },
                            enabled = st.busy == null,
                        )
                        Column {
                            Text(d.ref.label)
                            val lights = if (d.existingLights == 0) "sin luces" else "${d.existingLights} luces (se sustituyen)"
                            Text(
                                "${d.noteCount} notas · $lights · ${d.format.name.lowercase()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Intensidad", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                IntensityPicker(st.intensity, enabled = st.busy == null, onPick = vm::setIntensity)
            }

            Section(
                "Entorno",
                help = "El entorno es el escenario del mapa. Las luces clásicas que genera la app " +
                    "se ven en los entornos clásicos; en algunos modernos pueden no mostrarse, " +
                    "y por eso a veces se propone cambiarlo.",
            ) {
                if (!summary.classicEnvironment) {
                    Text(
                        "El entorno de este mapa (${prettyEnv(summary.environment)}) puede no mostrar estas luces. Te propongo uno clásico.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                EnvironmentPicker(environmentOptions(), st.environment, enabled = st.busy == null, onPick = vm::setEnvironment)
            }

            ScenarioSection(st, vm)

            Section("Colores") {
                val coverBytes = st.currentCover ?: st.ficha?.cover
                val coverColors = remember(coverBytes) {
                    dev.saberlights.android.CoverColorsExtractor.fromBytes(coverBytes)
                }
                var manualBackup by remember(coverBytes) {
                    mutableStateOf<Pair<Boolean, dev.saberlights.core.map.MapColors>?>(null)
                }
                ColorSection(
                    useCustom = st.useCustomColors,
                    colors = st.colors,
                    enabled = st.busy == null,
                    onUseCustom = vm::setUseCustomColors,
                    onPreset = vm::applyPreset,
                    onColor = vm::setColor,
                    coverColors = coverColors,
                    onUseCoverColors = {
                        coverColors?.let {
                            if (manualBackup == null) manualBackup = st.useCustomColors to st.colors
                            vm.applyPreset(it)
                        }
                    },
                    onRestoreManualColors = manualBackup?.let { (wasCustom, manual) ->
                        {
                            if (wasCustom) vm.applyPreset(manual) else vm.setUseCustomColors(false)
                            manualBackup = null
                        }
                    },
                )
            }

            Button(
                onClick = vm::generate,
                enabled = st.canGenerate,
                modifier = Modifier.fillMaxWidth().height(if (quest) 64.dp else 52.dp),
            ) { Text("Generar luces", fontSize = 16.sp) }
        }

        st.busy?.let { msg ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(msg)
                val p = st.progress
                if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        st.notice?.let { Hint(it) }

        val results = st.results
        if (results != null) {
            Section("Listo") {
                results.forEach { r ->
                    Text("${r.difficulty.label}: ${r.eventCount} eventos de luz")
                }
                Spacer(Modifier.height(8.dp))
                if (st.sourceIsFolder) {
                    Button(
                        onClick = vm::saveToSongFolder,
                        enabled = st.busy == null && st.folderSavedTo == null,
                        modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                    ) { Text("Guardar en la carpeta") }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { saveLauncher.launch(st.outputName ?: "mapa (luces).zip") },
                        enabled = st.busy == null,
                        modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                    ) { Text("Guardar también como .zip") }
                } else {
                    Button(
                        onClick = { saveLauncher.launch(st.outputName ?: "mapa (luces).zip") },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                        modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                    ) { Text("Guardar .zip") }
                }
                if (!st.sourceIsFolder && st.customLevels is CustomLevelsStatus.Accessible && st.installedTo == null) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = vm::installNow,
                        enabled = st.busy == null,
                        modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                    ) { Text("Instalar en CustomLevels") }
                }
                if (quest) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = vm::saveToDownloads,
                        modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                    ) { Text("Guardar en Descargas de las Quest") }
                }
                st.folderSavedTo?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = MaterialTheme.colorScheme.primary)
                }
                if (st.sourceIsFolder && st.backupPath != null) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = vm::restoreSongFolderBackup,
                        enabled = st.busy == null,
                        modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                    ) { Text("Restaurar original (respaldo)") }
                }
                st.savedTo?.let {
                    Spacer(Modifier.height(6.dp))
                    Text("Guardado como $it", color = MaterialTheme.colorScheme.primary)
                }
                st.installedTo?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = MaterialTheme.colorScheme.primary)
                }
                st.installError?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
            Hint(
                when {
                    st.folderSavedTo != null ->
                        "Ya está guardado en la carpeta: búscala en los niveles personalizados de Beat Saber."
                    st.sourceIsFolder ->
                        "Al guardar solo se reescriben los archivos de luces, con respaldo previo."
                    st.installedTo != null ->
                        "Ya está instalado: búscala en los niveles personalizados de Beat Saber."
                    else ->
                        "Para jugarlo, descomprime el .zip en una carpeta nueva dentro de CustomLevels, " +
                            "o elige la carpeta en Ajustes para que se instale solo."
                }
            )
        }

        st.previews?.let {
            MapPreviewSection(
                it, st.previewColors,
                subtitle = if (st.previewGenerated) "Con las luces generadas." else "El mapa tal como está ahora, antes de generar las luces.",
            )
        }
    }
}

/**
 * Carpeta CustomLevels: se elige una vez con el selector del sistema (SAF) y
 * la app la recuerda con permiso persistente. Vive en Ajustes.
 */
@Composable
internal fun CustomLevelsSection(
    status: CustomLevelsStatus,
    autoInstall: Boolean,
    enabled: Boolean,
    onPicked: (Uri) -> Unit,
    onToggleAuto: (Boolean) -> Unit,
) {
    val treeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) onPicked(uri) }

    Section(
        "Carpeta CustomLevels",
        help = "Ruta principal por defecto, la actual (ModsBeforeFriday / SongCore):\n" +
            CustomLevelsPaths.SONGCORE + "/\n\n" +
            "Solo si tu mod es el heredado (BMBF / SongLoader):\n" +
            CustomLevelsPaths.SONGLOADER + "/\n\n" +
            "El selector se abre en la ruta elegida si existe; si no, navega hasta ella a mano " +
            "y confirma el acceso. Con la instalación automática activada, al crear un mapa el " +
            ".zip se descomprime solo dentro de esta carpeta y el zip temporal se borra. " +
            "Nunca se sobrescribe una carpeta existente.",
    ) {
        when (status) {
            is CustomLevelsStatus.Accessible -> Text(
                "Detectada: ${status.folderName}",
                color = MaterialTheme.colorScheme.primary,
            )
            is CustomLevelsStatus.Inaccessible -> Text(
                "La carpeta recordada${status.folderName?.let { " ($it)" } ?: ""} ya no está accesible. Elígela de nuevo.",
                color = MaterialTheme.colorScheme.error,
            )
            CustomLevelsStatus.NotChosen -> Text(
                "Sin elegir todavía.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (status is CustomLevelsStatus.Accessible &&
            !status.folderName.equals("CustomLevels", ignoreCase = true)
        ) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Ojo: la carpeta elegida no se llama CustomLevels. Si no es la de canciones personalizadas, cámbiala abajo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(8.dp))
        // Ruta principal por defecto: SongCore (ModsBeforeFriday).
        Button(
            onClick = { treeLauncher.launch(CustomLevelsInstaller.initialPickerUri(CustomLevelsPaths.SONGCORE)) },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
        ) {
            Text(
                if (status is CustomLevelsStatus.Accessible) "Cambiar a CustomLevels (SongCore, actual)"
                else "Seleccionar CustomLevels (SongCore, actual)"
            )
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { treeLauncher.launch(CustomLevelsInstaller.initialPickerUri(CustomLevelsPaths.SONGLOADER)) },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
        ) { Text("Seleccionar CustomLevels (SongLoader, heredada)") }
        SwitchRow(
            checked = autoInstall,
            enabled = enabled,
            onToggle = onToggleAuto,
            title = "Instalar automáticamente en CustomLevels",
            detail = "Si está desactivado, solo se crea el .zip para guardarlo a mano.",
        )
    }
}

/** Fila con interruptor: título, detalle corto y Switch. */
@Composable
internal fun SwitchRow(
    checked: Boolean,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    title: String,
    detail: String? = null,
) {
    Row(
        Modifier.fillMaxWidth().questMinHeight(64.dp)
            .clickable(enabled = enabled) { onToggle(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(title, color = Color.White, fontSize = 15.sp)
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onToggle, enabled = enabled, colors = glassSwitchColors())
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun IntensityPicker(current: Intensity, enabled: Boolean, onPick: (Intensity) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Intensity.entries.forEach { i ->
            GlassPill(
                label = i.label,
                selected = current == i,
                enabled = enabled,
                onClick = { onPick(i) },
            )
        }
    }

}

/** Bloque de sección del prototipo; la ayuda larga va tras el ℹ️. */
@Composable
internal fun Section(title: String, help: String? = null, content: @Composable () -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        GlassTitle(title, help)
        content()
    }
}

@Composable
internal fun ErrorCard(msg: String, onDismiss: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF2A1418)),
        shape = RoundedCornerShape(0.dp),
        modifier = Modifier.fillMaxWidth().questMinHeight(56.dp).clickable(onClick = onDismiss),
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.error, RoundedCornerShape(4.dp)))
            Spacer(Modifier.width(10.dp))
            Text(msg, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
internal fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
    )
}

internal fun fmtBpm(bpm: Double) =
    if (bpm == Math.rint(bpm)) bpm.toInt().toString()
    else "%.2f".format(java.util.Locale.ROOT, bpm).trimEnd('0').trimEnd('.')

internal fun prettyEnv(id: String): String =
    dev.saberlights.core.map.EnvironmentCatalog.labelFor(id)
        ?: id.removeSuffix("Environment").replace(Regex("([a-z])([A-Z])"), "$1 $2")
