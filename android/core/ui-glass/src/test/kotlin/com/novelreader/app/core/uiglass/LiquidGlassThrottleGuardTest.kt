package com.novelreader.app.core.uiglass

import com.novelreader.app.core.theme.GlassMaterialStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidGlassThrottleGuardTest {

    @Test
    fun reduceTransparencyAlwaysDegradesToSolid() {
        val guard = LiquidGlassThrottleGuard()
        for (style in GlassMaterialStyle.entries) {
            assertEquals(
                GlassMaterialStyle.SOLID,
                guard.resolveEffectiveStyle(style, reduceTransparency = true, powerSaveMode = false)
            )
        }
    }

    @Test
    fun powerSaveDegradesRefractionGlassToFrosted() {
        val guard = LiquidGlassThrottleGuard()
        assertEquals(
            GlassMaterialStyle.FROSTED,
            guard.resolveEffectiveStyle(GlassMaterialStyle.REGULAR, reduceTransparency = false, powerSaveMode = true)
        )
        assertEquals(
            GlassMaterialStyle.FROSTED,
            guard.resolveEffectiveStyle(GlassMaterialStyle.CLEAR, reduceTransparency = false, powerSaveMode = true)
        )
        assertEquals(
            GlassMaterialStyle.SOLID,
            guard.resolveEffectiveStyle(GlassMaterialStyle.SOLID, reduceTransparency = false, powerSaveMode = true)
        )
    }

    @Test
    fun flingThrottlesBackdropResamplingTo30Hz() {
        val guard = LiquidGlassThrottleGuard()
        val interval = LiquidGlassThrottleGuard.FLING_SAMPLE_INTERVAL_NS

        assertTrue(guard.shouldResampleBackdrop(1_000_000_000L))
        guard.setFlinging(true)

        // Immediately after sampling during fling -> throttled
        assertFalse(guard.shouldResampleBackdrop(1_000_000_000L + 8_000_000L))
        assertFalse(guard.shouldResampleBackdrop(1_000_000_000L + 16_000_000L))

        // Once 33.33ms elapses -> permitted again
        assertTrue(guard.shouldResampleBackdrop(1_000_000_000L + interval))
        assertFalse(guard.shouldResampleBackdrop(1_000_000_000L + interval + 10_000_000L))

        // Ending fling immediately restores full-rate sampling
        guard.setFlinging(false)
        assertTrue(guard.shouldResampleBackdrop(1_000_000_000L + interval + 11_000_000L))
    }

    @Test
    fun sustainedSlowFramesDegradeAndFastFramesRecover() {
        val guard = LiquidGlassThrottleGuard()
        repeat(LiquidGlassThrottleGuard.SLOW_FRAMES_TO_DEGRADE - 1) {
            guard.recordFrameDurationNanos(25_000_000L)
        }
        assertFalse(guard.isFrameBudgetDegraded)

        guard.recordFrameDurationNanos(25_000_000L)
        assertTrue(guard.isFrameBudgetDegraded)
        assertEquals(
            GlassMaterialStyle.FROSTED,
            guard.resolveEffectiveStyle(GlassMaterialStyle.REGULAR, reduceTransparency = false, powerSaveMode = false)
        )

        repeat(LiquidGlassThrottleGuard.FAST_FRAMES_TO_RECOVER) {
            guard.recordFrameDurationNanos(8_000_000L)
        }
        assertFalse(guard.isFrameBudgetDegraded)
        assertEquals(
            GlassMaterialStyle.REGULAR,
            guard.resolveEffectiveStyle(GlassMaterialStyle.REGULAR, reduceTransparency = false, powerSaveMode = false)
        )
    }
}
