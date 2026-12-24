package dev.saberlights.core.json

/**
 * JSON mínimo y sin dependencias.
 *
 * Los números guardan su texto original para que, al reescribir un mapa,
 * todo lo que no tocamos (notas, obstáculos, datos de mods) salga idéntico.
 * Los objetos conservan el orden de sus claves.
 */
sealed class JsonValue

object JsonNull : JsonValue()

data class JsonBool(val value: Boolean) : JsonValue()

class JsonNumber(val text: String) : JsonValue() {
    constructor(value: Double) : this(formatNumber(value))
    constructor(value: Int) : this(value.toString())

    val double: Double get() = text.toDouble()
    val int: Int get() = text.toDouble().toInt()

    override fun equals(other: Any?) = other is JsonNumber && other.double == double
    override fun hashCode() = double.hashCode()
    override fun toString() = text

    companion object {
        fun formatNumber(v: Double): String {
            require(!v.isNaN() && !v.isInfinite()) { "Número no válido en JSON: $v" }
            if (v == Math.rint(v) && kotlin.math.abs(v) < 1e15) return v.toLong().toString()
            // Camino rápido con salida idéntica a "%.6f" recortado: la
            // letra flotante crea millones de números ya redondeados a
            // 3 decimales y String.format tardaba minutos en el móvil.
            // Si v cae (casi) exacto en la rejilla de 6 decimales, se
            // formatea desde el entero escalado sin pasar por format.
            if (kotlin.math.abs(v) < 1e9) {
                val scaled = Math.round(v * 1e6)
                if (kotlin.math.abs(v - scaled / 1e6) < 1e-9) {
                    val neg = scaled < 0
                    val a = kotlin.math.abs(scaled)
                    val intPart = a / 1_000_000
                    var frac = (a % 1_000_000).toString().padStart(6, '0')
                        .trimEnd('0')
                    val s = if (frac.isEmpty()) intPart.toString()
                        else "$intPart.$frac"
                    return if (neg && s != "0") "-$s" else s
                }
            }
            // 6 decimales sobran para tiempos en beats y evitan ruido tipo 0.30000000000000004
            val s = "%.6f".format(java.util.Locale.ROOT, v).trimEnd('0').trimEnd('.')
            return if (s == "-0") "0" else s
        }
    }
}

data class JsonString(val value: String) : JsonValue()

class JsonArray(val items: MutableList<JsonValue> = mutableListOf()) : JsonValue(),
    MutableList<JsonValue> by items

class JsonObject(val fields: LinkedHashMap<String, JsonValue> = LinkedHashMap()) : JsonValue() {
    operator fun get(key: String): JsonValue? = fields[key]
    operator fun set(key: String, value: JsonValue) { fields[key] = value }
    fun containsKey(key: String) = fields.containsKey(key)
    fun remove(key: String) = fields.remove(key)

    fun string(key: String): String? = (fields[key] as? JsonString)?.value
    fun double(key: String): Double? = (fields[key] as? JsonNumber)?.double
    fun int(key: String): Int? = (fields[key] as? JsonNumber)?.int
    fun bool(key: String): Boolean? = (fields[key] as? JsonBool)?.value
    fun obj(key: String): JsonObject? = fields[key] as? JsonObject
    fun array(key: String): JsonArray? = fields[key] as? JsonArray
}

class JsonParseException(message: String) : Exception(message)

object Json {

    fun parse(text: String): JsonValue {
        val p = Parser(text.removePrefix("﻿"))
        p.skipWs()
        val v = p.readValue()
        p.skipWs()
        if (!p.atEnd()) p.fail("Contenido extra tras el JSON")
        return v
    }

    fun parseObject(text: String): JsonObject =
        parse(text) as? JsonObject ?: throw JsonParseException("Se esperaba un objeto JSON")

    fun write(value: JsonValue): String = StringBuilder().also { writeTo(it, value) }.toString()

    private fun writeTo(sb: StringBuilder, v: JsonValue) {
        when (v) {
            JsonNull -> sb.append("null")
            is JsonBool -> sb.append(if (v.value) "true" else "false")
            is JsonNumber -> sb.append(v.text)
            is JsonString -> writeString(sb, v.value)
            is JsonArray -> {
                sb.append('[')
                v.items.forEachIndexed { i, item ->
                    if (i > 0) sb.append(',')
                    writeTo(sb, item)
                }
                sb.append(']')
            }
            is JsonObject -> {
                sb.append('{')
                var first = true
                for ((k, item) in v.fields) {
                    if (!first) sb.append(',')
                    first = false
                    writeString(sb, k)
                    sb.append(':')
                    writeTo(sb, item)
                }
                sb.append('}')
            }
        }
    }

    private fun writeString(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (c < ' ') sb.append("\\u%04x".format(c.code)) else sb.append(c)
            }
        }
        sb.append('"')
    }

    private class Parser(val s: String) {
        var i = 0

        fun atEnd() = i >= s.length
        fun fail(msg: String): Nothing = throw JsonParseException("$msg (posición $i)")

        fun skipWs() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        fun readValue(): JsonValue {
            if (atEnd()) fail("JSON incompleto")
            return when (val c = s[i]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> JsonString(readString())
                't' -> literal("true", JsonBool(true))
                'f' -> literal("false", JsonBool(false))
                'n' -> literal("null", JsonNull)
                else -> if (c == '-' || c.isDigit()) readNumber() else fail("Carácter inesperado '$c'")
            }
        }

        fun literal(word: String, v: JsonValue): JsonValue {
            if (!s.startsWith(word, i)) fail("Se esperaba $word")
            i += word.length
            return v
        }

        fun readNumber(): JsonNumber {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
            val text = s.substring(start, i)
            text.toDoubleOrNull() ?: fail("Número no válido '$text'")
            return JsonNumber(text)
        }

        fun readString(): String {
            i++ // comilla inicial
            val sb = StringBuilder()
            while (true) {
                if (atEnd()) fail("Cadena sin cerrar")
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (atEnd()) fail("Escape incompleto")
                        when (val e = s[i++]) {
                            '"' -> sb.append('"'); '\\' -> sb.append('\\'); '/' -> sb.append('/')
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n'); 'r' -> sb.append('\r'); 't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) fail("Escape unicode incompleto")
                                sb.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> fail("Escape no válido '\\$e'")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        fun readArray(): JsonArray {
            i++
            val arr = JsonArray()
            skipWs()
            if (i < s.length && s[i] == ']') { i++; return arr }
            while (true) {
                skipWs()
                arr.add(readValue())
                skipWs()
                if (atEnd()) fail("Array sin cerrar")
                when (s[i++]) {
                    ',' -> continue
                    ']' -> return arr
                    else -> fail("Se esperaba ',' o ']'")
                }
            }
        }

        fun readObject(): JsonObject {
            i++
            val obj = JsonObject()
            skipWs()
            if (i < s.length && s[i] == '}') { i++; return obj }
            while (true) {
                skipWs()
                if (atEnd() || s[i] != '"') fail("Se esperaba una clave")
                val key = readString()
                skipWs()
                if (atEnd() || s[i] != ':') fail("Se esperaba ':'")
                i++
                skipWs()
                obj[key] = readValue()
                skipWs()
                if (atEnd()) fail("Objeto sin cerrar")
                when (s[i++]) {
                    ',' -> continue
                    '}' -> return obj
                    else -> fail("Se esperaba ',' o '}'")
                }
            }
        }
    }
}

/** Copia profunda: el subárbol copiado se puede mutar sin tocar el original. */
fun JsonValue.deepCopy(): JsonValue = when (this) {
    JsonNull -> JsonNull
    is JsonBool -> JsonBool(value)
    is JsonNumber -> JsonNumber(text)
    is JsonString -> JsonString(value)
    is JsonArray -> JsonArray(items.map { it.deepCopy() }.toMutableList())
    is JsonObject -> JsonObject(
        LinkedHashMap<String, JsonValue>().also { copy ->
            for ((k, v) in fields) copy[k] = v.deepCopy()
        }
    )
}

/** Atajos para construir JSON a mano. */
fun jsonObj(vararg pairs: Pair<String, Any?>): JsonObject {
    val o = JsonObject()
    for ((k, v) in pairs) o[k] = toJson(v)
    return o
}

fun toJson(v: Any?): JsonValue = when (v) {
    null -> JsonNull
    is JsonValue -> v
    is Boolean -> JsonBool(v)
    is Int -> JsonNumber(v)
    is Long -> JsonNumber(v.toString())
    is Float -> JsonNumber(v.toDouble())
    is Double -> JsonNumber(v)
    is String -> JsonString(v)
    is List<*> -> JsonArray(v.map { toJson(it) }.toMutableList())
    else -> throw IllegalArgumentException("Tipo no soportado en JSON: ${v::class}")
}
