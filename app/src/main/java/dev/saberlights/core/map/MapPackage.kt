package dev.saberlights.core.map

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Un mapa empaquetado (.zip) en memoria.
 * Si el zip trae el mapa dentro de una carpeta, al guardar se deja en la raíz,
 * que es lo que esperan SongCore y BeatSaver.
 */
class MapPackage private constructor(
    private val files: LinkedHashMap<String, ByteArray>,
) {
    companion object {
        private const val MAX_TOTAL_BYTES = 300L * 1024 * 1024

        fun fromZip(bytes: ByteArray): MapPackage {
            val entries = LinkedHashMap<String, ByteArray>()
            var total = 0L
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory) continue
                    val name = e.name.replace('\\', '/')
                    // Ignoramos rutas raras; en memoria no hay riesgo, pero no las queremos en la salida
                    if (name.startsWith("/") || name.split('/').any { it == ".." }) continue
                    if (name.startsWith("__MACOSX/")) continue
                    val data = zip.readBytes()
                    total += data.size
                    if (total > MAX_TOTAL_BYTES) throw UnsupportedMapException("El zip es demasiado grande.")
                    entries[name] = data
                }
            }
            val infoPath = entries.keys
                .filter { it.substringAfterLast('/').equals("info.dat", ignoreCase = true) }
                .minByOrNull { it.count { c -> c == '/' } }
                ?: throw UnsupportedMapException("El zip no contiene Info.dat. ¿Es un mapa de Beat Saber?")
            val prefix = infoPath.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
            val flat = LinkedHashMap<String, ByteArray>()
            for ((k, v) in entries) if (k.startsWith(prefix)) flat[k.removePrefix(prefix)] = v
            return MapPackage(flat)
        }

        fun empty() = MapPackage(LinkedHashMap())

        /**
         * Construye el paquete desde los archivos sueltos de la carpeta de
         * una canción instalada (raíz de la carpeta, sin subcarpetas), con
         * las mismas validaciones que [fromZip]: Info.dat en la raíz, sin
         * rutas que salgan de la carpeta y tamaño total limitado.
         */
        fun fromFiles(files: Map<String, ByteArray>): MapPackage {
            val clean = LinkedHashMap<String, ByteArray>()
            var total = 0L
            for ((name, data) in files) {
                val normalized = name.replace('\\', '/')
                if (normalized.isBlank() || normalized.startsWith("/") ||
                    normalized.split('/').any { it == ".." || it == "." || it.isEmpty() }
                ) {
                    throw UnsupportedMapException("La carpeta contiene un nombre de archivo no válido: «$name».")
                }
                // Solo la raíz de la canción: las subcarpetas (p. ej. el
                // respaldo de SaberLights) no forman parte del mapa.
                if (normalized.contains('/')) continue
                if (clean.keys.any { it.equals(normalized, ignoreCase = true) }) {
                    throw UnsupportedMapException("La carpeta contiene un archivo repetido: «$normalized».")
                }
                total += data.size
                if (total > MAX_TOTAL_BYTES) throw UnsupportedMapException("La carpeta del mapa es demasiado grande.")
                clean[normalized] = data.copyOf()
            }
            if (clean.keys.none { it.equals("info.dat", ignoreCase = true) }) {
                throw UnsupportedMapException("La carpeta no contiene Info.dat. ¿Es la carpeta de una canción de Beat Saber?")
            }
            return MapPackage(clean)
        }
    }

    val fileNames: Set<String> get() = files.keys

    /** Busca un archivo ignorando mayúsculas (los mapas no siempre son coherentes). */
    private fun resolve(name: String): String? =
        if (files.containsKey(name)) name else files.keys.firstOrNull { it.equals(name, ignoreCase = true) }

    fun has(name: String) = resolve(name) != null

    fun bytes(name: String): ByteArray =
        files[resolve(name) ?: throw UnsupportedMapException("Falta el archivo \"$name\" en el mapa.")]!!

    fun text(name: String): String = bytes(name).toString(Charsets.UTF_8)

    fun put(name: String, data: ByteArray) {
        files[resolve(name) ?: name] = data
    }

    fun putText(name: String, text: String) = put(name, text.toByteArray(Charsets.UTF_8))

    /** Quita un archivo del paquete (p. ej. una dificultad eliminada). */
    fun remove(name: String): Boolean {
        val key = resolve(name) ?: return false
        files.remove(key)
        return true
    }

    val infoFileName: String
        get() = files.keys.first { it.equals("info.dat", ignoreCase = true) }

    fun readInfo(): InfoDat = InfoDat.parse(text(infoFileName))

    /** Copia de los archivos actuales, para comparar tras modificar el mapa. */
    fun snapshotFiles(): Map<String, ByteArray> =
        files.mapValues { it.value.copyOf() }

    /**
     * Archivos que difieren de [original] (modificados o nuevos). Es lo que
     * hay que reescribir en la carpeta de la canción al guardar en el sitio:
     * normalmente solo los .dat de dificultades y, si cambian colores o
     * entorno, Info.dat. El audio y la carátula no se tocan.
     */
    fun modifiedFiles(original: Map<String, ByteArray>): Map<String, ByteArray> {
        val changed = LinkedHashMap<String, ByteArray>()
        for ((name, data) in files) {
            val before = original.entries
                .firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
            if (before == null || !before.contentEquals(data)) {
                changed[name] = data.copyOf()
            }
        }
        return changed
    }

    fun toZip(): ByteArray {
        // Reservar el tamaño final aproximado: sin esto el buffer crece
        // duplicándose y copia el zip entero varias veces en memoria.
        val out = ByteArrayOutputStream(files.values.sumOf { it.size } + 1024)
        ZipOutputStream(out).use { zip ->
            for ((name, data) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
