package com.heychats.llm

import com.heychats.data.ChatMessage
import com.heychats.data.InstalledModel
import com.heychats.data.ModelKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptSummaryTest {

    private fun turns(count: Int): List<ChatMessage> = (0 until count).flatMap { i ->
        listOf(
            ChatMessage(role = "user", text = "question number $i " + "x".repeat(200)),
            ChatMessage(role = "assistant", text = "answer number $i " + "y".repeat(200)),
        )
    }

    @Test
    fun fitsSmallContextAndReportsDroppedTurns() {
        val all = turns(20)
        val fitting = Prompt.fitDetailed(all, contextBudget = 2048)
        assertTrue(fitting.kept.isNotEmpty())
        assertTrue(fitting.kept.size < all.size)
        assertTrue(fitting.dropped.isNotEmpty())
        // The newest turn is always kept.
        assertEquals(all.last().text, fitting.kept.last().text)
        // Kept + dropped accounts for every message exactly once.
        assertEquals(all.size, fitting.kept.size + fitting.dropped.size)
    }

    @Test
    fun summaryMentionsDroppedTurnsAndStaysBounded() {
        val dropped = turns(20).take(12)
        val summary = Prompt.summaryOf(dropped, maxChars = 300)
        assertTrue(summary.contains("User: question number"))
        assertTrue(summary.contains("You: answer number"))
        assertTrue(summary.length <= 300)
    }

    @Test
    fun builtPromptContainsTheSummaryOfDroppedTurns() {
        val model = InstalledModel(
            id = "m", name = "m", repoId = "r", fileName = "m.task", path = "/tmp/m.task",
            kind = ModelKind.CHAT, sizeBytes = 1,
        )
        val prompt = Prompt.build(
            model = model,
            messages = turns(20),
            systemPrompt = "You are a test.",
            applyTemplate = false,
            contextBudget = 2048,
        )
        assertTrue(prompt.contains("You are a test."))
        assertTrue(prompt.contains("Earlier in this conversation"))
        assertTrue(prompt.contains("User: question number 0") || prompt.contains("User: question number"))
    }

    @Test
    fun summaryIsEmptyWithoutDroppedTurns() {
        assertEquals("", Prompt.summaryOf(emptyList()))
        val fitting = Prompt.fitDetailed(turns(1), contextBudget = 4096)
        assertTrue(fitting.dropped.isEmpty())
    }
}
