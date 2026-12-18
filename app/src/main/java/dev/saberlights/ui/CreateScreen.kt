package dev.saberlights.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.saberlights.android.CustomLevelsStatus
import dev.saberlights.core.mapping.ArcMode
import dev.saberlights.core.mapping.DanceStyle
import dev.saberlights.core.mapping.ExtraAmount
import dev.saberlights.core.mapping.MapDifficulty

/** Sección «Crear mapas»: mapa completo (notas + luces + colores) a partir de una canción. */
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
            OutlinedTextField(
                value = st.title, onValueChange = vm::setTitle, label = { Text("Título") },
                singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = st.artist, onValueChange = vm::setArtist, label = { Text("Artista") },
                singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TappableCover(
                    cover = st.coverJpeg,
                    enabled = !busy,
                    onClick = { coverDialog = true },
                    modifier = Modifier.size(if (quest) 128.dp else 96.dp),
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Duración ${fmtDuration(st.durationSec)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        st.coverLabel?.let { "Carátula elegida: $it" }
                            ?: "Toca la carátula para buscar la portada real; " +
                                "si no, se genera una con los colores del mapa.",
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
                Spacer(Modifier.height(8.dp))
                AudioPlayerRow(
                    uri,
                    caption = "Escúchala antes de crear el mapa; desliza la barra para saltar a cualquier parte.",
                    onPositionChanged = { playerPositionMs = it },
                    segmentStartMs = (st.trimStartSec * 1000).toInt(),
                    segmentEndMs = (st.trimEndSec * 1000).toInt(),
                    segmentSignal = segmentSignal,
                )
            }
        }

        TrimSection(
            st = st,
            enabled = !busy,
            playerPositionMs = playerPositionMs,
            onEnabled = vm::setTrimEnabled,
            onRange = vm::setTrimRange,
            onFade = vm::setTrimFade,
            onListenTrim = { segmentSignal++ },
        )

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
            "Ritmo",
            help = "Si las notas van al doble o a la mitad de rápido que la música, usa ÷2 o ×2. " +
                "Si conoces el BPM exacto, escríbelo.",
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = st.bpmText, onValueChange = vm::setBpmText, label = { Text("BPM") },
                    singleLine = true, enabled = !busy, isError = st.parsedBpm == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.width(if (quest) 160.dp else 120.dp).questMinHeight(64.dp),
                )
                Spacer(Modifier.width(10.dp))
                OutlinedButton(
                    onClick = { vm.scaleBpm(0.5) }, enabled = !busy,
                    modifier = Modifier.questMinHeight(56.dp),
                ) { Text("÷2") }
                Spacer(Modifier.width(6.dp))
                OutlinedButton(
                    onClick = { vm.scaleBpm(2.0) }, enabled = !busy,
                    modifier = Modifier.questMinHeight(56.dp),
                ) { Text("×2") }
            }
            Spacer(Modifier.height(6.dp))
            Hint("Detectado: ${st.detectedBpm?.let { fmtBpm(it) } ?: "?"} BPM")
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
            DanceStyle.entries.chunked(2).forEach { rowStyles ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowStyles.forEach { style ->
                        val selected = st.danceStyle == style
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                            ),
                            modifier = Modifier.weight(1f).questMinHeight(76.dp)
                                .clickable(enabled = !busy) { vm.setDanceStyle(style) },
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(
                                    style.label,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                                Text(
                                    style.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }
                    if (rowStyles.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        Section("Dificultades") {
            MapDifficulty.entries.forEach { d ->
                Row(
                    Modifier.fillMaxWidth().questMinHeight(64.dp)
                        .clickable(enabled = !busy) { vm.toggleDifficulty(d) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = d in st.difficulties, onCheckedChange = { vm.toggleDifficulty(d) }, enabled = !busy)
                    Text(d.label)
                }
            }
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

        Section("Intensidad de luces") {
            IntensityPicker(style.intensity, enabled = !busy && !styleBusy, onPick = styleVm::setIntensity)
        }

        Section(
            "Entorno",
            help = "El escenario del mapa nuevo: un entorno oficial o uno guardado " +
                "en tu lista (sección Escenarios). Si es de la comunidad (Chroma), " +
                "necesitas el mod Chroma para verlo; sin él se juega con su base " +
                "oficial. Los datos Chroma solo entran si se copiaron de " +
                "dificultades v3, que es el formato que genera la app.\n\n" +
                "Si además usas colores propios, pisan el esquema de colores del " +
                "mapa y pueden cambiar el aspecto del escenario.",
        ) {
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

        Button(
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
            enabled = st.canCreate,
            modifier = Modifier.fillMaxWidth().height(if (quest) 64.dp else 52.dp),
        ) { Text("Crear mapa", fontSize = 16.sp) }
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
                Text("${fmtBpm(it)} BPM · Baile ${st.effectiveDanceStyle.label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
            }
            stats.forEach { s ->
                Row(Modifier.fillMaxWidth()) {
                    Text(s.difficulty.label, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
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
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ArcMode.entries.forEach { mode ->
            FilterChip(
                selected = st.arcMode == mode,
                onClick = { vm.setArcMode(mode) },
                enabled = !busy,
                label = { Text(mode.label) },
                modifier = Modifier.weight(1f).questMinHeight(56.dp),
            )
        }
    }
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
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ExtraAmount.entries.forEach { amount ->
            FilterChip(
                selected = current == amount,
                onClick = { onPick(amount) },
                enabled = enabled,
                label = { Text(amount.label) },
                modifier = Modifier.weight(1f).questMinHeight(56.dp),
            )
        }
    }
    Spacer(Modifier.height(8.dp))
}

private fun fmtDuration(sec: Double): String {
    val s = sec.toInt()
    return "%d:%02d".format(s / 60, s % 60)
}
