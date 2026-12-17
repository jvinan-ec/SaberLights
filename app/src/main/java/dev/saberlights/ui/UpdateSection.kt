package dev.saberlights.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.saberlights.android.AppUpdater
import dev.saberlights.android.NoReleasesException
import dev.saberlights.core.ReleaseInfo
import dev.saberlights.core.UpdateCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val latestVersion: String) : UpdateState
    data class Available(val release: ReleaseInfo) : UpdateState
    data class Downloading(val release: ReleaseInfo, val progress: Float) : UpdateState
    /** APK descargado y verificado, listo para abrir el instalador. */
    data class ReadyToInstall(val release: ReleaseInfo, val apk: File) : UpdateState
    data class Error(val message: String) : UpdateState
}

/**
 * Sección «Actualizaciones»: comprueba GitHub Releases, descarga el .apk y
 * abre el instalador del sistema. La instalación siempre la confirma el
 * usuario; en Quest y en móvil hace falta permitir a SaberLights instalar
 * apps desconocidas la primera vez.
 */
@Composable
internal fun UpdateSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val installed = remember { AppUpdater.installedVersion(context) }
    var state by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    // Se reevalúa al recomponer tras volver de ajustes.
    var canInstall by remember { mutableStateOf(AppUpdater.canInstall(context)) }

    fun check() {
        state = UpdateState.Checking
        scope.launch {
            state = try {
                val release = withContext(Dispatchers.IO) { AppUpdater.fetchLatestRelease() }
                if (UpdateCheck.isNewer(release.version, installed)) {
                    UpdateState.Available(release)
                } else {
                    UpdateState.UpToDate(release.version)
                }
            } catch (e: NoReleasesException) {
                UpdateState.Error(e.message ?: "Todavía no hay versiones publicadas.")
            } catch (e: Exception) {
                UpdateState.Error(
                    "No se pudo comprobar si hay actualización: ${e.message ?: "error de red"}. " +
                        "Revisa la conexión e inténtalo de nuevo."
                )
            }
        }
    }

    fun download(release: ReleaseInfo) {
        state = UpdateState.Downloading(release, -1f)
        scope.launch {
            state = try {
                val apk = withContext(Dispatchers.IO) {
                    AppUpdater.downloadApk(context, release) { progress ->
                        scope.launch { state = UpdateState.Downloading(release, progress) }
                    }
                }
                UpdateState.ReadyToInstall(release, apk)
            } catch (e: Exception) {
                UpdateState.Error(
                    "No se pudo descargar la actualización: ${e.message ?: "error de red"}."
                )
            }
        }
    }

    Section(
        "Actualizaciones",
        help = "Busca la última versión publicada en GitHub Releases y, si hay una nueva, la " +
            "descarga, la verifica y abre el instalador del sistema. Nunca se instala en " +
            "silencio: la primera vez hay que permitir a SaberLights instalar apps desconocidas " +
            "y confirmar cada instalación. Tus datos y mapas no se borran.",
    ) {
        Text("Versión instalada: $installed")
        Spacer(Modifier.height(6.dp))
        when (val st = state) {
            UpdateState.Idle -> {
                Button(onClick = { check() }, modifier = Modifier.questMinHeight(64.dp)) {
                    Text("Buscar actualización")
                }
            }
            UpdateState.Checking -> {
                Row {
                    Text("Comprobando si hay una versión nueva…")
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            is UpdateState.UpToDate -> {
                Text("Ya tienes la última versión (publicada: ${st.latestVersion}).")
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { check() }, modifier = Modifier.questMinHeight(56.dp)) {
                    Text("Volver a comprobar")
                }
            }
            is UpdateState.Available -> {
                Text("Hay una versión nueva: ${st.release.version} (tienes la $installed).")
                if (st.release.notes.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Hint(st.release.notes.take(600))
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = { download(st.release) }, modifier = Modifier.questMinHeight(64.dp)) {
                    Text("Descargar e instalar ${st.release.version}")
                }
            }
            is UpdateState.Downloading -> {
                Text(
                    if (st.progress >= 0f) {
                        "Descargando SaberLights ${st.release.version}… ${(st.progress * 100).toInt()}%"
                    } else {
                        "Descargando SaberLights ${st.release.version}…"
                    }
                )
                Spacer(Modifier.height(8.dp))
                if (st.progress >= 0f) {
                    LinearProgressIndicator(progress = { st.progress }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            is UpdateState.ReadyToInstall -> {
                Text("Actualización ${st.release.version} descargada y verificada.")
                Spacer(Modifier.height(6.dp))
                if (!canInstall) {
                    Hint(
                        "Antes de instalar, permite a SaberLights instalar apps desconocidas: " +
                            "pulsa «Abrir ajustes», activa el permiso para SaberLights y vuelve aquí. " +
                            "En Quest ese ajuste está en la configuración del sistema; si no lo " +
                            "encuentras, instala el .apk con SideQuest como hasta ahora."
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                context.startActivity(AppUpdater.unknownSourcesIntent(context))
                            },
                            modifier = Modifier.questMinHeight(64.dp),
                        ) { Text("Abrir ajustes") }
                        OutlinedButton(
                            onClick = { canInstall = AppUpdater.canInstall(context) },
                            modifier = Modifier.questMinHeight(56.dp),
                        ) { Text("Ya lo activé") }
                    }
                } else {
                    Hint("Se abrirá el instalador del sistema; confirma ahí para actualizar. Tus datos y mapas no se borran.")
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            context.startActivity(AppUpdater.installIntent(context, st.apk))
                        },
                        modifier = Modifier.questMinHeight(64.dp),
                    ) { Text("Instalar ${st.release.version}") }
                }
            }
            is UpdateState.Error -> {
                Text(st.message)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { check() }, modifier = Modifier.questMinHeight(56.dp)) {
                    Text("Reintentar")
                }
            }
        }
    }
}
