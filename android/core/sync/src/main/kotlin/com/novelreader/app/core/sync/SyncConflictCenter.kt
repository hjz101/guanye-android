package com.novelreader.app.core.sync

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.model.BookSourceEntity
import com.novelreader.app.core.model.ReaderNoteEntity
import com.novelreader.app.core.model.ReplaceRuleEntity
import com.novelreader.app.core.theme.ThemePack
import com.novelreader.app.core.theme.ThemePackJson
import kotlin.math.abs

enum class SyncConflictKind(val displayName: String) {
    BOOK_PROGRESS("阅读进度"),
    BOOK_SOURCE("书源规则"),
    REPLACE_RULE("净化规则"),
    THEME_PACK("自定义主题")
}

enum class SyncConflictResolution(val displayName: String) {
    KEEP_LOCAL("保留本地"),
    KEEP_REMOTE("采用云端"),
    MERGE_NEWEST("按最新智能合并")
}

data class SyncConflictItem(
    val id: String,
    val kind: SyncConflictKind,
    val title: String,
    val subtitle: String = "",
    val localSummary: String,
    val remoteSummary: String,
    val localTimestampMs: Long = 0L,
    val remoteTimestampMs: Long = 0L,
    val recommended: SyncConflictResolution,
    /** Book-specific fields when `kind == BOOK_PROGRESS`. */
    val localChapterIndex: Int? = null,
    val localCharOffset: Int? = null,
    val remoteChapterIndex: Int? = null,
    val remoteCharOffset: Int? = null,
    val remoteAudioResumeSeconds: Int? = null,
    val totalChapters: Int? = null
)

data class SyncConflictReport(
    val remoteExportedAt: String,
    val conflicts: List<SyncConflictItem>,
    val syncedBooksCount: Int,
    val localOnlyBooksCount: Int,
    val remoteOnlyBooksCount: Int,
    val localNotesCount: Int,
    val remoteNotesCount: Int,
    val localSourcesCount: Int,
    val remoteSourcesCount: Int
) {
    val hasConflicts: Boolean get() = conflicts.isNotEmpty()
    val bookConflicts: List<SyncConflictItem> get() = conflicts.filter { it.kind == SyncConflictKind.BOOK_PROGRESS }
    val sourceConflicts: List<SyncConflictItem> get() = conflicts.filter { it.kind == SyncConflictKind.BOOK_SOURCE }
    val ruleConflicts: List<SyncConflictItem> get() = conflicts.filter { it.kind == SyncConflictKind.REPLACE_RULE }
    val themeConflicts: List<SyncConflictItem> get() = conflicts.filter { it.kind == SyncConflictKind.THEME_PACK }
}

data class SyncConflictApplyResult(
    val mergedState: LocalSyncSnapshot,
    val appliedRemoteCount: Int,
    val keptLocalCount: Int,
    val mergedNewestCount: Int,
    val importedNotesCount: Int
)

/**
 * Pure diff & non-destructive resolution engine for the Multi-Device Sync Conflict Center,
 * aligned 1:1 with iOS `SyncConflictCenterService.swift` (exact offset tolerance `< 20`,
 * audio tolerance `< 5s`) and extended to cover BookSource, ReplaceRule, and ThemePack divergence.
 */
object SyncConflictCenter {
    const val CHAR_OFFSET_TOLERANCE: Int = 20
    const val AUDIO_SECONDS_TOLERANCE: Int = 5

    fun detectConflicts(
        localState: LocalSyncSnapshot,
        remotePayload: NovelReaderBackupPayload
    ): SyncConflictReport {
        remotePayload.validateVersion()

        val conflicts = mutableListOf<SyncConflictItem>()
        val remoteExportMs = WebDAVSyncMerger.parseIso8601ToEpochMs(remotePayload.exportedAt)

        // 1. Book reading progress conflicts (matches iOS SyncConflictDiffEngine.computeDiff)
        val remoteBooksById = remotePayload.books.associateBy { it.id.lowercase() }
        val remoteBooksByTitleAuthor = LinkedHashMap<String, BookBackupDto>()
        for (dto in remotePayload.books) {
            val key = "${dto.title}|${dto.author}"
            val prev = remoteBooksByTitleAuthor[key]
            if (prev == null || WebDAVSyncMerger.parseIso8601ToEpochMs(dto.lastReadAt) >=
                WebDAVSyncMerger.parseIso8601ToEpochMs(prev.lastReadAt)
            ) {
                remoteBooksByTitleAuthor[key] = dto
            }
        }

        val matchedRemoteBookIds = HashSet<String>()
        var syncedBooksCount = 0
        var localOnlyBooksCount = 0

        for (local in localState.books.filter { it.isInBookshelf }) {
            val remote = remoteBooksById[local.id.lowercase()]
                ?: remoteBooksByTitleAuthor["${local.title}|${local.author}"]
            if (remote == null) {
                localOnlyBooksCount += 1
                continue
            }
            matchedRemoteBookIds.add(remote.id.lowercase())

            val sameChapter = local.currentChapterIndex == remote.currentChapterIndex
            val sameOffset = abs(local.currentCharOffset - remote.currentCharOffset) < CHAR_OFFSET_TOLERANCE
            val sameAudio = abs(local.audioResumeSeconds - remote.restoredAudioResumeSeconds) < AUDIO_SECONDS_TOLERANCE
            if (sameChapter && sameOffset && sameAudio) {
                syncedBooksCount += 1
                continue
            }

            val remoteLastReadMs = WebDAVSyncMerger.parseIso8601ToEpochMs(remote.lastReadAt)
            val recommended = when {
                remoteLastReadMs > local.lastReadAt -> SyncConflictResolution.KEEP_REMOTE
                local.lastReadAt > remoteLastReadMs -> SyncConflictResolution.KEEP_LOCAL
                remote.currentChapterIndex > local.currentChapterIndex -> SyncConflictResolution.KEEP_REMOTE
                remote.currentChapterIndex == local.currentChapterIndex &&
                    remote.currentCharOffset > local.currentCharOffset -> SyncConflictResolution.KEEP_REMOTE
                else -> SyncConflictResolution.KEEP_LOCAL
            }

            conflicts.add(
                SyncConflictItem(
                    id = "book:${local.id}",
                    kind = SyncConflictKind.BOOK_PROGRESS,
                    title = local.title,
                    subtitle = local.author,
                    localSummary = "第 ${local.currentChapterIndex + 1} 章 · 偏移 ${local.currentCharOffset}",
                    remoteSummary = "第 ${remote.currentChapterIndex + 1} 章 · 偏移 ${remote.currentCharOffset}",
                    localTimestampMs = local.lastReadAt,
                    remoteTimestampMs = remoteLastReadMs,
                    recommended = recommended,
                    localChapterIndex = local.currentChapterIndex,
                    localCharOffset = local.currentCharOffset,
                    remoteChapterIndex = remote.currentChapterIndex,
                    remoteCharOffset = remote.currentCharOffset,
                    remoteAudioResumeSeconds = remote.restoredAudioResumeSeconds,
                    totalChapters = maxOf(local.totalChapters, remote.totalChapters)
                )
            )
        }

        val remoteOnlyBooksCount = remotePayload.books.count { it.id.lowercase() !in matchedRemoteBookIds }

        // 2. Book source rule edit conflicts (same sourceURL, differing content/enabled/metadata)
        val remoteSourcesByUrl = remotePayload.bookSources.associateBy { it.sourceURL }
        for (localSrc in localState.bookSources) {
            val remoteSrc = remoteSourcesByUrl[localSrc.sourceURL] ?: continue
            val same = localSrc.name == remoteSrc.name &&
                localSrc.groupName == remoteSrc.groupName &&
                localSrc.enabled == remoteSrc.enabled &&
                localSrc.rawJSON.trim() == remoteSrc.rawJSON.trim()
            if (!same) {
                val recommended = if (remoteExportMs > localSrc.updatedAt) {
                    SyncConflictResolution.KEEP_REMOTE
                } else {
                    SyncConflictResolution.KEEP_LOCAL
                }
                conflicts.add(
                    SyncConflictItem(
                        id = "source:${localSrc.sourceURL}",
                        kind = SyncConflictKind.BOOK_SOURCE,
                        title = localSrc.name.ifBlank { remoteSrc.name },
                        subtitle = localSrc.sourceURL,
                        localSummary = "本地（${if (localSrc.enabled) "启用" else "停用"} · ${localSrc.rawJSON.length} 字符）",
                        remoteSummary = "云端（${if (remoteSrc.enabled) "启用" else "停用"} · ${remoteSrc.rawJSON.length} 字符）",
                        localTimestampMs = localSrc.updatedAt,
                        remoteTimestampMs = remoteExportMs,
                        recommended = recommended
                    )
                )
            }
        }

        // 3. Replace rule divergence (same name + pattern + scope, differing replacement / flags)
        val remoteRulesByKey = remotePayload.replaceRules.associateBy { "${it.name}|${it.pattern}|${it.scope}" }
        for (localRule in localState.replaceRules) {
            val key = "${localRule.name}|${localRule.pattern}|${localRule.scope}"
            val remoteRule = remoteRulesByKey[key] ?: continue
            val same = localRule.replacement == remoteRule.replacement &&
                localRule.isRegex == remoteRule.isRegex &&
                localRule.isEnabled == remoteRule.isEnabled
            if (!same) {
                val recommended = if (remoteExportMs > localRule.createdAt) {
                    SyncConflictResolution.KEEP_REMOTE
                } else {
                    SyncConflictResolution.KEEP_LOCAL
                }
                conflicts.add(
                    SyncConflictItem(
                        id = "rule:${localRule.id}",
                        kind = SyncConflictKind.REPLACE_RULE,
                        title = localRule.name,
                        subtitle = localRule.pattern,
                        localSummary = "替换为「${localRule.replacement}」（${if (localRule.isEnabled) "启用" else "停用"}）",
                        remoteSummary = "替换为「${remoteRule.replacement}」（${if (remoteRule.isEnabled) "启用" else "停用"}）",
                        localTimestampMs = localRule.createdAt,
                        remoteTimestampMs = remoteExportMs,
                        recommended = recommended
                    )
                )
            }
        }

        // 4. Custom theme pack version / config divergence (same id, differing fields)
        val remoteThemesById = remotePayload.themes?.customPacks
            ?.filter { !it.isBuiltIn }
            ?.associateBy { it.id }
            .orEmpty()
        for (localTheme in localState.customThemes.filter { !it.isBuiltIn }) {
            val remoteTheme = remoteThemesById[localTheme.id] ?: continue
            val localSerialized = ThemePackJson.encodeToString(ThemePack.serializer(), localTheme.normalized())
            val remoteSerialized = ThemePackJson.encodeToString(ThemePack.serializer(), remoteTheme.normalized())
            if (localSerialized != remoteSerialized) {
                val recommended = if (remoteTheme.version > localTheme.version) {
                    SyncConflictResolution.KEEP_REMOTE
                } else {
                    SyncConflictResolution.KEEP_LOCAL
                }
                conflicts.add(
                    SyncConflictItem(
                        id = "theme:${localTheme.id}",
                        kind = SyncConflictKind.THEME_PACK,
                        title = localTheme.name,
                        subtitle = localTheme.id,
                        localSummary = "本地 v${localTheme.version} · ${localTheme.baseSkin.displayName}",
                        remoteSummary = "云端 v${remoteTheme.version} · ${remoteTheme.baseSkin.displayName}",
                        localTimestampMs = localTheme.version.toLong(),
                        remoteTimestampMs = remoteTheme.version.toLong(),
                        recommended = recommended
                    )
                )
            }
        }

        conflicts.sortByDescending { maxOf(it.localTimestampMs, it.remoteTimestampMs) }

        return SyncConflictReport(
            remoteExportedAt = remotePayload.exportedAt,
            conflicts = conflicts,
            syncedBooksCount = syncedBooksCount,
            localOnlyBooksCount = localOnlyBooksCount,
            remoteOnlyBooksCount = remoteOnlyBooksCount,
            localNotesCount = localState.notes.size,
            remoteNotesCount = remotePayload.notes.size,
            localSourcesCount = localState.bookSources.size,
            remoteSourcesCount = remotePayload.bookSources.size
        )
    }

    /**
     * Applies user resolutions (`KEEP_LOCAL`, `KEEP_REMOTE`, `MERGE_NEWEST`) per conflict ID
     * without mutating the original [localState].
     */
    fun applyResolutions(
        localState: LocalSyncSnapshot,
        remotePayload: NovelReaderBackupPayload,
        report: SyncConflictReport,
        resolutions: Map<String, SyncConflictResolution> = emptyMap(),
        defaultResolution: SyncConflictResolution = SyncConflictResolution.MERGE_NEWEST,
        importMissingNotes: Boolean = true
    ): SyncConflictApplyResult {
        val books = localState.books.toMutableList()
        val sources = localState.bookSources.toMutableList()
        val rules = localState.replaceRules.toMutableList()
        val themes = localState.customThemes.toMutableList()
        val notes = localState.notes.toMutableList()

        val remoteSourcesByUrl = remotePayload.bookSources.associateBy { it.sourceURL }
        val remoteRulesByKey = remotePayload.replaceRules.associateBy { "${it.name}|${it.pattern}|${it.scope}" }
        val remoteThemesById = remotePayload.themes?.customPacks?.associateBy { it.id }.orEmpty()

        var appliedRemote = 0
        var keptLocal = 0
        var mergedNewest = 0

        for (conflict in report.conflicts) {
            val chosen = resolutions[conflict.id] ?: defaultResolution
            val effectiveChoice = when (chosen) {
                SyncConflictResolution.KEEP_LOCAL -> {
                    keptLocal += 1
                    SyncConflictResolution.KEEP_LOCAL
                }
                SyncConflictResolution.KEEP_REMOTE -> {
                    appliedRemote += 1
                    SyncConflictResolution.KEEP_REMOTE
                }
                SyncConflictResolution.MERGE_NEWEST -> {
                    mergedNewest += 1
                    conflict.recommended
                }
            }

            if (effectiveChoice != SyncConflictResolution.KEEP_REMOTE) continue

            when (conflict.kind) {
                SyncConflictKind.BOOK_PROGRESS -> {
                    val bookId = conflict.id.removePrefix("book:")
                    val idx = books.indexOfFirst { it.id == bookId }
                    if (idx >= 0) {
                        val existing = books[idx]
                        books[idx] = existing.copy(
                            currentChapterIndex = conflict.remoteChapterIndex ?: existing.currentChapterIndex,
                            currentCharOffset = conflict.remoteCharOffset ?: existing.currentCharOffset,
                            audioResumeSeconds = conflict.remoteAudioResumeSeconds ?: existing.audioResumeSeconds,
                            totalChapters = maxOf(existing.totalChapters, conflict.totalChapters ?: existing.totalChapters),
                            lastReadAt = maxOf(existing.lastReadAt, conflict.remoteTimestampMs)
                        )
                    }
                }
                SyncConflictKind.BOOK_SOURCE -> {
                    val url = conflict.id.removePrefix("source:")
                    val remoteSrc = remoteSourcesByUrl[url] ?: continue
                    val idx = sources.indexOfFirst { it.sourceURL == url }
                    if (idx >= 0) {
                        sources[idx] = sources[idx].copy(
                            name = remoteSrc.name,
                            groupName = remoteSrc.groupName,
                            enabled = remoteSrc.enabled,
                            rawJSON = remoteSrc.rawJSON,
                            updatedAt = maxOf(sources[idx].updatedAt, conflict.remoteTimestampMs)
                        )
                    }
                }
                SyncConflictKind.REPLACE_RULE -> {
                    val ruleId = conflict.id.removePrefix("rule:")
                    val idx = rules.indexOfFirst { it.id == ruleId }
                    if (idx >= 0) {
                        val existing = rules[idx]
                        val remoteRule = remoteRulesByKey["${existing.name}|${existing.pattern}|${existing.scope}"]
                            ?: continue
                        rules[idx] = existing.copy(
                            replacement = remoteRule.replacement,
                            isRegex = remoteRule.isRegex,
                            isEnabled = remoteRule.isEnabled
                        )
                    }
                }
                SyncConflictKind.THEME_PACK -> {
                    val themeId = conflict.id.removePrefix("theme:")
                    val remoteTheme = remoteThemesById[themeId] ?: continue
                    val idx = themes.indexOfFirst { it.id == themeId }
                    if (idx >= 0) {
                        themes[idx] = remoteTheme.normalized().copy(isBuiltIn = false)
                    }
                }
            }
        }

        var importedNotes = 0
        if (importMissingNotes && remotePayload.notes.isNotEmpty()) {
            val existingNoteIds = notes.mapTo(HashSet()) { it.id.lowercase() }
            for (dto in remotePayload.notes) {
                if (existingNoteIds.add(dto.id.lowercase())) {
                    notes.add(
                        ReaderNoteEntity(
                            id = dto.id,
                            bookId = dto.bookID,
                            chapterIndex = dto.chapterIndex,
                            paragraphIndex = dto.paragraphIndex,
                            paragraphExcerpt = dto.paragraphExcerpt,
                            content = dto.content,
                            highlightColorHex = dto.highlightColorHex,
                            bookTitle = dto.bookTitle,
                            chapterTitle = dto.chapterTitle,
                            createdAt = WebDAVSyncMerger.parseIso8601ToEpochMs(dto.createdAt)
                        )
                    )
                    importedNotes += 1
                }
            }
        }

        return SyncConflictApplyResult(
            mergedState = localState.copy(
                books = books,
                bookSources = sources,
                replaceRules = rules,
                customThemes = themes,
                notes = notes
            ),
            appliedRemoteCount = appliedRemote,
            keptLocalCount = keptLocal,
            mergedNewestCount = mergedNewest,
            importedNotesCount = importedNotes
        )
    }
}
