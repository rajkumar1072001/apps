package com.example.service

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

class SpeechHelper(context: Context) : TextToSpeech.OnInitListener {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var initialized = false
    private var pendingUtterance: Triple<String, String, String>? = null

    private val _speakingId = MutableStateFlow<String?>(null)
    val speakingId: StateFlow<String?> = _speakingId.asStateFlow()

    init {
        runCatching {
            tts = TextToSpeech(appContext, this)
        }.onFailure {
            Log.w(TAG, "TextToSpeech unavailable: ${it.message}")
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            initialized = true
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _speakingId.value = utteranceId
                }

                override fun onDone(utteranceId: String?) {
                    if (_speakingId.value == utteranceId) {
                        _speakingId.value = null
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (_speakingId.value == utteranceId) {
                        _speakingId.value = null
                    }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    if (_speakingId.value == utteranceId) {
                        _speakingId.value = null
                    }
                }
            })
            pendingUtterance?.let { (id, text, lang) ->
                pendingUtterance = null
                speak(id, text, lang)
            }
        } else {
            Log.w(TAG, "TextToSpeech init failed with status=$status")
        }
    }

    fun speak(utteranceId: String, text: String, localeTag: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        if (_speakingId.value == utteranceId) {
            stop()
            return
        }
        val engine = tts
        if (!initialized || engine == null) {
            pendingUtterance = Triple(utteranceId, cleaned, localeTag)
            return
        }
        val locale = Locale.forLanguageTag(localeTag)
        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale("en", "IN"))
        }
        engine.setSpeechRate(0.96f)
        _speakingId.value = utteranceId
        engine.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun stop() {
        tts?.stop()
        _speakingId.value = null
    }

    fun release() {
        stop()
        tts?.shutdown()
        tts = null
        initialized = false
    }

    private companion object {
        const val TAG = "SpeechHelper"
    }
}
