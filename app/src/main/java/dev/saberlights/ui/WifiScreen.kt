package dev.saberlights.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.saberlights.android.TransferNotifier
import dev.saberlights.core.WifiSavedDevice
import dev.saberlights.core.WifiSavedDevices

/**
 * Sección «WiFi»: enviar mapas del móvil a las Quest sin cables.
 *
 * En las Quest se abre «Recibir mapas» (servidor local temporal con código
 * de emparejamiento); en el móvil se elige el mapa y el dispositivo. Todo
 * ocurre en la red local: sin cuentas ni nube. Al salir de la sección, el
 * receptor y la búsqueda se apagan.
 */
@Composable
fun WifiTab(vm: WifiViewModel, onGoSettings: () -> Unit) {
    val st by vm.state.collectAsStateWithLifecycle()
    val quest = LocalQuestUi.current
    var manualAddress by remember { mutableStateOf("") }
    var codeText by remember { mutableStateOf("") }
    var deviceToDelete by remember { mutableStateOf<WifiSavedDevice?>(null) }

    val zipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) vm.pickZip(uri) }

    // Permiso de notificaciones (Android 13+): se pide al activar «Recibir
    // mapas» o al enviar por primera vez. La acción sigue igual si se
    // deniega: quedan el aviso en pantalla y el sonido dentro de la app.
    val context = LocalContext.current
    var askedPermission by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        val action = pendingAction
        pendingAction = null
        action?.invoke()
    }
    fun withNotificationPermission(action: () -> Unit) {
        if (TransferNotifier.shouldRequestPermission(context, askedPermission)) {
            askedPermission = true
            pendingAction = action
            permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }

    DisposableEffect(Unit) {
        onDispose { vm.onLeaveSection() }
    }

    SectionColumn {
        Section(
            "Recibir mapas",
            help = "Enciende el receptor solo mientras esta pantalla está abierta. " +
                "La primera vez, el móvil te pedirá el código de 6 dígitos que se ve " +
                "aquí; después el emparejamiento queda guardado y ya no hará falta.\n\n" +
                "Cada mapa recibido se valida y se instala solo en tu carpeta " +
                "CustomLevels, en una carpeta nueva sin sobrescribir nada. Al salir " +
                "de esta sección el receptor se apaga y el código caduca.\n\n" +
                "El móvil y las Quest tienen que estar en la misma WiFi. Sin cuentas " +
                "ni nube: el mapa viaja directo de un dispositivo al otro.\n\n" +
                "Al recibir e instalar un mapa verás el aviso en pantalla, sonará " +
                "un tono y, si das el permiso de notificaciones, también llegará " +
                "una notificación «Mapa recibido e instalado». En las Quest la " +
                "notificación del sistema puede no verse como en el móvil; el " +
                "aviso en pantalla y el sonido sí. Puedes apagarlos en Ajustes.",
        ) {
            if (!st.receiving) {
                Text(
                    "Este dispositivo: ${st.deviceName}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { withNotificationPermission { vm.startReceiving() } },
                    modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                ) { Text(if (quest) "Recibir mapas en estas Quest" else "Recibir mapas aquí") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onGoSettings,
                    modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                ) { Text("Elegir carpeta CustomLevels en Ajustes") }
            } else {
                Text(
                    "Esperando mapas… Este dispositivo: ${st.deviceName}",
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(10.dp))
                Text("Código de emparejamiento", style = MaterialTheme.typography.labelLarge)
                Text(
                    st.receiveCode ?: "------",
                    fontSize = if (quest) 56.sp else 44.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 8.sp,
                )
                st.receiveAddress?.let {
                    Text(
                        "Dirección (por si el móvil no te encuentra solo): $it",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = vm::stopReceiving,
                    modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                ) { Text("Dejar de recibir") }
            }
            st.lastReceived?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = MaterialTheme.colorScheme.primary)
            }
        }

        Section(
            "Enviar a mis Quest",
            help = "Elige el mapa (un .zip, el que acabas de crear o uno de Mis " +
                "músicas desde su ficha) y luego tus Quest en la lista. La primera " +
                "vez te pedirá el código de 6 dígitos que se ve en las Quest con " +
                "«Recibir mapas» abierto; después ya no.\n\n" +
                "Si tus Quest no aparecen en la lista, puede que el router bloquee " +
                "el descubrimiento: escribe a mano la dirección que se ve en las " +
                "Quest (por ejemplo 192.168.1.50:47821). Ambos dispositivos deben " +
                "estar en la misma WiFi.\n\n" +
                "Los dispositivos emparejados quedan guardados sin duplicarse; " +
                "si alguno ya no lo usas, elimínalo de la lista con «Eliminar».\n\n" +
                "Cuando las Quest confirmen la instalación, el móvil avisa con " +
                "sonido y notificación «Mapa instalado en tus Quest»; si el envío " +
                "falla, avisa del error. Se puede apagar en Ajustes.",
        ) {
            val pending = st.pendingMap
            if (pending != null) {
                Text(
                    "Mapa a enviar: ${pending.fileName} " +
                        "(${"%.1f".format(pending.zipBytes.size / 1024.0 / 1024.0)} MB)",
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
            } else {
                Text(
                    "Todavía no hay mapa elegido. Crea uno en «Crear», abre uno en " +
                        "«Modificar» y pulsa «Enviar a mis Quest», o elige un .zip aquí.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
            }
            OutlinedButton(
                onClick = {
                    zipLauncher.launch(
                        arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
                    )
                },
                enabled = st.busy == null,
                modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
            ) { Text("Elegir mapa (.zip)…") }

            Spacer(Modifier.height(14.dp))
            if (st.searching) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Buscando tus Quest en la WiFi…", Modifier.weight(1f))
                    OutlinedButton(
                        onClick = vm::stopSearch,
                        modifier = Modifier.questMinHeight(56.dp),
                    ) { Text("Parar") }
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                Button(
                    onClick = vm::startSearch,
                    enabled = st.busy == null,
                    modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                ) { Text("Buscar mis Quest") }
            }

            st.searchMessage?.let { message ->
                Spacer(Modifier.height(8.dp))
                Hint(message)
            }

            st.peers.forEach { peer ->
                Spacer(Modifier.height(8.dp))
                val paired = WifiSavedDevices.find(
                    st.savedDevices, peer.id, peer.name, peer.host,
                )?.token?.isNotBlank() == true
                Button(
                    onClick = { withNotificationPermission { vm.selectPeer(peer) } },
                    enabled = st.busy == null,
                    modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                ) {
                    Text(
                        "Enviar a ${peer.name}" + if (paired) " (emparejado)" else "",
                    )
                }
            }
            if (st.searching && st.peers.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Hint(
                    "Si no aparecen, comprueba que en las Quest está abierto " +
                        "«Recibir mapas» y que ambos están en la misma WiFi."
                )
            }

            if (st.savedDevices.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text("Dispositivos guardados", style = MaterialTheme.typography.labelLarge)
                st.savedDevices.forEach { device ->
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(device.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                when {
                                    device.host.isNotBlank() && device.port > 0 ->
                                        "${device.host}:${device.port}" +
                                            if (device.token.isNotBlank()) " · emparejado" else ""
                                    device.token.isNotBlank() -> "Emparejado"
                                    else -> "Sin emparejar"
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        OutlinedButton(
                            onClick = { withNotificationPermission { vm.selectSavedDevice(device) } },
                            enabled = st.busy == null,
                            modifier = Modifier.questMinHeight(56.dp),
                        ) { Text("Enviar") }
                        Spacer(Modifier.width(8.dp))
                        TextButton(
                            onClick = { deviceToDelete = device },
                            enabled = st.busy == null,
                            modifier = Modifier.questMinHeight(56.dp),
                        ) { Text("Eliminar") }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text("O escribe la dirección de las Quest", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = manualAddress,
                    onValueChange = { manualAddress = it },
                    label = { Text("192.168.1.50:47821") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { withNotificationPermission { vm.useManualAddress(manualAddress) } },
                    enabled = st.busy == null && manualAddress.isNotBlank(),
                    modifier = Modifier.questMinHeight(64.dp),
                ) { Text("Conectar") }
            }
            st.selectedPeer?.let { peer ->
                Spacer(Modifier.height(8.dp))
                Text(
                    "Dispositivo elegido: ${peer.name} (${peer.host}:${peer.port})",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (pending != null) {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { withNotificationPermission { vm.sendTo(peer, code = null) } },
                        enabled = st.busy == null,
                        modifier = Modifier.fillMaxWidth().questMinHeight(64.dp),
                    ) { Text("Enviar «${pending.fileName}»") }
                }
            }
        }

        st.busy?.let { msg ->
            Column {
                Text(msg)
                Spacer(Modifier.height(6.dp))
                val p = st.progress
                if (p != null) {
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                    Text(
                        "Enviando… ${(p * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
        st.error?.let { ErrorCard(it, vm::dismissError) }
        st.notice?.let { Hint(it) }
    }

    val needsCode = st.needsCodeFor
    if (needsCode != null) {
        AlertDialog(
            onDismissRequest = vm::cancelCode,
            title = { Text("Emparejar con ${needsCode.name}") },
            text = {
                Column {
                    Text(
                        "Escribe el código de 6 dígitos que se ve en las Quest, " +
                            "en «Recibir mapas». Solo hace falta la primera vez."
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = codeText,
                        onValueChange = { codeText = it.filter { c -> c.isDigit() }.take(6) },
                        label = { Text("Código") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { val code = codeText; codeText = ""; withNotificationPermission { vm.submitCode(code) } },
                    enabled = codeText.length == 6,
                    modifier = Modifier.questMinHeight(56.dp),
                ) { Text("Emparejar y enviar") }
            },
            dismissButton = {
                TextButton(
                    onClick = { vm.cancelCode(); codeText = "" },
                    modifier = Modifier.questMinHeight(56.dp),
                ) { Text("Cancelar") }
            },
        )
    }

    deviceToDelete?.let { device ->
        AlertDialog(
            onDismissRequest = { deviceToDelete = null },
            title = { Text("Eliminar «${device.name}»") },
            text = {
                Text(
                    "Se quitará de la lista de dispositivos guardados y se " +
                        "olvidará su emparejamiento. La próxima vez que envíes " +
                        "a ese dispositivo te pedirá el código otra vez."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { vm.deleteSavedDevice(device); deviceToDelete = null },
                    modifier = Modifier.questMinHeight(56.dp),
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(
                    onClick = { deviceToDelete = null },
                    modifier = Modifier.questMinHeight(56.dp),
                ) { Text("Cancelar") }
            },
        )
    }
}
