package com.novelreader.app.feature.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.model.ReadingSessionEntity
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.DockVisibilityStore
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.LocalDockVisibilityStore
import com.novelreader.app.core.uiglass.liquidGlassSurface

/**
 * Monthly / Annual Reading Report Poster Studio (`HideMainDockEffect(active = true)`):
 * - Switch Monthly vs Annual report preview
 * - Customize poster paper style strictly from `AppSkinPalette.QuotePaperColors`
 * - Export poster callback
 */
@Composable
fun ReportStudioScreen(
    sessions: List<ReadingSessionEntity> = emptyList(),
    onBack: () -> Unit,
    onExportPoster: (ReadingReportUiSummary, QuotePaperPreset) -> Unit = { _, _ -> },
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    HideMainDockEffect(active = true, dockVisibility = dockVisibility)
    val holder = remember { ReportStudioStateHolder(sessions = sessions) }
    LaunchedEffect(sessions) { holder.updateSessions(sessions) }
    val state by holder.uiState.collectAsState()
    val palette = LocalAppSkinPalette.current
    val paperColors = remember(state.selectedPaper) { state.selectedPaper.resolveColors() }
    val report = state.activeReport

    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "topbar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LiquidGlassIconOrb(
                        onClick = onBack,
                        palette = palette,
                        contentDescription = "返回手账"
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            tint = palette.inkPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "阅读报告海报工作室",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "自定义月报 / 年报纸张与版式",
                            fontSize = 12.sp,
                            color = palette.inkMuted
                        )
                    }
                }
            }

            // Period mode segmented Liquid Glass pill
            item(key = "mode_pill") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlassSurface(palette = palette, shape = CapsuleShape, interactive = true)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ReportPeriodMode.entries.forEach { mode ->
                        val selected = state.periodMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 44.dp)
                                .clip(CapsuleShape)
                                .background(
                                    if (selected) palette.accent.copy(alpha = 0.14f)
                                    else palette.cardSurface.copy(alpha = 0f)
                                )
                                .clickable { holder.selectPeriodMode(mode) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.displayName,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) palette.accent else palette.inkPrimary
                            )
                        }
                    }
                }
            }

            // Live poster preview styled strictly with AppSkinPalette.QuotePaperColors
            item(key = "poster_preview") {
                val posterShape = RoundedCornerShape(24.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(posterShape)
                        .background(paperColors.paper)
                        .border(0.75.dp, palette.cardBorder, posterShape)
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "观页 · GUANYE",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = paperColors.accent
                    )
                    Text(
                        text = report.periodTitle,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = paperColors.ink
                    )
                    HorizontalDivider(color = paperColors.ink.copy(alpha = 0.12f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        PosterStatColumn("${report.totalMinutes}", "总时长(分)", paperColors)
                        PosterStatColumn("${report.activeDays}", "活跃天数", paperColors)
                        PosterStatColumn("${report.longestStreakDays}", "最长连读", paperColors)
                    }

                    if (report.topBooks.isNotEmpty()) {
                        HorizontalDivider(color = paperColors.ink.copy(alpha = 0.12f))
                        Text(
                            text = "沉浸书目排行",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = paperColors.accent
                        )
                        report.topBooks.forEachIndexed { idx, book ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${idx + 1}. ${book.bookTitle}",
                                    fontSize = 13.sp,
                                    color = paperColors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${book.minutes} 分钟",
                                    fontSize = 12.sp,
                                    color = paperColors.ink.copy(alpha = 0.72f)
                                )
                            }
                        }
                    }
                }
            }

            // Paper style selector
            item(key = "paper_selector") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuotePaperPreset.entries.forEach { preset ->
                        val selected = state.selectedPaper == preset
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 44.dp)
                                .clip(CapsuleShape)
                                .background(
                                    if (selected) palette.accent.copy(alpha = 0.16f)
                                    else palette.cardSurface
                                )
                                .clickable { holder.selectPaper(preset) }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = preset.displayName,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) palette.accent else palette.inkPrimary
                            )
                        }
                    }
                }
            }

            item(key = "export") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiquidGlassProminentButton(
                        onClick = {
                            onExportPoster(report, state.selectedPaper)
                            holder.setStatusMessage("已生成「${report.periodTitle}」海报")
                        },
                        palette = palette,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("导出分享阅读海报")
                    }
                    state.statusMessage?.let { msg ->
                        Text(text = msg, fontSize = 12.sp, color = palette.accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun PosterStatColumn(
    value: String,
    label: String,
    paperColors: com.novelreader.app.core.theme.AppSkinPalette.QuotePaperColors
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(text = value, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = paperColors.accent)
        Text(text = label, fontSize = 11.sp, color = paperColors.ink.copy(alpha = 0.72f))
    }
}
