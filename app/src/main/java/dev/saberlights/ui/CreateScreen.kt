package dev.saberlights.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Switch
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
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

    SectionColumn {
    OutlinedButton(
        onClick = { openLauncher.launch(arrayOf("audio/*", "application/ogg")) },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
    ) { Text(if (st.loaded) "Elegir otra canción" else "Elegir canción (mp3, ogg, m4a, wav…)") }

    if (quest) {
        OutlinedButton(
            onClick = { openAltLauncher.launch("audio/*") },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
        ) { Text("Elegir con otro selector") }
    }

    st.error?.let { ErrorCard(it, vm::dismissError) }

    // Estado de la instalación automática, en una línea; el detalle está en Ajustes.
    Row(verticalAlignment = Alignment.CenterVertically) {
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
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(
            onClick = onGoSettings,
            enabled = !busy,
            modifier = Modifier.questMinHeight(52.dp),
        ) { Text("Ajustes") }
    }

    if (st.loaded) {
        Section("Canción") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TappableCover(
                    cover = st.coverJpeg,
                    enabled = !busy,
                    onClick = { coverDialog = true },
                    modifier = Modifier.size(if (quest) 128.dp else 92.dp),
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        st.title.ifBlank { "Sin título" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                    )
                    Text(
                        st.artist.ifBlank { "Artista desconocido" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Text(
                        "Duración ${fmtDuration(st.durationSec)} · toca la carátula ✎ para buscar la portada",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (st.coverLabel != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
            st.sourceUri?.let { uri ->
                Spacer(Modifier.height(6.dp))
                AudioPlayerRow(
                    uri,
                    onPositionChanged = { playerPositionMs = it },
                    segmentStartMs = (st.trimStartSec * 1000).toInt(),
                    segmentEndMs = (st.trimEndSec * 1000).toInt(),
                    segmentSignal = segmentSignal,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = st.title, onValueChange = vm::setTitle, label = { Text("Título") },
                    singleLine = true, enabled = !busy,
                    modifier = Modifier.weight(1f).questMinHeight(64.dp),
                )
                OutlinedTextField(
                    value = st.artist, onValueChange = vm::setArtist, label = { Text("Artista") },
                    singleLine = true, enabled = !busy,
                    modifier = Modifier.weight(1f).questMinHeight(64.dp),
                )
            }
        }

        // Recortar y Ritmo/BPM en dos tarjetas, como en la imagen.
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassCard(Modifier.weight(1f)) {
                GlassTitle(
                    "Recortar",
                    help = "Quédate solo con el trozo que quieres jugar: quita una intro larga " +
                        "o deja solo el estribillo. Tu archivo original no se toca nunca.",
                )
                Text(
                    "Recorta antes de crear: el mapa llevará solo el trozo elegido.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Switch(
                    checked = st.trimEnabled,
                    onCheckedChange = vm::setTrimEnabled,
                    enabled = !busy,
                    modifier = Modifier.questMinHeight(56.dp),
                )
            }
            GlassCard(Modifier.weight(1f)) {
                GlassTitle(
                    "Ritmo / BPM",
                    help = "Si las notas van al doble o a la mitad de rápido que la música, " +
                        "usa ÷2 o ×2. Si conoces el BPM exacto, escríbelo.",
                )
                Text(
                    st.parsedBpm?.let { fmtBpm(it) } ?: "—",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "BPM · detectado ${st.detectedBpm?.let { fmtBpm(it) } ?: "?"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedTextField(
                        value = st.bpmText, onValueChange = vm::setBpmText, label = { Text("BPM") },
                        singleLine = true, enabled = !busy, isError = st.parsedBpm == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f).questMinHeight(64.dp),
                    )
                    OutlinedButton(
                        onClick = { vm.scaleBpm(0.5) }, enabled = !busy,
                        modifier = Modifier.questMinHeight(56.dp),
                    ) { Text("÷2") }
                    OutlinedButton(
                        onClick = { vm.scaleBpm(2.0) }, enabled = !busy,
                        modifier = Modifier.questMinHeight(56.dp),
                    ) { Text("×2") }
                }
            }
        }
        if (st.trimEnabled) {
            TrimSection(
                st = st,
                enabled = !busy,
                playerPositionMs = playerPositionMs,
                onEnabled = vm::setTrimEnabled,
                onRange = vm::setTrimRange,
                onFade = vm::setTrimFade,
                onListenTrim = { segmentSignal++ },
                showSwitch = false,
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
            "Estilo de baile",
            help = "Cómo te hace moverte el mapa, solo si eliges un estilo a mano. " +
                "Sin estilo: el mapa de siempre, sin ritmo impuesto. Fluido: " +
                "movimientos amplios y suaves, con cruces elegantes y casi sin " +
                "agacharse. Latino: pasos laterales, agacharse y levantarse con " +
                "el ritmo, pensado para cumbia y reguetón. Boxeo: golpes cortos " +
                "y rápidos al frente y esquivas laterales. Agresivo: cortes " +
                "grandes, más dobles, torres y bombas en las partes fuertes. " +
                "La elección se recuerda.",
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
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
            Spacer(Modifier.height(8.dp))
            Hint(st.danceStyle.detail + ".")
        }

        Section("Dificultades") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MapDifficulty.entries.forEach { d ->
                    GlassPill(
                        label = d.label,
                        selected = d in st.difficulties,
                        enabled = !busy,
                        dot = difficultyDot(d),
                        onClick = { vm.toggleDifficulty(d) },
                    )
                }
            }
        }

        Section(
            "Sables",
            help = "Dos sables: el modo de siempre, rojo y azul. Un solo sable: " +
                "notas de un solo color con flujo de una mano y algo menos de " +
                "densidad. Ambos: la misma canción lleva los dos modos y en el " +
                "juego eliges cuál jugar, sin duplicar la música. La elección " +
                "se recuerda.",
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SaberMode.entries.forEach { mode ->
                    GlassPill(
                        label = mode.label,
                        selected = st.saberMode == mode,
                        enabled = !busy,
                        onClick = { vm.setSaberMode(mode) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Hint(st.saberMode.detail + ".")
        }

        Section(
            "Extras",
            help = "Cuánto de cada cosa lleva el mapa, por separado: nada, pocas, " +
                "normales o muchas. Pocas es suave, pensado para ritmos tranquilos: " +
                "casi no impone extras. Las notas de punto se cortan en cualquier " +
                "dirección. En Fácil no hay paredes, bombas, arcos ni cadenas. " +
                "Las bombas y cadenas salen desde Difícil y los arcos desde Normal. " +
                "El arco puede ser normal (curvo) o lineal (recto). La elección se recuerda.",
        ) {
            ExtrasAmounts(st, busy, vm)
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        GlassCard(Modifier.weight(1f)) {
            GlassTitle("Intensidad de luces")
            IntensityPicker(style.intensity, enabled = !busy && !styleBusy, onPick = styleVm::setIntensity)
        }

        GlassCard(Modifier.weight(1.15f)) {
            GlassTitle(
            "Entorno",
            help = "El escenario del mapa nuevo: un entorno oficial o uno guardado " +
                "en tu lista (sección Escenarios). Si es de la comunidad (Chroma), " +
                "necesitas el mod Chroma para verlo; sin él se juega con su base " +
                "oficial. Los datos Chroma solo entran si se copiaron de " +
                "dificultades v3, que es el formato que genera la app.\n\n" +
                "Si además usas colores propios, pisan el esquema de colores del " +
                "mapa y pueden cambiar el aspecto del escenario.",
            )
            val selectedScenario = style.scenarios.firstOrNull { it.id == st.scenarioId }
            val options = officialScenarioOptions() +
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
            EnvironmentPicker(
                options,
                if (selectedScenario != null) "scenario:${selectedScenario.id}" else st.environment,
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
            )
            if (selectedScenario != null) {
                Spacer(Modifier.height(6.dp))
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
            } else if (style.scenarios.isEmpty()) {
                Spacer(Modifier.height(6.dp))
                Hint(
                    "Puedes copiar escenarios de canciones de la comunidad en " +
                        "Modificar y elegirlos aquí."
                )
            }
        }
        }

        Section(
            "Colores",
            help = "Si eliges una carátula, la app propone los colores de sables " +
                "y luces a juego con ella. Puedes aplicarlos con un toque y " +
                "volver a tus colores manuales cuando quieras.",
        ) {
            var manualBackup by remember(st.coverColors) {
                androidx.compose.runtime.mutableStateOf<Pair<Boolean, dev.saberlights.core.map.MapColors>?>(null)
            }
            ColorSection(
                useCustom = style.useCustomColors,
                colors = style.colors,
                enabled = !busy && !styleBusy,
                onUseCustom = styleVm::setUseCustomColors,
                onPreset = styleVm::applyPreset,
                onColor = styleVm::setColor,
                coverColors = st.coverColors,
                onUseCoverColors = {
                    st.coverColors?.let {
                        if (manualBackup == null) manualBackup = style.useCustomColors to style.colors
                        styleVm.applyPreset(it)
                    }
                },
                onRestoreManualColors = manualBackup?.let { (wasCustom, manual) ->
                    {
                        if (wasCustom) styleVm.applyPreset(manual) else styleVm.setUseCustomColors(false)
                        manualBackup = null
                    }
                },
            )
        }

        GlassPrimaryButton(
            label = "Crear mapa",
            enabled = st.canCreate,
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

/** Cantidades de extras, compartidas entre Crear y Ajustes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExtrasAmounts(st: CreateState, busy: Boolean, vm: CreateViewModel) {
    AmountRow(
        title = "Notas de punto",
        detail = "Se cortan en cualquier dirección.",
        current = st.dotNotes, enabled = !busy, onPick = vm::setDotNotes,
    )
    AmountRow(
        title = "Paredes",
        detail = "A los lados en las partes fuertes; agacharse o esquivar en las pausas.",
        current = st.walls, enabled = !busy, onPick = vm::setWalls,
    )
    AmountRow(
        title = "Bombas",
        detail = "En celdas por las que no pasa ningún sable, desde Difícil.",
        current = st.bombs, enabled = !busy, onPick = vm::setBombs,
    )
    Text("Arcos", fontWeight = FontWeight.SemiBold)
    Text(
        "Unen una nota con la siguiente de la misma mano.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ArcMode.entries.forEach { mode ->
            GlassPill(
                label = mode.label,
                selected = st.arcMode == mode,
                enabled = !busy,
                onClick = { vm.setArcMode(mode) },
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    if (st.arcMode != ArcMode.NONE) {
        AmountRow(
            title = "Cantidad de arcos",
            detail = null,
            current = st.arcs, enabled = !busy, onPick = vm::setArcs,
        )
    }
    AmountRow(
        title = "Cadenas",
        detail = "Varios eslabones en un solo movimiento, desde Difícil.",
        current = st.chains, enabled = !busy, onPick = vm::setChains,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AmountRow(
    title: String,
    detail: String?,
    current: ExtraAmount,
    enabled: Boolean,
    onPick: (ExtraAmount) -> Unit,
) {
    Text(title, fontWeight = FontWeight.SemiBold)
    if (detail != null) {
        Text(
            detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ExtraAmount.entries.forEach { amount ->
            GlassPill(
                label = amount.label,
                selected = current == amount,
                enabled = enabled,
                onClick = { onPick(amount) },
            )
        }
    }
    Spacer(Modifier.height(8.dp))
}

private fun fmtDuration(sec: Double): String {
    val s = sec.toInt()
    return "%d:%02d".format(s / 60, s % 60)
}

/** Punto de color de cada dificultad, como en la imagen de referencia. */
private fun difficultyDot(d: MapDifficulty): Color = when (d) {
    MapDifficulty.EASY -> Color(0xFF2ECC71)
    MapDifficulty.NORMAL -> Color(0xFF27AE60)
    MapDifficulty.HARD -> Color(0xFFF39C12)
    MapDifficulty.EXPERT -> Color(0xFFE74C3C)
    MapDifficulty.EXPERT_PLUS -> Color(0xFFE84393)
}
