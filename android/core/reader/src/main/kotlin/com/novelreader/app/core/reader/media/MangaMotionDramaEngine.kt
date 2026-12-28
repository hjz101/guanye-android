package com.novelreader.app.core.reader.media

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

data class MangaMotionStep(
    val pageIndex: Int,
    val panelIndex: Int,
    val panelRect: NormalizedPanelRect,
    val captions: List<String>,
    val holdDurationMillis: Long
)

data class MangaMotionDramaState(
    val isActive: Boolean = false,
    val isPaused: Boolean = false,
    val autoAdvance: Boolean = true,
    val currentPageIndex: Int = 0,
    val currentPanelIndex: Int = 0,
    val currentCaption: String = "",
    val activePanelRect: NormalizedPanelRect? = null,
    val silentPanelHoldMillis: Long = 2600L
)

/**
 * Motion Comic Drama Engine ("有声漫剧模式") & double-page `+1` cover spread alignment helper,
 * mirroring iOS `MangaMotionDramaEngine.swift`.
 */
object MangaMotionDramaEngine {

    /**
     * Builds double-page spread slots for [pageCount] pages.
     * When [spreadOffset] (`+1` 封面错位) is enabled, page 0 stands alone as a single cover spread
     * so interior two-page spreads `(1, 2), (3, 4), ...` align properly.
     */
    fun computeSpreadPairs(pageCount: Int, spreadOffset: Boolean): List<Pair<Int, Int?>> {
        if (pageCount <= 0) return emptyList()
        val spreads = ArrayList<Pair<Int, Int?>>()
        var idx = 0
        if (spreadOffset) {
            spreads.add(0 to null)
            idx = 1
        }
        while (idx < pageCount) {
            val second = if (idx + 1 < pageCount) idx + 1 else null
            spreads.add(idx to second)
            idx += 2
        }
        return spreads
    }

    /**
     * Matches speech bubbles inside [panelRect] and sorts them in natural manga reading order
     * using quantized 12%-height row bands (guaranteeing strict weak ordering).
     */
    fun matchBubblesInPanel(
        panelRect: NormalizedPanelRect,
        bubbles: List<MangaBubbleOverlay>,
        rightToLeft: Boolean
    ): List<MangaBubbleOverlay> {
        val expLeft = panelRect.left - 0.02f
        val expTop = panelRect.top - 0.02f
        val expRight = panelRect.right + 0.02f
        val expBottom = panelRect.bottom + 0.02f

        val hits = bubbles.filter { b ->
            val midX = b.leftRatio + b.widthRatio * 0.5f
            val midY = b.topRatio + b.heightRatio * 0.5f
            if (midX in expLeft..expRight && midY in expTop..expBottom) {
                true
            } else {
                val bRight = b.leftRatio + b.widthRatio
                val bBottom = b.topRatio + b.heightRatio
                val interW = max(0f, min(expRight, bRight) - max(expLeft, b.leftRatio))
                val interH = max(0f, min(expBottom, bBottom) - max(expTop, b.topRatio))
                val area = b.widthRatio * b.heightRatio
                area > 0f && (interW * interH) / area >= 0.30f
            }
        }

        return hits.sortedWith { lhs, rhs ->
            val lhsMidY = lhs.topRatio + lhs.heightRatio * 0.5f
            val rhsMidY = rhs.topRatio + rhs.heightRatio * 0.5f
            val lhsBand = floor(lhsMidY / 0.12f).toInt()
            val rhsBand = floor(rhsMidY / 0.12f).toInt()
            if (lhsBand != rhsBand) {
                lhsBand.compareTo(rhsBand)
            } else {
                val lhsMidX = lhs.leftRatio + lhs.widthRatio * 0.5f
                val rhsMidX = rhs.leftRatio + rhs.widthRatio * 0.5f
                if (lhsMidX != rhsMidX) {
                    if (rightToLeft) rhsMidX.compareTo(lhsMidX) else lhsMidX.compareTo(rhsMidX)
                } else {
                    lhs.topRatio.compareTo(rhs.topRatio)
                }
            }
        }
    }

    fun buildMotionSequence(
        pageIndex: Int,
        panels: List<NormalizedPanelRect>,
        bubbles: List<MangaBubbleOverlay>,
        rightToLeft: Boolean,
        silentHoldMillis: Long = 2600L
    ): List<MangaMotionStep> {
        val resolvedPanels = panels.ifEmpty { MangaPanelDetector.fallbackQuadrants(rightToLeft) }
        return resolvedPanels.mapIndexed { panelIdx, rect ->
            val matched = matchBubblesInPanel(rect, bubbles, rightToLeft)
            val captions = matched
                .map { b -> b.translatedText.trim().ifEmpty { b.originalText.trim() } }
                .filter { it.isNotEmpty() }
            val holdMs = if (captions.isEmpty()) {
                silentHoldMillis
            } else {
                val chars = captions.sumOf { it.length }
                (1600L + chars * 110L).coerceIn(2200L, 8500L)
            }
            MangaMotionStep(
                pageIndex = pageIndex,
                panelIndex = panelIdx,
                panelRect = rect,
                captions = captions,
                holdDurationMillis = holdMs
            )
        }
    }
}

class MangaMotionDramaController {
    private val _state = MutableStateFlow(MangaMotionDramaState())
    val state: StateFlow<MangaMotionDramaState> = _state.asStateFlow()

    fun start(pageIndex: Int, step: MangaMotionStep?) {
        _state.value = MangaMotionDramaState(
            isActive = true,
            isPaused = false,
            autoAdvance = true,
            currentPageIndex = pageIndex,
            currentPanelIndex = step?.panelIndex ?: 0,
            currentCaption = step?.captions?.firstOrNull() ?: "（画面分镜 · 自动运镜中）",
            activePanelRect = step?.panelRect
        )
    }

    fun applyStep(step: MangaMotionStep) {
        _state.update {
            it.copy(
                currentPageIndex = step.pageIndex,
                currentPanelIndex = step.panelIndex,
                currentCaption = step.captions.firstOrNull() ?: "（画面分镜 · 自动运镜中）",
                activePanelRect = step.panelRect
            )
        }
    }

    fun togglePause() {
        _state.update { if (it.isActive) it.copy(isPaused = !it.isPaused) else it }
    }

    fun stop() {
        _state.value = MangaMotionDramaState()
    }
}
