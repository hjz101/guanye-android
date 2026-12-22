package com.novelreader.app.feature.discover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverStateTest {

    @Test
    fun submitsDeduplicatedRecentQueriesAndFiltersSources() {
        val holder = DiscoverStateHolder(
            initialSources = listOf(
                DiscoverSourceSummary("s1", "起风书源", group = "小说", enabled = true),
                DiscoverSourceSummary("s2", "漫客源", group = "漫画", enabled = true),
                DiscoverSourceSummary("s3", "停用源", group = "小说", enabled = false)
            )
        )

        assertEquals(2, holder.uiState.value.enabledSources.size)
        holder.selectGroupFilter("漫画")
        assertEquals(listOf("s2"), holder.uiState.value.enabledSources.map { it.id })

        assertNull(holder.submitSearch("   "))
        assertEquals("诡秘之主", holder.submitSearch(" 诡秘之主 "))
        assertEquals("凡人修仙传", holder.submitSearch("凡人修仙传"))
        assertEquals("诡秘之主", holder.submitSearch("诡秘之主"))
        assertEquals(listOf("诡秘之主", "凡人修仙传"), holder.uiState.value.recentQueries)

        holder.clearHistory()
        assertTrue(holder.uiState.value.recentQueries.isEmpty())
    }
}
