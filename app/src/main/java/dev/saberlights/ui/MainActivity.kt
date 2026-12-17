package dev.saberlights.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()
    private val createVm: CreateViewModel by viewModels()
    private val musicVm: MusicViewModel by viewModels()
    private val wifiVm: WifiViewModel by viewModels()

    /** Sección visible: 0 Crear, 1 Música, 2 Modificar, 3 Escenarios, 4 Mis músicas, 5 WiFi, 6 Ajustes. */
    private var tab by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState != null) tab = savedInstanceState.getInt("tab", 0)
        else handleIntent(intent)
        setContent { SaberLightsTheme { MainScreen(vm, createVm, musicVm, wifiVm, tab, onTab = { tab = it }) } }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Abre un .zip recibido desde "Compartir" o desde el gestor de archivos. */
    private fun handleIntent(intent: Intent?) {
        val uri: Uri? = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            else -> null
        }
        if (uri != null) {
            tab = AppSection.MODIFY.ordinal
            vm.openZip(uri)
        }
    }
}
