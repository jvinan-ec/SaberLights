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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
                    Text(s.name, fontWeight = FontWeight.SemiBold)
                    Text(
                        scenarioDetail(s),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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

        Section("Oficiales") {
            CLASSIC_ENVIRONMENT_OPTIONS.forEach { (env, label) ->
                if (env == null) return@forEach
                val already = st.scenarios.any {
                    it.kind == ScenarioKind.OFFICIAL && it.baseEnvironment == env &&
                        it.customEnvironment == null
                }
                Row(
                    Modifier.fillMaxWidth().questMinHeight(64.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(label)
                        Text(
                            "Oficial · sin mods",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = { vm.saveOfficialFavorite(env, label) },
                        enabled = st.busy == null && !already,
                        modifier = Modifier.questMinHeight(56.dp),
                    ) { Text(if (already) "En tu lista" else "Guardar favorito") }
                }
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
            ?: CLASSIC_ENVIRONMENT_OPTIONS.firstOrNull { it.first == key }
                ?.let { (env, label) -> if (env != null) SavedScenario.official(env, label) else null }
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

        var open by remember { mutableStateOf(false) }
        androidx.compose.foundation.layout.Box {
            OutlinedButton(
                onClick = { open = true },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
            ) {
                Text(
                    selected?.let { "${it.name} · ${it.requirementLabel}" }
                        ?: "Elige un escenario…"
                )
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                if (st.scenarios.isNotEmpty()) {
                    DropdownMenuItem(
                        text = { Text("— Tu lista —", fontWeight = FontWeight.Bold) },
                        onClick = {},
                        enabled = false,
                    )
                    st.scenarios.forEach { s ->
                        DropdownMenuItem(
                            text = { Text("${s.name} · ${s.requirementLabel}") },
                            onClick = { selectedKey = s.id; open = false },
                            modifier = Modifier.questMinHeight(56.dp),
                        )
                    }
                }
                DropdownMenuItem(
                    text = { Text("— Oficiales —", fontWeight = FontWeight.Bold) },
                    onClick = {},
                    enabled = false,
                )
                CLASSIC_ENVIRONMENT_OPTIONS.forEach { (env, label) ->
                    if (env == null) return@forEach
                    DropdownMenuItem(
                        text = { Text("$label · Oficial") },
                        onClick = { selectedKey = env; open = false },
                        modifier = Modifier.questMinHeight(56.dp),
                    )
                }
            }
        }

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
