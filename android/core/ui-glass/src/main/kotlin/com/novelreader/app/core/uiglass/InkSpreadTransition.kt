package com.novelreader.app.core.uiglass

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Pure normalized UV coordinate in `[0, 1] x [0, 1]`.
 */
@Immutable
data class NormalizedPoint(val x: Float, val y: Float)

/**
 * Pure float-channel RGBA ink tint color (unit-testable without Android Color/UIColor runtime).
 */
@Immutable
data class InkTintRgba(
    val r: Float,
    val g: Float,
    val b: Float,
    val a: Float = 1f
) {
    fun toComposeColor(): Color = Color(
        red = r.coerceIn(0f, 1f),
        green = g.coerceIn(0f, 1f),
        blue = b.coerceIn(0f, 1f),
        alpha = a.coerceIn(0f, 1f)
    )
}

/**
 * Resolved shader uniforms matching iOS `InkSpreadUniforms` in `InkSpreadTransitionView.swift`.
 */
@Immutable
data class InkSpreadShaderParams(
    val origin: NormalizedPoint,
    val progress: Float,
    val aspect: Float,
    val feather: Float,
    val noiseAmp: Float,
    val seed: Float,
    val rimStrength: Float,
    val inkTint: InkTintRgba
)

/**
 * Pure geometry and tint helpers for the radial xuan-paper ink-spread page turn.
 * 1:1 port of iOS `InkSpreadGeometry` in `NovelReader/ReaderEngine/InkSpreadTransitionView.swift`.
 */
object InkSpreadGeometry {
    /**
     * Converts a tap/drag coordinate into a clamped `[0.04, 0.96]` normalized UV origin.
     * Falls back to a natural reading-thumb spot when triggered programmatically (e.g. volume keys).
     */
    fun normalizedOrigin(
        pointX: Float?,
        pointY: Float?,
        width: Float,
        height: Float,
        isForward: Boolean
    ): NormalizedPoint {
        if (pointX == null || pointY == null || width <= 1f || height <= 1f) {
            return if (isForward) NormalizedPoint(0.82f, 0.62f) else NormalizedPoint(0.18f, 0.62f)
        }
        val u = (pointX / width).coerceIn(0.04f, 0.96f)
        val v = (pointY / height).coerceIn(0.04f, 0.96f)
        return NormalizedPoint(u, v)
    }

    fun normalizedOrigin(
        point: Offset?,
        size: Size,
        isForward: Boolean
    ): NormalizedPoint = normalizedOrigin(
        pointX = point?.x,
        pointY = point?.y,
        width = size.width,
        height = size.height,
        isForward = isForward
    )

    /**
     * Aspect-corrected distance from [origin] to the farthest screen corner.
     */
    fun maxCornerDistance(origin: NormalizedPoint, aspect: Float): Float {
        val corners = arrayOf(
            NormalizedPoint(0f, 0f),
            NormalizedPoint(1f, 0f),
            NormalizedPoint(0f, 1f),
            NormalizedPoint(1f, 1f)
        )
        var maxDist = 0f
        for (corner in corners) {
            val dx = (corner.x - origin.x) * aspect
            val dy = corner.y - origin.y
            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (dist > maxDist) {
                maxDist = dist
            }
        }
        return maxDist
    }

    /**
     * Maps raw drag/animation progress `[0, 1]` to a capillary ink-bloom curve so the wavefront
     * blooms right under the finger on the first few points of drag (zero dead zone), while
     * remaining strictly `0` at `p == 0` and reaching full coverage at `p == 1`.
     */
    fun spreadProgress(rawProgress: Float): Float {
        val p = rawProgress.coerceIn(0f, 1f)
        return p * 0.62f + sqrt(p) * 0.38f
    }

    /**
     * Effective wavefront radius (in aspect-normalized UV space) matching `inkSpreadFragment`.
     */
    fun effectiveRadius(
        progress: Float,
        maxCornerDistance: Float,
        feather: Float,
        noiseAmp: Float
    ): Float {
        val spreadT = spreadProgress(progress)
        val endPad = feather + noiseAmp * 0.65f + 0.04f
        return (maxCornerDistance + endPad) * spreadT
    }

    /**
     * Resolves an atmospheric ink-wash tint (pine-soot ink on light paper, moonlit silver-indigo
     * mist on dark paper) gently harmonized with the active theme accent.
     */
    fun resolvedInkTint(
        paperR: Float,
        paperG: Float,
        paperB: Float,
        accentHex: String?
    ): InkTintRgba {
        val luminance = 0.299f * paperR + 0.587f * paperG + 0.114f * paperB
        return resolvedInkTint(isDark = luminance < 0.45f, accentHex = accentHex)
    }

    fun resolvedInkTint(paperColor: Color, accentHex: String?): InkTintRgba =
        resolvedInkTint(
            paperR = paperColor.red,
            paperG = paperColor.green,
            paperB = paperColor.blue,
            accentHex = accentHex
        )

    fun resolvedInkTint(isDark: Boolean, accentHex: String?): InkTintRgba {
        val base = if (isDark) {
            InkTintRgba(0.56f, 0.68f, 0.82f, 1.0f)
        } else {
            InkTintRgba(0.11f, 0.14f, 0.18f, 1.0f)
        }
        val accent = parseHexRgb(accentHex) ?: return base
        val mixRatio = if (isDark) 0.34f else 0.24f
        return InkTintRgba(
            r = base.r * (1f - mixRatio) + accent.r * mixRatio,
            g = base.g * (1f - mixRatio) + accent.g * mixRatio,
            b = base.b * (1f - mixRatio) + accent.b * mixRatio,
            a = 1.0f
        )
    }

    fun resolvedInkTint(palette: AppSkinPalette): InkTintRgba {
        val base = if (palette.isDarkAppearance) {
            InkTintRgba(0.56f, 0.68f, 0.82f, 1.0f)
        } else {
            InkTintRgba(0.11f, 0.14f, 0.18f, 1.0f)
        }
        val accent = palette.accent
        val mixRatio = if (palette.isDarkAppearance) 0.34f else 0.24f
        return InkTintRgba(
            r = base.r * (1f - mixRatio) + accent.red * mixRatio,
            g = base.g * (1f - mixRatio) + accent.green * mixRatio,
            b = base.b * (1f - mixRatio) + accent.blue * mixRatio,
            a = 1.0f
        )
    }

    /**
     * Computes exact shader uniform parameters matching iOS `renderMetalFrame`.
     */
    fun computeShaderParams(
        origin: NormalizedPoint,
        progress: Float,
        width: Float,
        height: Float,
        seed: Float,
        intensity: Float = 1.0f,
        inkTint: InkTintRgba = resolvedInkTint(isDark = false, accentHex = null)
    ): InkSpreadShaderParams {
        val clampedIntensity = intensity.coerceIn(0.3f, 1.6f)
        val aspect = max(0.1f, width / max(1f, height))
        return InkSpreadShaderParams(
            origin = origin,
            progress = progress.coerceIn(0f, 1f),
            aspect = aspect,
            feather = 0.068f * (0.65f + 0.35f * clampedIntensity),
            noiseAmp = 0.135f * (0.55f + 0.45f * clampedIntensity),
            seed = seed,
            rimStrength = min(1.0f, 0.62f * clampedIntensity),
            inkTint = inkTint
        )
    }

    internal fun parseHexRgb(hex: String?): InkTintRgba? {
        if (hex.isNullOrBlank()) return null
        val cleaned = hex.trim().removePrefix("#").removePrefix("0x").removePrefix("0X")
        return when (cleaned.length) {
            6 -> {
                val rgb = cleaned.toLongOrNull(16) ?: return null
                InkTintRgba(
                    r = ((rgb shr 16) and 0xFF) / 255f,
                    g = ((rgb shr 8) and 0xFF) / 255f,
                    b = (rgb and 0xFF) / 255f,
                    a = 1f
                )
            }
            8 -> {
                val value = cleaned.toLongOrNull(16) ?: return null
                // Match iOS UIColor(hexString:): 8-char hex is RRGGBBAA
                InkTintRgba(
                    r = ((value shr 24) and 0xFF) / 255f,
                    g = ((value shr 16) and 0xFF) / 255f,
                    b = ((value shr 8) and 0xFF) / 255f,
                    a = (value and 0xFF) / 255f
                )
            }
            else -> null
        }
    }
}

/**
 * 1:1 Android 13+ AGSL ports of the Metal `inkSpreadFragment` shader from
 * `NovelReader/ReaderEngine/InkSpreadTransitionView.swift`.
 */
object InkSpreadShaders {
    /**
     * Dual-texture AGSL shader matching the Metal fragment shader equation-for-equation:
     * dual-layer domain-warped FBM, capillary spread curve, wet-paper bidirectional ripple
     * refraction on both `oldTex` and `newTex`, 3-layer ink wash wavefront (`frontCore`,
     * `outerHalo`, `innerWash`), grain modulation, and premultiplied Porter-Duff Source-Over.
     */
    const val DUAL_PAGE_INK_SPREAD_AGSL: String = """
        uniform shader oldTex;
        uniform shader newTex;
        uniform float2 resolution;
        uniform float2 origin;
        uniform float progress;
        uniform float aspect;
        uniform float feather;
        uniform float noiseAmp;
        uniform float seed;
        uniform float rimStrength;
        uniform float4 inkColor;

        float inkHash21(float2 p) {
            p = fract(p * float2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        float inkValueNoise(float2 p) {
            float2 i = floor(p);
            float2 f = fract(p);
            f = f * f * (3.0 - 2.0 * f);
            float a = inkHash21(i);
            float b = inkHash21(i + float2(1.0, 0.0));
            float c = inkHash21(i + float2(0.0, 1.0));
            float d = inkHash21(i + float2(1.0, 1.0));
            return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
        }

        float inkFbm(float2 p) {
            float v = 0.0;
            float amp = 0.55;
            float2 shift = float2(19.7, 37.3);
            for (int i = 0; i < 4; ++i) {
                v += amp * inkValueNoise(p);
                p = p * 2.07 + shift;
                amp *= 0.5;
            }
            return v - 0.5;
        }

        half4 main(float2 fragCoord) {
            float2 size = max(resolution, float2(1.0, 1.0));
            float2 uv = fragCoord / size;
            float2 scale = float2(aspect, 1.0);
            float2 delta = (uv - origin) * scale;
            float d = length(delta);
            float2 radialDir = (d > 0.0001) ? (delta / d) : float2(1.0, 0.0);

            float d00 = length((float2(0.0, 0.0) - origin) * scale);
            float d10 = length((float2(1.0, 0.0) - origin) * scale);
            float d01 = length((float2(0.0, 1.0) - origin) * scale);
            float d11 = length((float2(1.0, 1.0) - origin) * scale);
            float maxR = max(max(d00, d10), max(d01, d11));

            float p = clamp(progress, 0.0, 1.0);
            float spreadT = mix(p, sqrt(p), 0.38);
            float startGate = smoothstep(0.0, 0.018, p);
            float endGate = smoothstep(0.0, 0.12, 1.0 - p);
            float noiseEnvelope = smoothstep(0.0, 0.12, p) * smoothstep(0.0, 0.10, 1.0 - p);
            float rimEnvelope = smoothstep(0.0, 0.025, p) * endGate;

            float2 seedOffset = float2(seed, seed * 0.71);
            float2 baseCoord = uv * float2(aspect * 4.4, 4.4) + seedOffset;
            float coarse = inkFbm(baseCoord);
            float2 warpedCoord = uv * float2(aspect * 10.5, 10.5)
                               + float2(coarse * 1.45, -coarse * 1.15)
                               + seedOffset * 1.3;
            float fine = inkFbm(warpedCoord);
            float organic = coarse * 0.72 + fine * 0.36;

            float localFeather = max(feather * (0.45 + 0.55 * smoothstep(0.0, 0.12, p)), 0.0001);
            float activeNoise = organic * noiseAmp * (0.22 + 0.78 * noiseEnvelope);
            float endPad = feather + noiseAmp * 0.65 + 0.04;
            float radius = (maxR + endPad) * spreadT;
            float signedDist = d + activeNoise - radius;

            float mask = (1.0 - smoothstep(-localFeather, localFeather, signedDist)) * startGate;

            float waveT = signedDist / max(localFeather * 1.15, 0.01);
            float waveBand = exp(-(waveT * waveT)) * rimEnvelope;
            float2 uvOffset = (radialDir * (0.0075 * waveBand) + float2(fine, -coarse) * (0.0045 * waveBand)) / scale;

            float2 oldSamplePos = clamp(uv + uvOffset * (1.0 - mask), float2(0.0), float2(1.0)) * size;
            float2 newSamplePos = clamp(uv - uvOffset * mask, float2(0.0), float2(1.0)) * size;
            float4 oldCol = float4(oldTex.eval(oldSamplePos));
            float4 newCol = float4(newTex.eval(newSamplePos));
            float4 blended = mix(oldCol, newCol, mask);

            float fcT = (signedDist + localFeather * 0.12) / max(localFeather * 0.62, 0.01);
            float ohT = (signedDist - localFeather * 0.95) / max(localFeather * 1.45, 0.01);
            float iwT = (signedDist + localFeather * 1.05) / max(localFeather * 1.35, 0.01);
            float frontCore = exp(-(fcT * fcT));
            float outerHalo = exp(-(ohT * ohT));
            float innerWash = exp(-(iwT * iwT));

            float grain = clamp(0.68 + fine * 0.95 + coarse * 0.45, 0.30, 1.35);
            float inkAlpha = clamp(
                (frontCore * 0.62 + outerHalo * 0.24 + innerWash * 0.20) * grain * rimStrength * rimEnvelope,
                0.0,
                0.68
            );

            float3 inkRGB = inkColor.rgb * inkAlpha;
            float3 outRGB = inkRGB + blended.rgb * (1.0 - inkAlpha);
            float outA = inkAlpha + blended.a * (1.0 - inkAlpha);
            return half4(outRGB, outA);
        }
    """

    /**
     * Single-layer composable reveal AGSL shader for `RenderEffect.createRuntimeShaderEffect`.
     * Applied to the incoming `newContent` layer positioned over `oldContent`, revealing the new
     * page through the exact same organic FBM wavefront + ink-wash rim with premultiplied alpha.
     */
    const val CONTENT_REVEAL_INK_SPREAD_AGSL: String = """
        uniform shader content;
        uniform float2 resolution;
        uniform float2 origin;
        uniform float progress;
        uniform float aspect;
        uniform float feather;
        uniform float noiseAmp;
        uniform float seed;
        uniform float rimStrength;
        uniform float4 inkColor;

        float inkHash21(float2 p) {
            p = fract(p * float2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        float inkValueNoise(float2 p) {
            float2 i = floor(p);
            float2 f = fract(p);
            f = f * f * (3.0 - 2.0 * f);
            float a = inkHash21(i);
            float b = inkHash21(i + float2(1.0, 0.0));
            float c = inkHash21(i + float2(0.0, 1.0));
            float d = inkHash21(i + float2(1.0, 1.0));
            return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
        }

        float inkFbm(float2 p) {
            float v = 0.0;
            float amp = 0.55;
            float2 shift = float2(19.7, 37.3);
            for (int i = 0; i < 4; ++i) {
                v += amp * inkValueNoise(p);
                p = p * 2.07 + shift;
                amp *= 0.5;
            }
            return v - 0.5;
        }

        half4 main(float2 fragCoord) {
            float2 size = max(resolution, float2(1.0, 1.0));
            float2 uv = fragCoord / size;
            float2 scale = float2(aspect, 1.0);
            float2 delta = (uv - origin) * scale;
            float d = length(delta);
            float2 radialDir = (d > 0.0001) ? (delta / d) : float2(1.0, 0.0);

            float d00 = length((float2(0.0, 0.0) - origin) * scale);
            float d10 = length((float2(1.0, 0.0) - origin) * scale);
            float d01 = length((float2(0.0, 1.0) - origin) * scale);
            float d11 = length((float2(1.0, 1.0) - origin) * scale);
            float maxR = max(max(d00, d10), max(d01, d11));

            float p = clamp(progress, 0.0, 1.0);
            float spreadT = mix(p, sqrt(p), 0.38);
            float startGate = smoothstep(0.0, 0.018, p);
            float endGate = smoothstep(0.0, 0.12, 1.0 - p);
            float noiseEnvelope = smoothstep(0.0, 0.12, p) * smoothstep(0.0, 0.10, 1.0 - p);
            float rimEnvelope = smoothstep(0.0, 0.025, p) * endGate;

            float2 seedOffset = float2(seed, seed * 0.71);
            float2 baseCoord = uv * float2(aspect * 4.4, 4.4) + seedOffset;
            float coarse = inkFbm(baseCoord);
            float2 warpedCoord = uv * float2(aspect * 10.5, 10.5)
                               + float2(coarse * 1.45, -coarse * 1.15)
                               + seedOffset * 1.3;
            float fine = inkFbm(warpedCoord);
            float organic = coarse * 0.72 + fine * 0.36;

            float localFeather = max(feather * (0.45 + 0.55 * smoothstep(0.0, 0.12, p)), 0.0001);
            float activeNoise = organic * noiseAmp * (0.22 + 0.78 * noiseEnvelope);
            float endPad = feather + noiseAmp * 0.65 + 0.04;
            float radius = (maxR + endPad) * spreadT;
            float signedDist = d + activeNoise - radius;

            float mask = (1.0 - smoothstep(-localFeather, localFeather, signedDist)) * startGate;

            float waveT = signedDist / max(localFeather * 1.15, 0.01);
            float waveBand = exp(-(waveT * waveT)) * rimEnvelope;
            float2 uvOffset = (radialDir * (0.0075 * waveBand) + float2(fine, -coarse) * (0.0045 * waveBand)) / scale;

            float2 samplePos = clamp(uv - uvOffset * mask, float2(0.0), float2(1.0)) * size;
            float4 newCol = float4(content.eval(samplePos)) * mask;

            float fcT = (signedDist + localFeather * 0.12) / max(localFeather * 0.62, 0.01);
            float ohT = (signedDist - localFeather * 0.95) / max(localFeather * 1.45, 0.01);
            float iwT = (signedDist + localFeather * 1.05) / max(localFeather * 1.35, 0.01);
            float frontCore = exp(-(fcT * fcT));
            float outerHalo = exp(-(ohT * ohT));
            float innerWash = exp(-(iwT * iwT));

            float grain = clamp(0.68 + fine * 0.95 + coarse * 0.45, 0.30, 1.35);
            float inkAlpha = clamp(
                (frontCore * 0.62 + outerHalo * 0.24 + innerWash * 0.20) * grain * rimStrength * rimEnvelope,
                0.0,
                0.68
            );

            float3 inkRGB = inkColor.rgb * inkAlpha;
            float3 outRGB = inkRGB + newCol.rgb * (1.0 - inkAlpha);
            float outA = inkAlpha + newCol.a * (1.0 - inkAlpha);
            return half4(outRGB, outA);
        }
    """
}

/**
 * Dual-bitmap GPU-composited organic xuan-paper ink-spread page transition.
 * Direct 1:1 AGSL equivalent of `InkSpreadTransitionView` using `BitmapShader` inputs for
 * simultaneous wet-paper ripple on both outgoing (`oldPage`) and incoming (`newPage`) bitmaps.
 */
@Composable
fun InkSpreadTransition(
    oldPage: Bitmap,
    newPage: Bitmap,
    progress: Float,
    origin: NormalizedPoint,
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current,
    inkTint: InkTintRgba = remember(palette) { InkSpreadGeometry.resolvedInkTint(palette) },
    intensity: Float = 1.0f,
    seed: Float = remember { Random.nextFloat() * 40f }
) {
    val shader = remember { RuntimeShader(InkSpreadShaders.DUAL_PAGE_INK_SPREAD_AGSL) }
    val shaderBrush = remember(shader) { ShaderBrush(shader) }
    val oldBitmapShader = remember(oldPage) {
        BitmapShader(oldPage, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }
    val newBitmapShader = remember(newPage) {
        BitmapShader(newPage, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val params = InkSpreadGeometry.computeShaderParams(
            origin = origin,
            progress = progress,
            width = size.width,
            height = size.height,
            seed = seed,
            intensity = intensity,
            inkTint = inkTint
        )
        shader.setInputShader("oldTex", oldBitmapShader)
        shader.setInputShader("newTex", newBitmapShader)
        shader.setFloatUniform("resolution", max(1f, size.width), max(1f, size.height))
        shader.setFloatUniform("origin", params.origin.x, params.origin.y)
        shader.setFloatUniform("progress", params.progress)
        shader.setFloatUniform("aspect", params.aspect)
        shader.setFloatUniform("feather", params.feather)
        shader.setFloatUniform("noiseAmp", params.noiseAmp)
        shader.setFloatUniform("seed", params.seed)
        shader.setFloatUniform("rimStrength", params.rimStrength)
        shader.setFloatUniform(
            "inkColor",
            params.inkTint.r,
            params.inkTint.g,
            params.inkTint.b,
            params.inkTint.a
        )
        drawRect(brush = shaderBrush)
    }
}

/**
 * Live Composable ink-spread transition using Android 13+ `RenderEffect.createRuntimeShaderEffect`.
 * Ideal for transitioning live Compose pages without manual offscreen bitmap rendering.
 */
@Composable
fun InkSpreadContentTransition(
    progress: Float,
    origin: NormalizedPoint,
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current,
    inkTint: InkTintRgba = remember(palette) { InkSpreadGeometry.resolvedInkTint(palette) },
    intensity: Float = 1.0f,
    seed: Float = remember { Random.nextFloat() * 40f },
    oldContent: @Composable BoxScope.() -> Unit,
    newContent: @Composable BoxScope.() -> Unit
) {
    val shader = remember { RuntimeShader(InkSpreadShaders.CONTENT_REVEAL_INK_SPREAD_AGSL) }

    Box(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize(), content = oldContent)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val params = InkSpreadGeometry.computeShaderParams(
                        origin = origin,
                        progress = progress,
                        width = size.width,
                        height = size.height,
                        seed = seed,
                        intensity = intensity,
                        inkTint = inkTint
                    )
                    shader.setFloatUniform("resolution", max(1f, size.width), max(1f, size.height))
                    shader.setFloatUniform("origin", params.origin.x, params.origin.y)
                    shader.setFloatUniform("progress", params.progress)
                    shader.setFloatUniform("aspect", params.aspect)
                    shader.setFloatUniform("feather", params.feather)
                    shader.setFloatUniform("noiseAmp", params.noiseAmp)
                    shader.setFloatUniform("seed", params.seed)
                    shader.setFloatUniform("rimStrength", params.rimStrength)
                    shader.setFloatUniform(
                        "inkColor",
                        params.inkTint.r,
                        params.inkTint.g,
                        params.inkTint.b,
                        params.inkTint.a
                    )
                    renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
                        .asComposeRenderEffect()
                },
            content = newContent
        )
    }
}
