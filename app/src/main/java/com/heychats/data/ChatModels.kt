package com.heychats.data

/**
 * Curated chat models that are known to run on a phone, with the exact file to fetch.
 *
 * Every repository and file below was checked through the Hugging Face API: sizes are the real
 * file sizes. [needsToken] means the repository is gated and the user must (a) paste a Hugging Face
 * token in Settings and (b) accept the licence on the model page first.
 */
data class ChatModelSpec(
    val id: String,
    val name: String,
    val repoId: String,
    val filePath: String,
    val approxBytes: Long,
    val blurb: String,
    val badge: String,
    val vision: Boolean = false,
    val needsToken: Boolean = false,
    val minRamGb: Int = 4,
)

object ChatModels {

    val all: List<ChatModelSpec> = listOf(
        ChatModelSpec(
            id = "qwen3-0.6b-tiny",
            name = "Qwen3 0.6B · tiny",
            repoId = "litert-community/Qwen3-0.6B",
            filePath = "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
            approxBytes = 340_000_000L,
            blurb = "Smallest download that still chats. Fast on any phone, short answers.",
            badge = "340 MB",
            minRamGb = 3,
        ),
        ChatModelSpec(
            id = "qwen3-0.6b",
            name = "Qwen3 0.6B",
            repoId = "litert-community/Qwen3-0.6B",
            filePath = "Qwen3-0.6B.litertlm",
            approxBytes = 610_000_000L,
            blurb = "Best size/quality ratio for everyday questions and summaries.",
            badge = "610 MB",
            minRamGb = 4,
        ),
        ChatModelSpec(
            id = "gemma3-1b",
            name = "Gemma 3 1B",
            repoId = "litert-community/Gemma3-1B-IT",
            filePath = "Gemma3-1B-IT_multi-prefill-seq_q4_ekv2048.task",
            approxBytes = 550_000_000L,
            blurb = "Google's 1B instruct model. Strong writing for its size.",
            badge = "550 MB",
            needsToken = true,
            minRamGb = 4,
        ),
        ChatModelSpec(
            id = "gemma3-1b-long",
            name = "Gemma 3 1B · long context",
            repoId = "litert-community/Gemma3-1B-IT",
            filePath = "Gemma3-1B-IT_multi-prefill-seq_q4_block32_ekv4096.task",
            approxBytes = 720_000_000L,
            blurb = "Same model with a 4k KV cache for long documents.",
            badge = "720 MB",
            needsToken = true,
            minRamGb = 5,
        ),
        ChatModelSpec(
            id = "qwen25-1.5b",
            name = "Qwen 2.5 1.5B",
            repoId = "litert-community/Qwen2.5-1.5B-Instruct",
            filePath = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            approxBytes = 1_600_000_000L,
            blurb = "Noticeably better reasoning and coding. Needs a 6 GB phone.",
            badge = "1.6 GB",
            minRamGb = 6,
        ),
        ChatModelSpec(
            id = "gemma4-e2b-gpu",
            name = "Gemma 4 E2B · GPU",
            repoId = "litert-community/gemma-4-E2B-it-litert-lm",
            filePath = "gemma-4-E2B-it-gpu.litertlm",
            approxBytes = 2_340_000_000L,
            blurb = "Vision + text on the GPU backend. Fastest way to run Gemma 4.",
            badge = "2.3 GB",
            vision = true,
            minRamGb = 8,
        ),
        ChatModelSpec(
            id = "gemma4-e2b",
            name = "Gemma 4 E2B",
            repoId = "litert-community/gemma-4-E2B-it-litert-lm",
            filePath = "gemma-4-E2B-it.litertlm",
            approxBytes = 2_590_000_000L,
            blurb = "Newest multimodal Gemma. Reads images, best answers overall.",
            badge = "2.6 GB",
            vision = true,
            minRamGb = 8,
        ),
        ChatModelSpec(
            id = "gemma3n-e2b",
            name = "Gemma 3n E2B",
            repoId = "google/gemma-3n-E2B-it-litert-lm",
            filePath = "gemma-3n-E2B-it-int4.litertlm",
            approxBytes = 3_660_000_000L,
            blurb = "Multimodal Gemma 3n. Requires joining the model page on Hugging Face first.",
            badge = "3.7 GB",
            vision = true,
            needsToken = true,
            minRamGb = 8,
        ),
    )

    fun byId(id: String?): ChatModelSpec? = all.firstOrNull { it.id == id }

    fun byRepo(repoId: String): ChatModelSpec? = all.firstOrNull { it.repoId == repoId }
}
