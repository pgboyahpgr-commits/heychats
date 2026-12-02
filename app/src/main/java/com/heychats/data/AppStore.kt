package com.heychats.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

/**
 * File backed store for chats, downloaded models, image packs, generated images and settings.
 * Everything lives under filesDir so it is owned by the app and needs no permissions.
 *
 * Writes go through a temp file + rename so a crash or process kill mid-write can never truncate
 * the live JSON file. A file that fails to parse is kept as `<name>.corrupt` instead of silently
 * wiping user data.
 */
object AppStore {

    private lateinit var appContext: Context
    private lateinit var root: File
    private val io = Executors.newSingleThreadExecutor()
    private var initialized = false

    val chats = MutableStateFlow<List<Conversation>>(emptyList())
    val models = MutableStateFlow<List<InstalledModel>>(emptyList())
    val imagePacks = MutableStateFlow<List<ImagePack>>(emptyList())
    val gallery = MutableStateFlow<List<GeneratedImage>>(emptyList())
    val memories = MutableStateFlow<List<MemoryFact>>(emptyList())
    val settings = MutableStateFlow(AppSettings())

    fun init(context: Context) {
        if (initialized) return
        appContext = context.applicationContext
        root = File(appContext.filesDir, "store").apply { mkdirs() }
        chats.value = loadChats()
        models.value = loadModels()
        imagePacks.value = loadPacks()
        gallery.value = loadGallery()
        memories.value = loadMemories()
        settings.value = loadSettings()
        initialized = true
    }

    val modelsDir: File get() = File(appContext.filesDir, "models").apply { mkdirs() }
    val imagesDir: File get() = File(appContext.filesDir, "generated").apply { mkdirs() }

    // ---------- settings ----------

    fun updateSettings(block: (AppSettings) -> AppSettings) {
        val updated = block(settings.value)
        settings.value = updated
        write("settings.json", updated.toJson().toString())
    }

    // ---------- chats ----------

    fun newConversation(): Conversation {
        val conv = Conversation()
        chats.value = listOf(conv) + chats.value
        persistChats()
        return conv
    }

    fun findChat(id: Long): Conversation? = chats.value.firstOrNull { it.id == id }

    fun updateChat(conv: Conversation) {
        conv.updatedAt = System.currentTimeMillis()
        val existing = chats.value.toMutableList()
        val idx = existing.indexOfFirst { it.id == conv.id }
        if (idx >= 0) existing[idx] = conv else existing.add(0, conv)
        chats.value = existing.sortedByDescending { it.updatedAt }
        persistChats()
    }

    fun deleteChat(id: Long) {
        chats.value = chats.value.filterNot { it.id == id }
        persistChats()
    }

    fun clearAllChats() {
        chats.value = emptyList()
        persistChats()
    }

    // ---------- models ----------

    fun addModel(model: InstalledModel) {
        models.value = models.value.filterNot { it.id == model.id } + model
        if (settings.value.defaultChatModelId == null && model.kind == ModelKind.CHAT) {
            updateSettings { it.copy(defaultChatModelId = model.id) }
        }
        persistModels()
    }

    fun removeModel(id: String) {
        val model = models.value.firstOrNull { it.id == id } ?: return
        deleteFileAndPart(File(model.path))
        models.value = models.value.filterNot { it.id == id }
        if (settings.value.defaultChatModelId == id) {
            updateSettings { it.copy(defaultChatModelId = models.value.firstOrNull { it.kind == ModelKind.CHAT }?.id) }
        }
        persistModels()
    }

    /** Deletes a model file plus any `.part` resume file left behind by a cancelled download. */
    fun deleteFileAndPart(file: File) {
        runCatching { file.delete() }
        runCatching { File(file.absolutePath + ".part").delete() }
    }

    fun setDefaultModel(id: String) = updateSettings { it.copy(defaultChatModelId = id) }

    fun defaultModel(): InstalledModel? {
        val id = settings.value.defaultChatModelId
        return models.value.firstOrNull { it.id == id && it.kind == ModelKind.CHAT }
            ?: models.value.firstOrNull { it.kind == ModelKind.CHAT }
    }

    // ---------- image packs ----------

    fun addPack(pack: ImagePack) {
        imagePacks.value = imagePacks.value.filterNot { it.id == pack.id } + pack
        if (imagePacks.value.none { it.id == settings.value.selectedImagePackId }) {
            updateSettings { it.copy(selectedImagePackId = pack.id) }
        }
        persistPacks()
    }

    fun removePack(id: String) {
        val pack = imagePacks.value.firstOrNull { it.id == id } ?: return
        runCatching { File(pack.dir).deleteRecursively() }
        imagePacks.value = imagePacks.value.filterNot { it.id == id }
        if (settings.value.selectedImagePackId == id) {
            updateSettings { it.copy(selectedImagePackId = imagePacks.value.firstOrNull()?.id) }
        }
        persistPacks()
    }

    fun selectPack(id: String) = updateSettings { it.copy(selectedImagePackId = id) }

    fun selectedPack(): ImagePack? {
        val id = settings.value.selectedImagePackId
        return imagePacks.value.firstOrNull { it.id == id } ?: imagePacks.value.firstOrNull()
    }

    // ---------- gallery ----------

    fun addImage(image: GeneratedImage) {
        gallery.value = listOf(image) + gallery.value
        persistGallery()
    }

    fun removeImage(id: String) {
        val img = gallery.value.firstOrNull { it.id == id } ?: return
        runCatching { File(img.path).delete() }
        gallery.value = gallery.value.filterNot { it.id == id }
        persistGallery()
    }

    // ---------- memory ----------

    /**
     * Saves a lasting fact. Duplicates (case-insensitive) are ignored, and the list is capped so a
     * chatty model cannot fill the prompt with old memories.
     */
    fun addMemory(text: String): Boolean {
        val fact = text.trim().trim('"', '“', '”').take(300)
        if (fact.isBlank()) return false
        val existing = memories.value
        if (existing.any { it.text.equals(fact, ignoreCase = true) }) return false
        memories.value = (existing + MemoryFact(text = fact)).takeLast(MAX_MEMORIES)
        persistMemories()
        return true
    }

    fun removeMemory(id: Long) {
        memories.value = memories.value.filterNot { it.id == id }
        persistMemories()
    }

    fun clearMemories() {
        memories.value = emptyList()
        persistMemories()
    }

    // ---------- persistence ----------

    private fun write(name: String, content: String) {
        io.execute {
            runCatching {
                val target = File(root, name)
                val temp = File(root, "$name.tmp")
                FileOutputStream(temp).use { out ->
                    out.write(content.toByteArray())
                    out.flush()
                    out.fd.sync()
                }
                if (!temp.renameTo(target)) {
                    // Windows-style filesystems refuse to rename over an existing file.
                    target.delete()
                    if (!temp.renameTo(target)) {
                        target.writeText(content)
                        temp.delete()
                    }
                }
            }.onFailure { Log.e("AppStore", "could not write $name", it) }
        }
    }

    private fun read(name: String): String? {
        val f = File(root, name)
        return if (f.exists()) runCatching { f.readText() }.getOrNull() else null
    }

    /** Keeps an unreadable file around for recovery instead of overwriting it. */
    private fun quarantine(name: String) {
        runCatching {
            val f = File(root, name)
            if (f.exists()) f.copyTo(File(root, "$name.corrupt"), overwrite = true)
        }
    }

    private fun persistChats() = write("chats.json", JSONArray().also { arr ->
        chats.value.forEach { arr.put(it.toJson()) }
    }.toString())

    private fun persistModels() = write("models.json", JSONArray().also { arr ->
        models.value.forEach { arr.put(it.toJson()) }
    }.toString())

    private fun persistPacks() = write("packs.json", JSONArray().also { arr ->
        imagePacks.value.forEach { arr.put(it.toJson()) }
    }.toString())

    private fun persistGallery() = write("gallery.json", JSONArray().also { arr ->
        gallery.value.forEach { arr.put(it.toJson()) }
    }.toString())

    private fun persistMemories() = write("memories.json", JSONArray().also { arr ->
        memories.value.forEach { arr.put(it.toJson()) }
    }.toString())

    private inline fun <T> loadFile(name: String, parse: (String) -> List<T>): List<T> {
        val text = read(name) ?: return emptyList()
        return runCatching { parse(text) }.getOrElse {
            Log.e("AppStore", "could not parse $name", it)
            quarantine(name)
            emptyList()
        }
    }

    private fun loadChats(): List<Conversation> = loadFile("chats.json") { text ->
        val arr = JSONArray(text)
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .map { Conversation.fromJson(it) }
            // A chat may hold only attached documents; it would otherwise vanish on restart.
            .filter { it.messages.isNotEmpty() || it.documents.isNotEmpty() }
            .sortedByDescending { it.updatedAt }
    }

    private fun loadModels(): List<InstalledModel> = loadFile("models.json") { text ->
        val arr = JSONArray(text)
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .map { InstalledModel.fromJson(it) }
            .filter { File(it.path).exists() }
    }

    private fun loadPacks(): List<ImagePack> = loadFile("packs.json") { text ->
        val arr = JSONArray(text)
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .map { ImagePack.fromJson(it) }
            .filter { File(it.dir).exists() }
    }

    private fun loadGallery(): List<GeneratedImage> = loadFile("gallery.json") { text ->
        val arr = JSONArray(text)
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .map { GeneratedImage.fromJson(it) }
            .filter { File(it.path).exists() }
    }

    private fun loadMemories(): List<MemoryFact> = loadFile("memories.json") { text ->
        val arr = JSONArray(text)
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .map { MemoryFact.fromJson(it) }
            .filter { it.text.isNotBlank() }
    }

    private fun loadSettings(): AppSettings = runCatching {
        val text = read("settings.json") ?: return AppSettings()
        AppSettings.fromJson(JSONObject(text))
    }.getOrDefault(AppSettings())

    private const val MAX_MEMORIES = 100
}
