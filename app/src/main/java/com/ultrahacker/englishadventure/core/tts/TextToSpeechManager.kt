package com.ultrahacker.englishadventure.core.tts

import android.content.Context
import android.speech.tts.TextToSpeech as AndroidTts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/**
 * Thin wrapper around Android's [AndroidTts] with a suspend-ready init.
 *
 * Create one instance per screen that needs it (cheap); always call
 * [shutdown] when leaving the screen.
 */
class TextToSpeechManager(context: Context) {

    private var engine: AndroidTts? = null
    private val readySignal = CompletableDeferred<Boolean>()

    private val _available = MutableStateFlow(false)

    /** True once the TTS engine initialised and an English voice was set. */
    val available: StateFlow<Boolean> = _available

    init {
        engine = AndroidTts(context.applicationContext) { status ->
            if (status == AndroidTts.SUCCESS) {
                val result = engine?.setLanguage(Locale.US)
                val ok = result != null && result >= 0
                _available.value = ok
                readySignal.complete(ok)
            } else {
                _available.value = false
                readySignal.complete(false)
            }
        }
    }

    /** Suspends until initialisation finishes; returns whether speech is usable. */
    suspend fun awaitReady(): Boolean {
        engine ?: return false
        return readySignal.await()
    }

    /**
     * Speaks [text]; no-op when TTS is unavailable.
     *
     * @param queueMode [AndroidTts.QUEUE_ADD] (default) or QUEUE_FLUSH.
     */
    fun speak(text: String, queueMode: Int = AndroidTts.QUEUE_ADD) {
        val current = engine ?: return
        if (!_available.value || text.isBlank()) return
        current.setSpeechRate(SPEECH_RATE)
        current.speak(text, queueMode, null, "ea_tts_${System.nanoTime()}")
    }

    /** Immediately silences ongoing speech. */
    fun stop() {
        engine?.stop()
    }

    /** Releases native resources; instance must not be reused afterwards. */
    fun shutdown() {
        engine?.stop()
        engine?.shutdown()
        engine = null
        _available.value = false
    }

    private companion object {
        const val SPEECH_RATE = 0.95f
    }
}
