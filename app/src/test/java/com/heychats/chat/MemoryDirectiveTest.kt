package com.heychats.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryDirectiveTest {

    @Test
    fun pullsRememberLinesOutOfTheAnswer() {
        val raw = "Sure, I will keep that in mind.\nREMEMBER: The user is learning Kotlin.\nREMEMBER: The user prefers short answers."
        val (answer, facts) = ChatAgent.splitMemories(raw)
        assertEquals("Sure, I will keep that in mind.", answer)
        assertEquals(listOf("The user is learning Kotlin.", "The user prefers short answers."), facts)
    }

    @Test
    fun leavesNormalAnswersUntouched() {
        val raw = "Kotlin coroutines are lightweight threads."
        val (answer, facts) = ChatAgent.splitMemories(raw)
        assertEquals(raw, answer)
        assertEquals(emptyList<String>(), facts)
    }

    @Test
    fun handlesColonVariantAndQuotes() {
        val (answer, facts) = ChatAgent.splitMemories("Noted.\nREMEMBER：“Lives in Kochi”")
        assertEquals("Noted.", answer)
        assertEquals(listOf("Lives in Kochi"), facts)
    }
}
