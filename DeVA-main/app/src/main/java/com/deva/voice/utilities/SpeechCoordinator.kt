
     package com.deva.voice.utilities

import android.content.Context
import android.util.Log
import com.deva.voice.api.GoogleTts
import com.deva.voice.api.TTSVoice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException

class SpeechCoordinator private constructor(private val context: Context) {

    companion object {
        private const val TAG = "SpeechCoordinator"

        @Volatile
        private var INSTANCE: SpeechCoordinator? = null

        fun getInstance(context: Context): SpeechCoordinator {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: SpeechCoordinator(
                    context.applicationContext
                ).also { INSTANCE = it }
            }
        }
    }

    private val ttsManager = TTSManager.getInstance(context)
    private val sttManager = STTManager(context)

    private val speechMutex = Mutex()

    private var ttsPlaybackJob: Job? = null

    private var isSpeaking = false
    private var isListening = false

    suspend fun speakText(text: String) {
        val cleanedText = text.replace("*", "")

        speechMutex.withLock {
            try {
                if (isListening) {
                    Log.d(TAG, "Stopping STT before speaking")

                    sttManager.stopListening()
                    isListening = false

                    delay(250)
                }

                isSpeaking = true

                Log.d(TAG, "Starting TTS: $cleanedText")

                ttsManager.speakText(cleanedText)

                Log.d(TAG, "TTS completed")

            } finally {
                isSpeaking = false
            }
        }
    }

    suspend fun speakToUser(text: String) {
        val cleanedText = text.replace("*", "")

        speechMutex.withLock {
            try {
                if (isListening) {
                    sttManager.stopListening()
                    isListening = false

                    delay(250)
                }

                isSpeaking = true

                Log.d(TAG, "Starting TTS to user: $cleanedText")

                ttsManager.speakToUser(cleanedText)

                Log.d(TAG, "TTS to user completed")

            } finally {
                isSpeaking = false
            }
        }
    }

    suspend fun playAudioData(data: ByteArray) {

        ttsPlaybackJob?.cancel(
            CancellationException(
                "New audio data request received"
            )
        )

        ttsPlaybackJob =
            CoroutineScope(Dispatchers.IO).launch {

                speechMutex.withLock {

                    try {

                        if (isListening) {
                            sttManager.stopListening()
                            isListening = false

                            delay(200)
                        }

                        ttsManager.playAudioData(data)

                    } catch (e: CancellationException) {

                        throw e

                    } catch (e: Exception) {

                        Log.e(
                            TAG,
                            "Error during audio playback",
                            e
                        )
                    }
                }
            }
    }

    suspend fun testVoice(
        text: String,
        voice: TTSVoice
    ) {

        ttsPlaybackJob?.cancel(
            CancellationException(
                "New voice test request received"
            )
        )

        ttsPlaybackJob =
            CoroutineScope(Dispatchers.IO).launch {

                speechMutex.withLock {

                    try {

                        if (isListening) {
                            sttManager.stopListening()
                            isListening = false

                            delay(200)
                        }

                        val audioData =
                            GoogleTts.synthesize(
                                text,
                                voice
                            )

                        ttsManager.playAudioData(
                            audioData
                        )

                    } catch (e: CancellationException) {

                        throw e

                    } catch (e: Exception) {

                        Log.e(
                            TAG,
                            "Error during voice test",
                            e
                        )
                    }
                }
            }
    }

    fun stop() {

        ttsPlaybackJob?.cancel(
            CancellationException(
                "Playback stopped by user"
            )
        )

        ttsManager.stop()

        Log.d(
            TAG,
            "All TTS playback stopped"
        )
    }

    /**
     * Normal Turkish speech listening.
     */
    suspend fun startListening(
        onResult: (String) -> Unit,
        onError: (String) -> Unit,
        onListeningStateChange: (Boolean) -> Unit,
        onPartialResult: (String) -> Unit
    ) {

        stop()

        speechMutex.withLock {

            try {

                if (isSpeaking) {

                    Log.d(
                        TAG,
                        "Waiting for TTS to complete"
                    )

                    while (isSpeaking) {
                        delay(100)
                    }

                    delay(250)
                }

                isListening = true

                sttManager.startListening(

                    onResult = { result ->
                        onResult(result)
                    },

                    onError = { error ->
                        isListening = false
                        onError(error)
                    },

                    onListeningStateChange = { listening ->

                        isListening = listening

                        onListeningStateChange(
                            listening
                        )
                    },

                    onPartialResult = { partialText ->

                        onPartialResult(
                            partialText
                        )
                    }
                )

            } catch (e: Exception) {

                isListening = false

                onError(
                    "Failed to start speech recognition: ${e.message}"
                )
            }
        }
    }

    /**
     * Jarvis wake-word listening.
     *
     * DeVA stays in this mode and waits for:
     *
     * "Jarvis"
     *
     * When Jarvis is detected,
     * onWakeWordDetected() is called.
     */
    fun startWakeWordListening(
        onWakeWordDetected: () -> Unit,
        onError: (String) -> Unit,
        onListeningStateChange: (Boolean) -> Unit
    ) {

        stop()

        isListening = true

        Log.d(
            TAG,
            "Starting Jarvis wake-word listener"
        )

        sttManager.startWakeWordListening(

            onWakeWordDetected = {

                Log.d(
                    TAG,
                    "Jarvis wake word detected"
                )

                isListening = false

                onWakeWordDetected()
            },

            onError = { error ->

                Log.e(
                    TAG,
                    "Jarvis wake-word error: $error"
                )

                onError(error)
            },

            onListeningStateChange = { listening ->

                isListening = listening

                onListeningStateChange(
                    listening
                )
            }
        )
    }

    fun stopListening() {

        if (isListening) {

            sttManager.stopListening()

            isListening = false
        }
    }

    fun stopSpeaking() {

        ttsManager.stop()

        isSpeaking = false

        Log.d(
            TAG,
            "Speaking explicitly stopped"
        )
    }

    fun isCurrentlySpeaking(): Boolean {
        return isSpeaking
    }

    fun isCurrentlyListening(): Boolean {
        return isListening
    }

    fun isSpeechActive(): Boolean {
        return isSpeaking || isListening
    }

    suspend fun waitForSpeechCompletion() {

        while (isSpeechActive()) {
            delay(100)
        }
    }

    fun shutdown() {

        stopListening()

        sttManager.shutdown()
    }
}           
