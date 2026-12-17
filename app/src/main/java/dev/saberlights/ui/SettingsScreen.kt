package dev.saberlights.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * «Ajustes»: carpeta CustomLevels e instalación automática, estilo por
 * defecto, extras de Crear mapas y actualizaciones. Todo lo que hay aquí
 * hace algo real y se recuerda entre sesiones.
 */
@Composable
fun SettingsTab(vm: MainViewModel, createVm: CreateViewModel) {
    val st by vm.state.collectAsStateWithLifecycle()
    val create by createVm.state.collectAsStateWithLifecycle()
    val busy = st.busy != null || create.busy != null

    SectionColumn {
        CustomLevelsSection(
            status = st.customLevels,
            autoInstall = st.autoInstallCustomLevels,
            enabled = !busy,
            onPicked = vm::onCustomLevelsPicked,
            onToggleAuto = vm::setAutoInstallCustomLevels,
        )

        Section(
            "Estilo por defecto",
            help = "La intensidad y los colores con los que empiezan Crear mapas y Modificar. " +
                "Puedes cambiarlos también en cada sección; lo último que elijas es lo que se recuerda.",
        ) {
            Text("Intensidad de luces", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            IntensityPicker(st.intensity, enabled = !busy, onPick = vm::setIntensity)
            Spacer(Modifier.height(10.dp))
            ColorSection(
                useCustom = st.useCustomColors,
                colors = st.colors,
                enabled = !busy,
                onUseCustom = vm::setUseCustomColors,
                onPreset = vm::applyPreset,
                onColor = vm::setColor,
            )
        }

        Section(
            "Extras al crear mapas",
            help = "Qué elementos opcionales llevan los mapas nuevos. Paredes y bombas van por " +
                "separado: puedes dejar solo paredes, solo bombas, ambas o ninguna.\n\n" +
                "En Fácil no se añade nada de esto. Las bombas salen desde Difícil, los arcos " +
                "desde Normal y las cadenas desde Difícil.",
        ) {
            SwitchRow(
                checked = create.walls,
                enabled = !busy,
                onToggle = createVm::setWalls,
                title = "Paredes",
                detail = "Laterales en las partes fuertes; agacharse o esquivar en las pausas.",
            )
            SwitchRow(
                checked = create.bombs,
                enabled = !busy,
                onToggle = createVm::setBombs,
                title = "Bombas",
                detail = "En celdas por las que no pasa ningún sable, desde Difícil.",
            )
            SwitchRow(
                checked = create.arcsAndChains,
                enabled = !busy,
                onToggle = createVm::setArcsAndChains,
                title = "Arcos y cadenas",
                detail = "Arcos desde Normal; cadenas de varios eslabones desde Difícil.",
            )
        }

        UpdateSection()
    }
}
