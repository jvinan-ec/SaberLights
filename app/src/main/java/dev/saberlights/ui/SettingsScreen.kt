package dev.saberlights.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.saberlights.android.TransferNotifier
import java.text.DateFormat
import java.util.Date

/**
 * «Ajustes»: carpeta CustomLevels e instalación automática, biblioteca de
 * música del dispositivo, estilo por defecto, extras de Crear mapas y
 * actualizaciones. Todo lo que hay aquí hace algo real y se recuerda entre
 * sesiones.
 */
@Composable
fun SettingsTab(vm: MainViewModel, createVm: CreateViewModel, musicVm: MusicViewModel, wifiVm: WifiViewModel) {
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

        MusicLibrarySection(musicVm)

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

        NotificationsSection(wifiVm)

        UpdateSection()
    }
}

/**
 * «Biblioteca»: carpetas de música del dispositivo para la sección
 * «Música». Se eligen con el selector del sistema (SAF), con permiso
 * persistente, y el escaneo guarda la lista para no repetirlo al abrir.
 */
@Composable
private fun MusicLibrarySection(musicVm: MusicViewModel) {
    val st by musicVm.state.collectAsStateWithLifecycle()
    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) musicVm.addFolder(uri) }

    Section(
        "Biblioteca",
        help = "Las carpetas de música de tu dispositivo para la sección «Música»: " +
            "por ejemplo tu carpeta «Musica» en el móvil o «Descargas» en las Quest. " +
            "Puedes elegir varias; se escanean también sus subcarpetas buscando " +
            "mp3, ogg, m4a, wav, flac y demás audio que la app sabe decodificar.\n\n" +
            "El escaneo solo lee nombres y formatos, sin abrir las canciones, así que " +
            "aunque tengas miles tarda segundos. La lista queda guardada en la app y " +
            "no se vuelve a escanear al abrir; usa «Volver a escanear» cuando añadas " +
            "canciones nuevas a tus carpetas.\n\n" +
            "Esto es tu música del dispositivo, no los mapas instalados: esos están " +
            "en «Mis músicas» (CustomLevels).",
    ) {
        if (st.folders.isEmpty()) {
            Text(
                "Sin carpetas de música todavía.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            st.folders.forEach { folder ->
                Row(
                    Modifier.fillMaxWidth().questMinHeight(64.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "Carpeta de música",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { musicVm.removeFolder(folder) },
                        enabled = !st.scanning,
                        modifier = Modifier.questMinHeight(56.dp),
                    ) { Text("Quitar") }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { folderLauncher.launch(null) },
            enabled = !st.scanning,
            modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
        ) { Text("Añadir carpeta de música…") }
        Spacer(Modifier.height(10.dp))
        Text(
            buildString {
                append("${st.counts.folders} ")
                append(if (st.counts.folders == 1) "carpeta elegida" else "carpetas elegidas")
                append(" · ${st.counts.tracks} canciones escaneadas")
                if (st.foldersScanned > 0) append(" en ${st.foldersScanned} carpetas")
                if (st.lastScanAt > 0) {
                    append(
                        " · último escaneo: " + DateFormat
                            .getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                            .format(Date(st.lastScanAt))
                    )
                }
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (st.scanning) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            val progress = st.scanProgress
            Text(
                if (progress == null) {
                    "Escaneando tus carpetas…"
                } else {
                    "${progress.tracksFound} canciones · ${progress.foldersScanned} carpetas · ${progress.currentFolder}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = musicVm::cancelScan,
                modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
            ) { Text("Cancelar escaneo") }
        } else {
            Spacer(Modifier.height(10.dp))
            if (st.scanPending || st.lastScanAt == 0L) {
                Button(
                    onClick = musicVm::scan,
                    enabled = st.folders.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                ) { Text("Guardar y escanear") }
                Spacer(Modifier.height(8.dp))
            }
            OutlinedButton(
                onClick = musicVm::scan,
                enabled = st.folders.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
            ) { Text("Volver a escanear") }
        }
        st.error?.let {
            Spacer(Modifier.height(8.dp))
            ErrorCard(it, musicVm::dismissMessage)
        }
        st.notice?.let {
            Spacer(Modifier.height(8.dp))
            Hint(it)
        }
    }
}

/**
 * «Notificaciones»: avisos al enviar un mapa a las Quest y al recibirlo e
 * instalarlo. Notificación del sistema y sonido se apagan por separado.
 */
@Composable
private fun NotificationsSection(wifiVm: WifiViewModel) {
    val st by wifiVm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var askedPermission by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    Section(
        "Notificaciones",
        help = "Cuando envías un mapa a las Quest y confirman la instalación, el " +
            "móvil avisa con sonido y notificación «Mapa instalado en tus Quest». " +
            "En las Quest, al recibir e instalar un mapa, avisa igual con " +
            "«Mapa recibido e instalado». Si algo falla, avisa del error.\n\n" +
            "En Android 13 o más hay que dar el permiso de notificaciones; si lo " +
            "deniegas, quedan el aviso en pantalla y el sonido dentro de la app. " +
            "En las Quest la notificación del sistema puede no verse como en el " +
            "móvil (panel 2D de Horizon OS); el aviso en pantalla y el sonido sí. " +
            "El sonido respeta el silencio y el «No molestar» del dispositivo.",
    ) {
        SwitchRow(
            checked = st.alertSettings.notificationsEnabled,
            enabled = true,
            onToggle = { enabled ->
                wifiVm.setNotificationsEnabled(enabled)
                if (enabled && !askedPermission &&
                    TransferNotifier.shouldRequestPermission(context, false)
                ) {
                    askedPermission = true
                    permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            title = "Notificaciones al enviar y recibir",
            detail = "Aviso del sistema cuando el mapa se instala en las Quest o llega aquí.",
        )
        SwitchRow(
            checked = st.alertSettings.soundEnabled,
            enabled = true,
            onToggle = wifiVm::setNotificationSoundEnabled,
            title = "Sonido de los avisos",
            detail = "Tono de éxito o de error, además del aviso en pantalla.",
        )
    }
}
