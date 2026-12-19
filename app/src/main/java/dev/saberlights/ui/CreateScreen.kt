package dev.saberlights.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.saberlights.android.CustomLevelsStatus
import dev.saberlights.core.mapping.ArcMode
import dev.saberlights.core.mapping.DanceStyle
import dev.saberlights.core.mapping.ExtraAmount
import dev.saberlights.core.mapping.MapDifficulty
import dev.saberlights.core.mapping.SaberMode

/** Sección «Crear mapas»: mapa completo (notas + luces + colores) a partir de una canción. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateTab(vm: CreateViewModel, styleVm: MainViewModel, onGoSettings: () -> Unit, onSendWifi: (String, ByteArray) -> Unit) {
    val st by vm.state.collectAsStateWithLifecycle()
    val style by styleVm.state.collectAsStateWithLifecycle()
    val busy = st.busy != null
    val styleBusy = style.busy != null

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.pickAudio(uri)
    }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.save(uri)
    }
    // Alternativa al selector de documentos, por si en Quest no responde bien.
    val openAltLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.pickAudio(uri)
    }
    val quest = LocalQuestUi.current
    // Posición del reproductor y petición de escuchar solo el recorte.
    var playerPositionMs by remember(st.sourceUri) { mutableIntStateOf(0) }
    var segmentSignal by remember(st.sourceUri) { mutableIntStateOf(0) }
    var coverDialog by remember(st.sourceUri) { mutableStateOf(false) }
    var audioDialog by remember(st.sourceUri) { mutableStateOf(false) }
    // Play/pausa desde el centro de la carátula (sin botón «Escuchar»).
    var playToggle by remember(st.sourceUri) { mutableIntStateOf(0) }
    var coverPlaying by remember(st.sourceUri) { mutableStateOf(false) }

    SectionColumn {
    if (!st.loaded) {
        GlassCard(Modifier.fillMaxWidth()) {
            GlassTitle("Canción")
            GlassPrimaryButton(
                label = "Elegir canción",
                enabled = !busy,
                onClick = { openLauncher.launch(arrayOf("audio/*", "application/ogg")) },
            )
            Spacer(Modifier.height(6.dp))
            Hint("mp3, ogg, m4a, wav… La app detecta el ritmo y crea el mapa.")
            if (quest) {
                Spacer(Modifier.height(8.dp))
                GlassPill("Elegir con otro selector", selected = false, enabled = !busy) {
                    openAltLauncher.launch("audio/*")
                }
            }
        }
    }

    st.error?.let { ErrorCard(it, vm::dismissError) }

    if (st.loaded) {
        // Parte 1 de la interfaz (imagen de Jonathan): tarjeta Canción glass.
        GlassCard(Modifier.fillMaxWidth()) {
            var editingMeta by remember(st.sourceUri) { mutableStateOf(false) }
            var draftTitle by remember(st.sourceUri) { mutableStateOf(st.title) }
            var draftArtist by remember(st.sourceUri) { mutableStateOf(st.artist) }
            val coverSize = if (quest) 160.dp else 112.dp
            Row(verticalAlignment = Alignment.Top) {
                // Sin etiqueta «Canción»: la carátula ocupa ese espacio, más grande.
                TappableCover(
                    cover = st.coverJpeg,
                    enabled = !busy,
                    onClick = { coverDialog = true },
                    modifier = Modifier.size(coverSize),
                    playing = coverPlaying,
                    onPlayToggle = { playToggle++ },
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    if (editingMeta) {
                        // Edición en el mismo sitio: canción arriba, artista abajo.
                        OutlinedTextField(
                            value = draftTitle, onValueChange = { draftTitle = it },
                            label = { Text("Canción") },
                            singleLine = true, enabled = !busy,
                            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = draftArtist, onValueChange = { draftArtist = it },
                            label = { Text("Artista") },
                            singleLine = true, enabled = !busy,
                            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassPill("✓ Guardar", selected = true, enabled = !busy) {
                                vm.setTitle(draftTitle.trim())
                                vm.setArtist(draftArtist.trim())
                                editingMeta = false
                            }
                            GlassPill("✕ Cancelar", selected = false, enabled = !busy) {
                                draftTitle = st.title
                                draftArtist = st.artist
                                editingMeta = false
                            }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    st.title.ifBlank { "Sin título" },
                                    fontSize = if (quest) 26.sp else 21.sp,
                                    lineHeight = if (quest) 30.sp else 25.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 2,
                                )
                                Spacer(Modifier.height(2.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        st.artist.ifBlank { "Artista desconocido" },
                                        fontSize = if (quest) 19.sp else 15.sp,
                                        color = Color(0xFF9AA6C7),
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        fmtDuration(st.durationSec),
                                        fontSize = if (quest) 19.sp else 15.sp,
                                        color = Color(0xFFC7D0EA),
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            // Nota musical: ventana flotante para modificar el audio (recorte).
                            Box(
                                Modifier
                                    .size(if (quest) 56.dp else 40.dp)
                                    .clip(CircleShape)
                                    .background(if (st.trimEnabled) Color(0xFF34348F) else Color(0xFF232E52))
                                    .border(
                                        if (st.trimEnabled) 1.5.dp else 1.dp,
                                        if (st.trimEnabled) Color(0xFF8B7CFF) else Color.White.copy(alpha = 0.14f),
                                        CircleShape,
                                    )
                                    .clickable(enabled = !busy) { audioDialog = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("♫", color = Color.White, fontSize = if (quest) 24.sp else 19.sp)
                            }
                            Spacer(Modifier.width(8.dp))
                            // Lápiz para modificar título/artista sin salir de la tarjeta.
                            Box(
                                Modifier
                                    .size(if (quest) 56.dp else 40.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF232E52))
                                    .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                                    .clickable(enabled = !busy) {
                                        draftTitle = st.title
                                        draftArtist = st.artist
                                        editingMeta = true
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("✎", color = Color.White, fontSize = if (quest) 24.sp else 19.sp)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    st.sourceUri?.let { uri ->
                        AudioPlayerRow(
                            uri,
                            toggleSignal = playToggle,
                            onPlayingChanged = { coverPlaying = it },
                            onPositionChanged = { playerPositionMs = it },
                            segmentStartMs = (st.trimStartSec * 1000).toInt(),
                            segmentEndMs = (st.trimEndSec * 1000).toInt(),
                            segmentSignal = segmentSignal,
                            waveform = true,
                        )
                    }
                }
            }
        }

        // Sin tarjeta Ritmo/BPM (Jonathan no la usa: el BPM se detecta solo
        // por dentro) y sin tarjeta Recortar suelta: el recorte vive en la
        // ventana flotante del icono ♫ de la tarjeta de la canción.
        if (audioDialog) {
            TrimDialog(
                st = st,
                enabled = !busy,
                playerPositionMs = playerPositionMs,
                onEnabled = vm::setTrimEnabled,
                onRange = vm::setTrimRange,
                onFade = vm::setTrimFade,
                onListenTrim = { segmentSignal++ },
                onPickOther = {
                    audioDialog = false
                    openLauncher.launch(arrayOf("audio/*", "application/ogg"))
                },
                onDismiss = { audioDialog = false },
            )
        }

        if (coverDialog) {
            CoverSearchDialog(
                resetKey = "create-${st.sourceName}-${st.durationSec}",
                initialTitle = st.title,
                initialArtist = st.artist,
                currentCover = st.coverJpeg,
                applyLabel = "Usar esta carátula en el mapa",
                enabled = !busy,
                onDismiss = { coverDialog = false },
                onApply = vm::setCover,
                extraActionLabel = if (st.coverLabel != null) "Usar portada generada" else null,
                onExtraAction = if (st.coverLabel != null) vm::clearCover else null,
            )
        }

        Section(
            "Estilo de Baile",
            help = "Cómo te hace moverte el mapa, solo si eliges un estilo a mano. " +
                "Sin estilo: el mapa de siempre, sin ritmo impuesto. Fluido: " +
                "movimientos amplios y suaves, con cruces elegantes y casi sin " +
                "agacharse. Latino: pasos laterales, agacharse y levantarse con " +
                "el ritmo, pensado para cumbia y reguetón. Boxeo: golpes cortos " +
                "y rápidos al frente y esquivas laterales. Agresivo: cortes " +
                "grandes, más dobles, torres y bombas en las partes fuertes. " +
                "La elección se recuerda.",
        ) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DanceStyle.entries.forEach { style ->
                    GlassPill(
                        label = style.label,
                        selected = st.danceStyle == style,
                        enabled = !busy,
                        onClick = { vm.setDanceStyle(style) },
                    )
                }
            }
        }

        Section(
            "Extras",
            help = "Cada extra se enciende o se apaga con su interruptor: apagado, " +
                "ninguno; encendido, la cantidad de la barra (pocas, normales o " +
                "muchas). Pocas es suave, pensado para ritmos tranquilos: casi no " +
                "impone extras. Las notas de punto se cortan en cualquier " +
                "dirección. En Fácil no hay paredes, bombas, arcos ni cadenas. " +
                "Las bombas y cadenas salen desde Difícil y los arcos desde Normal. " +
                "Los arcos, además de cantidad, pueden ser curvos o lineales " +
                "(casi rectos). La elección se recuerda.",
        ) {
            ExtrasAmounts(st, busy, vm)
        }

        val selectedScenario = style.scenarios.firstOrNull { it.id == st.scenarioId }
        val scenarioOptions = officialScenarioOptions() +
            style.scenarios.map {
                ScenarioOption(
                    id = "scenario:${it.id}",
                    label = it.name,
                    previewEnvironment = it.baseEnvironment,
                    badge = when (it.kind) {
                        dev.saberlights.core.ScenarioKind.CHROMA -> "Chroma · tu lista"
                        dev.saberlights.core.ScenarioKind.PLATFORM -> ".plat · solo PC"
                        dev.saberlights.core.ScenarioKind.OFFICIAL -> "Tu lista"
                    },
                )
            }
        ScenarioLightsCard(
            options = scenarioOptions,
            current = if (selectedScenario != null) "scenario:${selectedScenario.id}" else st.environment,
            enabled = !busy,
            onPick = { id ->
                when {
                    id == null -> Unit
                    id.startsWith("scenario:") ->
                        style.scenarios.firstOrNull { it.id == id.removePrefix("scenario:") }
                            ?.let { vm.setScenario(it) }
                    else -> vm.setEnvironment(id)
                }
            },
            intensity = style.intensity,
            intensityEnabled = !busy && !styleBusy,
            onIntensity = styleVm::setIntensity,
            help = "El escenario del mapa nuevo: desliza las miniaturas y toca " +
                "una para verla en grande y elegirla. Puede ser un escenario " +
                "oficial o uno guardado en tu lista (sección Escenarios). Si es " +
                "de la comunidad (Chroma), necesitas el mod Chroma para verlo; " +
                "sin él se juega con su base oficial. Los datos Chroma solo " +
                "entran si se copiaron de dificultades v3, que es el formato " +
                "que genera la app.\n\n" +
                "Si además usas colores propios, pisan el esquema de colores del " +
                "mapa y pueden cambiar el aspecto del escenario.\n\n" +
                "Debajo de la intensidad eliges las dificultades a crear y los " +
                "sables. Dos sables: el modo de siempre, rojo y azul. Un solo " +
                "sable: notas de un solo color con flujo de una mano y algo " +
                "menos de densidad. Ambos: la misma canción lleva los dos " +
                "modos y en el juego eliges cuál jugar, sin duplicar la " +
                "música. La elección se recuerda.",
            detail = {
                if (selectedScenario != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        scenarioDetail(selectedScenario),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    createScenarioWarnings(selectedScenario).forEach { w ->
                        Text(
                            "⚠ $w",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    if (style.useCustomColors) {
                        Text(
                            "⚠ Tienes colores propios activados: pisarán el esquema de " +
                                "colores y pueden cambiar el aspecto del escenario.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            },
            belowIntensity = {
                // Dificultad y Sables dentro de la misma tarjeta, debajo
                // de la intensidad de luces, como la imagen de Jonathan.
                LabeledPillRow("Dificultad") {
                    MapDifficulty.entries.forEach { d ->
                        GlassPill(
                            label = if (d == MapDifficulty.EXPERT_PLUS) "Experto +" else d.label,
                            selected = d in st.difficulties,
                            enabled = !busy,
                            dot = difficultyDot(d),
                            onClick = { vm.toggleDifficulty(d) },
                        )
                    }
                }
                LabeledPillRow("Sables") {
                    SaberMode.entries.forEach { mode ->
                        val sel = st.saberMode == mode
                        GlassPill(
                            label = if (sel) "✓ ${mode.label}" else mode.label,
                            selected = sel,
                            enabled = !busy,
                            onClick = { vm.setSaberMode(mode) },
                        )
                    }
                }
            },
        )

        // Tarjeta Colores nueva, como la imagen de Jonathan: el
        // interruptor es «Colores de la carátula», no «Usar mis colores».
        ColorsCard(
            useCustom = style.useCustomColors,
            colors = style.colors,
            enabled = !busy && !styleBusy,
            onUseCustom = styleVm::setUseCustomColors,
            onPreset = styleVm::applyPreset,
            onColor = styleVm::setColor,
            coverColors = st.coverColors,
            help = "Activa «Colores de la carátula» para que sables, luces " +
                "y paredes tomen los colores de la portada elegida; al " +
                "desactivarlo vuelven tus colores manuales o la paleta " +
                "elegida. Toca una fila para cambiar ese color.",
        )

        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            GlassPrimaryButton(
                label = "Crear mapa",
                enabled = st.canCreate,
                modifier = Modifier.fillMaxWidth(if (quest) 0.5f else 0.72f),
                onClick = {
                    val autoInstaller: (suspend (ByteArray) -> String)? =
                        if (style.autoInstallCustomLevels && style.customLevels is CustomLevelsStatus.Accessible) {
                            { bytes -> styleVm.installToCustomLevels(bytes, st.title) }
                        } else null
                    vm.create(
                        StyleSettings(style.intensity, if (style.useCustomColors) style.colors else null),
                        scenario = style.scenarios.firstOrNull { it.id == st.scenarioId },
                        autoInstaller = autoInstaller,
                    )
                },
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                when {
                    style.customLevels is CustomLevelsStatus.Accessible && style.autoInstallCustomLevels ->
                        "Se instalará solo en CustomLevels."
                    style.customLevels is CustomLevelsStatus.Accessible ->
                        "CustomLevels detectada; instalación automática desactivada."
                    else -> "Sin carpeta CustomLevels: guardarás el .zip a mano."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            GlassPill("Ajustes", selected = false, enabled = !busy, onClick = onGoSettings)
        }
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

    val stats = st.stats
    if (stats != null) {
        Section("Mapa listo") {
            st.finalBpm?.let {
                Text("${fmtBpm(it)} BPM · Baile ${st.effectiveDanceStyle.label} · ${st.saberMode.label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
            }
            stats.forEach { s ->
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        s.difficulty.label +
                            if (s.characteristic == "OneSaber") " · un sable" else "",
                        Modifier.weight(1f), fontWeight = FontWeight.SemiBold,
                    )
                    Text("${s.notes} notas · ${"%.1f".format(s.nps)} por segundo", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val extras = listOf(
                    s.dotNotes to "de punto", s.walls to "paredes", s.bombs to "bombas",
                    s.arcs to "arcos", s.chains to "cadenas",
                ).filter { it.first > 0 }.joinToString(" · ") { "${it.first} ${it.second}" }
                if (extras.isNotEmpty()) {
                    Text(
                        extras,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { vm.outputZip()?.let { (name, bytes) -> onSendWifi(name, bytes) } },
                modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
            ) { Text("Enviar a mis Quest por WiFi") }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { saveLauncher.launch(st.outputName ?: "mapa.zip") },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
            ) { Text("Guardar .zip") }
            if (style.customLevels is CustomLevelsStatus.Accessible && st.installedTo == null) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { vm.installNow { bytes -> styleVm.installToCustomLevels(bytes, st.title) } },
                    enabled = !busy,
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
        st.previews?.let { MapPreviewSection(it, st.previewColors) }
        Hint(
            if (st.installedTo != null) {
                "Ya está instalado: búscala en los niveles personalizados de Beat Saber."
            } else {
                "Para jugarlo, descomprime el .zip en una carpeta nueva dentro de CustomLevels, " +
                    "o elige la carpeta en Ajustes para que se instale solo."
            }
        )
    }
    }
}

/**
 * Tarjeta Extras como la imagen de Jonathan: cada extra con su nombre e
 * interruptor azul grande, y debajo la barra segmentada de cantidad
 * (Pocas / Normales / Muchas). Interruptor apagado = ninguno de ese
 * extra; por eso no hay opción «Ninguno» en la barra, tampoco en arcos.
 * Compartida entre Crear y Ajustes.
 */
@Composable
internal fun ExtrasAmounts(st: CreateState, busy: Boolean, vm: CreateViewModel) {
    ExtraSwitchRow("Notas de punto", st.dotNotes, !busy, vm::setDotNotes)
    ExtraSwitchRow("Paredes", st.walls, !busy, vm::setWalls)
    ExtraSwitchRow("Bombas", st.bombs, !busy, vm::setBombs)
    // Arcos: cantidad igual que los demás extras, sin «Ninguno» (para
    // eso está el interruptor). La forma (curvos/lineales) queda en dos
    // pastillas pequeñas bajo la barra, solo con los arcos encendidos.
    var lastArcShape by rememberSaveable {
        mutableStateOf(
            if (st.arcMode == ArcMode.LINEAR) ArcMode.LINEAR.name else ArcMode.CURVED.name
        )
    }
    if (st.arcMode != ArcMode.NONE) lastArcShape = st.arcMode.name
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Arcos",
            fontSize = 16.sp,
            color = Color.White,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = st.arcMode != ArcMode.NONE,
            onCheckedChange = {
                vm.setArcMode(
                    if (it) ArcMode.valueOf(lastArcShape) else ArcMode.NONE
                )
            },
            enabled = !busy,
            colors = glassSwitchColors(),
            modifier = Modifier.questMinHeight(52.dp),
        )
    }
    Spacer(Modifier.height(6.dp))
    ExtraAmountBar(
        current = if (st.arcMode == ArcMode.NONE) ExtraAmount.NONE else st.arcs,
        enabled = !busy,
    ) { amount ->
        if (st.arcMode == ArcMode.NONE) vm.setArcMode(ArcMode.valueOf(lastArcShape))
        vm.setArcs(amount)
    }
    if (st.arcMode != ArcMode.NONE) {
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ArcShapePill("Curvos", st.arcMode == ArcMode.CURVED, !busy) {
                vm.setArcMode(ArcMode.CURVED)
            }
            ArcShapePill("Lineales", st.arcMode == ArcMode.LINEAR, !busy) {
                vm.setArcMode(ArcMode.LINEAR)
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    ExtraSwitchRow("Cadenas", st.chains, !busy, vm::setChains)
}

/** Pastilla pequeña de forma de arco (curvos o lineales). */
@Composable
private fun ArcShapePill(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .heightIn(min = if (LocalQuestUi.current) 52.dp else 36.dp)
            .clip(shape)
            .background(if (selected) Color(0xFF34348F) else Color(0xFF1E2947))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) Color(0xFF8B7CFF) else Color.White.copy(alpha = 0.10f),
                shape = shape,
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/**
 * Barra segmentada de cantidad, como la imagen: Pocas / Normales /
 * Muchas en una sola barra redondeada, la elegida en gris claro. Con el
 * extra apagado ninguna va marcada y tocar un tramo lo enciende con esa
 * cantidad.
 */
@Composable
private fun ExtraAmountBar(
    current: ExtraAmount,
    enabled: Boolean,
    onPick: (ExtraAmount) -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF111A30))
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ExtraAmount.entries.filter { it != ExtraAmount.NONE }.forEach { amount ->
            val selected = current == amount
            val segShape = RoundedCornerShape(10.dp)
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = if (LocalQuestUi.current) 54.dp else 40.dp)
                    .clip(segShape)
                    .background(if (selected) Color(0xFF5B6B8C) else Color.Transparent)
                    .clickable(enabled = enabled) { onPick(amount) }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    amount.label,
                    color = when {
                        selected -> Color.White
                        current == ExtraAmount.NONE ->
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 15.sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * Extra como en la imagen: nombre a la izquierda e interruptor azul
 * grande a la derecha, con la barra de cantidad debajo. Al apagarlo y
 * volver a encenderlo se recupera la última cantidad elegida.
 */
@Composable
private fun ExtraSwitchRow(
    title: String,
    current: ExtraAmount,
    enabled: Boolean,
    onPick: (ExtraAmount) -> Unit,
) {
    var lastAmount by rememberSaveable(title) {
        mutableStateOf(
            if (current == ExtraAmount.NONE) ExtraAmount.NORMAL.name else current.name
        )
    }
    if (current != ExtraAmount.NONE) lastAmount = current.name
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            fontSize = 16.sp,
            color = Color.White,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = current != ExtraAmount.NONE,
            onCheckedChange = {
                onPick(if (it) ExtraAmount.valueOf(lastAmount) else ExtraAmount.NONE)
            },
            enabled = enabled,
            colors = glassSwitchColors(),
            modifier = Modifier.questMinHeight(52.dp),
        )
    }
    Spacer(Modifier.height(6.dp))
    ExtraAmountBar(current, enabled, onPick)
    Spacer(Modifier.height(12.dp))
}

/** Interruptor azul con bola blanca, como los de la imagen. */
@Composable
internal fun glassSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = Color.White,
    checkedTrackColor = Color(0xFF3D6BFF),
    checkedBorderColor = Color.Transparent,
    uncheckedThumbColor = Color.White,
    uncheckedTrackColor = Color(0xFF3A4566),
    uncheckedBorderColor = Color.Transparent,
)

private fun fmtDuration(sec: Double): String {
    val s = sec.toInt()
    return "%d:%02d".format(s / 60, s % 60)
}

/** Punto de color de cada dificultad, como en la imagen de referencia. */
private fun difficultyDot(d: MapDifficulty): Color = when (d) {
    MapDifficulty.EASY -> Color(0xFF35B6E8)
    MapDifficulty.NORMAL -> Color(0xFF2ECC71)
    MapDifficulty.HARD -> Color(0xFFF39C12)
    MapDifficulty.EXPERT -> Color(0xFFE74C3C)
    MapDifficulty.EXPERT_PLUS -> Color(0xFF9B6BFF)
}

/**
 * Fila con etiqueta a la izquierda y pastillas a la derecha, con
 * desplazamiento horizontal si no caben (Dificultad y Sables dentro de
 * la tarjeta del escenario, debajo de la intensidad de luces).
 */
@Composable
private fun LabeledPillRow(label: String, pills: @Composable () -> Unit) {
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            fontSize = if (LocalQuestUi.current) 18.sp else 15.sp,
            color = Color.White,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(if (LocalQuestUi.current) 140.dp else 92.dp),
        )
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { pills() }
    }
}
