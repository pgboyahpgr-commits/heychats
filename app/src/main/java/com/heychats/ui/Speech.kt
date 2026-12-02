package com.heychats.ui

import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale

/**
 * Reads replies aloud with the phone's built-in TTS engine — no network, no extra permissions.
 * The engine is created lazily and reused; text queued before initialisation finishes is spoken
 * once it is ready.
 */
object Speech {

    private var engine: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null

    fun speak(context: Context, text: String) {
        val plain = plainText(text)
        if (plain.isBlank()) return
        val tts = engine ?: create(context)
        if (ready) speakNow(tts, plain) else pending = plain
    }

    fun stop() {
        pending = null
        runCatching { engine?.stop() }
    }

    private fun create(context: Context): TextToSpeech {
        var created: TextToSpeech? = null
        val tts = TextToSpeech(context.applicationContext) { status ->
            val speech = created
            if (speech != null && status == TextToSpeech.SUCCESS) {
                ready = true
                val locale = Locale.getDefault()
                val result = speech.setLanguage(locale)
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    speech.setLanguage(Locale.US)
                }
                speech.setSpeechRate(1.0f)
                pending?.let { speakNow(speech, it) }
                pending = null
            } else if (status != TextToSpeech.SUCCESS) {
                Log.w("Speech", "Text-to-speech engine unavailable")
            }
        }
        created = tts
        engine = tts
        return tts
    }

    private fun speakNow(tts: TextToSpeech, text: String) {
        runCatching {
            tts.stop()
            tts.speak(text.take(4000), TextToSpeech.QUEUE_FLUSH, null, "heychats-reply")
        }.onFailure { Log.w("Speech", "could not speak", it) }
    }

    /** Strips markdown punctuation so the voice does not read asterisks and backticks. */
    private fun plainText(text: String): String =
        text.replace(Regex("```[\\s\\S]*?```"), " code block. ")
            .replace(Regex("`([^`]*)`")) { it.groupValues[1] }
            .replace(Regex("[*_#>|]"), " ")
            .replace(Regex("\\[([^\\]]*)]\\([^)]*\\)")) { it.groupValues[1] }
            .replace(Regex("\\s+"), " ")
            .trim()
}
