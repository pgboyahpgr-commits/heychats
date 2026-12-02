package com.heychats.pdf

import org.junit.Assert.assertTrue
import org.junit.Test

class PdfTextExtractorTest {
    @Test
    fun extractsTextFromMinimalPdf() {
        val pdf = """
            %PDF-1.4
            1 0 obj
            << /Type /Catalog /Pages 2 0 R >>
            endobj
            2 0 obj
            << /Type /Pages /Kids [3 0 R] /Count 1 >>
            endobj
            3 0 obj
            << /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R >>
            endobj
            4 0 obj
            << /Length 44 >>
            stream
            BT /F1 12 Tf 100 700 Td (Hello PDF World) Tj ET
            endstream
            endobj
            %%EOF
        """.trimIndent()
        val text = PdfTextExtractor.extract(pdf.toByteArray(Charsets.ISO_8859_1))
        assertTrue("extracted: $text", text.contains("Hello PDF World"))
    }

    @Test
    fun extractsTjArray() {
        val pdf = "%PDF-1.4\nstream\nBT [(Hel) 10 (lo)] TJ ET\nendstream\n%%EOF"
        val text = PdfTextExtractor.extract(pdf.toByteArray(Charsets.ISO_8859_1))
        assertTrue("extracted: $text", text.contains("Hello"))
    }
}