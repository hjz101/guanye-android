package com.novelreader.app.core.providers

import com.novelreader.app.core.model.ChapterMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

// MARK: - Manga Offline Cache Manager (matches iOS MangaOfflineSupport.swift)

/**
 * Bounded LRU disk cache for manga chapter image sequences with cancellation & disk-budget eviction.
 */
class MangaOfflineCacheManager(
    private val rootDir: File,
    private val maxDiskBytes: Long = 512L * 1024 * 1024,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private val lock = Any()

    fun chapterDirectory(bookId: String, chapterIndex: Int): File =
        File(File(rootDir, sanitize(bookId)), "ch_%05d".format(chapterIndex))

    fun cachedPages(bookId: String, chapterIndex: Int): List<File> =
        chapterDirectory(bookId, chapterIndex)
            .takeIf { it.exists() && it.isDirectory }
            ?.listFiles { f -> f.isFile && f.length() > 0L }
            ?.sortedBy { it.name }
            .orEmpty()

    fun cachedChapterIndices(bookId: String): Set<Int> {
        val bookDir = File(rootDir, sanitize(bookId))
        if (!bookDir.exists() || !bookDir.isDirectory) return emptySet()
        return bookDir.listFiles { f -> f.isDirectory && f.name.startsWith("ch_") }
            ?.mapNotNull { dir ->
                val hasFiles = dir.listFiles { f -> f.isFile && f.length() > 0L }?.isNotEmpty() == true
                if (!hasFiles) null else dir.name.removePrefix("ch_").toIntOrNull()
            }
            ?.toSet()
            .orEmpty()
    }

    suspend fun prefetchChapter(
        bookId: String,
        chapterIndex: Int,
        imageUrls: List<String>,
        headers: Map<String, String> = emptyMap(),
        onProgress: ((completed: Int, total: Int) -> Unit)? = null
    ): List<File> = withContext(Dispatchers.IO) {
        if (imageUrls.isEmpty()) return@withContext emptyList()
        val dir = chapterDirectory(bookId, chapterIndex)
        dir.mkdirs()

        val savedFiles = mutableListOf<File>()
        for ((idx, url) in imageUrls.withIndex()) {
            ensureActive()
            val ext = resolveImageExtension(url)
            val dest = File(dir, "p_%04d.$ext".format(idx))
            if (dest.exists() && dest.length() > 0L) {
                dest.setLastModified(System.currentTimeMillis())
                savedFiles.add(dest)
                onProgress?.invoke(idx + 1, imageUrls.size)
                continue
            }
            val req = Request.Builder().url(url).apply {
                for ((k, v) in headers) header(k, v)
            }.build()
            val bytes = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw BookProviderException.NetworkError("漫画页下载失败（HTTP ${resp.code}）")
                }
                resp.body?.bytes() ?: ByteArray(0)
            }
            ensureActive()
            if (bytes.isEmpty()) continue
            val temp = File(dir, ".tmp_%04d".format(idx))
            temp.writeBytes(bytes)
            synchronized(lock) {
                if (dest.exists()) dest.delete()
                temp.renameTo(dest)
                evictIfNeededLocked(protectedFile = dest)
            }
            savedFiles.add(dest)
            onProgress?.invoke(idx + 1, imageUrls.size)
        }
        savedFiles
    }

    fun totalBytes(): Long = synchronized(lock) { computeDirectoryBytes(rootDir) }

    fun clearBook(bookId: String) {
        synchronized(lock) {
            File(rootDir, sanitize(bookId)).deleteRecursively()
        }
    }

    fun clearAll() {
        synchronized(lock) {
            rootDir.deleteRecursively()
        }
    }

    private fun evictIfNeededLocked(protectedFile: File? = null) {
        if (maxDiskBytes <= 0L) return
        val allFiles = collectFiles(rootDir).sortedBy { it.lastModified() }
        var total = allFiles.sumOf { it.length() }
        for (file in allFiles) {
            if (total <= maxDiskBytes) break
            if (protectedFile != null && file.absolutePath == protectedFile.absolutePath) continue
            val len = file.length()
            if (file.delete()) {
                total -= len
            }
        }
    }

    companion object {
        fun chapterKey(book: BookDescriptor, chapter: ChapterMeta): String {
            val parts = listOf(book.sourceType.rawValue, book.sourceIdentifier, book.bookUrl, book.tocUrl, chapter.index.toString(), chapter.url)
            val identity = parts.joinToString("|") { "${it.length}:$it" }
            val digest = MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8))
            return "${book.id}:${digest.joinToString("") { "%02x".format(it) }}"
        }

        private fun resolveImageExtension(url: String): String {
            val path = url.substringBefore('?').substringBefore('#')
            val ext = path.substringAfterLast('.', "").lowercase()
            return if (ext in setOf("jpg", "jpeg", "png", "webp", "gif", "avif")) ext else "jpg"
        }
    }
}

// MARK: - Audio Episode Cache (matches iOS AudioEpisodeCache.swift)

/**
 * Bounded disk cache for online audiobook episodes & TTS segments with active-playback pin protection.
 */
class AudioEpisodeCache(
    private val rootDir: File,
    private val maxDiskBytes: Long = 1024L * 1024 * 1024,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()
) {
    private val lock = Any()
    private val pinnedPaths = ConcurrentHashMap.newKeySet<String>()

    fun bookFolder(bookId: String): File = File(rootDir, sanitize(bookId))

    fun cachedFile(bookId: String, chapterIndex: Int): File? {
        val prefix = "ep_%05d.".format(chapterIndex)
        return bookFolder(bookId)
            .takeIf { it.exists() && it.isDirectory }
            ?.listFiles { f -> f.isFile && f.name.startsWith(prefix) && f.length() >= MIN_AUDIO_BYTES }
            ?.maxByOrNull { it.lastModified() }
    }

    fun cachedIndices(bookId: String): Set<Int> {
        val folder = bookFolder(bookId)
        if (!folder.exists() || !folder.isDirectory) return emptySet()
        return folder.listFiles { f -> f.isFile && f.name.startsWith("ep_") && f.length() >= MIN_AUDIO_BYTES }
            ?.mapNotNull { f -> f.name.removePrefix("ep_").substringBefore('.').toIntOrNull() }
            ?.toSet()
            .orEmpty()
    }

    fun pinForPlayback(file: File) {
        pinnedPaths.add(file.absolutePath)
    }

    fun unpinFromPlayback(file: File) {
        pinnedPaths.remove(file.absolutePath)
    }

    suspend fun downloadEpisode(
        bookId: String,
        chapterIndex: Int,
        streamUrl: String,
        headers: Map<String, String> = emptyMap(),
        isPrivacyLocked: Boolean = false
    ): File? = withContext(Dispatchers.IO) {
        if (isPrivacyLocked || !isCacheableSingleFileStream(streamUrl)) return@withContext null
        ensureActive()

        val folder = bookFolder(bookId)
        folder.mkdirs()

        val req = Request.Builder().url(streamUrl).apply {
            for ((k, v) in headers) header(k, v)
        }.build()

        val (bytes, contentType) = httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw BookProviderException.NetworkError("音频下载失败（HTTP ${resp.code}）")
            }
            val mime = resp.header("Content-Type").orEmpty().lowercase()
            if (mime.contains("mpegurl") || mime.contains("html") || mime.contains("json")) {
                return@withContext null
            }
            (resp.body?.bytes() ?: ByteArray(0)) to mime
        }
        ensureActive()
        if (bytes.size < MIN_AUDIO_BYTES) return@withContext null

        val ext = resolveAudioExtension(streamUrl, contentType)
        val dest = File(folder, "ep_%05d.%s".format(chapterIndex, ext))
        val temp = File(folder, ".tmp_ep_%05d".format(chapterIndex))
        temp.writeBytes(bytes)
        synchronized(lock) {
            if (dest.exists()) dest.delete()
            temp.renameTo(dest)
            evictIfNeededLocked(protectedFile = dest)
        }
        dest
    }

    fun saveTtsSegment(bookId: String, chapterIndex: Int, audioBytes: ByteArray, extension: String = "mp3"): File? {
        if (audioBytes.size < MIN_AUDIO_BYTES) return null
        val folder = bookFolder(bookId)
        folder.mkdirs()
        val safeExt = extension.lowercase().takeIf { it in ALLOWED_AUDIO_EXTS } ?: "mp3"
        val dest = File(folder, "ep_%05d.%s".format(chapterIndex, safeExt))
        synchronized(lock) {
            dest.writeBytes(audioBytes)
            evictIfNeededLocked(protectedFile = dest)
        }
        return dest
    }

    fun totalBytes(): Long = synchronized(lock) { computeDirectoryBytes(rootDir) }

    fun clearBook(bookId: String) {
        synchronized(lock) {
            val folder = bookFolder(bookId)
            for (file in collectFiles(folder)) {
                if (file.absolutePath !in pinnedPaths) file.delete()
            }
        }
    }

    fun clearAll(excludingBookId: String? = null) {
        synchronized(lock) {
            val excludedFolder = excludingBookId?.let { sanitize(it) }
            val children = rootDir.listFiles().orEmpty()
            for (child in children) {
                if (excludedFolder != null && child.name == excludedFolder) continue
                for (file in collectFiles(child)) {
                    if (file.absolutePath !in pinnedPaths) file.delete()
                }
            }
        }
    }

    private fun evictIfNeededLocked(protectedFile: File? = null) {
        if (maxDiskBytes <= 0L) return
        val allFiles = collectFiles(rootDir).sortedBy { it.lastModified() }
        var total = allFiles.sumOf { it.length() }
        for (file in allFiles) {
            if (total <= maxDiskBytes) break
            if (file.absolutePath in pinnedPaths) continue
            if (protectedFile != null && file.absolutePath == protectedFile.absolutePath) continue
            val len = file.length()
            if (file.delete()) total -= len
        }
    }

    companion object {
        private const val MIN_AUDIO_BYTES = 1024
        private val ALLOWED_AUDIO_EXTS = setOf("mp3", "m4a", "m4b", "aac", "wav", "flac", "ogg", "mp4")

        fun isCacheableSingleFileStream(url: String): Boolean {
            val clean = url.substringBefore('?').substringBefore('#').lowercase()
            return !clean.endsWith(".m3u8") && !clean.endsWith(".mpd")
        }

        private fun resolveAudioExtension(url: String, mime: String): String {
            val rawExt = url.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase()
            if (rawExt in ALLOWED_AUDIO_EXTS) return rawExt
            return if (mime.contains("mp4") || mime.contains("m4a") || mime.contains("aac")) "m4a" else "mp3"
        }
    }
}

// MARK: - Video Subtitle & Episode Cache (matches iOS VideoSubtitleAndCache.swift)

@Serializable
data class VideoSubtitleCue(
    val startTimeSeconds: Double,
    val endTimeSeconds: Double,
    val text: String
)

@Serializable
data class CachedVideoSubtitleTrack(
    val bookId: String,
    val episodeIndex: Int,
    val trackName: String,
    val cues: List<VideoSubtitleCue>
)

@Serializable
data class CachedVideoEpisodeMeta(
    val bookId: String,
    val episodeIndex: Int,
    val episodeTitle: String,
    val relativePath: String,
    val byteSize: Long,
    val cachedAtMs: Long
) {
    val id: String get() = "$bookId#$episodeIndex"
}

/**
 * Short-drama subtitle parser/store (SRT / WebVTT / ASS / SSA) + direct-stream video episode cache.
 */
class VideoSubtitleCache(
    private val rootDir: File,
    private val maxDiskBytes: Long = 1024L * 1024 * 1024,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()
) {
    private val lock = Any()
    private val manifestFile = File(rootDir, "manifest.json")
    private val subtitlesDir = File(rootDir, "subtitles")
    private val cachedEpisodes = LinkedHashMap<String, CachedVideoEpisodeMeta>()

    init {
        rootDir.mkdirs()
        loadManifest()
    }

    fun saveSubtitle(bookId: String, episodeIndex: Int, trackName: String, rawBytes: ByteArray): Int =
        saveSubtitle(bookId, episodeIndex, trackName, decodeText(rawBytes))

    fun saveSubtitle(bookId: String, episodeIndex: Int, trackName: String, rawText: String): Int {
        val cues = parseSubtitle(rawText)
        if (cues.isEmpty()) return 0
        subtitlesDir.mkdirs()
        val track = CachedVideoSubtitleTrack(bookId, episodeIndex, trackName, cues)
        subtitleFile(bookId, episodeIndex).writeText(LegadoBookSource.legadoJson.encodeToString(track))
        return cues.size
    }

    fun loadSubtitle(bookId: String, episodeIndex: Int): CachedVideoSubtitleTrack? {
        val file = subtitleFile(bookId, episodeIndex)
        if (!file.exists()) return null
        return runCatching {
            LegadoBookSource.legadoJson.decodeFromString(CachedVideoSubtitleTrack.serializer(), file.readText())
        }.getOrNull()
    }

    fun clearSubtitle(bookId: String, episodeIndex: Int) {
        subtitleFile(bookId, episodeIndex).delete()
    }

    fun cachedEpisodeFile(bookId: String, episodeIndex: Int): File? = synchronized(lock) {
        val key = episodeKey(bookId, episodeIndex)
        val meta = cachedEpisodes[key] ?: return@synchronized null
        val file = File(rootDir, meta.relativePath)
        if (!file.exists()) {
            cachedEpisodes.remove(key)
            persistManifestLocked()
            null
        } else {
            file
        }
    }

    fun cachedEpisodes(bookId: String): List<CachedVideoEpisodeMeta> = synchronized(lock) {
        cachedEpisodes.values.filter { it.bookId == bookId }.sortedBy { it.episodeIndex }
    }

    suspend fun cacheEpisode(
        bookId: String,
        episodeIndex: Int,
        episodeTitle: String,
        streamUrl: String,
        headers: Map<String, String> = emptyMap()
    ): File = withContext(Dispatchers.IO) {
        if (streamUrl.lowercase().contains(".m3u8")) {
            throw BookProviderException.ParseError("当前分集为 HLS（.m3u8）流媒体，暂仅支持直链 MP4 / MOV 视频离线缓存")
        }
        ensureActive()
        val req = Request.Builder().url(streamUrl).apply {
            for ((k, v) in headers) header(k, v)
        }.build()
        val bytes = httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw BookProviderException.NetworkError("视频下载失败（HTTP ${resp.code}）")
            }
            resp.body?.bytes() ?: ByteArray(0)
        }
        ensureActive()
        if (bytes.isEmpty()) {
            throw BookProviderException.ParseError("下载到的视频数据为空")
        }

        val ext = streamUrl.substringBefore('?').substringBefore('#').substringAfterLast('.', "mp4").lowercase()
            .takeIf { it in ALLOWED_VIDEO_EXTS } ?: "mp4"
        val safeBook = sanitize(bookId)
        val relPath = "$safeBook/ep_$episodeIndex.$ext"
        val dest = File(rootDir, relPath)
        dest.parentFile?.mkdirs()

        synchronized(lock) {
            dest.writeBytes(bytes)
            val meta = CachedVideoEpisodeMeta(
                bookId = bookId,
                episodeIndex = episodeIndex,
                episodeTitle = episodeTitle,
                relativePath = relPath,
                byteSize = bytes.size.toLong(),
                cachedAtMs = System.currentTimeMillis()
            )
            cachedEpisodes[episodeKey(bookId, episodeIndex)] = meta
            evictIfNeededLocked(protectedKey = episodeKey(bookId, episodeIndex))
            persistManifestLocked()
        }
        dest
    }

    fun removeCachedEpisode(bookId: String, episodeIndex: Int) {
        synchronized(lock) {
            val key = episodeKey(bookId, episodeIndex)
            val meta = cachedEpisodes.remove(key) ?: return
            File(rootDir, meta.relativePath).delete()
            persistManifestLocked()
        }
    }

    fun totalBytes(): Long = synchronized(lock) { cachedEpisodes.values.sumOf { it.byteSize } }

    private fun subtitleFile(bookId: String, episodeIndex: Int): File =
        File(subtitlesDir, "${sanitize(bookId)}_$episodeIndex.json")

    private fun episodeKey(bookId: String, episodeIndex: Int): String = "$bookId#$episodeIndex"

    private fun loadManifest() {
        if (!manifestFile.exists()) return
        runCatching {
            val decoded = LegadoBookSource.legadoJson.decodeFromString<Map<String, CachedVideoEpisodeMeta>>(manifestFile.readText())
            cachedEpisodes.putAll(decoded)
        }
    }

    private fun persistManifestLocked() {
        runCatching {
            rootDir.mkdirs()
            manifestFile.writeText(LegadoBookSource.legadoJson.encodeToString(cachedEpisodes.toMap()))
        }
    }

    private fun evictIfNeededLocked(protectedKey: String?) {
        if (maxDiskBytes <= 0L) return
        var total = cachedEpisodes.values.sumOf { it.byteSize }
        val oldestFirst = cachedEpisodes.entries.sortedBy { it.value.cachedAtMs }
        for ((key, meta) in oldestFirst) {
            if (total <= maxDiskBytes) break
            if (key == protectedKey) continue
            File(rootDir, meta.relativePath).delete()
            cachedEpisodes.remove(key)
            total -= meta.byteSize
        }
    }

    companion object {
        private val ALLOWED_VIDEO_EXTS = setOf("mp4", "mov", "m4v", "mkv", "webm")
        private val assOverrideRegex = Regex("\\{[^}]*}")
        private val htmlTagRegex = Regex("<[^>]+>")

        fun decodeText(bytes: ByteArray): String {
            return runCatching {
                StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(bytes))
                    .toString()
            }.getOrElse {
                runCatching { String(bytes, Charset.forName("GB18030")) }
                    .getOrElse { String(bytes, StandardCharsets.UTF_8) }
            }
        }

        fun parseSubtitle(rawText: String): List<VideoSubtitleCue> {
            val normalized = rawText.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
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
                if (t in cue.startTimeSeconds..cue.endTimeSeconds) return cue
                idx--
            }
            return null
        }

        private fun parseSrtOrVtt(text: String): List<VideoSubtitleCue> {
            val cues = mutableListOf<VideoSubtitleCue>()
            for (block in text.split("\n\n")) {
                val lines = block.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
                val timingIdx = lines.indexOfFirst { it.contains("-->") }
                if (timingIdx < 0) continue
                val parts = lines[timingIdx].split("-->")
                if (parts.size < 2) continue
                val start = parseTimestamp(parts[0]) ?: continue
                val end = parseTimestamp(parts[1].trim().substringBefore(' ')) ?: continue
                if (end <= start) continue
                val body = lines.drop(timingIdx + 1).map { stripMarkup(it) }.filter { it.isNotEmpty() }
                if (body.isEmpty()) continue
                cues.add(VideoSubtitleCue(start, end, body.joinToString("\n")))
            }
            return cues.sortedBy { it.startTimeSeconds }
        }

        private fun parseAss(text: String): List<VideoSubtitleCue> {
            val cues = mutableListOf<VideoSubtitleCue>()
            for (rawLine in text.split('\n')) {
                val line = rawLine.trim()
                if (!line.startsWith("Dialogue:")) continue
                val payload = line.removePrefix("Dialogue:")
                val fields = payload.split(',', limit = 10)
                if (fields.size < 10) continue
                val start = parseTimestamp(fields[1]) ?: continue
                val end = parseTimestamp(fields[2]) ?: continue
                if (end <= start) continue
                val dialogue = fields[9]
                    .replace("\\N", "\n")
                    .replace("\\n", "\n")
                    .replace("\\h", " ")
                val cleaned = stripMarkup(dialogue).trim()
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

        private fun stripMarkup(raw: String): String =
            raw.replace(assOverrideRegex, "").replace(htmlTagRegex, "").trim()
    }
}

private fun sanitize(raw: String): String =
    raw.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.ifEmpty { "default" }

private fun collectFiles(dir: File): List<File> {
    if (!dir.exists()) return emptyList()
    if (dir.isFile) return listOf(dir)
    val out = mutableListOf<File>()
    dir.listFiles().orEmpty().forEach { child ->
        if (child.isFile) out.add(child) else if (child.isDirectory) out.addAll(collectFiles(child))
    }
    return out
}

private fun computeDirectoryBytes(dir: File): Long = collectFiles(dir).sumOf { it.length() }
