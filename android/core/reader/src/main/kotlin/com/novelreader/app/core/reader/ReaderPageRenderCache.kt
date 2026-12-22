package com.novelreader.app.core.reader

import kotlin.math.max
import kotlin.math.roundToInt

enum class ReaderPageBoundaryRole(val tag: Int) {
    CURRENT(0),
    PREVIOUS_CHAPTER(1),
    NEXT_CHAPTER(2)
}

data class EffectiveHorizontalMargins(
    val left: Float,
    val right: Float,
    val extraLeft: Float,
    val extraRight: Float
)

data class ViewportSize(
    val width: Float,
    val height: Float
)

data class RenderedPageRecord<T>(
    val payload: T,
    val byteCost: Int,
    val visibleLength: Int,
    val safeTop: Float
)

/**
 * Thread-safe chapter/page offscreen render cache matching iOS `ReaderPageRenderCache.swift`
 * (default cap: 18 pages, 144 MB total byte budget, deterministic cache key generation).
 */
class ReaderPageRenderCache<T>(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val maxTotalBytes: Int = DEFAULT_MAX_TOTAL_BYTES
) {
    private val lock = Any()
    private val lru = LinkedHashMap<String, RenderedPageRecord<T>>(maxEntries, 0.75f, true)
    private var currentBytes: Int = 0

    val entryCount: Int
        get() = synchronized(lock) { lru.size }

    val totalByteCost: Int
        get() = synchronized(lock) { currentBytes }

    fun get(key: String): RenderedPageRecord<T>? = synchronized(lock) {
        lru[key]
    }

    fun put(key: String, record: RenderedPageRecord<T>) = synchronized(lock) {
        val cost = max(1, record.byteCost)
        lru.remove(key)?.let { old ->
            currentBytes -= max(1, old.byteCost)
        }
        lru[key] = record.copy(byteCost = cost)
        currentBytes += cost
        evictLocked()
    }

    fun getOrRender(key: String?, render: () -> RenderedPageRecord<T>): RenderedPageRecord<T> {
        if (key != null) {
            get(key)?.let { return it }
        }
        val rendered = render()
        if (key != null) {
            put(key, rendered)
        }
        return rendered
    }

    fun invalidateToken(renderToken: String) = synchronized(lock) {
        val prefix = "$renderToken|"
        val it = lru.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (entry.key.startsWith(prefix)) {
                currentBytes -= max(1, entry.value.byteCost)
                it.remove()
            }
        }
    }

    fun trimMemory() = synchronized(lock) {
        lru.clear()
        currentBytes = 0
    }

    private fun evictLocked() {
        val it = lru.entries.iterator()
        while (it.hasNext() && (lru.size > maxEntries || currentBytes > maxTotalBytes)) {
            val eldest = it.next()
            currentBytes -= max(1, eldest.value.byteCost)
            it.remove()
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 18
        const val DEFAULT_MAX_TOTAL_BYTES = 144 * 1024 * 1024

        /**
         * Order-independent signature of persistent paragraph highlights (`paragraphIndex -> colorHex`).
         */
        fun paragraphHighlightsSignature(highlights: Map<Int, String>): String =
            highlights.keys.sorted().joinToString(",") { idx -> "$idx=${highlights[idx].orEmpty()}" }

        fun effectiveHorizontalMargins(
            config: ReaderTypographyConfig,
            safeLeft: Float,
            safeRight: Float
        ): EffectiveHorizontalMargins {
            val clampedLeft = max(0f, safeLeft)
            val clampedRight = max(0f, safeRight)
            val left = max(config.leftMargin, clampedLeft)
            val right = max(config.rightMargin, clampedRight)
            return EffectiveHorizontalMargins(
                left = left,
                right = right,
                extraLeft = max(0f, left - config.leftMargin),
                extraRight = max(0f, right - config.rightMargin)
            )
        }

        fun availableViewportSize(
            boundsWidth: Float,
            boundsHeight: Float,
            safeLeft: Float,
            safeRight: Float,
            safeTop: Float,
            safeBottom: Float,
            config: ReaderTypographyConfig
        ): ViewportSize {
            val margins = effectiveHorizontalMargins(config, safeLeft, safeRight)
            val width = max(40f, boundsWidth - margins.extraLeft - margins.extraRight)
            val height = max(80f, boundsHeight - max(0f, safeTop) - max(0f, safeBottom))
            return ViewportSize(width = width, height = height)
        }

        /**
         * Exact cache-key format matching iOS `ReaderPageRenderCache.cacheKey(...)`.
         * Returns `null` while an ephemeral long-press paragraph highlight is active.
         */
        fun cacheKey(
            renderToken: String?,
            pageIndex: Int,
            boundaryRole: ReaderPageBoundaryRole = ReaderPageBoundaryRole.CURRENT,
            width: Float,
            height: Float,
            scale: Float,
            safeTop: Float = 0f,
            safeBottom: Float = 0f,
            safeLeft: Float = 0f,
            safeRight: Float = 0f,
            highlightedParagraphIndex: Int? = null,
            paragraphHighlightsSignature: String = "",
            ttsSpokenParagraphIndex: Int? = null
        ): String? {
            if (renderToken.isNullOrEmpty() || highlightedParagraphIndex != null) return null
            val ttsTag = ttsSpokenParagraphIndex?.toString().orEmpty()
            return buildString {
                append(renderToken).append('|')
                append(boundaryRole.tag).append('|')
                append(pageIndex).append('|')
                append(width.roundToInt()).append('x').append(height.roundToInt())
                append('@').append(scale.roundToInt()).append('|')
                append(safeTop.roundToInt()).append('_')
                append(safeBottom.roundToInt()).append('_')
                append(safeLeft.roundToInt()).append('_')
                append(safeRight.roundToInt())
                append("|h[").append(paragraphHighlightsSignature).append(']')
                append("|t[").append(ttsTag).append(']')
            }
        }
    }
}
