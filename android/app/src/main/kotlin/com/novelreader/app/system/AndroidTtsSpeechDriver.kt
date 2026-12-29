package com.novelreader.app.system

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.novelreader.app.core.providers.AudioExcerptClipStore
import com.novelreader.app.core.providers.LegadoNetworkClient
import com.novelreader.app.core.providers.QingYueTtsRuntimeBridge
import com.novelreader.app.core.reader.tts.TtsDialogueRole
import com.novelreader.app.core.reader.tts.TtsEngineConfig
import com.novelreader.app.core.reader.tts.TtsEngineKind
import com.novelreader.app.core.reader.tts.TtsSpeechDriver
import com.novelreader.app.core.reader.tts.GuanyeAudioPlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Production Android speech driver implementing [TtsSpeechDriver] with zero GMS:
 * - Uses Android native `android.speech.tts.TextToSpeech` for offline/system & fallback playback.
 * - Uses HTTP synthesis (`CUSTOM_HTTP` / `OPENAI_COMPAT` / [QingYueTtsRuntimeBridge]) streamed into
 *   Media3 [MediaController] backed by [GuanyeAudioPlaybackService] for lock-screen/AVRCP media controls.
 * - Retains the last synthesized audio buffer so [AudioExcerptClipStore] can persist real audio excerpts.
 */
class AndroidTtsSpeechDriver(
    private val context: Context,
    private val scope: CoroutineScope,
    private val qingYueBridge: QingYueTtsRuntimeBridge? = null,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()
) : TtsSpeechDriver {

    private data class PendingUtterance(
        val token: Long,
        val text: String,
        val rate: Float,
        val pitch: Float,
        val onComplete: () -> Unit,
        val onError: (String) -> Unit
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val generation = AtomicLong(0L)
    private val audioCacheDir = File(context.cacheDir, "tts_audio").apply {
        mkdirs()
        // Purge any orphaned temp audio clips left behind by previous interrupted sessions
        listFiles()?.forEach { runCatching { it.delete() } }
    }

    @Volatile
    private var activeAudioFile: File? = null

    @Volatile
    private var textToSpeech: TextToSpeech? = null

    @Volatile
    private var ttsInitialized = false

    @Volatile
    private var ttsInitFailed = false

    @Volatile
    private var pendingUtterance: PendingUtterance? = null

    @Volatile
    private var activeHttpJob: Job? = null

    @Volatile
    private var mediaController: MediaController? = null

    @Volatile
    private var mediaControllerListener: Player.Listener? = null

    @Volatile
    var lastSynthesizedAudioBytes: ByteArray? = null
        private set

    override fun speak(
        text: String,
        role: TtsDialogueRole,
        rate: Float,
        pitch: Float,
        config: TtsEngineConfig,
        onComplete: () -> Unit,
        onError: (String) -> Unit
    ) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            onComplete()
            return
        }
        val token = generation.incrementAndGet()
        activeHttpJob?.cancel()

        val shouldTryRemote = when (config.activeEngine) {
            TtsEngineKind.CUSTOM_HTTP ->
                config.customHttp.urlTemplate.isNotBlank() || qingYueBridge?.listProfiles()?.any { it.enabled } == true
            TtsEngineKind.OPENAI_COMPAT -> config.openAiBaseUrl.isNotBlank()
            TtsEngineKind.EDGE_TTS -> true
            TtsEngineKind.SYSTEM -> false
        }

        if (shouldTryRemote) {
            activeHttpJob = scope.launch(Dispatchers.IO) {
                val bytes = runCatching { synthesizeRemoteAudio(cleanText, rate, pitch, config) }.getOrNull()
                if (generation.get() != token) return@launch
                if (bytes != null && bytes.isNotEmpty()) {
                    lastSynthesizedAudioBytes = bytes
                    val ext = AudioExcerptClipStore.sniffFileExtension(bytes)
                    val outFile = File(audioCacheDir, "utt_${token}.$ext")
                    outFile.writeBytes(bytes)
                    activeAudioFile?.let { prev -> if (prev != outFile) runCatching { prev.delete() } }
                    activeAudioFile = outFile
                    playViaMediaService(
                        token = token,
                        file = outFile,
                        rate = rate,
                        onComplete = {
                            if (activeAudioFile == outFile) activeAudioFile = null
                            runCatching { outFile.delete() }
                            onComplete()
                        },
                        onError = { err ->
                            if (activeAudioFile == outFile) activeAudioFile = null
                            runCatching { outFile.delete() }
                            if (config.autoFallbackToSystem) {
                                speakViaSystemTts(token, cleanText, rate, pitch, onComplete, onError)
                            } else {
                                onError(err)
                            }
                        }
                    )
                } else if (config.autoFallbackToSystem) {
                    speakViaSystemTts(token, cleanText, rate, pitch, onComplete, onError)
                } else {
                    onError("语音合成服务暂不可用")
                }
            }
            return
        }

        speakViaSystemTts(token, cleanText, rate, pitch, onComplete, onError)
    }

    override fun stop() {
        generation.incrementAndGet()
        pendingUtterance = null
        activeHttpJob?.cancel()
        activeHttpJob = null
        activeAudioFile?.let { f -> runCatching { f.delete() } }
        activeAudioFile = null
        runCatching { textToSpeech?.stop() }
        mainHandler.post {
            runCatching {
                mediaController?.let { ctrl ->
                    mediaControllerListener?.let { ctrl.removeListener(it) }
                    ctrl.stop()
                    ctrl.clearMediaItems()
                }
            }
        }
    }

    fun release() {
        stop()
        runCatching { textToSpeech?.shutdown() }
        textToSpeech = null
        ttsInitialized = false
        mainHandler.post {
            runCatching { mediaController?.release() }
            mediaController = null
        }
    }

    private fun speakViaSystemTts(
        token: Long,
        text: String,
        rate: Float,
        pitch: Float,
        onComplete: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (ttsInitFailed) {
            onError("系统语音引擎初始化失败，请检查系统 TTS 设置")
            return
        }
        val utterance = PendingUtterance(token, text, rate, pitch, onComplete, onError)
        if (!ttsInitialized) {
            pendingUtterance = utterance
            ensureSystemTtsInitialized()
            return
        }
        dispatchToSystemTts(utterance)
    }

    private fun ensureSystemTtsInitialized() {
        if (textToSpeech != null) return
        mainHandler.post {
            if (textToSpeech != null) return@post
            textToSpeech = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val engine = textToSpeech
                    val zhResult = engine?.setLanguage(Locale.SIMPLIFIED_CHINESE)
                    if (zhResult == TextToSpeech.LANG_MISSING_DATA || zhResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine.setLanguage(Locale.getDefault())
                    }
                    ttsInitialized = true
                    ttsInitFailed = false
                    pendingUtterance?.let { pending ->
                        pendingUtterance = null
                        if (generation.get() == pending.token) {
                            dispatchToSystemTts(pending)
                        }
                    }
                } else {
                    ttsInitFailed = true
                    val failed = pendingUtterance
                    pendingUtterance = null
                    failed?.onError?.invoke("系统语音引擎不可用（错误码 $status）")
                }
            }
        }
    }

    private fun dispatchToSystemTts(utterance: PendingUtterance) {
        val engine = textToSpeech ?: run {
            utterance.onError("系统语音引擎未就绪")
            return
        }
        val utteranceId = "guanye_tts_${utterance.token}_${UUID.randomUUID()}"
        engine.setSpeechRate(utterance.rate.coerceIn(0.5f, 2.5f))
        engine.setPitch(utterance.pitch.coerceIn(0.5f, 2.0f))
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit

            override fun onDone(id: String?) {
                if (id == utteranceId && generation.get() == utterance.token) {
                    mainHandler.post { utterance.onComplete() }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                if (id == utteranceId && generation.get() == utterance.token) {
                    mainHandler.post { utterance.onError("系统朗读中断") }
                }
            }

            override fun onError(id: String?, errorCode: Int) {
                if (id == utteranceId && generation.get() == utterance.token) {
                    mainHandler.post { utterance.onError("系统朗读失败（$errorCode）") }
                }
            }
        })
        val params = Bundle()
        val code = engine.speak(utterance.text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        if (code != TextToSpeech.SUCCESS) {
            utterance.onError("无法启动系统朗读（$code）")
        }
    }

    private suspend fun playViaMediaService(
        token: Long,
        file: File,
        rate: Float,
        onComplete: () -> Unit,
        onError: (String) -> Unit
    ) {
        withContext(Dispatchers.Main) {
            if (generation.get() != token) {
                file.delete()
                return@withContext
            }
            val existing = mediaController
            if (existing != null && existing.isConnected) {
                startControllerPlayback(existing, token, file, rate, onComplete, onError)
                return@withContext
            }
            val sessionToken = SessionToken(context.applicationContext, ComponentName(context.applicationContext, GuanyeAudioPlaybackService::class.java))
            val future = MediaController.Builder(context.applicationContext, sessionToken).buildAsync()
            future.addListener({
                runCatching { future.get() }
                    .onSuccess { controller ->
                        mediaController = controller
                        if (generation.get() == token) {
                            startControllerPlayback(controller, token, file, rate, onComplete, onError)
                        } else {
                            file.delete()
                        }
                    }
                    .onFailure { err ->
                        onError("后台音频服务连接失败：${err.message ?: err.javaClass.simpleName}")
                    }
            }, { r -> mainHandler.post(r) })
        }
    }

    private fun startControllerPlayback(
        controller: MediaController,
        token: Long,
        file: File,
        rate: Float,
        onComplete: () -> Unit,
        onError: (String) -> Unit
    ) {
        mediaControllerListener?.let { controller.removeListener(it) }
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (generation.get() != token) return
                if (playbackState == Player.STATE_ENDED) {
                    controller.removeListener(this)
                    onComplete()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (generation.get() != token) return
                controller.removeListener(this)
                onError(error.message ?: "音频播放失败")
            }
        }
        mediaControllerListener = listener
        controller.addListener(listener)
        controller.setPlaybackSpeed(rate.coerceIn(0.5f, 2.5f))
        controller.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
        controller.prepare()
        controller.play()
    }

    private suspend fun synthesizeRemoteAudio(text: String, rate: Float, pitch: Float, config: TtsEngineConfig): ByteArray? {
        if (config.activeEngine == TtsEngineKind.EDGE_TTS) {
            return EdgeTtsWebSocketSynthesizer.synthesizeMp3(
                client = httpClient,
                text = text,
                voiceId = config.edgeVoiceId,
                rate = rate,
                pitch = pitch
            )
        }

        if (config.activeEngine == TtsEngineKind.OPENAI_COMPAT && config.openAiBaseUrl.isNotBlank()) {
            val req = buildOpenAiSpeechRequest(text = text, rate = rate, config = config)
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                return readBoundedAudioBytes(resp.body)
            }
        }

        val activeProfile = qingYueBridge?.listProfiles()?.firstOrNull { it.enabled }
        if (activeProfile != null) {
            val synth = qingYueBridge.buildSynthesisRequest(
                profileId = activeProfile.id,
                text = text,
                rateMultiplier = rate.toDouble()
            )
            val reqBuilder = Request.Builder()
                .url(synth.url)
                .post(synth.bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            synth.headers.forEach { (k, v) -> reqBuilder.header(k, v) }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return null
                return readBoundedAudioBytes(resp.body)
            }
        }

        val tpl = config.customHttp.urlTemplate.trim()
        if (tpl.isEmpty()) return null
        val encodedText = URLEncoder.encode(text, StandardCharsets.UTF_8.name())
        val resolvedUrl = tpl
            .replace("{{text}}", encodedText)
            .replace("{{rate}}", rate.toString())
            .replace("{{voice}}", URLEncoder.encode(config.customHttp.voiceName, StandardCharsets.UTF_8.name()))
        val reqBuilder = Request.Builder().url(resolvedUrl)
        config.customHttp.headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        if (config.customHttp.method.equals("POST", ignoreCase = true)) {
            val body = config.customHttp.bodyTemplate
                .replace("{{text}}", text)
                .replace("{{rate}}", rate.toString())
                .replace("{{voice}}", config.customHttp.voiceName)
            reqBuilder.post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
        } else {
            reqBuilder.get()
        }
        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return null
            return readBoundedAudioBytes(resp.body)
        }
    }

    companion object {
        private const val MAX_AUDIO_BYTES = EdgeTtsWebSocketSynthesizer.MAX_SYNTHESIS_AUDIO_BYTES

        internal fun buildOpenAiSpeechRequest(
            text: String,
            rate: Float,
            config: TtsEngineConfig
        ): Request {
            val endpoint = config.openAiBaseUrl.trimEnd('/') + "/audio/speech"
            val bodyJson = buildJsonObject {
                put("model", config.openAiModel.ifBlank { "tts-1" })
                put("voice", config.openAiVoice.ifBlank { "alloy" })
                put("input", text)
                put("speed", rate.toDouble())
                put("response_format", config.openAiResponseFormat.ifBlank { "mp3" })
            }.toString()
            val builder = Request.Builder()
                .url(endpoint)
                .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            val key = config.openAiApiKey.trim()
            if (key.isNotEmpty()) {
                val headerVal = if (key.startsWith("Bearer ", ignoreCase = true)) key else "Bearer $key"
                builder.header("Authorization", headerVal)
            }
            return builder.build()
        }

        private fun readBoundedAudioBytes(body: okhttp3.ResponseBody?): ByteArray? =
            runCatching { LegadoNetworkClient.readBodyUpTo(body, MAX_AUDIO_BYTES) }.getOrNull()
    }
}
