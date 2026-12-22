package com.novelreader.app.core.reader

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Reader page-turn modes aligned 1:1 with iOS `PageTurnMode` rawValues for WebDAV v4 parity,
 * exposing canonical Android names (`SIMULATION`, `SLIDE`, `SCROLL`, `INK_SPREAD`, `NONE`, plus all iOS variants).
 */
@Serializable
enum class PageTurnMode(
    val rawValue: String,
    val displayName: String,
    val shortDescription: String
) {
    @SerialName("cover")
    COVER("cover", "覆盖", "当前页带纸缘阴影抽走，跟手零白边"),

    @SerialName("customCurl")
    CUSTOM_CURL("customCurl", "柔滑仿真", "自研软卷页与动态折痕，壁纸无缝过渡"),

    @SerialName("curl")
    SIMULATION("curl", "仿真", "双面仿真卷页"),

    @SerialName("depth")
    DEPTH("depth", "景深叠页", "前页滑出，底层新页微微放大浮现"),

    @SerialName("wipe")
    WIPE("wipe", "宣纸揭页", "双页静止不位移，竖向纸缘揭开新页"),

    @SerialName("inkSpread")
    INK_SPREAD("inkSpread", "水墨晕染", "从落点以水墨涟漪柔和晕开，壁纸静止不动"),

    @SerialName("fade")
    FADE("fade", "纸墨淡入", "纸张与壁纸静止，文字柔化渐隐切换"),

    @SerialName("flip3D")
    FLIP_3D("flip3D", "3D翻折", "绕左侧书脊轻透视翻折书页"),

    @SerialName("slide")
    SLIDE("slide", "平移", "经典左右平滑推送"),

    @SerialName("verticalCover")
    VERTICAL_COVER("verticalCover", "上下覆盖", "单手向上推抽当前页，露出底层新页"),

    @SerialName("verticalSlide")
    VERTICAL_SLIDE("verticalSlide", "上下整页", "上下滑动整页对齐切换"),

    @SerialName("vertical")
    SCROLL("vertical", "滚动", "无缝上下连续滚动"),

    @SerialName("eInkFlash")
    E_INK_FLASH("eInkFlash", "墨水刷新", "模拟墨水屏极短柔和刷新切页"),

    @SerialName("none")
    NONE("none", "无动画", "零延迟瞬切，极速省电");

    val id: String get() = rawValue

    val usesCustomInteractiveContainer: Boolean
        get() = this != SIMULATION && this != SCROLL

    val supportsCustomTurnTuning: Boolean
        get() = usesCustomInteractiveContainer

    val supportsAnimationIntensity: Boolean
        get() = when (this) {
            SIMULATION, SCROLL, NONE, FADE -> false
            else -> true
        }

    val isVerticalPaged: Boolean
        get() = this == VERTICAL_SLIDE || this == VERTICAL_COVER

    companion object {
        fun fromRaw(raw: String?): PageTurnMode {
            if (raw.isNullOrBlank()) return COVER
            entries.firstOrNull { it.rawValue.equals(raw, ignoreCase = true) }?.let { return it }
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }?.let { return it }
            return when (raw.lowercase()) {
                "curl" -> SIMULATION
                "vertical" -> SCROLL
                else -> COVER
            }
        }
    }
}

/**
 * Global interactive page-turn feel & animation parameters matching iOS `PageTurnTuning`.
 */
@Serializable
data class PageTurnTuning(
    val speedScale: Double = 1.0,
    val responsiveness: Double = 0.65,
    val animationIntensity: Double = 1.0
) {
    val clampedSpeed: Double get() = clamp(speedScale, SPEED_MIN, SPEED_MAX)
    val clampedResponsiveness: Double get() = clamp(responsiveness, RESP_MIN, RESP_MAX)
    val clampedIntensity: Double get() = clamp(animationIntensity, INTENSITY_MIN, INTENSITY_MAX)

    fun effectiveDurationSeconds(mode: PageTurnMode): Double {
        val base = baseDurationSeconds(mode)
        if (base <= 0.0) return 0.0
        return maxOf(0.05, base / clampedSpeed)
    }

    val dragActivationThresholdDp: Float
        get() = (3.0 - 2.5 * clampedResponsiveness).toFloat()

    val instantSwipeThresholdDp: Float
        get() = (40.0 - 18.0 * clampedResponsiveness).toFloat()

    val commitDistanceThreshold: Float
        get() = (0.24 - 0.12 * clampedResponsiveness).toFloat()

    val commitVelocityThresholdDpPerSec: Float
        get() = (340.0 - 160.0 * clampedResponsiveness).toFloat()

    val reverseCancelVelocityThresholdDpPerSec: Float
        get() = (320.0 - 100.0 * clampedResponsiveness).toFloat()

    val velocitySettleFactor: Double
        get() = 0.78 - 0.36 * clampedResponsiveness

    val responsivenessLabel: String
        get() = when {
            clampedResponsiveness <= 0.35 -> "防误触"
            clampedResponsiveness <= 0.75 -> "标准"
            else -> "极灵敏"
        }

    companion object {
        const val SPEED_MIN = 0.6
        const val SPEED_MAX = 1.6
        const val RESP_MIN = 0.0
        const val RESP_MAX = 1.0
        const val INTENSITY_MIN = 0.3
        const val INTENSITY_MAX = 1.6

        val DEFAULT = PageTurnTuning()
        val SNAPPY = PageTurnTuning(speedScale = 1.3, responsiveness = 0.90, animationIntensity = 0.70)
        val BALANCED = DEFAULT
        val GENTLE = PageTurnTuning(speedScale = 0.8, responsiveness = 0.45, animationIntensity = 1.30)

        fun baseDurationSeconds(mode: PageTurnMode): Double = when (mode) {
            PageTurnMode.FADE -> 0.20
            PageTurnMode.WIPE -> 0.24
            PageTurnMode.INK_SPREAD -> 0.36
            PageTurnMode.CUSTOM_CURL -> 0.28
            PageTurnMode.FLIP_3D -> 0.30
            PageTurnMode.E_INK_FLASH -> 0.10
            PageTurnMode.NONE -> 0.0
            else -> 0.23
        }

        private fun clamp(value: Double, min: Double, max: Double): Double {
            if (!value.isFinite()) return min
            return value.coerceIn(min, max)
        }
    }
}
