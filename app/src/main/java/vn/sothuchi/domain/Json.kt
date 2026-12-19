package vn.sothuchi.domain

internal sealed interface JsonValue {
    data class Obj(val fields: Map<String, JsonValue>) : JsonValue
    data class Arr(val items: List<JsonValue>) : JsonValue
    data class Str(val value: String) : JsonValue
    data class IntVal(val value: Long) : JsonValue
    data class Bool(val value: Boolean) : JsonValue
    data object Null : JsonValue
}

internal object JsonWriter {
    fun appendQuoted(sb: StringBuilder, value: String) {
        sb.append('"')
        var index = 0
        while (index < value.length) {
            val c = value[index]
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '\b' -> sb.append("\\b")
                c == '\u000C' -> sb.append("\\f")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c < ' ' -> {
                    sb.append("\\u")
                    sb.append(c.code.toString(16).padStart(4, '0'))
                }
                Character.isHighSurrogate(c) -> {
                    if (index + 1 < value.length && Character.isLowSurrogate(value[index + 1])) {
                        sb.append(c).append(value[index + 1])
                        index++
                    } else {
                        sb.append('\uFFFD')
                    }
                }
                Character.isLowSurrogate(c) -> sb.append('\uFFFD')
                else -> sb.append(c)
            }
            index++
        }
        sb.append('"')
    }

    fun appendNullableString(sb: StringBuilder, value: String?) {
        if (value == null) sb.append("null") else appendQuoted(sb, value)
    }
}

internal class JsonParseFailure : Exception()

internal class JsonParser(private val text: String) {
    private var pos = 0

    fun parse(): JsonValue? = try {
        skipWhitespace()
        val value = parseValue(1)
        skipWhitespace()
        if (pos == text.length) value else null
    } catch (_: JsonParseFailure) {
        null
    }

    private fun fail(): Nothing = throw JsonParseFailure()

    private fun skipWhitespace() {
        while (pos < text.length) {
            when (text[pos]) {
                ' ', '\t', '\n', '\r' -> pos++
                else -> return
            }
        }
    }

    private fun parseValue(depth: Int): JsonValue {
        if (depth > BackupCodec.MAX_DEPTH) fail()
        if (pos >= text.length) fail()
        return when (val c = text[pos]) {
            '{' -> parseObject(depth)
            '[' -> parseArray(depth)
            '"' -> JsonValue.Str(parseString())
            't' -> {
                expect("true")
                JsonValue.Bool(true)
            }
            'f' -> {
                expect("false")
                JsonValue.Bool(false)
            }
            'n' -> {
                expect("null")
                JsonValue.Null
            }
            else -> if (c == '-' || c in '0'..'9') JsonValue.IntVal(parseLong()) else fail()
        }
    }

    private fun expect(token: String) {
        if (!text.startsWith(token, pos)) fail()
        pos += token.length
    }

    private fun parseObject(depth: Int): JsonValue {
        pos++
        val fields = LinkedHashMap<String, JsonValue>()
        skipWhitespace()
        if (pos < text.length && text[pos] == '}') {
            pos++
            return JsonValue.Obj(fields)
        }
        while (true) {
            skipWhitespace()
            if (pos >= text.length || text[pos] != '"') fail()
            val key = parseString()
            if (fields.containsKey(key)) fail()
            skipWhitespace()
            if (pos >= text.length || text[pos] != ':') fail()
            pos++
            skipWhitespace()
            fields[key] = parseValue(depth + 1)
            skipWhitespace()
            if (pos >= text.length) fail()
            when (text[pos]) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return JsonValue.Obj(fields)
                }
                else -> fail()
            }
        }
    }

    private fun parseArray(depth: Int): JsonValue {
        pos++
        val items = ArrayList<JsonValue>()
        skipWhitespace()
        if (pos < text.length && text[pos] == ']') {
            pos++
            return JsonValue.Arr(items)
        }
        while (true) {
            skipWhitespace()
            val value = parseValue(depth + 1)
            if (items.size >= BackupCodec.MAX_RECORD_COUNT) fail()
            items.add(value)
            skipWhitespace()
            if (pos >= text.length) fail()
            when (text[pos]) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return JsonValue.Arr(items)
                }
                else -> fail()
            }
        }
    }

    private fun parseString(): String {
        pos++
        val sb = StringBuilder()
        while (true) {
            if (pos >= text.length) fail()
            val c = text[pos++]
            when {
                c == '"' -> return sb.toString()
                c == '\\' -> {
                    if (pos >= text.length) fail()
                    when (val esc = text[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            val code = readHex4()
                            if (Character.isHighSurrogate(code)) {
                                if (pos + 1 >= text.length || text[pos] != '\\' || text[pos + 1] != 'u') fail()
                                pos += 2
                                val low = readHex4()
                                if (!Character.isLowSurrogate(low)) fail()
                                sb.append(code).append(low)
                            } else if (Character.isLowSurrogate(code)) {
                                fail()
                            } else {
                                sb.append(code)
                            }
                        }
                        else -> fail()
                    }
                }
                c < ' ' -> fail()
                Character.isHighSurrogate(c) -> {
                    if (pos < text.length && Character.isLowSurrogate(text[pos])) {
                        sb.append(c).append(text[pos])
                        pos++
                    } else {
                        fail()
                    }
                }
                Character.isLowSurrogate(c) -> fail()
                else -> sb.append(c)
            }
        }
    }

    private fun readHex4(): Char {
        if (pos + 4 > text.length) fail()
        var value = 0
        repeat(4) {
            val c = text[pos++]
            val digit = when (c) {
                in '0'..'9' -> c - '0'
                in 'a'..'f' -> c - 'a' + 10
                in 'A'..'F' -> c - 'A' + 10
                else -> fail()
            }
            value = value * 16 + digit
        }
        return value.toChar()
    }

    private fun parseLong(): Long {
        val start = pos
        if (pos < text.length && text[pos] == '-') pos++
        if (pos >= text.length) fail()
        val first = text[pos]
        if (first == '0') {
            pos++
            if (pos < text.length && text[pos] in '0'..'9') fail()
        } else if (first in '1'..'9') {
            pos++
            while (pos < text.length && text[pos] in '0'..'9') pos++
        } else {
            fail()
        }
        if (pos < text.length && (text[pos] == '.' || text[pos] == 'e' || text[pos] == 'E')) fail()
        val token = text.substring(start, pos)
        return token.toLongOrNull() ?: fail()
    }
}
