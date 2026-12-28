package com.novelreader.app.core.theme

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/**
 * Eye-care reading filter & focus-break configuration (Wave 1 iOS parity).
 */
@Serializable
data class EyeCareSettingsConfig(
    val isEnabled: Boolean = false,
    val warmthIntensity: Float = 0.35f,
    val blueLightFilterEnabled: Boolean = true,
    val dimOverlayAlpha: Float = 0f,
    val focusBreakReminderMinutes: Int = 45
) {
    /** Clamped warm-amber tint alpha rendered over the reading canvas (`0f..0.42f`). */
    val effectiveWarmthOverlayAlpha: Float
        get() = if (!isEnabled || !blueLightFilterEnabled) 0f
        else (warmthIntensity.coerceIn(0f, 1f) * 0.42f)

    /** Clamped screen dimming floor alpha (`0f..0.55f`). */
    val effectiveDimOverlayAlpha: Float
        get() = if (!isEnabled) 0f else dimOverlayAlpha.coerceIn(0f, 0.55f)

    fun normalized(): EyeCareSettingsConfig = copy(
        warmthIntensity = warmthIntensity.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.35f,
        dimOverlayAlpha = dimOverlayAlpha.takeIf { it.isFinite() }?.coerceIn(0f, 0.55f) ?: 0f,
        focusBreakReminderMinutes = focusBreakReminderMinutes.coerceIn(0, 180)
    )

    companion object {
        val DEFAULT = EyeCareSettingsConfig()
    }
}

/**
 * Local civil sunrise/sunset window in minutes from midnight (`0..1439`).
 */
data class SolarWindow(
    val sunriseMinutes: Int,
    val sunsetMinutes: Int
) {
    val sunriseHour: Double get() = sunriseMinutes / 60.0
    val sunsetHour: Double get() = sunsetMinutes / 60.0

    val formattedRange: String
        get() = "${formatMinutes(sunriseMinutes)} – ${formatMinutes(sunsetMinutes)}"

    companion object {
        fun formatMinutes(totalMinutes: Int): String {
            val clamped = totalMinutes.coerceIn(0, 1439)
            return "%02d:%02d".format(clamped / 60, clamped % 60)
        }
    }
}

/**
 * Offline NOAA solar sunrise/sunset calculator mirroring iOS `SolarTimeCalculator.swift`
 * (zero location permission, zero GMS). Falls back cleanly to `06:30 / 18:30` if inputs are invalid.
 */
object SolarTimeCalculator {
    const val DEFAULT_SUNRISE_MINUTES: Int = 6 * 60 + 30
    const val DEFAULT_SUNSET_MINUTES: Int = 18 * 60 + 30
    const val DEFAULT_LATITUDE_DEGREES: Double = 31.23

    val DEFAULT_WINDOW = SolarWindow(
        sunriseMinutes = DEFAULT_SUNRISE_MINUTES,
        sunsetMinutes = DEFAULT_SUNSET_MINUTES
    )

    /**
     * Computes local civil sunrise/sunset minutes from midnight using [latitudeDegrees],
     * [longitudeDegrees], [dayOfYear] (`1..366`), and [tzOffsetHours].
     */
    fun computeSolarWindow(
        dayOfYear: Int,
        latitudeDegrees: Double = DEFAULT_LATITUDE_DEGREES,
        longitudeDegrees: Double? = null,
        tzOffsetHours: Double = 8.0
    ): SolarWindow {
        if (!latitudeDegrees.isFinite() || latitudeDegrees < -89.0 || latitudeDegrees > 89.0 ||
            !tzOffsetHours.isFinite() || dayOfYear !in 1..366
        ) {
            return DEFAULT_WINDOW
        }
        val effectiveLon = longitudeDegrees?.takeIf { it.isFinite() && it in -180.0..180.0 }
            ?: (tzOffsetHours * 15.0)

        val gamma = 2.0 * PI / 365.0 * (dayOfYear - 1.0)
        val eqTime = 229.18 * (
            0.000075 +
                0.001868 * cos(gamma) -
                0.032077 * sin(gamma) -
                0.014615 * cos(2.0 * gamma) -
                0.040849 * sin(2.0 * gamma)
            )
        val decl = 0.006918 -
            0.399912 * cos(gamma) +
            0.070257 * sin(gamma) -
            0.006758 * cos(2.0 * gamma) +
            0.000907 * sin(2.0 * gamma) -
            0.002697 * cos(3.0 * gamma) +
            0.00148 * sin(3.0 * gamma)

        val latRad = latitudeDegrees * PI / 180.0
        val zenithRad = 90.833 * PI / 180.0
        val cosHa = (cos(zenithRad) / (cos(latRad) * cos(decl))) - tan(latRad) * tan(decl)
        val clampedCosHa = cosHa.coerceIn(-0.999, 0.999)
        val haDeg = acos(clampedCosHa) * 180.0 / PI

        val solarNoonMin = 720.0 - 4.0 * effectiveLon - eqTime + tzOffsetHours * 60.0
        val sunrise = (solarNoonMin - haDeg * 4.0).roundToInt().coerceIn(240, 540)
        val sunset = (solarNoonMin + haDeg * 4.0).roundToInt().coerceIn(960, 1320)
        return SolarWindow(sunriseMinutes = sunrise, sunsetMinutes = sunset)
    }

    fun solarWindow(
        date: LocalDate = LocalDate.now(),
        latitudeDegrees: Double = DEFAULT_LATITUDE_DEGREES,
        longitudeDegrees: Double? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SolarWindow {
        val offsetHours = zoneId.rules.getOffset(date.atStartOfDay(zoneId).toInstant()).totalSeconds / 3600.0
        return computeSolarWindow(
            dayOfYear = date.dayOfYear,
            latitudeDegrees = latitudeDegrees,
            longitudeDegrees = longitudeDegrees,
            tzOffsetHours = offsetHours
        )
    }

    fun isNight(nowMinute: Int, window: SolarWindow): Boolean {
        val clamped = nowMinute.coerceIn(0, 1439)
        return clamped < window.sunriseMinutes || clamped >= window.sunsetMinutes
    }

    fun isNight(
        dateTime: ZonedDateTime = ZonedDateTime.now(),
        latitudeDegrees: Double = DEFAULT_LATITUDE_DEGREES,
        longitudeDegrees: Double? = null
    ): Boolean {
        val window = solarWindow(
            date = dateTime.toLocalDate(),
            latitudeDegrees = latitudeDegrees,
            longitudeDegrees = longitudeDegrees,
            zoneId = dateTime.zone
        )
        val nowMinute = dateTime.hour * 60 + dateTime.minute
        return isNight(nowMinute, window)
    }
}

object SceneScheduleModeSerializer : LenientRawEnumSerializer<SceneScheduleMode>(
    "SceneScheduleMode",
    SceneScheduleMode.entries.toTypedArray(),
    { it.rawValue },
    SceneScheduleMode.SOLAR
)

@Serializable(with = SceneScheduleModeSerializer::class)
enum class SceneScheduleMode(val rawValue: String, val displayName: String) {
    SOLAR("solar", "跟随日出日落"),
    FIXED_SCHEDULE("fixedSchedule", "定时日程");

    val id: String get() = rawValue
}

/**
 * Automatic day/night theme switching schedule configuration.
 */
@Serializable
data class SceneAutomationConfig(
    val isEnabled: Boolean = false,
    val mode: SceneScheduleMode = SceneScheduleMode.SOLAR,
    /** Minutes from midnight (default `06:30` = 390). */
    val dayStartMinute: Int = SolarTimeCalculator.DEFAULT_SUNRISE_MINUTES,
    /** Minutes from midnight (default `18:30` = 1110). */
    val nightStartMinute: Int = SolarTimeCalculator.DEFAULT_SUNSET_MINUTES,
    val dayPackId: String = ThemePack.builtInId(AppSkinKind.PURE_GLASS),
    val nightPackId: String = ThemePack.builtInId(AppSkinKind.MIDNIGHT_PRISM)
) {
    fun normalized(): SceneAutomationConfig = copy(
        dayStartMinute = dayStartMinute.coerceIn(0, 1439),
        nightStartMinute = nightStartMinute.coerceIn(0, 1439),
        dayPackId = dayPackId.ifBlank { ThemePack.builtInId(AppSkinKind.PURE_GLASS) },
        nightPackId = nightPackId.ifBlank { ThemePack.builtInId(AppSkinKind.MIDNIGHT_PRISM) }
    )

    fun isNightAt(nowMinute: Int, isNightSolar: Boolean): Boolean {
        val clamped = nowMinute.coerceIn(0, 1439)
        return when (mode) {
            SceneScheduleMode.SOLAR -> isNightSolar
            SceneScheduleMode.FIXED_SCHEDULE -> {
                val dayStart = dayStartMinute.coerceIn(0, 1439)
                val nightStart = nightStartMinute.coerceIn(0, 1439)
                if (dayStart < nightStart) {
                    clamped < dayStart || clamped >= nightStart
                } else {
                    clamped in nightStart until dayStart
                }
            }
        }
    }

    /**
     * Resolves which [ThemePack.id] should be active at [nowMinute], or `null` when automation is disabled.
     */
    fun resolveTargetPackId(nowMinute: Int, isNightSolar: Boolean): String? {
        if (!isEnabled) return null
        return if (isNightAt(nowMinute, isNightSolar)) {
            nightPackId.ifBlank { ThemePack.builtInId(AppSkinKind.MIDNIGHT_PRISM) }
        } else {
            dayPackId.ifBlank { ThemePack.builtInId(AppSkinKind.PURE_GLASS) }
        }
    }

    companion object {
        val DEFAULT = SceneAutomationConfig()
    }
}
