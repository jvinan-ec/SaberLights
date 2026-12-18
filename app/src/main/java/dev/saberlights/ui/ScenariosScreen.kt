package dev.saberlights.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.saberlights.core.SavedScenario
import dev.saberlights.core.ScenarioKind
import dev.saberlights.core.ScenarioManager
import dev.saberlights.core.map.MapFormat

/** Línea corta con tipo, base y origen de un escenario guardado. */
internal fun scenarioDetail(s: SavedScenario): String =
    "${s.requirementLabel} · base ${prettyEnv(s.baseEnvironment)}" +
        if (s.sourceSong.isNotBlank()) " · de «${s.sourceSong}»" else ""

@Composable
private fun ScenarioWarnings(warnings: List<String>) {
    warnings.forEach { w ->
        Text(
            "⚠ $w",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/**
 * Sección «Escenarios»: los oficiales que ofrece la app (guardables como
 * favoritos) y la lista propia copiada de canciones de la comunidad.
 */
@Composable
internal fun ScenariosTab(vm: MainViewModel) {
    val st by vm.state.collectAsStateWithLifecycle()
    var toDelete by remember { mutableStateOf<SavedScenario?>(null) }

    SectionColumn {
        st.error?.let { ErrorCard(it, vm::dismissError) }
        st.notice?.let { Hint(it) }

        Section(
            "Tu lista",
            help = "Aquí quedan los escenarios que copies de canciones instaladas " +
                "(en Modificar → Escenario → «Copiar este escenario») y los oficiales " +
                "que guardes como favoritos.\n\n" +
                "Un escenario de comunidad hecho con Chroma viaja dentro del mapa: " +
                "al aplicarlo se escribe su entorno base oficial y sus datos Chroma " +
                "en cada dificultad del mismo formato. Necesitas el mod Chroma para " +
                "verlo; sin él se juega con la base. Las plataformas .plat son de PC: " +
                "en Quest no tienen efecto y se ve la base oficial.",
        ) {
            if (st.scenarios.isEmpty()) {
                Text(
                    "Todavía no has guardado ningún escenario. Abre una canción de " +
                        "«Mis músicas» en Modificar y pulsa «Copiar este escenario», " +
                        "o guarda un oficial como favorito abajo.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            st.scenarios.forEach { s ->
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    ScenarioThumbnailRow(
                        option = ScenarioOption(
                            id = s.id,
                            label = s.name,
                            previewEnvironment = s.baseEnvironment,
                            badge = when (s.kind) {
                                ScenarioKind.CHROMA -> "Chroma"
                                ScenarioKind.PLATFORM -> ".plat · solo PC"
                                ScenarioKind.OFFICIAL -> null
                            },
                        ),
                        detail = scenarioDetail(s),
                    )
                    ScenarioWarnings(ScenarioManager.warningsFor(s, emptyList()))
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { toDelete = s },
                        enabled = st.busy == null,
                        modifier = Modifier.fillMaxWidth().questMinHeight(56.dp),
                    ) { Text("Borrar de mi lista") }
                }
            }
        }

        Section(
            "Oficiales",
            help = "Los 24 entornos oficiales del juego, con su foto para ver " +
                "el fondo antes de elegirlo. Guarda los que más uses como " +
                "favoritos en tu lista.",
        ) {
            officialScenarioOptions().chunked(2).forEach { pair ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                ) {
                    pair.forEach { option ->
                        val env = option.id ?: return@forEach
                        val already = st.scenarios.any {
                            it.kind == ScenarioKind.OFFICIAL && it.baseEnvironment == env &&
                                it.customEnvironment == null
                        }
                        Column(Modifier.weight(1f)) {
                            ScenarioPreviewCard(
                                option = option,
                                selected = already,
                                enabled = st.busy == null,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = { vm.saveOfficialFavorite(env, option.label) },
                                enabled = st.busy == null && !already,
                                modifier = Modifier.fillMaxWidth().questMinHeight(56.dp),
                            ) { Text(if (already) "En tu lista" else "Guardar favorito") }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    toDelete?.let { s ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Borrar escenario") },
            text = {
                Text(
                    "Se borrará «${s.name}» de tu lista. Las canciones a las que ya " +
                        "se lo hayas aplicado no se tocan."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { toDelete = null; vm.deleteScenario(s.id) },
                    modifier = Modifier.questMinHeight(56.dp),
                ) { Text("Borrar") }
            },
            dismissButton = {
                TextButton(
                    onClick = { toDelete = null },
                    modifier = Modifier.questMinHeight(56.dp),
                ) { Text("Cancelar") }
            },
        )
    }
}

/**
 * Bloque «Escenario» de la ficha en Modificar: copiar el escenario de la
 * canción instalada a la lista propia y aplicar uno de la lista (u
 * oficial) a su carpeta, con respaldo previo.
 */
@Composable
internal fun ScenarioSection(st: UiState, vm: MainViewModel) {
    val summary = st.summary ?: return
    var selectedKey by remember(st.songFolderName, st.sourceName) {
        mutableStateOf<String?>(null)
    }
    var confirmApply by remember { mutableStateOf(false) }
    val enabled = st.busy == null

    val selected: SavedScenario? = selectedKey?.let { key ->
        st.scenarios.firstOrNull { it.id == key }
            ?: officialScenarioOptions().firstOrNull { it.id == key }
                ?.let { option -> option.id?.let { SavedScenario.official(it, option.label) } }
    }
    val warnings = selected?.let {
        ScenarioManager.warningsFor(it, summary.difficulties.map { d -> d.format })
    } ?: emptyList()

    Section(
        "Escenario",
        help = "Copia el escenario de esta canción a tu lista propia para usarlo en " +
            "otras canciones o al crear mapas. Si es de la comunidad (Chroma), se " +
            "guardan su entorno base oficial y los datos que lo remodelan; las " +
            "animaciones del escenario no se copian.\n\n" +
            "Al aplicar un escenario se guarda antes una copia de seguridad de " +
            "todo lo que se toca y puedes restaurar el original. Los datos Chroma " +
            "solo se escriben en dificultades del mismo formato (v2/v3) que el " +
            "escenario copiado; en las demás solo cambia el entorno base. Sin el " +
            "mod Chroma se jugará con la base oficial. Las plataformas .plat son " +
            "de PC y en Quest no tienen efecto.",
    ) {
        if (!st.sourceIsFolder) {
            Text(
                "Copiar y aplicar escenarios funciona con canciones instaladas: " +
                    "elige una de «Mis músicas» o abre su carpeta.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Section
        }

        Button(
            onClick = vm::prepareCopyScenario,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
        ) { Text("Copiar este escenario") }

        Spacer(Modifier.height(14.dp))
        Text("Aplicar a esta canción", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))

        EnvironmentPicker(
            options = listOf(
                ScenarioOption(null, "Elige un escenario…", previewEnvironment = null),
            ) + st.scenarios.map {
                ScenarioOption(
                    id = it.id,
                    label = it.name,
                    previewEnvironment = it.baseEnvironment,
                    badge = when (it.kind) {
                        ScenarioKind.CHROMA -> "Chroma · tu lista"
                        ScenarioKind.PLATFORM -> ".plat · solo PC"
                        ScenarioKind.OFFICIAL -> "Tu lista"
                    },
                )
            } + officialScenarioOptions(),
            current = selectedKey,
            enabled = enabled,
            onPick = { selectedKey = it },
        )

        if (selected != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                scenarioDetail(selected),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ScenarioWarnings(warnings)
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { confirmApply = true },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
            ) { Text("Aplicar escenario") }
        }
    }

    // Borrador copiado: nombre editable antes de guardarlo en la lista.
    st.scenarioDraft?.let { draft ->
        var name by remember(draft.id) { mutableStateOf(draft.name) }
        AlertDialog(
            onDismissRequest = vm::dismissScenarioDraft,
            title = { Text("Copiar este escenario") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(scenarioDetail(draft))
                    ScenarioWarnings(
                        ScenarioManager.warningsFor(draft, emptyList())
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nombre en tu lista") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { vm.saveScenarioDraft(name) },
                    modifier = Modifier.questMinHeight(56.dp),
                ) { Text("Guardar en mi lista") }
            },
            dismissButton = {
                TextButton(
                    onClick = vm::dismissScenarioDraft,
                    modifier = Modifier.questMinHeight(56.dp),
                ) { Text("Cancelar") }
            },
        )
    }

    if (confirmApply && selected != null) {
        AlertDialog(
            onDismissRequest = { confirmApply = false },
            title = { Text("Aplicar escenario") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "Se aplicará «${selected.name}» a la carpeta de esta canción. " +
                            "Antes se guarda una copia de seguridad de todo lo que se " +
                            "toca, para poder restaurar el original. Las notas y las " +
                            "luces no se tocan."
                    )
                    ScenarioWarnings(warnings)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmApply = false
                        vm.applyScenario(selected)
                    },
                    modifier = Modifier.questMinHeight(56.dp),
                ) { Text("Aplicar") }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmApply = false },
                    modifier = Modifier.questMinHeight(56.dp),
                ) { Text("Cancelar") }
            },
        )
    }
}

/** Avisos del escenario elegido al crear (las dificultades nuevas son v3). */
internal fun createScenarioWarnings(s: SavedScenario): List<String> =
    ScenarioManager.warningsFor(s, listOf(MapFormat.V3))
