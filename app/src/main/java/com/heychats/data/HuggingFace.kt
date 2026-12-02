package com.heychats.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Minimal Hugging Face Hub client: live model search and file listing.
 */
object HuggingFace {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun get(url: String, token: String): String? = runCatching {
        val req = Request.Builder().url(url).header("User-Agent", "HeyChats/1.0")
            .apply { if (token.isNotBlank()) header("Authorization", "Bearer ${token.trim()}") }
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string()
        }
    }.getOrNull()

    /**
     * Searches the Hub. [kind] narrows results to repositories that actually ship files we can run:
     * CHAT -> LiteRT / MediaPipe (.task, .litertlm), IMAGE -> ONNX Stable Diffusion exports.
     */
    suspend fun search(
        query: String,
        kind: ModelKind,
        token: String,
        limit: Int = 30,
    ): List<HfModel> = withContext(Dispatchers.IO) {
        val filter = when (kind) {
            ModelKind.CHAT -> "litert-lm"
            ModelKind.IMAGE -> "onnx"
        }
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = buildString {
            append("https://huggingface.co/api/models?limit=").append(limit)
            append("&sort=downloads&direction=-1")
            append("&filter=").append(filter)
            if (encoded.isNotEmpty()) append("&search=").append(encoded)
        }
        val body = get(url, token) ?: return@withContext emptyList()
        runCatching {
            val arr = JSONArray(body)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val tags = o.optJSONArray("tags")?.let { t ->
                    (0 until t.length()).map { t.optString(it) }
                } ?: emptyList()
                HfModel(
                    id = o.optString("id"),
                    downloads = o.optLong("downloads"),
                    likes = o.optLong("likes"),
                    tags = tags,
                    pipelineTag = o.optString("pipeline_tag").takeIf { it.isNotEmpty() },
                    gated = o.opt("gated") != null && o.opt("gated") != false,
                )
            }
        }.getOrDefault(emptyList())
    }

    suspend fun listFiles(repoId: String, token: String): List<HfFile> = withContext(Dispatchers.IO) {
        val body = get("https://huggingface.co/api/models/$repoId/tree/main?recursive=true", token)
            ?: return@withContext emptyList()
        runCatching {
            val arr = JSONArray(body)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                if (o.optString("type") != "file") return@mapNotNull null
                val size = o.optLong("size", 0L)
                val lfs = o.optJSONObject("lfs")
                val lfsSize = lfs?.optLong("size", 0L) ?: 0L
                // LFS files carry their SHA-256 in lfs.oid, which is what lets the downloader
                // reject a truncated or corrupted multi-GB pack before the engine tries to load it.
                val sha = lfs?.optString("oid")?.takeIf { it.length == 64 } ?: o.optString("oid").takeIf { it.length == 64 }
                HfFile(o.optString("path"), if (lfsSize > 0) lfsSize else size, sha)
            }
        }.getOrDefault(emptyList())
    }

    /** Repository metadata used by the "add known model" sheet. */
    suspend fun repoInfo(repoId: String, token: String): Pair<String, Boolean>? =
        withContext(Dispatchers.IO) {
            val body = get("https://huggingface.co/api/models/$repoId", token) ?: return@withContext null
            runCatching {
                val o = JSONObject(body)
                val gated = o.opt("gated") != null && o.opt("gated") != false
                o.optString("id") to gated
            }.getOrNull()
        }
}
