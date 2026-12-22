package com.novelreader.app.core.uiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.sqrt

class InkSpreadGeometryTest {

    @Test
    fun normalizedOriginFallsBackToNaturalReadingThumbSpots() {
        assertEquals(
            NormalizedPoint(0.82f, 0.62f),
            InkSpreadGeometry.normalizedOrigin(null, null, 400f, 800f, isForward = true)
        )
        assertEquals(
            NormalizedPoint(0.18f, 0.62f),
            InkSpreadGeometry.normalizedOrigin(null, null, 400f, 800f, isForward = false)
        )
        assertEquals(
            NormalizedPoint(0.82f, 0.62f),
            InkSpreadGeometry.normalizedOrigin(100f, 200f, 0f, 800f, isForward = true)
        )
    }

    @Test
    fun normalizedOriginClampsWithin004To096() {
        assertEquals(
            NormalizedPoint(0.04f, 0.96f),
            InkSpreadGeometry.normalizedOrigin(0f, 900f, 400f, 800f, isForward = true)
        )
        assertEquals(
            NormalizedPoint(0.50f, 0.25f),
            InkSpreadGeometry.normalizedOrigin(200f, 200f, 400f, 800f, isForward = true)
        )
    }

    @Test
    fun maxCornerDistanceMatchesAspectCorrectedHypot() {
        val origin = NormalizedPoint(0.82f, 0.62f)
        val aspect = 0.5f
        val expected = hypot((0.0 - 0.82) * aspect, 0.0 - 0.62).toFloat()
        assertEquals(expected, InkSpreadGeometry.maxCornerDistance(origin, aspect), 1e-5f)

        // Centered origin on square aspect has distance hypot(0.5, 0.5)
        val center = NormalizedPoint(0.5f, 0.5f)
        assertEquals(hypot(0.5, 0.5).toFloat(), InkSpreadGeometry.maxCornerDistance(center, 1.0f), 1e-5f)
    }

    @Test
    fun spreadProgressMatchesCapillaryBloomEquation() {
        assertEquals(0f, InkSpreadGeometry.spreadProgress(0f), 1e-6f)
        assertEquals(0f, InkSpreadGeometry.spreadProgress(-0.5f), 1e-6f)
        assertEquals(1f, InkSpreadGeometry.spreadProgress(1f), 1e-6f)
        assertEquals(1f, InkSpreadGeometry.spreadProgress(2.5f), 1e-6f)

        val p = 0.25f
        val expected = p * 0.62f + sqrt(p) * 0.38f
        assertEquals(expected, InkSpreadGeometry.spreadProgress(p), 1e-6f)
        // Immediate capillary bloom exceeds linear progress at small p
        assertTrue(InkSpreadGeometry.spreadProgress(0.05f) > 0.05f)
    }

    @Test
    fun effectiveRadiusMatchesIosFormula() {
        val maxR = 1.25f
        val feather = 0.068f
        val noiseAmp = 0.135f

        assertEquals(0f, InkSpreadGeometry.effectiveRadius(0f, maxR, feather, noiseAmp), 1e-6f)

        val expectedFull = maxR + feather + noiseAmp * 0.65f + 0.04f
        assertEquals(expectedFull, InkSpreadGeometry.effectiveRadius(1f, maxR, feather, noiseAmp), 1e-6f)

        val expectedHalf = expectedFull * InkSpreadGeometry.spreadProgress(0.5f)
        assertEquals(expectedHalf, InkSpreadGeometry.effectiveRadius(0.5f, maxR, feather, noiseAmp), 1e-6f)
    }

    @Test
    fun resolvedInkTintMatchesLightDarkBaseAndAccentBlend() {
        val lightBase = InkSpreadGeometry.resolvedInkTint(isDark = false, accentHex = null)
        assertEquals(0.11f, lightBase.r, 1e-5f)
        assertEquals(0.14f, lightBase.g, 1e-5f)
        assertEquals(0.18f, lightBase.b, 1e-5f)

        val darkBase = InkSpreadGeometry.resolvedInkTint(isDark = true, accentHex = null)
        assertEquals(0.56f, darkBase.r, 1e-5f)
        assertEquals(0.68f, darkBase.g, 1e-5f)
        assertEquals(0.82f, darkBase.b, 1e-5f)

        // Luminance threshold check (< 0.45 is dark)
        val fromDarkPaper = InkSpreadGeometry.resolvedInkTint(0.10f, 0.10f, 0.12f, accentHex = null)
        assertEquals(darkBase, fromDarkPaper)
        val fromLightPaper = InkSpreadGeometry.resolvedInkTint(0.96f, 0.94f, 0.89f, accentHex = null)
        assertEquals(lightBase, fromLightPaper)

        // Accent mix ratios: 0.24 on light, 0.34 on dark
        val blendedLight = InkSpreadGeometry.resolvedInkTint(isDark = false, accentHex = "#FF0000")
        assertEquals(0.11f * 0.76f + 1.0f * 0.24f, blendedLight.r, 1e-5f)
        assertEquals(0.14f * 0.76f, blendedLight.g, 1e-5f)
        assertEquals(0.18f * 0.76f, blendedLight.b, 1e-5f)

        val blendedDark = InkSpreadGeometry.resolvedInkTint(isDark = true, accentHex = "#00FF00")
        assertEquals(0.56f * 0.66f, blendedDark.r, 1e-5f)
        assertEquals(0.68f * 0.66f + 1.0f * 0.34f, blendedDark.g, 1e-5f)
        assertEquals(0.82f * 0.66f, blendedDark.b, 1e-5f)
    }

    @Test
    fun computeShaderParamsMatchesIosUniformEquations() {
        val params = InkSpreadGeometry.computeShaderParams(
            origin = NormalizedPoint(0.82f, 0.62f),
            progress = 0.5f,
            width = 400f,
            height = 800f,
            seed = 12.5f,
            intensity = 1.0f
        )
        assertEquals(0.5f, params.aspect, 1e-5f)
        assertEquals(0.068f, params.feather, 1e-5f)
        assertEquals(0.135f, params.noiseAmp, 1e-5f)
        assertEquals(0.62f, params.rimStrength, 1e-5f)

        // Clamped intensity bounds [0.3, 1.6]
        val clampedHigh = InkSpreadGeometry.computeShaderParams(
            origin = NormalizedPoint(0.5f, 0.5f),
            progress = 1.5f,
            width = 100f,
            height = 100f,
            seed = 0f,
            intensity = 5.0f
        )
        assertEquals(1.0f, clampedHigh.progress, 1e-5f)
        assertEquals(minOf(1.0f, 0.62f * 1.6f), clampedHigh.rimStrength, 1e-5f)
    }
}
