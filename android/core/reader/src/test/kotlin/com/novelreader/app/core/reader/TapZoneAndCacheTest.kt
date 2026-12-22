package com.novelreader.app.core.reader

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TapZoneAndCacheTest {

    @Test
    fun `TapZoneConfiguration guarantees menu cell, mirrors RTL, and decodes lenient JSON`() {
        val noMenu = TapZoneConfiguration(List(9) { TapZoneAction.NEXT_PAGE })
        assertFalse(noMenu.hasMenu)
        val repaired = noMenu.withMenuGuaranteed
        assertTrue(repaired.hasMenu)
        assertEquals(TapZoneAction.TOGGLE_HUD, repaired[2, 1])

        val classic = TapZonePreset.CLASSIC.configuration
        assertEquals(TapZoneAction.PREVIOUS_PAGE, classic[0, 0])
        assertEquals(TapZoneAction.NEXT_PAGE, classic[0, 2])

        val mirrored = classic.mirroredHorizontally
        assertEquals(TapZoneAction.NEXT_PAGE, mirrored[0, 0])
        assertEquals(TapZoneAction.PREVIOUS_PAGE, mirrored[0, 2])

        // Lenient decoding with unknown future action
        val decoded = Json.decodeFromString<TapZoneConfiguration>("""["next","futureAction","menu"]""")
        assertEquals(TapZoneAction.NEXT_PAGE, decoded[0, 0])
        assertEquals(TapZoneAction.NONE, decoded[0, 1])
        assertEquals(TapZoneAction.TOGGLE_HUD, decoded[0, 2])
        assertEquals(9, decoded.normalizedActions.size)
    }

    @Test
    fun `PageTurnMode maps all canonical and iOS raw values`() {
        assertEquals(PageTurnMode.SIMULATION, PageTurnMode.fromRaw("curl"))
        assertEquals(PageTurnMode.SCROLL, PageTurnMode.fromRaw("vertical"))
        assertEquals(PageTurnMode.INK_SPREAD, PageTurnMode.fromRaw("inkSpread"))
        assertEquals(PageTurnMode.SLIDE, PageTurnMode.fromRaw("slide"))
        assertEquals(PageTurnMode.NONE, PageTurnMode.fromRaw("none"))
    }

    @Test
    fun `ReaderPageRenderCache enforces LRU budget and generates stable iOS-format keys`() {
        val sig = ReaderPageRenderCache.paragraphHighlightsSignature(mapOf(3 to "#B83D2B", 1 to "#2F7A5F"))
        assertEquals("1=#2F7A5F,3=#B83D2B", sig)

        val key = ReaderPageRenderCache.cacheKey(
            renderToken = "tok-1",
            pageIndex = 2,
            boundaryRole = ReaderPageBoundaryRole.CURRENT,
            width = 390f,
            height = 844f,
            scale = 3f,
            paragraphHighlightsSignature = sig
        )
        assertNotNull(key)
        assertNull(
            ReaderPageRenderCache.cacheKey(
                renderToken = "tok-1",
                pageIndex = 2,
                width = 390f,
                height = 844f,
                scale = 3f,
                highlightedParagraphIndex = 4
            )
        )

        val cache = ReaderPageRenderCache<String>(maxEntries = 2, maxTotalBytes = 100)
        cache.put("tok-1|0", RenderedPageRecord("p0", byteCost = 40, visibleLength = 100, safeTop = 0f))
        cache.put("tok-1|1", RenderedPageRecord("p1", byteCost = 40, visibleLength = 100, safeTop = 0f))
        // Touch p0 so p1 becomes LRU
        assertEquals("p0", cache.get("tok-1|0")?.payload)
        cache.put("tok-1|2", RenderedPageRecord("p2", byteCost = 40, visibleLength = 100, safeTop = 0f))

        assertEquals(2, cache.entryCount)
        assertNotNull(cache.get("tok-1|0"))
        assertNull(cache.get("tok-1|1"))
        assertNotNull(cache.get("tok-1|2"))

        cache.invalidateToken("tok-1")
        assertEquals(0, cache.entryCount)
        assertEquals(0, cache.totalByteCost)
    }
}
