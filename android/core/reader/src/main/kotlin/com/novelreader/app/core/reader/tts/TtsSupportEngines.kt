package com.novelreader.app.core.reader.tts

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

sealed class SleepTimerMode {
    data object Off : SleepTimerMode()
    data class Countdown(val totalMinutes: Int) : SleepTimerMode()
    data object EndOfChapter : SleepTimerMode()
}

data class SleepTimerState(
    val mode: SleepTimerMode = SleepTimerMode.Off,
    val remainingSeconds: Int = 0
) {
    val isActive: Boolean get() = mode != SleepTimerMode.Off

    val displayLabel: String
        get() = when (mode) {
            SleepTimerMode.Off -> "关闭"
            SleepTimerMode.EndOfChapter -> "本章结束停止"
            is SleepTimerMode.Countdown -> {
                val mins = remainingSeconds / 60
                val secs = remainingSeconds % 60
                String.format("%02d:%02d", mins, secs)
            }
        }
}

/**
 * Deterministic sleep timer supporting countdown minutes or end-of-chapter stop.
 */
class SleepTimerController(
    private val onExpired: () -> Unit = {}
) {
    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    fun startMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(1, 240)
        _state.value = SleepTimerState(
            mode = SleepTimerMode.Countdown(clamped),
            remainingSeconds = clamped * 60
        )
    }

    fun startEndOfChapter() {
        _state.value = SleepTimerState(
            mode = SleepTimerMode.EndOfChapter,
            remainingSeconds = 0
        )
    }

    fun cancel() {
        _state.value = SleepTimerState()
    }

    /** Advances countdown by [elapsedSeconds]. Returns true if the timer expired on this tick. */
    fun tickSeconds(elapsedSeconds: Int = 1): Boolean {
        val cur = _state.value
        if (cur.mode !is SleepTimerMode.Countdown || elapsedSeconds <= 0) return false
        val next = (cur.remainingSeconds - elapsedSeconds).coerceAtLeast(0)
        return if (next == 0) {
            _state.value = SleepTimerState()
            onExpired()
            true
        } else {
            _state.value = cur.copy(remainingSeconds = next)
            false
        }
    }

    /** Notifies the timer that the active chapter finished playing. Returns true if playback should stop. */
    fun onChapterCompleted(): Boolean {
        if (_state.value.mode == SleepTimerMode.EndOfChapter) {
            _state.value = SleepTimerState()
            onExpired()
            return true
        }
        return false
    }
}

enum class AmbientSoundTrackKind(
    val rawValue: String,
    val displayName: String,
    val seed: ULong
) {
    NIGHT_RAIN("nightRain", "夜雨绵绵", 0xA1B2C3D4E5F60001uL),
    FIREPLACE("fireplace", "壁炉柴火", 0xA1B2C3D4E5F60002uL),
    LIBRARY("library", "静谧书馆", 0xA1B2C3D4E5F60003uL),
    OCEAN_WAVE("oceanWave", "海浪轻涌", 0xA1B2C3D4E5F60004uL),
    BREEZE_LEAVES("breezeLeaves", "微风竹叶", 0xA1B2C3D4E5F60005uL)
}

data class AmbientTrackState(
    val kind: AmbientSoundTrackKind,
    val enabled: Boolean = false,
    val volume: Float = 0.28f
)

data class AmbientMixerState(
    val tracks: List<AmbientTrackState> = AmbientSoundTrackKind.entries.map { AmbientTrackState(it) },
    val masterVolume: Float = 1.0f
) {
    val activeTrackCount: Int get() = tracks.count { it.enabled && it.volume > 0.001f }

    fun effectiveVolume(kind: AmbientSoundTrackKind): Float {
        val track = tracks.firstOrNull { it.kind == kind } ?: return 0f
        return if (track.enabled) (track.volume * masterVolume).coerceIn(0f, 1f) else 0f
    }
}

/**
 * Multi-track ambient sound mixer supporting independent rain/fireplace/library/waves/breeze layers.
 */
class AmbientSoundMixer {
    private val _state = MutableStateFlow(AmbientMixerState())
    val state: StateFlow<AmbientMixerState> = _state.asStateFlow()

    fun toggleTrack(kind: AmbientSoundTrackKind) {
        _state.update { cur ->
            cur.copy(
                tracks = cur.tracks.map { track ->
                    if (track.kind == kind) track.copy(enabled = !track.enabled) else track
                }
            )
        }
    }

    fun setTrackEnabled(kind: AmbientSoundTrackKind, enabled: Boolean) {
        _state.update { cur ->
            cur.copy(
                tracks = cur.tracks.map { track ->
                    if (track.kind == kind) track.copy(enabled = enabled) else track
                }
            )
        }
    }

    fun setTrackVolume(kind: AmbientSoundTrackKind, volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        _state.update { cur ->
            cur.copy(
                tracks = cur.tracks.map { track ->
                    if (track.kind == kind) track.copy(volume = clamped, enabled = clamped > 0.001f) else track
                }
            )
        }
    }

    fun setMasterVolume(volume: Float) {
        _state.update { it.copy(masterVolume = volume.coerceIn(0f, 1f)) }
    }

    fun silenceAll() {
        _state.update { cur ->
            cur.copy(tracks = cur.tracks.map { it.copy(enabled = false) })
        }
    }
}
