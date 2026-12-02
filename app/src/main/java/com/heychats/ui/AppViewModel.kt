package com.heychats.ui

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.heychats.data.AppSettings
import com.heychats.data.AppStore
import com.heychats.data.ChatDocument
import com.heychats.data.ChatMessage
import com.heychats.data.Conversation
import com.heychats.data.DownloadProgress
import com.heychats.data.Downloader
import com.heychats.data.GeneratedImage
import com.heychats.data.HfFile
import com.heychats.data.HuggingFace
import com.heychats.data.ImageModelSpec
import com.heychats.data.ImageModels
import com.heychats.BuildConfig
import com.heychats.data.ImagePack
import com.heychats.data.InstalledModel
import com.heychats.data.ModelKind
import com.heychats.data.Network
import com.heychats.chat.ChatAgent
import com.heychats.data.ChatSource
import com.heychats.data.ChatStep
import com.heychats.data.DownloadBus
import com.heychats.data.nextId
import com.heychats.img.ImageEngine
import com.heychats.llm.ChatBackend
import com.heychats.llm.LiteRtLmBackend
import com.heychats.llm.MediaPipeBackend
import com.heychats.llm.Prompt
import com.heychats.service.DownloadService
import com.heychats.web.SearchResult
import com.heychats.web.WebSearch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val context = app.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    val chats = AppStore.chats
    val models = AppStore.models
    val packs = AppStore.imagePacks
    val gallery = AppStore.gallery
    val memories = AppStore.memories
    val settings = AppStore.settings

    private var backend: ChatBackend? = null
    private var backendModelId: String? = null
    private var generationJob: Job? = null
    private val imageEngine = ImageEngine()
    /** Serialises model loads: a user tapping a model and sending a message must not load twice. */
    private val modelMutex = Mutex()

    val downloads = DownloadBus.active
    private val downloadJobs = HashMap<String, Job>()
    private val activeParts = HashSet<String>()

    init {
        DownloadBus.onCancelAll = { downloadJobs.keys.toList().forEach { cancelDownload(it) } }
    }

    var loadedModelLabel by mutableStateOf<String?>(null)
        private set
    var modelLoading by mutableStateOf(false)
        private set
    var modelLoadStatus by mutableStateOf<String?>(null)
        private set
    var modelError by mutableStateOf<String?>(null)
        private set
    var modelNote by mutableStateOf<String?>(null)
        private set

    var streamingChatId by mutableStateOf<Long?>(null)
        private set
    var streamingText by mutableStateOf("")
        private set
    var streamingThinking by mutableStateOf<String?>(null)
        private set
    var streamingSteps by mutableStateOf<List<ChatStep>>(emptyList())
        private set
    var streamingSources by mutableStateOf<List<ChatSource>>(emptyList())
        private set
    var streamingStatus by mutableStateOf<String?>(null)
        private set
    var liveTps by mutableStateOf(0.0)
        private set

    data class WebCheck(val query: String, val results: List<SearchResult>, val error: String?, val millis: Long)

    var webCheck by mutableStateOf<WebCheck?>(null)
        private set
    var webChecking by mutableStateOf(false)
        private set

    private val tokenBuffer = StringBuilder()
    private var flushPosted = false
    private var streamStartedAt = 0L
    private var streamTokens = 0

    data class ImageJob(
        val status: String,
        val step: Int,
        val total: Int,
        val startedAt: Long,
        val resultPath: String? = null,
        val error: String? = null,
        val seed: Long = 0,
        val packId: String? = null,
        val cancelled: Boolean = false,
    )

    var imageJob by mutableStateOf<ImageJob?>(null)
        private set

    private var imageCancelled = false

    val isStreaming: Boolean get() = streamingChatId != null

    // ---------------------------------------------------------------- models

    /**
     * Picks the runtime from the file type: `.litertlm` runs on LiteRT-LM (with a persistent
     * conversation), everything else on MediaPipe. Switching models closes the previous engine so
     * two large weights never sit in memory at once.
     */
    private fun ensureBackend(model: InstalledModel): ChatBackend {
        val wantLiteRt = model.fileName.lowercase().endsWith(".litertlm")
        val current = backend
        if (current != null && backendModelId == model.id && (current is LiteRtLmBackend) == wantLiteRt) return current
        runCatching { current?.close() }
        val created: ChatBackend = if (wantLiteRt) LiteRtLmBackend(context) else MediaPipeBackend(context)
        backend = created
        backendModelId = model.id
        return created
    }

    /** Loads a model on the IO dispatcher and keeps the UI responsive meanwhile. */
    private suspend fun loadModel(be: ChatBackend, model: InstalledModel): String? = modelMutex.withLock {
        if (be.loadedModelId == model.id) return@withLock null
        mainHandler.post {
            modelLoading = true
            modelLoadStatus = "Loading ${model.name}…"
            modelError = null
        }
        // Another caller may have finished loading while this one waited for the lock.
        if (be.loadedModelId == model.id) return@withLock null
        val error = withContext(Dispatchers.IO) { be.load(model, AppStore.settings.value) }
        mainHandler.post {
            modelLoading = false
            modelLoadStatus = null
            modelError = error
            loadedModelLabel = if (error == null) model.name else null
            modelNote = be.note
        }
        error
    }

    fun selectChatModel(id: String) {
        // Loading a different model closes the current engine, so stop whatever it was writing.
        if (streamingChatId != null) cancelGeneration()
        AppStore.setDefaultModel(id)
        loadedModelLabel = null
        viewModelScope.launch {
            val model = AppStore.models.value.firstOrNull { it.id == id }
            if (model == null) {
                modelError = "Model not found"
                return@launch
            }
            loadModel(ensureBackend(model), model)
        }
    }

    fun unloadModel() {
        runCatching { backend?.close() }
        backend = null
        backendModelId = null
        loadedModelLabel = null
        modelNote = null
    }

    fun dismissModelError() {
        modelError = null
    }

    // ---------------------------------------------------------------- chat

    fun startNewConversation(): Conversation = AppStore.newConversation()

    fun renameConversation(id: Long, title: String) {
        val conv = AppStore.findChat(id) ?: return
        conv.title = title.ifBlank { "New chat" }
        AppStore.updateChat(conv)
    }

    fun deleteConversation(id: Long) {
        if (streamingChatId == id) cancelGeneration()
        AppStore.deleteChat(id)
    }

    fun clearConversation(id: Long) {
        val conv = AppStore.findChat(id) ?: return
        if (streamingChatId == id) cancelGeneration()
        conv.messages.clear()
        AppStore.updateChat(conv)
    }

    fun send(chatId: Long, text: String, imagePath: String?) {
        val conv = AppStore.findChat(chatId) ?: return
        val content = text.trim()
        if (content.isEmpty() && imagePath == null) return

        conv.messages.add(ChatMessage(role = "user", text = content.ifBlank { "Describe this image." }, imagePath = imagePath))
        if (conv.title == "New chat" || conv.messages.count { it.role == "user" } == 1) {
            conv.title = content.ifBlank { "Image chat" }.lineSequence().first().take(48)
        }
        AppStore.updateChat(conv)
        runGeneration(chatId)
    }

    fun regenerate(chatId: Long) {
        val conv = AppStore.findChat(chatId) ?: return
        while (conv.messages.isNotEmpty() && conv.messages.last().role == "assistant") {
            conv.messages.removeAt(conv.messages.size - 1)
        }
        if (conv.messages.isEmpty()) return
        AppStore.updateChat(conv)
        runGeneration(chatId)
    }

    /** Drops the given assistant reply and everything after it, then answers again. */
    fun regenerateFrom(chatId: Long, messageId: Long) {
        val conv = AppStore.findChat(chatId) ?: return
        val index = conv.messages.indexOfFirst { it.id == messageId }
        if (index < 0) return
        while (conv.messages.size > index) conv.messages.removeAt(conv.messages.size - 1)
        if (conv.messages.isEmpty()) return
        AppStore.updateChat(conv)
        runGeneration(chatId)
    }

    fun deleteMessage(chatId: Long, messageId: Long) {
        val conv = AppStore.findChat(chatId) ?: return
        conv.messages.removeAll { it.id == messageId }
        AppStore.updateChat(conv)
    }

    fun editAndResend(chatId: Long, messageId: Long, text: String) {
        val conv = AppStore.findChat(chatId) ?: return
        val index = conv.messages.indexOfFirst { it.id == messageId }
        if (index < 0) return
        val original = conv.messages[index]
        conv.messages[index] = original.copy(text = text.trim(), ts = System.currentTimeMillis())
        while (conv.messages.size > index + 1) conv.messages.removeAt(conv.messages.size - 1)
        AppStore.updateChat(conv)
        runGeneration(chatId)
    }

    fun exportChat(chatId: Long): String {
        val conv = AppStore.findChat(chatId) ?: return ""
        val sb = StringBuilder("# ${conv.title}\n\n")
        conv.messages.forEach { m ->
            sb.append(if (m.role == "user") "**You**" else "**${m.modelName ?: "Assistant"}**")
            sb.append("\n\n").append(m.text.trim()).append("\n\n")
        }
        return sb.toString()
    }

    private fun runGeneration(chatId: Long) {
        // Cancel the previous turn for real. Without this the old coroutine kept running into the
        // backend after "Stop", so the next message failed with "Still generating the previous reply".
        if (streamingChatId != null) cancelGeneration()
        generationJob?.cancel()
        generationJob = null
        val conv = AppStore.findChat(chatId) ?: return
        val settingsValue = AppStore.settings.value
        val snapshot = conv.messages.toList()
        val documents = conv.documents.toList()
        streamingChatId = chatId
        streamingText = ""
        streamingThinking = null
        streamingSteps = emptyList()
        streamingSources = emptyList()
        streamingStatus = "Thinking…"
        liveTps = 0.0
        tokenBuffer.setLength(0)
        flushPosted = false
        streamStartedAt = System.currentTimeMillis()
        streamTokens = 0

        generationJob = viewModelScope.launch {
            val model = AppStore.defaultModel()
            if (model == null) {
                finishGeneration(
                    chatId,
                    ChatAgent.Outcome(
                        text = "", thinking = null, steps = emptyList(), sources = emptyList(), tps = 0.0,
                        error = "No chat model installed yet. Open **Models** and download one — a 0.6–1B build is a good start.",
                    ),
                )
                return@launch
            }

            // Diffusion and chat weights together need more RAM than most phones have, so the
            // image engine is released before a chat turn starts.
            if (imageEngine.isLoaded()) imageEngine.close()

            val be = ensureBackend(model)
            val loadError = loadModel(be, model)
            if (loadError != null) {
                finishGeneration(
                    chatId,
                    ChatAgent.Outcome(
                        text = "", thinking = null, steps = emptyList(), sources = emptyList(), tps = 0.0,
                        error = "Could not load **${model.name}**.\n\n$loadError",
                    ),
                )
                return@launch
            }

            val lastUser = snapshot.lastOrNull { it.role == "user" }
            val listener = object : ChatAgent.Listener {
                override fun onStatus(text: String) {
                    mainHandler.post { if (streamingChatId == chatId) streamingStatus = text }
                }

                override fun onToken(text: String) = pushToken(text)

                override fun onStep(step: ChatStep) {
                    mainHandler.post { if (streamingChatId == chatId) streamingSteps = streamingSteps + step }
                }

                override fun onSources(sources: List<ChatSource>) {
                    mainHandler.post { if (streamingChatId == chatId) streamingSources = sources }
                }

                override fun onResetAnswer() {
                    mainHandler.post {
                        synchronized(tokenBuffer) { tokenBuffer.setLength(0) }
                        streamingText = ""
                    }
                }
            }

            streamStartedAt = System.currentTimeMillis()
            streamTokens = 0
            val outcome = try {
                ChatAgent(be, model).run(
                    history = snapshot,
                    userText = lastUser?.text.orEmpty(),
                    imagePath = lastUser?.imagePath,
                    settings = settingsValue,
                    listener = listener,
                    documents = documents,
                )
            } catch (c: CancellationException) {
                return@launch
            } catch (t: Throwable) {
                ChatAgent.Outcome(
                    text = "", thinking = null, steps = emptyList(), sources = emptyList(), tps = 0.0,
                    error = t.message ?: "Generation failed",
                )
            }
            flushTokens()
            finishGeneration(chatId, outcome)
        }
    }

    /**
     * MediaPipe emits tokens as fast as it can decode; posting a new snapshot for every one of them
     * makes Compose recompose hundreds of times a second. Tokens are buffered and flushed at ~30 fps.
     */
    private fun pushToken(partial: String) {
        synchronized(tokenBuffer) { tokenBuffer.append(partial) }
        streamTokens++
        if (flushPosted) return
        flushPosted = true
        mainHandler.postDelayed({ flushPosted = false; flushTokens() }, 33)
    }

    private fun flushTokens() {
        val addition = synchronized(tokenBuffer) {
            val text = tokenBuffer.toString()
            tokenBuffer.setLength(0)
            text
        }
        if (addition.isNotEmpty()) streamingText += addition
        val elapsed = (System.currentTimeMillis() - streamStartedAt).coerceAtLeast(1) / 1000.0
        if (streamTokens > 1) liveTps = (streamTokens - 1) / elapsed
    }

    /**
     * Commits the turn. Text, reasoning, tool steps and sources are stored together so a reply still
     * shows how it was made after a restart.
     */
    private fun finishGeneration(chatId: Long, outcome: ChatAgent.Outcome) {
        if (streamingChatId != chatId) return
        val conv = AppStore.findChat(chatId)
        if (conv != null) {
            // The live text is raw model output, so it can still contain tool syntax.
            val streamed = ChatAgent.cleanAnswer(streamingText).trim()
            val text = outcome.text.ifBlank { streamed }.trim()
            val body = when {
                text.isNotBlank() -> text
                outcome.error != null -> outcome.error
                else -> "The model returned an empty answer. Try sending the message again — a larger model such as Qwen3 0.6B (610 MB) or Gemma 3 1B answers far more reliably."
            }
            conv.messages.add(
                ChatMessage(
                    role = "assistant",
                    text = body,
                    modelName = AppStore.defaultModel()?.name,
                    tokensPerSecond = outcome.tps.takeIf { it > 0 },
                    error = outcome.error,
                    thinking = outcome.thinking,
                    steps = outcome.steps,
                    sources = outcome.sources,
                )
            )
            AppStore.updateChat(conv)
        }
        clearStreamState()
    }

    private fun clearStreamState() {
        streamingChatId = null
        streamingText = ""
        streamingThinking = null
        streamingSteps = emptyList()
        streamingSources = emptyList()
        streamingStatus = null
        tokenBuffer.setLength(0)
        liveTps = 0.0
    }

    fun cancelGeneration() {
        val chatId = streamingChatId
        runCatching { backend?.cancel() }
        generationJob?.cancel()
        generationJob = null
        if (chatId == null) return
        flushTokens()
        val partial = streamingText.trim()
        if (partial.isNotBlank()) {
            val conv = AppStore.findChat(chatId)
            if (conv != null) {
                conv.messages.add(
                    ChatMessage(
                        role = "assistant",
                        text = partial + "\n\n_(stopped)_",
                        modelName = AppStore.defaultModel()?.name,
                        thinking = streamingThinking,
                        steps = streamingSteps,
                        sources = streamingSources,
                    )
                )
                AppStore.updateChat(conv)
            }
        }
        clearStreamState()
    }

    // ---------------------------------------------------------------- web search

    /** Runs a real search from Settings so the tool can be checked without loading a model. */
    fun testWebSearch(query: String) {
        val trimmed = query.trim().ifBlank { "android 16 release notes" }
        webChecking = true
        webCheck = null
        viewModelScope.launch {
            val started = System.currentTimeMillis()
            val results = withContext(Dispatchers.IO) { runCatching { WebSearch.search(trimmed, 6) }.getOrDefault(emptyList()) }
            webCheck = WebCheck(
                query = trimmed,
                results = results,
                error = if (results.isEmpty()) "No results. Check the connection, or try a simpler query." else null,
                millis = System.currentTimeMillis() - started,
            )
            webChecking = false
        }
    }

    fun dismissWebCheck() {
        webCheck = null
    }

    // ---------------------------------------------------------------- attachments

    /**
     * Reads a text/markdown/PDF document into this chat. Only the extracted text is stored, so the
     * original file is never copied and nothing leaves the device.
     */
    suspend fun importDocument(chatId: Long, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching false
            val name = documentName(uri)
            val text = when {
                name.endsWith(".pdf", true) -> {
                    // Scanned PDFs have no text layer; rasterise and OCR a few pages instead.
                    val extracted = com.heychats.pdf.PdfTextExtractor.extract(bytes, MAX_DOCUMENT_CHARS)
                    if (extracted.length >= 40) extracted
                    else com.heychats.ocr.Ocr.pdfToText(context, bytes, MAX_DOCUMENT_CHARS)
                }
                else -> com.heychats.office.OfficeTextExtractor.extract(bytes, MAX_DOCUMENT_CHARS)
                    ?: String(bytes, Charsets.UTF_8)
            }.trim()
            // A binary file mislabelled as text would otherwise poison the retrieval index.
            if (text.isBlank() || text.count { it == '\u0000' } > 8) return@runCatching false
            val conv = AppStore.findChat(chatId) ?: return@runCatching false
            conv.documents.add(ChatDocument(name = name.take(80), text = text.take(MAX_DOCUMENT_CHARS)))
            while (conv.documents.size > MAX_DOCUMENTS) conv.documents.removeAt(0)
            AppStore.updateChat(conv)
            true
        }.getOrDefault(false)
    }

    fun removeDocument(chatId: Long, documentId: Long) {
        val conv = AppStore.findChat(chatId) ?: return
        conv.documents.removeAll { it.id == documentId }
        AppStore.updateChat(conv)
    }

    private fun documentName(uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "document.txt"
    }

    // ---------------------------------------------------------------- memory

    fun addMemory(text: String) = AppStore.addMemory(text)

    fun deleteMemory(id: Long) = AppStore.removeMemory(id)

    fun clearMemories() = AppStore.clearMemories()

    suspend fun importAttachment(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val input = context.contentResolver.openInputStream(uri) ?: return@runCatching null
            val original = BitmapFactory.decodeStream(input)
            input.close()
            if (original == null) return@runCatching null
            val max = 1024
            val scaled = if (original.width > max || original.height > max) {
                val ratio = minOf(max.toFloat() / original.width, max.toFloat() / original.height)
                Bitmap.createScaledBitmap(original, (original.width * ratio).toInt(), (original.height * ratio).toInt(), true)
            } else original
            val dir = File(context.filesDir, "attachments").apply { mkdirs() }
            val file = File(dir, "img_${System.currentTimeMillis()}.jpg")
            file.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            file.absolutePath
        }.getOrNull()
    }

    // ---------------------------------------------------------------- downloads

    fun isInstalled(repoId: String, path: String): Boolean =
        models.value.any { it.repoId == repoId && it.fileName == path.replace('/', '_') }

    fun downloadingKey(key: String): DownloadProgress? = downloads.value[key]

    /** Pauses a download until Wi-Fi is back when the user asked for Wi-Fi only transfers. */
    private suspend fun awaitNetworkIfNeeded(key: String, label: String, total: Long) {
        if (!AppStore.settings.value.wifiOnlyDownloads) return
        if (Network.isUnmetered(context)) return
        while (!Network.isUnmetered(context)) {
            publish(key, DownloadProgress(key, label, 0, total, status = "Waiting for Wi-Fi…"))
            delay(2000)
        }
    }

    fun downloadChatModel(repoId: String, file: HfFile, specId: String? = null) {
        val key = "chat::$repoId::${file.path}"
        if (!file.path.endsWith(".task", true) && !file.path.endsWith(".litertlm", true)) {
            publish(
                key,
                DownloadProgress(key, file.path, error = "Only .task and .litertlm files can run as chat models.", status = "Failed"),
            )
            return
        }
        if (downloadJobs[key]?.isActive == true) return
        val token = AppStore.settings.value.hfToken
        downloadJobs[key] = viewModelScope.launch(Dispatchers.IO) {
            val label = file.path.substringAfterLast('/')
            val dest = File(AppStore.modelsDir, file.path.replace('/', '_'))
            activeParts.add(dest.absolutePath + ".part")
            try {
                publish(key, DownloadProgress(key, label, 0, file.size, status = "Connecting…"))
                awaitNetworkIfNeeded(key, label, file.size)
                // Curated entries carry only a size, so the Hub is asked for the published SHA-256
                // once here. Without this the multi-gigabyte one-tap downloads were unverified.
                val expectedSha = file.sha256
                    ?: HuggingFace.listFiles(repoId, token).firstOrNull { it.path == file.path }?.sha256
                val ok = Downloader.downloadFile(repoId, file.path, dest, token, expectedSha256 = expectedSha) { d, t, s ->
                    publish(key, DownloadProgress(key, label, d, if (t > 0) t else file.size, s, status = "Downloading"))
                }
                if (ok) {
                    AppStore.addModel(
                        InstalledModel(
                            id = "$repoId::${file.path}",
                            name = dest.name,
                            repoId = repoId,
                            fileName = dest.name,
                            path = dest.absolutePath,
                            kind = ModelKind.CHAT,
                            sizeBytes = dest.length(),
                            vision = Prompt.isVisionCapable(dest.name),
                        )
                    )
                    if (specId != null) AppStore.setDefaultModel("$repoId::${file.path}")
                    publish(key, DownloadProgress(key, label, dest.length(), dest.length(), 0.0, done = true, status = "Installed"))
                    delay(2000)
                    clear(key)
                } else {
                    publish(key, DownloadProgress(key, label, 0, file.size, error = "Download failed. For gated repositories add a Hugging Face token in Settings.", status = "Failed"))
                }
            } finally {
                activeParts.remove(dest.absolutePath + ".part")
            }
        }
    }

    /**
     * One-tap install for a repository from the curated list: lists the repo, picks the most useful
     * runnable file and downloads it.
     */
    fun downloadChatModelFromRepo(repoId: String) {
        val key = "repo::$repoId"
        if (downloadJobs[key]?.isActive == true) return
        downloadJobs[key] = viewModelScope.launch(Dispatchers.IO) {
            publish(key, DownloadProgress(key, repoId.substringAfterLast('/'), 0, 0, status = "Looking up files…"))
            val token = AppStore.settings.value.hfToken
            val files = HuggingFace.listFiles(repoId, token)
            val pick = files
                .filter { it.path.endsWith(".litertlm") || it.path.endsWith(".task") }
                .sortedWith(
                    compareBy<HfFile> { if (it.path.contains("web", true) || it.path.contains("npu", true)) 1 else 0 }
                        .thenBy { if (it.path.contains("gpu", true)) 1 else 0 }
                        .thenBy { it.size }
                )
                .firstOrNull()
            if (pick == null) {
                publish(key, DownloadProgress(key, repoId, 0, 0, error = "No .litertlm or .task file in this repository.", status = "Failed"))
                return@launch
            }
            clear(key)
            downloadChatModel(repoId, pick)
        }
    }

    fun cancelDownload(key: String) {
        downloadJobs[key]?.cancel()
        downloadJobs.remove(key)
        val progress = downloads.value[key]
        clear(key)
        if (progress != null) {
            // keep the .part file so a later attempt resumes where it stopped
        }
    }

    fun downloadImagePack(spec: ImageModelSpec) {
        val key = "image::${spec.repoId}"
        if (downloadJobs[key]?.isActive == true) return
        val token = AppStore.settings.value.hfToken
        downloadJobs[key] = viewModelScope.launch(Dispatchers.IO) {
            publish(key, DownloadProgress(key, spec.name, 0, 0, status = "Connecting…"))
            awaitNetworkIfNeeded(key, spec.name, spec.approxBytes)
            val listed = HuggingFace.listFiles(spec.repoId, token).associateBy { it.path }
            val missing = spec.files.filter { listed[it] == null }
            if (missing.isNotEmpty()) {
                publish(key, DownloadProgress(key, spec.name, 0, 0, error = "Repository is missing ${missing.first()}.", status = "Failed"))
                return@launch
            }
            val grandTotal = spec.files.sumOf { listed[it]?.size ?: 0L }
            publish(key, DownloadProgress(key, spec.name, 0, grandTotal, status = "Preparing…"))
            val packDir = File(AppStore.modelsDir, "sd-" + spec.id)
            var completed = 0L
            for (path in spec.files) {
                val dest = File(packDir, path)
                activeParts.add(dest.absolutePath + ".part")
                try {
                    val ok = Downloader.downloadFile(spec.repoId, path, dest, token, expectedSha256 = listed[path]?.sha256) { d, _, s ->
                        publish(
                            key,
                            DownloadProgress(
                                key, path.substringAfterLast('/'), completed + d, grandTotal, s,
                                status = path,
                            )
                        )
                    }
                    if (!ok) {
                        publish(key, DownloadProgress(key, spec.name, completed, grandTotal, error = "Download failed while fetching $path", status = "Failed"))
                        return@launch
                    }
                } finally {
                    activeParts.remove(dest.absolutePath + ".part")
                }
                completed += dest.length()
                publish(key, DownloadProgress(key, spec.name, completed, grandTotal, 0.0, status = path))
            }
            val total = packDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            AppStore.addPack(
                ImagePack(
                    id = spec.repoId,
                    name = spec.name,
                    repoId = spec.repoId,
                    dir = packDir.absolutePath,
                    sizeBytes = total,
                    specId = spec.id,
                    steps = spec.steps,
                    guidance = spec.guidance,
                    defaultSize = spec.defaultSize,
                )
            )
            publish(key, DownloadProgress(key, spec.name, total, total, 0.0, done = true, status = "Ready"))
            delay(2000)
            clear(key)
        }
    }

    fun deleteModel(id: String) {
        if (backend?.loadedModelId == id || backendModelId == id) unloadModel()
        AppStore.removeModel(id)
    }

    fun deletePack(id: String) {
        imageEngine.close()
        AppStore.removePack(id)
    }

    /** Removes `.part` files from cancelled downloads that nothing is writing to anymore. */
    fun cleanPartialDownloads(): Int {
        var freed = 0
        AppStore.modelsDir.walkTopDown().filter { it.isFile && it.name.endsWith(".part") }.forEach { file ->
            if (activeParts.any { it == file.absolutePath }) return@forEach
            freed += file.length().toInt()
            runCatching { file.delete() }
        }
        return freed
    }

    private fun publish(key: String, progress: DownloadProgress) {
        // Failed entries stay in the bus for the UI, so "is the map empty" is the wrong question:
        // after one failure a later download would never restart the foreground service.
        val hasActive = DownloadBus.active.value.values.any { it.error == null && !it.done }
        DownloadBus.publish(key, progress)
        // Promotes the process to foreground priority so a long download survives backgrounding.
        if (!hasActive) DownloadService.start(context)
    }

    private fun clear(key: String) {
        DownloadBus.clear(key)
    }

    // ---------------------------------------------------------------- images

    fun selectPack(id: String) = AppStore.selectPack(id)

    fun currentPack(): ImagePack? = AppStore.selectedPack()

    fun generateImage(
        prompt: String,
        negative: String,
        steps: Int,
        guidance: Float,
        size: Int,
        seed: Long? = null,
    ) {
        val pack = AppStore.selectedPack() ?: return
        if (imageJob != null && imageJob?.resultPath == null && imageJob?.error == null && imageJob?.cancelled != true) return
        val freeRam = availableRamBytes()
        // Weights plus activations plus the ONNX Runtime arena need well over the file size.
        if (freeRam in 1 until (pack.sizeBytes * 1.35).toLong() + 256L * 1024 * 1024) {
            imageJob = ImageJob("Failed", 0, steps, System.currentTimeMillis(), error = "This model needs about ${pack.sizeBytes / (1024 * 1024)} MB of memory but only ${freeRam / (1024 * 1024)} MB is free. Close other apps or pick a smaller model.")
            return
        }
        val usedSeed = seed ?: (System.nanoTime() and Long.MAX_VALUE)
        imageCancelled = false
        imageJob = ImageJob("Loading the diffusion model…", 0, steps, System.currentTimeMillis(), seed = usedSeed, packId = pack.id)
        viewModelScope.launch(Dispatchers.Default) {
            // The chat model is unloaded so two multi-gigabyte models never compete for RAM.
            runCatching { backend?.close() }
            backend = null
            backendModelId = null
            mainHandler.post {
                loadedModelLabel = null
                modelNote = "Chat model unloaded while rendering an image. It reloads on your next message."
            }
            val loadError = imageEngine.load(pack)
            if (loadError != null) {
                mainHandler.post { imageJob = imageJob?.copy(error = loadError, status = "Failed") }
                return@launch
            }
            val result = runCatching {
                imageEngine.generate(
                    ImageEngine.Params(prompt, negative, steps, guidance, size, usedSeed),
                    onStep = { step, total ->
                        if (imageCancelled) throw CancellationException("cancelled")
                        mainHandler.post { imageJob = imageJob?.copy(step = step, total = total, status = "Diffusing…") }
                    },
                    onStatus = { status -> mainHandler.post { imageJob = imageJob?.copy(status = status) } },
                )
            }
            if (imageCancelled) {
                mainHandler.post { imageJob = imageJob?.copy(status = "Cancelled", error = "Stopped", cancelled = true) }
                return@launch
            }
            val bitmap = result.getOrNull()
            if (bitmap == null) {
                val raw = result.exceptionOrNull()?.message ?: "Image generation failed"
                val friendly = when {
                    raw.contains("Missing Input", true) || raw.contains("external data", true) ->
                        "This model's ONNX export is incomplete (weights missing), so it cannot run. Delete the pack and try another image model."
                    raw.contains("out of memory", true) || raw.contains("RESOURCE_EXHAUSTED", true) ->
                        "Not enough memory for this model. Try 256px or a smaller model."
                    else -> raw
                }
                mainHandler.post {
                    imageJob = imageJob?.copy(error = friendly, status = "Failed")
                }
                return@launch
            }
            val path = saveGenerated(bitmap, prompt, usedSeed)
            mainHandler.post {
                imageJob = imageJob?.copy(status = "Done", step = steps, total = steps, resultPath = path)
            }
        }
    }

    fun cancelImageGeneration() {
        imageCancelled = true
        imageJob = imageJob?.copy(status = "Cancelling…")
    }

    private suspend fun saveGenerated(bitmap: Bitmap, prompt: String, seed: Long): String =
        withContext(Dispatchers.IO) {
            val file = File(AppStore.imagesDir, "img_${UUID.randomUUID().toString().take(8)}.png")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (BuildConfig.DEBUG) {
                // Debug-only: drop a copy somewhere reachable on a real device.
                // 1) App-specific external dir (always writable, no permission needed).
                runCatching {
                    val dir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES)
                        ?: context.getExternalFilesDir(null)
                    if (dir != null) {
                        dir.mkdirs()
                        val debugFile = File(dir, "HeyChats-debug.png")
                        debugFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                        android.util.Log.d("HeyChats", "Debug image saved to ${debugFile.absolutePath}")
                    }
                }
                // 2) Public Pictures via MediaStore (visible in gallery, survives uninstall).
                runCatching {
                    val values = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "HeyChats-debug.png")
                        put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                            put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/HeyChats")
                            put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
                        }
                    }
                    val uri = context.contentResolver.insert(
                        android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
                    )
                    if (uri != null) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                        }
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                            values.clear()
                            values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
                            context.contentResolver.update(uri, values, null, null)
                        }
                        android.util.Log.d("HeyChats", "Debug image published to MediaStore: $uri")
                    }
                }
            }
            AppStore.addImage(
                GeneratedImage(
                    id = nextId().toString(),
                    prompt = prompt,
                    path = file.absolutePath,
                    width = bitmap.width,
                    height = bitmap.height,
                    seed = seed,
                )
            )
            file.absolutePath
        }

    fun dismissImageJob() {
        imageJob = null
    }

    /** Free RAM the system says is available for a new large allocation. */
    private fun availableRamBytes(): Long {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.availMem
    }

    fun deleteGenerated(id: String) = AppStore.removeImage(id)

    // ---------------------------------------------------------------- settings

    fun updateSettings(block: (AppSettings) -> AppSettings) = AppStore.updateSettings(block)

    override fun onCleared() {
        runCatching { backend?.close() }
        imageEngine.close()
        super.onCleared()
    }

    companion object {
        val IMAGE_FILES get() = ImageModels.all.first().files
        private const val MAX_DOCUMENTS = 5
        private const val MAX_DOCUMENT_CHARS = 60_000
    }
}
