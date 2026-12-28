package com.novelreader.app.core.providers

import kotlinx.serialization.Serializable
import kotlin.math.ln

@Serializable
enum class KnowledgeBrainSourceKind(val displayName: String) {
    CHARACTER("人物"),
    WORLDBUILDING("设定"),
    CLUE("伏笔"),
    NOTE("笔记"),
    DIGEST("剧情"),
    CHAPTER("正文")
}

data class KnowledgeBrainDocument(
    val id: String,
    val source: KnowledgeBrainSourceKind,
    val bookId: String,
    val bookTitle: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val title: String,
    val body: String
) {
    val citationLabel: String
        get() = if (chapterIndex >= 0) {
            "《$bookTitle》· 第${chapterIndex + 1}章 · ${source.displayName}"
        } else {
            "《$bookTitle》· ${source.displayName}"
        }

    val searchableText: String
        get() = "$bookTitle $title $chapterTitle $body"
}

data class KnowledgeBrainHit(
    val document: KnowledgeBrainDocument,
    val snippet: String,
    val score: Double
) {
    val id: String get() = document.id
}

data class KnowledgeBrainBookInput(
    val id: String,
    val title: String,
    val currentChapterIndex: Int,
    val cachedChapters: List<AiChapterContextSlice> = emptyList()
)

data class KnowledgeBrainNoteInput(
    val id: String,
    val bookId: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val excerpt: String,
    val content: String
)

data class KnowledgeBrainCharacterInput(
    val id: String,
    val bookId: String,
    val name: String,
    val aliases: String,
    val summary: String,
    val firstSeenChapterIndex: Int,
    val lastSeenChapterIndex: Int
)

data class KnowledgeBrainCodexInput(
    val id: String,
    val bookId: String,
    val categoryName: String,
    val name: String,
    val summary: String,
    val firstChapterIndex: Int = 0
)

data class KnowledgeBrainClueInput(
    val id: String,
    val bookId: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val title: String,
    val excerpt: String,
    val resolutionNote: String = "",
    val isResolved: Boolean = false
)

/**
 * On-device cross-book BM25 semantic RAG engine across books, notes, characters, worldbuilding
 * codex, foreshadowing clues, and plot digests with per-book spoiler ceilings (zero GMS).
 */
object GlobalKnowledgeBrainService {

    private const val BM25_K1 = 1.5
    private const val BM25_B = 0.75

    fun collectDocuments(
        books: List<KnowledgeBrainBookInput>,
        notes: List<KnowledgeBrainNoteInput> = emptyList(),
        characters: List<KnowledgeBrainCharacterInput> = emptyList(),
        worldbuilding: List<KnowledgeBrainCodexInput> = emptyList(),
        clues: List<KnowledgeBrainClueInput> = emptyList(),
        digestsByBookId: Map<String, List<AiCompanionPlotDigest>> = emptyMap(),
        strictSpoilerFree: Boolean = true,
        includeCachedChapters: Boolean = true
    ): List<KnowledgeBrainDocument> {
        val bookMap = books.associateBy { it.id }
        val docs = mutableListOf<KnowledgeBrainDocument>()

        fun isAllowed(bookId: String, chapterIndex: Int): Boolean {
            val book = bookMap[bookId] ?: return false
            if (!strictSpoilerFree) return true
            return chapterIndex <= maxOf(0, book.currentChapterIndex)
        }

        for (ch in characters) {
            val book = bookMap[ch.bookId] ?: continue
            if (!isAllowed(ch.bookId, ch.firstSeenChapterIndex)) continue
            val aliasPart = ch.aliases.trim()
            val title = if (aliasPart.isEmpty()) ch.name else "${ch.name}（$aliasPart）"
            val body = ch.summary.trim()
            if (ch.name.isBlank() && body.isEmpty()) continue
            val anchorChapter = if (strictSpoilerFree) {
                minOf(maxOf(0, ch.lastSeenChapterIndex), maxOf(0, book.currentChapterIndex))
            } else {
                maxOf(0, ch.lastSeenChapterIndex)
            }
            docs.add(
                KnowledgeBrainDocument(
                    id = "char-${ch.id}",
                    source = KnowledgeBrainSourceKind.CHARACTER,
                    bookId = ch.bookId,
                    bookTitle = book.title,
                    chapterIndex = anchorChapter,
                    chapterTitle = "第 ${anchorChapter + 1} 章",
                    title = title,
                    body = body
                )
            )
        }

        for (entry in worldbuilding) {
            val book = bookMap[entry.bookId] ?: continue
            if (!isAllowed(entry.bookId, entry.firstChapterIndex)) continue
            val body = entry.summary.trim()
            if (entry.name.isBlank() && body.isEmpty()) continue
            docs.add(
                KnowledgeBrainDocument(
                    id = "world-${entry.id}",
                    source = KnowledgeBrainSourceKind.WORLDBUILDING,
                    bookId = entry.bookId,
                    bookTitle = book.title,
                    chapterIndex = maxOf(0, entry.firstChapterIndex),
                    chapterTitle = entry.categoryName,
                    title = "[${entry.categoryName}] ${entry.name}",
                    body = body
                )
            )
        }

        for (clue in clues) {
            val book = bookMap[clue.bookId] ?: continue
            if (!isAllowed(clue.bookId, clue.chapterIndex)) continue
            val parts = listOf(clue.title, clue.excerpt, clue.resolutionNote)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (parts.isEmpty()) continue
            docs.add(
                KnowledgeBrainDocument(
                    id = "clue-${clue.id}",
                    source = KnowledgeBrainSourceKind.CLUE,
                    bookId = clue.bookId,
                    bookTitle = book.title,
                    chapterIndex = maxOf(0, clue.chapterIndex),
                    chapterTitle = clue.chapterTitle.ifBlank { "第 ${clue.chapterIndex + 1} 章" },
                    title = "伏笔 · ${if (clue.isResolved) "已回收" else "待回收"}",
                    body = parts.joinToString(" ｜ ")
                )
            )
        }

        for (note in notes) {
            val book = bookMap[note.bookId] ?: continue
            if (!isAllowed(note.bookId, note.chapterIndex)) continue
            val excerpt = note.excerpt.trim()
            val content = note.content.trim()
            val body = listOfNotNull(
                excerpt.takeIf { it.isNotEmpty() }?.let { "「$it」" },
                content.takeIf { it.isNotEmpty() }
            ).joinToString(" → ")
            if (body.isEmpty()) continue
            docs.add(
                KnowledgeBrainDocument(
                    id = "note-${note.id}",
                    source = KnowledgeBrainSourceKind.NOTE,
                    bookId = note.bookId,
                    bookTitle = book.title,
                    chapterIndex = maxOf(0, note.chapterIndex),
                    chapterTitle = note.chapterTitle.ifBlank { "第 ${note.chapterIndex + 1} 章" },
                    title = "批注摘录",
                    body = body
                )
            )
        }

        for ((bookId, digests) in digestsByBookId) {
            val book = bookMap[bookId] ?: continue
            for (digest in digests) {
                if (!isAllowed(bookId, digest.endChapterIndex)) continue
                if (digest.summary.isBlank()) continue
                docs.add(
                    KnowledgeBrainDocument(
                        id = "digest-${digest.id}",
                        source = KnowledgeBrainSourceKind.DIGEST,
                        bookId = bookId,
                        bookTitle = book.title,
                        chapterIndex = digest.endChapterIndex,
                        chapterTitle = digest.rangeLabel,
                        title = "剧情摘要 ${digest.rangeLabel}",
                        body = digest.summary.trim()
                    )
                )
            }
        }

        if (includeCachedChapters) {
            for (book in books) {
                for (chapter in book.cachedChapters) {
                    if (!isAllowed(book.id, chapter.chapterIndex)) continue
                    if (chapter.content.isBlank()) continue
                    docs.add(
                        KnowledgeBrainDocument(
                            id = "chapter-${book.id}-${chapter.chapterIndex}",
                            source = KnowledgeBrainSourceKind.CHAPTER,
                            bookId = book.id,
                            bookTitle = book.title,
                            chapterIndex = chapter.chapterIndex,
                            chapterTitle = chapter.title,
                            title = chapter.title,
                            body = chapter.content.trim()
                        )
                    )
                }
            }
        }
        return docs
    }

    /**
     * Ranks [documents] against [query] using CJK-bigram + Latin-word BM25 scoring.
     */
    fun search(
        query: String,
        documents: List<KnowledgeBrainDocument>,
        limit: Int = 12,
        allowedSources: Set<KnowledgeBrainSourceKind>? = null
    ): List<KnowledgeBrainHit> {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty() || documents.isEmpty() || limit <= 0) return emptyList()

        val filteredDocs = if (allowedSources == null) {
            documents
        } else {
            documents.filter { it.source in allowedSources }
        }
        if (filteredDocs.isEmpty()) return emptyList()

        val queryTokens = tokenize(trimmedQuery).distinct()
        if (queryTokens.isEmpty()) return emptyList()

        val tokenizedDocs = filteredDocs.map { doc -> tokenize(doc.searchableText) }
        val docCount = filteredDocs.size
        val avgDocLen = tokenizedDocs.map { it.size }.average().coerceAtLeast(1.0)

        // Document frequency per query token
        val df = HashMap<String, Int>(queryTokens.size)
        for (qt in queryTokens) {
            var count = 0
            for (tokens in tokenizedDocs) {
                if (qt in tokens) count++
            }
            df[qt] = count
        }

        val hits = mutableListOf<KnowledgeBrainHit>()
        val lowerQuery = trimmedQuery.lowercase()

        for (i in filteredDocs.indices) {
            val doc = filteredDocs[i]
            val tokens = tokenizedDocs[i]
            if (tokens.isEmpty()) continue

            val tfMap = HashMap<String, Int>()
            for (t in tokens) {
                tfMap[t] = (tfMap[t] ?: 0) + 1
            }

            val docLen = tokens.size.toDouble()
            var bm25 = 0.0
            for (qt in queryTokens) {
                val tf = (tfMap[qt] ?: 0).toDouble()
                if (tf <= 0.0) continue
                val nqi = (df[qt] ?: 0).toDouble()
                val idf = ln((docCount - nqi + 0.5) / (nqi + 0.5) + 1.0)
                val denom = tf + BM25_K1 * (1.0 - BM25_B + BM25_B * (docLen / avgDocLen))
                bm25 += idf * (tf * (BM25_K1 + 1.0)) / denom
            }

            // Phrase / exact-match boost so exact character or item names rank at the top
            val exactTitleMatch = doc.title.lowercase().contains(lowerQuery)
            val exactBodyMatch = doc.body.lowercase().contains(lowerQuery)
            if (exactTitleMatch) bm25 += 3.0
            else if (exactBodyMatch) bm25 += 1.5

            // Small boost for structured knowledge over raw chapter text
            if (bm25 > 0.0 && doc.source != KnowledgeBrainSourceKind.CHAPTER) {
                bm25 *= 1.15
            }

            if (bm25 > 0.0) {
                val snippet = buildSnippet(doc.body.ifBlank { doc.title }, trimmedQuery, queryTokens)
                hits.add(KnowledgeBrainHit(document = doc, snippet = snippet, score = bm25))
            }
        }

        return hits.sortedByDescending { it.score }.take(limit)
    }

    /** Formats top RAG hits into a compact citation prompt block for AI Companion Q&A. */
    fun buildRagContextBlock(hits: List<KnowledgeBrainHit>, maxChars: Int = 4_000): String {
        if (hits.isEmpty()) return ""
        val sb = StringBuilder()
        for ((idx, hit) in hits.withIndex()) {
            val line = "[${idx + 1}] ${hit.document.citationLabel} — ${hit.document.title}\n${hit.snippet}\n"
            if (sb.length + line.length > maxChars) break
            sb.append(line).append('\n')
        }
        return sb.toString().trim()
    }

    /** Tokenizes mixed CJK + Latin text into Latin words plus CJK bigrams (and unigrams for short queries). */
    fun tokenize(text: String): List<String> {
        val tokens = mutableListOf<String>()
        val latinBuf = StringBuilder()
        val cjkRun = StringBuilder()

        fun flushLatin() {
            if (latinBuf.isNotEmpty()) {
                val word = latinBuf.toString().lowercase()
                if (word.length >= 2) tokens.add(word)
                latinBuf.setLength(0)
            }
        }

        fun flushCjk() {
            if (cjkRun.isEmpty()) return
            val s = cjkRun.toString()
            if (s.length == 1) {
                tokens.add(s)
            } else {
                for (i in 0 until s.length - 1) {
                    tokens.add(s.substring(i, i + 2))
                }
            }
            cjkRun.setLength(0)
        }

        for (ch in text) {
            when {
                ch.code in 0x4E00..0x9FFF || ch.code in 0x3400..0x4DBF -> {
                    flushLatin()
                    cjkRun.append(ch)
                }
                ch.isLetterOrDigit() -> {
                    flushCjk()
                    latinBuf.append(ch)
                }
                else -> {
                    flushLatin()
                    flushCjk()
                }
            }
        }
        flushLatin()
        flushCjk()
        return tokens
    }

    private fun buildSnippet(body: String, rawQuery: String, tokens: List<String>): String {
        if (body.length <= 120) return body.replace('\n', ' ').trim()
        val exactIdx = body.indexOf(rawQuery, ignoreCase = true)
        val anchorIdx = if (exactIdx >= 0) {
            exactIdx
        } else {
            tokens.firstNotNullOfOrNull { t -> body.indexOf(t, ignoreCase = true).takeIf { it >= 0 } } ?: 0
        }
        val (snippet, _) = LocalLibraryMatcher.extractSnippet(
            text = body,
            matchStart = anchorIdx,
            matchEndExclusive = (anchorIdx + rawQuery.length).coerceAtMost(body.length),
            radius = 52
        )
        return snippet
    }
}
