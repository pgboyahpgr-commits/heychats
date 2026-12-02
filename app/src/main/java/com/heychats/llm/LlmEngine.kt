package com.heychats.llm

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.genai.llminference.GraphOptions
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import com.heychats.data.AppSettings
import com.heychats.data.Backend
import com.heychats.data.InstalledModel
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * On-device text generation through the MediaPipe LLM Inference API.
 * Loads MediaPipe-compatible `.task` / `.litertlm` models downloaded from the Hub.
 * Supports multimodal image prompts with models such as Gemma 3n / Gemma 4.
 *
 * Loading is expensive (a 2 GB model takes seconds and a lot of RAM), so callers must invoke
 * [load] off the main thread. When the user picked GPU and the device cannot create a GPU
 * delegate, this retries on CPU automatically instead of leaving them with a dead model.
 */
class LlmEngine(private val context: Context) {

    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor()
    private var llm: LlmInference? = null
    private var session: LlmInferenceSession? = null

    @Volatile var loadedModelId: String? = null
        private set
    @Volatile var loadedModelName: String? = null
        private set
    @Volatile var loadedBackend: Backend? = null
        private set
    /** Non-fatal note, e.g. "GPU failed, running on CPU". */
    @Volatile var loadNote: String? = null
        private set
    @Volatile var visionEnabled: Boolean = false
        private set
    @Volatile var isLoading: Boolean = false
        private set

    private val busy = AtomicBoolean(false)

    fun load(model: InstalledModel, settings: AppSettings): String? {
        if (loadedModelId == model.id && llm != null) return null
        close()
        isLoading = true
        loadNote = null
        val attempts = if (settings.backend == Backend.GPU) listOf(Backend.GPU, Backend.CPU) else listOf(Backend.CPU)
        var lastError: String? = null
        try {
            for ((index, backend) in attempts.withIndex()) {
                try {
                    val options = LlmInference.LlmInferenceOptions.builder()
                        .setModelPath(model.path)
                        .setMaxTokens(settings.maxTokens)
                        .setMaxNumImages(if (model.vision) 1 else 0)
                        .setPreferredBackend(
                            if (backend == Backend.GPU) LlmInference.Backend.GPU else LlmInference.Backend.CPU
                        )
                        .build()
                    llm = LlmInference.createFromOptions(appContext, options)
                    loadedModelId = model.id
                    loadedModelName = model.name
                    loadedBackend = backend
                    visionEnabled = model.vision
                    if (index > 0) loadNote = "GPU backend unavailable — running on CPU."
                    return null
                } catch (t: Throwable) {
                    Log.e("LlmEngine", "load failed on $backend", t)
                    lastError = friendly(t, model)
                    runCatching { llm?.close() }
                    llm = null
                }
            }
            loadedModelId = null
            loadedModelName = null
            visionEnabled = false
            return lastError ?: "Could not load ${model.name}"
        } finally {
            isLoading = false
        }
    }

    private fun friendly(t: Throwable, model: InstalledModel): String {
        val raw = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
        val memory = t is OutOfMemoryError || raw.contains("memory", true) || raw.contains("alloc", true)
        return if (memory) {
            "Not enough memory for ${model.name} (${formatGb(model.sizeBytes)}). Close other apps, or pick a smaller model such as a 1B / E2B build."
        } else {
            "Could not load ${model.name}: $raw"
        }
    }

    private fun formatGb(bytes: Long): String =
        if (bytes >= 1_000_000_000L) String.format("%.1f GB", bytes / 1_000_000_000.0)
        else "${bytes / 1_000_000} MB"

    /**
     * Generates a reply. [onToken] receives partial text and the done flag.
     * Runs off the main thread and returns immediately.
     */
    fun generate(
        prompt: String,
        image: Bitmap?,
        settings: AppSettings,
        onToken: (String, Boolean) -> Unit,
        onError: (String) -> Unit,
        onFinished: (String, Double) -> Unit,
    ) {
        val inference = llm
        if (inference == null) {
            onError("No model loaded yet.")
            return
        }
        if (!busy.compareAndSet(false, true)) {
            onError("Still generating the previous reply.")
            return
        }
        executor.execute {
            val started = System.currentTimeMillis()
            var firstTokenAt = 0L
            var tokenCount = 0
            val sb = StringBuilder()
            try {
                val sessionOptions = LlmInferenceSession.LlmInferenceSessionOptions.builder()
                    .setTopK(settings.topK)
                    .setTopP(settings.topP)
                    .setTemperature(settings.temperature)
                    .setGraphOptions(
                        GraphOptions.builder()
                            .setEnableVisionModality(visionEnabled && image != null)
                            .setEnableAudioModality(false)
                            .build()
                    )
                    .build()

                // Release the previous session before building the next one: keeping both alive
                // briefly doubled the KV-cache/activation memory and could OOM on 6–8 GB phones.
                session?.let { runCatching { it.close() } }
                session = null
                val newSession = LlmInferenceSession.createFromOptions(inference, sessionOptions)
                session = newSession

                if (image != null && visionEnabled) {
                    newSession.addImage(BitmapImageBuilder(image).build())
                }

                newSession.addQueryChunk(prompt)
                newSession.generateResponseAsync { partial, done ->
                    if (firstTokenAt == 0L) firstTokenAt = System.currentTimeMillis()
                    tokenCount++
                    sb.append(partial)
                    onToken(partial, done)
                    if (done) {
                        val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1) / 1000.0
                        val tps = if (tokenCount > 1) (tokenCount - 1) / elapsed else 0.0
                        onFinished(sb.toString(), tps)
                        busy.set(false)
                    }
                }
            } catch (t: Throwable) {
                Log.e("LlmEngine", "generate failed", t)
                busy.set(false)
                onError(t.message ?: "Generation failed")
            }
        }
    }

    fun cancel() {
        runCatching { session?.cancelGenerateResponseAsync() }
        busy.set(false)
    }

    fun isBusy(): Boolean = busy.get()

    fun close() {
        runCatching { session?.close() }
        session = null
        runCatching { llm?.close() }
        llm = null
        loadedModelId = null
        loadedModelName = null
        loadedBackend = null
        loadNote = null
        visionEnabled = false
        busy.set(false)
    }
}
