package com.novelreader.app.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.DockVisibilityStore
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.LightweightStudyCard
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LocalDockVisibilityStore
import com.novelreader.app.core.uiglass.liquidGlassSurface

/**
 * Local Diagnostic Logs screen (`HideMainDockEffect(active = true)`):
 * - Category filter chips (`全部`/`SYNC`/`PROVIDER`/`READER`/`THEME`/`AI`/`SYSTEM`)
 * - Level badges (`INFO`/`WARN`/`ERROR`), search, clear & export redacted report callbacks
 */
@Composable
fun DiagnosticLogsScreen(
    entries: List<DiagnosticLogEntryUi> = emptyList(),
    onBack: () -> Unit,
    onClearLogs: () -> Unit = {},
    onExportRedactedReport: () -> Unit = {},
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    HideMainDockEffect(active = true, dockVisibility = dockVisibility)
    val holder = remember { DiagnosticLogsStateHolder(initialEntries = entries) }
    LaunchedEffect(entries) { holder.setEntries(entries) }
    val state by holder.uiState.collectAsState()
    val palette = LocalAppSkinPalette.current

    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "topbar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LiquidGlassIconOrb(
                            onClick = onBack,
                            palette = palette,
                            contentDescription = "返回设置"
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
                                text = "运行诊断日志",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "显示 ${state.filteredEntries.size} 条 · 导出自动脱敏凭据",
                                fontSize = 12.sp,
                                color = palette.inkMuted
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LiquidGlassIconOrb(
                            onClick = {
                                onExportRedactedReport()
                                holder.setStatusMessage("已导出脱敏诊断报告")
                            },
                            palette = palette,
                            contentDescription = "导出脱敏诊断报告"
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        LiquidGlassIconOrb(
                            onClick = {
                                holder.clearLogs()
                                onClearLogs()
                            },
                            palette = palette,
                            contentDescription = "清空诊断日志"
                        ) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = null,
                                tint = palette.destructiveInk,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            item(key = "filters") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 46.dp)
                            .liquidGlassSurface(palette = palette, shape = CapsuleShape, interactive = true)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.inkSecondary, modifier = Modifier.size(18.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (state.searchQuery.isEmpty()) {
                                Text("搜索日志关键字...", fontSize = 13.sp, color = palette.inkMuted)
                            }
                            BasicTextField(
                                value = state.searchQuery,
                                onValueChange = holder::updateSearchQuery,
                                singleLine = true,
                                textStyle = TextStyle(color = palette.inkPrimary, fontSize = 14.sp),
                                cursorBrush = SolidColor(palette.accent),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LogCategoryChip(
                            label = "全部",
                            selected = state.selectedCategory == null,
                            palette = palette,
                            onClick = { holder.selectCategory(null) }
                        )
                        DiagnosticLogCategoryUi.entries.forEach { cat ->
                            LogCategoryChip(
                                label = cat.displayName,
                                selected = state.selectedCategory == cat,
                                palette = palette,
                                onClick = { holder.selectCategory(cat) }
                            )
                        }
                    }

                    state.statusMessage?.let { msg ->
                        Text(text = msg, fontSize = 12.sp, color = palette.accent)
                    }
                }
            }

            if (state.filteredEntries.isEmpty()) {
                item(key = "empty") {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "暂无符合条件的运行诊断日志。",
                            fontSize = 13.sp,
                            color = palette.inkSecondary,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            } else {
                items(state.filteredEntries, key = { it.id }) { entry ->
                    LightweightStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CapsuleShape)
                                            .background(
                                                when (entry.level) {
                                                    DiagnosticLogLevelUi.ERROR -> palette.destructiveInk.copy(alpha = 0.14f)
                                                    DiagnosticLogLevelUi.WARN -> palette.accent.copy(alpha = 0.14f)
                                                    DiagnosticLogLevelUi.INFO -> palette.cardBorder
                                                }
                                            )
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = entry.level.displayName,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = when (entry.level) {
                                                DiagnosticLogLevelUi.ERROR -> palette.destructiveInk
                                                DiagnosticLogLevelUi.WARN -> palette.accent
                                                DiagnosticLogLevelUi.INFO -> palette.inkSecondary
                                            }
                                        )
                                    }
                                    Text(
                                        text = entry.category.displayName,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkSecondary
                                    )
                                }
                                Text(
                                    text = entry.timestampText,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = palette.inkMuted
                                )
                            }
                            Text(
                                text = entry.message,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                color = palette.inkPrimary,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LogCategoryChip(
    label: String,
    selected: Boolean,
    palette: com.novelreader.app.core.theme.AppSkinPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 40.dp)
            .clip(CapsuleShape)
            .background(if (selected) palette.accent.copy(alpha = 0.14f) else palette.cardSurface)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) palette.accent else palette.inkPrimary
        )
    }
}
