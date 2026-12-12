package dev.ponytojas.couch.tmdb

/**
 * A small JSON reader (objects -> Map, arrays -> List, numbers -> Double, strings, Boolean, null).
 * Pure Kotlin so it runs in JVM unit tests and adds nothing to the APK beyond its own few classes.
 * Malformed input returns null instead of throwing.
 */
object Json {
    fun parse(text: String): Any? =
        try {
            val p = Reader(text)
            val v = p.value()
            p.skipWs()
            if (p.i == text.length) v else null
        } catch (_: RuntimeException) {
            null
        }

    @Suppress("UNCHECKED_CAST") fun Any?.obj(): Map<String, Any?>? = this as? Map<String, Any?>

    @Suppress("UNCHECKED_CAST") fun Any?.arr(): List<Any?> = (this as? List<Any?>).orEmpty()

    fun Any?.str(): String? = this as? String

    fun Any?.num(): Double? = this as? Double

    fun Any?.int(): Int? = (this as? Double)?.toInt()

    private class Reader(val s: String) {
        var i = 0

        fun skipWs() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        fun value(): Any? {
            skipWs()
            return when (val c = s[i]) {
                '{' -> objectValue()
                '[' -> arrayValue()
                '"' -> string()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c.isDigit()) number() else error("unexpected $c")
            }
        }

        private fun literal(word: String, v: Any?): Any? {
            if (!s.startsWith(word, i)) error("bad literal")
            i += word.length
            return v
        }

        private fun number(): Double {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            return s.substring(start, i).toDouble()
        }

        private fun string(): String {
            i++ // opening quote
            val sb = StringBuilder()
            while (true) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' ->
                        when (val e = s[i++]) {
                            'n' -> sb.append('\n')
                            't' -> sb.append('\t')
                            'r' -> sb.append('\r')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'u' -> {
                                sb.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> sb.append(e)
                        }
                    else -> sb.append(c)
                }
            }
        }

        private fun arrayValue(): List<Any?> {
            i++
            val out = ArrayList<Any?>()
            skipWs()
            if (s[i] == ']') {
                i++
                return out
            }
            while (true) {
                out += value()
                skipWs()
                when (s[i++]) {
                    ',' -> Unit
                    ']' -> return out
                    else -> error("bad array")
                }
            }
        }

        private fun objectValue(): Map<String, Any?> {
            i++
            val out = LinkedHashMap<String, Any?>()
            skipWs()
            if (s[i] == '}') {
                i++
                return out
            }
            while (true) {
                skipWs()
                val k = string()
                skipWs()
                if (s[i++] != ':') error("bad object")
                out[k] = value()
                skipWs()
                when (s[i++]) {
                    ',' -> Unit
                    '}' -> return out
                    else -> error("bad object")
                }
            }
        }
    }
}

/** Serialises the same shapes [Json.parse] returns (Map, List, String, numbers, Boolean, null). */
fun jsonWrite(v: Any?): String = StringBuilder().also { write(it, v) }.toString()

private fun write(sb: StringBuilder, v: Any?) {
    when (v) {
        null -> sb.append("null")
        is Boolean -> sb.append(v)
        is Int,
        is Long -> sb.append(v)
        is Number -> sb.append(v.toDouble())
        is String -> quote(sb, v)
        is Map<*, *> -> {
            sb.append('{')
            var first = true
            for ((k, x) in v) {
                if (!first) sb.append(',')
                first = false
                quote(sb, k.toString())
                sb.append(':')
                write(sb, x)
            }
            sb.append('}')
        }
        is List<*> -> {
            sb.append('[')
            v.forEachIndexed { i, x ->
                if (i > 0) sb.append(',')
                write(sb, x)
            }
            sb.append(']')
        }
        else -> quote(sb, v.toString())
    }
}

private fun quote(sb: StringBuilder, s: String) {
    sb.append('"')
    for (c in s) {
        when {
            c == '"' -> sb.append("\\\"")
            c == '\\' -> sb.append("\\\\")
            c == '\n' -> sb.append("\\n")
            c < ' ' -> sb.append("\\u%04x".format(c.code))
            else -> sb.append(c)
        }
    }
    sb.append('"')
}
