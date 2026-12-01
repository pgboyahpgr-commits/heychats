package com.heychats.llm

import android.content.Context
import android.graphics.Bitmap
import com.heychats.data.AppSettings
import com.heychats.data.ChatMessage
import com.heychats.data.InstalledModel

/**
 * Common surface for the two on-device runtimes.
 *
 * MediaPipe drives `.task` models and is stateless: every call receives the whole prompt.
 * LiteRT-LM drives `.litertlm` models and owns a `Conversation`, so it keeps the KV cache between
 * turns and receives only the new message. [fullPrompt] tells the agent which of the two it is
 * talking to.
 */
interface ChatBackend {

    /** True when [generate] expects the entire conversation history in `prompt`. */
    val fullPrompt: Boolean

    val loadedModelId: String?
    val loadedModelName: String?
    val note: String?

    fun load(model: InstalledModel, settings: AppSettings): String?

    /** Seeds conversation state for a chat that already has history. No-op for stateless backends. */
    fun beginTurn(history: List<ChatMessage>, systemPrompt: String, settings: AppSettings) {}

    fun generate(
        prompt: String,
        imagePath: String?,
        settings: AppSettings,
        onToken: (String) -> Unit,
        onError: (String) -> Unit,
        onFinished: (String, Double) -> Unit,
    )

    fun cancel()

    fun close()

    companion object {
        /** `.litertlm` files go to LiteRT-LM; everything else to MediaPipe. */
        fun forModel(context: Context, model: InstalledModel?): ChatBackend {
            val isLiteRt = model?.fileName?.lowercase()?.endsWith(".litertlm") == true
            return if (isLiteRt) LiteRtLmBackend(context) else MediaPipeBackend(context)
        }
    }
}

/** MediaPipe implementation: wraps [LlmEngine] and needs the full prompt every call. */
class MediaPipeBackend(private val context: Context) : ChatBackend {

    private val engine = LlmEngine(context)

    override val fullPrompt: Boolean = true
    override val loadedModelId: String? get() = engine.loadedModelId
    override val loadedModelName: String? get() = engine.loadedModelName
    override val note: String? get() = engine.loadNote

    override fun load(model: InstalledModel, settings: AppSettings): String? = engine.load(model, settings)

    override fun generate(
        prompt: String,
        imagePath: String?,
        settings: AppSettings,
        onToken: (String) -> Unit,
        onError: (String) -> Unit,
        onFinished: (String, Double) -> Unit,
    ) {
        val bitmap: Bitmap? = imagePath?.let { path ->
            runCatching { android.graphics.BitmapFactory.decodeFile(path) }.getOrNull()?.let { original ->
                if (original.width > 896) {
                    Bitmap.createScaledBitmap(original, 896, (original.height * 896f / original.width).toInt(), true)
                } else original
            }
        }
        engine.generate(
            prompt = prompt,
            image = bitmap,
            settings = settings,
            onToken = { partial, _ -> onToken(partial) },
            onError = onError,
            onFinished = onFinished,
        )
    }

    override fun cancel() = engine.cancel()
    override fun close() = engine.close()
}
