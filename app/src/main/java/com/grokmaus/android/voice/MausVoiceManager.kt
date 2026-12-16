package com.grokmaus.android.voice

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.grokmaus.android.data.MausApiClient
import com.grokmaus.android.data.ServerConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

class MausVoiceManager(
    private val context: Context,
    private val api: MausApiClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _speakingMessageId = MutableStateFlow<String?>(null)
    val speakingMessageId: StateFlow<String?> = _speakingMessageId.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var localTts: TextToSpeech? = null
    @Volatile
    private var localTtsInitStarted = false
    @Volatile
    private var localTtsReady = false
    private var pendingLocalSpeech: Pair<String, String>? = null
    private var generation = 0

    private fun ensureLocalTtsInitialized() {
        if (localTtsInitStarted) return
        localTtsInitStarted = true
        localTts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = localTts?.setLanguage(Locale.CHINA)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    localTts?.setLanguage(Locale.getDefault())
                }
                localTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        scope.launch {
                            if (_speakingMessageId.value == utteranceId) {
                                _speakingMessageId.value = null
                            }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        scope.launch {
                            if (_speakingMessageId.value == utteranceId) {
                                _speakingMessageId.value = null
                            }
                        }
                    }
                })
                localTtsReady = true
                pendingLocalSpeech?.let { (id, text) ->
                    pendingLocalSpeech = null
                    speakWithLocalTts(id, text)
                }
            }
        }
    }

    fun speak(
        messageId: String,
        markdownText: String,
        botVoiceId: String?,
        connection: ServerConnection?,
        preferComputerVoice: Boolean
    ) {
        if (_speakingMessageId.value == messageId) {
            stopSpeaking()
            return
        }
        val cleanText = sanitizeForSpeech(markdownText)
        if (cleanText.isBlank()) return

        stopSpeaking()
        val currentGen = ++generation
        _speakingMessageId.value = messageId

        if (preferComputerVoice && connection != null && !connection.isDemo) {
            scope.launch {
                val audioBytes = withContext(Dispatchers.IO) {
                    tryFetchComputerAudio(connection, cleanText, botVoiceId)
                }
                if (currentGen != generation) return@launch
                if (audioBytes != null && audioBytes.isNotEmpty()) {
                    playAudioBytes(messageId, audioBytes, currentGen)
                } else {
                    speakWithLocalTts(messageId, cleanText)
                }
            }
        } else {
            speakWithLocalTts(messageId, cleanText)
        }
    }

    private suspend fun tryFetchComputerAudio(
        conn: ServerConnection,
        text: String,
        botVoiceId: String?
    ): ByteArray? {
        return runCatching {
            val resolvedVoice = botVoiceId?.takeIf { it.isNotBlank() }
                ?: run {
                    val (configured, defaultVoice) = api.fetchConfigTtsVoice(conn).getOrNull() ?: (false to null)
                    if (!configured) return@runCatching null
                    defaultVoice?.takeIf { it.isNotBlank() }
                        ?: api.fetchVoices(conn).getOrNull()?.firstOrNull()?.id
                }
                ?: return@runCatching null

            api.synthesizeSpeech(conn, text, resolvedVoice).getOrNull()
        }.getOrNull()
    }

    private fun playAudioBytes(messageId: String, bytes: ByteArray, currentGen: Int) {
        runCatching {
            val tmpFile = File(context.cacheDir, "maus_tts_${UUID.randomUUID()}.mp3")
            tmpFile.writeBytes(bytes)
            val player = MediaPlayer()
            mediaPlayer = player
            player.setDataSource(tmpFile.absolutePath)
            player.setOnCompletionListener {
                tmpFile.delete()
                if (currentGen == generation && _speakingMessageId.value == messageId) {
                    _speakingMessageId.value = null
                }
                player.release()
                if (mediaPlayer === player) mediaPlayer = null
            }
            player.setOnErrorListener { _, _, _ ->
                tmpFile.delete()
                player.release()
                if (mediaPlayer === player) mediaPlayer = null
                if (currentGen == generation) {
                    _speakingMessageId.value = null
                }
                true
            }
            player.prepare()
            player.start()
        }.onFailure {
            Log.w(TAG, "Computer TTS playback failed, fallback to local TTS: ${it.message}")
            if (currentGen == generation) {
                _speakingMessageId.value = null
            }
        }
    }

    private fun speakWithLocalTts(messageId: String, cleanText: String) {
        ensureLocalTtsInitialized()
        if (!localTtsReady) {
            pendingLocalSpeech = messageId to cleanText
            return
        }
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, messageId)
        }
        val code = localTts?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, params, messageId)
        if (code != TextToSpeech.SUCCESS) {
            _speakingMessageId.value = null
        }
    }

    fun stopSpeaking() {
        generation++
        pendingLocalSpeech = null
        _speakingMessageId.value = null
        runCatching {
            mediaPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        }
        mediaPlayer = null
        runCatching { localTts?.stop() }
    }

    fun release() {
        stopSpeaking()
        runCatching { localTts?.shutdown() }
        localTts = null
        localTtsInitStarted = false
        localTtsReady = false
    }

    companion object {
        private const val TAG = "MausVoiceManager"

        fun sanitizeForSpeech(markdown: String): String {
            return markdown
                .replace(Regex("```[\\s\\S]*?```"), "（此处包含一段代码）")
                .replace(Regex("`([^`]+)`"), "$1")
                .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
                .replace(Regex("https?://\\S+"), "链接")
                .replace(Regex("^[#>*\\-]+\\s*", RegexOption.MULTILINE), "")
                .replace(Regex("\\s+"), " ")
                .trim()
        }
    }
}

class SpeechDictationController(private val context: Context) {

    private var recognizer: SpeechRecognizer? = null
    private var activeCallback: ((String, Boolean) -> Unit)? = null

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun createFallbackIntent(): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.CHINA.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "请说出要发送给 Bot 的内容")
        }
    }

    fun start(
        onPartialOrFinal: (text: String, isFinal: Boolean) -> Unit,
        onRmsChanged: (Float) -> Unit,
        onError: (String) -> Unit
    ): Boolean {
        if (!isAvailable()) return false
        stop()
        activeCallback = onPartialOrFinal

        val sr = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                onRmsChanged(rmsdB)
            }

            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}

            override fun onError(error: Int) {
                val msg = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "麦克风录音失败"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "缺少录音权限"
                    SpeechRecognizer.ERROR_NO_MATCH -> "未听清，请再说一次"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "未检测到语音输入"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "语音识别网络异常"
                    else -> "语音识别中断 ($error)"
                }
                onError(msg)
            }

            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                activeCallback?.invoke(text, true)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (text.isNotEmpty()) {
                    activeCallback?.invoke(text, false)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.CHINA.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        sr.startListening(intent)
        return true
    }

    fun stop() {
        runCatching {
            recognizer?.stopListening()
            recognizer?.destroy()
        }
        recognizer = null
        activeCallback = null
    }
}
