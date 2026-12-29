package com.novelreader.app

import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.ThemePack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AuditRouterAndExporterTest {

    @Test
    fun `deep link router waits on cold start and isolates private books`() {
        val publicBook = BookEntity(id = "pub-1", title = "凡人修仙传", lastReadAt = 100L, isPrivate = false)
        val privateBook = BookEntity(id = "priv-1", title = "私密日记", lastReadAt = 999L, isPrivate = true)

        assertEquals(
            DeepLinkResolution.WaitForBooks,
            GuanyeDeepLinkRouter.resolve(GuanyeDeepLink.Resume, emptyList(), booksLoaded = false)
        )

        val resume = GuanyeDeepLinkRouter.resolve(
            GuanyeDeepLink.Resume,
            listOf(publicBook, privateBook),
            booksLoaded = true
        ) as DeepLinkResolution.OpenBook
        assertEquals("pub-1", resume.book.id)
        assertFalse(resume.requiresBiometric)

        val audio = GuanyeDeepLinkRouter.resolve(
            GuanyeDeepLink.Audio(sleepMinutes = 30),
            listOf(publicBook, privateBook),
            booksLoaded = true
        ) as DeepLinkResolution.OpenAudiobook
        assertEquals("pub-1", audio.book.id)
        assertEquals(30, audio.sleepMinutes)

        val openPrivate = GuanyeDeepLinkRouter.resolve(
            GuanyeDeepLink.OpenBook(bookId = "priv-1"),
            listOf(publicBook, privateBook),
            booksLoaded = true
        ) as DeepLinkResolution.OpenBook
        assertEquals("priv-1", openPrivate.book.id)
        assertTrue(openPrivate.requiresBiometric)
    }

    @Test
    fun `incoming content URI classification uses displayName over opaque URI path`() {
        val opaqueUri = "content://com.android.providers.downloads.documents/document/msf%3A10000042"
        assertEquals(
            IncomingFileKind.THEME,
            GuanyeDeepLinkRouter.classifyIncomingFile("night-paper.qtheme", opaqueUri)
        )
        assertEquals(
            IncomingFileKind.FONT,
            GuanyeDeepLinkRouter.classifyIncomingFile("SongtiSC.otf", opaqueUri)
        )
        assertEquals(
            IncomingFileKind.BOOK,
            GuanyeDeepLinkRouter.classifyIncomingFile("三体.epub", opaqueUri)
        )
    }

    @Test
    fun `card image exporter renders valid PNG payloads using AppSkinPalette`() {
        val palette = AppSkinPalette.forPack(ThemePack.builtInPacks.first(), isDark = false)
        val quotePng = GuanyeCardImageExporter.renderQuoteCardPng(
            bookTitle = "红楼梦",
            author = "曹雪芹",
            quoteText = "满纸荒唐言，一把辛酸泪。",
            paperLabel = "宣纸",
            palette = palette
        )
        assertTrue(quotePng.size > 64)
        assertEquals(0x89.toByte(), quotePng[0])
        assertEquals(0x50.toByte(), quotePng[1])
        assertEquals(0x4E.toByte(), quotePng[2])
        assertEquals(0x47.toByte(), quotePng[3])

        val completionPng = GuanyeCardImageExporter.renderCompletionCardPng(
            bookTitle = "红楼梦",
            author = "曹雪芹",
            summaryText = "读毕留念",
            stars = 5,
            palette = palette
        )
        assertEquals(0x89.toByte(), completionPng[0])

        val posterPng = GuanyeCardImageExporter.renderBooklistPosterPng(
            title = "年度书单",
            books = listOf(BookEntity(title = "红楼梦", author = "曹雪芹")),
            palette = palette
        )
        assertEquals(0x89.toByte(), posterPng[0])
    }
}
