package com.novelreader.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeepLinkRouterTest {

    @Test
    fun parsesKnownGuanyeRoutes() {
        assertEquals(GuanyeDeepLink.Resume, GuanyeDeepLink.parse("guanye://resume"))
        assertEquals(GuanyeDeepLink.Appearance, GuanyeDeepLink.parse("guanye://appearance"))
        assertEquals(GuanyeDeepLink.Notes, GuanyeDeepLink.parse("guanye://notes"))
        assertEquals(GuanyeDeepLink.Audio(sleepMinutes = 25), GuanyeDeepLink.parse("guanye://audio?sleepMinutes=25"))
        assertEquals(GuanyeDeepLink.OpenBook(bookId = "book-42"), GuanyeDeepLink.parse("guanye://open?bookId=book-42"))
        assertEquals(GuanyeDeepLink.Search(query = "剑来"), GuanyeDeepLink.parse("guanye://search?q=剑来"))
    }

    @Test
    fun ignoresNonGuanyeSchemesAndBlankInput() {
        assertNull(GuanyeDeepLink.parse(null as String?))
        assertNull(GuanyeDeepLink.parse(""))
        assertNull(GuanyeDeepLink.parse("https://example.com/resume"))
    }
}
