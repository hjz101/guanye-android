package com.novelreader.app.core.model

enum class BookshelfHealthIssueKind(val displayName: String) {
    MISSING_LOCAL_FILE("本地文件缺失"),
    DUPLICATE_BOOK("重复书籍"),
    EMPTY_CHAPTERS("空目录/无章节"),
    UNHEALTHY_SOURCE("书源已禁用或缺失")
}

data class BookshelfHealthIssue(
    val id: String,
    val kind: BookshelfHealthIssueKind,
    val bookId: String,
    val bookTitle: String,
    val detail: String,
    val suggestedAction: String
)

data class BookshelfHealthReport(
    val totalBooksChecked: Int,
    val issues: List<BookshelfHealthIssue>
) {
    val hasIssues: Boolean get() = issues.isNotEmpty()
    val healthyCount: Int get() = (totalBooksChecked - issues.map { it.bookId }.distinct().size).coerceAtLeast(0)
    val issuesByKind: Map<BookshelfHealthIssueKind, List<BookshelfHealthIssue>>
        get() = issues.groupBy { it.kind }
}

/**
 * Audits bookshelf integrity: missing local files, duplicate book titles/URLs, empty chapters,
 * and online books referencing missing or disabled book sources.
 */
object BookshelfHealthChecker {

    private val localSourceTypes = setOf(
        BookSourceType.LOCAL_TXT,
        BookSourceType.LOCAL_EPUB,
        BookSourceType.LOCAL_AUDIO,
        BookSourceType.LOCAL_PDF,
        BookSourceType.LOCAL_CBZ
    )

    fun audit(
        books: List<BookEntity>,
        chapterCountsByBookId: Map<String, Int>,
        sourcesByUrl: Map<String, BookSourceEntity>,
        localFileExists: (BookEntity) -> Boolean = { true }
    ): BookshelfHealthReport {
        val shelfBooks = books.filter { it.isInBookshelf }
        val issues = ArrayList<BookshelfHealthIssue>()

        // 1. Duplicate title+author or duplicate remote bookURL
        val seenByTitleAuthor = HashMap<String, BookEntity>()
        val seenByUrl = HashMap<String, BookEntity>()
        for (book in shelfBooks) {
            val titleKey = "${book.title.trim().lowercase()}|${book.author.trim().lowercase()}"
            val dupTitle = seenByTitleAuthor.putIfAbsent(titleKey, book)
            if (dupTitle != null) {
                issues.add(
                    BookshelfHealthIssue(
                        id = "dup-title-${book.id}",
                        kind = BookshelfHealthIssueKind.DUPLICATE_BOOK,
                        bookId = book.id,
                        bookTitle = book.title,
                        detail = "与书架中《${dupTitle.title}》书名和作者重复",
                        suggestedAction = "可合并进度后删除重复条目"
                    )
                )
            } else if (book.bookURL.startsWith("http", ignoreCase = true)) {
                val urlKey = book.bookURL.trim().lowercase()
                val dupUrl = seenByUrl.putIfAbsent(urlKey, book)
                if (dupUrl != null) {
                    issues.add(
                        BookshelfHealthIssue(
                            id = "dup-url-${book.id}",
                            kind = BookshelfHealthIssueKind.DUPLICATE_BOOK,
                            bookId = book.id,
                            bookTitle = book.title,
                            detail = "书籍链接与《${dupUrl.title}》完全相同",
                            suggestedAction = "删除重复书架条目"
                        )
                    )
                }
            }

            // 2. Missing local files
            if (book.sourceType in localSourceTypes && !localFileExists(book)) {
                issues.add(
                    BookshelfHealthIssue(
                        id = "missing-file-${book.id}",
                        kind = BookshelfHealthIssueKind.MISSING_LOCAL_FILE,
                        bookId = book.id,
                        bookTitle = book.title,
                        detail = "本地存储文件已丢失或被系统清理",
                        suggestedAction = "重新导入原文件或移除此条目"
                    )
                )
            }

            // 3. Empty chapter table
            val actualChapterCount = chapterCountsByBookId[book.id] ?: book.totalChapters
            if (actualChapterCount <= 0) {
                issues.add(
                    BookshelfHealthIssue(
                        id = "empty-chapters-${book.id}",
                        kind = BookshelfHealthIssueKind.EMPTY_CHAPTERS,
                        bookId = book.id,
                        bookTitle = book.title,
                        detail = "目录章节数为 0，无法正常打开阅读",
                        suggestedAction = if (book.sourceType.isLegadoBacked) "尝试刷新目录或换源" else "重新分章或重新导入"
                    )
                )
            }

            // 4. Disabled or deleted Legado source
            if (book.sourceType.isLegadoBacked && book.sourceIdentifier.isNotBlank()) {
                val source = sourcesByUrl[book.sourceIdentifier]
                if (source == null) {
                    issues.add(
                        BookshelfHealthIssue(
                            id = "missing-source-${book.id}",
                            kind = BookshelfHealthIssueKind.UNHEALTHY_SOURCE,
                            bookId = book.id,
                            bookTitle = book.title,
                            detail = "关联书源（${book.sourceIdentifier}）已从书源库删除",
                            suggestedAction = "在阅读器中为本书切换可用书源"
                        )
                    )
                } else if (!source.enabled) {
                    issues.add(
                        BookshelfHealthIssue(
                            id = "disabled-source-${book.id}",
                            kind = BookshelfHealthIssueKind.UNHEALTHY_SOURCE,
                            bookId = book.id,
                            bookTitle = book.title,
                            detail = "关联书源「${source.name}」当前处于禁用状态",
                            suggestedAction = "重新启用该书源或切换备用书源"
                        )
                    )
                }
            }
        }

        return BookshelfHealthReport(
            totalBooksChecked = shelfBooks.size,
            issues = issues
        )
    }
}
