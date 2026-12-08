package app.cursorphone.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

class SpeechDictation(
    context: Context,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val onListeningChanged: (Boolean) -> Unit,
) {
    private val hostContext = context
    private var recognizer: SpeechRecognizer? = null
    private var listening = false

    val isListening: Boolean get() = listening

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(hostContext)

    fun start() {
        if (!isAvailable()) {
            onError("Распознавание речи недоступно на этом устройстве")
            return
        }
        stopInternal(notify = false)
        val speech = SpeechRecognizer.createSpeechRecognizer(hostContext)
        recognizer = speech
        speech.setRecognitionListener(listener)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale("ru", "RU").toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, hostContext.packageName)
        }
        listening = true
        onListeningChanged(true)
        speech.startListening(intent)
    }

    fun stop() {
        stopInternal(notify = true)
    }

    fun destroy() {
        stopInternal(notify = false)
        recognizer?.destroy()
        recognizer = null
    }

    private fun stopInternal(notify: Boolean) {
        val speech = recognizer
        if (speech != null) {
            runCatching { speech.stopListening() }
            runCatching { speech.cancel() }
        }
        if (listening) {
            listening = false
            if (notify) onListeningChanged(false)
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit

        override fun onError(error: Int) {
            listening = false
            onListeningChanged(false)
            if (error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_NO_MATCH) {
                return
            }
            onError(errorLabel(error))
        }

        override fun onResults(results: Bundle?) {
            listening = false
            onListeningChanged(false)
            val text = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotBlank()) onFinal(text)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotBlank()) onPartial(text)
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun errorLabel(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Ошибка микрофона"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Нет доступа к микрофону"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Нужен интернет для распознавания"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Распознавание занято, попробуй ещё раз"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Не услышала речь"
        else -> "Не удалось распознать речь ($code)"
    }
}
