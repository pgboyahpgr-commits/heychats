package com.heychats.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File

/**
 * Offline OCR for scanned documents.
 *
 * ML Kit's bundled Latin recogniser needs no network and no Play Services download at runtime.
 * `PdfRenderer` rasterises the pages, they are recognised one at a time, and the bitmaps are
 * recycled immediately so a 5-page scan does not hold 5 full-size images in memory.
 */
object Ocr {

    private const val MAX_PAGES = 6
    private const val TARGET_WIDTH = 1600

    /** Returns the recognised text, or "" when the PDF cannot be rendered or has no text. */
    fun pdfToText(context: Context, bytes: ByteArray, maxChars: Int = 60_000): String {
        val temp = File.createTempFile("ocr-", ".pdf", context.cacheDir)
        return try {
            temp.writeBytes(bytes)
            val descriptor = ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY)
            try {
                PdfRenderer(descriptor).use { renderer ->
                    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                    val sb = StringBuilder()
                    try {
                    val pages = minOf(renderer.pageCount, MAX_PAGES)
                    for (index in 0 until pages) {
                        if (sb.length >= maxChars) break
                        renderer.openPage(index).use { page ->
                            val scale = (TARGET_WIDTH.toFloat() / page.width).coerceIn(1f, 3f)
                            val bitmap = Bitmap.createBitmap(
                                (page.width * scale).toInt().coerceAtLeast(1),
                                (page.height * scale).toInt().coerceAtLeast(1),
                                Bitmap.Config.ARGB_8888,
                            )
                            try {
                                bitmap.eraseColor(android.graphics.Color.WHITE)
                                page.render(bitmap, null, Matrix().apply { setScale(scale, scale) }, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                val result = Tasks.await(
                                    recognizer.process(InputImage.fromBitmap(bitmap, 0)),
                                )
                                if (result.text.isNotBlank()) {
                                    sb.append(result.text.trim()).append("\n\n")
                                }
                            } finally {
                                bitmap.recycle()
                            }
                        }
                    }
                    } finally {
                        recognizer.close()
                    }
                    sb.toString().trim().take(maxChars)
                }
            } finally {
                // PdfRenderer does not own the descriptor; leaving it open leaked one per import.
                runCatching { descriptor.close() }
            }
        } catch (t: Throwable) {
            Log.w("Ocr", "could not OCR PDF", t)
            ""
        } finally {
            runCatching { temp.delete() }
        }
    }

}
