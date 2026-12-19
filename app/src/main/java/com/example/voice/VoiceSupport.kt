package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "VoiceSupport"

class TtsSpeaker(context: Context) : TextToSpeech.OnInitListener {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = TextToSpeech(appContext, this)
    private var isReady = false
    private var initFailed = false

    private var pendingUtteranceId: String? = null
    private var pendingCallback: (() -> Unit)? = null
    private var queuedSpeech: Pair<String, (() -> Unit)?>? = null
    private var fallbackRunnable: Runnable? = null
    private var cooldownRunnable: Runnable? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    override fun onInit(status: Int) {
        mainHandler.post {
            if (status == TextToSpeech.SUCCESS) {
                isReady = true
                initFailed = false
                tts?.language = Locale.US
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post { _isSpeaking.value = true }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post { dispatchDone(utteranceId) }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post { dispatchDone(utteranceId) }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        mainHandler.post { dispatchDone(utteranceId) }
                    }
                })

                val queued = queuedSpeech
                queuedSpeech = null
                if (queued != null) {
                    speak(queued.first, queued.second)
                }
            } else {
                initFailed = true
                Log.w(TAG, "TextToSpeech initialization failed with status=$status")
                val queued = queuedSpeech
                queuedSpeech = null
                queued?.second?.invoke()
            }
        }
    }

    private fun dispatchDone(utteranceId: String?) {
        _isSpeaking.value = false
        clearFallback()
        if (utteranceId == null || utteranceId == pendingUtteranceId) {
            val cb = pendingCallback
            pendingUtteranceId = null
            pendingCallback = null
            if (cb != null) {
                // Brief cooldown avoids mic picking up tail speaker echo before listening starts.
                val runnable = Runnable {
                    cooldownRunnable = null
                    cb.invoke()
                }
                cooldownRunnable = runnable
                mainHandler.postDelayed(runnable, 300L)
            }
        }
    }

    private fun clearFallback() {
        fallbackRunnable?.let { mainHandler.removeCallbacks(it) }
        fallbackRunnable = null
        cooldownRunnable?.let { mainHandler.removeCallbacks(it) }
        cooldownRunnable = null
    }

    fun speak(text: String, onComplete: (() -> Unit)? = null) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            onComplete?.invoke()
            return
        }

        mainHandler.post {
            clearFallback()
            val engine = tts
            if (engine == null || initFailed) {
                onComplete?.invoke()
                return@post
            }
            if (!isReady) {
                queuedSpeech = cleanText to onComplete
                // Guard against devices where TTS onInit takes too long or never fires.
                val runnable = Runnable {
                    if (!isReady) {
                        val cb = queuedSpeech?.second
                        queuedSpeech = null
                        cb?.invoke()
                    }
                }
                fallbackRunnable = runnable
                mainHandler.postDelayed(runnable, 1400L)
                return@post
            }

            pendingCallback = null
            pendingUtteranceId = null
            engine.stop()
            engine.language = Locale.US

            val utteranceId = UUID.randomUUID().toString()
            pendingUtteranceId = utteranceId
            pendingCallback = onComplete

            val result = engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            if (result == TextToSpeech.ERROR) {
                dispatchDone(utteranceId)
            } else if (onComplete != null) {
                // Safety fallback if engine drops the completion callback.
                val timeoutMs = (cleanText.length * 90L).coerceIn(2500L, 12000L)
                val runnable = Runnable { dispatchDone(utteranceId) }
                fallbackRunnable = runnable
                mainHandler.postDelayed(runnable, timeoutMs)
            }
        }
    }

    fun stop() {
        mainHandler.post {
            clearFallback()
            queuedSpeech = null
            pendingUtteranceId = null
            pendingCallback = null
            tts?.stop()
            _isSpeaking.value = false
        }
    }

    fun shutdown() {
        mainHandler.post {
            clearFallback()
            queuedSpeech = null
            pendingUtteranceId = null
            pendingCallback = null
            tts?.stop()
            tts?.shutdown()
            tts = null
            isReady = false
            _isSpeaking.value = false
        }
    }
}

class SpeechDictationController(
    context: Context,
    private val onTranscript: (String) -> Unit,
    private val onPartialTranscript: (String) -> Unit = {},
    private val onListeningChanged: (Boolean) -> Unit,
    private val onError: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var isStoppingManually = false
    private var sessionId = 0

    val isAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(appContext)

    fun startListening() {
        mainHandler.post {
            if (!isAvailable) {
                onError("Speech recognition is not available on this device.")
                return@post
            }
            stopInternal()
            isStoppingManually = false
            val currentSession = ++sessionId

            try {
                val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
                speechRecognizer = recognizer
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        if (currentSession == sessionId && !isStoppingManually) {
                            onListeningChanged(true)
                        }
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        if (currentSession == sessionId) {
                            onListeningChanged(false)
                        }
                    }

                    override fun onError(error: Int) {
                        if (currentSession != sessionId || isStoppingManually) return
                        onListeningChanged(false)
                        if (error == SpeechRecognizer.ERROR_CLIENT) return
                        val message = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "I didn't catch that. Tap the mic and try again."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out. Tap the mic to retry."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                            SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error. Please retry."
                            SpeechRecognizer.ERROR_NETWORK,
                            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network issue during speech recognition. Retry or type below."
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Voice recognizer is busy. Please tap retry."
                            else -> "Voice input error ($error). Please retry."
                        }
                        onError(message)
                    }

                    override fun onResults(results: Bundle?) {
                        if (currentSession != sessionId || isStoppingManually) return
                        onListeningChanged(false)
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull()?.trim()
                        if (!text.isNullOrEmpty()) {
                            onTranscript(text)
                        } else {
                            onError("I didn't catch that. Tap the mic and try again.")
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        if (currentSession != sessionId || isStoppingManually) return
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull()?.trim()
                        if (!text.isNullOrEmpty()) {
                            onPartialTranscript(text)
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                }
                recognizer.startListening(intent)
                onListeningChanged(true)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to start speech recognizer", e)
                onListeningChanged(false)
                onError("Unable to start microphone. You can type instead.")
            }
        }
    }

    fun stopListening() {
        mainHandler.post { stopInternal() }
    }

    private fun stopInternal() {
        isStoppingManually = true
        sessionId++
        val recognizer = speechRecognizer
        speechRecognizer = null
        if (recognizer != null) {
            try {
                recognizer.cancel()
            } catch (_: Exception) {
            }
            try {
                recognizer.destroy()
            } catch (_: Exception) {
            }
        }
        onListeningChanged(false)
    }
}
