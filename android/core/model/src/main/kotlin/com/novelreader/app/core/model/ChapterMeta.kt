package com.novelreader.app.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * Value-type chapter metadata returned by any BookContentProvider or local parser.
 */
@Serializable
data class ChapterMeta(
    val index: Int,
    val title: String,
    val url: String = "",
    val byteOffset: Long = 0L,
    val byteLength: Int = 0
)

@Serializable
enum class CommentAnchorKind(val rawValue: String) {
    @SerialName("paragraph")
    PARAGRAPH("paragraph"),

    @SerialName("godComment")
    GOD_COMMENT("godComment"),

    @SerialName("chapter")
    CHAPTER("chapter")
}

@Serializable
data class ChapterCommentItem(
    val id: String = UUID.randomUUID().toString(),
    val author: String,
    val content: String,
    val likes: Int = 0,
    val isGodComment: Boolean = false,
    val createdAt: String = "刚刚"
)

@Serializable
data class CommentAnchor(
    val id: String = UUID.randomUUID().toString(),
    /** 0-based paragraph index inside cleaned chapter text (`-1` for chapter-level 本章说). */
    val paragraphIndex: Int,
    val kind: CommentAnchorKind,
    val count: Int,
    val previewText: String = "",
    val remoteURL: String? = null,
    val title: String = "段评",
    val nativeComments: List<ChapterCommentItem> = emptyList()
)

@Serializable
data class ChapterCommentsBundle(
    val anchors: List<CommentAnchor> = emptyList()
) {
    val paragraphAnchorsByIndex: Map<Int, CommentAnchor>
        get() = anchors
            .filter { it.kind == CommentAnchorKind.PARAGRAPH }
            .associateBy { it.paragraphIndex }

    val godCommentsByParagraphIndex: Map<Int, List<CommentAnchor>>
        get() = anchors
            .filter { it.kind == CommentAnchorKind.GOD_COMMENT }
            .groupBy { it.paragraphIndex }

    val chapterAnchor: CommentAnchor?
        get() = anchors.firstOrNull { it.kind == CommentAnchorKind.CHAPTER }

    fun anchor(withId: String): CommentAnchor? =
        anchors.firstOrNull { it.id == withId }

    companion object {
        val EMPTY = ChapterCommentsBundle(emptyList())
    }
}
