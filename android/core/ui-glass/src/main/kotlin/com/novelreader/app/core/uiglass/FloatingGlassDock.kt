package com.novelreader.app.core.uiglass

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Fixed 5+1 root tabs matching iOS v0.3.21 `MainTabView.RootTab`.
 * Primary dock pill holds the 5 tabs (`书架`, `发现`, `伴读`, `手账`, `设置`);
 * `搜索` is the detached circular Liquid Glass Search orb (`+1`).
 */
enum class RootTab(val rawValue: String, val title: String) {
    BOOKSHELF("bookshelf", "书架"),
    DISCOVER("discover", "发现"),
    AI_COMPANION("aiCompanion", "伴读"),
    JOURNAL("journal", "手账"),
    SETTINGS("settings", "设置"),
    SEARCH("search", "搜索");

    /** Order index inside the 5-tab primary pill (`0..4`), or `null` for the detached Search orb. */
    val primaryOrderIndex: Int?
        get() = when (this) {
            BOOKSHELF -> 0
            DISCOVER -> 1
            AI_COMPANION -> 2
            JOURNAL -> 3
            SETTINGS -> 4
            SEARCH -> null
        }

    companion object {
        /**
         * Strictly fixed 5 primary tabs for the main Liquid Glass pill (iOS v0.3.21 5+1 layout).
         */
        val primaryTabs: List<RootTab> = listOf(BOOKSHELF, DISCOVER, AI_COMPANION, JOURNAL, SETTINGS)

        /**
         * Horizontal arrival direction (`+1f` from right, `-1f` from left, `0f` same tab)
         * matching iOS v0.3.22 `MainTabView.transitionDirection(from:to:)` (`774b3e4`).
         */
        fun transitionDirection(from: RootTab, to: RootTab): Float {
            if (from == to) return 0f
            val fromIdx = from.primaryOrderIndex ?: 5
            val toIdx = to.primaryOrderIndex ?: 5
            return if (toIdx > fromIdx) 1f else -1f
        }
    }
}

/**
 * Navigation chrome layout style for wide-screen / tablet containers.
 */
enum class TabletNavigationStyle(val rawValue: String, val displayName: String) {
    TOP_CAPSULE("topCapsule", "顶部液态胶囊"),
    LEFT_SIDEBAR("leftSidebar", "左侧液态边栏"),
    BOTTOM_CAPSULE("bottomCapsule", "底部悬浮胶囊")
}

/**
 * Container-width-driven adaptive breakpoints matching iOS `AdaptiveLayoutMetrics.swift`.
 */
object AdaptiveLayoutMetrics {
    const val WIDE_SPLIT_THRESHOLD_DP: Float = 820f
    const val BOOK_DETAIL_SPLIT_THRESHOLD_DP: Float = 760f
    const val TWO_COLUMN_THRESHOLD_DP: Float = 700f
    const val CENTERED_FORM_MAX_WIDTH_DP: Float = 780f
    const val READER_HUD_MAX_WIDTH_DP: Float = 640f
    const val COMPANION_SIDEBAR_MIN_WIDTH_DP: Float = 300f
    const val COMPANION_SIDEBAR_MAX_WIDTH_DP: Float = 480f
    const val COMPANION_SIDEBAR_DEFAULT_WIDTH_DP: Float = 340f

    fun isWideSplitEligible(widthDp: Float): Boolean =
        widthDp.isFinite() && widthDp >= WIDE_SPLIT_THRESHOLD_DP

    fun isBookDetailTwoColumn(widthDp: Float): Boolean =
        widthDp.isFinite() && widthDp >= BOOK_DETAIL_SPLIT_THRESHOLD_DP

    fun hudConstrainedWidthDp(containerWidthDp: Float): Float {
        if (!containerWidthDp.isFinite() || containerWidthDp <= 0f) return READER_HUD_MAX_WIDTH_DP
        return min(containerWidthDp, READER_HUD_MAX_WIDTH_DP)
    }

    fun woodenPlankColumns(widthDp: Float): Int {
        if (!widthDp.isFinite() || widthDp <= 0f) return 4
        return when {
            widthDp >= 840f -> 8
            widthDp >= 520f -> 6
            else -> 4
        }
    }

    fun classicShelfColumns(widthDp: Float): Int {
        if (!widthDp.isFinite() || widthDp <= 0f) return 3
        return when {
            widthDp >= 840f -> 7
            widthDp >= 520f -> 5
            else -> 3
        }
    }

    fun shelfListColumns(widthDp: Float): Int {
        if (!widthDp.isFinite() || widthDp <= 0f) return 1
        return if (widthDp >= TWO_COLUMN_THRESHOLD_DP) 2 else 1
    }

    fun discoverGridColumns(widthDp: Float): Int {
        if (!widthDp.isFinite() || widthDp <= 0f) return 1
        return when {
            widthDp >= 960f -> 3
            widthDp >= 600f -> 2
            else -> 1
        }
    }

    fun journalCardColumns(widthDp: Float): Int {
        if (!widthDp.isFinite() || widthDp <= 0f) return 1
        return if (widthDp >= TWO_COLUMN_THRESHOLD_DP) 2 else 1
    }

    fun clampedCompanionSidebarWidthDp(rawDp: Float): Float {
        if (!rawDp.isFinite()) return COMPANION_SIDEBAR_DEFAULT_WIDTH_DP
        return rawDp.coerceIn(COMPANION_SIDEBAR_MIN_WIDTH_DP, COMPANION_SIDEBAR_MAX_WIDTH_DP)
    }

    fun effectiveNavigationStyle(
        windowWidthDp: Float,
        preferredWideStyle: TabletNavigationStyle = TabletNavigationStyle.LEFT_SIDEBAR
    ): TabletNavigationStyle {
        return if (isWideSplitEligible(windowWidthDp)) preferredWideStyle else TabletNavigationStyle.BOTTOM_CAPSULE
    }
}

/**
 * Tracks whether any pushed secondary detail page is currently visible (per-tab token stack)
 * and manages scroll- & gesture-driven collapse/expand morphing for the fixed 4+1 Liquid Glass dock.
 *
 * 1:1 port of iOS `DockVisibilityStore` in `MainTabView.swift`.
 */
@Stable
class DockVisibilityStore {
    private var hiddenTokensByTab by mutableStateOf<Map<RootTab, Set<String>>>(emptyMap())
    private var lastScrollOffsetYDp: Float = 0f

    var isDockCollapsed by mutableStateOf(false)
        private set

    val isHidden: Boolean
        get() = hiddenTokensByTab.values.any { it.isNotEmpty() }

    fun isHidden(tab: RootTab): Boolean =
        hiddenTokensByTab[tab]?.isNotEmpty() == true

    fun hide(token: String, inTab: RootTab) {
        val current = hiddenTokensByTab[inTab].orEmpty()
        if (token in current) return
        hiddenTokensByTab = hiddenTokensByTab + (inTab to (current + token))
    }

    fun show(token: String, inTab: RootTab) {
        val current = hiddenTokensByTab[inTab] ?: return
        if (token !in current) return
        val updated = current - token
        hiddenTokensByTab = if (updated.isEmpty()) {
            hiddenTokensByTab - inTab
        } else {
            hiddenTokensByTab + (inTab to updated)
        }
    }

    fun setCollapsed(collapsed: Boolean) {
        if (isDockCollapsed == collapsed) return
        isDockCollapsed = collapsed
    }

    fun resetScroll() {
        lastScrollOffsetYDp = 0f
        if (isDockCollapsed) {
            setCollapsed(false)
        }
    }

    /**
     * Updates scroll collapse state matching exact iOS thresholds:
     * - Ignored while any secondary screen has hidden the dock (`isHidden`).
     * - `offsetYDp <= 12f`: always expand and track anchor.
     * - `delta > 24f && offsetYDp > 36f`: collapse and advance anchor.
     * - `delta < -18f`: expand and advance anchor.
     */
    fun handleScrollOffset(offsetYDp: Float) {
        if (isHidden) return
        if (offsetYDp <= EXPAND_TOP_THRESHOLD_DP) {
            lastScrollOffsetYDp = offsetYDp
            if (isDockCollapsed) setCollapsed(false)
            return
        }
        val delta = offsetYDp - lastScrollOffsetYDp
        if (delta > COLLAPSE_DELTA_THRESHOLD_DP && offsetYDp > COLLAPSE_MIN_OFFSET_DP) {
            lastScrollOffsetYDp = offsetYDp
            if (!isDockCollapsed) setCollapsed(true)
        } else if (delta < EXPAND_UPWARD_DELTA_THRESHOLD_DP) {
            lastScrollOffsetYDp = offsetYDp
            if (isDockCollapsed) setCollapsed(false)
        }
    }

    /**
     * Quantized scroll update matching iOS `TrackDockScrollCollapseModifier` (8dp step quantization).
     */
    fun handleQuantizedScrollOffset(rawOffsetYDp: Float) {
        val quantized = (rawOffsetYDp / SCROLL_QUANTIZATION_STEP_DP).roundToInt() * SCROLL_QUANTIZATION_STEP_DP
        handleScrollOffset(quantized)
    }

    companion object {
        const val EXPAND_TOP_THRESHOLD_DP: Float = 12f
        const val COLLAPSE_DELTA_THRESHOLD_DP: Float = 24f
        const val COLLAPSE_MIN_OFFSET_DP: Float = 36f
        const val EXPAND_UPWARD_DELTA_THRESHOLD_DP: Float = -18f
        const val SCROLL_QUANTIZATION_STEP_DP: Float = 8f

        // Exact SwiftUI `.spring(response: 0.34, dampingFraction: 0.84)` physical constants:
        // stiffness = (2 * pi / response)^2
        const val SPRING_RESPONSE_SEC: Float = 0.34f
        const val SPRING_DAMPING_RATIO: Float = 0.84f
        val SPRING_STIFFNESS: Float = ((2.0 * PI) / SPRING_RESPONSE_SEC).let { (it * it).toFloat() }

        fun <T> morphSpringSpec(): SpringSpec<T> = spring(
            dampingRatio = SPRING_DAMPING_RATIO,
            stiffness = SPRING_STIFFNESS
        )
    }
}

val LocalDockVisibilityStore = compositionLocalOf<DockVisibilityStore?> { null }
val LocalDockOwnerTab = compositionLocalOf<RootTab?> { null }

/**
 * Hides the floating dock while a pushed secondary detail screen is active in [ownerTab].
 * Always releases its token on dispose, matching iOS `.hidesMainDock(when:)`.
 */
@Composable
fun HideMainDockEffect(
    active: Boolean = true,
    ownerTab: RootTab? = LocalDockOwnerTab.current,
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current
) {
    val token = remember { UUID.randomUUID().toString() }
    DisposableEffect(active, ownerTab, dockVisibility) {
        if (active && ownerTab != null) {
            dockVisibility?.hide(token = token, inTab = ownerTab)
        } else if (ownerTab != null) {
            dockVisibility?.show(token = token, inTab = ownerTab)
        }
        onDispose {
            if (ownerTab != null) {
                dockVisibility?.show(token = token, inTab = ownerTab)
            }
        }
    }
}

/**
 * Creates a [NestedScrollConnection] that feeds vertical scroll offsets into [DockVisibilityStore]
 * and notifies [LiquidGlassThrottleGuard] during flings.
 */
@Composable
fun rememberDockScrollCollapseConnection(
    dockVisibility: DockVisibilityStore,
    throttleGuard: LiquidGlassThrottleGuard = LocalLiquidGlassThrottleGuard.current
): NestedScrollConnection {
    val density = LocalDensity.current
    return remember(dockVisibility, throttleGuard, density) {
        object : NestedScrollConnection {
            private var accumulatedScrollDp = 0f

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                val deltaDp = with(density) { -consumed.y.toDp().value }
                accumulatedScrollDp = (accumulatedScrollDp + deltaDp).coerceAtLeast(0f)
                dockVisibility.handleQuantizedScrollOffset(accumulatedScrollDp)
                throttleGuard.setFlinging(source == NestedScrollSource.SideEffect)
                return Offset.Zero
            }
        }
    }
}

/**
 * Fixed **4+1 Floating Liquid Glass Dock** matching `FloatingMorphTabDock` in `MainTabView.swift`.
 *
 * - Expanded: main Liquid Glass pill (`书架`, `发现`, `手账`, `设置`) + `10.dp` gap + detached `56.dp`
 *   circular Liquid Glass Search orb (`搜索`).
 * - Collapsed (scroll-driven or swipe-up): main pill morphs smoothly to a compact pill showing only
 *   the active primary tab, with a flexible spacer separating it from the trailing Search orb.
 * - Vertical drag gesture on the dock: drag up `< -14dp` collapses, drag down `> 14dp` expands.
 */
@Composable
fun FloatingGlassDock(
    selectedTab: RootTab,
    activeDockTab: RootTab,
    onSelectTab: (RootTab) -> Unit,
    onSelectSearch: () -> Unit,
    modifier: Modifier = Modifier,
    dockVisibility: DockVisibilityStore = remember { DockVisibilityStore() },
    palette: AppSkinPalette = LocalAppSkinPalette.current,
    iconContent: @Composable (tab: RootTab, isSelected: Boolean) -> Unit = { tab, isSelected ->
        DefaultDockTabIcon(tab = tab, isSelected = isSelected, palette = palette)
    }
) {
    val primaryTabs = RootTab.primaryTabs
    val collapsed = dockVisibility.isDockCollapsed
    val safeActiveDockTab = if (activeDockTab in primaryTabs) activeDockTab else RootTab.BOOKSHELF
    val displayedTabs = if (collapsed) listOf(safeActiveDockTab) else primaryTabs
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 14.dp.toPx() }
    val activePillColor = palette.inkPrimary.copy(alpha = if (palette.isDarkAppearance) 0.14f else 0.08f)

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val compactWidth = maxWidth < 390.dp
        val tabItemWidth = if (compactWidth) 49.dp else 56.dp
        val searchOrbSize = if (compactWidth) 52.dp else 56.dp
        val pillInnerPadding = if (compactWidth) 3.dp else 4.dp
        val dockGap = if (compactWidth) 8.dp else 10.dp

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(dockVisibility, swipeThresholdPx) {
                    var dragAccumY = 0f
                    detectVerticalDragGestures(
                        onDragStart = { dragAccumY = 0f },
                        onVerticalDrag = { _, dragAmount -> dragAccumY += dragAmount },
                        onDragEnd = {
                            if (abs(dragAccumY) >= swipeThresholdPx) {
                                if (dragAccumY < -swipeThresholdPx) {
                                    dockVisibility.setCollapsed(true)
                                } else if (dragAccumY > swipeThresholdPx) {
                                    dockVisibility.setCollapsed(false)
                                }
                            }
                            dragAccumY = 0f
                        }
                    )
                },
            horizontalArrangement = if (collapsed) {
                Arrangement.SpaceBetween
            } else {
                Arrangement.spacedBy(dockGap, Alignment.CenterHorizontally)
            },
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Main 5-tab Liquid Glass pill (morphs to single active tab when collapsed)
            Row(
                modifier = Modifier
                    .liquidGlassSurface(palette = palette, shape = CapsuleShape, interactive = true)
                    .padding(pillInnerPadding)
                    .animateContentSize(animationSpec = DockVisibilityStore.morphSpringSpec()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                displayedTabs.forEach { tab ->
                    val isSelected = selectedTab == tab
                    val fgColor by animateColorAsState(
                        targetValue = if (isSelected) palette.accent else palette.inkPrimary,
                        animationSpec = DockVisibilityStore.morphSpringSpec(),
                        label = "DockTabFg"
                    )
                    val accessibilityText = if (collapsed) {
                        "展开底部导航栏，当前${tab.title}"
                    } else {
                        tab.title
                    }
                    val tabInteraction = remember { MutableInteractionSource() }
                    var bounceTrigger by remember(tab) { mutableIntStateOf(0) }

                    Box(
                        modifier = Modifier
                            .clip(CapsuleShape)
                            .then(
                                if (!collapsed && isSelected) {
                                    Modifier.background(activePillColor, CapsuleShape)
                                } else {
                                    Modifier
                                }
                            )
                            .semantics {
                                role = Role.Tab
                                selected = isSelected
                                contentDescription = accessibilityText
                            }
                            .clickable(
                                interactionSource = tabInteraction,
                                indication = null
                            ) {
                                if (collapsed) {
                                    dockVisibility.setCollapsed(false)
                                }
                                if (!isSelected) {
                                    bounceTrigger += 1
                                }
                                onSelectTab(tab)
                            }
                            .then(
                                if (collapsed) {
                                    Modifier
                                        .height(50.dp)
                                        .padding(horizontal = 16.dp)
                                } else {
                                    Modifier
                                        .width(tabItemWidth)
                                        .height(50.dp)
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (collapsed) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                DockBounceIcon(bounceTrigger = bounceTrigger) {
                                    iconContent(tab, isSelected)
                                }
                                Text(
                                    text = tab.title,
                                    color = fgColor,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                            ) {
                                Box(
                                    modifier = Modifier.height(25.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    DockBounceIcon(bounceTrigger = bounceTrigger) {
                                        iconContent(tab, isSelected)
                                    }
                                }
                                Text(
                                    text = tab.title,
                                    color = fgColor,
                                    fontSize = if (compactWidth) 9.5.sp else 10.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Clip
                                )
                            }
                        }
                    }
                }
            }

            if (collapsed) {
                Spacer(modifier = Modifier.weight(1f))
            }

            // Detached circular Liquid Glass Search orb (+1)
            val searchSelected = selectedTab == RootTab.SEARCH
            val searchInteraction = remember { MutableInteractionSource() }
            var searchBounceTrigger by remember { mutableIntStateOf(0) }
            Box(
                modifier = Modifier
                    .size(searchOrbSize)
                    .liquidGlassSurface(palette = palette, shape = CircleShape, interactive = true)
                    .then(
                        if (searchSelected) {
                            Modifier.background(palette.accent.copy(alpha = 0.14f), CircleShape)
                        } else {
                            Modifier
                        }
                    )
                    .semantics {
                        role = Role.Tab
                        selected = searchSelected
                        contentDescription = RootTab.SEARCH.title
                    }
                    .clickable(
                        interactionSource = searchInteraction,
                        indication = null
                    ) {
                        if (collapsed) {
                            dockVisibility.setCollapsed(false)
                        }
                        if (!searchSelected) {
                            searchBounceTrigger += 1
                        }
                        onSelectSearch()
                    },
                contentAlignment = Alignment.Center
            ) {
                DockBounceIcon(bounceTrigger = searchBounceTrigger) {
                    iconContent(RootTab.SEARCH, searchSelected)
                }
            }
        }
    }
}

/**
 * Wide-screen / tablet adaptive vertical Liquid Glass left navigation rail.
 * 1:1 port of iOS `IPadLeftNavigationSidebar` in `MainTabView.swift`.
 */
@Composable
fun AdaptiveLeftGlassRail(
    selectedTab: RootTab,
    onSelectTab: (RootTab) -> Unit,
    onSelectSearch: () -> Unit,
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current,
    iconContent: @Composable (tab: RootTab, isSelected: Boolean) -> Unit = { tab, isSelected ->
        DefaultDockTabIcon(tab = tab, isSelected = isSelected, palette = palette)
    }
) {
    val primaryTabs = RootTab.primaryTabs
    val activePillColor = palette.inkPrimary.copy(alpha = if (palette.isDarkAppearance) 0.14f else 0.08f)
    val railContainerShape = RoundedCornerShape(24.dp)
    val itemPillShape = RoundedCornerShape(16.dp)

    Column(
        modifier = modifier
            .width(96.dp)
            .fillMaxHeight()
            .padding(top = 16.dp, start = 10.dp, end = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier
                .liquidGlassSurface(palette = palette, shape = railContainerShape, interactive = true)
                .padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            primaryTabs.forEach { tab ->
                val isSelected = selectedTab == tab
                val fgColor by animateColorAsState(
                    targetValue = if (isSelected) palette.accent else palette.inkPrimary,
                    animationSpec = DockVisibilityStore.morphSpringSpec(),
                    label = "RailTabFg"
                )
                val tabInteraction = remember { MutableInteractionSource() }

                Column(
                    modifier = Modifier
                        .width(66.dp)
                        .height(56.dp)
                        .clip(itemPillShape)
                        .then(
                            if (isSelected) {
                                Modifier.background(activePillColor, itemPillShape)
                            } else {
                                Modifier
                            }
                        )
                        .semantics {
                            role = Role.Tab
                            selected = isSelected
                            contentDescription = tab.title
                        }
                        .clickable(
                            interactionSource = tabInteraction,
                            indication = null
                        ) { onSelectTab(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
                ) {
                    Box(
                        modifier = Modifier.height(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        iconContent(tab, isSelected)
                    }
                    Text(
                        text = tab.title,
                        color = fgColor,
                        fontSize = 10.5.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Detached circular Liquid Glass Search orb
        val searchSelected = selectedTab == RootTab.SEARCH
        val searchInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .size(56.dp)
                .liquidGlassSurface(palette = palette, shape = CircleShape, interactive = true)
                .then(
                    if (searchSelected) {
                        Modifier.background(palette.accent.copy(alpha = 0.14f), CircleShape)
                    } else {
                        Modifier
                    }
                )
                .semantics {
                    role = Role.Tab
                    selected = searchSelected
                    contentDescription = RootTab.SEARCH.title
                }
                .clickable(
                    interactionSource = searchInteraction,
                    indication = null,
                    onClick = onSelectSearch
                ),
            contentAlignment = Alignment.Center
        ) {
            iconContent(RootTab.SEARCH, searchSelected)
        }

        Spacer(modifier = Modifier.weight(1f))
    }
}

/**
 * Adaptive navigation chrome shell that automatically switches between:
 * - [AdaptiveLeftGlassRail] when container width >= `820dp` and [preferredWideStyle] is `LEFT_SIDEBAR`,
 * - Top or Bottom [FloatingGlassDock] otherwise,
 * while observing [DockVisibilityStore.isHidden] per active tab.
 */
@Composable
fun AdaptiveGlassNavigationScaffold(
    selectedTab: RootTab,
    activeDockTab: RootTab,
    onSelectTab: (RootTab) -> Unit,
    onSelectSearch: () -> Unit,
    modifier: Modifier = Modifier,
    dockVisibility: DockVisibilityStore = remember { DockVisibilityStore() },
    preferredWideStyle: TabletNavigationStyle = TabletNavigationStyle.LEFT_SIDEBAR,
    palette: AppSkinPalette = LocalAppSkinPalette.current,
    iconContent: @Composable (tab: RootTab, isSelected: Boolean) -> Unit = { tab, isSelected ->
        DefaultDockTabIcon(tab = tab, isSelected = isSelected, palette = palette)
    },
    content: @Composable BoxScope.(effectiveStyle: TabletNavigationStyle) -> Unit
) {
    val dockHidden = dockVisibility.isHidden(selectedTab)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val navStyle = AdaptiveLayoutMetrics.effectiveNavigationStyle(
            windowWidthDp = maxWidth.value,
            preferredWideStyle = preferredWideStyle
        )

        Row(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = navStyle == TabletNavigationStyle.LEFT_SIDEBAR && !dockHidden,
                enter = slideInHorizontally(DockVisibilityStore.morphSpringSpec()) { -it } + fadeIn(),
                exit = slideOutHorizontally(DockVisibilityStore.morphSpringSpec()) { -it } + fadeOut()
            ) {
                AdaptiveLeftGlassRail(
                    selectedTab = selectedTab,
                    onSelectTab = onSelectTab,
                    onSelectSearch = onSelectSearch,
                    palette = palette,
                    iconContent = iconContent
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                content(navStyle)

                val showFloatingDock = !dockHidden && navStyle != TabletNavigationStyle.LEFT_SIDEBAR
                val isTopCapsule = navStyle == TabletNavigationStyle.TOP_CAPSULE

                androidx.compose.animation.AnimatedVisibility(
                    visible = showFloatingDock,
                    modifier = Modifier
                        .align(if (isTopCapsule) Alignment.TopCenter else Alignment.BottomCenter)
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = if (isTopCapsule) 6.dp else 0.dp,
                            bottom = if (isTopCapsule) 0.dp else 8.dp
                        ),
                    enter = slideInVertically(DockVisibilityStore.morphSpringSpec()) {
                        if (isTopCapsule) -it else it
                    } + fadeIn(),
                    exit = slideOutVertically(DockVisibilityStore.morphSpringSpec()) {
                        if (isTopCapsule) -it else it
                    } + fadeOut()
                ) {
                    FloatingGlassDock(
                        selectedTab = selectedTab,
                        activeDockTab = activeDockTab,
                        onSelectTab = onSelectTab,
                        onSelectSearch = onSelectSearch,
                        dockVisibility = dockVisibility,
                        palette = palette,
                        iconContent = iconContent
                    )
                }
            }
        }
    }
}

/**
 * Isolated GPU-only bounce wrapper for a single dock icon (1:1 port of iOS v0.3.22 `DockBounceIcon`, `774b3e4`).
 */
@Composable
fun DockBounceIcon(
    bounceTrigger: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val scale = remember { Animatable(1f) }
    val reduceMotion = LocalReduceTransparency.current == true
    LaunchedEffect(bounceTrigger, reduceMotion) {
        if (bounceTrigger > 0 && !reduceMotion) {
            scale.animateTo(
                targetValue = 1.15f,
                animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessHigh)
            )
            scale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium)
            )
        }
    }
    Box(
        modifier = modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/**
 * Default crisp 24dp vector icons for all 6 fixed 5+1 tabs, colored strictly via [AppSkinPalette].
 */
@Composable
fun DefaultDockTabIcon(
    tab: RootTab,
    isSelected: Boolean,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    val tint = if (isSelected) palette.accent else palette.inkPrimary
    val iconSize = if (tab == RootTab.SEARCH) 22.dp else 20.dp
    Icon(
        imageVector = defaultDockTabVector(tab),
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(iconSize)
    )
}

private fun defaultDockTabVector(tab: RootTab): ImageVector = when (tab) {
    RootTab.BOOKSHELF -> Icons.AutoMirrored.Rounded.MenuBook
    RootTab.DISCOVER -> Icons.Rounded.Explore
    RootTab.AI_COMPANION -> Icons.Rounded.AutoAwesome
    RootTab.JOURNAL -> Icons.Rounded.EditNote
    RootTab.SETTINGS -> Icons.Rounded.Settings
    RootTab.SEARCH -> Icons.Rounded.Search
}
