package com.novelreader.app.feature.discover

import com.novelreader.app.core.model.BookSourceType
import com.novelreader.app.core.model.ChapterMeta
import com.novelreader.app.core.providers.SearchBookResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverPhase2StateTest {

    private fun hit(
        id: String,
        title: String,
        author: String,
        sourceId: String,
        sourceName: String,
        coverUrl: String? = null
    ) = SearchBookResult(
        id = id,
        title = title,
        author = author,
        coverUrl = coverUrl,
        bookUrl = "https://$sourceId.test/book/$id",
        sourceName = sourceName,
        sourceIdentifier = sourceId,
        sourceType = BookSourceType.LEGADO_SOURCE
    )

    @Test
    fun aggregatedSearchGroupsByNormalizedTitleAndAuthorWithLiveProgress() {
        val sources = listOf(
            DiscoverSourceSummary("s1", "源一"),
            DiscoverSourceSummary("s2", "源二")
        )
        val holder = AggregatedSearchStateHolder()
        assertEquals("诡秘之主", holder.beginSearch(" 诡秘之主 ", sources))
        assertTrue(holder.uiState.value.isSearching)
        assertEquals(2, holder.uiState.value.totalSources)

        holder.reportSourceResult(
            sourceId = "s1",
            hits = listOf(
                hit("1", "《诡秘之主》", "作者：爱潜水的乌贼", "s1", "源一"),
                hit("2", "凡人修仙传", "忘语", "s1", "源一")
            )
        )
        assertEquals(1, holder.uiState.value.completedSources)
        assertTrue(holder.uiState.value.isSearching)

        holder.reportSourceResult(
            sourceId = "s2",
            hits = listOf(
                hit("3", "诡秘之主", "爱潜水的乌贼", "s2", "源二", coverUrl = "https://img/cover.jpg")
            )
        )
        val state = holder.uiState.value
        assertFalse(state.isSearching)
        assertEquals(2, state.completedSources)
        assertEquals(2, state.groups.size)

        val topGroup = state.groups.first()
        assertEquals(2, topGroup.sourceCount)
        // Result with coverUrl promoted as primaryResult
        assertEquals("s2", topGroup.primaryResult.sourceIdentifier)
        assertEquals(1, topGroup.alternateResults.size)
    }

    @Test
    fun bookDetailSwitchesSourcesTogglesTocOrderAndMarksInShelf() {
        val primary = hit("1", "剑来", "烽火戏诸侯", "s1", "书源A")
        val alt = hit("2", "剑来", "烽火戏诸侯", "s2", "书源B")
        val holder = BookDetailStateHolder(
            initialResult = primary,
            alternateSources = listOf(alt)
        )

        holder.setChapters(
            listOf(
                ChapterMeta(index = 0, title = "第一章 惊蛰"),
                ChapterMeta(index = 1, title = "第二章 开门")
            )
        )
        assertEquals(listOf(0, 1), holder.uiState.value.displayedChapters.map { it.index })

        holder.toggleTocOrder()
        assertEquals(listOf(1, 0), holder.uiState.value.displayedChapters.map { it.index })

        holder.openSourcePicker()
        assertTrue(holder.uiState.value.isSourcePickerVisible)

        holder.switchSource(alt)
        assertEquals("s2", holder.uiState.value.selectedResult.sourceIdentifier)
        assertEquals(listOf("s1"), holder.uiState.value.alternateSources.map { it.sourceIdentifier })
        assertTrue(holder.uiState.value.isLoadingToc)
        assertFalse(holder.uiState.value.isSourcePickerVisible)

        holder.markInBookshelf(true)
        assertTrue(holder.uiState.value.isInBookshelf)
    }
}
