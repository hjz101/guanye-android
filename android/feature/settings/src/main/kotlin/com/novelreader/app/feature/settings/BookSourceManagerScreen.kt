package com.novelreader.app.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.model.BookSourceEntity
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.DockVisibilityStore
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.LocalDockVisibilityStore
import com.novelreader.app.core.uiglass.liquidGlassSurface

/**
 * Legado 3.0 Book Source Manager screen (`HideMainDockEffect(active = true)`):
 * - Search + group filter chips + health badges
 * - Toggle enabled Switch, delete, open Rule Debugger
 * - Import JSON from clipboard/text, local file, or URL + Export JSON
 */
@Composable
fun BookSourceManagerScreen(
    sources: List<BookSourceEntity> = emptyList(),
    healthByUrl: Map<String, BookSourceHealthStatus> = emptyMap(),
    onBack: () -> Unit,
    onToggleEnabled: (BookSourceEntity) -> Unit = {},
    onDeleteSource: (BookSourceEntity) -> Unit = {},
    onImportJsonSources: (List<BookSourceEntity>) -> Unit = {},
    onImportFromFile: () -> Unit = {},
    onImportFromUrl: (String) -> Unit = {},
    onExportJson: (String) -> Unit = {},
    onRunSourceDebug: (source: BookSourceEntity, keyword: String, onStep: (RuleDebugStepUi) -> Unit, onDone: (String?) -> Unit) -> Unit = { _, _, _, onDone ->
        onDone("请绑定 LegadoProvider.debugSource 执行实时规则调试")
    },
    onRunAiSourceDiagnostic: ((source: BookSourceEntity, steps: List<RuleDebugStepUi>, onResult: (AiSourceDiagnosticUiReport) -> Unit) -> Unit)? = null,
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    HideMainDockEffect(active = true, dockVisibility = dockVisibility)
    val holder = remember { BookSourceManagerStateHolder(initialSources = sources) }
    LaunchedEffect(sources) { holder.setSources(sources) }
    LaunchedEffect(healthByUrl) { holder.setHealthMap(healthByUrl) }
    val state by holder.uiState.collectAsState()

    var debuggingSource by remember { mutableStateOf<BookSourceEntity?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = debuggingSource != null) {
        debuggingSource = null
    }

    debuggingSource?.let { target ->
        BookSourceRuleDebuggerScreen(
            source = target,
            onBack = { debuggingSource = null },
            onRunDebug = { keyword, onStep, onDone ->
                onRunSourceDebug(target, keyword, onStep, onDone)
            },
            onRunAiDiagnostic = onRunAiSourceDiagnostic?.let { diagFn ->
                { steps, onResult -> diagFn(target, steps, onResult) }
            },
            dockVisibility = dockVisibility,
            modifier = modifier
        )
        return
    }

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
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = null,
                                tint = palette.inkPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "书源管理",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "已启用 ${state.enabledCount} / 共 ${state.sources.size} 个 Legado 3.0 书源",
                                fontSize = 12.sp,
                                color = palette.inkMuted
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LiquidGlassIconOrb(
                            onClick = { onExportJson(holder.exportJson()) },
                            palette = palette,
                            contentDescription = "导出书源 JSON"
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        LiquidGlassIconOrb(
                            onClick = { showImportDialog = true },
                            palette = palette,
                            contentDescription = "导入书源"
                        ) {
                            Icon(
                                Icons.Rounded.Add,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            item(key = "search_and_groups") {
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
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = palette.inkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (state.searchQuery.isEmpty()) {
                                Text("筛选书源名称、分组或网址...", fontSize = 13.sp, color = palette.inkMuted)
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

                    if (state.groups.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SourceFilterChip(
                                label = "全部",
                                selected = state.selectedGroup == null,
                                palette = palette,
                                onClick = { holder.selectGroup(null) }
                            )
                            state.groups.forEach { group ->
                                SourceFilterChip(
                                    label = group,
                                    selected = state.selectedGroup == group,
                                    palette = palette,
                                    onClick = { holder.selectGroup(group) }
                                )
                            }
                        }
                    }

                    state.statusMessage?.let { msg ->
                        Text(text = msg, fontSize = 12.sp, color = palette.accent)
                    }
                }
            }

            if (state.filteredSources.isEmpty()) {
                item(key = "empty") {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "暂无匹配书源",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "支持粘贴 Legado 3.0 JSON、从本地文件或网络 URL 导入书源。",
                                fontSize = 12.sp,
                                color = palette.inkSecondary
                            )
                            LiquidGlassProminentButton(
                                onClick = { showImportDialog = true },
                                palette = palette
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("导入 Legado 3.0 书源")
                            }
                        }
                    }
                }
            } else {
                items(state.filteredSources, key = { it.sourceURL }) { source ->
                    val health = state.healthByUrl[source.sourceURL] ?: BookSourceHealthStatus.UNKNOWN
                    BookSourceItemCard(
                        source = source,
                        health = health,
                        palette = palette,
                        onToggle = {
                            holder.toggleEnabled(source.sourceURL)
                            onToggleEnabled(source.copy(enabled = !source.enabled))
                        },
                        onDebug = { debuggingSource = source },
                        onDelete = {
                            holder.deleteSource(source.sourceURL)
                            onDeleteSource(source)
                        }
                    )
                }
            }
        }

        if (showImportDialog) {
            ImportBookSourceDialog(
                palette = palette,
                onImportJsonText = { jsonText ->
                    holder.importFromJson(jsonText).onSuccess { imported ->
                        onImportJsonSources(imported)
                        showImportDialog = false
                    }
                },
                onImportUrl = { url ->
                    onImportFromUrl(url)
                    showImportDialog = false
                },
                onImportFile = {
                    showImportDialog = false
                    onImportFromFile()
                },
                onDismiss = { showImportDialog = false }
            )
        }
    }
}

/**
 * Live Legado 3.0 Rule Debugger screen tracing Search -> BookInfo -> TOC -> Content with
 * step status icons, durations, and raw output previews.
 */
@Composable
fun BookSourceRuleDebuggerScreen(
    source: BookSourceEntity,
    onBack: () -> Unit,
    onRunDebug: (keyword: String, onStep: (RuleDebugStepUi) -> Unit, onDone: (String?) -> Unit) -> Unit,
    onRunAiDiagnostic: ((steps: List<RuleDebugStepUi>, onResult: (AiSourceDiagnosticUiReport) -> Unit) -> Unit)? = null,
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    HideMainDockEffect(active = true, dockVisibility = dockVisibility)
    val holder = remember(source.sourceURL) { BookSourceDebuggerStateHolder(source = source) }
    val state by holder.uiState.collectAsState()
    val palette = LocalAppSkinPalette.current
    var aiDiagnosticReport by remember { mutableStateOf<AiSourceDiagnosticUiReport?>(null) }
    var isDiagnosing by remember { mutableStateOf(false) }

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
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LiquidGlassIconOrb(
                        onClick = onBack,
                        palette = palette,
                        contentDescription = "返回书源列表"
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            tint = palette.inkPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "单源规则调试器",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = source.name,
                            fontSize = 12.sp,
                            color = palette.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            item(key = "keyword_input") {
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = state.keyword,
                            onValueChange = holder::updateKeyword,
                            label = { Text("调试关键词") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        LiquidGlassProminentButton(
                            onClick = {
                                holder.startDebug()
                                onRunDebug(state.keyword, holder::recordStep, holder::finishDebug)
                            },
                            enabled = !state.isRunning && state.keyword.isNotBlank(),
                            palette = palette,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(if (state.isRunning) "调试执行中..." else "开始全链路调试（搜索→详情→目录→正文）")
                        }
                        state.summaryMessage?.let { msg ->
                            Text(text = msg, fontSize = 12.sp, color = palette.accent)
                        }
                        if (onRunAiDiagnostic != null) {
                            LiquidGlassCapsuleButton(
                                onClick = {
                                    isDiagnosing = true
                                    onRunAiDiagnostic(state.steps) { report ->
                                        aiDiagnosticReport = report
                                        isDiagnosing = false
                                    }
                                },
                                enabled = !isDiagnosing && !state.isRunning,
                                palette = palette,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(if (isDiagnosing) "AI 诊断分析中..." else "AI 诊断书源")
                            }
                        }
                    }
                }
            }

            aiDiagnosticReport?.let { report ->
                item(key = "ai_diag_report") {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("AI 书源诊断报告", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                            Text(report.summary, fontSize = 13.sp, color = palette.inkPrimary)
                            Text("根因分析：${report.rootCause}", fontSize = 12.sp, color = palette.inkSecondary)
                            if (report.suggestedRuleFixes.isNotEmpty()) {
                                HorizontalDivider(color = palette.cardBorder)
                                report.suggestedRuleFixes.forEachIndexed { idx, fix ->
                                    Text(
                                        text = "${idx + 1}. $fix",
                                        fontSize = 12.sp,
                                        color = palette.inkPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            items(state.steps, key = { it.stage.name }) { step ->
                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = when (step.status) {
                                        RuleDebugStepStatus.SUCCESS -> Icons.Rounded.CheckCircle
                                        RuleDebugStepStatus.FAILURE -> Icons.Rounded.Warning
                                        RuleDebugStepStatus.RUNNING -> Icons.Rounded.Build
                                        RuleDebugStepStatus.PENDING -> Icons.Rounded.PlayArrow
                                    },
                                    contentDescription = step.status.displayName,
                                    tint = when (step.status) {
                                        RuleDebugStepStatus.SUCCESS -> palette.accent
                                        RuleDebugStepStatus.FAILURE -> palette.destructiveInk
                                        else -> palette.inkMuted
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = step.stage.displayName,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.inkPrimary
                                )
                            }
                            Text(
                                text = if (step.durationMs > 0) {
                                    "${step.status.displayName} · ${step.durationMs}ms"
                                } else {
                                    step.status.displayName
                                },
                                fontSize = 11.sp,
                                color = palette.inkMuted
                            )
                        }

                        if (step.summary.isNotBlank()) {
                            Text(
                                text = step.summary,
                                fontSize = 13.sp,
                                color = palette.inkSecondary
                            )
                        }

                        if (step.rawPreview.isNotBlank()) {
                            HorizontalDivider(color = palette.cardBorder)
                            Text(
                                text = step.rawPreview.take(400),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = palette.inkMuted,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookSourceItemCard(
    source: BookSourceEntity,
    health: BookSourceHealthStatus,
    palette: AppSkinPalette,
    onToggle: () -> Unit,
    onDebug: () -> Unit,
    onDelete: () -> Unit
) {
    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = source.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Box(
                            modifier = Modifier
                                .clip(CapsuleShape)
                                .background(
                                    when (health) {
                                        BookSourceHealthStatus.HEALTHY -> palette.accent.copy(alpha = 0.14f)
                                        BookSourceHealthStatus.CIRCUIT_OPEN -> palette.destructiveInk.copy(alpha = 0.14f)
                                        else -> palette.cardBorder
                                    }
                                )
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = health.displayName,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = when (health) {
                                    BookSourceHealthStatus.HEALTHY -> palette.accent
                                    BookSourceHealthStatus.CIRCUIT_OPEN -> palette.destructiveInk
                                    else -> palette.inkSecondary
                                }
                            )
                        }
                    }
                    Text(
                        text = "${source.groupName.ifBlank { "未分组" }} · ${source.sourceURL}",
                        fontSize = 11.sp,
                        color = palette.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Switch(
                    checked = source.enabled,
                    onCheckedChange = { onToggle() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.primaryButtonFg,
                        checkedTrackColor = palette.accent,
                        uncheckedThumbColor = palette.inkMuted,
                        uncheckedTrackColor = palette.cardBorder
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LiquidGlassCapsuleButton(
                    onClick = onDebug,
                    palette = palette,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("单源调试", fontSize = 12.sp)
                }
                LiquidGlassIconOrb(
                    onClick = onDelete,
                    palette = palette,
                    contentDescription = "删除书源 ${source.name}"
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
}

@Composable
private fun ImportBookSourceDialog(
    palette: AppSkinPalette,
    onImportJsonText: (String) -> Unit,
    onImportUrl: (String) -> Unit,
    onImportFile: () -> Unit,
    onDismiss: () -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.cardElevated,
        titleContentColor = palette.inkPrimary,
        textContentColor = palette.inkSecondary,
        title = { Text("导入 Legado 3.0 书源") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "粘贴书源 JSON（对象或数组）或 HTTPS 订阅地址，也可选择本地 JSON 文件。",
                    fontSize = 12.sp,
                    color = palette.inkSecondary
                )
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("粘贴 JSON 或 https://...") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
                LiquidGlassCapsuleButton(
                    onClick = onImportFile,
                    palette = palette,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("从本地文件选择 .json")
                }
            }
        },
        confirmButton = {
            LiquidGlassProminentButton(
                onClick = {
                    val trimmed = inputText.trim()
                    if (trimmed.startsWith("http://", ignoreCase = true) ||
                        trimmed.startsWith("https://", ignoreCase = true)
                    ) {
                        onImportUrl(trimmed)
                    } else {
                        onImportJsonText(trimmed)
                    }
                },
                enabled = inputText.isNotBlank(),
                palette = palette
            ) {
                Text("导入")
            }
        },
        dismissButton = {
            LiquidGlassIconOrb(
                onClick = onDismiss,
                palette = palette,
                contentDescription = "取消"
            ) {
                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    )
}

@Composable
private fun SourceFilterChip(
    label: String,
    selected: Boolean,
    palette: AppSkinPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 40.dp)
            .clip(CapsuleShape)
            .background(if (selected) palette.accent.copy(alpha = 0.14f) else palette.cardSurface)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) palette.accent else palette.inkPrimary,
            maxLines = 1
        )
    }
}
