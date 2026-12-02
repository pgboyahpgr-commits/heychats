package com.heychats.llm

import android.content.Context
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.heychats.data.AppSettings
import com.heychats.data.Backend as AppBackend
import com.heychats.data.ChatMessage
import com.heychats.data.InstalledModel
import com.heychats.llm.Prompt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * LiteRT-LM runtime for `.litertlm` models.
 *
 * Unlike MediaPipe, this keeps a real `Conversation`: the KV cache survives between turns, so a
 * follow-up only processes the new message instead of re-reading the whole chat. Streaming comes
 * back as a Flow of [Message] chunks; the text of each emission is diffed against what we already
 * have so both delta-style and cumulative-style emissions render correctly.
 */
class LiteRtLmBackend(private val context: Context) : ChatBackend {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var job: Job? = null
    /** Why the last [beginTurn] could not build a conversation, if it failed. */
    private var conversationError: String? = null

    @Volatile override var loadedModelId: String? = null
        private set
    @Volatile override var loadedModelName: String? = null
        private set
    @Volatile override var note: String? = null
        private set

    override val fullPrompt: Boolean = false

    override fun load(model: InstalledModel, settings: AppSettings): String? {
        if (loadedModelId == model.id && engine != null) return null
        close()
        // Remember GPUs that failed in this process so we do not pay the load attempt twice.
        val gpuBlocked = model.id in gpuUnsupported
        val attempts = if (settings.backend == AppBackend.GPU && !gpuBlocked) listOf(true, false) else listOf(false)
        var lastError: String? = null
        for ((index, useGpu) in attempts.withIndex()) {
            try {
                val config = EngineConfig(
                    modelPath = model.path,
                    backend = if (useGpu) Backend.GPU() else Backend.CPU(),
                    // The runtime rejects 0 — omit the limit entirely for text-only models.
                    maxNumImages = if (model.vision) 1 else null,
                    cacheDir = File(appContext.cacheDir, "litertlm").apply { mkdirs() }.absolutePath,
                )
                val created = Engine(config)
                created.initialize()
                engine = created
                loadedModelId = model.id
                loadedModelName = model.name
                note = if (index > 0) "GPU backend unavailable — running on CPU." else null
                return null
            } catch (t: Throwable) {
                Log.e("LiteRtLmBackend", "load failed (gpu=$useGpu)", t)
                if (useGpu) gpuUnsupported += model.id
                lastError = friendly(t, model)
                runCatching { engine?.close() }
                engine = null
            }
        }
        return lastError ?: "Could not load ${model.name}"
    }

    private fun friendly(t: Throwable, model: InstalledModel): String {
        val raw = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
        return if (t is OutOfMemoryError || raw.contains("memory", true)) {
            "Not enough memory for ${model.name}. Close other apps or pick a smaller model."
        } else {
            "Could not load ${model.name}: $raw"
        }
    }

    override fun beginTurn(history: List<ChatMessage>, systemPrompt: String, settings: AppSettings) {
        val running = engine ?: return
        runCatching { conversation?.close() }
        conversation = null
        conversationError = null
        val eligible = history.filter { it.role == "user" || it.role == "assistant" }
            .filter { it.text.isNotBlank() || it.imagePath != null }
        // Apply the same context budget as the stateless backend, and keep the gist of turns that
        // no longer fit instead of silently dropping them.
        val fitted = Prompt.fitDetailed(eligible, settings.contextBudget)
        val summary = if (fitted.dropped.isEmpty()) "" else Prompt.summaryOf(fitted.dropped)
        val instruction = if (summary.isBlank()) {
            systemPrompt
        } else {
            systemPrompt + "\n\nEarlier in this conversation (compressed to fit the context):\n" + summary
        }
        val window = fitted.kept
        conversation = runCatching {
            running.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(instruction),
                    initialMessages = window.map { message ->
                        if (message.role == "user") Message.user(message.text) else Message.model(message.text)
                    },
                    samplerConfig = SamplerConfig(
                        topK = settings.topK,
                        topP = settings.topP.toDouble(),
                        temperature = settings.temperature.toDouble(),
                    ),
                    automaticToolCalling = false,
                    maxOutputToken = settings.maxTokens,
                    thinkingConfig = ThinkingConfig(enableThinking = false),
                )
            )
        }.onFailure {
            Log.e("LiteRtLmBackend", "conversation failed", it)
            // A silent failure here used to surface as a permanent "model is still loading".
            conversationError = "The chat session could not start: ${it.message ?: it.javaClass.simpleName}"
        }.getOrNull()
    }

    override fun generate(
        prompt: String,
        imagePath: String?,
        settings: AppSettings,
        onToken: (String) -> Unit,
        onError: (String) -> Unit,
        onFinished: (String, Double) -> Unit,
    ) {
        val conv = conversation ?: run {
            onError(conversationError ?: "The model is still loading. Try again in a moment.")
            return
        }
        if (job?.isActive == true) {
            onError("Still generating the previous reply.")
            return
        }
        job = scope.launch {
            val started = System.currentTimeMillis()
            val built = StringBuilder()
            var chunks = 0
            try {
                val contents = if (imagePath != null && File(imagePath).exists()) {
                    Contents.of(Content.ImageFile(imagePath), Content.Text(prompt))
                } else {
                    Contents.of(prompt)
                }
                conv.sendMessageAsync(contents).collect { message ->
                    val text = runCatching {
                        message.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
                    }.getOrDefault("")
                    if (text.isEmpty()) return@collect
                    val delta = when {
                        text == built.toString() -> ""
                        text.startsWith(built.toString()) -> text.substring(built.length)
                        else -> text
                    }
                    built.append(delta)
                    chunks++
                    if (delta.isNotEmpty()) onToken(delta)
                }
                val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1) / 1000.0
                val tps = if (chunks > 1) (chunks - 1) / elapsed else 0.0
                onFinished(built.toString(), tps)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Log.e("LiteRtLmBackend", "generate failed", t)
                onError(t.message ?: "Generation failed")
            }
        }
    }

    override fun cancel() {
        runCatching { conversation?.cancelProcess() }
        job?.cancel()
        job = null
        // Leaves the conversation in a half-generated state; beginTurn builds a fresh one next turn.
        runCatching { conversation?.close() }
        conversation = null
    }

    companion object {
        /** Models whose GPU backend failed once; later loads go straight to CPU. */
        private val gpuUnsupported = HashSet<String>()
    }

    override fun close() {
        runCatching { conversation?.close() }
        conversation = null
        runCatching { engine?.close() }
        engine = null
        loadedModelId = null
        loadedModelName = null
        note = null
    }
}
