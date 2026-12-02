package com.heychats.data

import org.json.JSONArray
import org.json.JSONObject

enum class ModelKind { CHAT, IMAGE }
enum class Backend { GPU, CPU }
enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class ChatSource(val title: String, val url: String) {
    fun toJson(): JSONObject = JSONObject().apply { put("title", title); put("url", url) }

    companion object {
        fun fromJson(o: JSONObject) = ChatSource(o.optString("title"), o.optString("url"))
    }
}

data class ChatStep(val label: String, val detail: String) {
    fun toJson(): JSONObject = JSONObject().apply { put("label", label); put("detail", detail) }

    companion object {
        fun fromJson(o: JSONObject) = ChatStep(o.optString("label"), o.optString("detail"))
    }
}

data class ChatMessage(
    val id: Long = nextId(),
    val role: String, // "user" | "assistant" | "system"
    var text: String,
    val imagePath: String? = null,
    val ts: Long = System.currentTimeMillis(),
    val modelName: String? = null,
    val tokensPerSecond: Double? = null,
    val error: String? = null,
    /** Reasoning the model produced in a <thinking> block, shown collapsed. */
    val thinking: String? = null,
    /** Tool activity, in order (e.g. "Searched the web"). */
    val steps: List<ChatStep> = emptyList(),
    /** Pages the answer was built from. */
    val sources: List<ChatSource> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("role", role)
        put("text", text)
        put("imagePath", imagePath ?: JSONObject.NULL)
        put("ts", ts)
        put("modelName", modelName ?: JSONObject.NULL)
        put("tokensPerSecond", tokensPerSecond ?: JSONObject.NULL)
        put("error", error ?: JSONObject.NULL)
        put("thinking", thinking ?: JSONObject.NULL)
        put("steps", JSONArray().also { arr -> steps.forEach { arr.put(it.toJson()) } })
        put("sources", JSONArray().also { arr -> sources.forEach { arr.put(it.toJson()) } })
    }

    companion object {
        private fun array(o: JSONObject, key: String): List<JSONObject> {
            val arr = o.optJSONArray(key) ?: return emptyList()
            return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        }

        fun fromJson(o: JSONObject) = ChatMessage(
            id = o.optLong("id", nextId()),
            role = o.optString("role", "user"),
            text = o.optString("text", ""),
            imagePath = o.optStringOrNull("imagePath"),
            ts = o.optLong("ts", System.currentTimeMillis()),
            modelName = o.optStringOrNull("modelName"),
            tokensPerSecond = if (o.isNull("tokensPerSecond")) null else o.optDouble("tokensPerSecond"),
            error = o.optStringOrNull("error"),
            thinking = o.optStringOrNull("thinking"),
            steps = array(o, "steps").map { ChatStep.fromJson(it) },
            sources = array(o, "sources").map { ChatSource.fromJson(it) },
        )
    }
}

data class ChatDocument(
    val id: Long = nextId(),
    val name: String,
    val text: String,
    val addedAt: Long = System.currentTimeMillis(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("text", text); put("addedAt", addedAt)
    }

    companion object {
        fun fromJson(o: JSONObject) = ChatDocument(
            id = o.optLong("id", nextId()),
            name = o.optString("name", "document"),
            text = o.optString("text"),
            addedAt = o.optLong("addedAt", System.currentTimeMillis()),
        )
    }
}

data class Conversation(
    val id: Long = nextId(),
    var title: String = "New chat",
    val createdAt: Long = System.currentTimeMillis(),
    var updatedAt: Long = System.currentTimeMillis(),
    val messages: MutableList<ChatMessage> = mutableListOf(),
    /** Documents the user attached to this chat; their text stays on the device. */
    val documents: MutableList<ChatDocument> = mutableListOf(),
) {
    fun preview(): String = messages.lastOrNull { it.role != "system" }?.text?.take(120) ?: "No messages yet"

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("messages", JSONArray().also { arr -> messages.forEach { arr.put(it.toJson()) } })
        put("documents", JSONArray().also { arr -> documents.forEach { arr.put(it.toJson()) } })
    }

    companion object {
        fun fromJson(o: JSONObject): Conversation {
            val conv = Conversation(
                id = o.optLong("id", nextId()),
                title = o.optString("title", "New chat"),
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
            )
            val arr = o.optJSONArray("messages") ?: JSONArray()
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { conv.messages.add(ChatMessage.fromJson(it)) }
            }
            val docs = o.optJSONArray("documents") ?: JSONArray()
            for (i in 0 until docs.length()) {
                docs.optJSONObject(i)?.let { conv.documents.add(ChatDocument.fromJson(it)) }
            }
            return conv
        }
    }
}

data class InstalledModel(
    val id: String,
    val name: String,
    val repoId: String,
    val fileName: String,
    val path: String,
    val kind: ModelKind,
    val sizeBytes: Long,
    val vision: Boolean = false,
    val addedAt: Long = System.currentTimeMillis(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("repoId", repoId); put("fileName", fileName)
        put("path", path); put("kind", kind.name); put("sizeBytes", sizeBytes)
        put("vision", vision); put("addedAt", addedAt)
    }

    companion object {
        fun fromJson(o: JSONObject) = InstalledModel(
            id = o.optString("id"),
            name = o.optString("name"),
            repoId = o.optString("repoId"),
            fileName = o.optString("fileName"),
            path = o.optString("path"),
            kind = runCatching { ModelKind.valueOf(o.optString("kind", "CHAT")) }.getOrDefault(ModelKind.CHAT),
            sizeBytes = o.optLong("sizeBytes"),
            vision = o.optBoolean("vision", false),
            addedAt = o.optLong("addedAt", System.currentTimeMillis()),
        )
    }
}

data class ImagePack(
    val id: String,
    val name: String,
    val repoId: String,
    val dir: String,
    val sizeBytes: Long,
    val addedAt: Long = System.currentTimeMillis(),
    val specId: String? = null,
    val steps: Int = 16,
    val guidance: Float = 7f,
    val defaultSize: Int = 384,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("repoId", repoId)
        put("dir", dir); put("sizeBytes", sizeBytes); put("addedAt", addedAt)
        put("specId", specId ?: JSONObject.NULL)
        put("steps", steps); put("guidance", guidance.toDouble()); put("defaultSize", defaultSize)
    }

    companion object {
        fun fromJson(o: JSONObject) = ImagePack(
            id = o.optString("id"),
            name = o.optString("name"),
            repoId = o.optString("repoId"),
            dir = o.optString("dir"),
            sizeBytes = o.optLong("sizeBytes"),
            addedAt = o.optLong("addedAt", System.currentTimeMillis()),
            specId = o.optStringOrNull("specId"),
            steps = o.optInt("steps", 16),
            guidance = o.optDouble("guidance", 7.0).toFloat(),
            defaultSize = o.optInt("defaultSize", 384),
        )
    }
}

data class GeneratedImage(
    val id: String,
    val prompt: String,
    val path: String,
    val width: Int,
    val height: Int,
    val seed: Long,
    val ts: Long = System.currentTimeMillis(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("prompt", prompt); put("path", path)
        put("width", width); put("height", height); put("seed", seed); put("ts", ts)
    }

    companion object {
        fun fromJson(o: JSONObject) = GeneratedImage(
            id = o.optString("id"),
            prompt = o.optString("prompt"),
            path = o.optString("path"),
            width = o.optInt("width"),
            height = o.optInt("height"),
            seed = o.optLong("seed"),
            ts = o.optLong("ts", System.currentTimeMillis()),
        )
    }
}

data class AppSettings(
    val hfToken: String = "",
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val backend: Backend = Backend.GPU,
    val maxTokens: Int = 1024,
    val temperature: Float = 0.8f,
    val topK: Int = 40,
    val topP: Float = 0.95f,
    val systemPrompt: String = "You are HeyChats, a helpful, friendly assistant running entirely on the user's device.",
    val defaultChatModelId: String? = null,
    val applyChatTemplate: Boolean = true,
    val imageSteps: Int = 16,
    val imageGuidance: Float = 7f,
    val imageSize: Int = 384,
    val imageNegative: String = "blurry, low quality, watermark, text, deformed",
    val wifiOnlyDownloads: Boolean = false,
    val selectedImagePackId: String? = null,
    val contextBudget: Int = 2048,
    val webSearch: Boolean = true,
    val deepThink: Boolean = true,
    val selfReview: Boolean = true,
    val memoryEnabled: Boolean = true,
    /** A short description of the user, injected into every system prompt. */
    val userProfile: String = "",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("hfToken", hfToken); put("theme", theme.name); put("backend", backend.name)
        put("maxTokens", maxTokens); put("temperature", temperature.toDouble())
        put("topK", topK); put("topP", topP.toDouble()); put("systemPrompt", systemPrompt)
        put("defaultChatModelId", defaultChatModelId ?: JSONObject.NULL)
        put("applyChatTemplate", applyChatTemplate)
        put("imageSteps", imageSteps); put("imageGuidance", imageGuidance.toDouble())
        put("imageSize", imageSize); put("imageNegative", imageNegative)
        put("wifiOnlyDownloads", wifiOnlyDownloads)
        put("selectedImagePackId", selectedImagePackId ?: JSONObject.NULL)
        put("contextBudget", contextBudget)
        put("webSearch", webSearch)
        put("deepThink", deepThink)
        put("selfReview", selfReview)
        put("memoryEnabled", memoryEnabled)
        put("userProfile", userProfile)
    }

    companion object {
        fun fromJson(o: JSONObject) = AppSettings(
            hfToken = o.optString("hfToken", ""),
            theme = runCatching { ThemeMode.valueOf(o.optString("theme", "SYSTEM")) }.getOrDefault(ThemeMode.SYSTEM),
            backend = runCatching { Backend.valueOf(o.optString("backend", "GPU")) }.getOrDefault(Backend.GPU),
            maxTokens = o.optInt("maxTokens", 1024),
            temperature = o.optDouble("temperature", 0.8).toFloat(),
            topK = o.optInt("topK", 40),
            topP = o.optDouble("topP", 0.95).toFloat(),
            systemPrompt = o.optString("systemPrompt", ""),
            defaultChatModelId = o.optStringOrNull("defaultChatModelId"),
            applyChatTemplate = o.optBoolean("applyChatTemplate", true),
            imageSteps = o.optInt("imageSteps", 16),
            imageGuidance = o.optDouble("imageGuidance", 7.0).toFloat(),
            imageSize = o.optInt("imageSize", 384),
            imageNegative = o.optString("imageNegative", ""),
            wifiOnlyDownloads = o.optBoolean("wifiOnlyDownloads", false),
            selectedImagePackId = o.optStringOrNull("selectedImagePackId"),
            contextBudget = o.optInt("contextBudget", 2048),
            webSearch = o.optBoolean("webSearch", true),
            deepThink = o.optBoolean("deepThink", true),
            selfReview = o.optBoolean("selfReview", true),
            memoryEnabled = o.optBoolean("memoryEnabled", true),
            userProfile = o.optString("userProfile", ""),
        )
    }
}

data class HfModel(
    val id: String,
    val downloads: Long,
    val likes: Long,
    val tags: List<String>,
    val pipelineTag: String?,
    val gated: Boolean,
)

data class HfFile(
    val path: String,
    val size: Long,
    /** SHA-256 published by the Hub for large (LFS) files; null when the Hub does not give one. */
    val sha256: String? = null,
)

fun JSONObject.optStringOrNull(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

private val idCounter = java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis())

fun nextId(): Long = idCounter.incrementAndGet()
