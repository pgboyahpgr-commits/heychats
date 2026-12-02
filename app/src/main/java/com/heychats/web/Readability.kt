package com.heychats.web

/**
 * Pulls the readable body out of a web page for the `read_page` tool.
 *
 * [WebSearch.stripHtml] alone keeps menus, cookie banners and footers, which drowns a phone-sized
 * model in noise. This first removes non-content elements, then prefers `<article>`/`<main>` or the
 * page's `<p>` paragraphs (which is what an article body is made of), and only falls back to the
 * whole stripped document when neither is usable.
 */
object Readability {

    private val NOISE = Regex(
        "(?is)<(script|style|noscript|template|svg|iframe|form|nav|header|footer|aside|button|select)\\b[^>]*>.*?</\\1>",
    )

    private val CONTAINER = Regex("(?is)<(article|main)\\b[^>]*>(.*?)</\\1>")

    private val PARAGRAPH = Regex("(?is)<p\\b[^>]*>(.*?)</p>")

    /** Returns cleaned text of at most [limit] characters, or null when the page has no body. */
    fun extract(html: String, limit: Int = 4000): String? {
        if (html.isBlank()) return null
        val doc = NOISE.replace(html, " ")
        val container = CONTAINER.find(doc)?.groupValues?.get(2)

        val paragraphs = PARAGRAPH.findAll(container ?: doc)
            .map { WebSearch.stripHtml(it.groupValues[1]) }
            .filter { it.length >= 40 }
            .toList()

        val fromParagraphs = paragraphs.joinToString("\n\n")
        val body = when {
            fromParagraphs.length >= 200 -> fromParagraphs
            container != null -> WebSearch.stripHtml(container)
            else -> WebSearch.stripHtml(doc)
        }

        val text = body
            .replace(Regex("[ \\t\\u00A0]+"), " ")
            .replace(Regex(" ?\\n ?"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()

        if (text.length < 80) return null
        return text.take(limit)
    }
}
