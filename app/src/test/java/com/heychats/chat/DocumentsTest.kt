package com.heychats.chat

import com.heychats.data.ChatDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentsTest {

    @Test
    fun chunkCoversWholeDocumentAndKeepsOverlap() {
        val text = (1..200).joinToString(" ") { "word$it" }
        val chunks = Documents.chunk(text, size = 200, overlap = 40)
        assertTrue("expected several chunks", chunks.size > 1)
        chunks.forEach { assertTrue(it.length <= 200) }
        assertTrue(chunks.first().startsWith("word1 "))
        assertTrue(chunks.last().endsWith("word200"))
        // Consecutive chunks share their boundary words because of the overlap.
        val boundary = chunks[0].takeLast(20)
        assertTrue(chunks[1].contains(boundary.take(10)))
    }

    @Test
    fun retrieveReturnsTheRelevantDocument() {
        val coffee = ChatDocument(
            name = "coffee.txt",
            text = "Espresso uses high pressure. A espresso shot takes about 25 seconds to pull.",
        )
        val taxes = ChatDocument(
            name = "taxes.txt",
            text = "Income tax deadlines and deductions for salaried employees.",
        )
        val context = Documents.retrieve(listOf(coffee, taxes), "How long does an espresso shot take?")
        assertTrue(context.contains("coffee.txt"))
        assertTrue(context.contains("25 seconds"))
        assertTrue(!context.contains("taxes.txt"))
    }

    @Test
    fun retrieveReturnsEmptyWhenNothingMatches() {
        val doc = ChatDocument(name = "coffee.txt", text = "Espresso and milk.")
        assertEquals("", Documents.retrieve(listOf(doc), "quantum chromodynamics"))
        assertEquals("", Documents.retrieve(emptyList(), "anything"))
    }

    @Test
    fun termsDropStopwordsAndShortWords() {
        val terms = Documents.terms("What is the best way to brew coffee?")
        assertTrue(terms.contains("best"))
        assertTrue(terms.contains("brew"))
        assertTrue(terms.contains("coffee"))
        assertTrue(!terms.contains("the"))
        assertTrue(!terms.contains("is"))
    }
}
