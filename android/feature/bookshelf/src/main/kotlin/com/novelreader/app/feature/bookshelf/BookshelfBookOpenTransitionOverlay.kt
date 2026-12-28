package com.novelreader.app.feature.bookshelf

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.model.BookEntity
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette

enum class BookTransitionDirection {
    OPENING,
    CLOSING
}

/**
 * Pure frame geometry for the 3D book cover open/close transition (`BookOpenTransitionOverlay.swift`).
 */
data class BookOpenTransitionFrame(
    val coverRotationYDeg: Float,
    val bookScale: Float,
    val innerPageAlpha: Float,
    val scrimAlpha: Float,
    val coverFrontAlpha: Float
)

object BookOpenTransitionMath {
    /**
     * Evaluates 3D flip/scale/page-reveal transforms for normalized [progress] in `0f..1f`.
     * - `OPENING`: `0f` (closed resting cover) -> `1f` (cover flipped open `-155°` & morphed full-screen).
     * - `CLOSING`: `0f` (full-screen open reader) -> `1f` (cover closed back to `0°` on shelf).
     */
    fun computeFrame(
        progress: Float,
        direction: BookTransitionDirection
    ): BookOpenTransitionFrame {
        val t = progress.coerceIn(0f, 1f)
        val openAmount = if (direction == BookTransitionDirection.OPENING) t else 1f - t
        val rotationY = -155f * openAmount
        val scale = 0.42f + 0.58f * openAmount
        val innerAlpha = ((openAmount - 0.12f) / 0.88f).coerceIn(0f, 1f)
        val scrimAlpha = (openAmount * 0.45f).coerceIn(0f, 0.45f)
        val coverFrontAlpha = if (rotationY < -92f) 0.18f else 1f
        return BookOpenTransitionFrame(
            coverRotationYDeg = rotationY,
            bookScale = scale,
            innerPageAlpha = innerAlpha,
            scrimAlpha = scrimAlpha,
            coverFrontAlpha = coverFrontAlpha
        )
    }
}

/**
 * Reusable 3D Book Open/Close Transition Overlay mirroring iOS `BookOpenTransitionOverlay.swift`:
 * animates a tactile 3D front-cover hinge flip (`graphicsLayer` `rotationY` + `cameraDistance` + scale
 * morph) from the book cover card into full-screen reader canvas and smoothly closes back on exit.
 *
 * Uses strictly `AppSkinPalette.covers.cloth(book.id)` and `palette.groupedCanvas` (zero hardcoded colors).
 */
@Composable
fun BookOpenCloseTransitionOverlay(
    book: BookEntity?,
    direction: BookTransitionDirection,
    isVisible: Boolean,
    onTransitionMidpoint: () -> Unit = {},
    onTransitionFinished: () -> Unit = {},
    durationMillis: Int = 380,
    palette: AppSkinPalette = LocalAppSkinPalette.current,
    modifier: Modifier = Modifier
) {
    if (!isVisible || book == null) return

    val progress = remember(book.id, direction) { Animatable(0f) }
    val density = LocalDensity.current.density
    val cloth = remember(book.id) { AppSkinPalette.covers.cloth(book.id) }

    LaunchedEffect(book.id, direction, isVisible) {
        progress.snapTo(0f)
        var midpointFired = false
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = durationMillis, easing = FastOutSlowInEasing)
        ) {
            if (!midpointFired && value >= 0.58f) {
                midpointFired = true
                onTransitionMidpoint()
            }
        }
        if (!midpointFired) onTransitionMidpoint()
        onTransitionFinished()
    }

    val frame = BookOpenTransitionMath.computeFrame(progress.value, direction)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.shelfShadow.copy(alpha = frame.scrimAlpha)),
        contentAlignment = Alignment.Center
    ) {
        // Expanding inner paper reading canvas
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = frame.bookScale
                    scaleY = frame.bookScale
                    alpha = frame.innerPageAlpha
                }
                .clip(RoundedCornerShape((20f * (1f - frame.innerPageAlpha)).dp))
                .background(palette.groupedCanvas)
        )

        // 3D hinged front book cover flipping open along spine edge (TransformOrigin(0f, 0.5f))
        val coverShape = RoundedCornerShape(
            topStart = 6.dp,
            bottomStart = 6.dp,
            topEnd = 16.dp,
            bottomEnd = 16.dp
        )
        Box(
            modifier = Modifier
                .width(240.dp)
                .height(344.dp)
                .graphicsLayer {
                    cameraDistance = 16f * density
                    scaleX = frame.bookScale * 1.15f
                    scaleY = frame.bookScale * 1.15f
                    rotationY = frame.coverRotationYDeg
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    alpha = (1f - (if (direction == BookTransitionDirection.OPENING) progress.value else 1f - progress.value) * 0.45f)
                        .coerceIn(0f, 1f)
                }
                .shadow(14.dp, coverShape, ambientColor = palette.shelfShadow, spotColor = palette.shelfShadow)
                .clip(coverShape)
                .background(Brush.verticalGradient(listOf(cloth.top, cloth.bottom)))
                .border(1.dp, palette.cardElevated.copy(alpha = 0.35f), coverShape)
                .padding(20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = frame.coverFrontAlpha },
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.32f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(cloth.accent)
                    )
                    Text(
                        text = book.title,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppSkinPalette.covers.titleInk,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 28.sp
                    )
                }
                Text(
                    text = book.author,
                    fontSize = 13.sp,
                    color = AppSkinPalette.covers.titleInk.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
