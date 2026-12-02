package com.heychats.chat

import com.heychats.data.ChatDocument

/**
 * Keyword retrieval over documents the user attached to a chat.
 *
 * There is no embedding model on a phone-sized budget, so this uses a small BM25-ish term
 * overlap score: rare-enough query words count more, and the best few chunks are handed to the
 * model as context. It is deliberately dependency-free and unit-testable.
 */
object Documents {

    private val STOPWORDS = setOf(
        "the", "a", "an", "and", "or", "of", "to", "in", "on", "at", "by", "for", "with",
        "is", "are", "was", "were", "be", "been", "being", "it", "its", "this", "that",
        "these", "those", "as", "from", "into", "than", "then", "so", "such", "but", "not",
        "what", "how", "why", "when", "where", "which", "who", "whom", "whose", "i", "you",
        "he", "she", "we", "they", "me", "my", "your", "our", "their", "do", "does", "did",
        "can", "could", "should", "would", "will", "about", "also", "there", "here",
    )

    /** Splits a document into overlapping windows so an answer can quote a whole paragraph. */
    fun chunk(text: String, size: Int = 900, overlap: Int = 120): List<String> {
        val clean = text.replace("\r\n", "\n").trim()
        if (clean.isEmpty()) return emptyList()
        if (clean.length <= size) return listOf(clean)
        val step = (size - overlap).coerceAtLeast(size / 2)
        val out = ArrayList<String>()
        var start = 0
        while (start < clean.length) {
            val end = (start + size).coerceAtMost(clean.length)
            out += clean.substring(start, end)
            if (end == clean.length) break
            start += step
        }
        return out
    }

    /** Lowercased content words, used for scoring. */
    fun terms(text: String): List<String> =
        text.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length > 2 && it !in STOPWORDS }

    /**
     * Returns the most relevant excerpts, or "" when nothing matches. Each block is prefixed with
     * the document name so the model can cite it.
     */
    fun retrieve(
        documents: List<ChatDocument>,
        query: String,
        maxChars: Int = 2000,
        maxChunks: Int = 3,
    ): String {
        if (documents.isEmpty()) return ""
        val queryTerms = terms(query).distinct()
        if (queryTerms.isEmpty()) return ""

        val hits = ArrayList<Hit>()
        for (doc in documents) {
            for (piece in chunk(doc.text)) {
                val lower = piece.lowercase()
                var score = 0
                for (term in queryTerms) {
                    val occurrences = Regex(Regex.escape(term)).findAll(lower).count()
                    if (occurrences > 0) score += 1 + minOf(occurrences - 1, 3)
                }
                if (score > 0) hits += Hit(score, doc.name, piece)
            }
        }
        if (hits.isEmpty()) return ""
        val selected = hits.sortedByDescending { it.score }.take(maxChunks)
        val sb = StringBuilder()
        for (hit in selected) {
            val block = "\n[" + hit.name + "]\n" + hit.text.trim() + "\n"
            if (sb.length + block.length > maxChars && sb.isNotEmpty()) break
            sb.append(block)
        }
        return sb.toString().trim()
    }

    private data class Hit(val score: Int, val name: String, val text: String)
}
