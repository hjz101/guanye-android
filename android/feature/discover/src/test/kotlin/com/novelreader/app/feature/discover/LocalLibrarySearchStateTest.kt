package com.novelreader.app.feature.discover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalLibrarySearchStateTest {

    @Test
    fun localSearchTracksQueryMatchKindFilterAndClear() {
        val holder = LocalLibrarySearchStateHolder()
        assertNull(holder.startSearch("   "))
        assertEquals("克莱恩", holder.startSearch(" 克莱恩 "))
        assertTrue(holder.uiState.value.isSearching)

        holder.setResults(
            listOf(
                LocalLibraryHitUi(
                    id = "h1",
                    bookId = "b1",
                    bookTitle = "诡秘之主",
                    matchKindLabel = "正文",
                    chapterIndex = 2,
                    chapterTitle = "第三章 占卜",
                    charOffset = 48,
                    snippet = "克莱恩轻轻敲击桌面"
                ),
                LocalLibraryHitUi(
                    id = "h2",
                    bookId = "b1",
                    bookTitle = "诡秘之主",
                    matchKindLabel = "笔记",
                    chapterIndex = 2,
                    chapterTitle = "第三章 占卜",
                    charOffset = 10,
                    snippet = "关于克莱恩的伏笔分析"
                )
            )
        )
        assertFalse(holder.uiState.value.isSearching)
        assertEquals(listOf("正文", "笔记"), holder.uiState.value.availableMatchKinds)
        assertEquals(2, holder.uiState.value.filteredHits.size)

        holder.selectMatchKind("笔记")
        assertEquals(listOf("h2"), holder.uiState.value.filteredHits.map { it.id })

        holder.clear()
        assertTrue(holder.uiState.value.hits.isEmpty())
    }
}
