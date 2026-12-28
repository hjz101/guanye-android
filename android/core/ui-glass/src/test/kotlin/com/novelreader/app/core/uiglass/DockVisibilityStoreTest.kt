package com.novelreader.app.core.uiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DockVisibilityStoreTest {

    @Test
    fun primaryTabsAreFixedFivePlusOne() {
        assertEquals(
            listOf(
                RootTab.BOOKSHELF,
                RootTab.DISCOVER,
                RootTab.AI_COMPANION,
                RootTab.JOURNAL,
                RootTab.SETTINGS
            ),
            RootTab.primaryTabs
        )
        assertEquals("书架", RootTab.BOOKSHELF.title)
        assertEquals("发现", RootTab.DISCOVER.title)
        assertEquals("伴读", RootTab.AI_COMPANION.title)
        assertEquals("手账", RootTab.JOURNAL.title)
        assertEquals("设置", RootTab.SETTINGS.title)
        assertEquals("搜索", RootTab.SEARCH.title)
        assertEquals(0, RootTab.BOOKSHELF.primaryOrderIndex)
        assertEquals(2, RootTab.AI_COMPANION.primaryOrderIndex)
        assertEquals(4, RootTab.SETTINGS.primaryOrderIndex)
        assertEquals(null, RootTab.SEARCH.primaryOrderIndex)
    }

    @Test
    fun tokenStackHidesAndShowsPerTabIndependently() {
        val store = DockVisibilityStore()
        assertFalse(store.isHidden)
        assertFalse(store.isHidden(RootTab.BOOKSHELF))

        store.hide("detail-1", inTab = RootTab.BOOKSHELF)
        assertTrue(store.isHidden)
        assertTrue(store.isHidden(RootTab.BOOKSHELF))
        assertFalse(store.isHidden(RootTab.DISCOVER))

        // Nested secondary screen pushed on the same tab
        store.hide("detail-2", inTab = RootTab.BOOKSHELF)
        store.show("detail-1", inTab = RootTab.BOOKSHELF)
        assertTrue(store.isHidden)
        assertTrue(store.isHidden(RootTab.BOOKSHELF))

        // Releasing final token restores dock
        store.show("detail-2", inTab = RootTab.BOOKSHELF)
        assertFalse(store.isHidden)
        assertFalse(store.isHidden(RootTab.BOOKSHELF))
    }

    @Test
    fun scrollThresholdsMatchIosMainTabViewExactly() {
        val store = DockVisibilityStore()

        // Small downward scroll inside top 12dp zone stays expanded
        store.handleScrollOffset(10f)
        assertFalse(store.isDockCollapsed)

        // Downward scroll with delta == 24 (not > 24) or offsetY == 36 (not > 36) stays expanded
        store.handleScrollOffset(34f) // delta = 24
        assertFalse(store.isDockCollapsed)
        store.handleScrollOffset(36f) // offsetY == 36, not > 36
        assertFalse(store.isDockCollapsed)

        // Downward scroll exceeding both delta > 24 AND offsetY > 36 collapses
        store.handleScrollOffset(37f) // delta = 27 (> 24) and offsetY = 37 (> 36)
        assertTrue(store.isDockCollapsed)

        // Small upward scroll (-18dp is not < -18dp) keeps dock collapsed
        store.handleScrollOffset(19f) // delta = -18
        assertTrue(store.isDockCollapsed)

        // Upward scroll exceeding delta < -18dp expands
        store.handleScrollOffset(18f) // delta = -19 (< -18)
        assertFalse(store.isDockCollapsed)

        // Collapse again, then return into top 12dp zone -> auto expands regardless of delta
        store.handleScrollOffset(60f)
        assertTrue(store.isDockCollapsed)
        store.handleScrollOffset(12f)
        assertFalse(store.isDockCollapsed)
    }

    @Test
    fun scrollUpdatesAreIgnoredWhileHiddenByToken() {
        val store = DockVisibilityStore()
        store.hide("pushed-screen", inTab = RootTab.BOOKSHELF)

        store.handleScrollOffset(120f)
        assertFalse(store.isDockCollapsed)

        store.show("pushed-screen", inTab = RootTab.BOOKSHELF)
        store.handleScrollOffset(120f)
        assertTrue(store.isDockCollapsed)
    }

    @Test
    fun resetScrollRestoresAnchorAndExpandsDock() {
        val store = DockVisibilityStore()
        store.handleScrollOffset(100f)
        assertTrue(store.isDockCollapsed)

        store.resetScroll()
        assertFalse(store.isDockCollapsed)

        // After reset, anchor is back to 0 so offset 30 (<= 36) should not collapse
        store.handleScrollOffset(30f)
        assertFalse(store.isDockCollapsed)
        // Offset 40 (> 36 and delta 40 > 24) collapses cleanly
        store.handleScrollOffset(40f)
        assertTrue(store.isDockCollapsed)
    }

    @Test
    fun springStiffnessMatchesIosResponse034AndDamping084() {
        assertEquals(0.34f, DockVisibilityStore.SPRING_RESPONSE_SEC, 1e-5f)
        assertEquals(0.84f, DockVisibilityStore.SPRING_DAMPING_RATIO, 1e-5f)
        val expectedStiffness = ((2.0 * Math.PI) / 0.34).let { (it * it).toFloat() }
        assertEquals(expectedStiffness, DockVisibilityStore.SPRING_STIFFNESS, 1e-3f)
    }

    @Test
    fun adaptiveLayoutMetricsMatchesIosBreakpoints() {
        assertFalse(AdaptiveLayoutMetrics.isWideSplitEligible(819f))
        assertTrue(AdaptiveLayoutMetrics.isWideSplitEligible(820f))
        assertEquals(
            TabletNavigationStyle.BOTTOM_CAPSULE,
            AdaptiveLayoutMetrics.effectiveNavigationStyle(600f, TabletNavigationStyle.LEFT_SIDEBAR)
        )
        assertEquals(
            TabletNavigationStyle.LEFT_SIDEBAR,
            AdaptiveLayoutMetrics.effectiveNavigationStyle(900f, TabletNavigationStyle.LEFT_SIDEBAR)
        )
        assertEquals(3, AdaptiveLayoutMetrics.classicShelfColumns(390f))
        assertEquals(5, AdaptiveLayoutMetrics.classicShelfColumns(600f))
        assertEquals(7, AdaptiveLayoutMetrics.classicShelfColumns(900f))
    }
}
