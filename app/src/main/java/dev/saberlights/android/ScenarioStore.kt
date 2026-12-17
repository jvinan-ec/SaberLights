package dev.saberlights.android

import android.content.Context
import dev.saberlights.core.SavedScenario
import dev.saberlights.core.ScenariosCodec
import java.io.File

/**
 * Colección de escenarios guardados por el usuario, en un archivo propio
 * dentro de filesDir (con versión en el codec). Escritura atómica con
 * temporal + rename, como el escaneo de música.
 */
object ScenarioStore {

    private const val FILE_NAME = "scenarios.json"

    @Synchronized
    fun load(context: Context): List<SavedScenario> {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return emptyList()
        return try {
            ScenariosCodec.decode(file.readText(Charsets.UTF_8))
        } catch (e: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun save(context: Context, scenarios: List<SavedScenario>) {
        val file = File(context.filesDir, FILE_NAME)
        val tmp = File(context.filesDir, "$FILE_NAME.tmp")
        tmp.writeText(ScenariosCodec.encode(scenarios), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
            tmp.delete()
        }
    }
}
