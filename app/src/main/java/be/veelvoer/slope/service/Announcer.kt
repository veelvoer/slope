package be.veelvoer.slope.service

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

class Announcer(ctx: Context) : TextToSpeech.OnInitListener {
    private var ready = false
    private val tts = TextToSpeech(ctx, this)
    override fun onInit(status: Int) { ready = status == TextToSpeech.SUCCESS; if (ready) tts.language = Locale.getDefault() }
    fun say(text: String) { if (ready) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "slope") }
    fun shutdown() { tts.stop(); tts.shutdown() }
}
