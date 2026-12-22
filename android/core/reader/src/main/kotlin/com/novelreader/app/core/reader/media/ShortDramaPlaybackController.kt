package com.novelreader.app.core.reader.media

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class VideoSubtitleCue(
    val startTimeSeconds: Double,
    val endTimeSeconds: Double,
    val text: String
)

/**
 * External subtitle parser supporting SRT, WebVTT, and ASS/SSA,
 * matching iOS `VideoSubtitleParser` in `VideoSubtitleAndCache.swift` 1:1.
 */
object VideoSubtitleParser {

    fun parse(rawText: String): List<VideoSubtitleCue> {
        val normalized = rawText
            .replace("\uFEFF", "")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        return if (normalized.contains("[Events]") || normalized.contains("Dialogue:")) {
            parseAss(normalized)
        } else {
            parseSrtOrVtt(normalized)
        }
    }

    fun activeCue(
        cues: List<VideoSubtitleCue>,
        playbackTimeSeconds: Double,
        offsetSeconds: Double = 0.0
    ): VideoSubtitleCue? {
        if (cues.isEmpty()) return null
        val t = playbackTimeSeconds + offsetSeconds
        var lo = 0
        var hi = cues.lastIndex
        var candidate = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (cues[mid].startTimeSeconds <= t) {
                candidate = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        if (candidate < 0) return null
        var idx = candidate
        while (idx >= 0 && candidate - idx < 4) {
            val cue = cues[idx]
            if (t >= cue.startTimeSeconds && t <= cue.endTimeSeconds) return cue
            idx--
        }
        return null
    }

    private fun parseSrtOrVtt(text: String): List<VideoSubtitleCue> {
        val blocks = text.split("\n\n")
        val cues = ArrayList<VideoSubtitleCue>(blocks.size)
        for (block in blocks) {
            val lines = block.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
            val timingIdx = lines.indexOfFirst { it.contains("-->") }
            if (timingIdx < 0) continue
            val parts = lines[timingIdx].split("-->")
            if (parts.size < 2) continue
            val start = parseTimestamp(parts[0]) ?: continue
            val endToken = parts[1].trim().substringBefore(' ')
            val end = parseTimestamp(endToken) ?: continue
            if (end <= start) continue
            val body = lines.subList(timingIdx + 1, lines.size)
                .map { stripMarkup(it) }
                .filter { it.isNotEmpty() }
            if (body.isEmpty()) continue
            cues.add(VideoSubtitleCue(start, end, body.joinToString("\n")))
        }
        return cues.sortedBy { it.startTimeSeconds }
    }

    private fun parseAss(text: String): List<VideoSubtitleCue> {
        val cues = ArrayList<VideoSubtitleCue>()
        for (rawLine in text.split('\n')) {
            val line = rawLine.trim()
            if (!line.startsWith("Dialogue:")) continue
            val payload = line.removePrefix("Dialogue:")
            val fields = ArrayList<String>(9)
            var cursor = 0
            for (i in 0 until 9) {
                val comma = payload.indexOf(',', startIndex = cursor)
                if (comma < 0) break
                fields.add(payload.substring(cursor, comma).trim())
                cursor = comma + 1
            }
            if (fields.size < 9) continue
            val start = parseTimestamp(fields[1]) ?: continue
            val end = parseTimestamp(fields[2]) ?: continue
            if (end <= start) continue
            val rawDialogue = payload.substring(cursor)
                .replace("\\N", "\n")
                .replace("\\n", "\n")
                .replace("\\h", " ")
            val cleaned = stripMarkup(rawDialogue).trim()
            if (cleaned.isNotEmpty()) {
                cues.add(VideoSubtitleCue(start, end, cleaned))
            }
        }
        return cues.sortedBy { it.startTimeSeconds }
    }

    private fun parseTimestamp(raw: String): Double? {
        val clean = raw.trim().replace(',', '.')
        val parts = clean.split(':').mapNotNull { it.toDoubleOrNull() }
        return when (parts.size) {
            3 -> parts[0] * 3600.0 + parts[1] * 60.0 + parts[2]
            2 -> parts[0] * 60.0 + parts[1]
            else -> null
        }
    }

    private fun stripMarkup(input: String): String {
        var out = input
        while (true) {
            val open = out.indexOf('{')
            if (open < 0) break
            val close = out.indexOf('}', startIndex = open)
            if (close < 0) break
            out = out.removeRange(open..close)
        }
        while (true) {
            val open = out.indexOf('<')
            if (open < 0) break
            val close = out.indexOf('>', startIndex = open)
            if (close < 0) break
            out = out.removeRange(open..close)
        }
        return out.trim()
    }
}

data class ShortDramaEpisode(
    val index: Int,
    val title: String,
    val videoUrl: String,
    val subtitleRawText: String? = null,
    val durationSeconds: Double = 0.0
)

data class ShortDramaPlaybackState(
    val bookId: String = "",
    val seriesTitle: String = "",
    val episodes: List<ShortDramaEpisode> = emptyList(),
    val currentEpisodeIndex: Int = 0,
    val isPlaying: Boolean = false,
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double = 0.0,
    val playbackSpeed: Float = 1.0f,
    val subtitlesEnabled: Boolean = true,
    val subtitleOffsetSeconds: Double = 0.0,
    val activeCues: List<VideoSubtitleCue> = emptyList(),
    val skipIntroSeconds: Double = 0.0
) {
    val currentEpisode: ShortDramaEpisode?
        get() = episodes.getOrNull(currentEpisodeIndex)

    val activeSubtitleText: String?
        get() = if (!subtitlesEnabled) null else {
            VideoSubtitleParser.activeCue(activeCues, positionSeconds, subtitleOffsetSeconds)?.text
        }
}

/**
 * Pure-Kotlin Short-Drama episode & subtitle state controller.
 */
class ShortDramaPlaybackController(
    bookId: String,
    seriesTitle: String,
    episodes: List<ShortDramaEpisode>,
    initialEpisodeIndex: Int = 0
) {
    private val _state = MutableStateFlow(
        ShortDramaPlaybackState(
            bookId = bookId,
            seriesTitle = seriesTitle,
            episodes = episodes
        )
    )
    val state: StateFlow<ShortDramaPlaybackState> = _state.asStateFlow()

    init {
        if (episodes.isNotEmpty()) {
            selectEpisode(initialEpisodeIndex.coerceIn(0, episodes.lastIndex), autoPlay = false)
        }
    }

    fun selectEpisode(index: Int, autoPlay: Boolean = true) {
        val ep = _state.value.episodes.getOrNull(index) ?: return
        val cues = ep.subtitleRawText?.let { VideoSubtitleParser.parse(it) }.orEmpty()
        val startPos = effectiveStartPosition(
            resumeSeconds = null,
            skipIntroSeconds = _state.value.skipIntroSeconds,
            durationSeconds = ep.durationSeconds
        )
        _state.update {
            it.copy(
                currentEpisodeIndex = index,
                positionSeconds = startPos,
                durationSeconds = ep.durationSeconds,
                activeCues = cues,
                isPlaying = autoPlay
            )
        }
    }

    fun nextEpisode(): Boolean {
        val next = _state.value.currentEpisodeIndex + 1
        if (next !in _state.value.episodes.indices) return false
        selectEpisode(next, autoPlay = true)
        return true
    }

    fun setPlaying(playing: Boolean) {
        _state.update { it.copy(isPlaying = playing) }
    }

    fun updatePosition(positionSeconds: Double, durationSeconds: Double = _state.value.durationSeconds) {
        _state.update {
            it.copy(
                positionSeconds = positionSeconds.coerceAtLeast(0.0),
                durationSeconds = durationSeconds.coerceAtLeast(0.0)
            )
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        _state.update { it.copy(playbackSpeed = speed.coerceIn(0.5f, 2.5f)) }
    }

    fun setSubtitlesEnabled(enabled: Boolean) {
        _state.update { it.copy(subtitlesEnabled = enabled) }
    }

    fun setSubtitleOffset(offsetSeconds: Double) {
        _state.update { it.copy(subtitleOffsetSeconds = offsetSeconds.coerceIn(-10.0, 10.0)) }
    }

    companion object {
        fun effectiveStartPosition(
            resumeSeconds: Double?,
            skipIntroSeconds: Double,
            durationSeconds: Double
        ): Double {
            if (resumeSeconds != null && resumeSeconds > 0.0) return resumeSeconds
            if (skipIntroSeconds <= 0.0) return 0.0
            if (durationSeconds > 0.0 && skipIntroSeconds >= durationSeconds - 5.0) return 0.0
            return skipIntroSeconds
        }
    }
}
