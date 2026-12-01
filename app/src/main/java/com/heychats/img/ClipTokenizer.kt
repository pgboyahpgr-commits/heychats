package com.heychats.img

/**
 * CLIP byte-level BPE tokenizer (SD 1.x text encoder).
 * Reads `vocab.json` and `merges.txt` from the ONNX diffusion repo.
 */
class ClipTokenizer(
    vocab: Map<String, Int>,
    private val merges: List<Pair<String, String>>,
) {

    private val encoder: Map<String, Int> = vocab
    private val bpeRanks: Map<Pair<String, String>, Int> =
        merges.withIndex().associate { it.value to it.index }
    private val byteEncoder: Map<Int, String> = buildByteEncoder()

    /** CLIP normally uses 49406/49407, but some exports number their vocab differently. */
    private val startId: Long =
        (vocab["<|startoftext|>"] ?: vocab["<|startoftext|>\n"] ?: START.toInt()).toLong()
    private val endId: Long =
        (vocab["<|endoftext|>"] ?: vocab["<|endoftext|>\n"] ?: EOS.toInt()).toLong()
    private val highestId: Int = vocab.values.maxOrNull() ?: EOS.toInt()

    private val pattern = Regex(
        "'s|'t|'re|'ve|'m|'ll|'d| ?\\p{L}+| ?\\p{N}+| ?[^\\s\\p{L}\\p{N}]+|\\s+(?!\\S)|\\s+"
    )

    fun encode(text: String, maxLen: Int = 77): LongArray {
        val ids = ArrayList<Long>(maxLen)
        ids.add(if (startId <= highestId) startId else 0L)
        var truncated = false
        for (match in pattern.findAll(text.lowercase())) {
            if (truncated) break
            val piece = buildString {
                for (b in match.value.toByteArray(Charsets.UTF_8)) {
                    append(byteEncoder[b.toInt() and 0xFF] ?: "")
                }
            }
            for (word in bpe(piece)) {
                val id = encoder[word] ?: continue
                ids.add(id.toLong())
                if (ids.size >= maxLen - 1) {
                    truncated = true
                    break
                }
            }
        }
        val padId = if (endId <= highestId) endId else 0L
        ids.add(padId)
        val out = LongArray(maxLen) { padId }
        for (i in ids.indices) {
            if (i < maxLen) out[i] = ids[i]
        }
        return out
    }

    private fun bpe(token: String): List<String> {
        if (token.isEmpty()) return emptyList()
        var word = token.map { it.toString() }.toMutableList()
        word[word.size - 1] = word.last() + "</w>"
        if (word.size == 1) return word
        while (word.size > 1) {
            var best: Pair<String, String>? = null
            var bestRank = Int.MAX_VALUE
            for (i in 0 until word.size - 1) {
                val pair = word[i] to word[i + 1]
                val rank = bpeRanks[pair] ?: continue
                if (rank < bestRank) {
                    bestRank = rank
                    best = pair
                }
            }
            val chosen = best ?: break
            val merged = ArrayList<String>(word.size)
            var i = 0
            while (i < word.size) {
                if (i < word.size - 1 && word[i] == chosen.first && word[i + 1] == chosen.second) {
                    merged.add(chosen.first + chosen.second)
                    i += 2
                } else {
                    merged.add(word[i])
                    i++
                }
            }
            word = merged
        }
        return word
    }

    private fun buildByteEncoder(): Map<Int, String> {
        val bytes = ArrayList<Int>()
        for (b in '!'.code..'~'.code) bytes.add(b)
        for (b in 161..172) bytes.add(b)
        for (b in 174..255) bytes.add(b)
        val chars = ArrayList(bytes)
        var extra = 0
        for (b in 0..255) {
            if (!bytes.contains(b)) {
                bytes.add(b)
                chars.add(256 + extra)
                extra++
            }
        }
        return bytes.indices.associate { bytes[it] to String(Character.toChars(chars[it])) }
    }

    companion object {
        const val START = 49406L
        const val EOS = 49407L

        fun fromFiles(vocabJson: String, mergesTxt: String): ClipTokenizer {
            val vocab = LinkedHashMap<String, Int>()
            val root = org.json.JSONObject(vocabJson)
            for (key in root.keys()) vocab[key] = root.optInt(key)
            val pairs = mergesTxt.lineSequence()
                .filter { it.isNotBlank() && !it.startsWith("#version") }
                .mapNotNull { line ->
                    val parts = line.trim().split(' ')
                    if (parts.size == 2) parts[0] to parts[1] else null
                }
                .toList()
            return ClipTokenizer(vocab, pairs)
        }
    }
}
