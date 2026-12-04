package com.agentx.core.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class VoiceLoopState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

/**
 * Shared Android Speech-to-Text dictation and Text-to-Speech read-aloud helper
 * used across AgentX chat modules, supporting both single-shot dictation and
 * hands-free continuous conversational voice loops.
 */
class VoiceController(
    context: Context,
    private val onDictationPartial: (String) -> Unit = {},
    private val onDictationFinal: (String) -> Unit = {},
    private val onVoiceError: (String) -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _speakingMessageId = MutableStateFlow<String?>(null)
    val speakingMessageId: StateFlow<String?> = _speakingMessageId.asStateFlow()

    private val _voiceLoopState = MutableStateFlow(VoiceLoopState.IDLE)
    val voiceLoopState: StateFlow<VoiceLoopState> = _voiceLoopState.asStateFlow()

    private var loopUtteranceCallback: ((String) -> Unit)? = null
    private var loopLanguageTag: String = Locale.getDefault().toLanguageTag()
    private val queuedUtteranceIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false
    private var pendingSpeak: Pair<String, String>? = null

    val isSpeechRecognitionAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(appContext)

    fun startListening(languageTag: String = Locale.getDefault().toLanguageTag()) {
        if (_isListening.value) return
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            onVoiceError("On-device speech recognition service is unavailable on this device.")
            return
        }
        try {
            speechRecognizer?.destroy()
            val sr = SpeechRecognizer.createSpeechRecognizer(appContext)
            speechRecognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _isListening.value = true
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    _isListening.value = false
                }
                override fun onError(error: Int) {
                    _isListening.value = false
                    if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        onVoiceError("Voice input error ($error)")
                    }
                }
                override fun onResults(results: Bundle?) {
                    _isListening.value = false
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                    if (!spoken.isNullOrBlank()) {
                        val loopCb = loopUtteranceCallback
                        if (_voiceLoopState.value != VoiceLoopState.IDLE && loopCb != null) {
                            _voiceLoopState.value = VoiceLoopState.THINKING
                            loopCb(spoken)
                        } else {
                            onDictationFinal(spoken)
                        }
                    } else if (_voiceLoopState.value == VoiceLoopState.LISTENING) {
                        startListening(loopLanguageTag)
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                    if (!partial.isNullOrBlank()) onDictationPartial(partial)
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
            sr.startListening(intent)
            _isListening.value = true
        } catch (t: Throwable) {
            _isListening.value = false
            onVoiceError(t.message ?: "Failed to start voice dictation")
        }
    }

    fun stopListening() {
        _isListening.value = false
        try {
            speechRecognizer?.stopListening()
        } catch (_: Throwable) {}
    }

    fun toggleSpeak(messageId: String, rawText: String) {
        if (_speakingMessageId.value == messageId) {
            stopSpeaking()
            return
        }
        val plainText = stripMarkdownForSpeech(rawText)
        if (plainText.isBlank()) return
        if (tts == null) {
            pendingSpeak = messageId to plainText
            tts = TextToSpeech(appContext) { status ->
                ttsReady = (status == TextToSpeech.SUCCESS)
                if (ttsReady) {
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            if (_speakingMessageId.value == utteranceId) _speakingMessageId.value = null
                            if (utteranceId != null) queuedUtteranceIds.remove(utteranceId)
                            if (_voiceLoopState.value == VoiceLoopState.SPEAKING && queuedUtteranceIds.isEmpty()) {
                                _voiceLoopState.value = VoiceLoopState.LISTENING
                                startListening(loopLanguageTag)
                            }
                        }
                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            if (_speakingMessageId.value == utteranceId) _speakingMessageId.value = null
                            if (utteranceId != null) queuedUtteranceIds.remove(utteranceId)
                        }
                    })
                    pendingSpeak?.let { (id, txt) ->
                        pendingSpeak = null
                        speakNow(id, txt)
                    }
                } else {
                    pendingSpeak = null
                    _speakingMessageId.value = null
                }
            }
        } else if (ttsReady) {
            speakNow(messageId, plainText)
        } else {
            pendingSpeak = messageId to plainText
        }
    }

    fun startVoiceConversationLoop(
        languageTag: String = Locale.getDefault().toLanguageTag(),
        onUserUtterance: (String) -> Unit
    ) {
        loopLanguageTag = languageTag
        loopUtteranceCallback = onUserUtterance
        _voiceLoopState.value = VoiceLoopState.LISTENING
        stopSpeaking()
        startListening(languageTag)
    }

    fun bargeInToListen() {
        stopSpeaking()
        if (_voiceLoopState.value != VoiceLoopState.IDLE) {
            _voiceLoopState.value = VoiceLoopState.LISTENING
            startListening(loopLanguageTag)
        }
    }

    fun speakStreamingChunk(sentenceRaw: String) {
        if (_voiceLoopState.value == VoiceLoopState.IDLE) return
        val clean = stripMarkdownForSpeech(sentenceRaw)
        if (clean.isBlank()) return
        _voiceLoopState.value = VoiceLoopState.SPEAKING
        val uid = "voice_loop_${System.nanoTime()}"
        queuedUtteranceIds.add(uid)
        if (tts == null) {
            pendingSpeak = uid to clean
            tts = TextToSpeech(appContext) { status ->
                ttsReady = (status == TextToSpeech.SUCCESS)
                if (ttsReady) {
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            if (utteranceId != null) queuedUtteranceIds.remove(utteranceId)
                            if (_voiceLoopState.value == VoiceLoopState.SPEAKING && queuedUtteranceIds.isEmpty()) {
                                _voiceLoopState.value = VoiceLoopState.LISTENING
                                startListening(loopLanguageTag)
                            }
                        }
                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            if (utteranceId != null) queuedUtteranceIds.remove(utteranceId)
                        }
                    })
                    pendingSpeak?.let { (id, txt) ->
                        pendingSpeak = null
                        tts?.speak(txt, TextToSpeech.QUEUE_ADD, null, id)
                    }
                } else {
                    queuedUtteranceIds.remove(uid)
                    pendingSpeak = null
                }
            }
        } else if (ttsReady) {
            tts?.speak(clean, TextToSpeech.QUEUE_ADD, null, uid)
        }
    }

    fun stopVoiceConversationLoop() {
        _voiceLoopState.value = VoiceLoopState.IDLE
        loopUtteranceCallback = null
        queuedUtteranceIds.clear()
        stopListening()
        stopSpeaking()
    }

    fun stopSpeaking() {
        pendingSpeak = null
        queuedUtteranceIds.clear()
        _speakingMessageId.value = null
        try {
            tts?.stop()
        } catch (_: Throwable) {}
    }

    fun release() {
        stopVoiceConversationLoop()
        try { speechRecognizer?.destroy() } catch (_: Throwable) {}
        try { tts?.shutdown() } catch (_: Throwable) {}
        speechRecognizer = null
        tts = null
    }

    private fun speakNow(messageId: String, text: String) {
        _speakingMessageId.value = messageId
        val chunk = text.take(TextToSpeech.getMaxSpeechInputLength().coerceAtLeast(3800))
        tts?.speak(chunk, TextToSpeech.QUEUE_FLUSH, null, messageId)
    }

    companion object {
        private val SENTENCE_BOUNDARY_REGEX = Regex("[.!?](?:\\s+|$)")
        private val THINK_BLOCK_REGEX = Regex("<think>[\\s\\S]*?</think>")
        private val CODE_BLOCK_REGEX = Regex("```[\\s\\S]*?```")
        private val MD_PUNCT_REGEX = Regex("[`*_>#]+")
        private val WHITESPACE_REGEX = Regex("\\s+")

        fun extractCompletedSentences(buffer: String, alreadySpokenLength: Int): Pair<List<String>, Int> {
            if (alreadySpokenLength >= buffer.length) return emptyList<String>() to alreadySpokenLength
            val unconsumed = buffer.substring(alreadySpokenLength)
            val sentences = mutableListOf<String>()
            var cursor = 0
            for (match in SENTENCE_BOUNDARY_REGEX.findAll(unconsumed)) {
                val endIdx = match.range.last + 1
                val s = unconsumed.substring(cursor, endIdx).trim()
                if (s.isNotEmpty()) sentences.add(s)
                cursor = endIdx
            }
            return sentences to (alreadySpokenLength + cursor)
        }

        internal fun stripMarkdownForSpeech(raw: String): String {
            return raw
                .replace(THINK_BLOCK_REGEX, "")
                .replace(CODE_BLOCK_REGEX, " ")
                .replace(MD_PUNCT_REGEX, " ")
                .replace(WHITESPACE_REGEX, " ")
                .trim()
        }
    }
}
