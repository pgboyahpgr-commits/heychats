package com.heychats.pdf

import java.io.ByteArrayInputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/**
 * Best-effort text extraction from a PDF byte stream, with no external dependencies.
 *
 * Handles FlateDecode-compressed and raw content streams, the common Tj/TJ/'/" text-showing
 * operators, parenthesised and hex strings, and basic PDF string escapes. Image-only or
 * heavily encoded PDFs yield little or no text, which the caller surfaces as a note.
 */
object PdfTextExtractor {

    fun extract(bytes: ByteArray, limit: Int = 8000): String {
        val raw = String(bytes, Charsets.ISO_8859_1)
        val sb = StringBuilder()

        // Collect every stream body in the document (compressed or not).
        val streams = mutableListOf<ByteArray>()
        val objRegex = Regex("(\\d+)\\s+(\\d+)\\s+obj(.*?)endobj", RegexOption.DOT_MATCHES_ALL)
        for (m in objRegex.findAll(raw)) {
            val body = m.groupValues[3]
            val streamMatch = Regex("stream\\r?\\n(.*?)endstream", RegexOption.DOT_MATCHES_ALL).find(body) ?: continue
            val dict = body.substring(0, streamMatch.range.first)
            val data = streamMatch.groupValues[1].toByteArray(Charsets.ISO_8859_1)
            val decoded = if (dict.contains("FlateDecode")) {
                runCatching { inflate(data) }.getOrNull() ?: data
            } else {
                data
            }
            streams += decoded
        }
        // Fallback: some PDFs have streams without a wrapping obj/endobj.
        if (streams.isEmpty()) {
            Regex("stream\\r?\\n(.*?)endstream", RegexOption.DOT_MATCHES_ALL).findAll(raw).forEach { m ->
                streams += m.groupValues[1].toByteArray(Charsets.ISO_8859_1)
            }
        }

        for (stream in streams) {
            val text = String(stream, Charsets.ISO_8859_1)
            if (!text.contains("BT") && !text.contains("Tj") && !text.contains("TJ")) continue
            extractText(text, sb)
            if (sb.length >= limit) break
        }

        // If nothing was found in content streams, try scanning the whole document for text
        // operators (some generators inline them).
        if (sb.isBlank()) {
            extractText(raw, sb)
        }

        val cleaned = sb.toString()
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (cleaned.length > limit) cleaned.take(limit) + "…" else cleaned
    }

    private fun inflate(data: ByteArray): ByteArray {
        // Trim a single trailing newline that PDFs put before endstream.
        val input = if (data.isNotEmpty() && data.last() == '\n'.code.toByte()) data.copyOf(data.size - 1) else data
        val inflater = Inflater()
        val out = InflaterInputStream(ByteArrayInputStream(input), inflater)
        return out.readBytes()
    }

    private fun extractText(content: String, out: StringBuilder) {
        // Match a string literal or array followed by a text-showing operator.
        val opRegex = Regex("(\\((?:\\\\.|[^()])*\\)|\\[[^]]*\\]|<[0-9A-Fa-f\\s]+>)\\s*(Tj|TJ|'|\"|T\\*)", RegexOption.DOT_MATCHES_ALL)
        for (m in opRegex.findAll(content)) {
            val operand = m.groupValues[1]
            val op = m.groupValues[2]
            when {
                operand.startsWith("(") -> out.append(decodeLiteral(operand))
                operand.startsWith("[") -> {
                    // TJ array: extract every string inside, ignore kerning numbers.
                    Regex("\\((?:\\\\.|[^()])*\\)|<[0-9A-Fa-f\\s]+>").findAll(operand).forEach { sm ->
                        if (sm.value.startsWith("(")) out.append(decodeLiteral(sm.value))
                        else out.append(decodeHex(sm.value))
                    }
                }
                operand.startsWith("<") -> out.append(decodeHex(operand))
            }
            if (op == "T*" || op == "'" || op == "\"") out.append('\n')
            else out.append(' ')
        }
        // Also handle bare Td/Tm line breaks loosely: insert newline before each BT.
        // (Already appended spaces; good enough.)
    }

    private fun decodeLiteral(s: String): String {
        // s includes surrounding parentheses.
        val inner = s.substring(1, s.length - 1)
        val sb = StringBuilder()
        var i = 0
        while (i < inner.length) {
            val c = inner[i]
            if (c == '\\' && i + 1 < inner.length) {
                val n = inner[i + 1]
                when (n) {
                    'n' -> { sb.append('\n'); i += 2; continue }
                    'r' -> { sb.append('\r'); i += 2; continue }
                    't' -> { sb.append('\t'); i += 2; continue }
                    'b' -> { sb.append('\b'); i += 2; continue }
                    'f' -> { sb.append('\u000C'); i += 2; continue }
                    '(' -> { sb.append('('); i += 2; continue }
                    ')' -> { sb.append(')'); i += 2; continue }
                    '\\' -> { sb.append('\\'); i += 2; continue }
                    in '0'..'7' -> {
                        // octal escape, up to 3 digits
                        var j = i + 1
                        var code = 0
                        var count = 0
                        while (j < inner.length && count < 3 && inner[j] in '0'..'7') {
                            code = code * 8 + (inner[j] - '0')
                            j++; count++
                        }
                        sb.append(code.toChar())
                        i = j
                        continue
                    }
                    else -> { sb.append(n); i += 2; continue }
                }
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    private fun decodeHex(s: String): String {
        val hex = s.trim().removePrefix("<").removeSuffix(">").replace(Regex("\\s+"), "")
        if (hex.isEmpty()) return ""
        // UTF-16BE if BOM present.
        val bytes = hex.chunked(2).mapNotNull { it.toIntOrNull(16)?.toByte() }.toByteArray()
        return if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        } else {
            String(bytes, Charsets.ISO_8859_1)
        }
    }
}