package com.novelreader.app.core.model

data class FattenGoalAlert(
    val bookId: String,
    val bookTitle: String,
    val currentUnread: Int,
    val targetChapters: Int,
    val isReady: Boolean
) {
    val progressFraction: Float
        get() = if (targetChapters <= 0) 1f else (currentUnread.toFloat() / targetChapters.toFloat()).coerceIn(0f, 1f)

    val badgeText: String
        get() = if (isReady) "已肥可宰 ($currentUnread/$targetChapters)" else "养肥中 $currentUnread/$targetChapters"
}

/**
 * Evaluates all `BookReadingStatus.FATTENING` books against their target unread chapter buffer,
 * matching iOS `FattenGoalAlertManager` & `Book.isFattenGoalReached`.
 */
object FattenGoalEvaluator {

    fun evaluate(
        books: List<BookEntity>,
        customTargets: Map<String, Int> = emptyMap()
    ): List<FattenGoalAlert> = books
        .filter { it.isInBookshelf && it.readingStatus == BookReadingStatus.FATTENING }
        .map { book ->
            val target = (customTargets[book.id] ?: book.resolvedFattenTarget).coerceIn(5, 500)
            val unread = maxOf(
                book.unreadChapterCount,
                if (book.totalChapters > 0) (book.totalChapters - book.currentChapterIndex - 1).coerceAtLeast(0) else 0
            )
            FattenGoalAlert(
                bookId = book.id,
                bookTitle = book.title,
                currentUnread = unread,
                targetChapters = target,
                isReady = unread >= target
            )
        }
        .sortedWith(compareByDescending<FattenGoalAlert> { it.isReady }.thenByDescending { it.progressFraction })
}
