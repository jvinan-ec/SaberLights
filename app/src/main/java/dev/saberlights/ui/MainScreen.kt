package dev.saberlights.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.saberlights.android.CustomLevelsInstaller
import dev.saberlights.android.CustomLevelsStatus
import dev.saberlights.core.CustomLevelsPaths
import dev.saberlights.core.lights.Intensity

/** Entornos clásicos (los que muestran estas luces). */
internal val CLASSIC_ENVIRONMENT_OPTIONS: List<Pair<String?, String>> = listOf(
    "BigMirrorEnvironment" to "Big Mirror",
    "DefaultEnvironment" to "The First",
    "NiceEnvironment" to "Nice",
    "TriangleEnvironment" to "Triangle",
    "OriginsEnvironment" to "Origins",
    "KaleidoscopeEnvironment" to "Kaleidoscope",
    "MonstercatEnvironment" to "Monstercat",
    "CrabRaveEnvironment" to "Crab Rave",
)

private val ENVIRONMENTS: List<Pair<String?, String>> = listOf<Pair<String?, String>>(null to "Mantener el del mapa") + CLASSIC_ENVIRONMENT_OPTIONS

/** Pantalla principal: cabecera y dos pestañas. */
@Composable
fun MainScreen(vm: MainViewModel, createVm: CreateViewModel, tab: Int, onTab: (Int) -> Unit) {
    // En Quest la app se ve en un panel 2D ancho: contenido centrado y con un
    // ancho máximo legible, y objetivos más grandes para el láser. En móvil
    // quest=false y todo queda como estaba.
    val quest = isQuestDevice()
    // Detectar si la carpeta CustomLevels recordada sigue accesible.
    LaunchedEffect(tab) { vm.refreshCustomLevels() }
    CompositionLocalProvider(LocalQuestUi provides quest) {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
    ) {
        Column(
            if (quest) {
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxHeight()
                    .widthIn(max = 980.dp)
                    .fillMaxWidth()
            } else {
                Modifier.fillMaxSize()
            }
        ) {
            Column(
                Modifier.padding(
                    start = if (quest) 28.dp else 16.dp,
                    end = if (quest) 28.dp else 16.dp,
                    top = 12.dp,
                )
            ) { Header() }
            TabRow(
                selectedTabIndex = tab,
                containerColor = MaterialTheme.colorScheme.background,
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Tab(
                    selected = tab == 0, onClick = { onTab(0) },
                    modifier = Modifier.questMinHeight(64.dp),
                    text = { Text("Crear mapa") },
                )
                Tab(
                    selected = tab == 1, onClick = { onTab(1) },
                    modifier = Modifier.questMinHeight(64.dp),
                    text = { Text("Luces") },
                )
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (quest) 28.dp else 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(if (quest) 20.dp else 14.dp),
            ) {
                if (tab == 0) CreateTab(createVm, vm) else LightsTab(vm)
                UpdateSection()
            }
        }
    }
    }
}

/** Pestaña "Luces": añade un show de luces a un mapa existente. */
@Composable
private fun LightsTab(vm: MainViewModel) {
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
    ) { uri -> if (uri != null) vm.openSongFolder(uri, takePermission = true) }
    val quest = LocalQuestUi.current
    var songSearch by remember { mutableStateOf("") }

            Button(
                onClick = {
                    if (st.customLevels is CustomLevelsStatus.Accessible) vm.toggleInstalledSongs()
                    else songFolderLauncher.launch(null)
                },
                enabled = st.busy == null,
                modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
            ) {
                Text(
                    when {
                        st.installedSongs != null -> "Ocultar canciones instaladas"
                        st.sourceIsFolder -> "Abrir otra carpeta de canción"
                        else -> "Abrir carpeta de canción instalada"
                    }
                )
            }
            Hint(
                if (st.customLevels is CustomLevelsStatus.Accessible) {
                    "Elige una canción ya instalada en CustomLevels y las luces se guardan " +
                        "en su misma carpeta, sin crear ningún .zip."
                } else {
                    "Elige la carpeta de una canción instalada y las luces se guardan en " +
                        "su misma carpeta, sin crear ningún .zip."
                }
            )

            val installed = st.installedSongs
            if (installed != null) {
                Section("Canciones instaladas") {
                    if (installed.size > 8) {
                        OutlinedTextField(
                            value = songSearch,
                            onValueChange = { songSearch = it },
                            label = { Text("Buscar canción") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    val filtered = installed.filter { song ->
                        val q = songSearch.trim().lowercase()
                        q.isEmpty() ||
                            song.folderName.lowercase().contains(q) ||
                            (song.title?.lowercase()?.contains(q) == true) ||
                            (song.author?.lowercase()?.contains(q) == true)
                    }
                    if (filtered.isEmpty()) {
                        Text(
                            "Ninguna canción coincide con la búsqueda.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(
                        Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        filtered.take(80).forEach { song ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .questMinHeight(64.dp)
                                    .clickable(enabled = st.busy == null) { vm.openSongFolder(song.uri) }
                                    .padding(vertical = 6.dp),
                            ) {
                                Text(song.title ?: song.folderName, fontWeight = FontWeight.SemiBold)
                                val detail = listOfNotNull(
                                    song.author?.takeIf { it.isNotBlank() },
                                    song.folderName.takeIf { song.title != null },
                                ).joinToString(" · ")
                                if (detail.isNotBlank()) {
                                    Text(
                                        detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    if (filtered.size > 80) {
                        Spacer(Modifier.height(6.dp))
                        Hint("Se muestran 80 de ${filtered.size}. Usa el buscador para afinar.")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { songFolderLauncher.launch(null) },
                        enabled = st.busy == null,
                        modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                    ) { Text("Elegir otra carpeta…") }
                }
            }

            OutlinedButton(
                onClick = { openLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
                enabled = st.busy == null,
                modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
            ) { Text(if (st.summary == null) "Abrir mapa (.zip de BeatSage)" else "Abrir otro mapa") }

            if (quest) {
                OutlinedButton(
                    onClick = { openAltLauncher.launch("application/zip") },
                    enabled = st.busy == null,
                    modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                ) { Text("Abrir con otro selector") }
            }

            st.error?.let { ErrorCard(it, vm::dismissError) }

            CustomLevelsSection(
                status = st.customLevels,
                autoInstall = st.autoInstallCustomLevels,
                enabled = st.busy == null,
                onPicked = vm::onCustomLevelsPicked,
                onToggleAuto = vm::setAutoInstallCustomLevels,
            )

            val summary = st.summary
            if (summary == null && st.busy == null) {
                Hint("Abre la carpeta de una canción instalada para modificarla en el sitio, o descarga un mapa en BeatSage (o cualquier mapa .zip) y la app le añade un show de luces sincronizado con la música.")
            }

            if (summary != null) {
                Section("Canción") {
                    Text(summary.songName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (summary.songAuthor.isNotBlank()) Text(summary.songAuthor, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (st.sourceIsFolder) {
                            "Origen: carpeta ${st.songFolderName ?: ""} (se guarda en el sitio, sin .zip)"
                        } else {
                            "Origen: archivo .zip${st.sourceName?.let { " $it" } ?: ""}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        "${fmtBpm(summary.bpm)} BPM · entorno ${prettyEnv(summary.environment)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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

                Section("Dificultades") {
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
                }

                Section("Intensidad de luces") {
                    IntensityPicker(st.intensity, enabled = st.busy == null, onPick = vm::setIntensity)
                }

                Section("Entorno") {
                    if (!summary.classicEnvironment) {
                        Text(
                            "El entorno de este mapa (${prettyEnv(summary.environment)}) puede no mostrar estas luces. Te propongo uno clásico.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    EnvironmentPicker(ENVIRONMENTS, st.environment, enabled = st.busy == null, onPick = vm::setEnvironment)
                }

                Section("Colores") {
                    ColorSection(
                        useCustom = st.useCustomColors,
                        colors = st.colors,
                        enabled = st.busy == null,
                        onUseCustom = vm::setUseCustomColors,
                        onPreset = vm::applyPreset,
                        onColor = vm::setColor,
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
                    if (st.sourceIsFolder) {
                        if (st.folderSavedTo != null) {
                            "Ya está guardado en la carpeta de la canción: abre Beat Saber y " +
                                "búscala en los niveles personalizados. Si no te gusta, restaura el respaldo."
                        } else {
                            "Al guardar, solo se reescriben los archivos de luces en la carpeta " +
                                "de la canción, con respaldo previo de los originales."
                        }
                    } else if (st.installedTo != null) {
                        "Ya está instalado: abre Beat Saber y busca la canción en los niveles personalizados."
                    } else {
                        "Para jugarlo: copia el .zip a la Quest 3 y descomprímelo en la carpeta de canciones personalizadas de SongCore (Beat Saber modeado con ModsBeforeFriday o QuestPatcher), o elige arriba la carpeta CustomLevels para que se instale solo."
                    }
                )
            }

            st.previews?.let {
                MapPreviewSection(
                    it, st.previewColors,
                    subtitle = if (st.previewGenerated) "Con las luces generadas." else "El mapa tal como lo has abierto, antes de generar las luces.",
                )
            }
}

/**
 * Carpeta CustomLevels: se elige una vez con el selector del sistema (SAF) y
 * la app la recuerda con permiso persistente. Con la instalación automática
 * activada, al crear un mapa el .zip se descomprime solo dentro de ella y el
 * zip temporal se borra. Sin carpeta elegida, todo sigue como antes.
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

    Section("Carpeta CustomLevels") {
        when (status) {
            is CustomLevelsStatus.Accessible -> Text(
                "Detectada: ${status.folderName}. Al crear un mapa se instalará " +
                    "automáticamente en una carpeta nueva y el zip temporal se borrará.",
                color = MaterialTheme.colorScheme.primary,
            )
            is CustomLevelsStatus.Inaccessible -> Text(
                "La carpeta recordada${status.folderName?.let { " ($it)" } ?: ""} ya no está " +
                    "accesible. Elígela de nuevo para reactivar la instalación automática.",
                color = MaterialTheme.colorScheme.error,
            )
            CustomLevelsStatus.NotChosen -> Text(
                "Sin elegir. Elige la carpeta CustomLevels una vez y los mapas " +
                    "se instalarán automáticamente al crearlos.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(6.dp))
        if (status is CustomLevelsStatus.Accessible &&
            !status.folderName.equals("CustomLevels", ignoreCase = true)
        ) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Ojo: la carpeta elegida no se llama CustomLevels. Si no es la de " +
                    "canciones personalizadas de Beat Saber, cámbiala abajo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(6.dp))
        Hint(
            "Ruta principal por defecto, la actual (ModsBeforeFriday / SongCore):\n" +
                CustomLevelsPaths.SONGCORE + "/\n" +
                "Solo si tu mod es el heredado (BMBF / SongLoader):\n" +
                CustomLevelsPaths.SONGLOADER + "/\n" +
                "El selector se abre en la ruta elegida si existe; si no, navega " +
                "hasta ella a mano y confirma el acceso."
        )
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
        Row(
            Modifier.fillMaxWidth().questMinHeight(64.dp)
                .clickable(enabled = enabled) { onToggleAuto(!autoInstall) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Instalar automáticamente en CustomLevels")
                Text(
                    "Si está desactivado, solo se crea el .zip para guardarlo a mano.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = autoInstall, onCheckedChange = onToggleAuto, enabled = enabled)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IntensityPicker(current: Intensity, enabled: Boolean, onPick: (Intensity) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Intensity.entries.forEach { i ->
            FilterChip(
                modifier = Modifier.questMinHeight(52.dp),
                selected = current == i,
                onClick = { onPick(i) },
                label = { Text(i.label) },
                enabled = enabled,
            )
        }
    }
    Text(
        when (current) {
            Intensity.SUAVE -> "Pocos destellos y sin boost. Ideal para canciones tranquilas."
            Intensity.NORMAL -> "Destellos con cada golpe y boost de color en los subidones."
            Intensity.INTENSO -> "Todo a tope: más destellos, giros y luces centrales en los drops."
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Header() {
    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(Brush.horizontalGradient(listOf(SaberRed, SaberBlue)), RoundedCornerShape(2.dp))
        )
        Spacer(Modifier.height(12.dp))
        Text("SaberLights", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Mapas y shows de luces para Beat Saber",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun Section(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(if (LocalQuestUi.current) 20.dp else 14.dp)) {
            Text(
                title.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 1.sp,
            )
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
internal fun EnvironmentPicker(
    options: List<Pair<String?, String>>,
    current: String?,
    enabled: Boolean,
    onPick: (String?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { open = true }, enabled = enabled,
            modifier = Modifier.questMinHeight(56.dp),
        ) {
            Text(options.firstOrNull { it.first == current }?.second ?: prettyEnv(current ?: ""))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (id, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = { onPick(id); open = false },
                    modifier = Modifier.questMinHeight(56.dp),
                )
            }
        }
    }
}

@Composable
internal fun ErrorCard(msg: String, onDismiss: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.15f)),
        modifier = Modifier.fillMaxWidth().questMinHeight(56.dp).clickable(onClick = onDismiss),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.error, RoundedCornerShape(4.dp)))
            Spacer(Modifier.width(10.dp))
            Text(msg, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
internal fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

internal fun fmtBpm(bpm: Double) =
    if (bpm == Math.rint(bpm)) bpm.toInt().toString()
    else "%.2f".format(java.util.Locale.ROOT, bpm).trimEnd('0').trimEnd('.')

internal fun prettyEnv(id: String) = when (id) {
    "DefaultEnvironment" -> "The First"
    else -> id.removeSuffix("Environment").replace(Regex("([a-z])([A-Z])"), "$1 $2")
}
