package com.novelreader.app.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class BookSourceType(val rawValue: String) {
    @SerialName("localTXT")
    LOCAL_TXT("localTXT"),

    @SerialName("localEPUB")
    LOCAL_EPUB("localEPUB"),

    @SerialName("localMOBI")
    LOCAL_MOBI("localMOBI"),

    @SerialName("localAudio")
    LOCAL_AUDIO("localAudio"),

    @SerialName("localPDF")
    LOCAL_PDF("localPDF"),

    @SerialName("localCBZ")
    LOCAL_CBZ("localCBZ"),

    @SerialName("customAPI")
    CUSTOM_API("customAPI"),

    @SerialName("legadoSource")
    LEGADO_SOURCE("legadoSource"),

    @SerialName("legadoAudio")
    LEGADO_AUDIO("legadoAudio"),

    @SerialName("legadoManga")
    LEGADO_MANGA("legadoManga"),

    @SerialName("legadoVideo")
    LEGADO_VIDEO("legadoVideo");

    val isAudio: Boolean
        get() = this == LOCAL_AUDIO || this == LEGADO_AUDIO

    val isManga: Boolean
        get() = this == LEGADO_MANGA || this == LOCAL_CBZ

    val isVideo: Boolean
        get() = this == LEGADO_VIDEO

    val isLegadoBacked: Boolean
        get() = this == LEGADO_SOURCE || this == LEGADO_AUDIO || this == LEGADO_MANGA || this == LEGADO_VIDEO

    val mediaCategory: BookMediaCategory
        get() = when {
            isAudio -> BookMediaCategory.AUDIO
            isManga -> BookMediaCategory.MANGA
            isVideo -> BookMediaCategory.VIDEO
            else -> BookMediaCategory.NOVEL
        }

    val displayName: String
        get() = when (this) {
            LOCAL_TXT -> "本地 TXT"
            LOCAL_EPUB -> "本地 EPUB"
            LOCAL_MOBI -> "本地 MOBI/AZW3"
            LOCAL_AUDIO -> "本地有声"
            LOCAL_PDF -> "本地 PDF"
            LOCAL_CBZ -> "本地漫画包"
            CUSTOM_API -> "自有 API"
            LEGADO_SOURCE -> "书源 3.0"
            LEGADO_AUDIO -> "有声书源"
            LEGADO_MANGA -> "漫画书源"
            LEGADO_VIDEO -> "短剧视频"
        }

    companion object {
        fun fromRaw(rawValue: String?): BookSourceType =
            entries.firstOrNull { it.rawValue == rawValue } ?: LOCAL_TXT
    }
}

@Serializable
enum class BookMediaCategory(val rawValue: String) {
    @SerialName("novel")
    NOVEL("novel"),

    @SerialName("manga")
    MANGA("manga"),

    @SerialName("audio")
    AUDIO("audio"),

    @SerialName("video")
    VIDEO("video");

    val id: String
        get() = rawValue

    val label: String
        get() = when (this) {
            NOVEL -> "小说"
            MANGA -> "漫画"
            AUDIO -> "听书"
            VIDEO -> "短剧"
        }

    val systemImage: String
        get() = when (this) {
            NOVEL -> "book.closed"
            MANGA -> "photo.on.rectangle.angled"
            AUDIO -> "headphones"
            VIDEO -> "play.rectangle"
        }

    val unitLabel: String
        get() = when (this) {
            NOVEL, AUDIO -> "章"
            MANGA -> "话"
            VIDEO -> "集"
        }

    companion object {
        fun fromRaw(rawValue: String?): BookMediaCategory? =
            entries.firstOrNull { it.rawValue == rawValue }

        /**
         * Always returns exactly 4 compact filter choices for the Bookshelf pop-out capsule bar:
         * when `selected == null` ("全部"), shows `[NOVEL, MANGA, AUDIO, VIDEO]`;
         * when a specific category is active, replaces it with `null` ("全部") at the front so returning to all is one tap.
         */
        fun popoutChoices(selected: BookMediaCategory?): List<BookMediaCategory?> {
            if (selected == null) {
                return entries.toList()
            }
            return listOf(null) + entries.filter { it != selected }
        }
    }
}

@Serializable
enum class BookReadingStatus(val rawValue: String) {
    @SerialName("reading")
    READING("reading"),

    @SerialName("fattening")
    FATTENING("fattening"),

    @SerialName("wantToRead")
    WANT_TO_READ("wantToRead"),

    @SerialName("finished")
    FINISHED("finished"),

    @SerialName("masterpiece")
    MASTERPIECE("masterpiece"),

    @SerialName("dropped")
    DROPPED("dropped");

    val id: String
        get() = rawValue

    val displayName: String
        get() = when (this) {
            READING -> "在读"
            FATTENING -> "养肥中"
            WANT_TO_READ -> "想读"
            FINISHED -> "已读完"
            MASTERPIECE -> "封神"
            DROPPED -> "弃坑"
        }

    val systemImage: String
        get() = when (this) {
            READING -> "book.fill"
            FATTENING -> "hourglass"
            WANT_TO_READ -> "bookmark.fill"
            FINISHED -> "checkmark.seal.fill"
            MASTERPIECE -> "crown.fill"
            DROPPED -> "xmark.bin.fill"
        }

    companion object {
        fun fromRaw(rawValue: String?): BookReadingStatus =
            entries.firstOrNull { it.rawValue == rawValue } ?: READING
    }
}

@Serializable
enum class BookmarkPositionKind(val rawValue: String) {
    @SerialName("textUTF16")
    TEXT_UTF16("textUTF16"),

    @SerialName("ttsParagraph")
    TTS_PARAGRAPH("ttsParagraph"),

    @SerialName("audioSeconds")
    AUDIO_SECONDS("audioSeconds");

    val label: String
        get() = when (this) {
            TEXT_UTF16 -> "正文位置"
            TTS_PARAGRAPH -> "朗读段落"
            AUDIO_SECONDS -> "音频秒数"
        }

    companion object {
        fun fromRaw(rawValue: String?): BookmarkPositionKind? =
            entries.firstOrNull { it.rawValue == rawValue }
    }
}

@Serializable
enum class ReadingActivityKind(val rawValue: String) {
    @SerialName("reading")
    READING("reading"),

    @SerialName("listening")
    LISTENING("listening");

    companion object {
        fun fromRaw(rawValue: String?): ReadingActivityKind? =
            entries.firstOrNull { it.rawValue == rawValue }
    }
}

@Serializable
enum class HighlightRuleStyle(val rawValue: String) {
    @SerialName("textColor")
    TEXT_COLOR("textColor"),

    @SerialName("backgroundTint")
    BACKGROUND_TINT("backgroundTint"),

    @SerialName("underline")
    UNDERLINE("underline"),

    @SerialName("liquidGlassPill")
    LIQUID_GLASS_PILL("liquidGlassPill"),

    @SerialName("highlighterStroke")
    HIGHLIGHTER_STROKE("highlighterStroke"),

    @SerialName("boldEmphasis")
    BOLD_EMPHASIS("boldEmphasis");

    val id: String
        get() = rawValue

    val displayName: String
        get() = when (this) {
            TEXT_COLOR -> "改变字色"
            BACKGROUND_TINT -> "柔光底块"
            UNDERLINE -> "彩色下划线"
            LIQUID_GLASS_PILL -> "液态微胶囊"
            HIGHLIGHTER_STROKE -> "荧光划痕"
            BOLD_EMPHASIS -> "加粗着重"
        }

    val systemImage: String
        get() = when (this) {
            TEXT_COLOR -> "textformat"
            BACKGROUND_TINT -> "highlighter"
            UNDERLINE -> "underline"
            LIQUID_GLASS_PILL -> "capsule.inset.filled"
            HIGHLIGHTER_STROKE -> "scribble.variable"
            BOLD_EMPHASIS -> "bold"
        }

    companion object {
        fun fromRaw(rawValue: String?): HighlightRuleStyle =
            entries.firstOrNull { it.rawValue == rawValue } ?: TEXT_COLOR
    }
}

/**
 * 4 curated Bookcraft highlight ink colors for paragraph underlining & excerpt cards.
 */
@Serializable
enum class HighlightInkColor(val hex: String, val displayName: String) {
    @SerialName("#B83D2B")
    CINNABAR("#B83D2B", "朱砂"),

    @SerialName("#C68A2E")
    AMBER("#C68A2E", "琥珀"),

    @SerialName("#2F7A5F")
    CELADON("#2F7A5F", "青瓷"),

    @SerialName("#365C7D")
    INDIGO("#365C7D", "松烟");

    val id: String
        get() = hex

    companion object {
        fun fromHex(hex: String?): HighlightInkColor? =
            entries.firstOrNull { it.hex.equals(hex, ignoreCase = true) }
    }
}
