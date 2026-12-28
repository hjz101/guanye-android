package com.novelreader.app.core.sync

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookSourceEntity
import com.novelreader.app.core.model.BookSourceType
import com.novelreader.app.core.model.BookmarkEntity
import com.novelreader.app.core.model.ReaderNoteEntity
import com.novelreader.app.core.model.ReadingSessionEntity
import com.novelreader.app.core.model.ReplaceRuleEntity
import com.novelreader.app.core.theme.ThemePack
import java.time.Instant
import java.util.UUID

data class LocalSyncSnapshot(
    val books: List<BookEntity> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val bookSources: List<BookSourceEntity> = emptyList(),
    val replaceRules: List<ReplaceRuleEntity> = emptyList(),
    val notes: List<ReaderNoteEntity> = emptyList(),
    val readingSessions: List<ReadingSessionEntity> = emptyList(),
    val customThemes: List<ThemePack> = emptyList(),
    val activeThemePackId: String? = null,
    val readerThemePackId: String? = null,
    val bookThemeBindings: Map<String, String> = emptyMap(),
    val pendingTxtRecoveries: List<PendingTxtRecoveryPayloadDto> = emptyList(),
    val chapterPreloadCount: Int = 2,
    val eyeCare: EyeCareBackupDto? = null,
    val animationBindings: AnimationBindingsBackupDto? = null,
    val vocabularyEntries: List<VocabularyEntryBackupDto> = emptyList(),
    val chapterStudyNotesJson: String? = null,
    val characters: List<CharacterBackupDto> = emptyList(),
    val foreshadowing: List<ForeshadowingBackupDto> = emptyList(),
    val worldbuilding: List<WorldbuildingBackupDto> = emptyList(),
    val collections: List<BookCollectionBackupDto> = emptyList(),
    val fattenGoals: Map<String, Int> = emptyMap(),
    val ttsPronunciationRules: List<TtsPronunciationRuleBackupDto> = emptyList(),
    val ambientSoundPreset: String? = null,
    val themeHubSources: List<ThemeHubSourceBackupDto> = emptyList()
)

data class PreparedBackupUpload(
    val payload: NovelReaderBackupPayload,
    val contentHash: String,
    val isChanged: Boolean,
    val mode: BackupSyncMode
)

data class MergedSyncResult(
    val state: LocalSyncSnapshot,
    val summary: WebDAVRestoreSummary,
    /** Restored chapter preload count if present in remote preferences. */
    val restoredChapterPreloadCount: Int?,
    /** Restored eye-care config if present. */
    val restoredEyeCare: EyeCareBackupDto?,
    /** Always `true` on Android (fixed 4+1 Dock; remote `tabBarFourPlusOneEnabled` is ignored). */
    val effectiveDockFourPlusOne: Boolean = true
)

/**
 * Pure, deterministic WebDAV v4 snapshot builder and merge engine matching iOS
 * `WebDAVSyncService+SnapshotSync.swift`.
 */
object WebDAVSyncMerger {

    private val localBookSourceTypes = setOf(
        BookSourceType.LOCAL_TXT.rawValue,
        BookSourceType.LOCAL_EPUB.rawValue,
        BookSourceType.LOCAL_AUDIO.rawValue,
        BookSourceType.LOCAL_PDF.rawValue,
        BookSourceType.LOCAL_CBZ.rawValue
    )

    fun isLocalBookSourceType(sourceTypeRaw: String): Boolean = sourceTypeRaw in localBookSourceTypes

    /**
     * Builds a Schema v4 [NovelReaderBackupPayload] from [localState].
     * Always emits `schemaVersion = 4` and `preferences.tabBarFourPlusOneEnabled = true`.
     */
    fun buildPayload(
        localState: LocalSyncSnapshot,
        localTxtIdentities: Map<String, TxtDirectoryIdentityDto> = emptyMap(),
        localChaptersByBookId: Map<String, List<ChapterBackupDto>> = emptyMap(),
        scope: WebDAVBackupScope = WebDAVBackupScope.ALL,
        exportedAtIso8601: String = Instant.now().toString()
    ): NovelReaderBackupPayload {
        val bookmarksByBook = localState.bookmarks.groupBy { it.bookId }

        val bookDtos = if (scope.booksAndProgress) {
            localState.books.filter { it.isInBookshelf }.map { book ->
                val isLocal = isLocalBookSourceType(book.sourceTypeRaw)
                val chapters = if (isLocal) localChaptersByBookId[book.id]?.takeIf { it.isNotEmpty() } else null
                val txtConfig = book.txtChapterConfigurationJson?.let { raw ->
                    runCatching { WebDAVBackupJson.decodeFromString(TxtChapterConfigurationDto.serializer(), raw) }.getOrNull()
                }
                BookBackupDto(
                    id = book.id,
                    title = book.title,
                    author = book.author,
                    intro = book.intro,
                    sourceTypeRaw = book.sourceTypeRaw,
                    sourceIdentifier = book.sourceIdentifier,
                    bookURL = book.bookURL,
                    tocURL = book.tocURL,
                    coverRemoteURL = book.coverRemoteURL,
                    currentChapterIndex = book.currentChapterIndex,
                    currentCharOffset = book.currentCharOffset,
                    audioResumeSeconds = book.audioResumeSeconds,
                    audioProgressVersion = book.audioProgressVersion ?: 1,
                    totalChapters = book.totalChapters,
                    isPinned = book.isPinned,
                    shelfGroup = book.shelfGroup,
                    lastReadAt = Instant.ofEpochMilli(book.lastReadAt).toString(),
                    bookmarks = bookmarksByBook[book.id].orEmpty().map { bm ->
                        BookmarkBackupDto(
                            id = bm.id,
                            chapterIndex = bm.chapterIndex,
                            chapterTitle = bm.chapterTitle,
                            charOffset = bm.charOffset,
                            excerpt = bm.excerpt,
                            note = bm.note,
                            createdAt = Instant.ofEpochMilli(bm.createdAt).toString(),
                            positionKindRaw = bm.positionKindRaw
                        )
                    },
                    txtChapterConfiguration = txtConfig,
                    txtDirectoryIdentity = localTxtIdentities[book.id],
                    coverLocalPath = book.coverLocalPath,
                    localChapters = chapters,
                    readingStatusRaw = book.readingStatusRaw,
                    fattenTargetChapters = book.fattenTargetChapters
                )
            }
        } else {
            emptyList()
        }

        val sourceDtos = if (scope.sourcesAndRules) {
            localState.bookSources.map {
                BookSourceBackupDto(
                    sourceURL = it.sourceURL,
                    name = it.name,
                    groupName = it.groupName,
                    enabled = it.enabled,
                    rawJSON = it.rawJSON
                )
            }
        } else {
            emptyList()
        }

        val ruleDtos = if (scope.sourcesAndRules) {
            localState.replaceRules.map {
                ReplaceRuleBackupDto(
                    name = it.name,
                    pattern = it.pattern,
                    replacement = it.replacement,
                    isRegex = it.isRegex,
                    isEnabled = it.isEnabled,
                    scope = it.scope
                )
            }
        } else {
            emptyList()
        }

        val noteDtos = if (scope.notesAndStudy) {
            localState.notes.map {
                ReaderNoteBackupDto(
                    id = it.id,
                    bookID = it.bookId,
                    chapterIndex = it.chapterIndex,
                    paragraphIndex = it.paragraphIndex,
                    paragraphExcerpt = it.paragraphExcerpt,
                    content = it.content,
                    highlightColorHex = it.highlightColorHex,
                    bookTitle = it.bookTitle,
                    chapterTitle = it.chapterTitle,
                    createdAt = Instant.ofEpochMilli(it.createdAt).toString()
                )
            }
        } else {
            emptyList()
        }

        val sessionDtos = if (scope.notesAndStudy) {
            localState.readingSessions.map {
                ReadingSessionBackupDto(
                    id = it.id,
                    bookID = it.bookId,
                    bookTitle = it.bookTitle,
                    dayKey = it.dayKey,
                    durationSeconds = it.durationSeconds,
                    recordedAt = Instant.ofEpochMilli(it.recordedAt).toString(),
                    activityKindRaw = it.activityKindRaw,
                    startedAt = it.startedAt?.let { ms -> Instant.ofEpochMilli(ms).toString() }
                )
            }
        } else {
            emptyList()
        }

        val themeDto = if (scope.themes && (localState.customThemes.isNotEmpty() ||
                localState.bookThemeBindings.isNotEmpty() ||
                localState.readerThemePackId != null ||
                localState.activeThemePackId != null)
        ) {
            ThemeBackupDto(
                customPacks = localState.customThemes.map { it.copy(isBuiltIn = false) },
                activePackID = localState.activeThemePackId,
                readerPackID = localState.readerThemePackId,
                bookThemeBindings = localState.bookThemeBindings.takeIf { it.isNotEmpty() },
                assetsBase64 = null
            )
        } else {
            null
        }

        val preferencesDto = if (scope.readerPreferences) {
            AppPreferencesBackupDto(
                chapterPreloadCount = localState.chapterPreloadCount.coerceIn(1, 5),
                tabBarFourPlusOneEnabled = true,
                eyeCare = localState.eyeCare,
                animationBindings = localState.animationBindings
            )
        } else {
            null
        }

        val hasPhase4NotesData = scope.notesAndStudy && (
            localState.vocabularyEntries.isNotEmpty() ||
                !localState.chapterStudyNotesJson.isNullOrBlank() ||
                localState.characters.isNotEmpty() ||
                localState.foreshadowing.isNotEmpty() ||
                localState.worldbuilding.isNotEmpty()
            )
        val hasPhase4ShelfData = scope.booksAndProgress && (
            localState.collections.isNotEmpty() ||
                localState.fattenGoals.isNotEmpty()
            )
        val hasV21ReaderPrefsData = scope.readerPreferences && (
            localState.ttsPronunciationRules.isNotEmpty() ||
                !localState.ambientSoundPreset.isNullOrBlank()
            )
        val hasV21ThemesData = scope.themes && localState.themeHubSources.isNotEmpty()
        val extendedDto = if (hasPhase4NotesData || hasPhase4ShelfData || hasV21ReaderPrefsData || hasV21ThemesData) {
            ExtendedUserBackupDto(
                vocabularyEntries = if (scope.notesAndStudy) localState.vocabularyEntries.takeIf { it.isNotEmpty() } else null,
                chapterStudyNotesData = if (scope.notesAndStudy) {
                    localState.chapterStudyNotesJson
                        ?.takeIf { it.isNotBlank() }
                        ?.let { java.util.Base64.getEncoder().encodeToString(it.toByteArray(Charsets.UTF_8)) }
                } else {
                    null
                },
                characters = if (scope.notesAndStudy) localState.characters.takeIf { it.isNotEmpty() } else null,
                foreshadowing = if (scope.notesAndStudy) localState.foreshadowing.takeIf { it.isNotEmpty() } else null,
                worldbuilding = if (scope.notesAndStudy) localState.worldbuilding.takeIf { it.isNotEmpty() } else null,
                collections = if (scope.booksAndProgress) localState.collections.takeIf { it.isNotEmpty() } else null,
                fattenGoals = if (scope.booksAndProgress) localState.fattenGoals.takeIf { it.isNotEmpty() } else null,
                ttsPronunciationRules = if (scope.readerPreferences) localState.ttsPronunciationRules.takeIf { it.isNotEmpty() } else null,
                ambientSoundPreset = if (scope.readerPreferences) localState.ambientSoundPreset?.takeIf { it.isNotBlank() } else null,
                themeHubSources = if (scope.themes) localState.themeHubSources.takeIf { it.isNotEmpty() } else null
            )
        } else {
            null
        }

        return NovelReaderBackupPayload(
            schemaVersion = NovelReaderBackupPayload.CURRENT_SCHEMA_VERSION,
            exportedAt = exportedAtIso8601,
            books = bookDtos,
            bookSources = sourceDtos,
            replaceRules = ruleDtos,
            themes = themeDto,
            notes = noteDtos,
            readingSessions = sessionDtos,
            pendingTXTRecoveries = if (scope.booksAndProgress) localState.pendingTxtRecoveries else emptyList(),
            preferences = preferencesDto,
            extendedData = extendedDto
        )
    }

    /**
     * Prepares an upload payload honoring [mode] (`INCREMENTAL_LOCAL_WINS` vs `MERGE_RESTORE`),
     * preserving unchecked categories from [existingRemote] (`e7b8d67`), and computing a deterministic
     * content hash (`06d5e91`) so callers can skip redundant uploads when `isChanged == false`.
     */
    fun prepareUploadPayload(
        localState: LocalSyncSnapshot,
        existingRemote: NovelReaderBackupPayload? = null,
        localTxtIdentities: Map<String, TxtDirectoryIdentityDto> = emptyMap(),
        localChaptersByBookId: Map<String, List<ChapterBackupDto>> = emptyMap(),
        scope: WebDAVBackupScope = WebDAVBackupScope.ALL,
        mode: BackupSyncMode = BackupSyncMode.INCREMENTAL_LOCAL_WINS,
        lastUploadedHash: String? = null,
        exportedAtIso8601: String = Instant.now().toString()
    ): PreparedBackupUpload {
        val effectiveState = when {
            mode == BackupSyncMode.MERGE_RESTORE && existingRemote != null -> {
                mergeRestore(
                    localState = localState,
                    remote = existingRemote,
                    localTxtIdentities = localTxtIdentities,
                    scope = scope
                ).state
            }
            else -> localState
        }

        val rawLocalPayload = buildPayload(
            localState = effectiveState,
            localTxtIdentities = localTxtIdentities,
            localChaptersByBookId = localChaptersByBookId,
            scope = scope,
            exportedAtIso8601 = exportedAtIso8601
        )

        val finalPayload = if (existingRemote != null && !scope.isFullSnapshot) {
            rawLocalPayload.preservingUnselectedCategories(fromRemote = existingRemote, scope = scope)
        } else {
            rawLocalPayload
        }

        val hash = finalPayload.normalizedContentHash()
        val changed = lastUploadedHash == null || !lastUploadedHash.equals(hash, ignoreCase = true)
        return PreparedBackupUpload(
            payload = finalPayload,
            contentHash = hash,
            isChanged = changed,
            mode = mode
        )
    }

    /**
     * Exact book matching semantics mirroring iOS `WebDAVSyncService.matchingRestoreBook`.
     * For `localTXT` with a `txtDirectoryIdentity`, requires exact identity match (`fileSHA256` + `directorySHA256` + `rule`).
     */
    fun matchingRestoreBook(
        dto: BookBackupDto,
        existingBooks: List<BookEntity>,
        localTxtIdentities: Map<String, TxtDirectoryIdentityDto>
    ): BookEntity? {
        if (dto.sourceTypeRaw == BookSourceType.LOCAL_TXT.rawValue && dto.txtDirectoryIdentity != null) {
            val expectedRule = dto.txtChapterConfiguration?.rule ?: TxtChapterRuleDto.Automatic
            val identity = dto.txtDirectoryIdentity
            if (identity.rule != expectedRule) return null

            existingBooks.firstOrNull {
                it.id.equals(dto.id, ignoreCase = true) &&
                    it.sourceTypeRaw == BookSourceType.LOCAL_TXT.rawValue &&
                    localTxtIdentities[it.id] == identity
            }?.let { return it }

            val candidates = existingBooks.filter {
                it.sourceTypeRaw == BookSourceType.LOCAL_TXT.rawValue &&
                    it.title == dto.title &&
                    it.author == dto.author &&
                    localTxtIdentities[it.id] == identity
            }
            return candidates.singleOrNull()
        }

        existingBooks.firstOrNull { it.id.equals(dto.id, ignoreCase = true) }?.let { return it }

        if (dto.bookURL.isNotEmpty()) {
            val candidates = existingBooks.filter {
                it.title == dto.title &&
                    it.author == dto.author &&
                    it.sourceTypeRaw == dto.sourceTypeRaw &&
                    it.bookURL == dto.bookURL
            }
            if (candidates.size == 1) return candidates.first()
        }
        return null
    }

    /**
     * Non-destructive merge of [remote] into [localState], preserving local edits to existing sources,
     * quarantining unsafe `localTXT` positions into `pendingTxtRecoveries`, and ignoring legacy
     * `tabBarFourPlusOneEnabled` (Android Dock is fixed 4+1).
     */
    fun mergeRestore(
        localState: LocalSyncSnapshot,
        remote: NovelReaderBackupPayload,
        localTxtIdentities: Map<String, TxtDirectoryIdentityDto> = emptyMap(),
        scope: WebDAVBackupScope = WebDAVBackupScope.ALL,
        resolveRestoredThemeAsset: (filename: String, slot: ThemePack.AssetSlot) -> String? = { filename, _ -> filename }
    ): MergedSyncResult {
        remote.validateVersion()

        val mergedBooks = localState.books.toMutableList()
        val mergedBookmarks = localState.bookmarks.toMutableList()
        val mergedSources = localState.bookSources.toMutableList()
        val mergedRules = localState.replaceRules.toMutableList()
        val mergedNotes = localState.notes.toMutableList()
        val mergedSessions = localState.readingSessions.toMutableList()
        val mergedThemes = localState.customThemes.toMutableList()
        val mergedBindings = localState.bookThemeBindings.toMutableMap()
        val mergedPendingTxt = localState.pendingTxtRecoveries.toMutableList()

        val pendingKeys = mergedPendingTxt.mapTo(HashSet()) { it.key }
        fun retainPending(recovery: PendingTxtRecoveryPayloadDto): Boolean {
            if (pendingKeys.add(recovery.key)) {
                mergedPendingTxt.add(recovery)
                return true
            }
            return false
        }

        var booksUpdated = 0
        var booksAdded = 0
        var bookmarksAdded = 0
        var sourcesMerged = 0
        var sourcesSkipped = 0
        var rulesMerged = 0
        var themesMerged = 0
        var notesAdded = 0
        var sessionsAdded = 0
        var pendingAdded = 0
        val localBooksRequiringImport = mutableListOf<String>()

        val bookIdMap = HashMap<String, String>()
        val blockedTxtBookIds = HashSet<String>()

        if (scope.booksAndProgress) {
            for (existingPending in remote.pendingTXTRecoveries) {
                if (retainPending(existingPending)) pendingAdded += 1
            }

            val existingBookmarkIds = mergedBookmarks.mapTo(HashSet()) { it.id.lowercase() }
            val existingBookmarkFingerprints = mergedBookmarks.mapTo(HashSet()) {
                "${it.bookId.lowercase()}|${it.chapterIndex}|${it.charOffset}|${it.excerpt}"
            }

            for (dto in remote.books) {
                val matched = matchingRestoreBook(dto, mergedBooks, localTxtIdentities)
                val isLocalTxt = dto.sourceTypeRaw == BookSourceType.LOCAL_TXT.rawValue
                val safeTxtDirectory = !isLocalTxt || (
                    dto.txtDirectoryIdentity != null &&
                        matched != null &&
                        localTxtIdentities[matched.id] == dto.txtDirectoryIdentity
                    )

                if (isLocalTxt && !safeTxtDirectory) {
                    blockedTxtBookIds.add(dto.id.lowercase())
                    val reason = if (matched == null) {
                        "请重新导入 TXT 原文件，再核对目录身份后恢复定位"
                    } else {
                        "原文件、目录或分章规则不同，等待安全恢复定位"
                    }
                    val relatedNotes = remote.notes.filter { it.bookID.equals(dto.id, ignoreCase = true) }
                    if (retainPending(PendingTxtRecoveryPayloadDto(book = dto, notes = relatedNotes, reason = reason))) {
                        pendingAdded += 1
                    }
                    if (matched == null) {
                        localBooksRequiringImport.add(dto.title)
                    }
                    continue
                }

                val remoteLastReadMs = parseIso8601ToEpochMs(dto.lastReadAt)
                val targetBookId: String

                if (matched != null) {
                    targetBookId = matched.id
                    bookIdMap[dto.id.lowercase()] = matched.id
                    val idx = mergedBooks.indexOfFirst { it.id == matched.id }
                    val shouldAdoptProgress = remoteLastReadMs > matched.lastReadAt ||
                        (remoteLastReadMs == matched.lastReadAt && (
                            dto.currentChapterIndex > matched.currentChapterIndex ||
                                (dto.currentChapterIndex == matched.currentChapterIndex &&
                                    dto.currentCharOffset > matched.currentCharOffset)
                            ))
                    if (shouldAdoptProgress && idx >= 0) {
                        mergedBooks[idx] = matched.copy(
                            currentChapterIndex = dto.currentChapterIndex,
                            currentCharOffset = dto.currentCharOffset,
                            audioResumeSeconds = dto.restoredAudioResumeSeconds,
                            audioProgressVersion = dto.audioProgressVersion ?: matched.audioProgressVersion ?: 1,
                            totalChapters = maxOf(matched.totalChapters, dto.totalChapters),
                            isPinned = matched.isPinned || dto.isPinned,
                            shelfGroup = matched.shelfGroup.ifBlank { dto.shelfGroup },
                            readingStatusRaw = dto.readingStatusRaw ?: matched.readingStatusRaw,
                            fattenTargetChapters = dto.fattenTargetChapters ?: matched.fattenTargetChapters,
                            lastReadAt = maxOf(matched.lastReadAt, remoteLastReadMs)
                        )
                        booksUpdated += 1
                    }
                } else if (isLocalBookSourceType(dto.sourceTypeRaw)) {
                    // Non-TXT local files (EPUB/PDF/CBZ/Audio) require file import before activation
                    localBooksRequiringImport.add(dto.title)
                    continue
                } else {
                    targetBookId = dto.id
                    bookIdMap[dto.id.lowercase()] = dto.id
                    val txtCfgJson = dto.txtChapterConfiguration?.let {
                        WebDAVBackupJson.encodeToString(TxtChapterConfigurationDto.serializer(), it)
                    }
                    mergedBooks.add(
                        BookEntity(
                            id = dto.id,
                            title = dto.title,
                            author = dto.author,
                            intro = dto.intro,
                            sourceTypeRaw = dto.sourceTypeRaw,
                            sourceIdentifier = dto.sourceIdentifier,
                            bookURL = dto.bookURL,
                            tocURL = dto.tocURL,
                            coverLocalPath = dto.coverLocalPath,
                            coverRemoteURL = dto.coverRemoteURL,
                            currentChapterIndex = dto.currentChapterIndex,
                            currentCharOffset = dto.currentCharOffset,
                            audioResumeSeconds = dto.restoredAudioResumeSeconds,
                            audioProgressVersion = dto.audioProgressVersion ?: 1,
                            totalChapters = dto.totalChapters,
                            txtChapterConfigurationJson = txtCfgJson,
                            isPinned = dto.isPinned,
                            shelfGroup = dto.shelfGroup,
                            readingStatusRaw = dto.readingStatusRaw,
                            fattenTargetChapters = dto.fattenTargetChapters,
                            lastReadAt = remoteLastReadMs
                        )
                    )
                    booksAdded += 1
                }

                for (bm in dto.bookmarks) {
                    val bmId = bm.id ?: UUID.randomUUID().toString()
                    val fp = "${targetBookId.lowercase()}|${bm.chapterIndex}|${bm.charOffset}|${bm.excerpt}"
                    if (bmId.lowercase() in existingBookmarkIds || fp in existingBookmarkFingerprints) {
                        continue
                    }
                    existingBookmarkIds.add(bmId.lowercase())
                    existingBookmarkFingerprints.add(fp)
                    mergedBookmarks.add(
                        BookmarkEntity(
                            id = bmId,
                            bookId = targetBookId,
                            chapterIndex = bm.chapterIndex,
                            chapterTitle = bm.chapterTitle,
                            charOffset = bm.charOffset,
                            excerpt = bm.excerpt,
                            note = bm.note,
                            createdAt = parseIso8601ToEpochMs(bm.createdAt),
                            positionKindRaw = bm.positionKindRaw
                        )
                    )
                    bookmarksAdded += 1
                }
            }
        }

        if (scope.sourcesAndRules) {
            val existingSourceUrls = mergedSources.mapTo(HashSet()) { it.sourceURL }
            val seenRemoteUrls = HashSet<String>()
            for (src in remote.bookSources) {
                if (!seenRemoteUrls.add(src.sourceURL)) continue
                if (src.sourceURL in existingSourceUrls) {
                    // Preserve local source edits (matches iOS testSuccessfulRestoreAuthorizesItsVersionAndPreservesLocalSources)
                    sourcesSkipped += 1
                } else {
                    existingSourceUrls.add(src.sourceURL)
                    mergedSources.add(
                        BookSourceEntity(
                            sourceURL = src.sourceURL,
                            name = src.name,
                            groupName = src.groupName,
                            enabled = src.enabled,
                            rawJSON = src.rawJSON
                        )
                    )
                    sourcesMerged += 1
                }
            }

            val existingRuleKeys = mergedRules.mapTo(HashSet()) {
                "${it.name}|${it.pattern}|${it.replacement}|${it.isRegex}|${it.scope}"
            }
            for (rule in remote.replaceRules) {
                val key = "${rule.name}|${rule.pattern}|${rule.replacement}|${rule.isRegex}|${rule.scope}"
                if (existingRuleKeys.add(key)) {
                    mergedRules.add(
                        ReplaceRuleEntity(
                            name = rule.name,
                            pattern = rule.pattern,
                            replacement = rule.replacement,
                            isRegex = rule.isRegex,
                            isEnabled = rule.isEnabled,
                            scope = rule.scope
                        )
                    )
                    rulesMerged += 1
                }
            }
        }

        if (scope.notesAndStudy) {
            val existingNoteIds = mergedNotes.mapTo(HashSet()) { it.id.lowercase() }
            for (note in remote.notes) {
                if (note.bookID.lowercase() in blockedTxtBookIds) continue
                if (!existingNoteIds.add(note.id.lowercase())) continue
                val mappedBookId = bookIdMap[note.bookID.lowercase()] ?: note.bookID
                mergedNotes.add(
                    ReaderNoteEntity(
                        id = note.id,
                        bookId = mappedBookId,
                        chapterIndex = note.chapterIndex,
                        paragraphIndex = note.paragraphIndex,
                        paragraphExcerpt = note.paragraphExcerpt,
                        content = note.content,
                        highlightColorHex = note.highlightColorHex,
                        bookTitle = note.bookTitle,
                        chapterTitle = note.chapterTitle,
                        createdAt = parseIso8601ToEpochMs(note.createdAt)
                    )
                )
                notesAdded += 1
            }

            val existingSessionIds = mergedSessions.mapTo(HashSet()) { it.id.lowercase() }
            for (session in remote.readingSessions) {
                if (!existingSessionIds.add(session.id.lowercase())) continue
                val mappedBookId = bookIdMap[session.bookID.lowercase()] ?: session.bookID
                val recordedMs = parseIso8601ToEpochMs(session.recordedAt)
                mergedSessions.add(
                    ReadingSessionEntity(
                        id = session.id,
                        bookId = mappedBookId,
                        bookTitle = session.bookTitle,
                        dayKey = session.dayKey,
                        durationSeconds = session.durationSeconds,
                        recordedAt = recordedMs,
                        startedAt = session.startedAt?.let(::parseIso8601ToEpochMs) ?: recordedMs,
                        activityKindRaw = session.activityKindRaw
                    )
                )
                sessionsAdded += 1
            }
        }

        var activePackId = localState.activeThemePackId
        var readerPackId = localState.readerThemePackId
        if (scope.themes && remote.themes != null) {
            val existingById = mergedThemes.associateBy { it.id }
            for (rawPack in remote.themes.customPacks) {
                if (rawPack.isBuiltIn) continue
                val existingLocal = existingById[rawPack.id]
                // Remap ALL theme asset slots via ThemePack.remappingAssetFilenames (matches iOS commit `bccaf6d`).
                val existingBySlot = existingLocal?.assetReferences
                    ?.associate { it.slot to it.filename }
                    .orEmpty()
                val remappedPack = rawPack
                    .remappingAssetFilenames(pruneEmptyIconOverrides = true) { filename, slot ->
                        resolveRestoredThemeAsset(filename, slot) ?: existingBySlot[slot]
                    }
                    .normalized()
                    .copy(isBuiltIn = false)

                if (existingLocal == null) {
                    mergedThemes.add(remappedPack)
                    themesMerged += 1
                } else {
                    val idx = mergedThemes.indexOfFirst { it.id == remappedPack.id }
                    if (idx >= 0) {
                        // Preserve local pack metadata while healing any missing local slots from restored assets
                        val healedLocal = existingLocal.remappingAssetFilenames(pruneEmptyIconOverrides = false) { filename, slot ->
                            resolveRestoredThemeAsset(filename, slot) ?: filename
                        }
                        mergedThemes[idx] = healedLocal
                    }
                }
            }
            remote.themes.bookThemeBindings?.forEach { (bookId, packId) ->
                val mappedBookId = bookIdMap[bookId.lowercase()] ?: bookId
                mergedBindings.putIfAbsent(mappedBookId, normalizeBuiltInPackId(packId))
            }
            if (activePackId == null && remote.themes.activePackID != null) {
                activePackId = normalizeBuiltInPackId(remote.themes.activePackID)
            }
            if (readerPackId == null && remote.themes.readerPackID != null) {
                readerPackId = normalizeBuiltInPackId(remote.themes.readerPackID)
            }
        }

        // Note: remote.preferences?.tabBarFourPlusOneEnabled is intentionally ignored on Android (fixed 4+1 Dock).
        val restoredPreload = if (scope.readerPreferences) {
            remote.preferences?.chapterPreloadCount?.coerceIn(1, 5)
        } else {
            null
        }
        val restoredEyeCare = if (scope.readerPreferences) remote.preferences?.eyeCare else null

        val mergedVocabulary = localState.vocabularyEntries.toMutableList()
        var mergedStudyNotesJson = localState.chapterStudyNotesJson
        if (scope.notesAndStudy && remote.extendedData != null) {
            val incomingVocab = remote.extendedData.vocabularyEntries.orEmpty()
            for (item in incomingVocab) {
                val existingIdx = mergedVocabulary.indexOfFirst {
                    it.id.equals(item.id, ignoreCase = true) ||
                        it.word.equals(item.word, ignoreCase = true)
                }
                if (existingIdx >= 0) {
                    val cur = mergedVocabulary[existingIdx]
                    val promotedMastered = cur.isMastered || item.isMastered
                    val promotedLevel = maxOf(cur.masteryLevel ?: 0, item.masteryLevel ?: 0)
                    if (promotedMastered != cur.isMastered || promotedLevel != (cur.masteryLevel ?: 0)) {
                        mergedVocabulary[existingIdx] = cur.copy(
                            isMastered = promotedMastered,
                            masteryLevel = promotedLevel.takeIf { it > 0 } ?: cur.masteryLevel
                        )
                    }
                } else {
                    mergedVocabulary.add(item)
                }
            }
            val remoteStudyB64 = remote.extendedData.chapterStudyNotesData
            if (mergedStudyNotesJson.isNullOrBlank() && !remoteStudyB64.isNullOrBlank()) {
                mergedStudyNotesJson = runCatching {
                    java.util.Base64.getDecoder().decode(remoteStudyB64).toString(Charsets.UTF_8)
                }.getOrNull()
            }
        }

        val mergedCharacters = localState.characters.toMutableList()
        val mergedForeshadowing = localState.foreshadowing.toMutableList()
        val mergedWorldbuilding = localState.worldbuilding.toMutableList()
        val mergedCollections = localState.collections.toMutableList()
        val mergedFattenGoals = localState.fattenGoals.toMutableMap()

        if (remote.extendedData != null) {
            if (scope.notesAndStudy) {
                val existingCharIds = mergedCharacters.mapTo(HashSet()) { it.id.lowercase() }
                for (ch in remote.extendedData.characters.orEmpty()) {
                    if (existingCharIds.add(ch.id.lowercase())) {
                        val mappedBookId = bookIdMap[ch.bookId.lowercase()] ?: ch.bookId
                        mergedCharacters.add(ch.copy(bookId = mappedBookId))
                    }
                }

                for (clue in remote.extendedData.foreshadowing.orEmpty()) {
                    val idx = mergedForeshadowing.indexOfFirst { it.id.equals(clue.id, ignoreCase = true) }
                    if (idx >= 0) {
                        val existing = mergedForeshadowing[idx]
                        if (!existing.statusRaw.equals("RESOLVED", ignoreCase = true) &&
                            clue.statusRaw.equals("RESOLVED", ignoreCase = true)
                        ) {
                            mergedForeshadowing[idx] = existing.copy(
                                statusRaw = clue.statusRaw,
                                resolvedChapterIndex = clue.resolvedChapterIndex ?: existing.resolvedChapterIndex,
                                resolutionNote = clue.resolutionNote.ifBlank { existing.resolutionNote }
                            )
                        }
                    } else {
                        val mappedBookId = bookIdMap[clue.bookId.lowercase()] ?: clue.bookId
                        mergedForeshadowing.add(clue.copy(bookId = mappedBookId))
                    }
                }

                val existingWorldIds = mergedWorldbuilding.mapTo(HashSet()) { it.id.lowercase() }
                for (entry in remote.extendedData.worldbuilding.orEmpty()) {
                    if (existingWorldIds.add(entry.id.lowercase())) {
                        val mappedBookId = bookIdMap[entry.bookId.lowercase()] ?: entry.bookId
                        mergedWorldbuilding.add(entry.copy(bookId = mappedBookId))
                    }
                }
            }

            if (scope.booksAndProgress) {
                for (col in remote.extendedData.collections.orEmpty()) {
                    val mappedBookIds = col.bookIds.map { id -> bookIdMap[id.lowercase()] ?: id }.distinct()
                    val idx = mergedCollections.indexOfFirst { it.id.equals(col.id, ignoreCase = true) }
                    if (idx >= 0) {
                        val existing = mergedCollections[idx]
                        mergedCollections[idx] = existing.copy(
                            bookIds = (existing.bookIds + mappedBookIds).distinct()
                        )
                    } else {
                        mergedCollections.add(col.copy(bookIds = mappedBookIds))
                    }
                }

                remote.extendedData.fattenGoals?.forEach { (bookId, target) ->
                    val mappedBookId = bookIdMap[bookId.lowercase()] ?: bookId
                    mergedFattenGoals.putIfAbsent(mappedBookId, target.coerceIn(5, 500))
                }
            }
        }

        val mergedTtsRules = localState.ttsPronunciationRules.toMutableList()
        var mergedAmbientPreset = localState.ambientSoundPreset
        val mergedThemeHubSources = localState.themeHubSources.toMutableList()
        if (remote.extendedData != null) {
            if (scope.readerPreferences) {
                val existingRuleIds = mergedTtsRules.mapTo(HashSet()) { it.id.lowercase() }
                val existingRuleKeys = mergedTtsRules.mapTo(HashSet()) { "${it.pattern}|${it.bookId.orEmpty().lowercase()}" }
                for (rule in remote.extendedData.ttsPronunciationRules.orEmpty()) {
                    val mappedBookId = rule.bookId?.let { id -> bookIdMap[id.lowercase()] ?: id }
                    val key = "${rule.pattern}|${mappedBookId.orEmpty().lowercase()}"
                    if (existingRuleIds.add(rule.id.lowercase()) && existingRuleKeys.add(key)) {
                        mergedTtsRules.add(rule.copy(bookId = mappedBookId))
                    }
                }
                if (mergedAmbientPreset.isNullOrBlank() && !remote.extendedData.ambientSoundPreset.isNullOrBlank()) {
                    mergedAmbientPreset = remote.extendedData.ambientSoundPreset
                }
            }
            if (scope.themes) {
                val incomingHubSources = buildList {
                    addAll(remote.extendedData.themeHubSources.orEmpty())
                    remote.extendedData.themeStoreSources?.customSources?.let { addAll(it) }
                }
                val existingHubIds = mergedThemeHubSources.mapTo(HashSet()) { it.id.lowercase() }
                val existingHubUrls = mergedThemeHubSources.mapTo(HashSet()) { it.baseUrl.trim().trimEnd('/').lowercase() }
                for (src in incomingHubSources) {
                    val normalizedUrl = src.baseUrl.trim().trimEnd('/').lowercase()
                    if (existingHubIds.add(src.id.lowercase()) && existingHubUrls.add(normalizedUrl)) {
                        mergedThemeHubSources.add(src)
                    }
                }
            }
        }

        val nextState = localState.copy(
            books = mergedBooks,
            bookmarks = mergedBookmarks,
            bookSources = mergedSources,
            replaceRules = mergedRules,
            notes = mergedNotes,
            readingSessions = mergedSessions,
            customThemes = mergedThemes,
            activeThemePackId = activePackId,
            readerThemePackId = readerPackId,
            bookThemeBindings = mergedBindings,
            pendingTxtRecoveries = mergedPendingTxt,
            chapterPreloadCount = restoredPreload ?: localState.chapterPreloadCount,
            eyeCare = restoredEyeCare ?: localState.eyeCare,
            vocabularyEntries = mergedVocabulary,
            chapterStudyNotesJson = mergedStudyNotesJson,
            characters = mergedCharacters,
            foreshadowing = mergedForeshadowing,
            worldbuilding = mergedWorldbuilding,
            collections = mergedCollections,
            fattenGoals = mergedFattenGoals,
            ttsPronunciationRules = mergedTtsRules,
            ambientSoundPreset = mergedAmbientPreset,
            themeHubSources = mergedThemeHubSources
        )

        return MergedSyncResult(
            state = nextState,
            summary = WebDAVRestoreSummary(
                booksUpdated = booksUpdated,
                booksAdded = booksAdded,
                bookmarksAdded = bookmarksAdded,
                sourcesMerged = sourcesMerged,
                sourcesSkipped = sourcesSkipped,
                rulesMerged = rulesMerged,
                themesMerged = themesMerged,
                notesAdded = notesAdded,
                sessionsAdded = sessionsAdded,
                localBooksRequiringImport = localBooksRequiringImport,
                pendingTXTRecoveries = pendingAdded
            ),
            restoredChapterPreloadCount = restoredPreload,
            restoredEyeCare = restoredEyeCare,
            effectiveDockFourPlusOne = true
        )
    }

    /**
     * Maps iOS-only 4th built-in pack (`builtin.warmIvoryGlass`) cleanly to `builtin.pureGlass`
     * since Android bundles the 3 primary built-in skins (`pureGlass`, `mistCeladon`, `midnightPrism`).
     */
    fun normalizeBuiltInPackId(packId: String): String =
        if (packId == "builtin.warmIvoryGlass") "builtin.pureGlass" else packId

    internal fun parseIso8601ToEpochMs(raw: String): Long =
        runCatching { Instant.parse(raw.trim()).toEpochMilli() }
            .getOrElse {
                runCatching { java.time.OffsetDateTime.parse(raw.trim()).toInstant().toEpochMilli() }
                    .getOrDefault(0L)
            }
}
