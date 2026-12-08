package app.cursorphone.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

class ReplySpeaker(context: Context) : TextToSpeech.OnInitListener {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = TextToSpeech(appContext, this)
    private var ready = false
    private var pending: String? = null

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (!ready) return
        val engine = tts ?: return
        val ru = Locale("ru", "RU")
        val result = engine.setLanguage(ru)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.language = Locale.getDefault()
        }
        pending?.let {
            pending = null
            speak(it)
        }
    }

    fun speak(text: String) {
        val cleaned = text.trim()
        if (cleaned.isBlank() || cleaned == "Думаю…") return
        val engine = tts
        if (!ready || engine == null) {
            pending = cleaned
            return
        }
        engine.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, "cursor-phone-reply")
    }

    fun stop() {
        tts?.stop()
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
    }
}
