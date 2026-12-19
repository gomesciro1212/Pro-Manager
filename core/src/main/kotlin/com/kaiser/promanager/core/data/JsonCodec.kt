package com.kaiser.promanager.core.data

/**
 * Parser e escritor canônico JSON mínimos, determinísticos e com limites.
 *
 * Forma canônica (a mesma do checksum do pacote): chaves de objeto
 * ordenadas, separadores compactos (`,` e `:` sem espaço), strings em
 * UTF-8 sem escapar não-ASCII, escapes só para `"`, `\` e controles
 * (`\b \f \n \r \t` e `\u00xx` minúsculo para os demais). É a saída de
 * `json.dumps(..., sort_keys=True, separators=(",", ":"), ensure_ascii=False)`
 * da frente de dados, para o checksum conferir entre as frentes.
 *
 * Limites duros de entrada (dado ruim nunca vira crash nem consumo sem
 * fim): tamanho total, profundidade de aninhamento, itens por contêiner e
 * tamanho de string. Violação vira [JsonParseResult.Failure] com posição.
 */
internal object JsonCodec {
    const val MAX_INPUT_CHARS: Int = 64 * 1024 * 1024
    const val MAX_DEPTH: Int = 64
    const val MAX_CONTAINER_ITEMS: Int = 1_000_000
    const val MAX_STRING_CHARS: Int = 1_000_000

    sealed interface JsonParseResult {
        data class Success(val value: JsonValue) : JsonParseResult
        data class Failure(val detail: String, val position: Int) : JsonParseResult
    }

    private class ParseFailure(val detail: String, val position: Int) : Exception(detail)

    fun parse(text: String): JsonParseResult {
        if (text.length > MAX_INPUT_CHARS) {
            return JsonParseResult.Failure(
                "entrada maior que o limite de $MAX_INPUT_CHARS caracteres",
                MAX_INPUT_CHARS,
            )
        }
        val parser = Parser(text)
        return try {
            parser.skipWhitespace()
            val value = parser.parseValue(depth = 0)
            parser.skipWhitespace()
            if (!parser.atEnd()) {
                throw ParseFailure("conteúdo após o valor JSON", parser.position)
            }
            JsonParseResult.Success(value)
        } catch (e: ParseFailure) {
            JsonParseResult.Failure(e.detail, e.position)
        }
    }

    /** Escreve [value] na forma canônica descrita acima. */
    fun writeCanonical(value: JsonValue): String {
        val out = StringBuilder()
        writeValue(value, out)
        return out.toString()
    }

    private fun writeValue(value: JsonValue, out: StringBuilder) {
        when (value) {
            JsonValue.JsonNull -> out.append("null")
            is JsonValue.JsonBool -> out.append(if (value.value) "true" else "false")
            is JsonValue.JsonNumber -> out.append(value.raw)
            is JsonValue.JsonString -> writeString(value.value, out)
            is JsonValue.JsonArray -> {
                out.append('[')
                value.items.forEachIndexed { index, item ->
                    if (index > 0) out.append(',')
                    writeValue(item, out)
                }
                out.append(']')
            }
            is JsonValue.JsonObject -> {
                out.append('{')
                val keys = value.fields.keys.sorted()
                keys.forEachIndexed { index, key ->
                    if (index > 0) out.append(',')
                    writeString(key, out)
                    out.append(':')
                    writeValue(value.fields.getValue(key), out)
                }
                out.append('}')
            }
        }
    }

    private fun writeString(text: String, out: StringBuilder) {
        out.append('"')
        var needsEscape = false
        for (ch in text) {
            if (ch == '"' || ch == '\\' || ch < ' ') {
                needsEscape = true
                break
            }
        }
        if (!needsEscape) {
            out.append(text)
            out.append('"')
            return
        }
        for (ch in text) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> {
                    if (ch < ' ') {
                        out.append("\\u")
                        out.append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        out.append(ch)
                    }
                }
            }
        }
        out.append('"')
    }

    private class Parser(private val text: String) {
        var position: Int = 0
            private set

        fun atEnd(): Boolean = position >= text.length

        fun skipWhitespace() {
            while (position < text.length) {
                val ch = text[position]
                if (ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r') {
                    position++
                } else {
                    return
                }
            }
        }

        private fun fail(detail: String): Nothing = throw ParseFailure(detail, position)

        private fun peek(): Char = if (atEnd()) fail("fim inesperado da entrada") else text[position]

        fun parseValue(depth: Int): JsonValue {
            if (depth > MAX_DEPTH) fail("aninhamento maior que $MAX_DEPTH níveis")
            return when (val ch = peek()) {
                '{' -> parseObject(depth)
                '[' -> parseArray(depth)
                '"' -> JsonValue.JsonString(parseString())
                't' -> parseLiteral("true", JsonValue.JsonBool(true))
                'f' -> parseLiteral("false", JsonValue.JsonBool(false))
                'n' -> parseLiteral("null", JsonValue.JsonNull)
                '-' -> parseNumber()
                in '0'..'9' -> parseNumber()
                else -> fail("caractere inesperado: '$ch'")
            }
        }

        private fun parseLiteral(literal: String, value: JsonValue): JsonValue {
            if (!text.startsWith(literal, position)) fail("literal inválido, esperado '$literal'")
            position += literal.length
            return value
        }

        private fun parseObject(depth: Int): JsonValue {
            position++ // '{'
            val fields = LinkedHashMap<String, JsonValue>()
            skipWhitespace()
            if (!atEnd() && text[position] == '}') {
                position++
                return JsonValue.JsonObject(fields)
            }
            while (true) {
                skipWhitespace()
                if (peek() != '"') fail("chave de objeto deve ser string")
                val key = parseString()
                if (fields.containsKey(key)) fail("chave duplicada no objeto: '$key'")
                if (fields.size >= MAX_CONTAINER_ITEMS) fail("objeto maior que o limite")
                skipWhitespace()
                if (peek() != ':') fail("esperado ':' após chave '$key'")
                position++
                skipWhitespace()
                fields[key] = parseValue(depth + 1)
                skipWhitespace()
                when (peek()) {
                    ',' -> position++
                    '}' -> {
                        position++
                        return JsonValue.JsonObject(fields)
                    }
                    else -> fail("esperado ',' ou '}' em objeto")
                }
            }
        }

        private fun parseArray(depth: Int): JsonValue {
            position++ // '['
            val items = mutableListOf<JsonValue>()
            skipWhitespace()
            if (!atEnd() && text[position] == ']') {
                position++
                return JsonValue.JsonArray(items)
            }
            while (true) {
                skipWhitespace()
                if (items.size >= MAX_CONTAINER_ITEMS) fail("array maior que o limite")
                items += parseValue(depth + 1)
                skipWhitespace()
                when (peek()) {
                    ',' -> position++
                    ']' -> {
                        position++
                        return JsonValue.JsonArray(items)
                    }
                    else -> fail("esperado ',' ou ']' em array")
                }
            }
        }

        private fun parseString(): String {
            // position aponta para a aspa inicial.
            position++
            // Caminho rápido: string sem escape/controle vira substring
            // direto; qualquer caso especial cai no laço completo abaixo,
            // com os mesmos erros e posições.
            var scan = position
            while (scan < text.length) {
                val ch = text[scan]
                if (ch == '"') {
                    val value = text.substring(position, scan)
                    position = scan + 1
                    return value
                }
                if (ch == '\\' || ch < ' ') break
                scan++
                if (scan - position > MAX_STRING_CHARS) {
                    position = scan
                    fail("string maior que o limite")
                }
            }
            val out = StringBuilder()
            while (true) {
                if (atEnd()) fail("string não terminada")
                val ch = text[position]
                when {
                    ch == '"' -> {
                        position++
                        return out.toString()
                    }
                    ch == '\\' -> {
                        position++
                        out.append(parseEscape())
                    }
                    ch < ' ' -> fail("caractere de controle sem escape em string")
                    else -> {
                        out.append(ch)
                        position++
                    }
                }
                if (out.length > MAX_STRING_CHARS) fail("string maior que o limite")
            }
        }

        private fun parseEscape(): String {
            if (atEnd()) fail("escape incompleto em string")
            val esc = text[position]
            position++
            return when (esc) {
                '"' -> "\""
                '\\' -> "\\"
                '/' -> "/"
                'b' -> "\b"
                'f' -> "\u000C"
                'n' -> "\n"
                'r' -> "\r"
                't' -> "\t"
                'u' -> parseUnicodeEscape()
                else -> fail("escape inválido: '\\$esc'")
            }
        }

        private fun parseUnicodeEscape(): String {
            val first = parseHex4()
            // Par de substituição (surrogate pair) vira o caractere inteiro;
            // substituto solto é dado ruim, não caractere de reposição.
            if (first in 0xD800..0xDBFF) {
                if (position + 1 < text.length && text[position] == '\\' && text[position + 1] == 'u') {
                    position += 2
                    val second = parseHex4()
                    if (second !in 0xDC00..0xDFFF) fail("par de substituição Unicode inválido")
                    val codePoint = 0x10000 + ((first - 0xD800) shl 10) + (second - 0xDC00)
                    return codePointToString(codePoint)
                }
                fail("substituto Unicode alto sem o baixo")
            }
            if (first in 0xDC00..0xDFFF) fail("substituto Unicode baixo solto")
            return first.toChar().toString()
        }

        private fun codePointToString(codePoint: Int): String {
            val high = 0xD800 + ((codePoint - 0x10000) shr 10)
            val low = 0xDC00 + ((codePoint - 0x10000) and 0x3FF)
            return buildString {
                append(high.toChar())
                append(low.toChar())
            }
        }

        private fun parseHex4(): Int {
            if (position + 4 > text.length) fail("escape \\u incompleto")
            var value = 0
            repeat(4) {
                val digit = text[position].digitToIntOrNull(16)
                    ?: fail("dígito hexadecimal inválido em escape \\u")
                value = value * 16 + digit
                position++
            }
            return value
        }

        private fun parseNumber(): JsonValue {
            val start = position
            if (peek() == '-') position++
            if (atEnd()) fail("número incompleto")
            when {
                text[position] == '0' -> position++
                text[position] in '1'..'9' -> {
                    while (!atEnd() && text[position].isDigit()) position++
                }
                else -> fail("número inválido")
            }
            if (!atEnd() && text[position] == '.') {
                position++
                if (atEnd() || !text[position].isDigit()) fail("fração de número sem dígito")
                while (!atEnd() && text[position].isDigit()) position++
            }
            if (!atEnd() && (text[position] == 'e' || text[position] == 'E')) {
                position++
                if (!atEnd() && (text[position] == '+' || text[position] == '-')) position++
                if (atEnd() || !text[position].isDigit()) fail("expoente de número sem dígito")
                while (!atEnd() && text[position].isDigit()) position++
            }
            return JsonValue.JsonNumber(text.substring(start, position))
        }
    }
}
