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
    const val READ_PDF = "read_pdf"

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

            To extract the text of a PDF document, reply with its exact URL:
            READ_PDF: https://the-url-to-the.pdf
            (Use this for PDF links instead of OPEN, which cannot read binary PDFs.)

            Rules:
            - One SEARCH or OPEN per message, at most five in a conversation turn.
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
        Regex("(?im)^\\s*(?:READ_PDF|PDF)\\s*[:：]\\s*(https?://\\S+)").find(text)?.let { match ->
            return ToolRequest(READ_PDF, JSONObject().put("url", match.groupValues[1].trim()))
        }

        val candidates = buildList {
            Regex("<tool>(.*?)</tool>", RegexOption.DOT_MATCHES_ALL).findAll(text).forEach { add(it.groupValues[1]) }
            Regex("```(?:tool|json)\\s*(\\{.*?\\})\\s*```", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .findAll(text).forEach { add(it.groupValues[1]) }
        }
        for (raw in candidates.asReversed()) {
            val json = runCatching { JSONObject(raw.trim()) }.getOrNull() ?: continue
            val name = json.optString("name").ifBlank { json.optString("tool") }
            if (name != WEB_SEARCH && name != READ_PAGE && name != READ_PDF) continue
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
                    val count = request.args.optInt("count", 12).coerceIn(1, 99)
                    val results = WebSearch.search(query, count)
                    if (results.isEmpty()) {
                        ToolOutcome(
                            label = "Searched the web",
                            detail = query,
                            observation = "No results for \"$query\". The network may be blocked; answer from what you know and say you could not check.",
                            sources = emptyList(),
                        )
                    } else {
                        // Keep the observation small enough for a phone-sized model even when the
                        // caller asked for many results: list as many as fit in ~1600 chars, then note
                        // how many were dropped.
                        val observation = buildString {
                            append("Search results for \"").append(query).append("\" (").append(results.size).append("):\n")
                            var used = length
                            var shown = 0
                            for (index in results.indices) {
                                val result = results[index]
                                val entry = buildString {
                                    append(index + 1).append(". ").append(result.title).append("\n")
                                    append("   ").append(result.url).append("\n")
                                    if (result.snippet.isNotBlank()) append("   ").append(result.snippet.take(120)).append("\n")
                                }
                                if (used + entry.length > 1600 && shown > 0) break
                                append(entry)
                                used += entry.length
                                shown++
                            }
                            if (shown < results.size) {
                                append("… ").append(results.size - shown).append(" more results omitted.\n")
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
                    val limit = request.args.optInt("limit", 4000).coerceIn(500, 8000)
                    val page = WebSearch.fetchPage(url, limit)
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
            READ_PDF -> {
                val url = request.args.optString("url").trim()
                if (url.isEmpty() || !WebSearch.isSafeUrl(url)) {
                    ToolOutcome("Read PDF", url, "That URL cannot be opened. Use an https PDF link.", emptyList())
                } else {
                    val bytes = WebSearch.fetchBytes(url)
                    if (bytes == null) {
                        ToolOutcome("Read PDF", url, "The PDF could not be downloaded: $url", emptyList())
                    } else if (bytes.size < 4 || bytes[0].toInt() != 0x25 || bytes[1].toInt() != 0x50 || bytes[2].toInt() != 0x44 || bytes[3].toInt() != 0x46) {
                        ToolOutcome("Read PDF", url, "That link did not return a PDF ($url).", emptyList())
                    } else {
                        val text = com.heychats.pdf.PdfTextExtractor.extract(bytes, 4000)
                        if (text.isBlank()) {
                            ToolOutcome(
                                "Read PDF",
                                url,
                                "The PDF was downloaded but no readable text was found (it may be scanned images). $url",
                                emptyList(),
                            )
                        } else {
                            ToolOutcome(
                                "Read a PDF",
                                url,
                                "Text extracted from $url:\n$text\n\nUse it to answer, and cite $url.",
                                listOf(SearchResult("PDF", url, text.take(200), "PDF")),
                            )
                        }
                    }
                }
            }
            else -> ToolOutcome("Tool", request.name, "Unknown tool.", emptyList())
        }
    }
}
