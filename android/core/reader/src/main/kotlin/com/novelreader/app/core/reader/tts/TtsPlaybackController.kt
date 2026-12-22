package com.novelreader.app.core.reader.tts

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class TtsPlaybackStatus {
    IDLE,
    BUFFERING,
    PLAYING,
    PAUSED,
    ERROR
}

data class TtsPlaybackState(
    val bookId: String = "",
    val bookTitle: String = "",
    val chapterIndex: Int = 0,
    val chapterTitle: String = "",
    val paragraphs: List<String> = emptyList(),
    val currentParagraphIndex: Int = 0,
    val activeSegmentIndex: Int = 0,
    val status: TtsPlaybackStatus = TtsPlaybackStatus.IDLE,
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val engineConfig: TtsEngineConfig = TtsEngineConfig(),
    val smartSpeed: AudioSmartSpeedConfig = AudioSmartSpeedConfig(),
    val sleepTimer: SleepTimerState = SleepTimerState(),
    val ambientMixer: AmbientMixerState = AmbientMixerState(),
    val errorMessage: String? = null
) {
    val currentParagraphText: String
        get() = paragraphs.getOrNull(currentParagraphIndex).orEmpty()

    val isPlaying: Boolean
        get() = status == TtsPlaybackStatus.PLAYING || status == TtsPlaybackStatus.BUFFERING
}

/**
 * Platform speech output abstraction so [TtsPlaybackController] is 100% deterministic in JVM tests
 * and plugs directly into Android `TextToSpeech` / EdgeTTS / Media3 at runtime.
 */
interface TtsSpeechDriver {
    fun speak(
        text: String,
        role: TtsDialogueRole,
        rate: Float,
        pitch: Float,
        config: TtsEngineConfig,
        onComplete: () -> Unit,
        onError: (String) -> Unit
    )

    fun stop()
}

/**
 * Pure-Kotlin TTS & Audiobook playback state machine coordinating dialogue splitting,
 * sleep timer, ambient mixer, smart-speed settings, and paragraph/chapter progression.
 */
class TtsPlaybackController(
    private val driver: TtsSpeechDriver? = null,
    private val onRequestNextChapter: (() -> Unit)? = null,
    private val onParagraphChanged: (chapterIndex: Int, paragraphIndex: Int) -> Unit = { _, _ -> }
) {
    val sleepTimerController = SleepTimerController(onExpired = { pause() })
    val ambientMixer = AmbientSoundMixer()

    private val _state = MutableStateFlow(TtsPlaybackState())
    val state: StateFlow<TtsPlaybackState> = _state.asStateFlow()

    private var activeSegments: List<TtsDialogueSegment> = emptyList()

    fun loadChapter(
        bookId: String,
        bookTitle: String,
        chapterIndex: Int,
        chapterTitle: String,
        chapterContent: String,
        startParagraphIndex: Int = 0,
        autoPlay: Boolean = false
    ) {
        driver?.stop()
        val paragraphs = chapterContent
            .replace("\r\n", "\n")
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val clampedIdx = startParagraphIndex.coerceIn(0, (paragraphs.size - 1).coerceAtLeast(0))
        _state.update {
            it.copy(
                bookId = bookId,
                bookTitle = bookTitle,
                chapterIndex = chapterIndex,
                chapterTitle = chapterTitle,
                paragraphs = paragraphs,
                currentParagraphIndex = clampedIdx,
                activeSegmentIndex = 0,
                status = if (autoPlay && paragraphs.isNotEmpty()) TtsPlaybackStatus.PLAYING else TtsPlaybackStatus.IDLE,
                errorMessage = null
            )
        }
        if (autoPlay && paragraphs.isNotEmpty()) {
            speakCurrentParagraph()
        }
    }

    fun play() {
        val cur = _state.value
        if (cur.paragraphs.isEmpty()) return
        _state.update { it.copy(status = TtsPlaybackStatus.PLAYING, errorMessage = null) }
        speakCurrentParagraph()
    }

    fun pause() {
        driver?.stop()
        _state.update {
            if (it.status == TtsPlaybackStatus.IDLE) it
            else it.copy(status = TtsPlaybackStatus.PAUSED)
        }
    }

    fun togglePlayPause() {
        if (_state.value.isPlaying) pause() else play()
    }

    fun stop() {
        driver?.stop()
        sleepTimerController.cancel()
        _state.update {
            it.copy(
                status = TtsPlaybackStatus.IDLE,
                sleepTimer = sleepTimerController.state.value,
                errorMessage = null
            )
        }
    }

    fun nextParagraph(): Boolean {
        val cur = _state.value
        if (cur.currentParagraphIndex + 1 < cur.paragraphs.size) {
            jumpToParagraph(cur.currentParagraphIndex + 1)
            return true
        }
        val shouldStop = sleepTimerController.onChapterCompleted()
        syncSupportState()
        if (shouldStop) {
            pause()
            return false
        }
        onRequestNextChapter?.invoke()
        return false
    }

    fun previousParagraph(): Boolean {
        val cur = _state.value
        if (cur.currentParagraphIndex > 0) {
            jumpToParagraph(cur.currentParagraphIndex - 1)
            return true
        }
        return false
    }

    fun jumpToParagraph(paragraphIndex: Int) {
        val cur = _state.value
        if (paragraphIndex !in cur.paragraphs.indices) return
        val wasPlaying = cur.isPlaying
        driver?.stop()
        _state.update {
            it.copy(
                currentParagraphIndex = paragraphIndex,
                activeSegmentIndex = 0,
                errorMessage = null
            )
        }
        onParagraphChanged(cur.chapterIndex, paragraphIndex)
        if (wasPlaying) {
            speakCurrentParagraph()
        }
    }

    fun setSpeechRate(rate: Float) {
        _state.update { it.copy(speechRate = rate.coerceIn(0.5f, 2.5f)) }
    }

    fun setPitch(pitch: Float) {
        _state.update { it.copy(pitch = pitch.coerceIn(0.5f, 2.0f)) }
    }

    fun updateEngineConfig(transform: (TtsEngineConfig) -> TtsEngineConfig) {
        _state.update { it.copy(engineConfig = transform(it.engineConfig)) }
    }

    fun updateSmartSpeed(transform: (AudioSmartSpeedConfig) -> AudioSmartSpeedConfig) {
        _state.update { it.copy(smartSpeed = transform(it.smartSpeed)) }
    }

    fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerController.startMinutes(minutes)
        syncSupportState()
    }

    fun setSleepTimerEndOfChapter() {
        sleepTimerController.startEndOfChapter()
        syncSupportState()
    }

    fun cancelSleepTimer() {
        sleepTimerController.cancel()
        syncSupportState()
    }

    fun tickSleepTimerSeconds(seconds: Int = 1) {
        sleepTimerController.tickSeconds(seconds)
        syncSupportState()
    }

    fun toggleAmbientTrack(kind: AmbientSoundTrackKind) {
        ambientMixer.toggleTrack(kind)
        syncSupportState()
    }

    fun setAmbientTrackVolume(kind: AmbientSoundTrackKind, volume: Float) {
        ambientMixer.setTrackVolume(kind, volume)
        syncSupportState()
    }

    private fun syncSupportState() {
        _state.update {
            it.copy(
                sleepTimer = sleepTimerController.state.value,
                ambientMixer = ambientMixer.state.value
            )
        }
    }

    private fun speakCurrentParagraph() {
        val cur = _state.value
        val paragraph = cur.currentParagraphText
        if (paragraph.isEmpty()) return
        onParagraphChanged(cur.chapterIndex, cur.currentParagraphIndex)

        activeSegments = if (cur.engineConfig.canSplitVoices) {
            TtsDialogueSplitter.segments(paragraph)
                ?: listOf(TtsDialogueSegment(TtsDialogueRole.NARRATION, paragraph))
        } else {
            listOf(TtsDialogueSegment(TtsDialogueRole.NARRATION, paragraph))
        }
        speakSegmentAt(0)
    }

    private fun speakSegmentAt(segmentIndex: Int) {
        val cur = _state.value
        if (!cur.isPlaying) return
        val segment = activeSegments.getOrNull(segmentIndex)
        if (segment == null) {
            nextParagraph()
            return
        }
        _state.update { it.copy(activeSegmentIndex = segmentIndex) }
        val activeDriver = driver ?: return
        val effectiveConfig = cur.engineConfig.voiceFor(segment.role)
        val effectiveRate = cur.engineConfig.rateFor(segment.role, cur.speechRate)
        activeDriver.speak(
            text = segment.text,
            role = segment.role,
            rate = effectiveRate,
            pitch = cur.pitch,
            config = effectiveConfig,
            onComplete = {
                if (_state.value.isPlaying) {
                    speakSegmentAt(segmentIndex + 1)
                }
            },
            onError = { msg ->
                _state.update { it.copy(status = TtsPlaybackStatus.ERROR, errorMessage = msg) }
            }
        )
    }
}
