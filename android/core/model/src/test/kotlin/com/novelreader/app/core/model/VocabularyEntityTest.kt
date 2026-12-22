package com.novelreader.app.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VocabularyEntityTest {

    @Test
    fun `VocabularyEntity tracks mastery level and mastered flag`() {
        val fresh = VocabularyEntity(
            word = "serendipity",
            phonetic = "/ˌserənˈdɪpəti/",
            definition = "意外发现珍奇事物的本领",
            contextSentence = "It was pure serendipity.",
            bookId = "b1",
            chapterIndex = 3,
            masteryLevel = 0
        )
        assertFalse(fresh.isMastered)
        assertEquals(0, fresh.masteryLevel)

        val learning = fresh.copy(masteryLevel = 1)
        assertFalse(learning.isMastered)

        val mastered = fresh.copy(masteryLevel = 2)
        assertTrue(mastered.isMastered)
    }
}
