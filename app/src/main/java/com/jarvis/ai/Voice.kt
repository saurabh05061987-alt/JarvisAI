package com.jarvis.ai

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.*
import android.speech.tts.TextToSpeech
import java.util.Locale

class Voice(private val ctx: Context, private val onText: (String) -> Unit, private val onStatus: (String) -> Unit) {
    private var tts: TextToSpeech? = null
    private var rec: SpeechRecognizer? = null

    init {
        tts = TextToSpeech(ctx) { s ->
            if (s == TextToSpeech.SUCCESS) {
                val r = tts?.setLanguage(Locale("hi", "IN"))
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED)
                    tts?.setLanguage(Locale.US)
            }
        }
    }

    fun listen() {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) { onStatus("Speech recognition available nahi"); return }
        tts?.stop()
        rec?.destroy()
        rec = SpeechRecognizer.createSpeechRecognizer(ctx).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) = onStatus("Sun raha hoon…")
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(e: Int) = onStatus("Samajh nahi aaya, dobara bolein")
                override fun onPartialResults(p: Bundle?) {}
                override fun onEvent(t: Int, p: Bundle?) {}
                override fun onResults(r: Bundle?) {
                    r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onText)
                }
            })
        }
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
        rec?.startListening(i)
    }

    fun speak(text: String) {
        tts?.speak(text.replace(Regex("[*#_`]"), ""), TextToSpeech.QUEUE_FLUSH, null, "jarvis")
    }
    fun stopSpeaking() { tts?.stop() }
    fun shutdown() { rec?.destroy(); tts?.shutdown() }
}
