package com.jarvis.app.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * In-app speech controller. SpeechRecognizer does not launch a recognition Activity:
 * it binds to the installed RecognitionService and keeps Jarvis in the foreground.
 */
class VoiceController(
    private val context: Context,
    private val onListeningState: (Boolean) -> Unit,
    private val onRmsChanged: (Float) -> Unit,
    private val onResult: (String) -> Unit,
    private val onSpeakingState: (Boolean) -> Unit,
    private val onError: (String) -> Unit
) : TextToSpeech.OnInitListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var listening = false
    private var released = false
    var continuousMode: Boolean = false

    init {
        tts = TextToSpeech(context.applicationContext, this)
        mainHandler.post { createRecognizer() }
    }

    private fun createRecognizer() {
        if (released) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            reportError("No hay un servicio de reconocimiento de voz instalado o habilitado.")
            return
        }
        try {
            speechRecognizer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }.apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        listening = true
                        onListeningState(true)
                    }
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {
                        onRmsChanged(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
                    }
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {
                        listening = false
                        onListeningState(false)
                        onRmsChanged(0f)
                    }
                    override fun onError(error: Int) {
                        listening = false
                        onListeningState(false)
                        onRmsChanged(0f)
                        val message = when (error) {
                            SpeechRecognizer.ERROR_AUDIO -> "No se pudo acceder al audio. Cierra otras apps que usen el micrófono."
                            SpeechRecognizer.ERROR_CLIENT -> "El servicio de voz se interrumpió. Vuelve a intentarlo."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Android no concedió el permiso de micrófono."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "El servicio de voz necesita conexión. Comprueba si hay reconocimiento sin conexión disponible."
                            SpeechRecognizer.ERROR_NO_MATCH -> "No se detectó una frase clara. Inténtalo otra vez."
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "El reconocimiento ya está ocupado. Espera un momento."
                            SpeechRecognizer.ERROR_SERVER -> "El servicio de reconocimiento devolvió un error."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No se detectó voz. Pulsa el micrófono para volver a hablar."
                            else -> "Error de reconocimiento ($error)."
                        }
                        reportError(message)
                    }
                    override fun onResults(results: Bundle?) {
                        listening = false
                        onListeningState(false)
                        onRmsChanged(0f)
                        val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()?.trim().orEmpty()
                        if (spoken.isNotBlank()) onResult(spoken)
                        else reportError("No se recibió texto del reconocimiento.")
                    }
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
        } catch (e: Exception) {
            reportError("No se pudo iniciar el motor de voz: ${e.localizedMessage ?: "error desconocido"}")
        }
    }

    private fun reportError(message: String) {
        mainHandler.post { if (!released) onError(message) }
    }

    override fun onInit(status: Int) {
        mainHandler.post {
            if (released) return@post
            if (status == TextToSpeech.SUCCESS) {
                val result = tts?.setLanguage(Locale("es", "ES"))
                isTtsReady = result != TextToSpeech.LANG_MISSING_DATA &&
                    result != TextToSpeech.LANG_NOT_SUPPORTED
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) { mainHandler.post { onSpeakingState(true) } }
                    override fun onDone(utteranceId: String?) {
                        mainHandler.post {
                            onSpeakingState(false)
                            if (continuousMode && !released) startListening()
                        }
                    }
                    override fun onError(utteranceId: String?) {
                        mainHandler.post { onSpeakingState(false) }
                    }
                })
            } else {
                reportError("La síntesis de voz no está disponible.")
            }
        }
    }

    fun startListening() {
        mainHandler.post {
            if (released) return@post
            if (speechRecognizer == null) createRecognizer()
            val recognizer = speechRecognizer
            if (recognizer == null) {
                reportError("El motor de voz todavía no está disponible.")
                return@post
            }
            try {
                tts?.stop()
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "es-ES")
                    putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
                recognizer.cancel()
                recognizer.startListening(intent)
            } catch (e: SecurityException) {
                reportError("Android bloqueó el micrófono. Revisa el permiso en Ajustes de la aplicación.")
            } catch (e: Exception) {
                reportError("No se pudo activar la escucha: ${e.localizedMessage ?: "error desconocido"}")
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            continuousMode = false
            try { speechRecognizer?.cancel() } catch (_: Exception) {}
            listening = false
            onListeningState(false)
            onRmsChanged(0f)
        }
    }

    fun speak(text: String) {
        mainHandler.post {
            if (released) return@post
            if (!isTtsReady) {
                reportError("La voz de salida aún no está lista. Comprueba los datos de síntesis de voz de Android.")
                return@post
            }
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), "jarvis_${System.currentTimeMillis()}")
        }
    }

    fun release() {
        released = true
        mainHandler.removeCallbacksAndMessages(null)
        try { speechRecognizer?.cancel(); speechRecognizer?.destroy() } catch (_: Exception) {}
        speechRecognizer = null
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}
        tts = null
    }
}
