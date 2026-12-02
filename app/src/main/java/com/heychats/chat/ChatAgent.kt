package com.heychats.chat

import android.util.Log
import com.heychats.data.AppSettings
import com.heychats.data.AppStore
import com.heychats.data.ChatDocument
import com.heychats.data.ChatMessage
import com.heychats.data.ChatSource
import com.heychats.data.ChatStep
import com.heychats.data.InstalledModel
import com.heychats.llm.ChatBackend
import com.heychats.llm.Prompt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Runs one assistant turn: an optional first search, a bounded tool loop, and a self-review pass.
 *
 * The loop is how "reprompting" works here: the model answers, and if that answer is a tool request
 * the agent executes it, appends the observation and asks the model again — up to [MAX_TOOL_ROUNDS]
 * times — before accepting a final answer.
 */
class ChatAgent(
    private val backend: ChatBackend,
    private val model: InstalledModel,
) {

    data class Outcome(
        val text: String,
        val thinking: String?,
        val steps: List<ChatStep>,
        val sources: List<ChatSource>,
        val tps: Double,
        val error: String? = null,
    )

    interface Listener {
        fun onStatus(text: String) {}
        fun onToken(text: String) {}
        fun onStep(step: ChatStep) {}
        fun onSources(sources: List<ChatSource>) {}
        /** Called when streamed text should be discarded (a tool round turned out to be a call). */
        fun onResetAnswer() {}
    }

    private data class Generation(val text: String, val tps: Double, val error: String?)

    suspend fun run(
        history: List<ChatMessage>,
        userText: String,
        imagePath: String?,
        settings: AppSettings,
        listener: Listener,
        /** Documents attached to this chat; only the relevant excerpts are sent to the model. */
        documents: List<ChatDocument> = emptyList(),
    ): Outcome {
        // Scoring up to five 60k-character documents must not run on the main thread.
        val docContext = if (documents.isEmpty()) "" else withContext(Dispatchers.Default) {
            Documents.retrieve(documents, userText)
        }
        val memories = if (settings.memoryEnabled) AppStore.memories.value.takeLast(12) else emptyList()
        val systemPrompt = buildString {
            append(settings.systemPrompt.trim())
            // The profile is static context, not a remembered fact, so it applies even when
            // long-term memory is switched off.
            if (settings.userProfile.isNotBlank()) {
                append("\n\nAbout the user: ").append(settings.userProfile.trim())
            }
            if (memories.isNotEmpty()) {
                append("\n\nLong-term memory (facts the user asked you to keep):")
                memories.forEach { append("\n- ").append(it.text) }
            }
            if (settings.memoryEnabled) {
                append("\nTo remember a lasting fact about the user, reply with one line: ")
                append("REMEMBER: <fact>. It is saved on this device only.")
            }
            if (docContext.isNotBlank()) {
                append("\n\nExcerpts from documents the user attached. Use them when relevant, cite the document name, and never invent content.\n")
                append(docContext)
            }
            append("\n\n")
            if (settings.deepThink) {
                append("Think before answering. Put your private reasoning inside <thinking>…</thinking> ")
                append("and then write the final answer outside it. Keep the reasoning under 120 words. ")
            }
            append("Be accurate. Never repeat an <observation> block or include tags in your answer. ")
            append("If you are unsure, say so.")
            if (settings.webSearch) append("\n\n").append(Tools.instructions(true))
        }

        val working = history.toMutableList()
        val steps = mutableListOf<ChatStep>()
        val sources = LinkedHashMap<String, ChatSource>()
        val searched = HashSet<String>()

        fun record(outcome: ToolOutcome) {
            val step = ChatStep(outcome.label, outcome.detail)
            steps += step
            listener.onStep(step)
            outcome.sources.forEach { source ->
                if (source.url.isNotBlank()) {
                    sources.putIfAbsent(source.url, ChatSource(source.title.ifBlank { source.url }, source.url))
                }
            }
            if (sources.isNotEmpty()) listener.onSources(sources.values.toList())
        }

        if (docContext.isNotBlank()) {
            val step = ChatStep(
                "Read your documents",
                documents.map { it.name }.distinct().take(3).joinToString(", "),
            )
            steps += step
            listener.onStep(step)
        }

        backend.beginTurn(history.dropLast(1), systemPrompt, settings)

        var observation: String? = null
        var finalText = ""
        var finalThinking: String? = null
        var tps = 0.0
        var usedTools = false

        // Small models rarely decide to call a tool, so do the obvious search up front instead of
        // letting them guess at facts that change weekly.
        if (settings.webSearch && imagePath == null && needsLiveSearch(userText)) {
            listener.onStatus("Searching the web…")
            val query = searchQuery(userText)
            val outcome = searchOnce(query)
            searched += query.lowercase()
            usedTools = true
            record(outcome)
            observation = outcome.observation
            working += ChatMessage(
                role = "user",
                text = "<observation>${outcome.observation.take(1600)}</observation>\n\n" +
                    "The block above is raw search output, not an answer. Answer the question in at most " +
                    "3 sentences using those facts and name the source domain.",
            )
        }

        for (round in 0..MAX_TOOL_ROUNDS) {
            listener.onStatus(
                when {
                    round == 0 && observation != null -> "Reading results…"
                    round == 0 -> "Thinking…"
                    else -> "Reading results…"
                }
            )
            val prompt = when {
                backend.fullPrompt -> Prompt.build(
                    model = model,
                    messages = working,
                    systemPrompt = systemPrompt,
                    applyTemplate = settings.applyChatTemplate && !Prompt.templatesInternally(model.fileName),
                    contextBudget = settings.contextBudget,
                )
                round == 0 && observation == null -> userText
                round == 0 -> autoSearchPrompt(userText, observation)
                else -> observation ?: userText
            }

            val generation = generateOnce(
                prompt = prompt,
                imagePath = if (round == 0) imagePath else null,
                settings = settings,
                listener = listener,
            )
            if (generation.error != null) {
                return Outcome(generation.text, null, steps, sources.values.toList(), 0.0, generation.error)
            }

            val raw = generation.text
            var request = if (settings.webSearch) Tools.parse(raw) else null
            // A model that writes its own <search_results> is asking for a search, badly.
            if (request == null && settings.webSearch && round < MAX_TOOL_ROUNDS && fakedResults(raw)) {
                request = ToolRequest(Tools.WEB_SEARCH, JSONObject().put("query", userText.take(240)))
            }
            // Never let the model open a URL it invented: only pages from real search results.
            if (request?.name == Tools.READ_PAGE) {
                val url = request.args.optString("url").trim()
                if (!sources.keys.any { it == url }) {
                    listener.onResetAnswer()
                    working += ChatMessage(role = "assistant", text = raw)
                    working += ChatMessage(
                        role = "user",
                        text = "<observation>That URL was not in the search results, so it cannot be opened. " +
                            "Answer using the results you were given, or SEARCH for something else.</observation>",
                    )
                    observation = "That page does not exist. Answer from the search results you already have."
                    continue
                }
            }
            if (request != null && round < MAX_TOOL_ROUNDS) {
                val queryKey = (request.args.optString("query") + request.args.optString("url")).lowercase()
                if (queryKey in searched) {
                    // Already looked this up; another round would loop. Answer with what we have.
                    listener.onResetAnswer()
                    val cleaned = cleanAnswer(raw)
                    val (clean, thinking) = splitThinking(cleaned)
                    finalText = visible(clean, cleaned)
                    finalThinking = thinking
                    tps = generation.tps
                    break
                }
                searched += queryKey
                usedTools = true
                listener.onResetAnswer()
                listener.onStatus(if (request.name == Tools.WEB_SEARCH) "Searching the web…" else "Opening page…")
                val outcome = runCatching { Tools.execute(request) }
                    .getOrElse {
                        ToolOutcome("Tool failed", it.message ?: "", "The tool failed. Answer without it.", emptyList())
                    }
                record(outcome)
                observation = outcome.observation
                working += ChatMessage(role = "assistant", text = raw)
                working += ChatMessage(role = "user", text = "<observation>${outcome.observation}</observation>")
                continue
            }

            val cleaned = cleanAnswer(raw)
            val (clean, thinking) = splitThinking(cleaned)
            finalText = visible(clean, cleaned)
            finalThinking = thinking
            tps = generation.tps
            break
        }

        // Reviewing a two-word answer just gives a tiny model another chance to go wrong.
        if (settings.selfReview && usedTools && finalText.length >= 80) {
            listener.onStatus("Reviewing the answer…")
            val reviewInstruction =
                "Rewrite your last answer, fixing factual errors and keeping the source links. " +
                    "Reply with the answer only, with no search tags."
            val reviewPrompt = if (backend.fullPrompt) {
                val withAnswer = working + ChatMessage(role = "assistant", text = finalText)
                Prompt.build(
                    model = model,
                    messages = withAnswer + ChatMessage(role = "user", text = reviewInstruction),
                    systemPrompt = systemPrompt,
                    applyTemplate = settings.applyChatTemplate && !Prompt.templatesInternally(model.fileName),
                    contextBudget = settings.contextBudget,
                )
            } else {
                // Hand the draft back explicitly; otherwise a small model just continues the
                // previous message (the observation) and copies it verbatim.
                reviewInstruction +
                    "\n\nYour draft:\n\"\"\"\n" + finalText.take(1800) + "\n\"\"\"\n\nRewritten answer:"
            }
            val reviewed = generateOnce(reviewPrompt, null, settings, listener)
            if (reviewed.error == null && reviewed.text.isNotBlank()) {
                val (clean, thinking) = splitThinking(cleanAnswer(reviewed.text))
                // Tiny models like to echo the instruction or answer with a fragment; keep the
                // original answer in those cases rather than shipping something worse.
                val echoedInstruction = clean.startsWith("Rewrite your last answer", true) ||
                    clean.contains("keeping the source links", true) ||
                    clean.contains("<observation>", true) ||
                    clean.contains("Search results for", true)
                val tooShort = clean.length < (finalText.length / 3).coerceAtLeast(24)
                if (clean.isNotBlank() && !echoedInstruction && !tooShort) {
                    finalText = clean
                    finalThinking = thinking ?: finalThinking
                    if (reviewed.tps > 0) tps = reviewed.tps
                    listener.onResetAnswer()
                    listener.onToken(clean)
                }
            }
        }

        // A 0.6B model sometimes parrots the instructions instead of answering. One plain retry —
        // no tools, no reasoning block — fixes the common case without another search round.
        if ((finalText == EMPTY_ANSWER || echoesInstructions(finalText)) && !usedTools && imagePath == null) {
            listener.onStatus("Answering…")
            val plainPrompt = settings.systemPrompt.trim()
            backend.beginTurn(history.dropLast(1), plainPrompt, settings)
            val retryPrompt = if (backend.fullPrompt) {
                Prompt.build(
                    model = model,
                    messages = working,
                    systemPrompt = plainPrompt,
                    applyTemplate = settings.applyChatTemplate && !Prompt.templatesInternally(model.fileName),
                    contextBudget = settings.contextBudget,
                )
            } else {
                userText
            }
            val retry = generateOnce(retryPrompt, null, settings, listener)
            if (retry.error == null) {
                val cleaned = cleanAnswer(retry.text)
                val (clean, thinking) = splitThinking(cleaned)
                val candidate = visible(clean, cleaned)
                if (candidate != EMPTY_ANSWER && !echoesInstructions(candidate)) {
                    finalText = candidate
                    finalThinking = thinking ?: finalThinking
                    if (retry.tps > 0) tps = retry.tps
                    listener.onResetAnswer()
                    listener.onToken(candidate)
                }
            }
        }

        // A REMEMBER line is an instruction to the app, not something the user should read.
        val (answerWithoutFacts, newFacts) = splitMemories(finalText)
        if (newFacts.isNotEmpty()) {
            newFacts.forEach { fact ->
                if (AppStore.addMemory(fact)) {
                    val step = ChatStep("Remembered", fact.take(60))
                    steps += step
                    listener.onStep(step)
                }
            }
            finalText = answerWithoutFacts
            listener.onResetAnswer()
            listener.onToken(answerWithoutFacts)
        }

        return Outcome(
            text = finalText,
            thinking = finalThinking,
            steps = steps,
            sources = sources.values.toList(),
            tps = tps,
            error = null,
        )
    }

    private suspend fun searchOnce(query: String): ToolOutcome =
        runCatching {
            Tools.execute(ToolRequest(Tools.WEB_SEARCH, JSONObject().put("query", query.take(240))))
        }.getOrElse {
            Log.e("ChatAgent", "search failed", it)
            ToolOutcome("Search failed", it.message ?: "", "Search is unavailable. Answer from what you know and say you could not check.", emptyList())
        }

    private suspend fun generateOnce(
        prompt: String,
        imagePath: String?,
        settings: AppSettings,
        listener: Listener,
    ): Generation = suspendCancellableCoroutine { continuation ->
        val resumed = AtomicBoolean(false)
        val builder = StringBuilder()
        fun finish(result: Generation) {
            if (resumed.compareAndSet(false, true) && continuation.isActive) continuation.resume(result)
        }
        try {
            backend.generate(
                prompt = prompt,
                imagePath = imagePath,
                settings = settings,
                onToken = { token ->
                    builder.append(token)
                    listener.onToken(token)
                },
                onError = { error -> finish(Generation(builder.toString(), 0.0, error)) },
                onFinished = { full, tps ->
                    finish(Generation(full.ifBlank { builder.toString() }, tps, null))
                },
            )
        } catch (t: Throwable) {
            Log.e("ChatAgent", "generate failed", t)
            finish(Generation(builder.toString(), 0.0, t.message ?: "Generation failed"))
        }
        continuation.invokeOnCancellation { backend.cancel() }
    }

    companion object {
        const val MAX_TOOL_ROUNDS = 5

        private val LIVE_HINTS = listOf(
            "latest", "newest", "current", "today", "tonight", "yesterday", "news", "release",
            "released", "version", "price", "cost", "weather", "score", "who is", "who won",
            "when did", "when is", "2025", "2026", "2027", "trending", "update", "stock",
            "how much", "how many", "population", "recent",
        )

        private val CREATIVE_STARTS = listOf(
            "write", "poem", "story", "joke", "translate", "summarise", "summarize", "explain",
            "code", "function", "recipe", "imagine", "list", "give me", "make",
        )

        /** True when the question clearly depends on facts that change and a search will help. */
        fun needsLiveSearch(text: String): Boolean {
            val t = text.lowercase().trim()
            if (t.length < 10) return false
            if (t.contains("search the web") || t.contains("search online") || t.contains("look it up") || t.contains("look up")) return true
            if (CREATIVE_STARTS.any { t.startsWith(it) }) return false
            return LIVE_HINTS.any { t.contains(it) }
        }

        /** Turns "Latest Android version? Search the web." into a clean query for the engines. */
        fun searchQuery(text: String): String {
            var query = text
            query = Regex("(?i)\\b(search|look up|look it up)\\s+(the\\s+)?(web|online|google)\\b").replace(query, " ")
            query = Regex("(?i)\\b(if you need (it|to)|please|for me|thanks)\\b").replace(query, " ")
            query = Regex("\\s+").replace(query, " ").trim().trim('?', '.', '!', ',', ' ')
            return query.ifBlank { text.trim() }.take(150)
        }

        /** Question first, data clearly marked, then an instruction — easiest for small models. */
        private fun autoSearchPrompt(userText: String, observation: String?): String = buildString {
            append(userText.trim()).append("\n\n")
            append("<observation>\n")
            append(observation.orEmpty().take(1600))
            append("\n</observation>\n\n")
            append("The block above is raw search output, not an answer. Write a direct answer of at most 3 sentences ")
            append("to the question at the top, using those facts and naming the source domain. ")
            append("Do not repeat the search output or the tags.")
        }

        private fun fakedResults(raw: String): Boolean =
            !raw.contains("<tool>") && (raw.contains("<search_results>", true) || raw.contains("</search_results>", true))

        /**
         * What the user actually sees. A small model sometimes replies with nothing but tool syntax;
         * showing that raw string (as this used to) leaked `<observation>` blocks and made-up URLs
         * into the chat.
         */
        fun visible(clean: String, cleanedRaw: String): String {
            if (clean.isNotBlank()) return clean
            val stripped = cleanedRaw
                .replace(Regex("<[^>]{1,80}>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            return stripped.ifBlank { EMPTY_ANSWER }
        }

        const val EMPTY_ANSWER =
            "I couldn't get a usable answer from this model. Try sending the message again, or pick a larger model in Models."

        /** Distinctive phrases from our own instructions, used to spot an answer that is really an echo. */
        private val INSTRUCTION_MARKERS = listOf(
            "you are heychats",
            "to search, reply with one line",
            "the app performs the search",
            "never write search results yourself",
            "put your private reasoning",
            "be accurate. never repeat",
            "if you are unsure, say so",
        )

        fun echoesInstructions(answer: String): Boolean {
            val lower = answer.lowercase()
            if (lower.length < 40) return false
            return INSTRUCTION_MARKERS.any { lower.contains(it) }
        }

        /** Removes tool syntax and invented result blocks that leaked into the visible answer. */
        fun cleanAnswer(raw: String): String {
            var text = raw
            text = Regex("<search_results>.*?</search_results>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .replace(text, "")
            // Observations are input, never part of what the user should read.
            text = Regex("<observation>.*?</observation>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .replace(text, "")
            text = Regex("</?observation>", RegexOption.IGNORE_CASE).replace(text, "")
            text = Regex("(?im)^[ \\t]*(SEARCH|OPEN)\\s*[:：].*$").replace(text, "")
            // Tool hints the model tacked onto the end of a sentence, e.g. "… Open: https://…".
            text = Regex("(?i)\\s*\\b(SEARCH|OPEN)\\s*[:：]\\s*(https?://)?\\S+").replace(text, "")
            text = Regex("</?search_results>", RegexOption.IGNORE_CASE).replace(text, "")
            text = Regex("(?i)^answer\\s*:\\s*").replace(text, "")
            return text.trim()
        }

        /**
         * Pulls `REMEMBER: …` lines out of an answer. They become on-device memories and are
         * removed from what the user sees.
         */
        fun splitMemories(text: String): Pair<String, List<String>> {
            val regex = Regex("(?im)^[ \\t]*REMEMBER\\s*[:：]\\s*(.+)$")
            val facts = regex.findAll(text)
                .map { it.groupValues[1].trim().trim('"', '“', '”') }
                .filter { it.isNotBlank() }
                .toList()
            return regex.replace(text, "").trim() to facts
        }

        /** Splits a `<thinking>` block out of the model output. */
        fun splitThinking(raw: String): Pair<String, String?> {
            val match = Regex("<thinking>(.*?)</thinking>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .find(raw)
            if (match == null) {
                return raw.trim() to null
            }
            val thinking = match.groupValues[1].trim()
            val clean = raw.replace(match.value, "").trim()
            return clean.ifBlank { raw.substringAfter("</thinking>").trim() } to thinking.ifBlank { null }
        }
    }
}
