package com.heychats.pdf

import java.util.zip.Deflater
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfFlateTest {
    @Test
    fun extractsFromFlateStream() {
        val content = "BT (Compressed hello) Tj ET"
        val deflater = Deflater()
        deflater.setInput(content.toByteArray(Charsets.ISO_8859_1))
        deflater.finish()
        val buf = ByteArray(256)
        val n = deflater.deflate(buf)
        val compressed = buf.copyOf(n)
        val hex = compressed.joinToString("") { "%02x".format(it) }
        // Build a minimal PDF with a FlateDecode stream using hex? Use raw binary via string is tricky;
        // instead exercise the extractor by feeding a stream dict + binary bytes directly.
        val pdfBytes = ("%PDF-1.4\n1 0 obj\n<< /Filter /FlateDecode >>\nstream\n").toByteArray(Charsets.ISO_8859_1) + compressed + "\nendstream\nendobj\n%%EOF".toByteArray(Charsets.ISO_8859_1)
        val text = PdfTextExtractor.extract(pdfBytes)
        assertTrue("extracted: $text", text.contains("Compressed hello"))
    }
}