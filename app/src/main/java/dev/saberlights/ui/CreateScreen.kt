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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.saberlights.android.CustomLevelsStatus
import dev.saberlights.core.mapping.ArcMode
import dev.saberlights.core.mapping.DanceStyle
import dev.saberlights.core.mapping.ExtraAmount
import dev.saberlights.core.mapping.MapDifficulty
import dev.saberlights.core.LyricsPosition
import dev.saberlights.core.LyricsEffect
import dev.saberlights.core.LyricsStyle
import dev.saberlights.core.mapping.RhythmSource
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
    val lyricsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importLyrics(uri)
    }
    var lyricsPasteDialog by remember(st.sourceUri) { mutableStateOf(false) }
    // Qué color del karaoke se está editando: "actual", "siguiente" o null.
    var lyricsColorDialog by remember { mutableStateOf<String?>(null) }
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
        ScenarioHero(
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
        )

        // Zona de música: bloque a todo el ancho, de borde a borde y sin
        // esquinas redondas ni margen lateral, como el bloque del
        // escenario, para no romper la columna continua. El degradado con
        // los colores de la carátula es el fondo de todo el bloque. Sin el
        // texto «CANCIÓN», para que la carátula sea más grande; el play
        // sigue en el centro de la carátula y debajo van la onda tocable
        // (no barra lineal) y la duración/tiempo.
        // El degradado sale de los colores dominantes de la carátula (los
        // mismos que detecta «Colores de la carátula»), oscurecidos un poco
        // para que el texto blanco se lea; al cambiar la carátula se
        // actualiza solo. Sin carátula o sin colores detectados, reserva
        // celeste a violeta como la imagen.
        val songGradient = st.coverColors?.let { cc ->
            listOf(cc.saberLeft, cc.saberRight).map { c ->
                Color(c.r * 0.72f, c.g * 0.72f, c.b * 0.72f)
            }
        } ?: listOf(Color(0xFF1FA8C9), Color(0xFF4A7DE0), Color(0xFF7B3FE4))
        Box(
            Modifier.fillMaxWidth()
                .background(Brush.horizontalGradient(songGradient)),
        ) {
            Column(
                Modifier.padding(
                    horizontal = if (quest) 24.dp else 18.dp,
                    vertical = if (quest) 22.dp else 18.dp,
                )
            ) {
                val coverSize = if (quest) 168.dp else 124.dp
                Row(verticalAlignment = Alignment.Top) {
                    TappableCover(
                        cover = st.coverJpeg,
                        enabled = !busy,
                        onClick = { coverDialog = true },
                        modifier = Modifier.size(coverSize),
                        playing = coverPlaying,
                        onPlayToggle = { playToggle++ },
                        showEditBadge = false,
                        circular = false,
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                                st.title.ifBlank { "Sin título" },
                                fontSize = if (quest) 30.sp else 24.sp,
                                lineHeight = if (quest) 34.sp else 28.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 2,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                st.artist.ifBlank { "Artista desconocido" },
                                fontSize = if (quest) 21.sp else 17.sp,
                                color = Color.White.copy(alpha = 0.92f),
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "${fmtDuration(playerPositionMs / 1000.0)} / " +
                                    "Duración ${fmtDuration(st.durationSec)}",
                                fontSize = if (quest) 18.sp else 15.sp,
                                color = Color.White.copy(alpha = 0.88f),
                                maxLines = 1,
                                softWrap = false,
                            )
                    }
                }
                Spacer(Modifier.height(14.dp))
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
                Spacer(Modifier.height(14.dp))
                // Fila inferior: un solo botón verde ✎ que abre la ventana
                // única de título, artista y carátula (sin botón + aparte),
                // el ✂ de recortar, y «Elegir otra canción» a la derecha.
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GreenActionButton("✎", !busy) { coverDialog = true }
                    GreenActionButton("✂", !busy) { audioDialog = true }
                    Spacer(Modifier.weight(1f))
                    val pickShape = RoundedCornerShape(50)
                    Box(
                        Modifier.heightIn(min = if (quest) 56.dp else 44.dp)
                            .clip(pickShape)
                            .background(Color.White.copy(alpha = 0.22f))
                            .border(1.dp, Color.White.copy(alpha = 0.45f), pickShape)
                            .clickable(enabled = !busy) {
                                openLauncher.launch(arrayOf("audio/*", "application/ogg"))
                            }
                            .padding(horizontal = if (quest) 20.dp else 10.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "Elegir otra canción",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (quest) 18.sp else 13.sp,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }

        // Aviso discreto de la carátula automática: una línea, sin saturar.
        st.autoCoverNotice?.let { notice ->
            Text(
                notice,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(
                    horizontal = if (quest) 24.dp else 14.dp, vertical = 2.dp,
                ),
            )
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
                onTitleChange = vm::setTitle,
                onArtistChange = vm::setArtist,
                dialogTitle = "Título, artista y carátula",
            )
        }

        GlassCard(Modifier.fillMaxWidth()) {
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
            IntensityRow(
                intensity = style.intensity,
                enabled = !busy && !styleBusy,
                onIntensity = styleVm::setIntensity,
            )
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
            LabeledPillRow("Ritmo de") {
                RhythmSource.entries.forEach { source ->
                    val sel = st.rhythmSource == source
                    GlassPill(
                        label = if (sel) "✓ ${source.label}" else source.label,
                        selected = sel,
                        enabled = !busy,
                        onClick = { vm.setRhythmSource(source) },
                    )
                }
            }
        }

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
            help = null,
        )


        // Tarjeta Letra flotante: interruptor y, al activarla, posición,
        // estilo, fuente de la letra y ajuste fino de tiempo. Sin letra
        // aplicada no se puede crear (evita mapas sin texto en silencio).
        GlassCard(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Letra flotante", fontSize = if (quest) 20.sp else 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(
                        if (st.lyricsEnabled) {
                            if (st.lyricLines.isNotEmpty())
                                "Letra aplicada: ${st.lyricLines.size} líneas" +
                                    (st.lyricsSource?.let { " · $it" } ?: "")
                            else "Falta la letra: búscala o añádela para poder crear."
                        } else "La letra de la canción flotando arriba. Necesita Chroma y Noodle Extensions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = st.lyricsEnabled,
                    onCheckedChange = vm::setLyricsEnabled,
                    enabled = !busy,
                    colors = glassSwitchColors(),
                    modifier = Modifier.questMinHeight(52.dp),
                )
            }
            if (st.lyricsEnabled) {
                Spacer(Modifier.height(12.dp))
                LabeledPillRow("Posición") {
                    LyricsPosition.entries.forEach { pos ->
                        GlassPill(
                            label = pos.label,
                            selected = st.lyricsPosition == pos,
                            enabled = !busy,
                            onClick = { vm.setLyricsPosition(pos) },
                        )
                    }
                }
                LabeledPillRow("Estilo") {
                    LyricsStyle.entries.forEach { styleOption ->
                        GlassPill(
                            label = styleOption.label,
                            selected = st.lyricsStyle == styleOption,
                            enabled = !busy,
                            onClick = { vm.setLyricsStyle(styleOption) },
                        )
                    }
                }
                LabeledPillRow("Efecto") {
                    LyricsEffect.entries.forEach { effect ->
                        GlassPill(
                            label = effect.label,
                            selected = st.lyricsEffect == effect,
                            enabled = !busy,
                            onClick = { vm.setLyricsEffect(effect) },
                        )
                    }
                }
                // Colores del karaoke a gusto del usuario (se recuerdan).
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
                    GlassPill(
                        label = "Frase actual",
                        selected = false,
                        enabled = !busy,
                        onClick = { lyricsColorDialog = "actual" },
                    )
                    Box(
                        Modifier.size(28.dp).clip(CircleShape)
                            .background(st.lyricsCurrentColor.toColor())
                            .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                            .clickable(enabled = !busy) { lyricsColorDialog = "actual" }
                    )
                    GlassPill(
                        label = "Siguiente",
                        selected = false,
                        enabled = !busy,
                        onClick = { lyricsColorDialog = "siguiente" },
                    )
                    Box(
                        Modifier.size(28.dp).clip(CircleShape)
                            .background(st.lyricsNextColor.toColor())
                            .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                            .clickable(enabled = !busy) { lyricsColorDialog = "siguiente" }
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
                        onClick = vm::searchLyrics,
                    )
                    GlassPill(
                        label = "Importar .lrc",
                        selected = false,
                        enabled = !busy,
                        onClick = {
                            lyricsLauncher.launch(
                                arrayOf("text/*", "application/octet-stream", "*/*")
                            )
                        },
                    )
                    GlassPill(
                        label = "Pegar letra",
                        selected = false,
                        enabled = !busy,
                        onClick = { lyricsPasteDialog = true },
                    )
                    if (st.lyricLines.isNotEmpty()) {
                        GlassPill(
                            label = "Quitar letra",
                            selected = false,
                            enabled = !busy,
                            onClick = vm::clearLyrics,
                        )
                    }
                }
                if (lyricsColorDialog == "actual") {
                    ColorDialog(
                        title = "Color de la frase actual",
                        initial = st.lyricsCurrentColor,
                        onDismiss = { lyricsColorDialog = null },
                        onConfirm = { vm.setLyricsCurrentColor(it); lyricsColorDialog = null },
                    )
                }
                if (lyricsColorDialog == "siguiente") {
                    ColorDialog(
                        title = "Color de la frase siguiente",
                        initial = st.lyricsNextColor,
                        onDismiss = { lyricsColorDialog = null },
                        onConfirm = { vm.setLyricsNextColor(it); lyricsColorDialog = null },
                    )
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
                    GlassPill("−0,5 s", selected = false, enabled = !busy) {
                        vm.shiftLyricsOffset(-0.5)
                    }
                    Spacer(Modifier.width(8.dp))
                    GlassPill("+0,5 s", selected = false, enabled = !busy) {
                        vm.shiftLyricsOffset(0.5)
                    }
                }
                st.lyricsNotice?.let { notice ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (lyricsPasteDialog) {
            var pasted by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { lyricsPasteDialog = false },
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
                            vm.applyPastedLyrics(pasted)
                            lyricsPasteDialog = false
                        },
                        enabled = pasted.isNotBlank(),
                        modifier = Modifier.questMinHeight(56.dp),
                    ) { Text("Aplicar letra", fontWeight = FontWeight.SemiBold) }
                },
                dismissButton = {
                    TextButton(
                        onClick = { lyricsPasteDialog = false },
                        modifier = Modifier.questMinHeight(56.dp),
                    ) { Text("Cancelar") }
                },
            )
        }

        GlassCard(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Extras", fontSize = if (quest) 20.sp else 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(
                        if (st.advancedExtras) "Avanzado: estilo de baile y cantidades."
                        else "Avanzado apagado: todo en normal.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = st.advancedExtras,
                    onCheckedChange = vm::setAdvancedExtras,
                    enabled = !busy,
                    colors = glassSwitchColors(),
                    modifier = Modifier.questMinHeight(52.dp),
                )
            }
            if (st.advancedExtras) {
                Spacer(Modifier.height(12.dp))
                Text("Estilo de baile", fontWeight = FontWeight.SemiBold, color = Color.White)
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DanceStyle.entries.forEach { styleOption ->
                        GlassPill(
                            label = styleOption.label,
                            selected = st.danceStyle == styleOption,
                            enabled = !busy,
                            onClick = { vm.setDanceStyle(styleOption) },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                ExtrasAmounts(st, busy, vm)
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = if (quest) 28.dp else 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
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
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            GlassPill("Ajustes", selected = false, enabled = !busy, onClick = onGoSettings)
        }
        Box(
            Modifier.fillMaxWidth().padding(horizontal = if (quest) 28.dp else 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            GlassPrimaryButton(
                label = "Crear mapa",
                enabled = st.canCreate,
                modifier = Modifier.fillMaxWidth(),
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
    }

    st.busy?.let { msg ->
        Column(
            Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(msg, color = Color.White)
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
            .background(if (selected) MintGreen else ProtoPill)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) MintGreen else ProtoDivider,
                shape = shape,
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) MintDark else MaterialTheme.colorScheme.onSurfaceVariant,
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
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF111318))
            .border(1.dp, ProtoDivider, shape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ExtraAmount.entries.filter { it != ExtraAmount.NONE }.forEach { amount ->
            val selected = current == amount
            val segShape = RoundedCornerShape(6.dp)
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = if (LocalQuestUi.current) 54.dp else 40.dp)
                    .clip(segShape)
                    .background(if (selected) MintGreen else Color.Transparent)
                    .clickable(enabled = enabled) { onPick(amount) }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    amount.label,
                    color = when {
                        selected -> MintDark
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

/** Interruptor verde menta del prototipo. */
@Composable
internal fun glassSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = MintDark,
    checkedTrackColor = MintGreen,
    checkedBorderColor = Color.Transparent,
    uncheckedThumbColor = Color(0xFFC9CED6),
    uncheckedTrackColor = Color(0xFF2A2F37),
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
    Spacer(Modifier.height(12.dp))
    Text(
        label,
        fontSize = if (LocalQuestUi.current) 19.sp else 15.sp,
        fontWeight = FontWeight.Bold,
        color = Color.White,
        maxLines = 1,
        softWrap = false,
    )
    Spacer(Modifier.height(8.dp))
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { pills() }
}


/** Botón verde menta del prototipo (lápiz único y recortar). */
@Composable
private fun GreenActionButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        Modifier.size(width = if (LocalQuestUi.current) 64.dp else 40.dp, height = if (LocalQuestUi.current) 56.dp else 44.dp)
            .clip(shape)
            .background(if (enabled) MintGreen else Color(0xFF23272E))
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (enabled) MintDark else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
            fontSize = if (LocalQuestUi.current) 24.sp else 19.sp,
        )
    }
}
