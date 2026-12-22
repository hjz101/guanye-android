package com.novelreader.app.core.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
enum class ForeshadowingStatus(val rawValue: String, val displayName: String) {
    @SerialName("open")
    OPEN("open", "未回收"),

    @SerialName("resolved")
    RESOLVED("resolved", "已回收"),

    @SerialName("redHerring")
    RED_HERRING("redHerring", "烟雾弹");

    companion object {
        fun fromRaw(raw: String?): ForeshadowingStatus = when (raw?.trim()?.lowercase()) {
            "open", "pending" -> OPEN
            "resolved" -> RESOLVED
            "redherring", "red_herring", "abandoned" -> RED_HERRING
            else -> OPEN
        }
    }
}

@Serializable
enum class WorldbuildingCategory(val rawValue: String, val displayName: String) {
    @SerialName("realm")
    REALM("realm", "境界"),

    @SerialName("faction")
    FACTION("faction", "势力"),

    @SerialName("item")
    ITEM("item", "法宝"),

    @SerialName("location")
    LOCATION("location", "地点"),

    @SerialName("lore")
    LORE("lore", "设定");

    companion object {
        fun fromRaw(raw: String?): WorldbuildingCategory = when (raw?.trim()?.lowercase()) {
            "realm" -> REALM
            "faction" -> FACTION
            "item", "artifact" -> ITEM
            "location" -> LOCATION
            "lore" -> LORE
            else -> LORE
        }
    }
}

@Entity(
    tableName = "characters",
    indices = [Index(value = ["bookId"])]
)
data class CharacterEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val bookId: String,
    val name: String,
    val aliases: String = "",
    val role: String = "",
    val relationshipNotes: String = "",
    val firstChapterIndex: Int = 0,
    val lastMentionChapterIndex: Int = firstChapterIndex,
    /** JSON array of integer chapter indices where this character appeared (e.g. `[0,3,12]`). */
    val appearanceChaptersJson: String = "[]",
    val createdAt: Long = System.currentTimeMillis()
) {
    val aliasList: List<String>
        get() = aliases.split('、', ',', '，', '/', '|')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    val appearanceChapters: List<Int>
        get() = runCatching { Json.decodeFromString<List<Int>>(appearanceChaptersJson) }
            .getOrDefault(emptyList())
}

@Entity(
    tableName = "foreshadowings",
    indices = [Index(value = ["bookId"])]
)
data class ForeshadowingEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val bookId: String,
    val title: String,
    val plantedChapterIndex: Int = 0,
    val clueExcerpt: String = "",
    val resolvedChapterIndex: Int? = null,
    val resolutionNote: String = "",
    val statusRaw: String = ForeshadowingStatus.OPEN.rawValue,
    val createdAt: Long = System.currentTimeMillis()
) {
    val status: ForeshadowingStatus
        get() = ForeshadowingStatus.fromRaw(statusRaw)
}

@Entity(
    tableName = "worldbuilding_entries",
    indices = [
        Index(value = ["bookId"]),
        Index(value = ["bookId", "categoryRaw"])
    ]
)
data class WorldbuildingEntryEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val bookId: String,
    val categoryRaw: String = WorldbuildingCategory.LORE.rawValue,
    val name: String,
    val summary: String = "",
    val firstChapterIndex: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
) {
    val category: WorldbuildingCategory
        get() = WorldbuildingCategory.fromRaw(categoryRaw)
}

@Entity(tableName = "book_collections")
data class BookCollectionEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val iconName: String = "books",
    /** JSON array of member book IDs. */
    val bookIdsJson: String = "[]",
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
) {
    val bookIds: List<String>
        get() = runCatching { Json.decodeFromString<List<String>>(bookIdsJson) }
            .getOrDefault(emptyList())

    companion object {
        fun encodeBookIds(ids: List<String>): String =
            Json.encodeToString(ids.distinct())
    }
}
