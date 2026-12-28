package com.novelreader.app.core.providers

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil

// MARK: - 1. AI Companion Butler Store (Daily Recommendations, Reminders, Catch-Up Briefs)

@Serializable
data class DailyBookRecommendation(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val author: String = "",
    val genre: String = "",
    val reason: String
) {
    companion object {
        private const val PREFIX_CHARS = "-*•·0123456789.、)）# "
        private const val WRAP_CHARS = "《》「」【】\"' *"

        /** Parses lines in format `书名｜作者｜题材｜推荐理由` (tolerant of list prefixes and `|`). */
        fun parse(raw: String, excludingExistingTitles: Set<String> = emptySet()): List<DailyBookRecommendation> {
            val out = mutableListOf<DailyBookRecommendation>()
            val seen = HashSet<String>()
            val excludedLower = excludingExistingTitles.map { it.trim().lowercase() }.toSet()

            for (rawLine in raw.lines()) {
                var line = rawLine.trim()
                while (line.isNotEmpty() && line.first() in PREFIX_CHARS) {
                    line = line.drop(1)
                }
                line = line.trim()
                if (line.isEmpty()) continue

                val parts = line.replace('|', '｜').split('｜').map { it.trim() }.filter { it.isNotEmpty() }
                if (parts.size < 2) continue

                val title = parts[0].trim { it in WRAP_CHARS }
                if (title.length !in 2..26 || title.contains("书名")) continue
                val normTitle = title.lowercase()
                if (normTitle in seen || normTitle in excludedLower) continue

                val author: String
                val genre: String
                val reason: String
                when {
                    parts.size >= 4 -> {
                        author = parts[1].removePrefix("作者：")
                        genre = parts[2].removePrefix("题材：")
                        reason = parts[3].removePrefix("推荐理由：").removePrefix("理由：")
                    }
                    parts.size == 3 -> {
                        author = ""
                        genre = parts[1].removePrefix("题材：")
                        reason = parts[2].removePrefix("推荐理由：").removePrefix("理由：")
                    }
                    else -> {
                        author = ""
                        genre = ""
                        reason = parts[1]
                    }
                }
                if (reason.length < 4) continue
                seen.add(normTitle)
                out.add(
                    DailyBookRecommendation(
                        title = title,
                        author = author.take(20),
                        genre = genre.take(16),
                        reason = reason.take(120)
                    )
                )
                if (out.size >= 3) break
            }
            return out
        }
    }
}

enum class ReaderButlerReminderKind { EYE_REST, LATE_NIGHT }

data class ReaderButlerReminder(
    val id: String,
    val kind: ReaderButlerReminderKind,
    val title: String,
    val message: String
)

data class DailyMemoryEcho(
    val bookId: String,
    val bookTitle: String,
    val badge: String,
    val content: String,
    val chapterLabel: String
)

@Serializable
data class AiButlerCatchUpBrief(
    val bookId: String,
    val bookTitle: String,
    val unreadChapters: Int,
    val currentChapterIndex: Int,
    val headline: String,
    val summary: String,
    val generatedAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class WeeklyCompanionReview(
    val weekKey: String,
    val summaryText: String,
    val generatedAtMs: Long = System.currentTimeMillis()
)

data class AiButlerUiState(
    val restReminderEnabled: Boolean = true,
    val continuousReadingMinutesThreshold: Int = 45,
    val lateNightReminderEnabled: Boolean = true,
    val lateNightHour: Int = 23,
    val lateNightMinute: Int = 30,
    val dailyRecommendations: List<DailyBookRecommendation> = emptyList(),
    val dailyRecommendationsDayKey: String = "",
    val catchUpBriefs: List<AiButlerCatchUpBrief> = emptyList(),
    val weeklyReview: WeeklyCompanionReview? = null
)

class AiCompanionButlerStore {
    private val _state = MutableStateFlow(AiButlerUiState())
    val state: StateFlow<AiButlerUiState> = _state.asStateFlow()

    fun updateSettings(
        restReminderEnabled: Boolean = _state.value.restReminderEnabled,
        continuousMinutes: Int = _state.value.continuousReadingMinutesThreshold,
        lateNightEnabled: Boolean = _state.value.lateNightReminderEnabled,
        lateNightHour: Int = _state.value.lateNightHour,
        lateNightMinute: Int = _state.value.lateNightMinute
    ) {
        _state.value = _state.value.copy(
            restReminderEnabled = restReminderEnabled,
            continuousReadingMinutesThreshold = continuousMinutes.coerceIn(15, 180),
            lateNightReminderEnabled = lateNightEnabled,
            lateNightHour = lateNightHour.coerceIn(0, 23),
            lateNightMinute = lateNightMinute.coerceIn(0, 59)
        )
    }

    fun setDailyRecommendations(dayKey: String, items: List<DailyBookRecommendation>) {
        _state.value = _state.value.copy(
            dailyRecommendations = items,
            dailyRecommendationsDayKey = dayKey
        )
    }

    fun setCatchUpBriefs(briefs: List<AiButlerCatchUpBrief>) {
        _state.value = _state.value.copy(catchUpBriefs = briefs)
    }

    fun setWeeklyReview(review: WeeklyCompanionReview?) {
        _state.value = _state.value.copy(weeklyReview = review)
    }

    fun evaluateReminder(
        continuousReadingMinutes: Int,
        currentHour: Int,
        currentMinute: Int
    ): ReaderButlerReminder? {
        val cfg = _state.value
        if (cfg.restReminderEnabled && continuousReadingMinutes >= cfg.continuousReadingMinutesThreshold) {
            return ReaderButlerReminder(
                id = "eye-rest-$continuousReadingMinutes",
                kind = ReaderButlerReminderKind.EYE_REST,
                title = "护眼小憩提醒",
                message = "已连续阅读 $continuousReadingMinutes 分钟，远眺片刻让眼睛放松一下吧。"
            )
        }
        val currentTotalMin = currentHour * 60 + currentMinute
        val targetTotalMin = cfg.lateNightHour * 60 + cfg.lateNightMinute
        if (cfg.lateNightReminderEnabled && (currentTotalMin >= targetTotalMin || currentHour < 4)) {
            return ReaderButlerReminder(
                id = "late-night-$currentHour-$currentMinute",
                kind = ReaderButlerReminderKind.LATE_NIGHT,
                title = "夜深休书提醒",
                message = "夜色已深，不妨在此立下书签，明日再续精彩章节。"
            )
        }
        return null
    }
}

// MARK: - 2. AI Companion Memory Store (Per-Book Sessions, Rolling Digests, Prequel Links)

@Serializable
data class AiCompanionPlotDigest(
    val id: String = UUID.randomUUID().toString(),
    val startChapterIndex: Int,
    val endChapterIndex: Int,
    val summary: String,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val rangeLabel: String
        get() = if (startChapterIndex == endChapterIndex) {
            "第 ${startChapterIndex + 1} 章"
        } else {
            "第 ${minOf(startChapterIndex, endChapterIndex) + 1}–${maxOf(startChapterIndex, endChapterIndex) + 1} 章"
        }
}

@Serializable
data class AiCompanionSessionRecord(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val lastChapterIndex: Int,
    val messages: List<AiChatMessage> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = createdAtMs
)

@Serializable
data class AiCompanionCollectionWatermark(
    val lastCollectedChapterIndex: Int,
    val lastCollectedAtMs: Long = System.currentTimeMillis(),
    val addedCharacters: Int = 0,
    val addedClues: Int = 0,
    val addedCodex: Int = 0,
    val addedDigests: Int = 0
) {
    val totalLastAdded: Int get() = addedCharacters + addedClues + addedCodex + addedDigests
}

@Serializable
data class AiCompanionBookMemory(
    val bookId: String,
    val sessions: List<AiCompanionSessionRecord> = emptyList(),
    val digests: List<AiCompanionPlotDigest> = emptyList(),
    val linkedPrequelBookIds: List<String> = emptyList(),
    val collectionWatermark: AiCompanionCollectionWatermark? = null
)

class AiCompanionMemoryStore(
    private val directory: File? = null
) {
    private val cache = ConcurrentHashMap<String, AiCompanionBookMemory>()

    fun memory(bookId: String): AiCompanionBookMemory {
        cache[bookId]?.let { return it }
        val file = memoryFile(bookId)
        if (file != null && file.exists()) {
            val loaded = runCatching {
                LegadoBookSource.legadoJson.decodeFromString(AiCompanionBookMemory.serializer(), file.readText())
            }.getOrNull()
            if (loaded != null) {
                cache[bookId] = loaded
                return loaded
            }
        }
        val fresh = AiCompanionBookMemory(bookId = bookId)
        cache[bookId] = fresh
        return fresh
    }

    fun digests(bookId: String, throughChapterIndex: Int): List<AiCompanionPlotDigest> =
        memory(bookId).digests
            .filter { it.endChapterIndex <= throughChapterIndex && it.summary.isNotBlank() }
            .sortedBy { it.startChapterIndex }

    fun saveDigest(bookId: String, digest: AiCompanionPlotDigest) {
        val current = memory(bookId)
        val updated = (current.digests.filterNot { it.id == digest.id } + digest)
            .sortedBy { it.startChapterIndex }
            .takeLast(MAX_DIGESTS_PER_BOOK)
        persist(current.copy(digests = updated))
    }

    fun saveSession(bookId: String, session: AiCompanionSessionRecord) {
        val current = memory(bookId)
        val updated = (listOf(session) + current.sessions.filterNot { it.id == session.id })
            .sortedByDescending { it.updatedAtMs }
            .take(MAX_SESSIONS_PER_BOOK)
        persist(current.copy(sessions = updated))
    }

    fun setLinkedPrequelBookIds(bookId: String, prequelIds: List<String>) {
        val current = memory(bookId)
        persist(current.copy(linkedPrequelBookIds = prequelIds.filter { it != bookId }.distinct()))
    }

    fun updateWatermark(bookId: String, watermark: AiCompanionCollectionWatermark) {
        val current = memory(bookId)
        persist(current.copy(collectionWatermark = watermark))
    }

    private fun persist(memory: AiCompanionBookMemory) {
        cache[memory.bookId] = memory
        val file = memoryFile(memory.bookId) ?: return
        file.parentFile?.mkdirs()
        runCatching {
            file.writeText(LegadoBookSource.legadoJson.encodeToString(AiCompanionBookMemory.serializer(), memory))
        }
    }

    private fun memoryFile(bookId: String): File? {
        val dir = directory ?: return null
        val safe = bookId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.ifEmpty { "book" }
        return File(dir, "$safe.json")
    }

    companion object {
        const val MAX_SESSIONS_PER_BOOK = 12
        const val MAX_DIGESTS_PER_BOOK = 24
    }
}

// MARK: - 3. AI Companion Token & Usage Store

@Serializable
data class AiCompanionUsageRecord(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val bookId: String? = null,
    val bookTitle: String = "",
    val profileName: String = "",
    val modelName: String = "unknown",
    val taskTag: String = "",
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val isEstimated: Boolean = true
) {
    val totalTokens: Int get() = inputTokens.coerceAtLeast(0) + outputTokens.coerceAtLeast(0)
}

object AiCompanionTokenEstimator {
    fun estimate(text: String): Int {
        if (text.isEmpty()) return 0
        var cjk = 0
        var other = 0
        for (ch in text) {
            val code = ch.code
            if (code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF || code in 0x3000..0x303F || code in 0xFF00..0xFFEF) {
                cjk++
            } else {
                other++
            }
        }
        return maxOf(1, ceil(cjk * 1.45 + other * 0.28).toInt())
    }

    fun extractApiUsage(rawJson: String): Pair<Int, Int>? {
        val obj = runCatching { LegadoBookSource.legadoJson.parseToJsonElement(rawJson) as? JsonObject }.getOrNull()
            ?: return null
        (obj["usage"] as? JsonObject)?.let { usage ->
            val input = (usage["prompt_tokens"] as? JsonPrimitive)?.intOrNull
                ?: (usage["input_tokens"] as? JsonPrimitive)?.intOrNull
            val output = (usage["completion_tokens"] as? JsonPrimitive)?.intOrNull
                ?: (usage["output_tokens"] as? JsonPrimitive)?.intOrNull
            if (input != null && output != null) return maxOf(0, input) to maxOf(0, output)
        }
        (obj["usageMetadata"] as? JsonObject)?.let { meta ->
            val input = (meta["promptTokenCount"] as? JsonPrimitive)?.intOrNull
            val output = (meta["candidatesTokenCount"] as? JsonPrimitive)?.intOrNull
            if (input != null && output != null) return maxOf(0, input) to maxOf(0, output)
        }
        return null
    }
}

class AiCompanionUsageStore(
    private val ledgerFile: File? = null
) {
    private val lock = Any()
    private val _records = MutableStateFlow<List<AiCompanionUsageRecord>>(loadInitial())
    val records: StateFlow<List<AiCompanionUsageRecord>> = _records.asStateFlow()

    fun record(
        bookId: String? = null,
        bookTitle: String = "",
        profileName: String = "",
        modelName: String,
        taskTag: String,
        inputTokens: Int,
        outputTokens: Int,
        isEstimated: Boolean = true
    ) {
        val entry = AiCompanionUsageRecord(
            bookId = bookId,
            bookTitle = bookTitle,
            profileName = profileName,
            modelName = modelName.ifBlank { "unknown" },
            taskTag = taskTag,
            inputTokens = inputTokens.coerceAtLeast(0),
            outputTokens = outputTokens.coerceAtLeast(0),
            isEstimated = isEstimated
        )
        synchronized(lock) {
            val next = (listOf(entry) + _records.value).take(MAX_STORED_RECORDS)
            _records.value = next
            persistLocked(next)
        }
    }

    val totalTokens: Int get() = _records.value.sumOf { it.totalTokens }

    fun clearAll() {
        synchronized(lock) {
            _records.value = emptyList()
            ledgerFile?.delete()
        }
    }

    private fun loadInitial(): List<AiCompanionUsageRecord> {
        val file = ledgerFile ?: return emptyList()
        if (!file.exists()) return emptyList()
        return runCatching {
            LegadoBookSource.legadoJson.decodeFromString(ListSerializer(AiCompanionUsageRecord.serializer()), file.readText())
        }.getOrDefault(emptyList())
    }

    private fun persistLocked(items: List<AiCompanionUsageRecord>) {
        val file = ledgerFile ?: return
        file.parentFile?.mkdirs()
        runCatching {
            file.writeText(LegadoBookSource.legadoJson.encodeToString(ListSerializer(AiCompanionUsageRecord.serializer()), items))
        }
    }

    companion object {
        const val MAX_STORED_RECORDS = 500
    }
}

// MARK: - 4. `.guanyearchive` Copyright-Safe Shareable AI Companion Package

@Serializable
data class GuanyeArchiveCharacterDto(
    val id: String,
    val name: String,
    val aliases: String = "",
    val role: String = "",
    val summary: String = "",
    val firstSeenChapterIndex: Int = 0,
    val lastSeenChapterIndex: Int = 0
)

@Serializable
data class GuanyeArchiveClueDto(
    val id: String,
    val chapterIndex: Int,
    val title: String,
    val clueExcerpt: String = "",
    val resolvedChapterIndex: Int? = null,
    val resolutionNote: String = "",
    val isResolved: Boolean = false
)

@Serializable
data class GuanyeArchiveCodexDto(
    val id: String,
    val category: String,
    val name: String,
    val summary: String = "",
    val firstChapterIndex: Int = 0
)

@Serializable
data class GuanyeBookArchivePackage(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val formatMarker: String = FORMAT_MARKER,
    val bookTitle: String,
    val bookAuthor: String = "",
    val exportedThroughChapterIndex: Int = 0,
    val exportedAtMs: Long = System.currentTimeMillis(),
    val characters: List<GuanyeArchiveCharacterDto> = emptyList(),
    val characterAvatarsBase64: Map<String, String> = emptyMap(),
    val clues: List<GuanyeArchiveClueDto> = emptyList(),
    val worldbuilding: List<GuanyeArchiveCodexDto> = emptyList(),
    val digests: List<AiCompanionPlotDigest> = emptyList()
) {
    val isEmpty: Boolean
        get() = characters.isEmpty() && clues.isEmpty() && worldbuilding.isEmpty() && digests.isEmpty()

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        const val FORMAT_MARKER = "guanye.book.archive.v1"
    }
}

object GuanyeArchivePackageService {
    /**
     * Exports a copyright-safe `.guanyearchive` JSON package strictly capped to [throughChapterIndex].
     * Never contains copyrighted book body text.
     */
    fun exportPackageJson(
        bookTitle: String,
        bookAuthor: String,
        throughChapterIndex: Int,
        characters: List<GuanyeArchiveCharacterDto>,
        clues: List<GuanyeArchiveClueDto>,
        worldbuilding: List<GuanyeArchiveCodexDto>,
        digests: List<AiCompanionPlotDigest>,
        characterAvatarsBase64: Map<String, String> = emptyMap()
    ): String {
        val ceiling = throughChapterIndex.coerceAtLeast(0)
        val boundedChars = characters.filter { it.firstSeenChapterIndex <= ceiling }
        val boundedCharIds = boundedChars.map { it.id }.toSet()
        val boundedAvatars = characterAvatarsBase64.filterKeys { it in boundedCharIds }
        val boundedClues = clues.filter { it.chapterIndex <= ceiling }
        val boundedCodex = worldbuilding.filter { it.firstChapterIndex <= ceiling }
        val boundedDigests = digests.filter { it.endChapterIndex <= ceiling }

        val pkg = GuanyeBookArchivePackage(
            bookTitle = bookTitle,
            bookAuthor = bookAuthor,
            exportedThroughChapterIndex = ceiling,
            characters = boundedChars,
            characterAvatarsBase64 = boundedAvatars,
            clues = boundedClues,
            worldbuilding = boundedCodex,
            digests = boundedDigests
        )
        if (pkg.isEmpty) {
            throw BookProviderException.ParseError("本书暂无可导出的 AI 伴读档案数据")
        }
        return LegadoBookSource.legadoJson.encodeToString(GuanyeBookArchivePackage.serializer(), pkg)
    }

    fun decodePackageJson(rawJson: String): GuanyeBookArchivePackage {
        val pkg = runCatching {
            LegadoBookSource.legadoJson.decodeFromString(GuanyeBookArchivePackage.serializer(), rawJson)
        }.getOrElse {
            throw BookProviderException.ParseError("无法识别该伴读档案包格式", it)
        }
        if (pkg.formatMarker != GuanyeBookArchivePackage.FORMAT_MARKER) {
            throw BookProviderException.ParseError("无法识别该伴读档案包格式标记：${pkg.formatMarker}")
        }
        return pkg
    }
}
