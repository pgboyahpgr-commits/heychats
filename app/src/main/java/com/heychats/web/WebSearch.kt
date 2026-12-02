package com.heychats.web

import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class SearchResult(
    val title: String,
    val url: String,
    val snippet: String,
    val provider: String,
)

/**
 * Keyless web search that works from a plain HTTP client.
 *
 * Google's normal results page is JavaScript-rendered and starts answering with captchas as soon as
 * a non-browser client asks for it, so it cannot be the only source. This class queries several
 * free endpoints in order and keeps whatever answers:
 *
 *   1. DuckDuckGo Lite (HTML)    — best markup and relevance, no key
 *   2. Google basic HTML (`gbv=1`) — best effort, may be rate limited
 *   3. Bing RSS  (`?format=rss`) — stable XML, but a loose keyword match
 *   4. Wikipedia search API      — factual fallback, always available
 *
 * Bing in particular answers "latest kotlin version" with unrelated news pages, so every provider's
 * output is filtered for query overlap before it is kept.
 *
 * Results are de-duplicated by URL and cached for a few minutes so a tool loop does not hammer the
 * providers. Every network call is bounded and every parser is defensive: a provider that changes
 * its markup yields nothing instead of throwing.
 */
object WebSearch {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/126.0.0.0 Mobile Safari/537.36"

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .callTimeout(22, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private data class CacheEntry(val at: Long, val results: List<SearchResult>)

    private val cache = object : LinkedHashMap<String, CacheEntry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean = size > 24
    }

    private fun get(url: String, accept: String = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"): String? =
        runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", UA)
                .header("Accept", accept)
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                val body = response.body ?: return@runCatching null
                // Read a bounded amount: a huge or endless response used to be loaded into a
                // single String and could exhaust the heap on a phone.
                readBounded(body.byteStream(), MAX_PAGE_BYTES)?.toString(Charsets.UTF_8)?.takeIf { it.isNotBlank() }
            }
        }.onFailure { Log.w("WebSearch", "GET failed $url", it) }.getOrNull()

    /** Ordered, de-duplicated results. [count] is the desired total, capped at 99. */
    suspend fun search(query: String, count: Int = 12): List<SearchResult> = withContext(Dispatchers.IO) {
        val clean = query.trim().take(300)
        if (clean.isEmpty()) return@withContext emptyList()
        val want = count.coerceIn(1, 99)
        val perProvider = want.coerceAtMost(20)
        val cacheKey = clean.lowercase() + "|" + want
        synchronized(cache) {
            cache[cacheKey]?.let { entry ->
                if (System.currentTimeMillis() - entry.at < 5 * 60_000) return@withContext entry.results
            }
        }

        val collected = LinkedHashMap<String, SearchResult>()
        fun addAll(results: List<SearchResult>) {
            results.forEach { result ->
                val key = normaliseKey(result.url)
                if (key.isNotEmpty() && !collected.containsKey(key) && collected.size < want) {
                    collected[key] = result
                }
            }
        }

        // Providers are independent network calls, so run the pairs concurrently instead of
        // paying a full timeout for each one in turn. DuckDuckGo and Google are first (best
        // markup and relevance); Bing and Wikipedia fill up the rest only if still short.
        coroutineScope {
            val ddg = async { relevant(duckDuckGo(clean, perProvider), clean) }
            val google = async { relevant(googleBasic(clean, perProvider), clean) }
            addAll(ddg.await())
            if (collected.size < want) addAll(google.await())

            if (collected.size < want) {
                val bing = async { relevant(bingRss(clean, perProvider), clean) }
                val wiki = async { relevant(wikipedia(clean, perProvider.coerceAtMost(50)), clean) }
                addAll(bing.await())
                if (collected.size < want) addAll(wiki.await())
            }
        }
        // Second page of Google results when the user asked for a lot.
        if (want > 12 && collected.size < want) addAll(relevant(googleBasic(clean, perProvider, start = 20), clean))

        val results = collected.values.toList()
        synchronized(cache) { cache[cacheKey] = CacheEntry(System.currentTimeMillis(), results) }
        results
    }

    fun clearCache() = synchronized(cache) { cache.clear() }

    // ------------------------------------------------------------------ relevance

    private val STOP_WORDS = setOf(
        "the", "a", "an", "is", "are", "was", "be", "what", "who", "whom", "how", "when", "where",
        "why", "of", "to", "in", "on", "for", "and", "or", "latest", "new", "newest", "current",
        "today", "version", "versions", "me", "my", "you", "your", "do", "does", "did", "can", "i",
        "it", "its", "s", "please", "tell", "about", "with", "search", "web", "online", "news",
    )

    private fun tokens(value: String): Set<String> =
        Regex("[a-z0-9]+").findAll(value.lowercase())
            .map { it.value }
            .filter { it.length > 1 && it !in STOP_WORDS }
            .toSet()

    /**
     * Keeps results that share a meaningful word with the query. Search engines sometimes answer a
     * single strong keyword ("latest") with generic headlines; those are noise for the model.
     */
    private fun relevant(results: List<SearchResult>, query: String): List<SearchResult> {
        val wanted = tokens(query)
        if (wanted.isEmpty()) return results
        val kept = results.filter { result ->
            tokens(result.title + " " + result.snippet + " " + result.url).any { it in wanted }
        }
        return kept.ifEmpty { results }
    }

    // ------------------------------------------------------------------ providers

    private fun bingRss(query: String, count: Int): List<SearchResult> {
        val body = get(
            "https://www.bing.com/search?q=${enc(query)}&format=rss&count=$count&setlang=en",
            accept = "application/rss+xml,application/xml;q=0.9,*/*;q=0.8",
        ) ?: return emptyList()
        val items = Regex("<item>(.*?)</item>", RegexOption.DOT_MATCHES_ALL).findAll(body).toList()
        return items.mapNotNull { match ->
            val block = match.groupValues[1]
            val title = tag(block, "title")
            val link = tag(block, "link")
            val description = stripHtml(tag(block, "description"))
            if (title.isBlank() || link.isBlank()) null
            else SearchResult(title, link, description.take(320), "Bing")
        }
    }

    private fun duckDuckGo(query: String, count: Int): List<SearchResult> {
        val request = Request.Builder()
            .url("https://lite.duckduckgo.com/lite/")
            .header("User-Agent", UA)
            .header("Accept-Language", "en-US,en;q=0.9")
            .post(FormBody.Builder().add("q", query).build())
            .build()
        val body = runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val payload = response.body ?: return@use null
                readBounded(payload.byteStream(), MAX_PAGE_BYTES)?.toString(Charsets.UTF_8)
            }
        }.getOrNull() ?: return emptyList()

        val linkPattern = Regex(
            "<a[^>]+href=\"(http[^\"]+)\"[^>]*class=['\"]result-link['\"][^>]*>(.*?)</a>",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        val snippetPattern = Regex(
            "class=['\"]result-snippet['\"][^>]*>(.*?)</td>",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        val snippets = snippetPattern.findAll(body).map { stripHtml(it.groupValues[1]) }.toList()
        return linkPattern.findAll(body).take(count).mapIndexed { index, match ->
            SearchResult(
                title = stripHtml(match.groupValues[2]).ifBlank { "Result" },
                url = unDuckDuckGo(match.groupValues[1]),
                snippet = snippets.getOrElse(index) { "" }.take(320),
                provider = "DuckDuckGo",
            )
        }.toList()
    }

    private fun googleBasic(query: String, count: Int, start: Int = 0): List<SearchResult> {
        val body = get("https://www.google.com/search?q=${enc(query)}&num=$count&start=$start&gbv=1&hl=en") ?: return emptyList()
        if (body.contains("sorry/index") || body.contains("captcha", true)) return emptyList()
        val out = mutableListOf<SearchResult>()
        // Basic HTML results: <a href="/url?q=ENCODED&sa=U...">Title</a>
        val pattern = Regex("<a[^>]+href=\"/url\\?q=([^&\"]+)[^\"]*\"[^>]*>(.*?)</a>", RegexOption.DOT_MATCHES_ALL)
        for (match in pattern.findAll(body)) {
            val url = runCatching { URLDecoder.decode(match.groupValues[1], "UTF-8") }.getOrNull() ?: continue
            val title = stripHtml(match.groupValues[2])
            if (title.isBlank() || !url.startsWith("http")) continue
            out += SearchResult(title, url, "", "Google")
            if (out.size >= count) break
        }
        return out
    }

    private fun wikipedia(query: String, count: Int): List<SearchResult> {
        val body = get(
            "https://en.wikipedia.org/w/api.php?action=query&list=search&format=json&srlimit=$count" +
                "&srsearch=${enc(query)}",
            accept = "application/json",
        ) ?: return emptyList()
        return runCatching {
            val search = org.json.JSONObject(body).getJSONObject("query").getJSONArray("search")
            (0 until minOf(search.length(), count)).map { index ->
                val item = search.getJSONObject(index)
                val title = item.optString("title")
                SearchResult(
                    title = title,
                    url = "https://en.wikipedia.org/wiki/" + enc(title.replace(' ', '_')),
                    snippet = stripHtml(item.optString("snippet")).take(320),
                    provider = "Wikipedia",
                )
            }
        }.getOrDefault(emptyList())
    }

    // ------------------------------------------------------------------ page text

    /** Fetches raw bytes for a binary resource such as a PDF (up to [limit] bytes). */
    suspend fun fetchBytes(url: String, limit: Int = 8_000_000): ByteArray? = withContext(Dispatchers.IO) {
        if (!isSafeUrl(url)) return@withContext null
        runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", UA)
                .header("Accept", "application/pdf,application/octet-stream,*/*")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body ?: return@use null
                val declared = body.contentLength()
                if (declared > limit) return@use null
                readBounded(body.byteStream(), limit)
            }
        }.getOrNull()
    }

    /** Fetches a page and returns readable-ish text (first [limit] characters). */
    suspend fun fetchPage(url: String, limit: Int = 4000): String? = withContext(Dispatchers.IO) {
        if (!isSafeUrl(url)) return@withContext null
        val raw = get(url) ?: return@withContext null
        Readability.extract(raw, limit)
    }

    /** Blocks localhost / private ranges so a model-supplied URL cannot probe the device or LAN. */
    fun isSafeUrl(url: String): Boolean {
        // java.net.URI (not android.net.Uri) keeps this pure-JVM testable and strict about hosts.
        val parsed = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        if (parsed.scheme != "https" && parsed.scheme != "http") return false
        val host = parsed.host?.lowercase() ?: return false
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) return false
        // Any IPv6 literal can encode a loopback/private address in a form the checks below do
        // not parse, and search results are never IPv6 literals — refuse them outright.
        if (host.contains(':')) return false
        // A public hostname always has a dot; this also blocks single-label intranet names.
        if (!host.contains('.')) return false
        val ipv4 = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")
        val match = ipv4.matchEntire(host)
        if (match == null) {
            // Numeric shorthand such as `127.1`, `2130706433` or `0x7f.0.0.1` resolves to an IP
            // without matching the dotted-quad pattern; reject anything shaped like one.
            if (host.all { it.isDigit() || it == '.' || it == 'x' || it == 'X' }) return false
            return true
        }
        val octets = match.groupValues.drop(1).mapNotNull { it.toIntOrNull() }
        if (octets.size != 4) return false
        val (a, b) = octets
        if (a == 10 || a == 127 || a == 0) return false
        if (a == 172 && b in 16..31) return false
        if (a == 192 && b == 168) return false
        if (a == 169 && b == 254) return false
        return true
    }

    // ------------------------------------------------------------------ helpers

    private const val MAX_PAGE_BYTES = 2_000_000

    /** Reads at most [limit] bytes, returning null instead of buffering an oversized body. */
    private fun readBounded(input: java.io.InputStream, limit: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0
        input.use { stream ->
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                total += read
                if (total > limit) return null
                out.write(buffer, 0, read)
            }
        }
        return out.toByteArray()
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun tag(block: String, name: String): String {
        val raw = Regex("<$name>(.*?)</$name>", RegexOption.DOT_MATCHES_ALL)
            .find(block)?.groupValues?.get(1) ?: return ""
        return stripHtml(raw.replace("<![CDATA[", "").replace("]]>", ""))
    }

    private fun unDuckDuckGo(url: String): String {
        val target = runCatching { Uri.parse(url).getQueryParameter("uddg") }.getOrNull()
        return target ?: url
    }

    private fun normaliseKey(url: String): String {
        val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return url
        val host = parsed.host ?: return url
        val path = parsed.path ?: ""
        return host.removePrefix("www.") + path.trimEnd('/')
    }

    /** Removes scripts/styles/tags and decodes the handful of entities search pages actually use. */
    fun stripHtml(html: String): String {
        var text = html
            .replace(Regex("(?is)<script.*?</script>"), " ")
            .replace(Regex("(?is)<style.*?</style>"), " ")
            .replace(Regex("(?is)<noscript.*?</noscript>"), " ")
            .replace(Regex("(?s)<!--.*?-->"), " ")
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</(p|div|li|h[1-6]|tr)>"), "\n")
            .replace(Regex("<[^>]+>"), " ")
        val entities = mapOf(
            "&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&#39;" to "'",
            "&apos;" to "'", "&nbsp;" to " ", "&ndash;" to "–", "&mdash;" to "—", "&hellip;" to "…",
            "&rsquo;" to "'", "&lsquo;" to "'", "&ldquo;" to "\"", "&rdquo;" to "\"",
        )
        entities.forEach { (from, to) -> text = text.replace(from, to) }
        text = Regex("&#(\\d{2,5});").replace(text) { match ->
            match.groupValues[1].toIntOrNull()?.let { code -> String(Character.toChars(code)) } ?: " "
        }
        return text.replace(Regex("[ \\t\\u00A0]+"), " ").trim()
    }
}
