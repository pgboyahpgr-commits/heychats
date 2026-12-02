package com.heychats.office

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OfficeTextExtractorTest {

    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun readsDocxParagraphsInOrder() {
        val xml = """
            <w:document><w:body>
              <w:p><w:r><w:t>Quarterly report</w:t></w:r></w:p>
              <w:p><w:r><w:t>Revenue rose &amp; costs fell.</w:t></w:r></w:p>
            </w:body></w:document>
        """.trimIndent()
        val text = OfficeTextExtractor.extract(zip("word/document.xml" to xml))
        assertEquals("Quarterly report\nRevenue rose & costs fell.", text)
    }

    @Test
    fun readsPptxSlidesInNumberOrder() {
        val slide2 = "<p:sld><a:p><a:r><a:t>Second slide</a:t></a:r></a:p></p:sld>"
        val slide1 = "<p:sld><a:p><a:r><a:t>First slide</a:t></a:r></a:p></p:sld>"
        val text = OfficeTextExtractor.extract(
            zip(
                "ppt/slides/slide2.xml" to slide2,
                "ppt/slides/slide1.xml" to slide1,
            )
        )
        assertTrue(text!!.indexOf("First slide") < text.indexOf("Second slide"))
    }

    @Test
    fun resolvesXlsxSharedStrings() {
        val shared = "<sst><si><t>Item</t></si><si><t>Total</t></si></sst>"
        val sheet = """
            <worksheet><sheetData>
              <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row>
              <row r="2"><c r="A2"><v>42</v></c><c r="B2"><v>7</v></c></row>
            </sheetData></worksheet>
        """.trimIndent()
        val text = OfficeTextExtractor.extract(
            zip("xl/sharedStrings.xml" to shared, "xl/worksheets/sheet1.xml" to sheet)
        )
        assertTrue(text!!.contains("Item\tTotal"))
        assertTrue(text.contains("42\t7"))
    }

    @Test
    fun ignoresFilesThatAreNotOfficeArchives() {
        assertNull(OfficeTextExtractor.extract("plain text".toByteArray()))
        assertNull(OfficeTextExtractor.extract(byteArrayOf(0x25, 0x50, 0x44, 0x46))) // "%PDF"
        assertNull(OfficeTextExtractor.extract(zip("readme.txt" to "hello")))
    }
}
