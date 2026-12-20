package com.ultrahacker.englishadventure.core.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow

/** Outcomes of a single speech-recognition session. */
sealed interface SpeechResult {
    /** Microphone open, user may speak now. */
    data object Listening : SpeechResult

    /** Final recognised transcript. */
    data class Heard(val text: String) : SpeechResult

    /** Recognition failed; [message] is safe to show to kids. */
    data class Error(val message: String) : SpeechResult

    /** Device has no usable recognition service. */
    data object Unavailable : SpeechResult
}

/**
 * Wrapper around [SpeechRecognizer] producing a cold [Flow] per listen
 * session. Partial results are disabled; the flow completes after one final
 * result or error. Degrades gracefully: when no recognition service exists,
 * callers simply receive [SpeechResult.Unavailable].
 */
class SpeechRecognitionManager(private val context: Context) {

    /**
     * Starts one listening session.
     *
     * This prototype is not wired into the shipped UI. The release manifest
     * intentionally omits RECORD_AUDIO and the app does not request microphone access.
     */
    fun listen(): Flow<SpeechResult> {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            return flow { emit(SpeechResult.Unavailable) }
        }
        return callbackFlow {
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    trySend(SpeechResult.Listening)
                }

                override fun onBeginningOfSpeech() = Unit

                override fun onRmsChanged(rmsdB: Float) = Unit

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() = Unit

                override fun onError(error: Int) {
                    trySend(SpeechErrorMapper.userMessage(error))
                    close()
                }

                override fun onResults(results: Bundle?) {
                    val text = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (text.isBlank()) {
                        trySend(SpeechResult.Error("Didn't catch that. Try again!"))
                    } else {
                        trySend(SpeechResult.Heard(text))
                    }
                    close()
                }

                override fun onPartialResults(partialResults: Bundle?) = Unit

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            recognizer.startListening(intent)
            awaitClose { recognizer.destroy() }
        }
    }

    /** True when this device can perform on/offline speech recognition. */
    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    private object SpeechErrorMapper {
        fun userMessage(error: Int): SpeechResult.Error {
            val message = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH -> "I didn't hear anything. Try again!"
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Time's up. Speak a bit louder!"
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "We need microphone permission."
                else -> "Oops! Let's try that again."
            }
            return SpeechResult.Error(message)
        }
    }
}
