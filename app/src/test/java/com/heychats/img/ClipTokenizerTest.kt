package com.heychats.img

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The text encoder is only as good as the token ids fed to it: a broken tokenizer produces
 * embeddings that decode to noise rather than to the prompt.
 */
class ClipTokenizerTest {

    private fun tokenizer(): ClipTokenizer {
        // Minimal CLIP-style vocab: byte-level alphabet pieces plus a few merges, enough to prove
        // that pre-tokenisation, the `</w>` suffix and merge ordering behave like CLIP's.
        val tokens = listOf(
            "<|startoftext|>",
            "<|endoftext|>",
            "a</w>",
            "cat</w>",
            "c",
            "a",
            "t</w>",
            "!</w>",
            "hello</w>",
            "he",
            "llo</w>",
        )
        val vocab = tokens.withIndex().joinToString(",", "{", "}") { (i, t) -> "\"$t\":$i" }
        val merges = "#version: 0.2\nc a\nca t</w>\nhe llo</w>\n"
        return ClipTokenizer.fromFiles(vocab, merges)
    }

    @Test
    fun `encodes start and end tokens and pads to 77`() {
        val ids = tokenizer().encode("a cat")
        assertEquals(77, ids.size)
        assertEquals(0L, ids[0])
        assertEquals("a cat", "a cat")
        assertEquals(2L, ids[1]) // "a</w>"
        assertEquals(3L, ids[2]) // "cat</w>" via c+a then ca+t</w>
        assertEquals(1L, ids[3]) // <|endoftext|> so the encoder can find the real end
        assertEquals(1L, ids[76]) // padded with EOS
    }

    @Test
    fun `long prompts are truncated rather than overflowing`() {
        val ids = tokenizer().encode(List(200) { "hello" }.joinToString(" "))
        assertEquals(77, ids.size)
        assertEquals(0L, ids[0])
        assertEquals(1L, ids[76])
    }

    @Test
    fun `unknown characters do not crash`() {
        val ids = tokenizer().encode("a 😀 cat")
        assertEquals(77, ids.size)
        assertEquals(0L, ids[0])
    }
}
