package com.novelreader.app.core.reader

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * An action a reader 3x3 tap-grid cell can perform (1:1 with iOS `TapZoneAction`).
 */
@Serializable
enum class TapZoneAction(val rawValue: String) {
    @SerialName("next")
    NEXT_PAGE("next"),

    @SerialName("previous")
    PREVIOUS_PAGE("previous"),

    @SerialName("menu")
    TOGGLE_HUD("menu"),

    @SerialName("bookmark")
    ADD_BOOKMARK("bookmark"),

    @SerialName("theme")
    TOGGLE_THEME("theme"),

    @SerialName("ai")
    SHOW_AI_COMPANION("ai"),

    @SerialName("brighter")
    BRIGHTNESS_UP("brighter"),

    @SerialName("darker")
    BRIGHTNESS_DOWN("darker"),

    @SerialName("none")
    NONE("none");

    val label: String
        get() = when (this) {
            NEXT_PAGE -> "下一页"
            PREVIOUS_PAGE -> "上一页"
            TOGGLE_HUD -> "呼出菜单"
            ADD_BOOKMARK -> "添加书签"
            TOGGLE_THEME -> "切换日夜"
            SHOW_AI_COMPANION -> "AI 伴读"
            BRIGHTNESS_UP -> "调亮"
            BRIGHTNESS_DOWN -> "调暗"
            NONE -> "无动作"
        }

    val systemImage: String
        get() = when (this) {
            NEXT_PAGE -> "chevron.right"
            PREVIOUS_PAGE -> "chevron.left"
            TOGGLE_HUD -> "ellipsis"
            ADD_BOOKMARK -> "bookmark"
            TOGGLE_THEME -> "moon.circle"
            SHOW_AI_COMPANION -> "sparkles"
            BRIGHTNESS_UP -> "sun.max"
            BRIGHTNESS_DOWN -> "sun.min"
            NONE -> "slash"
        }

    companion object {
        fun fromRaw(raw: String?): TapZoneAction =
            entries.firstOrNull { it.rawValue == raw } ?: NONE
    }
}

data class GridCell(val row: Int, val column: Int)

/**
 * A 3x3 tap grid. Row 0 is the top third of the screen; column 0 is the left third.
 * Serialized as a 9-element list of raw action strings, matching iOS `TapZoneConfiguration`.
 */
@Serializable(with = TapZoneConfigurationSerializer::class)
data class TapZoneConfiguration(
    val actions: List<TapZoneAction>
) {
    val normalizedActions: List<TapZoneAction> =
        actions.take(9).let { list ->
            if (list.size < 9) list + List(9 - list.size) { TapZoneAction.NONE } else list
        }

    operator fun get(row: Int, column: Int): TapZoneAction {
        if (row !in 0..2 || column !in 0..2) return TapZoneAction.NONE
        return normalizedActions[row * 3 + column]
    }

    fun withAction(row: Int, column: Int, action: TapZoneAction): TapZoneConfiguration {
        if (row !in 0..2 || column !in 0..2) return this
        val mutable = normalizedActions.toMutableList()
        mutable[row * 3 + column] = action
        return TapZoneConfiguration(mutable)
    }

    /** Without a menu cell the reader would be trapped in full screen with no way to reach settings. */
    val hasMenu: Boolean
        get() = normalizedActions.contains(TapZoneAction.TOGGLE_HUD)

    /**
     * Repairs a config that lost its only menu cell: places `TOGGLE_HUD` at bottom-middle `[2, 1]`.
     */
    val withMenuGuaranteed: TapZoneConfiguration
        get() = if (hasMenu) this else withAction(2, 1, TapZoneAction.TOGGLE_HUD)

    /**
     * Mirrors columns horizontally (column 0 <-> column 2) for RTL vertical-writing mode.
     */
    val mirroredHorizontally: TapZoneConfiguration
        get() {
            val mutable = normalizedActions.toMutableList()
            for (row in 0..2) {
                val left = mutable[row * 3]
                val right = mutable[row * 3 + 2]
                mutable[row * 3] = right
                mutable[row * 3 + 2] = left
            }
            return TapZoneConfiguration(mutable)
        }

    fun actionAt(x: Float, y: Float, width: Float, height: Float): TapZoneAction {
        val cell = cell(x, y, width, height) ?: return TapZoneAction.NONE
        return this[cell.row, cell.column]
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TapZoneConfiguration) return false
        return normalizedActions == other.normalizedActions
    }

    override fun hashCode(): Int = normalizedActions.hashCode()

    companion object {
        fun cell(x: Float, y: Float, width: Float, height: Float): GridCell? {
            if (width <= 0f || height <= 0f || x < 0f || x >= width || y < 0f || y >= height) {
                return null
            }
            val column = ((x / width) * 3f).toInt().coerceIn(0, 2)
            val row = ((y / height) * 3f).toInt().coerceIn(0, 2)
            return GridCell(row = row, column = column)
        }
    }
}

object TapZoneConfigurationSerializer : KSerializer<TapZoneConfiguration> {
    private val delegate = ListSerializer(String.serializer())
    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun serialize(encoder: Encoder, value: TapZoneConfiguration) {
        delegate.serialize(encoder, value.normalizedActions.map { it.rawValue })
    }

    override fun deserialize(decoder: Decoder): TapZoneConfiguration {
        val raw = delegate.deserialize(decoder)
        val mapped = raw.take(9).map { TapZoneAction.fromRaw(it) }
        return TapZoneConfiguration(mapped)
    }
}

enum class TapZonePreset(val rawValue: String, val label: String) {
    CLASSIC("classic", "经典左右"),
    FULL_SCREEN_NEXT("fullScreenNext", "单手全屏下一页"),
    LEFT_HANDED("leftHanded", "左手模式"),
    VERTICAL("vertical", "上下翻页");

    val configuration: TapZoneConfiguration
        get() = when (this) {
            CLASSIC -> TapZoneConfiguration(
                listOf(
                    TapZoneAction.PREVIOUS_PAGE, TapZoneAction.TOGGLE_HUD, TapZoneAction.NEXT_PAGE,
                    TapZoneAction.PREVIOUS_PAGE, TapZoneAction.TOGGLE_HUD, TapZoneAction.NEXT_PAGE,
                    TapZoneAction.PREVIOUS_PAGE, TapZoneAction.TOGGLE_HUD, TapZoneAction.NEXT_PAGE
                )
            )
            FULL_SCREEN_NEXT -> TapZoneConfiguration(
                listOf(
                    TapZoneAction.NEXT_PAGE, TapZoneAction.NEXT_PAGE, TapZoneAction.NEXT_PAGE,
                    TapZoneAction.NEXT_PAGE, TapZoneAction.TOGGLE_HUD, TapZoneAction.NEXT_PAGE,
                    TapZoneAction.NEXT_PAGE, TapZoneAction.NEXT_PAGE, TapZoneAction.NEXT_PAGE
                )
            )
            LEFT_HANDED -> TapZoneConfiguration(
                listOf(
                    TapZoneAction.NEXT_PAGE, TapZoneAction.TOGGLE_HUD, TapZoneAction.PREVIOUS_PAGE,
                    TapZoneAction.NEXT_PAGE, TapZoneAction.TOGGLE_HUD, TapZoneAction.PREVIOUS_PAGE,
                    TapZoneAction.NEXT_PAGE, TapZoneAction.TOGGLE_HUD, TapZoneAction.PREVIOUS_PAGE
                )
            )
            VERTICAL -> TapZoneConfiguration(
                listOf(
                    TapZoneAction.PREVIOUS_PAGE, TapZoneAction.PREVIOUS_PAGE, TapZoneAction.PREVIOUS_PAGE,
                    TapZoneAction.TOGGLE_HUD, TapZoneAction.NONE, TapZoneAction.TOGGLE_HUD,
                    TapZoneAction.NEXT_PAGE, TapZoneAction.NEXT_PAGE, TapZoneAction.NEXT_PAGE
                )
            )
        }
}

/**
 * Callbacks a tap-zone action can invoke (1:1 with iOS `TapZoneActions`).
 */
data class TapZoneActions(
    val nextPage: () -> Unit = {},
    val previousPage: () -> Unit = {},
    val toggleHUD: () -> Unit = {},
    val toggleBookmark: () -> Unit = {},
    val toggleTheme: () -> Unit = {},
    val showAICompanion: () -> Unit = {},
    val changeBrightness: (Double) -> Unit = {}
) {
    /** A configured cell always consumes its tap, including an explicit `NONE`. */
    fun perform(action: TapZoneAction): Boolean {
        when (action) {
            TapZoneAction.NEXT_PAGE -> nextPage()
            TapZoneAction.PREVIOUS_PAGE -> previousPage()
            TapZoneAction.TOGGLE_HUD -> toggleHUD()
            TapZoneAction.ADD_BOOKMARK -> toggleBookmark()
            TapZoneAction.TOGGLE_THEME -> toggleTheme()
            TapZoneAction.SHOW_AI_COMPANION -> showAICompanion()
            TapZoneAction.BRIGHTNESS_UP -> changeBrightness(+0.05)
            TapZoneAction.BRIGHTNESS_DOWN -> changeBrightness(-0.05)
            TapZoneAction.NONE -> Unit
        }
        return true
    }
}
