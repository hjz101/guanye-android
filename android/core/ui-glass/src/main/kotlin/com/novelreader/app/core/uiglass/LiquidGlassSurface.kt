package com.novelreader.app.core.uiglass

import android.app.ActivityManager
import android.content.Context
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.GlassMaterialStyle
import com.novelreader.app.core.theme.LocalAppSkinPalette
import kotlin.math.max
import kotlin.math.min

/**
 * Standard iOS-aligned Capsule pill shape (`RoundedCornerShape(percent = 50)`).
 */
val CapsuleShape: Shape = RoundedCornerShape(percent = 50)

/**
 * Optional override for system Reduce Transparency (e.g., accessibility setting or test harness).
 * `null` queries Android system heuristics (Power Saver / animator scale / low-RAM).
 */
val LocalReduceTransparency = compositionLocalOf<Boolean?> { null }

/**
 * Shared performance/fling throttle guard so scrollable feeds can inform floating Liquid Glass
 * surfaces when a high-velocity fling is active (throttling backdrop resampling to <= 30Hz while
 * keeping foreground UI at 60/120Hz).
 */
val LocalLiquidGlassThrottleGuard = compositionLocalOf { LiquidGlassThrottleGuard() }

/**
 * Pure, unit-testable performance & accessibility guard for Android 13+ AGSL Liquid Glass.
 *
 * Enforces the architecture guardrails:
 * 1. Respects Reduce Transparency -> degrades immediately to [GlassMaterialStyle.SOLID].
 * 2. Respects Power Saver mode -> degrades AGSL refraction ([GlassMaterialStyle.REGULAR] /
 *    [GlassMaterialStyle.CLEAR]) to lightweight [GlassMaterialStyle.FROSTED].
 * 3. During high-velocity fling, throttles backdrop resampling to <= 30Hz (~33.3ms) so 60/120Hz
 *    scrolling stays silky smooth.
 * 4. If sustained slow frames are reported (>= 6 consecutive frames > 20ms), smoothly degrades
 *    AGSL refraction to [GlassMaterialStyle.FROSTED] and recovers after >= 30 fast frames.
 */
@Stable
class LiquidGlassThrottleGuard(
    private val flingSampleIntervalNanos: Long = FLING_SAMPLE_INTERVAL_NS,
    private val slowFrameThresholdNanos: Long = SLOW_FRAME_THRESHOLD_NS,
    private val fastFrameThresholdNanos: Long = FAST_FRAME_THRESHOLD_NS,
    private val slowFramesToDegrade: Int = SLOW_FRAMES_TO_DEGRADE,
    private val fastFramesToRecover: Int = FAST_FRAMES_TO_RECOVER
) {
    private var _isFlinging by mutableStateOf(false)
    val isFlinging: Boolean
        get() = _isFlinging

    var isFrameBudgetDegraded by mutableStateOf(false)
        private set

    private var lastBackdropSampleNanos by mutableLongStateOf(0L)
    private var consecutiveSlowFrames by mutableIntStateOf(0)
    private var consecutiveFastFrames by mutableIntStateOf(0)

    fun setFlinging(flinging: Boolean) {
        _isFlinging = flinging
    }

    /**
     * Records a measured UI frame duration and updates the automatic degradation state.
     */
    fun recordFrameDurationNanos(durationNanos: Long) {
        if (durationNanos > slowFrameThresholdNanos) {
            consecutiveSlowFrames += 1
            consecutiveFastFrames = 0
            if (consecutiveSlowFrames >= slowFramesToDegrade) {
                isFrameBudgetDegraded = true
            }
        } else if (durationNanos <= fastFrameThresholdNanos) {
            consecutiveFastFrames += 1
            consecutiveSlowFrames = 0
            if (isFrameBudgetDegraded && consecutiveFastFrames >= fastFramesToRecover) {
                isFrameBudgetDegraded = false
            }
        } else {
            consecutiveSlowFrames = 0
            consecutiveFastFrames = 0
        }
    }

    /**
     * Returns `true` when the backdrop blur/refraction pass is permitted to resample at [nowNanos].
     * Always `true` when not flinging; throttled to <= 30Hz while flinging.
     */
    fun shouldResampleBackdrop(nowNanos: Long): Boolean {
        if (!isFlinging) {
            lastBackdropSampleNanos = nowNanos
            return true
        }
        val elapsed = nowNanos - lastBackdropSampleNanos
        if (lastBackdropSampleNanos == 0L || elapsed >= flingSampleIntervalNanos || elapsed < 0L) {
            lastBackdropSampleNanos = nowNanos
            return true
        }
        return false
    }

    /**
     * Resolves the effective [GlassMaterialStyle] honoring accessibility, power-saver, and frame budget.
     */
    fun resolveEffectiveStyle(
        requested: GlassMaterialStyle,
        reduceTransparency: Boolean,
        powerSaveMode: Boolean
    ): GlassMaterialStyle {
        if (reduceTransparency || requested == GlassMaterialStyle.SOLID) {
            return GlassMaterialStyle.SOLID
        }
        if ((powerSaveMode || isFrameBudgetDegraded) &&
            (requested == GlassMaterialStyle.REGULAR || requested == GlassMaterialStyle.CLEAR)
        ) {
            return GlassMaterialStyle.FROSTED
        }
        return requested
    }

    fun reset() {
        _isFlinging = false
        isFrameBudgetDegraded = false
        lastBackdropSampleNanos = 0L
        consecutiveSlowFrames = 0
        consecutiveFastFrames = 0
    }

    companion object {
        const val FLING_SAMPLE_INTERVAL_NS: Long = 33_333_333L // 30Hz during high-speed fling
        const val SLOW_FRAME_THRESHOLD_NS: Long = 20_000_000L  // > 20ms (< 50fps)
        const val FAST_FRAME_THRESHOLD_NS: Long = 14_000_000L  // <= 14ms (> 70fps)
        const val SLOW_FRAMES_TO_DEGRADE: Int = 6
        const val FAST_FRAMES_TO_RECOVER: Int = 30
    }
}

/**
 * Android 13+ AGSL shaders powering Liquid Glass optical refraction, Fresnel specular rim,
 * subtle chromatic edge dispersion, and tint blending.
 */
object LiquidGlassShaders {
    /**
     * Surface-level AGSL RuntimeShader rendered via `ShaderBrush` into any clipped [Shape] outline.
     * Computes rounded-rectangle SDF surface normals for authentic curved-lens refraction bands,
     * upper-arc Fresnel specular gleam, subtle RGB chromatic rim dispersion, and theme tint fusion.
     */
    const val SURFACE_OPTICS_AGSL: String = """
        uniform float2 resolution;
        uniform float cornerRadius;
        uniform float4 baseColor;
        uniform float4 tintColor;
        uniform float4 highlightColor;
        uniform float refractionStrength;
        uniform float specularIntensity;
        uniform float isDark;
        uniform float isPressed;

        float sdRoundedBox(float2 p, float2 b, float r) {
            float2 q = abs(p) - b + float2(r, r);
            return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
        }

        half4 main(float2 fragCoord) {
            float2 size = max(resolution, float2(1.0, 1.0));
            float2 halfSize = size * 0.5;
            float2 p = fragCoord - halfSize;
            float r = clamp(cornerRadius, 0.0, min(halfSize.x, halfSize.y));

            float dist = sdRoundedBox(p, halfSize, r);
            // Distance inside boundary in pixels (0 at edge, positive moving inward)
            float edgeDepth = max(-dist, 0.0);

            // Analytical approximate inward normal via finite differences on SDF
            float eps = 1.25;
            float dx = sdRoundedBox(p + float2(eps, 0.0), halfSize, r)
                     - sdRoundedBox(p - float2(eps, 0.0), halfSize, r);
            float dy = sdRoundedBox(p + float2(0.0, eps), halfSize, r)
                     - sdRoundedBox(p - float2(0.0, eps), halfSize, r);
            float2 grad = float2(dx, dy);
            float gLen = length(grad);
            float2 normal = (gLen > 0.0001) ? (grad / gLen) : float2(0.0, -1.0);

            // Curved liquid lens refraction band hugging the perimeter
            float rimWidth = clamp(min(size.x, size.y) * 0.24, 6.0, 26.0);
            float edgeFactor = clamp(1.0 - (edgeDepth / rimWidth), 0.0, 1.0);
            float fresnel = edgeFactor * edgeFactor * edgeFactor;

            // Directional top-left key light + soft bottom-right bounce caustic
            float2 keyLight = normalize(float2(-0.32, -0.95));
            float2 bounceLight = normalize(float2(0.28, 0.96));
            float topGleam = clamp(dot(normal, keyLight), 0.0, 1.0);
            float bottomBounce = clamp(dot(normal, bounceLight), 0.0, 1.0);

            // Vertical luminous gradient simulating bent ambient light across curved glass
            float vNorm = clamp(fragCoord.y / size.y, 0.0, 1.0);
            float lensBend = (1.0 - vNorm) * 0.14 * refractionStrength;

            // Subtle chromatic edge dispersion along perimeter normal (prismatic R/G/B phase shift)
            float chromaBand = exp(-((edgeDepth - 1.6) * (edgeDepth - 1.6)) / 3.2) * refractionStrength;
            float chromaPhase = dot(normal, float2(0.75, -0.66));
            float3 chromaShift = float3(
                chromaPhase * 0.055,
                0.0,
                -chromaPhase * 0.055
            ) * chromaBand;

            // Base translucent body + optional tint blend
            float3 bodyRgb = mix(baseColor.rgb, tintColor.rgb, clamp(tintColor.a * 0.72, 0.0, 0.85));
            float bodyAlpha = clamp(baseColor.a + tintColor.a * 0.35, 0.08, 0.96);

            // Add internal caustic luminescence + Fresnel rim + chromatic edge
            float pressBoost = isPressed * 0.08;
            float specularScale = specularIntensity * (isDark > 0.5 ? 0.78 : 1.12);
            float rimSpec = fresnel * (0.28 + 0.72 * topGleam + 0.26 * bottomBounce) * specularScale;
            float innerEdgeLine = exp(-((edgeDepth - 0.75) * (edgeDepth - 0.75)) / 0.85)
                                * (0.35 + 0.65 * topGleam)
                                * specularScale;

            float3 outRgb = bodyRgb
                + highlightColor.rgb * (lensBend + rimSpec * 0.65 + innerEdgeLine * 0.55 + pressBoost)
                + chromaShift;

            float outAlpha = clamp(bodyAlpha + rimSpec * 0.28 + innerEdgeLine * 0.32 + pressBoost * 0.5, 0.0, 1.0);
            outRgb = clamp(outRgb, 0.0, 1.0);
            return half4(outRgb * outAlpha, outAlpha);
        }
    """

    /**
     * Backdrop-sampling AGSL RuntimeShader designed to be chained on top of
     * `RenderEffect.createBlurEffect(...)` via `RenderEffect.createRuntimeShaderEffect(...)`.
     * Refracts the underlying blurred `backdrop` shader with radial lens displacement, subtle
     * RGB chromatic dispersion near edges, Fresnel specular rim, and theme tint fusion.
     */
    const val BACKDROP_REFRACTION_AGSL: String = """
        uniform shader backdrop;
        uniform float2 resolution;
        uniform float cornerRadius;
        uniform float4 tintColor;
        uniform float4 highlightColor;
        uniform float refractionStrength;
        uniform float specularIntensity;

        float sdRoundedBox(float2 p, float2 b, float r) {
            float2 q = abs(p) - b + float2(r, r);
            return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
        }

        half4 main(float2 fragCoord) {
            float2 size = max(resolution, float2(1.0, 1.0));
            float2 halfSize = size * 0.5;
            float2 p = fragCoord - halfSize;
            float r = clamp(cornerRadius, 0.0, min(halfSize.x, halfSize.y));

            float dist = sdRoundedBox(p, halfSize, r);
            float edgeDepth = max(-dist, 0.0);

            float eps = 1.5;
            float dx = sdRoundedBox(p + float2(eps, 0.0), halfSize, r)
                     - sdRoundedBox(p - float2(eps, 0.0), halfSize, r);
            float dy = sdRoundedBox(p + float2(0.0, eps), halfSize, r)
                     - sdRoundedBox(p - float2(0.0, eps), halfSize, r);
            float2 grad = float2(dx, dy);
            float gLen = length(grad);
            float2 normal = (gLen > 0.0001) ? (grad / gLen) : float2(0.0, -1.0);

            float rimWidth = clamp(min(size.x, size.y) * 0.25, 8.0, 28.0);
            float edgeFactor = clamp(1.0 - (edgeDepth / rimWidth), 0.0, 1.0);
            float lensCurve = edgeFactor * edgeFactor;

            // Chromatic RGB refraction offsets along curved perimeter normal
            float baseShift = lensCurve * 7.5 * refractionStrength;
            float chromaSpread = lensCurve * 1.8 * refractionStrength;

            float2 sampleG = clamp(fragCoord - normal * baseShift, float2(0.0), size);
            float2 sampleR = clamp(fragCoord - normal * (baseShift + chromaSpread), float2(0.0), size);
            float2 sampleB = clamp(fragCoord - normal * (baseShift - chromaSpread), float2(0.0), size);

            half4 cG = backdrop.eval(sampleG);
            half4 cR = backdrop.eval(sampleR);
            half4 cB = backdrop.eval(sampleB);
            float3 refracted = float3(float(cR.r), float(cG.g), float(cB.b));

            // Blend theme tint + Fresnel top-arc highlight
            float3 tinted = mix(refracted, tintColor.rgb, clamp(tintColor.a, 0.0, 0.85));
            float topLight = clamp(dot(normal, normalize(float2(-0.3, -0.95))), 0.0, 1.0);
            float fresnel = lensCurve * edgeFactor * (0.30 + 0.70 * topLight) * specularIntensity;

            float3 outRgb = clamp(tinted + highlightColor.rgb * fresnel * 0.55, 0.0, 1.0);
            return half4(outRgb, cG.a);
        }
    """

    /**
     * Creates a chained Android 13+ [RenderEffect] combining Gaussian backdrop blur
     * (`RenderEffect.createBlurEffect`) with AGSL liquid refraction + chromatic dispersion
     * (`RenderEffect.createRuntimeShaderEffect`).
     */
    fun createBackdropRenderEffect(
        widthPx: Float,
        heightPx: Float,
        cornerRadiusPx: Float,
        blurRadiusPx: Float,
        tintColor: Color,
        highlightColor: Color,
        refractionStrength: Float,
        specularIntensity: Float
    ): RenderEffect {
        val safeBlur = blurRadiusPx.coerceAtLeast(1f)
        val blurEffect = RenderEffect.createBlurEffect(safeBlur, safeBlur, Shader.TileMode.CLAMP)
        if (refractionStrength <= 0.01f || widthPx <= 1f || heightPx <= 1f) {
            return blurEffect
        }
        val shader = RuntimeShader(BACKDROP_REFRACTION_AGSL).apply {
            setFloatUniform("resolution", widthPx, heightPx)
            setFloatUniform("cornerRadius", cornerRadiusPx.coerceAtLeast(0f))
            setFloatUniform("tintColor", tintColor.red, tintColor.green, tintColor.blue, tintColor.alpha)
            setFloatUniform(
                "highlightColor",
                highlightColor.red,
                highlightColor.green,
                highlightColor.blue,
                highlightColor.alpha
            )
            setFloatUniform("refractionStrength", refractionStrength.coerceIn(0f, 1.5f))
            setFloatUniform("specularIntensity", specularIntensity.coerceIn(0f, 1.5f))
        }
        val refractionEffect = RenderEffect.createRuntimeShaderEffect(shader, "backdrop")
        return RenderEffect.createChainEffect(refractionEffect, blurEffect)
    }
}

/**
 * Resolves the optional glass tint color matching `LiquidGlassSurface.swift`:
 * `tintOverride` wins; otherwise uses `palette.glassTintColor ?: palette.accent` scaled by
 * `palette.glassTintOpacity` when `> 0.01f`.
 */
internal fun resolveGlassTint(palette: AppSkinPalette, tintOverride: Color?): Color? {
    if (tintOverride != null) return tintOverride
    if (palette.glassTintOpacity <= 0.01f) return null
    val base = palette.glassTintColor ?: palette.accent
    return base.copy(alpha = palette.glassTintOpacity.coerceIn(0f, 1f))
}

/**
 * Derives a high-luminance specular rim color strictly from [AppSkinPalette] (zero hardcoded colors).
 */
internal fun resolveSpecularHighlightColor(palette: AppSkinPalette): Color =
    if (palette.isDarkAppearance) palette.inkPrimary else palette.cardElevated

/**
 * Queries Android system Reduce Transparency / Power Saver signals safely.
 */
@Composable
private fun rememberSystemGlassEnvironment(): Pair<Boolean, Boolean> {
    val context = LocalContext.current
    val overrideReduce = LocalReduceTransparency.current
    return remember(context, overrideReduce) {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isPowerSave = powerManager?.isPowerSaveMode == true

        val systemReduceTransparency = overrideReduce ?: run {
            val animatorScale = runCatching {
                Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            }.getOrDefault(1f)
            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val isLowRam = activityManager?.isLowRamDevice == true
            animatorScale == 0f || isLowRam
        }
        systemReduceTransparency to isPowerSave
    }
}

/**
 * Applies a real Android 13+ AGSL Liquid Glass surface (`REGULAR`, `CLEAR`, `FROSTED`, or `SOLID`)
 * honoring [AppSkinPalette], optional [tintOverride], system Reduce Transparency / Power Saver,
 * and [LiquidGlassThrottleGuard] fling protection.
 *
 * Foreground child content drawn on top stays razor-sharp (never blurred).
 */
fun Modifier.liquidGlassSurface(
    palette: AppSkinPalette,
    shape: Shape = CapsuleShape,
    interactive: Boolean = false,
    tintOverride: Color? = null,
    isPressed: Boolean = false
): Modifier = composed {
    val (reduceTransparency, powerSaveMode) = rememberSystemGlassEnvironment()
    val throttleGuard = LocalLiquidGlassThrottleGuard.current
    val effectiveStyle = throttleGuard.resolveEffectiveStyle(
        requested = palette.glassMaterialStyle,
        reduceTransparency = reduceTransparency,
        powerSaveMode = powerSaveMode
    )
    val resolvedTint = resolveGlassTint(palette, tintOverride)
    val specularColor = resolveSpecularHighlightColor(palette)
    val shadowColor = palette.shelfShadow

    when (effectiveStyle) {
        GlassMaterialStyle.SOLID -> {
            val borderWidth = max(0.5f, palette.cardBorderWidth.value).dp
            this
                .shadow(
                    elevation = 6.dp,
                    shape = shape,
                    ambientColor = shadowColor.copy(alpha = 0.45f),
                    spotColor = shadowColor.copy(alpha = 0.45f)
                )
                .clip(shape)
                .background(palette.cardSurface, shape)
                .border(borderWidth, palette.cardBorder, shape)
        }

        GlassMaterialStyle.FROSTED -> {
            val fillTint = resolvedTint ?: palette.cardSurface.copy(alpha = 0.72f)
            val rimAlpha = if (palette.isDarkAppearance) 0.18f else 0.75f
            this
                .shadow(
                    elevation = 8.dp,
                    shape = shape,
                    ambientColor = shadowColor.copy(alpha = 0.55f),
                    spotColor = shadowColor.copy(alpha = 0.55f)
                )
                .clip(shape)
                .drawWithCache {
                    val outline = shape.createOutline(size, layoutDirection, this)
                    val topSheenBrush = Brush.verticalGradient(
                        colors = listOf(
                            specularColor.copy(alpha = if (palette.isDarkAppearance) 0.10f else 0.28f),
                            specularColor.copy(alpha = 0f)
                        )
                    )
                    onDrawBehind {
                        drawOutline(outline = outline, color = palette.cardSurface.copy(alpha = 0.42f))
                        drawOutline(outline = outline, color = fillTint)
                        drawOutline(outline = outline, brush = topSheenBrush)
                    }
                }
                .border(0.75.dp, specularColor.copy(alpha = rimAlpha), shape)
        }

        GlassMaterialStyle.REGULAR,
        GlassMaterialStyle.CLEAR -> {
            val isClear = effectiveStyle == GlassMaterialStyle.CLEAR
            val refractionStrength = if (isClear) 0.74f else 1.0f
            val baseAlpha = when {
                isClear && palette.isDarkAppearance -> 0.42f
                isClear -> 0.50f
                palette.isDarkAppearance -> 0.62f
                else -> 0.68f
            }
            val baseSurface = palette.cardSurface.copy(alpha = baseAlpha)
            val tintUniform = resolvedTint ?: palette.cardSurface.copy(alpha = 0f)
            val specIntensity = if (palette.specularHighlightEnabled) {
                palette.specularRimIntensity.coerceIn(0.12f, 1.0f)
            } else {
                0f
            }
            val interactivePressAmount = if (interactive && isPressed) 1f else 0f

            val shader = remember { RuntimeShader(LiquidGlassShaders.SURFACE_OPTICS_AGSL) }
            val shaderBrush = remember(shader) { ShaderBrush(shader) }
            val uniformsInitialized = remember(shader) { BooleanArray(1) }

            this
                .shadow(
                    elevation = if (isClear) 8.dp else 10.dp,
                    shape = shape,
                    ambientColor = shadowColor.copy(alpha = if (isClear) 0.36f else 0.48f),
                    spotColor = shadowColor.copy(alpha = if (isClear) 0.36f else 0.48f)
                )
                .clip(shape)
                .drawWithCache {
                    val outline = shape.createOutline(size, layoutDirection, this)
                    val cornerRadiusPx = extractCornerRadiusPx(outline, size)
                    val shouldUpdateUniforms = !uniformsInitialized[0] ||
                        throttleGuard.shouldResampleBackdrop(System.nanoTime())

                    if (shouldUpdateUniforms) {
                        uniformsInitialized[0] = true
                        shader.setFloatUniform("resolution", max(1f, size.width), max(1f, size.height))
                        shader.setFloatUniform("cornerRadius", cornerRadiusPx)
                        shader.setFloatUniform(
                            "baseColor",
                            baseSurface.red,
                            baseSurface.green,
                            baseSurface.blue,
                            baseSurface.alpha
                        )
                        shader.setFloatUniform(
                            "tintColor",
                            tintUniform.red,
                            tintUniform.green,
                            tintUniform.blue,
                            tintUniform.alpha
                        )
                        shader.setFloatUniform(
                            "highlightColor",
                            specularColor.red,
                            specularColor.green,
                            specularColor.blue,
                            specularColor.alpha
                        )
                        shader.setFloatUniform("refractionStrength", refractionStrength)
                        shader.setFloatUniform("specularIntensity", specIntensity)
                        shader.setFloatUniform("isDark", if (palette.isDarkAppearance) 1f else 0f)
                        shader.setFloatUniform("isPressed", interactivePressAmount)
                    }

                    val rimTopAlpha = if (palette.isDarkAppearance) {
                        (specIntensity * 0.78f).coerceIn(0.14f, 0.45f)
                    } else {
                        (specIntensity * 1.45f).coerceIn(0.28f, 0.80f)
                    }
                    val rimBrush = Brush.verticalGradient(
                        colors = listOf(
                            specularColor.copy(alpha = rimTopAlpha),
                            specularColor.copy(alpha = rimTopAlpha * 0.22f),
                            specularColor.copy(alpha = rimTopAlpha * 0.35f)
                        )
                    )
                    val strokePx = 0.75.dp.toPx()

                    onDrawWithContent {
                        drawOutline(outline = outline, brush = shaderBrush)
                        drawContent()
                        if (palette.specularHighlightEnabled) {
                            drawOutline(
                                outline = outline,
                                brush = rimBrush,
                                style = Stroke(width = strokePx)
                            )
                        }
                    }
                }
        }
    }
}

/**
 * Applies an Android 13+ [RenderEffect] backdrop blur + optional AGSL refraction pipeline to a
 * background/wallpaper layer (respects Reduce Transparency, Power Saver, and fling throttling).
 */
fun Modifier.liquidGlassBackdrop(
    palette: AppSkinPalette,
    blurRadius: Dp = 18.dp,
    cornerRadius: Dp = 0.dp,
    refractionStrength: Float = 0.65f,
    tintOverride: Color? = null
): Modifier = composed {
    val (reduceTransparency, powerSaveMode) = rememberSystemGlassEnvironment()
    val throttleGuard = LocalLiquidGlassThrottleGuard.current
    val effectiveStyle = throttleGuard.resolveEffectiveStyle(
        requested = palette.glassMaterialStyle,
        reduceTransparency = reduceTransparency,
        powerSaveMode = powerSaveMode
    )
    if (effectiveStyle == GlassMaterialStyle.SOLID || blurRadius <= 0.dp) {
        return@composed this
    }
    val density = LocalDensity.current
    val blurPx = with(density) { blurRadius.toPx() }
    val cornerPx = with(density) { cornerRadius.toPx() }
    val resolvedTint = resolveGlassTint(palette, tintOverride) ?: palette.cardSurface.copy(alpha = 0f)
    val specularColor = resolveSpecularHighlightColor(palette)
    val effectiveRefraction = when (effectiveStyle) {
        GlassMaterialStyle.REGULAR -> refractionStrength
        GlassMaterialStyle.CLEAR -> refractionStrength * 0.72f
        GlassMaterialStyle.FROSTED,
        GlassMaterialStyle.SOLID -> 0f
    }

    val effectInitialized = remember { BooleanArray(1) }
    this.graphicsLayer {
        val shouldApply = !effectInitialized[0] || throttleGuard.shouldResampleBackdrop(System.nanoTime())
        if (size.width > 1f && size.height > 1f && shouldApply) {
            effectInitialized[0] = true
            renderEffect = LiquidGlassShaders.createBackdropRenderEffect(
                widthPx = size.width,
                heightPx = size.height,
                cornerRadiusPx = cornerPx,
                blurRadiusPx = blurPx,
                tintColor = resolvedTint,
                highlightColor = specularColor,
                refractionStrength = effectiveRefraction,
                specularIntensity = if (palette.specularHighlightEnabled) palette.specularRimIntensity else 0f
            ).asComposeRenderEffect()
        }
    }
}

private fun extractCornerRadiusPx(outline: Outline, size: Size): Float = when (outline) {
    is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x
    is Outline.Rectangle -> 0f
    is Outline.Generic -> min(size.width, size.height) * 0.5f
}

/**
 * Tactile circular Liquid Glass button with guaranteed >= 44x44dp hit target.
 * 1:1 port of iOS `LiquidGlassIconOrb`.
 */
@Composable
fun LiquidGlassIconOrb(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current,
    size: Dp = 44.dp,
    tint: Color? = null,
    contentDescription: String? = null,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val effectiveSize = size.coerceAtLeast(44.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.94f else 1f,
        animationSpec = tween(durationMillis = 140),
        label = "LiquidGlassIconOrbScale"
    )

    Box(
        modifier = modifier
            .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
            .size(effectiveSize)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .liquidGlassSurface(
                palette = palette,
                shape = CircleShape,
                interactive = true,
                tintOverride = tint,
                isPressed = isPressed
            )
            .semantics {
                role = Role.Button
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides palette.inkPrimary) {
            content()
        }
    }
}

/**
 * High-contrast primary action pill styled for native clarity (`>= 44dp` height).
 * 1:1 port of iOS `LiquidGlassProminentButtonStyle`.
 */
@Composable
fun LiquidGlassProminentButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current,
    enabled: Boolean = true,
    contentDescription: String? = null,
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.97f else 1f,
        animationSpec = tween(durationMillis = 140),
        label = "ProminentButtonScale"
    )
    val pressAlpha by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.88f else 1f,
        animationSpec = tween(durationMillis = 140),
        label = "ProminentButtonAlpha"
    )

    Row(
        modifier = modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) pressAlpha else 0.45f
            }
            .clip(CapsuleShape)
            .background(palette.primaryButtonBg, CapsuleShape)
            .semantics {
                role = Role.Button
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompositionLocalProvider(LocalContentColor provides palette.primaryButtonFg) {
            ProvideTextStyle(
                value = TextStyle(
                    color = palette.primaryButtonFg,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            ) {
                content()
            }
        }
    }
}

/**
 * Secondary interactive Liquid Glass pill button (`>= 44dp` height).
 * 1:1 port of iOS `LiquidGlassCapsuleButtonStyle`.
 */
@Composable
fun LiquidGlassCapsuleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current,
    tint: Color? = null,
    enabled: Boolean = true,
    contentDescription: String? = null,
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.97f else 1f,
        animationSpec = tween(durationMillis = 140),
        label = "CapsuleButtonScale"
    )

    Row(
        modifier = modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .liquidGlassSurface(
                palette = palette,
                shape = CapsuleShape,
                interactive = true,
                tintOverride = tint,
                isPressed = isPressed
            )
            .semantics {
                role = Role.Button
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompositionLocalProvider(LocalContentColor provides palette.inkPrimary) {
            ProvideTextStyle(
                value = TextStyle(
                    color = palette.inkPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            ) {
                content()
            }
        }
    }
}

/**
 * Clean grouped page canvas (`palette.groupedCanvas` on spotless solid themes, or blurred custom
 * wallpaper + contrast-protected scrim when `palette.hasCustomWallpaper` is true).
 * 1:1 port of iOS `groupedStudyCanvas(_:)`.
 */
@Composable
fun GroupedStudyCanvas(
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current,
    wallpaperContent: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = if (palette.hasCustomWallpaper) {
                        listOf(palette.canvasTop, palette.canvasBottom)
                    } else {
                        listOf(palette.groupedCanvas, palette.groupedCanvas)
                    }
                )
            )
    ) {
        if (palette.hasCustomWallpaper && wallpaperContent != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .liquidGlassBackdrop(
                        palette = palette,
                        blurRadius = palette.backgroundBlur,
                        refractionStrength = 0f
                    )
            ) {
                wallpaperContent()
            }
            if (palette.backgroundOverlayOpacity > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            palette.canvasTop.copy(
                                alpha = palette.backgroundOverlayOpacity.coerceIn(0f, 0.95f)
                            )
                        )
                )
            }
        }
        CompositionLocalProvider(LocalContentColor provides palette.inkPrimary) {
            content()
        }
    }
}

/**
 * Clean InsetGrouped-style container card that stays crisp and borderless on spotless solid canvas
 * while applying contrast-protected Liquid Glass + Fresnel top rim whenever a custom wallpaper
 * is active (matching iOS `studyCard(_:cornerRadius:elevated:)`).
 */
@Composable
fun GroupedStudyCard(
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current,
    cornerRadius: Dp = 20.dp,
    elevated: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val scaledRadius = palette.scaledCornerRadius(cornerRadius)
    val shape = RoundedCornerShape(scaledRadius)
    val surfaceBase = if (elevated) palette.cardElevated else palette.cardSurface
    val clampedOpacity = palette.cardOpacity.coerceIn(0f, 1f)
    val specularColor = resolveSpecularHighlightColor(palette)

    val cardModifier = if (palette.hasCustomWallpaper && palette.glassMaterialStyle != GlassMaterialStyle.SOLID) {
        val useCrystalClearNoBlur =
            palette.glassMaterialStyle == GlassMaterialStyle.CLEAR && clampedOpacity < 0.45f

        if (useCrystalClearNoBlur) {
            val crystalBackingAlpha =
                if (clampedOpacity <= 0.06f) 0f else (clampedOpacity - 0.06f) * 0.50f
            Modifier
                .clip(shape)
                .then(
                    if (crystalBackingAlpha > 0.004f) {
                        Modifier.background(surfaceBase.copy(alpha = crystalBackingAlpha), shape)
                    } else {
                        Modifier
                    }
                )
        } else {
            val normalizedOpacity = ((clampedOpacity - 0.45f) / 0.55f).coerceIn(0f, 1f)
            val glassBackingAlpha = when (palette.glassMaterialStyle) {
                GlassMaterialStyle.CLEAR -> normalizedOpacity * 0.56f
                GlassMaterialStyle.REGULAR -> clampedOpacity * 0.72f
                GlassMaterialStyle.FROSTED -> 0.08f + clampedOpacity * 0.76f
                GlassMaterialStyle.SOLID -> clampedOpacity
            }
            val glassTintOverride = if (palette.glassMaterialStyle == GlassMaterialStyle.FROSTED) {
                surfaceBase.copy(alpha = glassBackingAlpha)
            } else {
                null
            }
            Modifier
                .liquidGlassSurface(
                    palette = palette,
                    shape = shape,
                    interactive = false,
                    tintOverride = glassTintOverride
                )
                .then(
                    if (palette.glassMaterialStyle != GlassMaterialStyle.FROSTED && glassBackingAlpha > 0.005f) {
                        Modifier.background(surfaceBase.copy(alpha = glassBackingAlpha * 0.45f), shape)
                    } else {
                        Modifier
                    }
                )
        }
    } else {
        Modifier
            .clip(shape)
            .background(surfaceBase.copy(alpha = clampedOpacity), shape)
            .then(
                if (palette.cardBorderWidth > 0.dp) {
                    Modifier.border(palette.cardBorderWidth, palette.cardBorder, shape)
                } else {
                    Modifier
                }
            )
    }

    val specularBorderModifier =
        if (palette.specularHighlightEnabled && palette.hasCustomWallpaper && palette.glassMaterialStyle != GlassMaterialStyle.SOLID) {
            val topAlpha = if (palette.isDarkAppearance) {
                palette.specularRimIntensity * 0.72f
            } else {
                min(palette.specularRimIntensity * 1.45f, 0.60f)
            }
            Modifier.border(
                width = 0.75.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        specularColor.copy(alpha = topAlpha),
                        specularColor.copy(alpha = topAlpha * 0.15f),
                        specularColor.copy(alpha = 0f)
                    )
                ),
                shape = shape
            )
        } else {
            Modifier
        }

    Box(
        modifier = modifier
            .then(cardModifier)
            .then(specularBorderModifier)
    ) {
        CompositionLocalProvider(LocalContentColor provides palette.inkPrimary) {
            content()
        }
    }
}

/**
 * Lightweight non-glass card surface for tall/dynamically growing lazy lists & grids (1:1 port of
 * iOS v0.3.22 `lightweightStudySurface` in `StudyComponents.swift`, commits `dc2ab6e` + `774b3e4`):
 * preserves custom theme surface color, opacity, wallpaper translucency curve, corner radius,
 * border, and top specular rim while intentionally omitting AGSL `RuntimeShader` & `RenderEffect`
 * so 200+ item feeds stay 120Hz stall-free.
 */
fun Modifier.lightweightStudySurface(
    palette: AppSkinPalette,
    cornerRadius: Dp = 20.dp,
    elevated: Boolean = false
): Modifier {
    val scaledRadius = palette.scaledCornerRadius(cornerRadius)
    val shape = RoundedCornerShape(scaledRadius)
    val surfaceBase = if (elevated) palette.cardElevated else palette.cardSurface
    val clampedOpacity = palette.cardOpacity.coerceIn(0f, 1f)
    val isWallpaperGlass = palette.hasCustomWallpaper && palette.glassMaterialStyle != GlassMaterialStyle.SOLID
    val fillAlpha = when {
        !isWallpaperGlass -> clampedOpacity
        palette.glassMaterialStyle == GlassMaterialStyle.CLEAR && clampedOpacity < 0.45f ->
            if (clampedOpacity <= 0.06f) 0f else (clampedOpacity - 0.06f) * 0.50f
        else -> (clampedOpacity * 0.88f).coerceIn(0.18f, 0.94f)
    }
    val borderWidth = if (palette.cardBorderWidth > 0.dp) {
        palette.cardBorderWidth
    } else if (isWallpaperGlass) {
        0.5.dp
    } else {
        0.dp
    }
    val specularColor = resolveSpecularHighlightColor(palette)
    val topAlpha = if (palette.isDarkAppearance) {
        palette.specularRimIntensity * 0.72f
    } else {
        min(palette.specularRimIntensity * 1.45f, 0.60f)
    }

    return this
        .clip(shape)
        .then(
            if (fillAlpha > 0.004f) {
                Modifier.background(surfaceBase.copy(alpha = fillAlpha), shape)
            } else {
                Modifier
            }
        )
        .then(
            if (palette.specularHighlightEnabled && isWallpaperGlass) {
                Modifier.border(
                    width = 0.75.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            specularColor.copy(alpha = topAlpha),
                            specularColor.copy(alpha = topAlpha * 0.15f),
                            specularColor.copy(alpha = 0f)
                        )
                    ),
                    shape = shape
                )
            } else {
                Modifier
            }
        )
        .then(
            if (borderWidth > 0.dp) {
                Modifier.border(borderWidth, palette.cardBorder, shape)
            } else {
                Modifier
            }
        )
}

@Composable
fun LightweightStudyCard(
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current,
    cornerRadius: Dp = 20.dp,
    elevated: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.lightweightStudySurface(
            palette = palette,
            cornerRadius = cornerRadius,
            elevated = elevated
        )
    ) {
        CompositionLocalProvider(LocalContentColor provides palette.inkPrimary) {
            content()
        }
    }
}
