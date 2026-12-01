package com.heychats.llm

import com.heychats.data.ChatMessage
import com.heychats.data.InstalledModel

/**
 * Builds prompts for the different instruct-model families that ship in LiteRT format.
 */
object Prompt {

    enum class Family { GEMMA, LLAMA, CHATML, PHI }

    fun familyOf(fileName: String): Family {
        val n = fileName.lowercase()
        return when {
            n.contains("llama") || n.contains("tinylm") || n.contains("phi-3") -> Family.LLAMA
            n.contains("qwen") || n.contains("chatml") -> Family.CHATML
            n.contains("phi") -> Family.PHI
            else -> Family.GEMMA
        }
    }

    fun isVisionCapable(fileName: String): Boolean {
        val n = fileName.lowercase()
        return n.contains("3n") || n.contains("gemma-4") || n.contains("e2b") ||
            n.contains("e4b") || n.contains("vision") || n.contains("multimodal") ||
            n.contains("paligemma")
    }

    /** LiteRT bundles usually embed their own chat template, so we do not wrap those. */
    fun templatesInternally(fileName: String): Boolean = fileName.lowercase().endsWith(".litertlm")

    fun build(
        model: InstalledModel,
        messages: List<ChatMessage>,
        systemPrompt: String,
        applyTemplate: Boolean,
        contextBudget: Int = 0,
    ): String {
        val history = fit(messages.filter { it.role != "system" && it.text.isNotBlank() }, contextBudget)
        if (!applyTemplate) {
            val sb = StringBuilder()
            if (systemPrompt.isNotBlank()) sb.append(systemPrompt).append("\n\n")
            history.forEach { m ->
                sb.append(if (m.role == "user") "User: " else "Assistant: ")
                sb.append(m.text.trim()).append("\n")
            }
            sb.append("Assistant:")
            return sb.toString()
        }
        return when (familyOf(model.fileName)) {
            Family.GEMMA -> gemma(history, systemPrompt)
            Family.LLAMA -> llama(history, systemPrompt)
            Family.CHATML -> chatml(history, systemPrompt)
            Family.PHI -> phi(history, systemPrompt)
        }
    }

    /**
     * Keeps the newest turns that fit the model's context. LiteRT/MediaPipe models have a context
     * length fixed at conversion time (often 2048), and every turn re-sends the whole prompt, so an
     * ever-growing history eventually overflows and generation stops. Older turns are dropped first.
     */
    fun fit(messages: List<ChatMessage>, contextBudget: Int): List<ChatMessage> {
        if (contextBudget <= 0) return messages
        // Room for the reply plus the system prompt is reserved by the caller's budget.
        val budgetChars = (contextBudget * 0.6).toInt() * 4
        var used = 0
        val kept = ArrayDeque<ChatMessage>()
        for (message in messages.asReversed()) {
            val cost = message.text.length + 24
            if (kept.isNotEmpty() && used + cost > budgetChars) break
            kept.addFirst(message)
            used += cost
        }
        return kept.toList()
    }

    private fun gemma(history: List<ChatMessage>, systemPrompt: String): String {
        val sb = StringBuilder()
        var first = true
        for (m in history) {
            val text = m.text.trim()
            when (m.role) {
                "user" -> {
                    sb.append("<start_of_turn>user\n")
                    if (first && systemPrompt.isNotBlank()) sb.append(systemPrompt.trim()).append("\n\n")
                    sb.append(text).append("<end_of_turn>\n")
                    first = false
                }
                "assistant" -> sb.append("<start_of_turn>model\n").append(text).append("<end_of_turn>\n")
            }
        }
        sb.append("<start_of_turn>model\n")
        return sb.toString()
    }

    private fun llama(history: List<ChatMessage>, systemPrompt: String): String {
        val sb = StringBuilder("<|begin_of_text|>")
        if (systemPrompt.isNotBlank()) {
            sb.append("<|start_header_id|>system<|end_header_id|>\n\n")
                .append(systemPrompt.trim()).append("<|eot_id|>")
        }
        for (m in history) {
            if (m.role == "user") {
                sb.append("<|start_header_id|>user<|end_header_id|>\n\n")
                    .append(m.text.trim()).append("<|eot_id|>")
            } else if (m.role == "assistant") {
                sb.append("<|start_header_id|>assistant<|end_header_id|>\n\n")
                    .append(m.text.trim()).append("<|eot_id|>")
            }
        }
        sb.append("<|start_header_id|>assistant<|end_header_id|>\n\n")
        return sb.toString()
    }

    private fun chatml(history: List<ChatMessage>, systemPrompt: String): String {
        val sb = StringBuilder()
        if (systemPrompt.isNotBlank()) {
            sb.append("<|im_start|>system\n").append(systemPrompt.trim()).append("<|im_end|>\n")
        }
        for (m in history) {
            val role = if (m.role == "user") "user" else "assistant"
            sb.append("<|im_start|>").append(role).append("\n")
                .append(m.text.trim()).append("<|im_end|>\n")
        }
        sb.append("<|im_start|>assistant\n")
        return sb.toString()
    }

    private fun phi(history: List<ChatMessage>, systemPrompt: String): String {
        val sb = StringBuilder()
        if (systemPrompt.isNotBlank()) sb.append("<|system|>\n").append(systemPrompt.trim()).append("<|end|>\n")
        for (m in history) {
            val role = if (m.role == "user") "user" else "assistant"
            sb.append("<|").append(role).append("|>\n").append(m.text.trim()).append("<|end|>\n")
        }
        sb.append("<|assistant|>\n")
        return sb.toString()
    }
}
