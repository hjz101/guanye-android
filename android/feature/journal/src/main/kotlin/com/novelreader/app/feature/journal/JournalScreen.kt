package com.novelreader.app.feature.journal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.model.ReaderNoteEntity
import com.novelreader.app.core.model.ReadingSessionEntity
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.JournalWidgetDefinition
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.AdaptiveLayoutMetrics
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.DockVisibilityStore
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LocalDockVisibilityStore
import com.novelreader.app.core.uiglass.rememberDockScrollCollapseConnection
import kotlin.math.roundToInt

/**
 * Liquid Glass Reading Journal screen:
 * - Daily reading goal card & cumulative session statistics card
 * - Notes Hub & Vocabulary Book entry cards (pushing [NotesHubScreen] / [VocabularyBookScreen])
 * - Daily quote card styled strictly with [AppSkinPalette.QuotePaperColors]
 */
@Composable
fun JournalScreen(
    sessions: List<ReadingSessionEntity> = emptyList(),
    todayDayKey: String = remember { JournalStatsCalculator.todayKey() },
    dailyGoalMinutes: Int = 30,
    dailyQuote: DailyQuote = DailyQuote.DEFAULT,
    notes: List<ReaderNoteEntity> = emptyList(),
    vocabularyItems: List<VocabularyItemUi> = emptyList(),
    onDeleteNote: (ReaderNoteEntity) -> Unit = {},
    onOpenNote: (ReaderNoteEntity) -> Unit = {},
    onExportNotesMarkdown: (List<ReaderNoteEntity>) -> Unit = {},
    onExportNotesObsidian: (List<ReaderNoteEntity>) -> Unit = {},
    onToggleVocabularyMastered: (VocabularyItemUi) -> Unit = {},
    onDeleteVocabularyItem: (VocabularyItemUi) -> Unit = {},
    onExportVocabularyCsv: (List<VocabularyItemUi>) -> Unit = {},
    onExportVocabularyMarkdown: (List<VocabularyItemUi>) -> Unit = {},
    onExportReportPoster: (ReadingReportUiSummary, QuotePaperPreset) -> Unit = { _, _ -> },
    importedWidgets: List<JournalWidgetDefinition> = emptyList(),
    onImportGuanyeWidget: () -> Unit = {},
    onExportGuanyeWidget: (JournalWidgetDefinition) -> Unit = {},
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    var routeName by rememberSaveable { mutableStateOf(JournalRoute.ROOT.name) }
    val activeRoute = remember(routeName) {
        JournalRoute.entries.firstOrNull { it.name == routeName } ?: JournalRoute.ROOT
    }

    BackHandler(enabled = activeRoute != JournalRoute.ROOT) {
        routeName = JournalRoute.ROOT.name
    }

    when (activeRoute) {
        JournalRoute.NOTES_HUB -> {
            NotesHubScreen(
                notes = notes,
                onBack = { routeName = JournalRoute.ROOT.name },
                onDeleteNote = onDeleteNote,
                onOpenNote = onOpenNote,
                onExportMarkdown = onExportNotesMarkdown,
                onExportObsidianMarkdown = onExportNotesObsidian,
                dockVisibility = dockVisibility,
                modifier = modifier
            )
            return
        }

        JournalRoute.VOCABULARY -> {
            VocabularyBookScreen(
                items = vocabularyItems,
                onBack = { routeName = JournalRoute.ROOT.name },
                onToggleMastered = onToggleVocabularyMastered,
                onDeleteItem = onDeleteVocabularyItem,
                onExportCsv = onExportVocabularyCsv,
                onExportMarkdown = onExportVocabularyMarkdown,
                dockVisibility = dockVisibility,
                modifier = modifier
            )
            return
        }

        JournalRoute.REPORT_STUDIO -> {
            ReportStudioScreen(
                sessions = sessions,
                onBack = { routeName = JournalRoute.ROOT.name },
                onExportPoster = onExportReportPoster,
                dockVisibility = dockVisibility,
                modifier = modifier
            )
            return
        }

        JournalRoute.ROOT -> Unit
    }

    val palette = LocalAppSkinPalette.current
    val heatmapCells = remember(sessions) { JournalHeatmapCalculator.buildTwelveWeekGrid(sessions) }
    val streakPair = remember(sessions) { JournalHeatmapCalculator.calculateStreaks(sessions) }
    var selectedPresetName by rememberSaveable(palette.isDarkAppearance) {
        mutableStateOf(
            if (palette.isDarkAppearance) QuotePaperPreset.WALNUT_NIGHT.name
            else QuotePaperPreset.WARM_LINEN.name
        )
    }
    val selectedPreset = remember(selectedPresetName) {
        QuotePaperPreset.entries.firstOrNull { it.name == selectedPresetName }
            ?: QuotePaperPreset.WARM_LINEN
    }
    val summary = remember(sessions, todayDayKey, dailyGoalMinutes) {
        JournalStatsCalculator.summarize(sessions, todayDayKey, dailyGoalMinutes)
    }
    val scrollConnection = dockVisibility?.let { rememberDockScrollCollapseConnection(it) }
    val scrollModifier = if (scrollConnection != null) {
        Modifier.nestedScroll(scrollConnection)
    } else {
        Modifier
    }

    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val columns = AdaptiveLayoutMetrics.journalCardColumns(maxWidth.value)

            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .then(scrollModifier),
                contentPadding = PaddingValues(
                    start = 18.dp,
                    end = 18.dp,
                    top = 14.dp,
                    bottom = 112.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = todayDayKey,
                            fontSize = 12.sp,
                            color = palette.inkMuted
                        )
                        Text(
                            text = "手账",
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                    }
                }

                item(key = "daily_goal") {
                    DailyGoalCard(
                        summary = summary,
                        currentStreakDays = streakPair.first,
                        palette = palette
                    )
                }

                item(key = "session_stats") {
                    SessionStatsCard(summary = summary, palette = palette)
                }

                item(span = { GridItemSpan(maxLineSpan) }, key = "heatmap") {
                    ReadingActivityHeatmapCard(
                        cells = heatmapCells,
                        currentStreakDays = streakPair.first,
                        longestStreakDays = streakPair.second,
                        palette = palette
                    )
                }

                item(key = "report_studio_entry") {
                    JournalHubEntryCard(
                        icon = Icons.Rounded.DateRange,
                        title = "月报与年报海报工作室",
                        subtitle = "生成可分享阅读月报 / 年度总结海报",
                        palette = palette,
                        onClick = { routeName = JournalRoute.REPORT_STUDIO.name }
                    )
                }

                item(key = "notes_hub_entry") {
                    JournalHubEntryCard(
                        icon = Icons.Rounded.Edit,
                        title = "笔记与划线中心",
                        subtitle = "${notes.size} 条摘录 · 支持 Markdown / Obsidian 导出",
                        palette = palette,
                        onClick = { routeName = JournalRoute.NOTES_HUB.name }
                    )
                }

                item(key = "vocab_entry") {
                    JournalHubEntryCard(
                        icon = Icons.Rounded.Star,
                        title = "生词本与闪卡",
                        subtitle = "${vocabularyItems.size} 个词条 · 互动翻转记忆",
                        palette = palette,
                        onClick = { routeName = JournalRoute.VOCABULARY.name }
                    )
                }

                item(span = { GridItemSpan(maxLineSpan) }, key = "widget_studio") {
                    GuanyeWidgetStudioCard(
                        widgets = importedWidgets,
                        palette = palette,
                        onImportWidget = onImportGuanyeWidget,
                        onExportWidget = onExportGuanyeWidget
                    )
                }

                item(span = { GridItemSpan(maxLineSpan) }, key = "daily_quote") {
                    DailyQuoteCard(
                        quote = dailyQuote,
                        preset = selectedPreset,
                        palette = palette,
                        onSelectPreset = { selectedPresetName = it.name }
                    )
                }
            }
        }
    }
}

@Composable
private fun DailyGoalCard(
    summary: JournalStatsSummary,
    currentStreakDays: Int,
    palette: AppSkinPalette
) {
    val pct = (summary.goalProgress * 100f).roundToInt()
    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "今日读听目标",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkPrimary
                    )
                    Box(
                        modifier = Modifier
                            .clip(CapsuleShape)
                            .background(palette.accent.copy(alpha = 0.14f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = if (summary.isDailyGoalReached) "已达成" else "连读 $currentStreakDays 天",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.accent
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${summary.todayMinutes}",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.inkPrimary
                    )
                    Text(
                        text = "/ ${summary.dailyGoalMinutes} 分钟",
                        fontSize = 13.sp,
                        color = palette.inkSecondary,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
            }

            // Goal Progress Ring drawn strictly with palette.cardBorder & palette.accent
            Box(
                modifier = Modifier.size(64.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 7.dp.toPx()
                    drawArc(
                        color = palette.cardBorder,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = palette.accent,
                        startAngle = -90f,
                        sweepAngle = 360f * summary.goalProgress,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }
                Text(
                    text = "$pct%",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.accent
                )
            }
        }
    }
}

@Composable
private fun ReadingActivityHeatmapCard(
    cells: List<HeatmapDayCell>,
    currentStreakDays: Int,
    longestStreakDays: Int,
    palette: AppSkinPalette
) {
    val weeks = remember(cells) { cells.chunked(7) }
    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "近 12 周阅读热力图",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.inkPrimary
                )
                Text(
                    text = "当前连读 $currentStreakDays 天 · 最长 $longestStreakDays 天",
                    fontSize = 11.sp,
                    color = palette.inkSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                weeks.forEach { week ->
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        week.forEach { cell ->
                            val cellColor = when (cell.intensityTier) {
                                0 -> palette.cardBorder.copy(alpha = 0.45f)
                                1 -> palette.accent.copy(alpha = 0.24f)
                                2 -> palette.accent.copy(alpha = 0.48f)
                                3 -> palette.accent.copy(alpha = 0.72f)
                                else -> palette.accent
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(cellColor)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GuanyeWidgetStudioCard(
    widgets: List<JournalWidgetDefinition>,
    palette: AppSkinPalette,
    onImportWidget: () -> Unit,
    onExportWidget: (JournalWidgetDefinition) -> Unit
) {
    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "手账微件工坊（.guanyewidget）",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.inkPrimary
                    )
                    Text(
                        text = "已导入 ${widgets.size} 套微件 · 兼容 iOS / Android Glance",
                        fontSize = 12.sp,
                        color = palette.inkSecondary
                    )
                }
                LiquidGlassCapsuleButton(onClick = onImportWidget, palette = palette) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("导入微件", fontSize = 12.sp)
                }
            }

            if (widgets.isEmpty()) {
                Text(
                    text = "可导入 .guanyewidget 微件配置包自定义手账卡片与桌面微件版式。",
                    fontSize = 12.sp,
                    color = palette.inkMuted
                )
            } else {
                widgets.forEach { widget ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.groupedCanvas)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = widget.name,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${widget.author} · ${widget.blocks.size} 模块 · ${widget.defaultSize.displayName}",
                                fontSize = 11.sp,
                                color = palette.inkSecondary
                            )
                        }
                        LiquidGlassCapsuleButton(
                            onClick = { onExportWidget(widget) },
                            palette = palette
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                            Text("导出", fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionStatsCard(
    summary: JournalStatsSummary,
    palette: AppSkinPalette
) {
    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "累计阅读统计",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.inkPrimary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatMetricColumn(
                    value = "${summary.totalMinutes}",
                    label = "总时长(分)",
                    palette = palette
                )
                StatMetricColumn(
                    value = "${summary.activeDays}",
                    label = "活跃天数",
                    palette = palette
                )
                StatMetricColumn(
                    value = "${summary.sessionCount}",
                    label = "阅读场次",
                    palette = palette
                )
            }
        }
    }
}

@Composable
private fun JournalHubEntryCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    palette: AppSkinPalette,
    onClick: () -> Unit
) {
    GroupedStudyCard(
        palette = palette,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 68.dp)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(palette.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.inkPrimary
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = palette.inkSecondary
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = palette.inkMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun StatMetricColumn(
    value: String,
    label: String,
    palette: AppSkinPalette
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = value,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            color = palette.accent
        )
        Text(
            text = label,
            fontSize = 12.sp,
            color = palette.inkSecondary
        )
    }
}

@Composable
private fun DailyQuoteCard(
    quote: DailyQuote,
    preset: QuotePaperPreset,
    palette: AppSkinPalette,
    onSelectPreset: (QuotePaperPreset) -> Unit
) {
    val paperColors = remember(preset) { preset.resolveColors() }
    val shape = RoundedCornerShape(palette.scaledCornerRadius(20.dp))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(paperColors.paper)
            .border(0.75.dp, palette.cardBorder, shape)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "每日金句",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = paperColors.accent
        )

        Text(
            text = "「${quote.text}」",
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
            color = paperColors.ink,
            lineHeight = 28.sp
        )

        Text(
            text = "—— ${quote.source}",
            fontSize = 13.sp,
            color = paperColors.ink.copy(alpha = 0.72f)
        )

        Spacer(modifier = Modifier.height(2.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuotePaperPreset.entries.forEach { option ->
                val selected = option == preset
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(CapsuleShape)
                        .background(
                            if (selected) paperColors.accent.copy(alpha = 0.16f)
                            else paperColors.ink.copy(alpha = 0.06f)
                        )
                        .clickable { onSelectPreset(option) }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = option.displayName,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) paperColors.accent else paperColors.ink,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
