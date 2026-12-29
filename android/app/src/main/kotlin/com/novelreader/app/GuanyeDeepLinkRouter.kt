package com.novelreader.app

import com.novelreader.app.core.model.BookEntity

enum class IncomingFileKind {
    THEME,
    FONT,
    BOOK
}

sealed interface DeepLinkResolution {
    /** Books Flow has not emitted its initial Room snapshot yet; keep the deep link pending. */
    data object WaitForBooks : DeepLinkResolution
    data class OpenBook(val book: BookEntity, val requiresBiometric: Boolean) : DeepLinkResolution
    data class OpenAudiobook(val book: BookEntity, val sleepMinutes: Int?) : DeepLinkResolution
    data class OpenSearch(val query: String) : DeepLinkResolution
    data class ImportLegadoSource(val srcUrl: String?) : DeepLinkResolution
    data class SelectTabOnly(val target: String) : DeepLinkResolution
    data object NoOp : DeepLinkResolution
}

/**
 * Pure, unit-testable router for `guanye://` / `legado://` deep links and OS incoming file intents.
 * Enforces:
 * - Cold-start safety: book-targeting links wait until the initial Room snapshot arrives.
 * - Private bookshelf boundary: `resume` / `audio` never select `isPrivate == true` books;
 *   explicit `open?bookId=<privateId>` requires biometric authentication before opening.
 * - `content://` display-name classification so `.qtheme` / `.ttf` files from Android Files/WeChat
 *   are not misclassified as books.
 */
object GuanyeDeepLinkRouter {

    private val themeExtensions = setOf("qtheme", "red", "qitheme", "qipreset", "styles")
    private val fontExtensions = setOf("ttf", "otf", "ttc")

    fun classifyIncomingFile(displayName: String?, fallbackUriString: String): IncomingFileKind {
        val candidate = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: fallbackUriString.trim()
        val clean = candidate.substringBefore('?').substringBefore('#')
        val ext = clean.substringAfterLast('.', "").lowercase()
        return when (ext) {
            in themeExtensions -> IncomingFileKind.THEME
            in fontExtensions -> IncomingFileKind.FONT
            else -> IncomingFileKind.BOOK
        }
    }

    fun resolve(
        link: GuanyeDeepLink,
        books: List<BookEntity>,
        booksLoaded: Boolean
    ): DeepLinkResolution {
        val publicBooks = books.filterNot { it.isPrivate }
        return when (link) {
            GuanyeDeepLink.Resume -> {
                if (!booksLoaded) return DeepLinkResolution.WaitForBooks
                val target = publicBooks.maxByOrNull { it.lastReadAt }
                if (target != null) DeepLinkResolution.OpenBook(target, requiresBiometric = false)
                else DeepLinkResolution.NoOp
            }

            is GuanyeDeepLink.OpenBook -> {
                if (!booksLoaded) return DeepLinkResolution.WaitForBooks
                val matched = link.bookId?.let { id -> books.firstOrNull { it.id == id } }
                    ?: publicBooks.maxByOrNull { it.lastReadAt }
                if (matched != null) {
                    DeepLinkResolution.OpenBook(matched, requiresBiometric = matched.isPrivate)
                } else {
                    DeepLinkResolution.NoOp
                }
            }

            is GuanyeDeepLink.Audio -> {
                if (!booksLoaded) return DeepLinkResolution.WaitForBooks
                val target = publicBooks.maxByOrNull { it.lastReadAt }
                if (target != null) {
                    DeepLinkResolution.OpenAudiobook(target, sleepMinutes = link.sleepMinutes)
                } else {
                    DeepLinkResolution.NoOp
                }
            }

            GuanyeDeepLink.Appearance -> DeepLinkResolution.SelectTabOnly("SETTINGS")
            GuanyeDeepLink.Notes -> DeepLinkResolution.SelectTabOnly("JOURNAL")
            GuanyeDeepLink.AiCompanion -> DeepLinkResolution.SelectTabOnly("AI_COMPANION")
            is GuanyeDeepLink.LegadoImportBookSource -> DeepLinkResolution.ImportLegadoSource(link.srcUrl)
            is GuanyeDeepLink.Search -> DeepLinkResolution.OpenSearch(link.query.orEmpty())
            is GuanyeDeepLink.Unknown -> DeepLinkResolution.SelectTabOnly("BOOKSHELF")
        }
    }
}
