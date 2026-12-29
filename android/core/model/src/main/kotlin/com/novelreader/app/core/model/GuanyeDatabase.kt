package com.novelreader.app.core.model

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books WHERE isPreviewOnly IS NULL OR isPreviewOnly = 0 ORDER BY isPinned DESC, lastReadAt DESC")
    fun observeBookshelf(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books")
    suspend fun getAll(): List<BookEntity>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    suspend fun getById(bookId: String): BookEntity?

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    fun observeById(bookId: String): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE contentFileHash = :hash LIMIT 1")
    suspend fun findByContentFileHash(hash: String): BookEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(book: BookEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(books: List<BookEntity>)

    @Update
    suspend fun update(book: BookEntity)

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteById(bookId: String)

    @Query("UPDATE books SET currentChapterIndex = :chapterIndex, currentCharOffset = :charOffset, lastReadAt = :lastReadAt WHERE id = :bookId")
    suspend fun updateReadingPosition(bookId: String, chapterIndex: Int, charOffset: Int, lastReadAt: Long)

    @Query("UPDATE books SET unreadChapterCount = :unreadCount, lastFinishedChapterIndex = :lastFinishedIndex WHERE id = :bookId")
    suspend fun updateUnreadState(bookId: String, unreadCount: Int, lastFinishedIndex: Int?)

    @Query("UPDATE books SET isPrivate = :isPrivate WHERE id = :bookId")
    suspend fun setPrivate(bookId: String, isPrivate: Boolean)
}

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY `index` ASC")
    fun observeChapters(bookId: String): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY `index` ASC")
    suspend fun getChaptersForBook(bookId: String): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId AND `index` = :chapterIndex LIMIT 1")
    suspend fun getChapterByIndex(bookId: String, chapterIndex: Int): ChapterEntity?

    @Query("SELECT * FROM chapters WHERE bookId = :bookId AND cachedContent LIKE :likePattern ESCAPE '\\' ORDER BY `index` ASC LIMIT :limit")
    suspend fun searchCachedMatching(bookId: String, likePattern: String, limit: Int = 25): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId AND byteLength > 0 ORDER BY `index` ASC")
    suspend fun getTxtIndexedChapters(bookId: String): List<ChapterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(chapters: List<ChapterEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(chapter: ChapterEntity)

    @Query("UPDATE chapters SET cachedContent = :content WHERE id = :chapterId")
    suspend fun updateCachedContent(chapterId: String, content: String?)

    @Query("UPDATE chapters SET cachedCommentsJSON = :commentsJSON WHERE id = :chapterId")
    suspend fun updateCachedComments(chapterId: String, commentsJSON: String?)

    @Query("DELETE FROM chapters WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun deleteForBook(bookId: String)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY createdAt DESC")
    fun observeForBook(bookId: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY createdAt DESC")
    suspend fun getForBook(bookId: String): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId AND (excerpt LIKE :likePattern ESCAPE '\\' OR note LIKE :likePattern ESCAPE '\\' OR chapterTitle LIKE :likePattern ESCAPE '\\') ORDER BY createdAt DESC LIMIT :limit")
    suspend fun searchMatchingBookmarks(bookId: String, likePattern: String, limit: Int = 25): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(bookmark: BookmarkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(bookmarks: List<BookmarkEntity>)

    @Query("DELETE FROM bookmarks WHERE id = :bookmarkId")
    suspend fun deleteById(bookmarkId: String)

    @Query("SELECT * FROM reader_notes WHERE bookId = :bookId ORDER BY createdAt DESC")
    fun observeNotesForBook(bookId: String): Flow<List<ReaderNoteEntity>>

    @Query("SELECT * FROM reader_notes WHERE bookId = :bookId ORDER BY createdAt DESC")
    suspend fun getNotesForBook(bookId: String): List<ReaderNoteEntity>

    @Query("SELECT * FROM reader_notes WHERE bookId = :bookId AND (content LIKE :likePattern ESCAPE '\\' OR paragraphExcerpt LIKE :likePattern ESCAPE '\\' OR chapterTitle LIKE :likePattern ESCAPE '\\') ORDER BY createdAt DESC LIMIT :limit")
    suspend fun searchMatchingNotes(bookId: String, likePattern: String, limit: Int = 25): List<ReaderNoteEntity>

    @Query("SELECT * FROM reader_notes ORDER BY createdAt DESC")
    fun observeAllNotes(): Flow<List<ReaderNoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNote(note: ReaderNoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotes(notes: List<ReaderNoteEntity>)

    @Query("DELETE FROM reader_notes WHERE id = :noteId")
    suspend fun deleteNoteById(noteId: String)
}

@Dao
interface BookSourceDao {
    @Query("SELECT * FROM book_sources ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<BookSourceEntity>>

    @Query("SELECT * FROM book_sources WHERE enabled = 1 ORDER BY updatedAt DESC")
    suspend fun getEnabled(): List<BookSourceEntity>

    @Query("SELECT * FROM book_sources WHERE sourceURL = :sourceURL LIMIT 1")
    suspend fun getByUrl(sourceURL: String): BookSourceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(source: BookSourceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(sources: List<BookSourceEntity>)

    @Query("UPDATE book_sources SET enabled = :enabled, updatedAt = :updatedAt WHERE sourceURL = :sourceURL")
    suspend fun setEnabled(sourceURL: String, enabled: Boolean, updatedAt: Long)

    @Query("DELETE FROM book_sources WHERE sourceURL = :sourceURL")
    suspend fun deleteByUrl(sourceURL: String)
}

@Dao
interface RuleDao {
    @Query("SELECT * FROM replace_rules ORDER BY createdAt DESC")
    fun observeReplaceRules(): Flow<List<ReplaceRuleEntity>>

    @Query("SELECT * FROM replace_rules WHERE isEnabled = 1 ORDER BY createdAt DESC")
    suspend fun getEnabledReplaceRules(): List<ReplaceRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReplaceRule(rule: ReplaceRuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReplaceRules(rules: List<ReplaceRuleEntity>)

    @Query("DELETE FROM replace_rules WHERE id = :ruleId")
    suspend fun deleteReplaceRuleById(ruleId: String)

    @Query("SELECT * FROM highlight_rules")
    fun observeHighlightRules(): Flow<List<HighlightRuleEntity>>

    @Query("SELECT * FROM highlight_rules WHERE isEnabled = 1")
    suspend fun getEnabledHighlightRules(): List<HighlightRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHighlightRule(rule: HighlightRuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHighlightRules(rules: List<HighlightRuleEntity>)

    @Query("DELETE FROM highlight_rules WHERE id = :ruleId")
    suspend fun deleteHighlightRuleById(ruleId: String)
}

@Dao
interface ReadingSessionDao {
    @Query("SELECT * FROM reading_sessions ORDER BY recordedAt DESC")
    fun observeAll(): Flow<List<ReadingSessionEntity>>

    @Query("SELECT * FROM reading_sessions ORDER BY recordedAt DESC")
    suspend fun getAll(): List<ReadingSessionEntity>

    @Query("SELECT * FROM reading_sessions WHERE dayKey = :dayKey ORDER BY recordedAt DESC")
    suspend fun getByDayKey(dayKey: String): List<ReadingSessionEntity>

    @Query("SELECT * FROM reading_sessions WHERE bookId = :bookId ORDER BY recordedAt DESC")
    suspend fun getForBook(bookId: String): List<ReadingSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: ReadingSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(sessions: List<ReadingSessionEntity>)

    @Query("DELETE FROM reading_sessions WHERE id = :sessionId")
    suspend fun deleteById(sessionId: String)
}

@Dao
interface VocabularyDao {
    @Query("SELECT * FROM vocabulary_entries ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<VocabularyEntity>>

    @Query("SELECT * FROM vocabulary_entries ORDER BY createdAt DESC")
    suspend fun getAll(): List<VocabularyEntity>

    @Query("SELECT * FROM vocabulary_entries WHERE bookId = :bookId ORDER BY createdAt DESC")
    suspend fun getForBook(bookId: String): List<VocabularyEntity>

    @Query("SELECT * FROM vocabulary_entries WHERE LOWER(word) = LOWER(:word) LIMIT 1")
    suspend fun findByWord(word: String): VocabularyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: VocabularyEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<VocabularyEntity>)

    @Query("UPDATE vocabulary_entries SET masteryLevel = :masteryLevel WHERE id = :entryId")
    suspend fun setMasteryLevel(entryId: String, masteryLevel: Int)

    @Query("DELETE FROM vocabulary_entries WHERE id = :entryId")
    suspend fun deleteById(entryId: String)
}

@Dao
interface CharacterDao {
    @Query("SELECT * FROM characters WHERE bookId = :bookId ORDER BY firstChapterIndex ASC, name ASC")
    fun observeForBook(bookId: String): Flow<List<CharacterEntity>>

    @Query("SELECT * FROM characters WHERE bookId = :bookId ORDER BY firstChapterIndex ASC, name ASC")
    suspend fun getForBook(bookId: String): List<CharacterEntity>

    @Query("SELECT * FROM characters ORDER BY createdAt DESC")
    suspend fun getAll(): List<CharacterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(character: CharacterEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(characters: List<CharacterEntity>)

    @Query("DELETE FROM characters WHERE id = :characterId")
    suspend fun deleteById(characterId: String)
}

@Dao
interface ForeshadowingDao {
    @Query("SELECT * FROM foreshadowings WHERE bookId = :bookId ORDER BY plantedChapterIndex ASC, createdAt DESC")
    fun observeForBook(bookId: String): Flow<List<ForeshadowingEntity>>

    @Query("SELECT * FROM foreshadowings WHERE bookId = :bookId ORDER BY plantedChapterIndex ASC, createdAt DESC")
    suspend fun getForBook(bookId: String): List<ForeshadowingEntity>

    @Query("SELECT * FROM foreshadowings ORDER BY createdAt DESC")
    suspend fun getAll(): List<ForeshadowingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: ForeshadowingEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<ForeshadowingEntity>)

    @Query("DELETE FROM foreshadowings WHERE id = :entryId")
    suspend fun deleteById(entryId: String)
}

@Dao
interface WorldbuildingDao {
    @Query("SELECT * FROM worldbuilding_entries WHERE bookId = :bookId ORDER BY firstChapterIndex ASC, name ASC")
    fun observeForBook(bookId: String): Flow<List<WorldbuildingEntryEntity>>

    @Query("SELECT * FROM worldbuilding_entries WHERE bookId = :bookId ORDER BY firstChapterIndex ASC, name ASC")
    suspend fun getForBook(bookId: String): List<WorldbuildingEntryEntity>

    @Query("SELECT * FROM worldbuilding_entries ORDER BY createdAt DESC")
    suspend fun getAll(): List<WorldbuildingEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: WorldbuildingEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<WorldbuildingEntryEntity>)

    @Query("DELETE FROM worldbuilding_entries WHERE id = :entryId")
    suspend fun deleteById(entryId: String)
}

@Dao
interface BookCollectionDao {
    @Query("SELECT * FROM book_collections ORDER BY sortOrder ASC, createdAt DESC")
    fun observeAll(): Flow<List<BookCollectionEntity>>

    @Query("SELECT * FROM book_collections ORDER BY sortOrder ASC, createdAt DESC")
    suspend fun getAll(): List<BookCollectionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(collection: BookCollectionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(collections: List<BookCollectionEntity>)

    @Query("DELETE FROM book_collections WHERE id = :collectionId")
    suspend fun deleteById(collectionId: String)
}

@Dao
interface TtsPronunciationDao {
    @Query("SELECT * FROM tts_pronunciation_rules ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TtsPronunciationRuleEntity>>

    @Query("SELECT * FROM tts_pronunciation_rules ORDER BY createdAt DESC")
    suspend fun getAll(): List<TtsPronunciationRuleEntity>

    @Query("SELECT * FROM tts_pronunciation_rules WHERE bookId IS NULL OR bookId = :bookId ORDER BY createdAt DESC")
    suspend fun getForBook(bookId: String): List<TtsPronunciationRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: TtsPronunciationRuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rules: List<TtsPronunciationRuleEntity>)

    @Query("UPDATE tts_pronunciation_rules SET isEnabled = :enabled WHERE id = :ruleId")
    suspend fun setEnabled(ruleId: String, enabled: Boolean)

    @Query("DELETE FROM tts_pronunciation_rules WHERE id = :ruleId")
    suspend fun deleteById(ruleId: String)
}

@Database(
    entities = [
        BookEntity::class,
        ChapterEntity::class,
        BookmarkEntity::class,
        BookSourceEntity::class,
        ReplaceRuleEntity::class,
        HighlightRuleEntity::class,
        ReadingSessionEntity::class,
        ReaderNoteEntity::class,
        VocabularyEntity::class,
        CharacterEntity::class,
        ForeshadowingEntity::class,
        WorldbuildingEntryEntity::class,
        BookCollectionEntity::class,
        TtsPronunciationRuleEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class GuanyeDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun chapterDao(): ChapterDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun bookSourceDao(): BookSourceDao
    abstract fun ruleDao(): RuleDao
    abstract fun readingSessionDao(): ReadingSessionDao
    abstract fun vocabularyDao(): VocabularyDao
    abstract fun characterDao(): CharacterDao
    abstract fun foreshadowingDao(): ForeshadowingDao
    abstract fun worldbuildingDao(): WorldbuildingDao
    abstract fun bookCollectionDao(): BookCollectionDao
    abstract fun ttsPronunciationDao(): TtsPronunciationDao

    @Transaction
    open suspend fun applyDirectoryMerge(result: DirectoryMergeResult) {
        if (result.removedChapterIds.isNotEmpty()) {
            chapterDao().deleteByIds(result.removedChapterIds)
        }
        if (result.chapters.isNotEmpty()) {
            chapterDao().upsertAll(result.chapters)
        }
        if (result.bookmarks.isNotEmpty()) {
            bookmarkDao().upsertAll(result.bookmarks)
        }
        if (result.notes.isNotEmpty()) {
            bookmarkDao().upsertNotes(result.notes)
        }
        bookDao().upsert(result.book)
    }

    companion object {
        const val DATABASE_NAME = "guanye_reader.db"

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vocabulary_entries` (
                        `id` TEXT NOT NULL,
                        `word` TEXT NOT NULL,
                        `phonetic` TEXT NOT NULL,
                        `definition` TEXT NOT NULL,
                        `contextSentence` TEXT NOT NULL,
                        `bookId` TEXT NOT NULL,
                        `bookTitle` TEXT NOT NULL,
                        `chapterIndex` INTEGER NOT NULL,
                        `chapterTitle` TEXT NOT NULL,
                        `masteryLevel` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_vocabulary_entries_bookId` ON `vocabulary_entries` (`bookId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_vocabulary_entries_word` ON `vocabulary_entries` (`word`)")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `characters` (
                        `id` TEXT NOT NULL,
                        `bookId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `aliases` TEXT NOT NULL,
                        `role` TEXT NOT NULL,
                        `relationshipNotes` TEXT NOT NULL,
                        `firstChapterIndex` INTEGER NOT NULL,
                        `lastMentionChapterIndex` INTEGER NOT NULL,
                        `appearanceChaptersJson` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_characters_bookId` ON `characters` (`bookId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `foreshadowings` (
                        `id` TEXT NOT NULL,
                        `bookId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `plantedChapterIndex` INTEGER NOT NULL,
                        `clueExcerpt` TEXT NOT NULL,
                        `resolvedChapterIndex` INTEGER,
                        `resolutionNote` TEXT NOT NULL,
                        `statusRaw` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_foreshadowings_bookId` ON `foreshadowings` (`bookId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `worldbuilding_entries` (
                        `id` TEXT NOT NULL,
                        `bookId` TEXT NOT NULL,
                        `categoryRaw` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `firstChapterIndex` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_worldbuilding_entries_bookId` ON `worldbuilding_entries` (`bookId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_worldbuilding_entries_bookId_categoryRaw` ON `worldbuilding_entries` (`bookId`, `categoryRaw`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `book_collections` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `iconName` TEXT NOT NULL,
                        `bookIdsJson` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `books` ADD COLUMN `contentFileHash` TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_contentFileHash` ON `books` (`contentFileHash`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_sourceTypeRaw` ON `books` (`sourceTypeRaw`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_lastReadAt` ON `books` (`lastReadAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_bookId_chapterIndex` ON `bookmarks` (`bookId`, `chapterIndex`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_book_sources_enabled` ON `book_sources` (`enabled`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_book_sources_updatedAt` ON `book_sources` (`updatedAt`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `tts_pronunciation_rules` (
                        `id` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `spoken` TEXT NOT NULL,
                        `bookId` TEXT,
                        `isEnabled` INTEGER NOT NULL,
                        `note` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tts_pronunciation_rules_bookId` ON `tts_pronunciation_rules` (`bookId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tts_pronunciation_rules_source` ON `tts_pronunciation_rules` (`source`)")
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `books` ADD COLUMN `isPrivate` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
    }
}
