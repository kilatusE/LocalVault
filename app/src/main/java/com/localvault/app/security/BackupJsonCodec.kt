package com.localvault.app.security

import java.util.Locale

/**
 * 外部ライブラリ（org.json 等）に依存しない、RFC 8259 準拠の軽量 JSON シリアライザ＆パーサ。
 * バックアップ（.lvault）の生成・復元専用に使用する。
 */
internal object BackupJsonCodec {
    private const val MAX_DEPTH = 32

    fun encodeObject(map: Map<String, Any?>, indentSpaces: Int = 0): String {
        val sb = StringBuilder()
        writeObject(sb, map, indentSpaces, depth = 0)
        return sb.toString()
    }

    fun parseObject(json: String): Map<String, Any?> {
        val parser = Parser(json)
        parser.skipWhitespace()
        val root = parser.parseObject(depth = 0)
        parser.skipWhitespace()
        if (!parser.isEof()) {
            throw IllegalArgumentException("JSON 末尾に不正な文字が含まれています")
        }
        return root
    }

    fun Map<String, Any?>.optString(key: String, default: String = ""): String {
        val value = this[key] ?: return default
        return when (value) {
            is String -> value
            else -> value.toString()
        }
    }

    fun Map<String, Any?>.optInt(key: String, default: Int = -1): Int {
        val value = this[key] ?: return default
        return when (value) {
            is Number -> value.toInt()
            is String -> value.toIntOrNull() ?: default
            else -> default
        }
    }

    fun Map<String, Any?>.optLong(key: String, default: Long): Long {
        val value = this[key] ?: return default
        return when (value) {
            is Number -> value.toLong()
            is String -> value.toLongOrNull() ?: default
            else -> default
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun Map<String, Any?>.requireObjectList(key: String): List<Map<String, Any?>> {
        val raw = this[key] as? List<*>
            ?: throw IllegalArgumentException("JSON 配列 '$key' が存在しないか不正な形式です")
        return raw.map { element ->
            (element as? Map<String, Any?>)
                ?: throw IllegalArgumentException("JSON 配列 '$key' の要素がオブジェクトではありません")
        }
    }

    private fun writeValue(sb: StringBuilder, value: Any?, indentSpaces: Int, depth: Int) {
        when (value) {
            null -> sb.append("null")
            is Boolean -> sb.append(if (value) "true" else "false")
            is Int, is Long, is Short, is Byte -> sb.append(value.toString())
            is Double -> {
                require(value.isFinite()) { "非有限の浮動小数点数は JSON にエンコードできません" }
                sb.append(value.toString())
            }
            is Float -> {
                require(value.isFinite()) { "非有限の浮動小数点数は JSON にエンコードできません" }
                sb.append(value.toString())
            }
            is String -> writeString(sb, value)
            is Map<*, *> -> {
                val typed = LinkedHashMap<String, Any?>(value.size)
                for ((k, v) in value) {
                    require(k is String) { "JSON オブジェクトのキーは文字列である必要があります" }
                    typed[k] = v
                }
                writeObject(sb, typed, indentSpaces, depth)
            }
            is Iterable<*> -> writeArray(sb, value.toList(), indentSpaces, depth)
            else -> writeString(sb, value.toString())
        }
    }

    private fun writeObject(
        sb: StringBuilder,
        map: Map<String, Any?>,
        indentSpaces: Int,
        depth: Int
    ) {
        if (map.isEmpty()) {
            sb.append("{}")
            return
        }
        sb.append('{')
        var first = true
        for ((key, value) in map) {
            if (!first) sb.append(',')
            first = false
            if (indentSpaces > 0) {
                sb.append('\n')
                appendIndent(sb, indentSpaces * (depth + 1))
            }
            writeString(sb, key)
            sb.append(if (indentSpaces > 0) ": " else ":")
            writeValue(sb, value, indentSpaces, depth + 1)
        }
        if (indentSpaces > 0) {
            sb.append('\n')
            appendIndent(sb, indentSpaces * depth)
        }
        sb.append('}')
    }

    private fun writeArray(
        sb: StringBuilder,
        list: List<Any?>,
        indentSpaces: Int,
        depth: Int
    ) {
        if (list.isEmpty()) {
            sb.append("[]")
            return
        }
        sb.append('[')
        list.forEachIndexed { idx, item ->
            if (idx > 0) sb.append(',')
            if (indentSpaces > 0) {
                sb.append('\n')
                appendIndent(sb, indentSpaces * (depth + 1))
            }
            writeValue(sb, item, indentSpaces, depth + 1)
        }
        if (indentSpaces > 0) {
            sb.append('\n')
            appendIndent(sb, indentSpaces * depth)
        }
        sb.append(']')
    }

    private fun appendIndent(sb: StringBuilder, spaces: Int) {
        repeat(spaces) { sb.append(' ') }
    }

    private fun writeString(sb: StringBuilder, text: String) {
        sb.append('"')
        for (ch in text) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code in 0x00..0x1F) {
                        sb.append(String.format(Locale.ROOT, "\\u%04x", ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    private class Parser(private val src: String) {
        private var pos = 0

        fun isEof(): Boolean = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length) {
                when (src[pos]) {
                    ' ', '\t', '\n', '\r' -> pos++
                    else -> return
                }
            }
        }

        fun parseObject(depth: Int): Map<String, Any?> {
            require(depth <= MAX_DEPTH) { "JSON のネストが深すぎます" }
            expect('{')
            skipWhitespace()
            val result = LinkedHashMap<String, Any?>()
            if (peek() == '}') {
                pos++
                return result
            }
            while (true) {
                skipWhitespace()
                if (peek() != '"') {
                    throw IllegalArgumentException("JSON キーは文字列である必要があります (pos=$pos)")
                }
                val key = parseString()
                skipWhitespace()
                expect(':')
                skipWhitespace()
                val value = parseValue(depth + 1)
                result[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return result
                    }
                    else -> throw IllegalArgumentException("JSON オブジェクトの区切りが不正です (pos=$pos)")
                }
            }
        }

        private fun parseArray(depth: Int): List<Any?> {
            require(depth <= MAX_DEPTH) { "JSON のネストが深すぎます" }
            expect('[')
            skipWhitespace()
            val result = ArrayList<Any?>()
            if (peek() == ']') {
                pos++
                return result
            }
            while (true) {
                skipWhitespace()
                result.add(parseValue(depth + 1))
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return result
                    }
                    else -> throw IllegalArgumentException("JSON 配列の区切りが不正です (pos=$pos)")
                }
            }
        }

        private fun parseValue(depth: Int): Any? {
            require(depth <= MAX_DEPTH) { "JSON のネストが深すぎます" }
            if (isEof()) throw IllegalArgumentException("予期しない JSON の終端です")
            return when (val ch = src[pos]) {
                '{' -> parseObject(depth)
                '[' -> parseArray(depth)
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("不正な JSON 値 '$ch' (pos=$pos)")
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (isEof()) throw IllegalArgumentException("未終端のエスケープシーケンスです")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) {
                                    throw IllegalArgumentException("不正な Unicode エスケープです")
                                }
                                val hex = src.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16)
                                    ?: throw IllegalArgumentException("不正な Unicode エスケープ '\\u$hex'")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("不正なエスケープ文字 '\\$esc'")
                        }
                    }
                    else -> {
                        if (ch.code in 0x00..0x1F) {
                            throw IllegalArgumentException("文字列内にエスケープされていない制御文字が含まれています")
                        }
                        sb.append(ch)
                    }
                }
            }
            throw IllegalArgumentException("JSON 文字列が閉じられていません")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (src[pos] == '-') pos++
            if (isEof() || src[pos] !in '0'..'9') {
                throw IllegalArgumentException("不正な JSON 数値 (pos=$start)")
            }
            if (src[pos] == '0') {
                pos++
            } else {
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            var isFloating = false
            if (pos < src.length && src[pos] == '.') {
                isFloating = true
                pos++
                if (isEof() || src[pos] !in '0'..'9') {
                    throw IllegalArgumentException("不正な JSON 小数部 (pos=$start)")
                }
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloating = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                if (isEof() || src[pos] !in '0'..'9') {
                    throw IllegalArgumentException("不正な JSON 指数部 (pos=$start)")
                }
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            val token = src.substring(start, pos)
            return if (isFloating) {
                token.toDoubleOrNull()?.takeIf { it.isFinite() }
                    ?: throw IllegalArgumentException("範囲外の JSON 数値: $token")
            } else {
                token.toLongOrNull()
                    ?: token.toDoubleOrNull()?.takeIf { it.isFinite() }
                    ?: throw IllegalArgumentException("範囲外の JSON 数値: $token")
            }
        }

        private fun parseLiteral(expected: String, value: Any?): Any? {
            if (!src.startsWith(expected, pos)) {
                throw IllegalArgumentException("不正な JSON リテラル (pos=$pos)")
            }
            pos += expected.length
            return value
        }

        private fun expect(expected: Char) {
            if (isEof() || src[pos] != expected) {
                throw IllegalArgumentException("期待される文字 '$expected' が見つかりません (pos=$pos)")
            }
            pos++
        }

        private fun peek(): Char? = if (pos < src.length) src[pos] else null
    }
}
