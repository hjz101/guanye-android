package com.novelreader.app.core.model

import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class V21ModelAndMigrationTest {

    @Test
    fun `BookSourceType LOCAL_MOBI maps to novel category and displayName`() {
        assertEquals(BookSourceType.LOCAL_MOBI, BookSourceType.fromRaw("localMOBI"))
        assertEquals("本地 MOBI/AZW3", BookSourceType.LOCAL_MOBI.displayName)
        assertEquals(BookMediaCategory.NOVEL, BookSourceType.LOCAL_MOBI.mediaCategory)

        val book = BookEntity(
            title = "测试电子书",
            sourceTypeRaw = BookSourceType.LOCAL_MOBI.rawValue,
            contentFileHash = "e3b0c44298fc1c149afbf4c8996fb924"
        )
        assertEquals(BookSourceType.LOCAL_MOBI, book.sourceType)
        assertEquals("e3b0c44298fc1c149afbf4c8996fb924", book.contentFileHash)

        val chapter = ChapterEntity(bookId = book.id, index = 0, title = "第一章")
        assertTrue(chapter.isCached(BookSourceType.LOCAL_MOBI))
    }

    @Test
    fun `TtsPronunciationRuleEntity defaults and MIGRATION_3_4 executes expected DDL`() {
        val rule = TtsPronunciationRuleEntity(
            source = "单于",
            spoken = "蝉于",
            bookId = null,
            note = "匈奴君主称谓"
        )
        assertTrue(rule.isEnabled)
        assertEquals("单于", rule.source)
        assertEquals("蝉于", rule.spoken)

        val executedSql = mutableListOf<String>()
        val stubDb = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0].toString())
            }
            null
        } as SupportSQLiteDatabase

        assertEquals(3, GuanyeDatabase.MIGRATION_3_4.startVersion)
        assertEquals(4, GuanyeDatabase.MIGRATION_3_4.endVersion)
        assertEquals(4, GuanyeDatabase.MIGRATION_4_5.startVersion)
        assertEquals(5, GuanyeDatabase.MIGRATION_4_5.endVersion)
        assertEquals(4, GuanyeDatabase.ALL_MIGRATIONS.size)

        GuanyeDatabase.MIGRATION_3_4.migrate(stubDb)
        GuanyeDatabase.MIGRATION_4_5.migrate(stubDb)

        assertTrue(executedSql.any { it.contains("ALTER TABLE `books` ADD COLUMN `contentFileHash` TEXT") })
        assertTrue(executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `tts_pronunciation_rules`") })
        assertTrue(executedSql.any { it.contains("index_books_contentFileHash") })
        assertTrue(executedSql.any { it.contains("index_bookmarks_bookId_chapterIndex") })
        assertTrue(executedSql.any { it.contains("index_tts_pronunciation_rules_bookId") })
        assertTrue(executedSql.any { it.contains("ALTER TABLE `books` ADD COLUMN `isPrivate` INTEGER NOT NULL DEFAULT 0") })

        val privateBook = BookEntity(title = "私密书", isPrivate = true)
        assertTrue(privateBook.isPrivate)
    }
}
