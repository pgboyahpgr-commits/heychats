package com.heychats.chat

import com.heychats.web.SearchResult
import com.heychats.web.WebSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class ToolRequest(val name: String, val args: JSONObject)

data class ToolOutcome(
    val label: String,
    val detail: String,
    /** Text handed back to the model as an observation. */
    val observation: String,
    val sources: List<SearchResult>,
)

/**
 * Prompt-driven tools. MediaPipe's LLM API has no function calling, so the model is asked to emit
 *
 *     <tool>{"name":"web_search","args":{"query":"..."}}</tool>
 *
 * and the agent executes it, feeds the result back and asks again. This works identically on both
 * runtimes and degrades gracefully: text without a valid tool block is just an answer.
 */
object Tools {

    const val WEB_SEARCH = "web_search"
    const val READ_PAGE = "read_page"

    /** Appended to the system prompt when web access is enabled. */
    fun instructions(webSearch: Boolean): String {
        if (!webSearch) return ""
        return """
            You have live web access through this app. When a question needs current facts
            (news, versions, prices, dates, people, releases) do not guess: search.

            To search, reply with one line and nothing else, for example:
            SEARCH: latest Android version

            The app performs the search and sends the real results back in an <observation> block.
            Then answer the user and cite the result URLs.
            To read one page from those results in full, reply with its exact URL:
            OPEN: https://the-url-from-the-results

            Rules:
            - One SEARCH or OPEN per message, at most three in a conversation turn.
            - Never write search results yourself and never output <search_results> tags.
            - Only the app can provide results; anything you invent is wrong.
            - If you already know the answer, answer directly without searching.
        """.trimIndent()
    }

    fun parse(text: String): ToolRequest? {
        // The compact protocol small models can actually follow.
        Regex("(?im)^\\s*SEARCH\\s*[:：]\\s*(.+)$").find(text)?.let { match ->
            val query = match.groupValues[1].trim().trim('"', '“', '”', '\'').take(300)
            if (query.isNotBlank()) return ToolRequest(WEB_SEARCH, JSONObject().put("query", query))
        }
        Regex("(?im)^\\s*OPEN\\s*[:：]\\s*(https?://\\S+)").find(text)?.let { match ->
            return ToolRequest(READ_PAGE, JSONObject().put("url", match.groupValues[1].trim()))
        }

        val candidates = buildList {
            Regex("<tool>(.*?)</tool>", RegexOption.DOT_MATCHES_ALL).findAll(text).forEach { add(it.groupValues[1]) }
            Regex("```(?:tool|json)\\s*(\\{.*?\\})\\s*```", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .findAll(text).forEach { add(it.groupValues[1]) }
        }
        for (raw in candidates.asReversed()) {
            val json = runCatching { JSONObject(raw.trim()) }.getOrNull() ?: continue
            val name = json.optString("name").ifBlank { json.optString("tool") }
            if (name != WEB_SEARCH && name != READ_PAGE) continue
            val args = json.optJSONObject("args") ?: json.optJSONObject("arguments") ?: JSONObject()
            return ToolRequest(name, args)
        }
        return null
    }

    suspend fun execute(request: ToolRequest): ToolOutcome = withContext(Dispatchers.IO) {
        when (request.name) {
            WEB_SEARCH -> {
                val query = request.args.optString("query").ifBlank { request.args.optString("q") }.trim()
                if (query.isEmpty()) {
                    ToolOutcome("Search", "empty query", "The search query was empty. Ask the user what to look up.", emptyList())
                } else {
                    // Four results is plenty for a phone-sized model, and shorter snippets leave
                    // less raw text for it to copy instead of answering.
                    val results = WebSearch.search(query, 4)
                    if (results.isEmpty()) {
                        ToolOutcome(
                            label = "Searched the web",
                            detail = query,
                            observation = "No results for \"$query\". The network may be blocked; answer from what you know and say you could not check.",
                            sources = emptyList(),
                        )
                    } else {
                        val observation = buildString {
                            append("Search results for \"").append(query).append("\":\n")
                            results.forEachIndexed { index, result ->
                                append(index + 1).append(". ").append(result.title).append("\n")
                                append("   ").append(result.url).append("\n")
                                if (result.snippet.isNotBlank()) append("   ").append(result.snippet.take(200)).append("\n")
                            }
                            append("\nAnswer the user's question using these results and cite the URLs you used.")
                        }
                        ToolOutcome("Searched the web", query, observation, results)
                    }
                }
            }
            READ_PAGE -> {
                val url = request.args.optString("url").trim()
                if (url.isEmpty() || !WebSearch.isSafeUrl(url)) {
                    ToolOutcome("Opened a page", url, "That URL cannot be opened. Use an https result link.", emptyList())
                } else {
                    val page = WebSearch.fetchPage(url, 3000)
                    if (page == null) {
                        ToolOutcome("Opened a page", url, "The page could not be read: $url", emptyList())
                    } else {
                        ToolOutcome(
                            "Read a page",
                            url,
                            "Content of $url:\n$page\n\nUse it to answer, and cite $url.",
                            listOf(SearchResult(url.substringAfterLast('/').ifBlank { url }, url, "", "Page")),
                        )
                    }
                }
            }
            else -> ToolOutcome("Tool", request.name, "Unknown tool.", emptyList())
        }
    }
}
