package com.novelreader.app.core.sync

import com.novelreader.app.core.model.BookSourceType
import com.novelreader.app.core.model.ChapterMeta
import com.novelreader.app.core.theme.ImmersiveReadingEffectsConfig
import com.novelreader.app.core.theme.ThemePack
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File

/**
 * Shared lenient [Json] codec for WebDAV Schema v4 `NovelReaderBackupPayload`.
 * Uses ISO-8601 timestamps stored as strings for exact iOS `JSONEncoder.dateEncodingStrategy = .iso8601` parity.
 */
val WebDAVBackupJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    encodeDefaults = true
    explicitNulls = false
}

enum class BackupSyncMode(val displayName: String) {
    /** Incremental local-overwrites-cloud upload (mirrors iOS commit `06d5e91`): preserves unchecked categories from remote and skips unchanged snapshots via content hash. */
    INCREMENTAL_LOCAL_WINS("增量备份（本地覆盖云端）"),

    /** Non-destructive merge-restore before upload, keeping newest progress & unioning remote records. */
    MERGE_RESTORE("合并恢复（双向保留）")
}

@Serializable
data class WebDAVBackupScope(
    val booksAndProgress: Boolean = true,
    val sourcesAndRules: Boolean = true,
    val notesAndStudy: Boolean = true,
    val readerPreferences: Boolean = true,
    val customTemplates: Boolean = true,
    val themes: Boolean = true,
    val localBooks: Boolean = true
) {
    val enabledCount: Int
        get() = listOf(
            booksAndProgress,
            sourcesAndRules,
            notesAndStudy,
            readerPreferences,
            customTemplates,
            themes,
            localBooks
        ).count { it }

    val isEmpty: Boolean get() = enabledCount == 0

    /** Whether every JSON snapshot category is selected (excludes binary `localBooks` ZIPs, matching iOS `e7b8d67`). */
    val isFullSnapshot: Boolean
        get() = booksAndProgress && sourcesAndRules && notesAndStudy && readerPreferences && customTemplates && themes

    val forSilentAutoSync: WebDAVBackupScope
        get() = copy(localBooks = false)

    companion object {
        val ALL = WebDAVBackupScope()
        const val TOTAL_COUNT = 7
    }
}

data class WebDAVConfigSnapshot(
    val serverURL: String,
    val username: String,
    val password: String,
    val remoteFolder: String = "NovelReader",
    val skipConditionalWriteHeaders: Boolean = false
)

enum class WebDAVSyncPhase(val label: String) {
    QUEUING("准备同步队列"),
    SNAPSHOTTING("打包核心数据"),
    UPLOADING_SNAPSHOT("上传核心数据"),
    SYNCING_THEMES("同步主题素材"),
    SYNCING_LOCAL_BOOKS("同步本地书籍"),
    DOWNLOADING_SNAPSHOT("下载云端备份"),
    RESTORING_THEMES("恢复主题素材"),
    RESTORING_LOCAL_BOOKS("恢复本地书籍"),
    MERGING_DATA("合并书架与进度")
}

data class WebDAVSyncProgress(
    val phase: WebDAVSyncPhase,
    val currentItem: String,
    val overallFraction: Double,
    val stageCompleted: Int = 0,
    val stageTotal: Int = 0,
    val completedStages: List<String> = emptyList(),
    val hasWarnings: Boolean = false
)

// MARK: - Swift-Compatible TXTChapterRule Serialization

/**
 * Matches iOS Swift `enum TXTChapterRule: Codable`:
 * - `.automatic`   -> `{"automatic":{}}`
 * - `.chinese`     -> `{"chinese":{}}`
 * - `.english`     -> `{"english":{}}`
 * - `.custom(pat)` -> `{"custom":{"_0":"..."}}`
 * Also leniently decodes plain strings (`"automatic"`, `"chinese"`, `"english"`).
 */
@Serializable(with = TxtChapterRuleDtoSerializer::class)
sealed class TxtChapterRuleDto {
    data object Automatic : TxtChapterRuleDto()
    data object Chinese : TxtChapterRuleDto()
    data object English : TxtChapterRuleDto()
    data class Custom(val pattern: String) : TxtChapterRuleDto()
}

object TxtChapterRuleDtoSerializer : KSerializer<TxtChapterRuleDto> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("TxtChapterRuleDto")

    override fun serialize(encoder: Encoder, value: TxtChapterRuleDto) {
        val jsonEncoder = encoder as? JsonEncoder
            ?: error("TxtChapterRuleDto requires JsonEncoder")
        val obj = when (value) {
            TxtChapterRuleDto.Automatic -> buildJsonObject { put("automatic", buildJsonObject {}) }
            TxtChapterRuleDto.Chinese -> buildJsonObject { put("chinese", buildJsonObject {}) }
            TxtChapterRuleDto.English -> buildJsonObject { put("english", buildJsonObject {}) }
            is TxtChapterRuleDto.Custom -> buildJsonObject {
                put("custom", buildJsonObject { put("_0", value.pattern) })
            }
        }
        jsonEncoder.encodeJsonElement(obj)
    }

    override fun deserialize(decoder: Decoder): TxtChapterRuleDto {
        val jsonDecoder = decoder as? JsonDecoder
            ?: error("TxtChapterRuleDto requires JsonDecoder")
        val element = jsonDecoder.decodeJsonElement()
        if (element is JsonPrimitive && element.isString) {
            return when (element.content.lowercase()) {
                "chinese" -> TxtChapterRuleDto.Chinese
                "english" -> TxtChapterRuleDto.English
                else -> TxtChapterRuleDto.Automatic
            }
        }
        val obj = element.jsonObject
        return when {
            "automatic" in obj -> TxtChapterRuleDto.Automatic
            "chinese" in obj -> TxtChapterRuleDto.Chinese
            "english" in obj -> TxtChapterRuleDto.English
            "custom" in obj -> {
                val customElem = obj.getValue("custom")
                val pattern = when (customElem) {
                    is JsonObject -> customElem["_0"]?.jsonPrimitive?.content
                        ?: customElem["pattern"]?.jsonPrimitive?.content
                        ?: ""
                    is JsonPrimitive -> customElem.content
                    else -> ""
                }
                TxtChapterRuleDto.Custom(pattern)
            }
            else -> TxtChapterRuleDto.Automatic
        }
    }
}

@Serializable
data class TxtChapterConfigurationDto(
    val rule: TxtChapterRuleDto = TxtChapterRuleDto.Automatic
)

/**
 * Cryptographic identity of a local TXT book's normalized file + chapter directory,
 * matching iOS `TXTDirectoryIdentity` (`PendingTXTRecovery.swift`).
 */
@Serializable
data class TxtDirectoryIdentityDto(
    val rule: TxtChapterRuleDto = TxtChapterRuleDto.Automatic,
    val fileSHA256: String,
    val directorySHA256: String
) {
    companion object {
        /**
         * Computes `directorySHA256` matching iOS `JSONEncoder` with `.sortedKeys` over `[ChapterMeta]`.
         * iOS `ChapterMeta` keys in alphabetical order: `byteLength`, `byteOffset`, `index`, `title`, `url`.
         */
        fun computeDirectorySha256(chapters: List<ChapterMeta>): String {
            val sb = StringBuilder()
            sb.append('[')
            chapters.sortedBy { it.index }.forEachIndexed { i, ch ->
                if (i > 0) sb.append(',')
                sb.append('{')
                sb.append("\"byteLength\":").append(ch.byteLength).append(',')
                sb.append("\"byteOffset\":").append(ch.byteOffset).append(',')
                sb.append("\"index\":").append(ch.index).append(',')
                sb.append("\"title\":").append(WebDAVBackupJson.encodeToString(kotlinx.serialization.serializer<String>(), ch.title)).append(',')
                sb.append("\"url\":").append(WebDAVBackupJson.encodeToString(kotlinx.serialization.serializer<String>(), ch.url))
                sb.append('}')
            }
            sb.append(']')
            return LocalBackupCrypto.sha256Hex(sb.toString().toByteArray(Charsets.UTF_8))
        }

        fun compute(
            normalizedTxtBytes: ByteArray,
            chapters: List<ChapterMeta>,
            rule: TxtChapterRuleDto = TxtChapterRuleDto.Automatic
        ): TxtDirectoryIdentityDto = TxtDirectoryIdentityDto(
            rule = rule,
            fileSHA256 = LocalBackupCrypto.sha256Hex(normalizedTxtBytes),
            directorySHA256 = computeDirectorySha256(chapters)
        )

        fun compute(
            normalizedTxtFile: File,
            chapters: List<ChapterMeta>,
            rule: TxtChapterRuleDto = TxtChapterRuleDto.Automatic
        ): TxtDirectoryIdentityDto = TxtDirectoryIdentityDto(
            rule = rule,
            fileSHA256 = LocalBackupCrypto.sha256Hex(normalizedTxtFile),
            directorySHA256 = computeDirectorySha256(chapters)
        )
    }
}

// MARK: - NovelReaderBackupPayload (Schema v4)

@Serializable
data class NovelReaderBackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAt: String,
    val books: List<BookBackupDto> = emptyList(),
    val bookSources: List<BookSourceBackupDto> = emptyList(),
    val replaceRules: List<ReplaceRuleBackupDto> = emptyList(),
    val themes: ThemeBackupDto? = null,
    val notes: List<ReaderNoteBackupDto> = emptyList(),
    val readingSessions: List<ReadingSessionBackupDto> = emptyList(),
    val pendingTXTRecoveries: List<PendingTxtRecoveryPayloadDto> = emptyList(),
    val preferences: AppPreferencesBackupDto? = null,
    val extendedData: ExtendedUserBackupDto? = null
) {
    fun validateVersion() {
        require(schemaVersion in 1..CURRENT_SCHEMA_VERSION) {
            "不支持备份版本 $schemaVersion，请更新应用后再恢复或同步"
        }
    }

    /**
     * Preserves remote categories that were unchecked in a narrowed [scope] backup so shrinking backup scope
     * never silently erases previously backed-up books, notes, sources, themes, or preferences
     * (exact port of iOS commit `e7b8d67`).
     */
    fun preservingUnselectedCategories(
        fromRemote: NovelReaderBackupPayload,
        scope: WebDAVBackupScope
    ): NovelReaderBackupPayload {
        val mergedBooks = when {
            scope.booksAndProgress -> books
            scope.localBooks && books.isNotEmpty() -> {
                val localById = books.associateBy { it.id.lowercase() }
                val combined = fromRemote.books.map { localById[it.id.lowercase()] ?: it }.toMutableList()
                val existingIds = combined.mapTo(HashSet()) { it.id.lowercase() }
                for (item in books) {
                    if (existingIds.add(item.id.lowercase())) combined.add(item)
                }
                combined
            }
            else -> fromRemote.books
        }

        val mergedExtended = mergeExtendedPreservingUnselected(
            localExt = extendedData,
            remoteExt = fromRemote.extendedData,
            scope = scope
        )

        return NovelReaderBackupPayload(
            schemaVersion = maxOf(schemaVersion, fromRemote.schemaVersion).coerceIn(1, CURRENT_SCHEMA_VERSION),
            exportedAt = exportedAt,
            books = mergedBooks,
            bookSources = if (scope.sourcesAndRules) bookSources else fromRemote.bookSources,
            replaceRules = if (scope.sourcesAndRules) replaceRules else fromRemote.replaceRules,
            themes = if (scope.themes) themes else fromRemote.themes,
            notes = if (scope.notesAndStudy) notes else fromRemote.notes,
            readingSessions = if (scope.notesAndStudy) readingSessions else fromRemote.readingSessions,
            pendingTXTRecoveries = if (scope.booksAndProgress) pendingTXTRecoveries else fromRemote.pendingTXTRecoveries,
            preferences = if (scope.readerPreferences) preferences else fromRemote.preferences,
            extendedData = mergedExtended
        )
    }

    /**
     * Deterministic content hash (ignoring `exportedAt`) matching iOS `06d5e91` `normalizedPayloadHash`
     * so incremental backups skip re-uploading unchanged snapshots.
     */
    fun normalizedContentHash(): String {
        val normalized = copy(exportedAt = "1970-01-01T00:00:00Z")
        val json = WebDAVBackupJson.encodeToString(serializer(), normalized)
        return LocalBackupCrypto.sha256Hex(json.toByteArray(Charsets.UTF_8))
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 4

        fun decodeFromJson(rawJson: String): NovelReaderBackupPayload {
            val payload = WebDAVBackupJson.decodeFromString(serializer(), rawJson)
            payload.validateVersion()
            return payload
        }

        private fun mergeExtendedPreservingUnselected(
            localExt: ExtendedUserBackupDto?,
            remoteExt: ExtendedUserBackupDto?,
            scope: WebDAVBackupScope
        ): ExtendedUserBackupDto? {
            if (remoteExt == null) return localExt
            val local = localExt ?: ExtendedUserBackupDto()
            return ExtendedUserBackupDto(
                readerSettings = if (scope.readerPreferences) local.readerSettings else remoteExt.readerSettings,
                contextualTypesetting = if (scope.readerPreferences) local.contextualTypesetting else remoteExt.contextualTypesetting,
                webNovelSmartFormat = if (scope.readerPreferences) local.webNovelSmartFormat else remoteExt.webNovelSmartFormat,
                highlightRules = if (scope.sourcesAndRules) local.highlightRules else remoteExt.highlightRules,
                bookDetailTemplates = if (scope.customTemplates) local.bookDetailTemplates else remoteExt.bookDetailTemplates,
                monthlyReportTemplates = if (scope.customTemplates) local.monthlyReportTemplates else remoteExt.monthlyReportTemplates,
                monthlyReportPreferences = if (scope.customTemplates) local.monthlyReportPreferences else remoteExt.monthlyReportPreferences,
                sourceSubscriptions = if (scope.sourcesAndRules) local.sourceSubscriptions else remoteExt.sourceSubscriptions,
                tasteProfile = if (scope.sourcesAndRules) local.tasteProfile else remoteExt.tasteProfile,
                bookCollections = if (scope.booksAndProgress) local.bookCollections else remoteExt.bookCollections,
                crossMediaLinks = if (scope.booksAndProgress) local.crossMediaLinks else remoteExt.crossMediaLinks,
                privateBookIDs = if (scope.booksAndProgress) local.privateBookIDs else remoteExt.privateBookIDs,
                vocabularyEntries = if (scope.notesAndStudy) local.vocabularyEntries else remoteExt.vocabularyEntries,
                characterEntries = if (scope.notesAndStudy) local.characterEntries else remoteExt.characterEntries,
                foreshadowingClues = if (scope.notesAndStudy) local.foreshadowingClues else remoteExt.foreshadowingClues,
                worldbuildingEntries = if (scope.notesAndStudy) local.worldbuildingEntries else remoteExt.worldbuildingEntries,
                chapterStudyNotesData = if (scope.notesAndStudy) local.chapterStudyNotesData else remoteExt.chapterStudyNotesData,
                chapterDwellHeatData = if (scope.notesAndStudy) local.chapterDwellHeatData else remoteExt.chapterDwellHeatData,
                bookReviewMeta = if (scope.notesAndStudy) local.bookReviewMeta else remoteExt.bookReviewMeta,
                sceneAutomation = if (scope.readerPreferences) local.sceneAutomation else remoteExt.sceneAutomation,
                themeAutoRulesEnabled = if (scope.themes) local.themeAutoRulesEnabled else remoteExt.themeAutoRulesEnabled,
                themeAutoRules = if (scope.themes) local.themeAutoRules else remoteExt.themeAutoRules,
                characters = if (scope.notesAndStudy) local.characters else remoteExt.characters,
                foreshadowing = if (scope.notesAndStudy) local.foreshadowing else remoteExt.foreshadowing,
                worldbuilding = if (scope.notesAndStudy) local.worldbuilding else remoteExt.worldbuilding,
                collections = if (scope.booksAndProgress) local.collections else remoteExt.collections,
                fattenGoals = if (scope.booksAndProgress) local.fattenGoals else remoteExt.fattenGoals,
                ttsPronunciationRules = if (scope.readerPreferences) local.ttsPronunciationRules else remoteExt.ttsPronunciationRules,
                ambientSoundPreset = if (scope.readerPreferences) local.ambientSoundPreset else remoteExt.ambientSoundPreset,
                themeHubSources = if (scope.themes) local.themeHubSources else remoteExt.themeHubSources,
                ttsExtended = if (scope.readerPreferences) local.ttsExtended else remoteExt.ttsExtended,
                themeStoreSources = if (scope.themes) local.themeStoreSources else remoteExt.themeStoreSources
            )
        }
    }
}

@Serializable
data class BookBackupDto(
    val id: String,
    val title: String,
    val author: String = "",
    val intro: String = "",
    val sourceTypeRaw: String,
    val sourceIdentifier: String = "",
    val bookURL: String = "",
    val tocURL: String = "",
    val coverRemoteURL: String? = null,
    val currentChapterIndex: Int = 0,
    val currentCharOffset: Int = 0,
    val audioResumeSeconds: Int? = null,
    val audioProgressVersion: Int? = null,
    val totalChapters: Int = 0,
    val isPinned: Boolean = false,
    val shelfGroup: String = "",
    val lastReadAt: String,
    val bookmarks: List<BookmarkBackupDto> = emptyList(),
    val txtChapterConfiguration: TxtChapterConfigurationDto? = null,
    val txtDirectoryIdentity: TxtDirectoryIdentityDto? = null,
    val coverLocalPath: String? = null,
    val localChapters: List<ChapterBackupDto>? = null,
    val readingStatusRaw: String? = null,
    val fattenTargetChapters: Int? = null
) {
    /**
     * Exact legacy audio progress migration matching iOS `BookBackupDTO.restoredAudioResumeSeconds`.
     */
    val restoredAudioResumeSeconds: Int
        get() {
            if (audioResumeSeconds != null) return audioResumeSeconds
            if (audioProgressVersion == null && BookSourceType.fromRaw(sourceTypeRaw).isAudio) {
                return currentCharOffset.coerceAtLeast(0)
            }
            return 0
        }
}

@Serializable
data class BookmarkBackupDto(
    val id: String? = null,
    val chapterIndex: Int,
    val chapterTitle: String = "",
    val charOffset: Int = 0,
    val excerpt: String = "",
    val note: String = "",
    val createdAt: String,
    val positionKindRaw: String? = null
)

@Serializable
data class ChapterBackupDto(
    val index: Int,
    val title: String,
    val url: String = "",
    val byteOffset: Long = 0L,
    val byteLength: Int = 0
)

@Serializable
data class BookSourceBackupDto(
    val sourceURL: String,
    val name: String,
    val groupName: String = "",
    val enabled: Boolean = true,
    val rawJSON: String
)

@Serializable
data class ReplaceRuleBackupDto(
    val name: String,
    val pattern: String,
    val replacement: String = "",
    val isRegex: Boolean = true,
    val isEnabled: Boolean = true,
    val scope: String = ""
)

@Serializable
data class ThemeBackupDto(
    val customPacks: List<ThemePack> = emptyList(),
    val activePackID: String? = null,
    val readerPackID: String? = null,
    val bookThemeBindings: Map<String, String>? = null,
    val assetsBase64: Map<String, String>? = null
)

@Serializable
data class ReaderNoteBackupDto(
    val id: String,
    val bookID: String,
    val chapterIndex: Int,
    val paragraphIndex: Int,
    val paragraphExcerpt: String = "",
    val content: String,
    val highlightColorHex: String = "",
    val bookTitle: String = "",
    val chapterTitle: String = "",
    val createdAt: String
)

@Serializable
data class ReadingSessionBackupDto(
    val id: String,
    val bookID: String,
    val bookTitle: String,
    val dayKey: String,
    val durationSeconds: Int,
    val recordedAt: String,
    val activityKindRaw: String? = null,
    val startedAt: String? = null
)

@Serializable
data class PendingTxtRecoveryPayloadDto(
    val book: BookBackupDto,
    val notes: List<ReaderNoteBackupDto> = emptyList(),
    val reason: String
) {
    /**
     * Stable idempotency key matching iOS `PendingTXTRecoveryPayload.key`.
     */
    val key: String
        get() {
            val normalizedNotes = notes.sortedBy { it.id }
            val canonical = buildString {
                append(book.id).append('|')
                append(book.currentChapterIndex).append('|')
                append(book.currentCharOffset).append('|')
                append(book.txtDirectoryIdentity?.fileSHA256.orEmpty()).append('|')
                append(book.txtDirectoryIdentity?.directorySHA256.orEmpty()).append('|')
                append(book.bookmarks.size).append('|')
                normalizedNotes.forEach { append(it.id).append(':') }
            }
            return LocalBackupCrypto.sha256Hex(canonical.toByteArray(Charsets.UTF_8))
        }
}

@Serializable
data class EyeCareBackupDto(
    val isEnabled: Boolean = false,
    val scopeRaw: String = "readerOnly",
    val colorTemperature: Double = 0.35,
    val tintIntensity: Double = 0.25,
    val eInkEnabled: Boolean = false,
    val eInkContrast: Double = 1.15,
    val eInkHighContrastPaper: Boolean = false,
    val eInkAutoFlashTransition: Boolean = true
)

@Serializable
data class AnimationBindingsBackupDto(
    val launchEnabled: Boolean = true,
    val launchActiveID: String = "builtin.pageTurn",
    val launchThemeBindings: Map<String, String> = emptyMap(),
    val loadingActiveID: String = "builtin.loader.flipBook",
    val loadingIndicatorSizeRaw: String = "regular",
    val loadingCustomText: String = "",
    val loadingThemeBindings: Map<String, String> = emptyMap()
)

/**
 * App-level preferences in `NovelReaderBackupPayload`.
 *
 * **Android Dock Contract**: Android fixes navigation to `4+1` (no `3+1` toggle).
 * [tabBarFourPlusOneEnabled] is leniently decoded for iOS compatibility, ignored during Android restore,
 * and always emitted as `true` on export.
 */
@Serializable
data class AppPreferencesBackupDto(
    val chapterPreloadCount: Int? = null,
    val tabBarFourPlusOneEnabled: Boolean? = true,
    val eyeCare: EyeCareBackupDto? = null,
    val animationBindings: AnimationBindingsBackupDto? = null,
    val journalBoardEntries: List<JsonElement>? = null,
    val customJournalWidgets: List<JsonElement>? = null
)

@Serializable
data class ReaderSettingsBackupDto(
    val appSkinRaw: String? = null,
    val themeRaw: String? = null,
    val customBackgroundHex: String? = null,
    val customTextHex: String? = null,
    val pageTurnModeRaw: String? = null,
    val fontFamilyRaw: String? = null,
    val customFontPostScriptName: String? = null,
    val fontSize: Double? = null,
    val lineSpacing: Double? = null,
    val paragraphSpacing: Double? = null,
    val topMargin: Double? = null,
    val bottomMargin: Double? = null,
    val leftMargin: Double? = null,
    val rightMargin: Double? = null,
    val letterSpacing: Double? = null,
    val firstLineIndentEnabled: Boolean? = null,
    val textAlignmentRaw: String? = null,
    val chineseScriptModeRaw: String? = null,
    val shelfLayoutModeRaw: String? = null,
    val shelfProgressStyleRaw: String? = null,
    val shelfShowcaseFullscreen: Boolean? = null,
    val shelfSortOrderRaw: String? = null,
    val shelfPrecacheLatestChapter: Boolean? = null,
    val volumeKeyPagingEnabled: Boolean? = null,
    val keepScreenAwake: Boolean? = null,
    val brightnessGestureEnabled: Boolean? = null,
    val autoPageIntervalSeconds: Double? = null,
    val pageTurnSpeedScale: Double? = null,
    val pageTurnResponsiveness: Double? = null,
    val pageTurnAnimationIntensity: Double? = null,
    val showInlineComments: Boolean? = null,
    val tapPagingLayoutRaw: String? = null,
    val mangaReadingModeRaw: String? = null,
    val mangaDoublePageEnabled: Boolean? = null,
    val tapZonesData: String? = null,
    val showFooterTimeAndBattery: Boolean? = null,
    val hideStatusBarWhileReading: Boolean? = null,
    val followThemePaperColors: Boolean? = null,
    val applyThemeTypographyOnSwitch: Boolean? = null,
    val discoverSourceOrder: List<String>? = null,
    val discoverRefreshIntervalRaw: Int? = null,
    val bookProfilesData: String? = null,
    val landscapeDualColumnEnabled: Boolean? = null,
    val verticalWritingEnabled: Boolean? = null,
    val verticalWritingStandardTapDirection: Boolean? = null,
    val autoSilentSourceFailover: Boolean? = null,
    val globalFontPresetRaw: String? = null,
    val globalCustomFontPostScriptName: String? = null
)

@Serializable
data class ContextualTypesettingBackupDto(
    val overrideTheme: Boolean = false,
    val dialogueStyleRaw: String = "textColor",
    val dialogueBubbleStripQuotes: Boolean = true,
    val dialogueColorHex: String? = null,
    val immersiveEffects: ImmersiveReadingEffectsConfig = ImmersiveReadingEffectsConfig.DEFAULT
)

@Serializable
data class WebNovelSmartFormatBackupDto(
    val isEnabled: Boolean = false,
    val stripAuthorPS: Boolean = false,
    val stripSiteWatermarks: Boolean = true,
    val cleanEntitiesAndInvisible: Boolean = true,
    val splitDialogue: Boolean = false,
    val normalizePunctuation: Boolean = true,
    val normalizeQuotesAndDashes: Boolean = true
)

@Serializable
data class SceneAutomationBackupDto(
    val isEnabled: Boolean = false,
    val dayStartHour: Int = 7,
    val nightStartHour: Int = 20,
    val dayThemePackID: String = "builtin.pureGlass",
    val nightThemePackID: String = "builtin.midnightPrism",
    val dayReaderThemeRaw: String = "day",
    val nightReaderThemeRaw: String = "night",
    val dayShelfLayoutRaw: String = "grid",
    val nightShelfLayoutRaw: String = "grid",
    val dayShelfFullscreen: Boolean = false,
    val nightShelfFullscreen: Boolean = false
)

@Serializable
data class BookCharacterBackupDto(
    val id: String,
    val bookID: String,
    val bookTitle: String,
    val firstSeenChapterIndex: Int,
    val lastSeenChapterIndex: Int,
    val name: String,
    val summary: String,
    val aliases: String = "",
    val updatedAt: String,
    val historyJSON: String? = null
)

@Serializable
data class VocabularyEntryBackupDto(
    val id: String = java.util.UUID.randomUUID().toString(),
    val word: String,
    val translation: String = "",
    val contextSentence: String = "",
    val bookTitle: String = "",
    val chapterTitle: String = "",
    val isMastered: Boolean = false,
    val createdAt: String = java.time.Instant.now().toString(),
    /** Optional Android-enriched fields preserved across round-trips while keeping iOS v4 JSON compatibility. */
    val phonetic: String? = null,
    val definition: String? = null,
    val masteryLevel: Int? = null
) {
    fun toExportItem(): VocabularyExportItem = VocabularyExportItem(
        id = id,
        word = word,
        phonetic = phonetic.orEmpty(),
        definition = definition ?: translation,
        translation = translation.ifBlank { definition.orEmpty() },
        contextSentence = contextSentence,
        bookTitle = bookTitle,
        chapterTitle = chapterTitle,
        masteryLevel = masteryLevel ?: if (isMastered) 2 else 0,
        isMastered = isMastered || (masteryLevel ?: 0) >= 2,
        createdAt = createdAt
    )

    companion object {
        fun fromExportItem(item: VocabularyExportItem): VocabularyEntryBackupDto = VocabularyEntryBackupDto(
            id = item.id,
            word = item.word,
            translation = item.resolvedMeaning,
            contextSentence = item.contextSentence,
            bookTitle = item.bookTitle,
            chapterTitle = item.chapterTitle,
            isMastered = item.resolvedMastered,
            createdAt = item.createdAt,
            phonetic = item.phonetic.takeIf { it.isNotBlank() },
            definition = item.definition.takeIf { it.isNotBlank() },
            masteryLevel = item.masteryLevel
        )
    }
}

@Serializable
data class CharacterBackupDto(
    val id: String = java.util.UUID.randomUUID().toString(),
    val bookId: String,
    val name: String,
    val aliases: String = "",
    val role: String = "",
    val relationshipNotes: String = "",
    val firstChapterIndex: Int = 0,
    val lastMentionChapterIndex: Int = 0,
    val appearanceChaptersJson: String = "[]",
    val createdAt: String = java.time.Instant.now().toString()
)

@Serializable
data class ForeshadowingBackupDto(
    val id: String = java.util.UUID.randomUUID().toString(),
    val bookId: String,
    val title: String,
    val plantedChapterIndex: Int = 0,
    val clueExcerpt: String = "",
    val resolvedChapterIndex: Int? = null,
    val resolutionNote: String = "",
    val statusRaw: String = "OPEN",
    val createdAt: String = java.time.Instant.now().toString()
)

@Serializable
data class WorldbuildingBackupDto(
    val id: String = java.util.UUID.randomUUID().toString(),
    val bookId: String,
    val categoryRaw: String = "LORE",
    val name: String,
    val summary: String = "",
    val firstChapterIndex: Int = 0,
    val createdAt: String = java.time.Instant.now().toString()
)

@Serializable
data class BookCollectionBackupDto(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val iconName: String = "collections_bookmark",
    val bookIds: List<String> = emptyList(),
    val sortOrder: Int = 0,
    val createdAt: String = java.time.Instant.now().toString()
)

@Serializable
data class TtsPronunciationRuleBackupDto(
    val id: String = java.util.UUID.randomUUID().toString(),
    val pattern: String,
    val replacement: String,
    val isRegex: Boolean = false,
    val isEnabled: Boolean = true,
    val bookId: String? = null,
    val note: String = ""
)

@Serializable
data class ThemeHubSourceBackupDto(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val baseUrl: String,
    val isEnabled: Boolean = true,
    val inviteCodeRequired: Boolean = false
)

@Serializable
data class TtsExtendedBackupDto(
    val multiCharacterEnabled: Boolean = false,
    val emotionModulationEnabled: Boolean = false,
    val bookCastMap: Map<String, Map<String, String>> = emptyMap(),
    val skipAuthorNotesEnabled: Boolean = false,
    val sceneAmbienceAutoEnabled: Boolean = false,
    val pronunciation: JsonElement? = null
)

@Serializable
data class ThemeStoreSourcesBackupDto(
    val customSources: List<ThemeHubSourceBackupDto> = emptyList(),
    val activeSourceID: String = ""
)

@Serializable
data class ExtendedUserBackupDto(
    val readerSettings: ReaderSettingsBackupDto? = null,
    val contextualTypesetting: ContextualTypesettingBackupDto? = null,
    val webNovelSmartFormat: WebNovelSmartFormatBackupDto? = null,
    val highlightRules: List<JsonElement>? = null,
    val bookDetailTemplates: List<JsonElement>? = null,
    val monthlyReportTemplates: List<JsonElement>? = null,
    val monthlyReportPreferences: JsonElement? = null,
    val sourceSubscriptions: List<JsonElement>? = null,
    val tasteProfile: JsonElement? = null,
    val bookCollections: List<JsonElement>? = null,
    val crossMediaLinks: List<JsonElement>? = null,
    val privateBookIDs: List<String>? = null,
    val vocabularyEntries: List<VocabularyEntryBackupDto>? = null,
    val characterEntries: List<BookCharacterBackupDto>? = null,
    val foreshadowingClues: List<JsonElement>? = null,
    val worldbuildingEntries: List<JsonElement>? = null,
    val chapterStudyNotesData: String? = null,
    val chapterDwellHeatData: String? = null,
    val bookReviewMeta: Map<String, JsonElement>? = null,
    val sceneAutomation: SceneAutomationBackupDto? = null,
    val themeAutoRulesEnabled: Boolean? = null,
    val themeAutoRules: List<JsonElement>? = null,
    /** Phase 4 typed cross-platform collections & codex fields (all optional for full v4 backward compatibility). */
    val characters: List<CharacterBackupDto>? = null,
    val foreshadowing: List<ForeshadowingBackupDto>? = null,
    val worldbuilding: List<WorldbuildingBackupDto>? = null,
    val collections: List<BookCollectionBackupDto>? = null,
    val fattenGoals: Map<String, Int>? = null,
    /** v0.3.21 optional TTS pronunciation, ambient sound preset & ThemeHub source fields (iOS commit `2d3d16c`). */
    val ttsPronunciationRules: List<TtsPronunciationRuleBackupDto>? = null,
    val ambientSoundPreset: String? = null,
    val themeHubSources: List<ThemeHubSourceBackupDto>? = null,
    val ttsExtended: TtsExtendedBackupDto? = null,
    val themeStoreSources: ThemeStoreSourcesBackupDto? = null
)

data class WebDAVRestoreSummary(
    val booksUpdated: Int = 0,
    val booksAdded: Int = 0,
    val bookmarksAdded: Int = 0,
    val sourcesMerged: Int = 0,
    val sourcesSkipped: Int = 0,
    val rulesMerged: Int = 0,
    val themesMerged: Int = 0,
    val notesAdded: Int = 0,
    val sessionsAdded: Int = 0,
    val localBooksRequiringImport: List<String> = emptyList(),
    val pendingTXTRecoveries: Int = 0,
    val localBooksRestored: Int = 0
)

/**
 * Strong HTTP validator tracked for conditional WebDAV writes (`If-Match` / `If-Unmodified-Since`),
 * matching iOS `WebDAVRemoteVersion` and RFC 9110 §8.8.2.2.
 */
@Serializable
sealed class WebDAVRemoteVersion {
    @Serializable
    @SerialName("etag")
    data class ETag(val value: String) : WebDAVRemoteVersion()

    @Serializable
    @SerialName("lastModified")
    data class LastModified(val value: String) : WebDAVRemoteVersion()

    companion object {
        private val httpDateFormatter = java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME

        fun fromHeaders(etag: String?, lastModified: String?, date: String?): WebDAVRemoteVersion? {
            val trimmedTag = etag?.trim()
            if (!trimmedTag.isNullOrEmpty() &&
                trimmedTag.startsWith("\"") &&
                trimmedTag.endsWith("\"") &&
                trimmedTag.length >= 2 &&
                !trimmedTag.substring(1, trimmedTag.length - 1).contains('"')
            ) {
                return ETag(trimmedTag)
            }
            if (!lastModified.isNullOrBlank() && !date.isNullOrBlank()) {
                val modInstant = runCatching {
                    java.time.ZonedDateTime.parse(lastModified.trim(), httpDateFormatter).toInstant()
                }.getOrNull()
                val dateInstant = runCatching {
                    java.time.ZonedDateTime.parse(date.trim(), httpDateFormatter).toInstant()
                }.getOrNull()
                if (modInstant != null && dateInstant != null) {
                    val ageSeconds = java.time.Duration.between(modInstant, dateInstant).seconds
                    if (ageSeconds >= 60L) {
                        return LastModified(lastModified.trim())
                    }
                }
            }
            return null
        }
    }
}
