package com.novelreader.app.core.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "books",
    indices = [
        Index(value = ["contentFileHash"]),
        Index(value = ["sourceTypeRaw"]),
        Index(value = ["lastReadAt"])
    ]
)
data class BookEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val author: String = "未知作者",
    val intro: String = "",
    val sourceTypeRaw: String = BookSourceType.LOCAL_TXT.rawValue,
    /** Local storage folder name, custom API book ID, or Legado source URL. */
    val sourceIdentifier: String = "",
    /** Remote book detail URL (for online books) or original file name (for local books). */
    val bookURL: String = "",
    /** Remote TOC URL (used by Legado / online sources). */
    val tocURL: String = "",
    /** Relative path under Books/<id>/ for local cover image. */
    val coverLocalPath: String? = null,
    /** Remote cover URL for online books. */
    val coverRemoteURL: String? = null,
    val currentChapterIndex: Int = 0,
    val currentCharOffset: Int = 0,
    /** Resume position in seconds for audio books; kept separate from text character offsets. */
    val audioResumeSeconds: Int = 0,
    /** null identifies a persisted record from before explicit audio progress migration. */
    val audioProgressVersion: Int? = 1,
    val totalChapters: Int = 0,
    /** Serialized TXTChapterConfiguration JSON; null uses the default automatic import algorithm. */
    val txtChapterConfigurationJson: String? = null,
    /** Count of newly discovered unread chapters (maps to iOS `unreadNewChapterCount` / `unreadUpdateCount`). */
    val unreadChapterCount: Int = 0,
    /** Last successful directory check epoch ms (maps to iOS `lastUpdateCheckAt`). */
    val lastUnreadCheckAt: Long? = null,
    /** Source `Chapter.index` of the last fully read chapter; null means nothing finished yet. */
    val lastFinishedChapterIndex: Int? = null,
    /** Local discovery time epoch ms when new chapters arrived (maps to iOS `lastChapterDiscoveredAt`). */
    val lastNewChapterAt: Long? = null,
    val isPinned: Boolean = false,
    val shelfGroup: String = "",
    val readingStatusRaw: String? = null,
    val fattenTargetChapters: Int? = null,
    val isPreviewOnly: Boolean? = null,
    val isUpdateCheckDisabled: Boolean? = null,
    /** When true, book is hidden from main shelf and accessible only inside 藏书暗格 (Private Bookshelf). */
    val isPrivate: Boolean = false,
    /** Lowercase hex SHA-256 digest of imported local file bytes for duplicate detection. */
    val contentFileHash: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
    val lastReadAt: Long = addedAt
) {
    val sourceType: BookSourceType
        get() = BookSourceType.fromRaw(sourceTypeRaw)

    val readingStatus: BookReadingStatus
        get() = BookReadingStatus.fromRaw(readingStatusRaw)

    val resolvedFattenTarget: Int
        get() = (fattenTargetChapters ?: 30).coerceIn(5, 500)

    val isFattenGoalReached: Boolean
        get() = readingStatus == BookReadingStatus.FATTENING && unreadChapterCount >= resolvedFattenTarget

    val fattenStatusBadgeText: String?
        get() {
            if (readingStatus != BookReadingStatus.FATTENING) return null
            return if (isFattenGoalReached) "已肥可宰" else "养肥 $unreadChapterCount/$resolvedFattenTarget"
        }

    val isInBookshelf: Boolean
        get() = isPreviewOnly != true

    val autoUpdateDisabled: Boolean
        get() = isUpdateCheckDisabled == true

    val isAudioBook: Boolean
        get() = sourceType.isAudio

    val isMangaBook: Boolean
        get() = sourceType.isManga

    val isVideoBook: Boolean
        get() = sourceType.isVideo

    val resolvedMediaCategory: BookMediaCategory
        get() = BookMediaUrlDetector.resolveMediaCategory(
            sourceType = sourceType,
            bookURL = bookURL,
            tocURL = tocURL
        )

    val isOnlineNovel: Boolean
        get() = (sourceType == BookSourceType.CUSTOM_API || sourceType.isLegadoBacked) &&
            resolvedMediaCategory == BookMediaCategory.NOVEL

    val readingProgress: Double
        get() {
            if (totalChapters <= 0) return 0.0
            return ((currentChapterIndex + 1).toDouble() / totalChapters.toDouble()).coerceIn(0.0, 1.0)
        }

    val shelfReadingProgress: Double
        get() {
            if (readingStatus == BookReadingStatus.FINISHED) return 1.0
            if (totalChapters <= 0) return 0.0
            val hasRecordedProgress = currentChapterIndex > 0 ||
                currentCharOffset > 0 ||
                audioResumeSeconds > 0 ||
                lastFinishedChapterIndex != null ||
                (lastReadAt - addedAt) > 1000L
            if (!hasRecordedProgress) return 0.0
            return ((currentChapterIndex + 1).toDouble() / totalChapters.toDouble()).coerceIn(0.0, 1.0)
        }

    // iOS compatibility aliases
    val unreadUpdateCount: Int get() = unreadChapterCount
    val lastUpdateCheckAt: Long? get() = lastUnreadCheckAt
    val lastChapterDiscoveredAt: Long? get() = lastNewChapterAt
}

@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["bookId"]),
        Index(value = ["bookId", "index"])
    ]
)
data class ChapterEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val bookId: String,
    val index: Int,
    val title: String,
    /** Relative path inside EPUB directory, or remote URL for online chapters. */
    val url: String = "",
    /** Byte offset inside normalized UTF-8 book.txt (for TXT files). */
    val byteOffset: Long = 0L,
    /** Byte length inside normalized UTF-8 book.txt (for TXT files). */
    val byteLength: Int = 0,
    /** Cached chapter plain text for online books (null if not yet fetched). */
    val cachedContent: String? = null,
    /** Cached serialized `ChapterCommentsBundle` JSON for paragraph/god/chapter comments. */
    val cachedCommentsJSON: String? = null
) {
    fun isCached(sourceType: BookSourceType? = null): Boolean {
        if (!cachedContent.isNullOrEmpty()) return true
        return byteLength > 0 ||
            sourceType == BookSourceType.LOCAL_EPUB ||
            sourceType == BookSourceType.LOCAL_MOBI ||
            sourceType == BookSourceType.LOCAL_AUDIO
    }

    fun toMeta(): ChapterMeta = ChapterMeta(
        index = index,
        title = title,
        url = url,
        byteOffset = byteOffset,
        byteLength = byteLength
    )
}

@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["bookId"]),
        Index(value = ["bookId", "chapterIndex"])
    ]
)
data class BookmarkEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val bookId: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val charOffset: Int,
    val excerpt: String,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val positionKindRaw: String? = null
) {
    val positionKind: BookmarkPositionKind?
        get() = BookmarkPositionKind.fromRaw(positionKindRaw)
}

@Entity(
    tableName = "book_sources",
    indices = [
        Index(value = ["enabled"]),
        Index(value = ["updatedAt"])
    ]
)
data class BookSourceEntity(
    @PrimaryKey
    val sourceURL: String,
    val name: String,
    val groupName: String = "",
    val enabled: Boolean = true,
    val rawJSON: String,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val discoverySignature: BookSourceRuleSignature
        get() = BookSourceRuleSignature(
            sourceURL = sourceURL,
            enabled = enabled,
            rawJSONByteCount = rawJSON.toByteArray(Charsets.UTF_8).size,
            rawJSONDigest = fnv1a64(rawJSON)
        )

    companion object {
        internal fun fnv1a64(text: String): ULong {
            var hash = 14695981039346656037UL
            for (byte in text.toByteArray(Charsets.UTF_8)) {
                hash = hash xor byte.toUByte().toULong()
                hash *= 1099511628211UL
            }
            return hash
        }
    }
}

data class BookSourceRuleSignature(
    val sourceURL: String,
    val enabled: Boolean,
    val rawJSONByteCount: Int,
    val rawJSONDigest: ULong
)

@Entity(tableName = "replace_rules")
data class ReplaceRuleEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val pattern: String,
    val replacement: String = "",
    val isRegex: Boolean = true,
    val isEnabled: Boolean = true,
    /** Empty means global; otherwise comma-separated book titles. */
    val scope: String = "",
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toSnapshot(): ReplaceRuleSnapshot = ReplaceRuleSnapshot(
        name = name,
        pattern = pattern,
        replacement = replacement,
        isRegex = isRegex,
        isEnabled = isEnabled,
        scope = scope
    )
}

@Entity(tableName = "highlight_rules")
data class HighlightRuleEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val pattern: String,
    val isRegex: Boolean = false,
    val colorHex: String = HighlightInkColor.CINNABAR.hex,
    val styleRaw: String = HighlightRuleStyle.TEXT_COLOR.rawValue,
    val isEnabled: Boolean = true,
    /** Empty string = global across all books; non-empty = applies only to books matching `scope`. */
    val scope: String = ""
) {
    val style: HighlightRuleStyle
        get() = HighlightRuleStyle.fromRaw(styleRaw)

    fun toDomain(): HighlightRule = HighlightRule(
        id = id,
        name = name,
        pattern = pattern,
        isRegex = isRegex,
        colorHex = colorHex,
        style = style,
        isEnabled = isEnabled,
        scope = scope
    )
}

@Entity(
    tableName = "reading_sessions",
    indices = [
        Index(value = ["dayKey"]),
        Index(value = ["bookId"])
    ]
)
data class ReadingSessionEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val bookId: String,
    val bookTitle: String,
    /** Local calendar day string `yyyy-MM-dd` for fast daily aggregation & streak computation. */
    val dayKey: String,
    val durationSeconds: Int,
    val recordedAt: Long = System.currentTimeMillis(),
    val startedAt: Long? = recordedAt,
    val activityKindRaw: String? = null
) {
    val activityKind: ReadingActivityKind?
        get() = ReadingActivityKind.fromRaw(activityKindRaw)
}

@Entity(
    tableName = "reader_notes",
    indices = [
        Index(value = ["bookId"]),
        Index(value = ["bookId", "chapterIndex"])
    ]
)
data class ReaderNoteEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val bookId: String,
    val chapterIndex: Int,
    /** `-1` means chapter review (章评); `>= 0` means paragraph note / highlight (段评/划线). */
    val paragraphIndex: Int,
    val paragraphExcerpt: String = "",
    val content: String,
    /** Non-empty hex string (e.g. `#B83D2B`) when this note carries a visible highlight underline. */
    val highlightColorHex: String = "",
    val bookTitle: String = "",
    val chapterTitle: String = "",
    val createdAt: Long = System.currentTimeMillis()
) {
    val highlightColor: HighlightInkColor?
        get() = HighlightInkColor.fromHex(highlightColorHex)
}

@Entity(
    tableName = "vocabulary_entries",
    indices = [
        Index(value = ["bookId"]),
        Index(value = ["word"])
    ]
)
data class VocabularyEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val word: String,
    val phonetic: String = "",
    val definition: String = "",
    val contextSentence: String = "",
    val bookId: String = "",
    val bookTitle: String = "",
    val chapterIndex: Int = 0,
    val chapterTitle: String = "",
    /** 0 = new, 1 = learning, 2 = mastered. */
    val masteryLevel: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
) {
    val isMastered: Boolean
        get() = masteryLevel >= 2
}

@Entity(
    tableName = "tts_pronunciation_rules",
    indices = [
        Index(value = ["bookId"]),
        Index(value = ["source"])
    ]
)
data class TtsPronunciationRuleEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val source: String,
    val spoken: String,
    /** Null applies globally across all books; non-null scopes to a specific book ID. */
    val bookId: String? = null,
    val isEnabled: Boolean = true,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Lightweight URL-based media detector matching iOS `Book.resolvedMediaCategory` fallback
 * for legacy multi-mode aggregate Legado sources stored as `legadoSource`.
 */
object BookMediaUrlDetector {
    private val audioMarkers = listOf(
        "\"tab\":\"听书\"",
        "\"tab\": \"听书\"",
        "\"tab\":\"有声\"",
        "\"tab\": \"有声\"",
        "\"tab\":\"audio\"",
        "\"tab\": \"audio\"",
        "\"type\":\"audio\"",
        "tab=听书",
        "tab=%e5%90%ac%e4%b9%a6",
        "tab=audio",
        "type=audio",
        "融合4听书",
        "mode=audio",
        "?uxt=3",
        "&uxt=3",
        "/type/3/"
    )

    private val audioExtensions = setOf("mp3", "m4a", "m4b", "aac", "m3u8", "wav", "flac", "ogg", "opus")

    private val mangaMarkers = listOf(
        "\"tab\":\"漫画\"",
        "\"tab\": \"漫画\"",
        "\"tab\":\"manga\"",
        "\"type\":\"manga\"",
        "tab=漫画",
        "tab=%e6%bc%ab%e7%94%bb",
        "tab=manga",
        "type=manga",
        "mode=manga"
    )

    private val videoMarkers = listOf(
        "\"tab\":\"短剧\"",
        "\"tab\": \"短剧\"",
        "\"tab\":\"视频\"",
        "\"tab\":\"video\"",
        "\"type\":\"video\"",
        "tab=短剧",
        "tab=video",
        "type=video",
        "mode=video"
    )

    fun isAudioBookURL(rawURL: String): Boolean {
        val trimmed = rawURL.trim()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase()
        if (audioMarkers.any { lower.contains(it) }) return true
        val urlPart = trimmed.substringBefore(",{").substringBefore('?').substringBefore('#')
        val ext = urlPart.substringAfterLast('.', "").lowercase()
        return ext in audioExtensions
    }

    fun isMangaBookURL(rawURL: String): Boolean {
        val lower = rawURL.trim().lowercase()
        if (lower.isEmpty()) return false
        return mangaMarkers.any { lower.contains(it) }
    }

    fun isVideoBookURL(rawURL: String): Boolean {
        val lower = rawURL.trim().lowercase()
        if (lower.isEmpty()) return false
        return videoMarkers.any { lower.contains(it) }
    }

    fun resolveMediaCategory(
        sourceType: BookSourceType,
        bookURL: String,
        tocURL: String
    ): BookMediaCategory {
        if (sourceType.isAudio || isAudioBookURL(bookURL) || isAudioBookURL(tocURL)) {
            return BookMediaCategory.AUDIO
        }
        if (sourceType.isManga || isMangaBookURL(bookURL) || isMangaBookURL(tocURL)) {
            return BookMediaCategory.MANGA
        }
        if (sourceType.isVideo || isVideoBookURL(bookURL) || isVideoBookURL(tocURL)) {
            return BookMediaCategory.VIDEO
        }
        return BookMediaCategory.NOVEL
    }
}
