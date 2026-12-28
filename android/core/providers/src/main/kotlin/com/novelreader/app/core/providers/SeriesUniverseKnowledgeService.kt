package com.novelreader.app.core.providers

data class SeriesSharedCharacter(
    val id: String,
    val name: String,
    val aliases: String,
    val summary: String,
    val sourceBookId: String,
    val sourceBookTitle: String,
    val firstSeenChapterIndex: Int
)

data class SeriesSharedWorldbuilding(
    val id: String,
    val categoryName: String,
    val name: String,
    val summary: String,
    val sourceBookId: String,
    val sourceBookTitle: String
)

data class SeriesSharedClue(
    val id: String,
    val sourceBookId: String,
    val sourceBookTitle: String,
    val chapterIndex: Int,
    val title: String,
    val clueExcerpt: String,
    val isResolved: Boolean
)

data class SeriesUniverseSnapshot(
    val collectionNames: List<String> = emptyList(),
    val siblingBookTitles: List<String> = emptyList(),
    val characters: List<SeriesSharedCharacter> = emptyList(),
    val worldbuilding: List<SeriesSharedWorldbuilding> = emptyList(),
    val pendingClues: List<SeriesSharedClue> = emptyList()
) {
    val isEmpty: Boolean
        get() = characters.isEmpty() && worldbuilding.isEmpty() && pendingClues.isEmpty()
}

data class SeriesBookMeta(
    val id: String,
    val title: String,
    val currentChapterIndex: Int,
    val isPrivate: Boolean = false
)

data class SeriesForeshadowingEchoHit(
    val clue: SeriesSharedClue,
    val matchedTerm: String,
    val isCrossBook: Boolean
)

/**
 * Shared-universe series link aggregator and cross-book foreshadowing payoff echo detector
 * (mirroring iOS `SeriesUniverseKnowledgeService.swift`). Strictly respects each sibling book's
 * read ceiling (`chapterIndex <= currentChapterIndex`) and excludes private vault books.
 */
object SeriesUniverseKnowledgeService {

    /**
     * Resolves unique ordered sibling book IDs sharing a universe via collections or linked prequels.
     */
    fun resolveSharedSiblingBookIds(
        bookId: String,
        collectionBookIdGroups: List<List<String>>,
        linkedPrequelBookIds: List<String> = emptyList()
    ): List<String> {
        val seen = linkedSetOf(bookId)
        val ordered = mutableListOf<String>()
        for (group in collectionBookIdGroups) {
            if (bookId !in group) continue
            for (candidate in group) {
                if (seen.add(candidate)) ordered.add(candidate)
            }
        }
        for (prequel in linkedPrequelBookIds) {
            if (seen.add(prequel)) ordered.add(prequel)
        }
        return ordered
    }

    fun buildUniverseSnapshot(
        bookId: String,
        collectionNames: List<String>,
        siblingBookIds: List<String>,
        booksById: Map<String, SeriesBookMeta>,
        charactersByBookId: Map<String, List<KnowledgeBrainCharacterInput>>,
        codexByBookId: Map<String, List<KnowledgeBrainCodexInput>>,
        cluesByBookId: Map<String, List<KnowledgeBrainClueInput>>
    ): SeriesUniverseSnapshot {
        if (siblingBookIds.isEmpty()) {
            return SeriesUniverseSnapshot(collectionNames = collectionNames)
        }

        val siblingTitles = mutableListOf<String>()
        val sharedChars = mutableListOf<SeriesSharedCharacter>()
        val sharedCodex = mutableListOf<SeriesSharedWorldbuilding>()
        val sharedClues = mutableListOf<SeriesSharedClue>()

        for (siblingId in siblingBookIds) {
            if (siblingId == bookId) continue
            val sibling = booksById[siblingId] ?: continue
            if (sibling.isPrivate) continue
            siblingTitles.add(sibling.title)
            val ceiling = maxOf(0, sibling.currentChapterIndex)

            for (ch in charactersByBookId[siblingId].orEmpty()) {
                if (ch.firstSeenChapterIndex > ceiling) continue
                sharedChars.add(
                    SeriesSharedCharacter(
                        id = ch.id,
                        name = ch.name,
                        aliases = ch.aliases,
                        summary = ch.summary,
                        sourceBookId = siblingId,
                        sourceBookTitle = sibling.title,
                        firstSeenChapterIndex = ch.firstSeenChapterIndex
                    )
                )
            }

            for (entry in codexByBookId[siblingId].orEmpty()) {
                if (entry.firstChapterIndex > ceiling) continue
                sharedCodex.add(
                    SeriesSharedWorldbuilding(
                        id = entry.id,
                        categoryName = entry.categoryName,
                        name = entry.name,
                        summary = entry.summary,
                        sourceBookId = siblingId,
                        sourceBookTitle = sibling.title
                    )
                )
            }

            for (clue in cluesByBookId[siblingId].orEmpty()) {
                if (clue.isResolved || clue.chapterIndex > ceiling) continue
                sharedClues.add(
                    SeriesSharedClue(
                        id = clue.id,
                        sourceBookId = siblingId,
                        sourceBookTitle = sibling.title,
                        chapterIndex = clue.chapterIndex,
                        title = clue.title,
                        clueExcerpt = clue.excerpt,
                        isResolved = false
                    )
                )
            }
        }

        return SeriesUniverseSnapshot(
            collectionNames = collectionNames,
            siblingBookTitles = siblingTitles,
            characters = sharedChars,
            worldbuilding = sharedCodex,
            pendingClues = sharedClues
        )
    }

    /**
     * Detects pending foreshadowing clues from earlier chapters of the current book AND from
     * already-read chapters of shared-universe sibling books that echo inside [currentChapterText].
     */
    fun findCrossBookForeshadowingEchoes(
        bookId: String,
        currentChapterText: String,
        currentChapterIndex: Int,
        siblingBookIds: List<String>,
        booksById: Map<String, SeriesBookMeta>,
        cluesByBookId: Map<String, List<KnowledgeBrainClueInput>>
    ): List<SeriesForeshadowingEchoHit> {
        if (currentChapterText.isBlank()) return emptyList()
        val hits = mutableListOf<SeriesForeshadowingEchoHit>()
        val lowerText = currentChapterText.lowercase()

        // 1. Same-book earlier pending clues (`chapterIndex < currentChapterIndex`)
        val currentBookTitle = booksById[bookId]?.title.orEmpty()
        for (clue in cluesByBookId[bookId].orEmpty()) {
            if (clue.isResolved || clue.chapterIndex >= currentChapterIndex) continue
            val matchedTerm = findEchoKeyword(clue, lowerText) ?: continue
            hits.add(
                SeriesForeshadowingEchoHit(
                    clue = SeriesSharedClue(
                        id = clue.id,
                        sourceBookId = bookId,
                        sourceBookTitle = currentBookTitle,
                        chapterIndex = clue.chapterIndex,
                        title = clue.title,
                        clueExcerpt = clue.excerpt,
                        isResolved = false
                    ),
                    matchedTerm = matchedTerm,
                    isCrossBook = false
                )
            )
        }

        // 2. Shared-universe sibling pending clues strictly within sibling's read ceiling
        for (siblingId in siblingBookIds) {
            if (siblingId == bookId) continue
            val sibling = booksById[siblingId] ?: continue
            if (sibling.isPrivate) continue
            val ceiling = maxOf(0, sibling.currentChapterIndex)
            for (clue in cluesByBookId[siblingId].orEmpty()) {
                if (clue.isResolved || clue.chapterIndex > ceiling) continue
                val matchedTerm = findEchoKeyword(clue, lowerText) ?: continue
                hits.add(
                    SeriesForeshadowingEchoHit(
                        clue = SeriesSharedClue(
                            id = clue.id,
                            sourceBookId = siblingId,
                            sourceBookTitle = sibling.title,
                            chapterIndex = clue.chapterIndex,
                            title = clue.title,
                            clueExcerpt = clue.excerpt,
                            isResolved = false
                        ),
                        matchedTerm = matchedTerm,
                        isCrossBook = true
                    )
                )
            }
        }
        return hits
    }

    private fun findEchoKeyword(clue: KnowledgeBrainClueInput, lowerChapterText: String): String? {
        val candidates = buildList {
            val cleanTitle = clue.title.trim()
            if (cleanTitle.length >= 2) add(cleanTitle)
            // Extract quoted or salient 2..8 char terms from clue title & excerpt
            for (part in (clue.title + " " + clue.excerpt).split(' ', '，', '。', '、', '：', ':', '「', '」', '《', '》', '（', '）', '/', '|')) {
                val p = part.trim()
                if (p.length in 2..12) add(p)
            }
        }.distinct()
        return candidates.firstOrNull { term -> lowerChapterText.contains(term.lowercase()) }
    }
}
