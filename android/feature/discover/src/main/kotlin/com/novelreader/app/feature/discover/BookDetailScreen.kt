package com.novelreader.app.feature.discover

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.model.ChapterMeta
import com.novelreader.app.core.providers.SearchBookResult
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.AdaptiveLayoutMetrics
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.DockVisibilityStore
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.LocalDockVisibilityStore

/**
 * Convenience entrypoint backed by an internal [BookDetailStateHolder].
 */
@Composable
fun BookDetailScreen(
    result: SearchBookResult,
    alternateSources: List<SearchBookResult> = emptyList(),
    chapters: List<ChapterMeta> = emptyList(),
    isInBookshelf: Boolean = false,
    isLoadingToc: Boolean = false,
    errorMessage: String? = null,
    onBack: () -> Unit,
    onSwitchSource: (SearchBookResult) -> Unit = {},
    onAddToBookshelf: (SearchBookResult, List<ChapterMeta>) -> Unit = { _, _ -> },
    onStartReading: (SearchBookResult, List<ChapterMeta>, Int) -> Unit = { _, _, _ -> },
    onInvokeIntroButton: (BookDetailIntroButton) -> Unit = {},
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    val holder = remember(result.id) {
        BookDetailStateHolder(
            initialResult = result,
            alternateSources = alternateSources,
            initiallyInBookshelf = isInBookshelf
        )
    }
    LaunchedEffect(chapters, isLoadingToc, errorMessage) {
        if (isLoadingToc) holder.setLoadingToc(true)
        else holder.setChapters(chapters, errorMessage)
    }
    LaunchedEffect(isInBookshelf) { holder.markInBookshelf(isInBookshelf) }
    val state by holder.uiState.collectAsState()

    BookDetailScreen(
        state = state,
        onBack = onBack,
        onOpenSourcePicker = holder::openSourcePicker,
        onDismissSourcePicker = holder::dismissSourcePicker,
        onSelectSource = { selected ->
            holder.switchSource(selected)
            onSwitchSource(selected)
        },
        onToggleTocOrder = holder::toggleTocOrder,
        onAddToBookshelf = {
            holder.markInBookshelf(true)
            onAddToBookshelf(state.selectedResult, state.chapters)
        },
        onStartReading = { chapterIndex ->
            onStartReading(state.selectedResult, state.chapters, chapterIndex)
        },
        onInvokeIntroButton = onInvokeIntroButton,
        dockVisibility = dockVisibility,
        modifier = modifier
    )
}

/**
 * Phase 2 Liquid Glass Book Detail screen (`HideMainDockEffect(active = true)`):
 * - Adaptive 2-column layout on wide screens (`>= 760dp`)
 * - Cover with `AppSkinPalette.covers.cloth` fallback, title/author/status/intro
 * - Source switcher Liquid Glass modal sheet
 * - Latest chapter + TOC preview + "加入书架" / "立即阅读" prominent pill
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookDetailScreen(
    state: BookDetailUiState,
    onBack: () -> Unit,
    onOpenSourcePicker: () -> Unit,
    onDismissSourcePicker: () -> Unit,
    onSelectSource: (SearchBookResult) -> Unit,
    onToggleTocOrder: () -> Unit,
    onAddToBookshelf: () -> Unit,
    onStartReading: (chapterIndex: Int) -> Unit,
    onInvokeIntroButton: (BookDetailIntroButton) -> Unit = {},
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    HideMainDockEffect(active = true, dockVisibility = dockVisibility)
    BackHandler {
        if (state.isSourcePickerVisible) onDismissSourcePicker() else onBack()
    }
    val palette = LocalAppSkinPalette.current
    val book = state.selectedResult

    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isTwoColumn = AdaptiveLayoutMetrics.isBookDetailTwoColumn(maxWidth.value)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // Top navigation bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    LiquidGlassIconOrb(
                        onClick = onBack,
                        palette = palette,
                        contentDescription = "返回"
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            tint = palette.inkPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Text(
                        text = "书籍详情",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkPrimary
                    )

                    if (state.allSources.size > 1) {
                        LiquidGlassCapsuleButton(onClick = onOpenSourcePicker, palette = palette) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("换源(${state.allSources.size})", fontSize = 12.sp)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(44.dp))
                    }
                }

                if (isTwoColumn) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(0.42f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            BookDetailHeroCard(
                                result = book,
                                sourceCount = state.allSources.size,
                                palette = palette,
                                onOpenSourcePicker = onOpenSourcePicker
                            )
                            BookDetailActionRow(
                                isInBookshelf = state.isInBookshelf,
                                palette = palette,
                                onAddToBookshelf = onAddToBookshelf,
                                onStartReading = { onStartReading(0) }
                            )
                        }
                        LazyColumn(
                            modifier = Modifier
                                .weight(0.58f)
                                .fillMaxHeight(),
                            contentPadding = PaddingValues(bottom = 32.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            item(key = "intro") {
                                BookDetailIntroCard(
                                    intro = book.intro,
                                    palette = palette,
                                    onInvokeIntroButton = onInvokeIntroButton
                                )
                            }
                            item(key = "toc_header") {
                                BookDetailTocHeader(
                                    chapterCount = state.chapters.size,
                                    latestChapter = book.latestChapter,
                                    tocAscending = state.tocAscending,
                                    palette = palette,
                                    onToggleOrder = onToggleTocOrder
                                )
                            }
                            tocItems(
                                state = state,
                                palette = palette,
                                onStartReading = onStartReading
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(
                            start = 18.dp,
                            end = 18.dp,
                            top = 4.dp,
                            bottom = 104.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        item(key = "hero") {
                            BookDetailHeroCard(
                                result = book,
                                sourceCount = state.allSources.size,
                                palette = palette,
                                onOpenSourcePicker = onOpenSourcePicker
                            )
                        }
                        item(key = "intro") {
                            BookDetailIntroCard(
                                intro = book.intro,
                                palette = palette,
                                onInvokeIntroButton = onInvokeIntroButton
                            )
                        }
                        item(key = "toc_header") {
                            BookDetailTocHeader(
                                chapterCount = state.chapters.size,
                                latestChapter = book.latestChapter,
                                tocAscending = state.tocAscending,
                                palette = palette,
                                onToggleOrder = onToggleTocOrder
                            )
                        }
                        tocItems(
                            state = state,
                            palette = palette,
                            onStartReading = onStartReading
                        )
                    }

                    // Bottom floating action bar on compact screens
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        BookDetailActionRow(
                            isInBookshelf = state.isInBookshelf,
                            palette = palette,
                            onAddToBookshelf = onAddToBookshelf,
                            onStartReading = { onStartReading(0) }
                        )
                    }
                }
            }
        }

        if (state.isSourcePickerVisible) {
            ModalBottomSheet(
                onDismissRequest = onDismissSourcePicker,
                containerColor = palette.cardElevated,
                contentColor = palette.inkPrimary
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "切换书源 (${state.allSources.size})",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        LiquidGlassIconOrb(
                            onClick = onDismissSourcePicker,
                            palette = palette,
                            contentDescription = "关闭换源面板"
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .padding(bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(
                            state.allSources,
                            key = { "${it.sourceIdentifier}:${it.bookUrl}" }
                        ) { candidate ->
                            val isSelected = candidate.sourceIdentifier == book.sourceIdentifier &&
                                candidate.bookUrl == book.bookUrl
                            GroupedStudyCard(
                                palette = palette,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectSource(candidate) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 56.dp)
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = candidate.sourceName,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isSelected) palette.accent else palette.inkPrimary
                                        )
                                        candidate.latestChapter?.takeIf { it.isNotBlank() }?.let { latest ->
                                            Text(
                                                text = latest,
                                                fontSize = 12.sp,
                                                color = palette.inkSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "当前书源",
                                            tint = palette.accent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.tocItems(
    state: BookDetailUiState,
    palette: AppSkinPalette,
    onStartReading: (Int) -> Unit
) {
    when {
        state.isLoadingToc -> {
            item(key = "toc_loading") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "正在解析章节目录...",
                        fontSize = 13.sp,
                        color = palette.inkSecondary,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        }

        !state.errorMessage.isNullOrBlank() -> {
            item(key = "toc_error") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = state.errorMessage.orEmpty(),
                        fontSize = 13.sp,
                        color = palette.destructiveInk,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        }

        state.displayedChapters.isEmpty() -> {
            item(key = "toc_empty") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "暂无目录预览，点击「立即阅读」将自动拉取章节。",
                        fontSize = 13.sp,
                        color = palette.inkSecondary,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        }

        else -> {
            items(state.displayedChapters.take(60), key = { it.index }) { chapter ->
                GroupedStudyCard(
                    palette = palette,
                    cornerRadius = 14.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onStartReading(chapter.index) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = chapter.title,
                            fontSize = 14.sp,
                            color = palette.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "#${chapter.index + 1}",
                            fontSize = 11.sp,
                            color = palette.inkMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BookDetailHeroCard(
    result: SearchBookResult,
    sourceCount: Int,
    palette: AppSkinPalette,
    onOpenSourcePicker: () -> Unit
) {
    val cloth = remember(result.id) { AppSkinPalette.covers.cloth(result.id) }
    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(92.dp)
                    .aspectRatio(0.72f)
                    .shadow(
                        elevation = 6.dp,
                        shape = RoundedCornerShape(12.dp),
                        ambientColor = palette.shelfShadow,
                        spotColor = palette.shelfShadow
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.verticalGradient(listOf(cloth.top, cloth.bottom)))
                    .padding(10.dp),
                contentAlignment = Alignment.TopStart
            ) {
                Text(
                    text = result.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppSkinPalette.covers.titleInk,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 17.sp
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = result.title,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.inkPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = result.author.ifBlank { "未知作者" },
                    fontSize = 14.sp,
                    color = palette.inkSecondary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CapsuleShape)
                            .background(palette.accent.copy(alpha = 0.14f))
                            .clickable(enabled = sourceCount > 1, onClick = onOpenSourcePicker)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = result.sourceName,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.accent,
                            maxLines = 1
                        )
                    }
                    result.wordCount?.takeIf { it.isNotBlank() }?.let { words ->
                        Text(text = words, fontSize = 11.sp, color = palette.inkMuted)
                    }
                }
                result.kind?.takeIf { it.isNotBlank() }?.let { kind ->
                    Text(
                        text = kind,
                        fontSize = 12.sp,
                        color = palette.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Clickable intro action extracted from Legado `<usehtml><button>label@onclick:script</button></usehtml>` markup
 * (1:1 port of iOS `BookDetailUseHTMLButton`, commit `7c85e0a`).
 */
data class BookDetailIntroButton(
    val id: Int,
    val title: String,
    val script: String
)

data class ParsedBookDetailIntro(
    val bodyText: String,
    val buttons: List<BookDetailIntroButton> = emptyList(),
    val isUseHtml: Boolean = false
)

/**
 * Pure-Kotlin parser mirroring iOS `BookDetailUseWebIntroHelper` (`BookDetailSupportViews.swift` L273-370).
 */
object BookDetailUseHtmlParser {
    private val openHtmlTagRegex = Regex("(?i)<\\s*usehtml\\b[^>]*>")
    private val closeHtmlTagRegex = Regex("(?i)</\\s*usehtml\\s*>")
    private val openWebTagRegex = Regex("(?i)<\\s*useweb\\b[^>]*>")
    private val closeWebTagRegex = Regex("(?i)</\\s*useweb\\s*>")
    private val buttonTagRegex = Regex("(?is)<\\s*button\\b[^>]*>(.*?)</\\s*button\\s*>")
    private val styleBlockRegex = Regex("(?is)<\\s*style\\b[^>]*>[\\s\\S]*?</\\s*style\\s*>")
    private val scriptBlockRegex = Regex("(?is)<\\s*script\\b[^>]*>[\\s\\S]*?</\\s*script\\s*>")
    private val brTagRegex = Regex("(?i)<\\s*br\\s*/?\\s*>")
    private val stripTagsRegex = Regex("<[^>]+>")
    private val trailingFavoriteLabelRegex = Regex("(?:\\n|\\s)*收藏\\s*$")
    private val multiNewlinesRegex = Regex("\\n{3,}")

    fun isUseHtml(raw: String): Boolean = raw.contains("<usehtml", ignoreCase = true)

    fun isUseWeb(raw: String): Boolean = raw.contains("<useweb", ignoreCase = true)

    fun parse(raw: String): ParsedBookDetailIntro {
        if (isUseHtml(raw)) {
            var html = raw
                .replace(openHtmlTagRegex, "")
                .replace(closeHtmlTagRegex, "")
                .replace(styleBlockRegex, "")
                .replace(scriptBlockRegex, "")

            val buttons = mutableListOf<BookDetailIntroButton>()
            buttonTagRegex.findAll(html).forEachIndexed { idx, match ->
                val inner = match.groupValues.getOrElse(1) { "" }
                val sepIdx = inner.indexOf("@onclick:", ignoreCase = true)
                if (sepIdx >= 0) {
                    val label = unescapeHtml(inner.substring(0, sepIdx)).trim()
                    val script = unescapeHtml(inner.substring(sepIdx + "@onclick:".length)).trim()
                    if (label.isNotEmpty() && script.isNotEmpty()) {
                        buttons += BookDetailIntroButton(id = idx, title = label, script = script)
                    }
                }
            }
            html = html.replace(buttonTagRegex, "")
            html = html.replace(brTagRegex, "\n").replace(stripTagsRegex, "")

            var text = unescapeHtml(html)
            if (buttons.isNotEmpty()) {
                text = text.replace(trailingFavoriteLabelRegex, "")
            }
            text = text.replace(multiNewlinesRegex, "\n\n").trim()
            return ParsedBookDetailIntro(bodyText = text, buttons = buttons, isUseHtml = true)
        }

        if (isUseWeb(raw)) {
            val cleaned = raw
                .replace(openWebTagRegex, "")
                .replace(closeWebTagRegex, "")
                .replace(styleBlockRegex, "")
                .replace(scriptBlockRegex, "")
                .replace(brTagRegex, "\n")
                .replace(stripTagsRegex, " ")
                .let(::unescapeHtml)
                .replace(multiNewlinesRegex, "\n\n")
                .trim()
            return ParsedBookDetailIntro(bodyText = cleaned, buttons = emptyList(), isUseHtml = false)
        }

        return ParsedBookDetailIntro(bodyText = raw.trim(), buttons = emptyList(), isUseHtml = false)
    }

    private fun unescapeHtml(input: String): String = input
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&amp;", "&")
}

@Composable
private fun BookDetailIntroCard(
    intro: String,
    palette: AppSkinPalette,
    onInvokeIntroButton: (BookDetailIntroButton) -> Unit = {}
) {
    val parsed = remember(intro) { BookDetailUseHtmlParser.parse(intro) }
    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "内容简介",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.inkPrimary
            )
            HorizontalDivider(color = palette.cardBorder)
            Text(
                text = parsed.bodyText.ifEmpty { "暂无简介" },
                fontSize = 13.sp,
                color = palette.inkSecondary,
                lineHeight = 20.sp
            )
            if (parsed.buttons.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    parsed.buttons.forEach { button ->
                        LiquidGlassCapsuleButton(
                            onClick = { onInvokeIntroButton(button) },
                            palette = palette
                        ) {
                            Text(
                                text = button.title,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookDetailTocHeader(
    chapterCount: Int,
    latestChapter: String?,
    tocAscending: Boolean,
    palette: AppSkinPalette,
    onToggleOrder: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (chapterCount > 0) "目录预览（共 $chapterCount 章）" else "目录预览",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.inkPrimary
            )
            latestChapter?.takeIf { it.isNotBlank() }?.let { latest ->
                Text(
                    text = "最新：$latest",
                    fontSize = 12.sp,
                    color = palette.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        LiquidGlassCapsuleButton(onClick = onToggleOrder, palette = palette) {
            Text(if (tocAscending) "正序" else "倒序", fontSize = 12.sp)
        }
    }
}

@Composable
private fun BookDetailActionRow(
    isInBookshelf: Boolean,
    palette: AppSkinPalette,
    onAddToBookshelf: () -> Unit,
    onStartReading: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LiquidGlassCapsuleButton(
            onClick = onAddToBookshelf,
            enabled = !isInBookshelf,
            palette = palette,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = if (isInBookshelf) Icons.Rounded.Check else Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Text(if (isInBookshelf) "已在书架" else "加入书架")
        }

        LiquidGlassProminentButton(
            onClick = onStartReading,
            palette = palette,
            modifier = Modifier.weight(1.25f)
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("立即阅读")
        }
    }
}
