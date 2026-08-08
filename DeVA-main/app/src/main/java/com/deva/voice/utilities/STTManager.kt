       package com.deva.voice.utilities

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

class STTManager(private val context: Context) {

    companion object {
        private const val TAG = "STTManager"
        private const val WAKE_WORD = "jarvis"
    }

    private var speechRecognizer: SpeechRecognizer? = null

    private var isListening = false
    private var isWakeWordMode = false
    private var isInitialized = false

    private var onResultCallback: ((String) -> Unit)? = null
    private var onErrorCallback: ((String) -> Unit)? = null
    private var onListeningStateChange: ((Boolean) -> Unit)? = null
    private var onPartialResultCallback: ((String) -> Unit)? = null

    private val visualizerManager = STTVisualizer(context)

    private var restartJob: Job? = null

    private fun initializeSpeechRecognizer() {
        if (isInitialized) return

        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Log.e(TAG, "Speech recognition is not available")
            return
        }

        try {
            speechRecognizer =
                SpeechRecognizer.createSpeechRecognizer(context)

            speechRecognizer?.setRecognitionListener(
                createRecognitionListener()
            )

            isInitialized = true

            Log.d(TAG, "Speech recognizer initialized")

        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize speech recognizer", e)
        }
    }

    private fun createRecognitionListener(): RecognitionListener {
        return object : RecognitionListener {

            override fun onReadyForSpeech(params: Bundle?) {
                Log.d(TAG, "Ready for speech")

                isListening = true
                onListeningStateChange?.invoke(true)
            }

            override fun onBeginningOfSpeech() {
                Log.d(TAG, "Beginning of speech")
            }

            override fun onRmsChanged(rmsdB: Float) {
                visualizerManager.onRmsChanged(rmsdB)
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                Log.d(TAG, "End of speech")

                isListening = false
                onListeningStateChange?.invoke(false)
            }

            override fun onError(error: Int) {

                isListening = false
                onListeningStateChange?.invoke(false)

                visualizerManager.hide()

                val errorMessage = when (error) {
                    SpeechRecognizer.ERROR_AUDIO ->
                        "Audio recording error"

                    SpeechRecognizer.ERROR_CLIENT ->
                        "Client side error"

                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        "Insufficient permissions"

                    SpeechRecognizer.ERROR_NETWORK ->
                        "Network error"

                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "Network timeout"

                    SpeechRecognizer.ERROR_NO_MATCH ->
                        "No speech match"

                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                        "Recognizer busy"

                    SpeechRecognizer.ERROR_SERVER ->
                        "Server error"

                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        "Speech timeout"

                    else ->
                        "Unknown error: $error"
                }

                Log.e(TAG, "Speech recognition error: $errorMessage")

                if (isWakeWordMode) {
                    restartWakeWordListening()
                } else {
                    onErrorCallback?.invoke(errorMessage)
                }
            }

            override fun onResults(results: Bundle?) {

                isListening = false
                onListeningStateChange?.invoke(false)

                visualizerManager.hide()

                val matches =
                    results?.getStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION
                    )

                if (!matches.isNullOrEmpty()) {

                    val recognizedText = matches[0]

                    Log.d(
                        TAG,
                        "Recognized text: $recognizedText"
                    )

                    if (isWakeWordMode) {
                        handleWakeWordResult(recognizedText)
                    } else {
                        onResultCallback?.invoke(recognizedText)
                    }

                } else {

                    if (isWakeWordMode) {
                        restartWakeWordListening()
                    } else {
                        onErrorCallback?.invoke(
                            "No speech detected"
                        )
                    }
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {

                val matches =
                    partialResults?.getStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION
                    )

                if (!matches.isNullOrEmpty()) {

                    val partialText = matches[0]

                    Log.d(
                        TAG,
                        "Partial result: $partialText"
                    )

                    if (isWakeWordMode) {

                        if (containsWakeWord(partialText)) {

                            Log.d(
                                TAG,
                                "JARVIS WAKE WORD DETECTED"
                            )

                            stopWakeWordListening()

                            onResultCallback?.invoke(WAKE_WORD)
                        }

                    } else {

                        onPartialResultCallback?.invoke(
                            partialText
                        )
                    }
                }
            }

            override fun onEvent(
                eventType: Int,
                params: Bundle?
            ) {}
        }
    }

    private fun containsWakeWord(text: String): Boolean {

        val normalized = text
            .lowercase(Locale("tr", "TR"))
            .trim()

        return normalized.contains(WAKE_WORD)
    }

    private fun handleWakeWordResult(text: String) {

        if (containsWakeWord(text)) {

            Log.d(
                TAG,
                "JARVIS WAKE WORD DETECTED: $text"
            )

            stopWakeWordListening()

            onResultCallback?.invoke(WAKE_WORD)

        } else {

            restartWakeWordListening()
        }
    }

    private fun restartWakeWordListening() {

        if (!isWakeWordMode) return

        restartJob?.cancel()

        restartJob = CoroutineScope(
            Dispatchers.Main
        ).launch {

            delay(300)

            if (!isWakeWordMode) return@launch

            startRecognizer(true)
        }
    }

    private fun startRecognizer(wakeWordMode: Boolean) {

        CoroutineScope(Dispatchers.Main).launch {

            initializeSpeechRecognizer()

            if (speechRecognizer == null) {
                onErrorCallback?.invoke(
                    "Speech recognition not available"
                )
                return@launch
            }

            isWakeWordMode = wakeWordMode

            val intent =
                Intent(
                    RecognizerIntent.ACTION_RECOGNIZE_SPEECH
                ).apply {

                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )

                    // Türkçe
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE,
                        "tr-TR"
                    )

                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE,
                        "tr-TR"
                    )

                    putExtra(
                        RecognizerIntent.EXTRA_PARTIAL_RESULTS,
                        true
                    )

                    putExtra(
                        RecognizerIntent.EXTRA_MAX_RESULTS,
                        1
                    )

                    putExtra(
                        RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                        2500
                    )

                    putExtra(
                        RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                        2000
                    )

                    putExtra(
                        RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS,
                        1000
                    )
                }

            try {

                visualizerManager.show()

                speechRecognizer?.startListening(intent)

                Log.d(
                    TAG,
                    if (wakeWordMode)
                        "JARVIS wake-word listening started"
                    else
                        "Turkish listening started"
                )

            } catch (e: Exception) {

                Log.e(
                    TAG,
                    "Error starting speech recognition",
                    e
                )

                if (isWakeWordMode) {
                    restartWakeWordListening()
                } else {
                    onErrorCallback?.invoke(
                        "Failed to start speech recognition: ${e.message}"
                    )
                }
            }
        }
    }

    fun startWakeWordListening(
        onWakeWordDetected: () -> Unit,
        onError: (String) -> Unit,
        onListeningStateChange: (Boolean) -> Unit
    ) {

        this.onResultCallback = {
            if (it == WAKE_WORD) {
                onWakeWordDetected()
            }
        }

        this.onErrorCallback = onError
        this.onListeningStateChange = onListeningStateChange

        isWakeWordMode = true

        startRecognizer(true)
    }

    fun startListening(
        onResult: (String) -> Unit,
        onError: (String) -> Unit,
        onListeningStateChange: (Boolean) -> Unit,
        onPartialResult: (String) -> Unit
    ) {

        stopListening()

        this.onResultCallback = onResult
        this.onErrorCallback = onError
        this.onListeningStateChange = onListeningStateChange
        this.onPartialResultCallback = onPartialResult

        isWakeWordMode = false

        startRecognizer(false)
    }

    private fun stopWakeWordListening() {

        isWakeWordMode = false

        restartJob?.cancel()

        CoroutineScope(Dispatchers.Main).launch {

            try {
                speechRecognizer?.stopListening()
            } catch (e: Exception) {
                Log.e(
                    TAG,
                    "Error stopping wake word listener",
                    e
                )
            }

            isListening = false

            visualizerManager.hide()

            onListeningStateChange?.invoke(false)
        }
    }

    fun stopListening() {

        isWakeWordMode = false

        restartJob?.cancel()

        CoroutineScope(Dispatchers.Main).launch {

            if (
                isListening &&
                speechRecognizer != null
            ) {

                try {

                    speechRecognizer?.stopListening()

                    Log.d(
                        TAG,
                        "Stopped listening"
                    )

                } catch (e: Exception) {

                    Log.e(
                        TAG,
                        "Error stopping speech recognition",
                        e
                    )
                }
            }

            isListening = false

            visualizerManager.hide()
        }
    }

    fun isCurrentlyListening(): Boolean {
        return isListening
    }

    fun shutdown() {

        restartJob?.cancel()

        try {
            speechRecognizer?.destroy()
        } catch (e: Exception) {
            Log.e(
                TAG,
                "Error destroying speech recognizer",
                e
            )
        }

        visualizerManager.hide()

        speechRecognizer = null

        isListening = false
        isInitialized = false
        isWakeWordMode = false

        Log.d(
            TAG,
            "STT Manager shutdown"
        )
    }
}         
            
            
            
