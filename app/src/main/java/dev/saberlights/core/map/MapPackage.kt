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

    val infoFileName: String
        get() = files.keys.first { it.equals("info.dat", ignoreCase = true) }

    fun readInfo(): InfoDat = InfoDat.parse(text(infoFileName))

    fun toZip(): ByteArray {
        val out = ByteArrayOutputStream()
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
