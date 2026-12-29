package com.carbot.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

class VoiceListener(
    private val context: Context,
    private val onText: (String) -> Unit,
    private val onFail: (String) -> Unit
) {
    companion object {
        // Set by the microphone button; the bubble reads it too.
        var enabled = false
    }

    private var recognizer: SpeechRecognizer? = null
    private var active = false
    private var failures = 0
    private val handler = Handler(Looper.getMainLooper())
    private val restart = Runnable { listen() }

    fun start(delayMs: Long = 0) {
        active = true
        failures = 0
        schedule(delayMs)
    }

    fun stop() {
        active = false
        release()
    }

    private fun release() {
        handler.removeCallbacks(restart)
        recognizer?.destroy()
        recognizer = null
    }

    private fun schedule(delayMs: Long) {
        handler.removeCallbacks(restart)
        handler.postDelayed(restart, delayMs)
    }

    private fun fail(message: String) {
        enabled = false
        stop()
        onFail(message)
    }

    private fun listen() {
        if (!active || !enabled) return
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            fail("אין במכשיר שירות זיהוי דיבור")
            return
        }
        release()
        val created = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = created
        created.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                failures = 0
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                if (text != null) onText(text)
                if (active) schedule(300)
            }

            override fun onError(error: Int) {
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> schedule(300)
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> fail("אין הרשאת מיקרופון")
                    12, 13 -> fail("זיהוי דיבור בעברית לא זמין")
                    else -> {
                        // Network, server or busy errors: wait and try again.
                        failures++
                        schedule(minOf(1000L * failures, 10000L))
                    }
                }
            }

            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        created.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "he-IL")
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        )
    }
}
