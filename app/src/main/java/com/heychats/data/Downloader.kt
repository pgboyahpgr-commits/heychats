package com.heychats.data

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

data class DownloadProgress(
    val key: String,
    val label: String,
    val downloaded: Long = 0L,
    val total: Long = 0L,
    val bytesPerSecond: Double = 0.0,
    val done: Boolean = false,
    val error: String? = null,
    val status: String = "Starting…",
) {
    val fraction: Float
        get() = if (total > 0) (downloaded.toDouble() / total).toFloat().coerceIn(0f, 1f) else 0f
    val etaSeconds: Long
        get() = if (bytesPerSecond > 1 && total > downloaded) ((total - downloaded) / bytesPerSecond).toLong() else -1
}

/**
 * Resumable Hugging Face file downloader with live progress (bytes, speed, ETA).
 * Files are written as `<name>.part` and resumed with HTTP Range requests.
 */
object Downloader {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun urlFor(repoId: String, path: String): String =
        "https://huggingface.co/$repoId/resolve/main/$path?download=true"

    /** SHA-256 of a finished file, in the lowercase hex form the Hub publishes. */
    fun sha256(file: File): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(1 shl 20).use { input ->
            val buffer = ByteArray(1 shl 20)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Downloads [path] of [repoId] into [dest]. Returns true on success.
     * [onProgress] is invoked on the IO dispatcher with the latest counters.
     */
    suspend fun downloadFile(
        repoId: String,
        path: String,
        dest: File,
        token: String,
        /** When the Hub publishes a SHA-256, a mismatching file is discarded and downloaded again. */
        expectedSha256: String? = null,
        onProgress: (downloaded: Long, total: Long, speed: Double) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        dest.parentFile?.mkdirs()
        val part = File(dest.absolutePath + ".part")
        var start = if (part.exists()) part.length() else 0L
        if (dest.exists() && dest.length() > 0) {
            part.delete()
            return@withContext true
        }

        var attempt = 0
        while (attempt < 4) {
            attempt++
            try {
                val builder = Request.Builder().url(urlFor(repoId, path))
                    .header("User-Agent", "HeyChats/1.0")
                    .apply {
                        if (token.isNotBlank()) header("Authorization", "Bearer ${token.trim()}")
                        if (start > 0) header("Range", "bytes=$start-")
                    }
                client.newCall(builder.build()).execute().use { resp ->
                    if (resp.code == 416) {
                        // Already complete
                        part.renameTo(dest)
                        return@withContext true
                    }
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("HTTP ${resp.code}")
                    }
                    val body = resp.body ?: throw IllegalStateException("Empty response")
                    val remaining = body.contentLength()
                    val total = if (resp.code == 206) remaining + start else remaining
                    // Reserve a little headroom, but only for what this file actually needs:
                    // a fixed floor would reject small files on a nearly full phone.
                    if (remaining > 0) {
                        val free = dest.parentFile?.usableSpace ?: Long.MAX_VALUE
                        val needed = remaining + 8L * 1024 * 1024
                        if (free < needed) {
                            throw IllegalStateException(
                                "Not enough free storage: ${free / (1024 * 1024)} MB left, ${needed / (1024 * 1024)} MB needed"
                            )
                        }
                    }
                    var downloaded = start
                    var speed = 0.0
                    // `use` guarantees the handle is released even when the body throws or the
                    // coroutine is cancelled mid-transfer; the old code only closed it on the
                    // success path and leaked a descriptor on every failed attempt.
                    RandomAccessFile(part, "rw").use { raf ->
                        if (resp.code != 206) {
                            raf.setLength(0)
                            start = 0
                        }
                        raf.seek(start)
                        downloaded = start
                        var windowStart = System.currentTimeMillis()
                        var windowBytes = 0L
                        val buffer = ByteArray(256 * 1024)
                        body.byteStream().use { input ->
                            while (true) {
                                coroutineContext.ensureActive()
                                val read = input.read(buffer)
                                if (read <= 0) break
                                raf.write(buffer, 0, read)
                                downloaded += read
                                windowBytes += read
                                val now = System.currentTimeMillis()
                                if (now - windowStart >= 500) {
                                    speed = windowBytes * 1000.0 / (now - windowStart)
                                    onProgress(downloaded, total, speed)
                                    windowBytes = 0
                                    windowStart = now
                                }
                            }
                        }
                    }
                    onProgress(downloaded, total, speed)
                    if (total > 0 && part.length() != total) {
                        // Partial body: retry and resume
                        start = part.length()
                        throw IllegalStateException("Incomplete download")
                    }
                    part.renameTo(dest)
                    if (!verify(dest, expectedSha256)) {
                        dest.delete()
                        throw IllegalStateException("Checksum mismatch")
                    }
                    return@withContext true
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Log.e("Downloader", "attempt $attempt failed for $path", t)
                if (attempt >= 4) return@withContext false
                start = if (part.exists()) part.length() else 0L
            }
        }
        false
    }

    private fun verify(file: File, expected: String?): Boolean {
        if (expected.isNullOrBlank()) return true
        val actual = runCatching { sha256(file) }.getOrNull()
        if (actual.equals(expected.trim(), ignoreCase = true)) return true
        Log.e("Downloader", "checksum mismatch for ${file.name}")
        return false
    }
}
