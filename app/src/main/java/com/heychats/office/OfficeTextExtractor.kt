package com.heychats.office

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * Reads the text out of modern Office files (`.docx`, `.pptx`, `.xlsx`).
 *
 * These formats are ZIP archives of XML, so no library is needed: the relevant parts are inflated,
 * paragraph/row/cell boundaries become newlines and tabs, and the tags are stripped. Legacy binary
 * `.doc`/`.ppt`/`.xls` files are not supported and return null.
 *
 * Everything runs on-device and only the extracted text is kept.
 */
object OfficeTextExtractor {

    private const val MAX_ENTRY_BYTES = 8 * 1024 * 1024
    private val TEXT_PARTS = listOf(
        "word/document.xml",
        "word/footnotes.xml",
        "word/endnotes.xml",
    )
    private val SLIDE_PREFIX = "ppt/slides/slide"
    private const val SHARED_STRINGS = "xl/sharedStrings.xml"
    private const val SHEET_PREFIX = "xl/worksheets/sheet"

    /**
     * Returns readable text, or null when [bytes] is not a supported Office document.
     */
    fun extract(bytes: ByteArray, maxChars: Int = 60_000): String? {
        if (bytes.size < 4 || bytes[0] != 0x50.toByte() || bytes[1] != 0x4B.toByte()) return null
        val parts = LinkedHashMap<String, String>()
        runCatching {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    if (!wanted(name)) continue
                    val xml = readEntry(zip)
                    if (xml != null) parts[name] = xml
                }
            }
        }.getOrNull() ?: return null
        if (parts.isEmpty()) return null

        val kind = when {
            parts.keys.any { it.startsWith("word/") } -> Kind.DOCX
            parts.keys.any { it.startsWith("ppt/") } -> Kind.PPTX
            parts.keys.any { it.startsWith("xl/") } -> Kind.XLSX
            else -> return null
        }

        val ordered = when (kind) {
            Kind.DOCX -> TEXT_PARTS.mapNotNull { parts[it] }
            Kind.PPTX -> parts.filterKeys { it.startsWith(SLIDE_PREFIX) }
                .toSortedMap(compareBy { slideNumber(it) })
                .values.toList()
            Kind.XLSX -> {
                val shared = parts[SHARED_STRINGS]?.let { sharedStrings(it) }.orEmpty()
                parts.filterKeys { it.startsWith(SHEET_PREFIX) }
                    .toSortedMap(compareBy { sheetNumber(it) })
                    .values.map { sheetText(it, shared) }
            }
        }

        val pieces = ordered.map { xml ->
            when (kind) {
                Kind.DOCX -> stripXml(xml, newlineTags = listOf("</w:p>", "</w:tr>", "<w:br/>", "<w:tab/>"), maxChars)
                Kind.PPTX -> stripXml(xml, newlineTags = listOf("</a:p>", "<a:br/>"), maxChars)
                Kind.XLSX -> xml
            }
                .replace(Regex("[ \\t]*\\n[ \\t]*"), "\n")
                .replace(Regex("\\n{2,}"), "\n")
                .trim()
        }.filter { it.isNotBlank() }
        return pieces.joinToString("\n\n")
            .take(maxChars)
            .takeIf { it.length >= 4 }
    }

    private enum class Kind { DOCX, PPTX, XLSX }

    private fun wanted(name: String): Boolean =
        name in TEXT_PARTS ||
            (name.startsWith(SLIDE_PREFIX) && name.endsWith(".xml")) ||
            name == SHARED_STRINGS ||
            (name.startsWith(SHEET_PREFIX) && name.endsWith(".xml"))

    /** Reads one ZIP entry with a hard cap so a hostile file cannot exhaust memory. */
    private fun readEntry(zip: ZipInputStream): String? {
        val buffer = ByteArray(16 * 1024)
        val out = java.io.ByteArrayOutputStream()
        while (true) {
            val read = zip.read(buffer)
            if (read <= 0) break
            if (out.size() + read > MAX_ENTRY_BYTES) return null
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun slideNumber(name: String): Int =
        name.removePrefix(SLIDE_PREFIX).removeSuffix(".xml").toIntOrNull() ?: Int.MAX_VALUE

    private fun sheetNumber(name: String): Int =
        name.removePrefix(SHEET_PREFIX).removeSuffix(".xml").toIntOrNull() ?: Int.MAX_VALUE

    /** `xl/sharedStrings.xml` holds the strings cells refer to by index. */
    private fun sharedStrings(xml: String): List<String> =
        Regex("<si>(.*?)</si>", RegexOption.DOT_MATCHES_ALL).findAll(xml).map { match ->
            stripXml(match.groupValues[1], emptyList(), 10_000)
        }.toList()

    /**
     * Cell references point at shared strings; numbers live in `<v>`. Each cell becomes a tab
     * separated field and each row a new line.
     */
    private fun sheetText(xml: String, shared: List<String>): String {
        val sb = StringBuilder()
        Regex("<row[^>]*>(.*?)</row>", RegexOption.DOT_MATCHES_ALL).findAll(xml).forEach { row ->
            val cells = Regex("<c([^>]*)>(.*?)</c>", RegexOption.DOT_MATCHES_ALL).findAll(row.groupValues[1]).map { cell ->
                val attrs = cell.groupValues[1]
                val body = cell.groupValues[2]
                val value = Regex("<v>(.*?)</v>", RegexOption.DOT_MATCHES_ALL).find(body)?.groupValues?.get(1)
                val inline = Regex("<is>.*?<t[^>]*>(.*?)</t>.*?</is>", RegexOption.DOT_MATCHES_ALL)
                    .find(body)?.groupValues?.get(1)
                when {
                    inline != null -> decode(inline)
                    value == null -> ""
                    attrs.contains("t=\"s\"") -> value.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
                    else -> decode(value)
                }
            }
            if (cells.any { it.isNotBlank() }) sb.append(cells.joinToString("\t")).append("\n")
        }
        return sb.toString()
    }

    private fun stripXml(xml: String, newlineTags: List<String>, maxChars: Int): String {
        var text = xml
        for (tag in newlineTags) text = text.replace(tag, "\n")
        text = text.replace(Regex("<[^>]+>"), "")
        return decode(text).replace("\r", "").trim().take(maxChars)
    }

    private fun decode(text: String): String = text
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&amp;", "&")
}
