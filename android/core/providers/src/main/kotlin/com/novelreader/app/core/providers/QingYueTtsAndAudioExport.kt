package com.novelreader.app.core.providers

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

// MARK: - 1. QingYue TTS Runtime Bridge (Zero GMS, Isolated Credentials & Cookies)

@Serializable
data class QingYueReadBookSnapshot(
    val bookUrl: String = "",
    val name: String = "",
    val durChapterIndex: Int = 0,
    val chapterTitle: String = ""
) {
    fun toJson(): String = LegadoBookSource.legadoJson.encodeToString(serializer(), this)
}

@Serializable
data class QingYueTtsConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val endpointUrl: String,
    val htmlScript: String = "",
    val voiceId: String = "",
    val speechRate: Double = 1.0,
    val customHeaders: Map<String, String> = emptyMap(),
    val enabled: Boolean = true
) {
    val effectiveSourceKey: String
        get() = "qingyue-tts://${id.trim().ifEmpty { name.trim() }}"
}

/**
 * Isolated credential/loginInfo storage contract for QingYue TTS profiles.
 * Backed by Android Keystore in `:app` and [InMemoryQingYueCredentialStore] in JVM tests.
 */
interface QingYueCredentialStore {
    fun readCredentials(sourceKey: String): Map<String, String>
    fun writeCredentials(sourceKey: String, values: Map<String, String>)
    fun deleteCredentials(sourceKey: String)
}

class InMemoryQingYueCredentialStore : QingYueCredentialStore {
    private val map = ConcurrentHashMap<String, Map<String, String>>()

    override fun readCredentials(sourceKey: String): Map<String, String> =
        map[sourceKey.trim()].orEmpty()

    override fun writeCredentials(sourceKey: String, values: Map<String, String>) {
        val key = sourceKey.trim()
        if (key.isEmpty()) return
        if (values.isEmpty()) map.remove(key) else map[key] = values.toMap()
    }

    override fun deleteCredentials(sourceKey: String) {
        map.remove(sourceKey.trim())
    }
}

data class QingYueSynthesisRequest(
    val url: String,
    val method: String,
    val headers: Map<String, String>,
    val bodyJson: String,
    val sourceKey: String,
    val voiceId: String,
    val speechRate: Double
)

/**
 * Clean profile registry, isolated credential/cookie manager, and synthesis request builder
 * mirroring iOS `QingYueTTSRuntime.swift` (zero GMS).
 */
class QingYueTtsRuntimeBridge(
    private val cookieJar: LegadoCookieJar = LegadoCookieJar(),
    private val credentialStore: QingYueCredentialStore = InMemoryQingYueCredentialStore()
) {
    private val profiles = ConcurrentHashMap<String, QingYueTtsConfig>()

    @Volatile
    var activeReadBook: QingYueReadBookSnapshot = QingYueReadBookSnapshot()

    fun registerProfile(config: QingYueTtsConfig) {
        profiles[config.id] = config
    }

    fun getProfile(profileId: String): QingYueTtsConfig? = profiles[profileId]

    fun listProfiles(): List<QingYueTtsConfig> = profiles.values.sortedBy { it.name }

    /** Removes a profile and purges its isolated cookies and credentials. */
    fun removeProfile(profileId: String): Boolean {
        val removed = profiles.remove(profileId) ?: return false
        cookieJar.purgeSourceState(removed.effectiveSourceKey)
        credentialStore.deleteCredentials(removed.effectiveSourceKey)
        return true
    }

    fun saveProfileCredentials(profileId: String, formValues: Map<String, String>) {
        val profile = profiles[profileId] ?: return
        val merged = credentialStore.readCredentials(profile.effectiveSourceKey).toMutableMap()
        for ((k, v) in formValues) {
            if (v.isNotBlank() || !merged.containsKey(k)) {
                merged[k] = v.trim()
            }
        }
        credentialStore.writeCredentials(profile.effectiveSourceKey, merged)
    }

    fun readProfileCredentials(profileId: String): Map<String, String> {
        val profile = profiles[profileId] ?: return emptyMap()
        return credentialStore.readCredentials(profile.effectiveSourceKey)
    }

    fun setProfileCookie(profileId: String, rawCookieHeader: String) {
        val profile = profiles[profileId] ?: return
        cookieJar.setRawCookieString(profile.effectiveSourceKey, profile.endpointUrl, rawCookieHeader)
    }

    fun buildSynthesisRequest(
        profileId: String,
        text: String,
        rateMultiplier: Double? = null,
        speaker: String? = null,
        gender: String? = null
    ): QingYueSynthesisRequest {
        val profile = profiles[profileId]
            ?: throw BookProviderException.NotConfigured("未找到轻悦语音配置：$profileId")
        val endpoint = profile.endpointUrl.trim()
        if (!endpoint.startsWith("http://", true) && !endpoint.startsWith("https://", true)) {
            throw BookProviderException.NotConfigured("轻悦语音接口地址无效：$endpoint")
        }

        val effectiveRate = (rateMultiplier ?: profile.speechRate).coerceIn(0.5, 2.5)
        val effectiveVoice = speaker?.takeIf { it.isNotBlank() } ?: profile.voiceId
        val creds = credentialStore.readCredentials(profile.effectiveSourceKey)

        val headers = linkedMapOf<String, String>()
        headers["Content-Type"] = "application/json; charset=utf-8"
        headers.putAll(profile.customHeaders)
        val apiKey = creds["apiKey"] ?: creds["token"] ?: creds["authorization"]
        if (!apiKey.isNullOrBlank() && headers.keys.none { it.equals("Authorization", ignoreCase = true) }) {
            headers["Authorization"] = if (apiKey.startsWith("Bearer ", ignoreCase = true)) apiKey else "Bearer $apiKey"
        }
        val cookieHeader = cookieJar.getCookieHeader(profile.effectiveSourceKey, endpoint)
        if (cookieHeader.isNotEmpty() && headers.keys.none { it.equals("Cookie", ignoreCase = true) }) {
            headers["Cookie"] = cookieHeader
        }

        val body = buildJsonObject {
            put("text", text)
            put("voice", effectiveVoice)
            put("rate", effectiveRate)
            if (!gender.isNullOrBlank()) put("gender", gender)
            if (activeReadBook.name.isNotBlank()) {
                put("bookTitle", activeReadBook.name)
                put("chapterIndex", activeReadBook.durChapterIndex)
            }
        }.toString()

        return QingYueSynthesisRequest(
            url = endpoint,
            method = "POST",
            headers = headers,
            bodyJson = body,
            sourceKey = profile.effectiveSourceKey,
            voiceId = effectiveVoice,
            speechRate = effectiveRate
        )
    }
}

// MARK: - 2. Audio Excerpt Clip Store (1-Tap Audio + Text Capture)

@Serializable
data class AudioExcerptClip(
    val id: String = UUID.randomUUID().toString(),
    val noteId: String,
    val bookId: String = "",
    val bookTitle: String = "",
    val chapterIndex: Int = 0,
    val chapterTitle: String = "",
    val excerptText: String = "",
    val fileName: String,
    val durationSeconds: Double,
    val voiceLabel: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
) {
    val formattedDuration: String
        get() {
            val secs = maxOf(1, durationSeconds.roundToInt())
            return if (secs < 60) "${secs}秒" else "%d:%02d".format(secs / 60, secs % 60)
        }
}

/**
 * Persists short audio+text excerpt clips captured during TTS listening alongside reader notes
 * (matching iOS `AudioExcerptClipStore.swift`).
 */
class AudioExcerptClipStore(
    private val directory: File
) {
    private val lock = Any()
    private val indexFile = File(directory, "index.json")
    private val clipsByNoteId = LinkedHashMap<String, AudioExcerptClip>()

    init {
        loadIndex()
    }

    fun getClip(noteId: String): AudioExcerptClip? = synchronized(lock) { clipsByNoteId[noteId] }

    fun clipFile(noteId: String): File? = synchronized(lock) {
        clipsByNoteId[noteId]?.let { File(directory, it.fileName) }?.takeIf { it.exists() }
    }

    fun listAll(): List<AudioExcerptClip> = synchronized(lock) {
        clipsByNoteId.values.sortedByDescending { it.createdAtMs }
    }

    fun listForBook(bookId: String): List<AudioExcerptClip> = synchronized(lock) {
        clipsByNoteId.values.filter { it.bookId == bookId }.sortedByDescending { it.createdAtMs }
    }

    fun saveClip(
        audioBytes: ByteArray,
        noteId: String,
        voiceLabel: String,
        bookId: String = "",
        bookTitle: String = "",
        chapterIndex: Int = 0,
        chapterTitle: String = "",
        excerptText: String = "",
        durationHintSeconds: Double? = null
    ): AudioExcerptClip {
        if (audioBytes.isEmpty()) {
            throw BookProviderException.ParseError("音频片段为空")
        }
        directory.mkdirs()
        val safeNoteId = noteId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.ifEmpty { UUID.randomUUID().toString() }
        val ext = sniffFileExtension(audioBytes)
        val fileName = "$safeNoteId.$ext"
        val destFile = File(directory, fileName)
        destFile.writeBytes(audioBytes)

        val measuredDuration = durationHintSeconds?.takeIf { it > 0.0 }
            ?: maxOf(1.0, audioBytes.size.toDouble() / 16_000.0)

        val clip = AudioExcerptClip(
            noteId = noteId,
            bookId = bookId,
            bookTitle = bookTitle,
            chapterIndex = chapterIndex,
            chapterTitle = chapterTitle,
            excerptText = excerptText.trim(),
            fileName = fileName,
            durationSeconds = measuredDuration,
            voiceLabel = voiceLabel.trim()
        )
        synchronized(lock) {
            clipsByNoteId[noteId] = clip
            persistIndexLocked()
        }
        return clip
    }

    fun deleteClip(noteId: String): Boolean = synchronized(lock) {
        val removed = clipsByNoteId.remove(noteId) ?: return@synchronized false
        File(directory, removed.fileName).delete()
        persistIndexLocked()
        true
    }

    private fun loadIndex() {
        if (!indexFile.exists()) return
        val list = runCatching {
            LegadoBookSource.legadoJson.decodeFromString(ListSerializer(AudioExcerptClip.serializer()), indexFile.readText())
        }.getOrDefault(emptyList())
        synchronized(lock) {
            clipsByNoteId.clear()
            for (clip in list) {
                if (File(directory, clip.fileName).exists()) {
                    clipsByNoteId[clip.noteId] = clip
                }
            }
        }
    }

    private fun persistIndexLocked() {
        directory.mkdirs()
        runCatching {
            indexFile.writeText(
                LegadoBookSource.legadoJson.encodeToString(
                    ListSerializer(AudioExcerptClip.serializer()),
                    clipsByNoteId.values.toList()
                )
            )
        }
    }

    companion object {
        fun sniffFileExtension(data: ByteArray): String {
            if (data.size >= 4 &&
                data[0] == 0x52.toByte() && data[1] == 0x49.toByte() &&
                data[2] == 0x46.toByte() && data[3] == 0x46.toByte()
            ) {
                return "wav"
            }
            if (data.size >= 8 &&
                data[4] == 0x66.toByte() && data[5] == 0x74.toByte() &&
                data[6] == 0x79.toByte() && data[7] == 0x70.toByte()
            ) {
                return "m4a"
            }
            if (data.size >= 4 &&
                data[0] == 0x4F.toByte() && data[1] == 0x67.toByte() &&
                data[2] == 0x67.toByte() && data[3] == 0x53.toByte()
            ) {
                return "ogg"
            }
            return "mp3"
        }
    }
}

// MARK: - 3. TTS Audiobook Chapter-Marked Bundle & M4B Metadata Exporter

data class TtsAudiobookChapterInput(
    val chapterIndex: Int,
    val title: String,
    val segmentFiles: List<File>,
    val segmentDurationsSeconds: List<Double> = emptyList()
)

@Serializable
data class TtsAudiobookChapterMarker(
    val chapterIndex: Int,
    val title: String,
    val startSeconds: Double,
    val durationSeconds: Double,
    val segmentCount: Int
)

@Serializable
data class TtsAudiobookManifest(
    val schemaVersion: Int = 1,
    val format: String = "guanye.audiobook.v1",
    val bookTitle: String,
    val author: String = "",
    val totalDurationSeconds: Double,
    val includedSegments: Int,
    val chapters: List<TtsAudiobookChapterMarker>,
    val createdAtMs: Long = System.currentTimeMillis()
) {
    /** Renders standard FFmpeg/M4B chapter metadata (`;FFMETADATA1`). */
    fun toFfmetadataChapters(): String = buildString {
        append(";FFMETADATA1\n")
        append("title=").append(escapeFfmetadata(bookTitle)).append('\n')
        if (author.isNotBlank()) {
            append("artist=").append(escapeFfmetadata(author)).append('\n')
        }
        append("album=").append(escapeFfmetadata(bookTitle)).append('\n')
        for (ch in chapters) {
            val startMs = (ch.startSeconds * 1000.0).toLong().coerceAtLeast(0L)
            val endMs = ((ch.startSeconds + ch.durationSeconds) * 1000.0).toLong().coerceAtLeast(startMs + 1L)
            append("\n[CHAPTER]\n")
            append("TIMEBASE=1/1000\n")
            append("START=").append(startMs).append('\n')
            append("END=").append(endMs).append('\n')
            append("title=").append(escapeFfmetadata(ch.title)).append('\n')
        }
    }

    private fun escapeFfmetadata(raw: String): String =
        raw.replace("\\", "\\\\")
            .replace("=", "\\=")
            .replace(";", "\\;")
            .replace("#", "\\#")
            .replace("\n", " ")
}

data class TtsAudiobookExportResult(
    val bundleFile: File,
    val manifest: TtsAudiobookManifest,
    val chapterMarkers: List<TtsAudiobookChapterMarker>,
    val totalDurationSeconds: Double,
    val includedSegments: Int
)

/**
 * Exports cached TTS chapter audio clips into a chapter-marked audiobook bundle (`.zip`)
 * complete with `manifest.json`, M4B-ready `chapters.ffmetadata`, `playlist.m3u8`, optional cover,
 * and ordered audio segments (mirroring iOS `TTSAudiobookExporter.swift`, zero GMS).
 */
object TtsAudiobookExporter {
    private val invalidFilenameChars = setOf('/', '\\', ':', '*', '?', '"', '<', '>', '|', '\r', '\n', '\t')

    fun sanitizeFilename(raw: String): String {
        val cleaned = raw.filterNot { it in invalidFilenameChars }.trim()
        return cleaned.ifEmpty { "观页有声书" }.take(48)
    }

    fun exportAudiobookBundle(
        bookTitle: String,
        author: String,
        chapters: List<TtsAudiobookChapterInput>,
        outputDirectory: File,
        coverImageBytes: ByteArray? = null
    ): TtsAudiobookExportResult {
        val validChapters = chapters
            .map { ch -> ch.copy(segmentFiles = ch.segmentFiles.filter { it.exists() && it.isFile && it.length() > 0L }) }
            .filter { it.segmentFiles.isNotEmpty() }
        if (validChapters.isEmpty()) {
            throw BookProviderException.NotConfigured("尚未检测到可用的离线预合成片段，请先离线预合成语音。")
        }

        outputDirectory.mkdirs()
        val safeBase = sanitizeFilename(bookTitle)
        val firstIdx = validChapters.first().chapterIndex + 1
        val lastIdx = validChapters.last().chapterIndex + 1
        val rangeSuffix = if (firstIdx == lastIdx) "第${firstIdx}章" else "第${firstIdx}-${lastIdx}章"
        val outFile = File(outputDirectory, "${safeBase}_${rangeSuffix}.guanyeaudio.zip")

        val markers = mutableListOf<TtsAudiobookChapterMarker>()
        val playlistLines = mutableListOf("#EXTM3U")
        val stagedEntries = mutableListOf<Pair<String, File>>()
        var cursorSeconds = 0.0
        var totalSegments = 0

        for (chapter in validChapters) {
            val chapterStart = cursorSeconds
            var chapterDur = 0.0
            for ((segIdx, file) in chapter.segmentFiles.withIndex()) {
                val estDur = chapter.segmentDurationsSeconds.getOrNull(segIdx)?.takeIf { it > 0.0 }
                    ?: maxOf(1.0, file.length().toDouble() / 16_000.0)
                val ext = file.extension.lowercase().ifBlank { "mp3" }
                val relEntry = "segments/ch_%04d_seg_%04d.%s".format(chapter.chapterIndex, segIdx, ext)
                stagedEntries.add(relEntry to file)
                playlistLines.add("#EXTINF:${estDur.roundToInt()},${chapter.title}")
                playlistLines.add(relEntry)
                chapterDur += estDur
                totalSegments++
            }
            markers.add(
                TtsAudiobookChapterMarker(
                    chapterIndex = chapter.chapterIndex,
                    title = chapter.title,
                    startSeconds = chapterStart,
                    durationSeconds = chapterDur,
                    segmentCount = chapter.segmentFiles.size
                )
            )
            cursorSeconds += chapterDur
        }

        val manifest = TtsAudiobookManifest(
            bookTitle = bookTitle,
            author = author,
            totalDurationSeconds = cursorSeconds,
            includedSegments = totalSegments,
            chapters = markers
        )

        ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zos ->
            writeZipText(zos, "manifest.json", LegadoBookSource.legadoJson.encodeToString(TtsAudiobookManifest.serializer(), manifest))
            writeZipText(zos, "chapters.ffmetadata", manifest.toFfmetadataChapters())
            writeZipText(zos, "playlist.m3u8", playlistLines.joinToString("\n"))
            if (coverImageBytes != null && coverImageBytes.isNotEmpty()) {
                zos.putNextEntry(ZipEntry("cover.jpg"))
                zos.write(coverImageBytes)
                zos.closeEntry()
            }
            for ((entryName, file) in stagedEntries) {
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(file.readBytes())
                zos.closeEntry()
            }
        }

        return TtsAudiobookExportResult(
            bundleFile = outFile,
            manifest = manifest,
            chapterMarkers = markers,
            totalDurationSeconds = cursorSeconds,
            includedSegments = totalSegments
        )
    }

    private fun writeZipText(zos: ZipOutputStream, name: String, text: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(text.toByteArray(StandardCharsets.UTF_8))
        zos.closeEntry()
    }
}
