package com.infinitebugs.ocrpen.speech

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.annotation.StringRes
import com.infinitebugs.ocrpen.R
import java.util.Locale

/**
 * Reads text aloud with Android's built-in TextToSpeech engine using an English voice.
 * The engine is started on first use. All [Listener] callbacks run on the main thread.
 */
class SpeechController(context: Context, private val listener: Listener) {

    interface Listener {
        fun onSpeakingChanged(speaking: Boolean)

        /** Something prevented speech; [message] is a user-facing string resource. */
        fun onProblem(@StringRes message: Int)
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var engine: TextToSpeech? = null
    private var ready = false
    private var pendingText: String? = null

    private var session = 0
    private var finalUtteranceId: String? = null

    var isSpeaking = false
        private set

    /** Speaks [text], replacing anything currently being read. */
    fun speak(text: String) {
        pendingText = text
        val current = engine
        when {
            current == null -> startEngine()
            ready -> speakPending()
            // else: the engine is still starting; the text is read once it is ready.
        }
    }

    /** Stops speaking immediately. */
    fun stop() {
        pendingText = null
        runCatching { engine?.stop() }
        session++ // Late callbacks from the interrupted utterances are ignored.
        setSpeaking(false)
    }

    /** Releases the engine. Call from onDestroy. */
    fun shutdown() {
        stop()
        teardownEngine()
    }

    private fun startEngine() {
        try {
            engine = TextToSpeech(appContext) { status -> mainHandler.post { onEngineInit(status) } }
        } catch (e: Exception) {
            engine = null
            problem(R.string.tts_unavailable)
        }
    }

    private fun onEngineInit(status: Int) {
        val current = engine ?: return
        if (status != TextToSpeech.SUCCESS) {
            teardownEngine()
            problem(R.string.tts_unavailable)
            return
        }
        val result = current.setLanguage(Locale.ENGLISH)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            teardownEngine()
            problem(R.string.tts_no_english_voice)
            return
        }
        current.setOnUtteranceProgressListener(progressListener)
        ready = true
        speakPending()
    }

    private fun speakPending() {
        val current = engine ?: return
        val text = pendingText ?: return
        pendingText = null

        val limit = minOf(TextToSpeech.getMaxSpeechInputLength(), MAX_CHUNK)
        val chunks = TextChunker.chunk(text, limit)
        if (chunks.isEmpty()) return

        session++
        val prefix = "ocrpen-$session-"
        finalUtteranceId = prefix + (chunks.size - 1)
        try {
            chunks.forEachIndexed { index, chunk ->
                val mode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                if (current.speak(chunk, mode, null, prefix + index) == TextToSpeech.ERROR) {
                    error("speak() failed")
                }
            }
            setSpeaking(true)
        } catch (e: Exception) {
            runCatching { current.stop() }
            setSpeaking(false)
            problem(R.string.tts_error)
        }
    }

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) {
            val id = utteranceId ?: return
            mainHandler.post {
                if (id == finalUtteranceId) setSpeaking(false)
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            handleError(utteranceId)
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            handleError(utteranceId)
        }
    }

    private fun handleError(utteranceId: String?) {
        val id = utteranceId ?: return
        mainHandler.post {
            if (id.startsWith("ocrpen-$session-")) {
                setSpeaking(false)
                problem(R.string.tts_error)
            }
        }
    }

    private fun teardownEngine() {
        val current = engine
        engine = null
        ready = false
        pendingText = null
        if (current != null) {
            runCatching { current.setOnUtteranceProgressListener(null) }
            runCatching { current.stop() }
            runCatching { current.shutdown() }
        }
    }

    private fun setSpeaking(value: Boolean) {
        if (isSpeaking != value) {
            isSpeaking = value
            listener.onSpeakingChanged(value)
        }
    }

    private fun problem(@StringRes message: Int) {
        setSpeaking(false)
        listener.onProblem(message)
    }

    private companion object {
        /** Stay well below the engine's input limit (the platform minimum is 4000 characters). */
        const val MAX_CHUNK = 3500
    }
}
