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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.saberlights.android.CustomLevelsStatus
import dev.saberlights.core.CustomLevelsPaths
import dev.saberlights.core.mapping.MapDifficulty

/** Pestaña "Crear mapa": mapa completo (notas + luces + colores) a partir de una canción. */
@Composable
fun CreateTab(vm: CreateViewModel, styleVm: MainViewModel) {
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

    CustomLevelsSection(
        status = style.customLevels,
        autoInstall = style.autoInstallCustomLevels,
        enabled = !busy,
        onPicked = styleVm::onCustomLevelsPicked,
        onToggleAuto = styleVm::setAutoInstallCustomLevels,
    )

    if (!st.loaded && !busy) {
        Hint(
            if (quest) {
                "Copia una canción a las Quest (por ejemplo a Descargas) y elígela aquí. La app detecta el ritmo, crea las notas de las 5 dificultades, el show de luces y los colores."
            } else {
                "Elige una canción del móvil. La app detecta el ritmo, crea las notas de las 5 dificultades, el show de luces y los colores, y te da el mapa listo para la Quest."
            }
        )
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
            Spacer(Modifier.height(6.dp))
            Text(
                "Duración ${fmtDuration(st.durationSec)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Section("Ritmo") {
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
            Hint(
                "Detectado: ${st.detectedBpm?.let { fmtBpm(it) } ?: "?"} BPM. Si las notas van al doble o a la mitad " +
                    "de rápido que la música, usa ÷2 o ×2. Si conoces el BPM exacto, escríbelo."
            )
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

        Section("Extras") {
            OptionRow(
                checked = st.wallsAndBombs, enabled = !busy, onToggle = vm::setWallsAndBombs,
                title = "Paredes y bombas",
                detail = "Paredes a los lados en las partes fuertes y para agacharse o esquivar en las pausas. Bombas desde Difícil.",
            )
            OptionRow(
                checked = st.arcsAndChains, enabled = !busy, onToggle = vm::setArcsAndChains,
                title = "Arcos y cadenas",
                detail = "Arcos que unen una nota con la siguiente desde Normal. Cadenas de varios eslabones desde Difícil.",
            )
            Hint("En Fácil no se añade nada de esto.")
        }

        Section("Intensidad de luces") {
            IntensityPicker(style.intensity, enabled = !busy && !styleBusy, onPick = styleVm::setIntensity)
        }

        Section("Entorno") {
            EnvironmentPicker(
                CLASSIC_ENVIRONMENT_OPTIONS, st.environment, enabled = !busy,
                onPick = { id -> if (id != null) vm.setEnvironment(id) },
            )
        }

        Section("Colores") {
            ColorSection(
                useCustom = style.useCustomColors,
                colors = style.colors,
                enabled = !busy && !styleBusy,
                onUseCustom = styleVm::setUseCustomColors,
                onPreset = styleVm::applyPreset,
                onColor = styleVm::setColor,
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
                    autoInstaller,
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

    val stats = st.stats
    if (stats != null) {
        Section("Mapa listo") {
            st.finalBpm?.let {
                Text("${fmtBpm(it)} BPM", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
            }
            stats.forEach { s ->
                Row(Modifier.fillMaxWidth()) {
                    Text(s.difficulty.label, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    Text("${s.notes} notas · ${"%.1f".format(s.nps)} por segundo", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val extras = listOf(
                    s.walls to "paredes", s.bombs to "bombas", s.arcs to "arcos", s.chains to "cadenas",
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
                "Ya está instalado: abre Beat Saber y busca la canción en los niveles personalizados."
            } else if (quest) {
                "Para jugarlo: guarda el .zip en Descargas y descomprímelo en una carpeta nueva dentro de CustomLevels (SongCore: " + CustomLevelsPaths.SONGCORE + "/; heredada SongLoader: " + CustomLevelsPaths.SONGLOADER + "/), o elige arriba la carpeta para que se instale solo."
            } else {
                "Para jugarlo: descomprime el .zip en una carpeta nueva dentro de CustomLevels en la Quest 3 (SongCore: " + CustomLevelsPaths.SONGCORE + "/; heredada SongLoader: " + CustomLevelsPaths.SONGLOADER + "/)."
            }
        )
    }
}

private fun fmtDuration(sec: Double): String {
    val s = sec.toInt()
    return "%d:%02d".format(s / 60, s % 60)
}

/** Casilla con título y explicación, para las opciones del mapa. */
@Composable
private fun OptionRow(checked: Boolean, enabled: Boolean, onToggle: (Boolean) -> Unit, title: String, detail: String) {
    Row(
        Modifier.fillMaxWidth().questMinHeight(72.dp).clickable(enabled = enabled) { onToggle(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onToggle, enabled = enabled)
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(title)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
