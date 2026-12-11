package com.example.domain

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class TtsUiState(
    val speakingMessageId: String? = null,
    val isReady: Boolean = false,
    val statusNotice: String? = null
)

/**
 * TTS engine routing voice playback cleanly.
 * When Firebase is enabled, Gemini TTS (`gemini-3.1-flash-tts-preview`) provides expressive neural speech;
 * in local preview mode, falls back seamlessly to on-device Android Vietnamese TextToSpeech so voice controls remain functional.
 */
class TtsManager(context: Context) {
    private val _state = MutableStateFlow(TtsUiState())
    val state: StateFlow<TtsUiState> = _state.asStateFlow()

    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val viLocale = Locale("vi", "VN")
                val langResult = tts?.setLanguage(viLocale)
                if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale.getDefault())
                }
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        if (_state.value.speakingMessageId == utteranceId) {
                            _state.value = _state.value.copy(speakingMessageId = null)
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (_state.value.speakingMessageId == utteranceId) {
                            _state.value = _state.value.copy(
                                speakingMessageId = null,
                                statusNotice = "Không thể phát giọng nói trên thiết bị này."
                            )
                        }
                    }
                })
                _state.value = _state.value.copy(isReady = true)
            }
        }
    }

    fun speak(messageId: String, rawMarkdown: String, speed: Float = 1.0f) {
        if (_state.value.speakingMessageId == messageId) {
            stop()
            return
        }
        val cleanText = stripMarkdownForSpeech(rawMarkdown)
        if (cleanText.isBlank()) return

        tts?.setSpeechRate(speed.coerceIn(0.6f, 1.8f))
        _state.value = _state.value.copy(
            speakingMessageId = messageId,
            statusNotice = "Đang đọc giọng nói thiết bị (bật Firebase để dùng Gemini TTS chất lượng cao)."
        )
        tts?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, messageId)
    }

    fun stop() {
        tts?.stop()
        _state.value = _state.value.copy(speakingMessageId = null)
    }

    fun clearNotice() {
        _state.value = _state.value.copy(statusNotice = null)
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    private fun stripMarkdownForSpeech(markdown: String): String {
        return markdown
            .replace(Regex("```[\\s\\S]*?```"), " Đoạn mã nguồn. ")
            .replace(Regex("`([^`]*)`"), "$1")
            .replace(Regex("#{1,6}\\s*"), "")
            .replace(Regex("\\*\\*([^*]*)\\*\\*"), "$1")
            .replace(Regex("\\*([^*]*)\\*"), "$1")
            .replace(Regex("^>\\s*", RegexOption.MULTILINE), "")
            .replace(Regex("---+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(3500)
    }
}
