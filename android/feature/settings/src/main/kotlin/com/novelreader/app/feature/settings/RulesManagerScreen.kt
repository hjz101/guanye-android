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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.model.HighlightInkColor
import com.novelreader.app.core.model.HighlightRuleEntity
import com.novelreader.app.core.model.HighlightRuleStyle
import com.novelreader.app.core.model.ReplaceRuleEntity
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.theme.ThemeColorUtils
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
 * Replace & Highlight Rules Manager screen (`HideMainDockEffect(active = true)`):
 * - Segmented tabs: 替换规则 / 高亮规则
 * - Full create / edit / toggle / delete + Legado JSON import / export
 */
@Composable
fun RulesManagerScreen(
    replaceRules: List<ReplaceRuleEntity> = emptyList(),
    highlightRules: List<HighlightRuleEntity> = emptyList(),
    onBack: () -> Unit,
    onSaveReplaceRule: (ReplaceRuleEntity) -> Unit = {},
    onDeleteReplaceRule: (ReplaceRuleEntity) -> Unit = {},
    onSaveHighlightRule: (HighlightRuleEntity) -> Unit = {},
    onDeleteHighlightRule: (HighlightRuleEntity) -> Unit = {},
    onImportReplaceRules: (List<ReplaceRuleEntity>) -> Unit = {},
    onExportReplaceRulesJson: (String) -> Unit = {},
    dockVisibility: DockVisibilityStore? = LocalDockVisibilityStore.current,
    modifier: Modifier = Modifier
) {
    HideMainDockEffect(active = true, dockVisibility = dockVisibility)
    val holder = remember { RulesManagerStateHolder(replaceRules, highlightRules) }
    LaunchedEffect(replaceRules, highlightRules) { holder.setRules(replaceRules, highlightRules) }
    val state by holder.uiState.collectAsState()
    val palette = LocalAppSkinPalette.current

    var editingReplaceRule by remember { mutableStateOf<ReplaceRuleEntity?>(null) }
    var showCreateReplaceDialog by remember { mutableStateOf(false) }
    var editingHighlightRule by remember { mutableStateOf<HighlightRuleEntity?>(null) }
    var showCreateHighlightDialog by remember { mutableStateOf(false) }
    var showImportJsonDialog by remember { mutableStateOf(false) }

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
                                text = "替换与高亮规则",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.inkPrimary
                            )
                            Text(
                                text = "替换 ${state.replaceRules.size} 条 · 高亮 ${state.highlightRules.size} 条",
                                fontSize = 12.sp,
                                color = palette.inkMuted
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.activeTab == RulesManagerTab.REPLACE) {
                            LiquidGlassIconOrb(
                                onClick = { onExportReplaceRulesJson(holder.exportLegadoReplaceRulesJson()) },
                                palette = palette,
                                contentDescription = "导出 Legado 替换规则 JSON"
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                        LiquidGlassIconOrb(
                            onClick = {
                                if (state.activeTab == RulesManagerTab.REPLACE) showCreateReplaceDialog = true
                                else showCreateHighlightDialog = true
                            },
                            palette = palette,
                            contentDescription = "新建规则"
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

            item(key = "tabs") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlassSurface(palette = palette, shape = CapsuleShape, interactive = true)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        RulesManagerTab.entries.forEach { tab ->
                            val selected = state.activeTab == tab
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 44.dp)
                                    .clip(CapsuleShape)
                                    .background(
                                        if (selected) palette.accent.copy(alpha = 0.14f)
                                        else palette.cardSurface.copy(alpha = 0f)
                                    )
                                    .clickable { holder.selectTab(tab) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tab.displayName,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) palette.accent else palette.inkPrimary
                                )
                            }
                        }
                    }

                    if (state.activeTab == RulesManagerTab.REPLACE) {
                        LiquidGlassCapsuleButton(
                            onClick = { showImportJsonDialog = true },
                            palette = palette,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("导入 Legado 替换净化 JSON", fontSize = 12.sp)
                        }
                    }

                    state.statusMessage?.let { msg ->
                        Text(text = msg, fontSize = 12.sp, color = palette.accent)
                    }
                }
            }

            if (state.activeTab == RulesManagerTab.REPLACE) {
                if (state.replaceRules.isEmpty()) {
                    item(key = "empty_replace") {
                        GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "暂无替换净化规则，点击右上角「+」新建或导入 Legado JSON。",
                                fontSize = 13.sp,
                                color = palette.inkSecondary,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else {
                    items(state.replaceRules, key = { it.id }) { rule ->
                        GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = rule.name,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${if (rule.isRegex) "正则" else "文本"}：${rule.pattern} → ${rule.replacement.ifEmpty { "(删除)" }}",
                                        fontSize = 12.sp,
                                        color = palette.inkSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                LiquidGlassIconOrb(
                                    onClick = { editingReplaceRule = rule },
                                    palette = palette,
                                    contentDescription = "编辑 ${rule.name}"
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Switch(
                                    checked = rule.isEnabled,
                                    onCheckedChange = {
                                        holder.toggleReplaceRule(rule.id)
                                        onSaveReplaceRule(rule.copy(isEnabled = !rule.isEnabled))
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = palette.primaryButtonFg,
                                        checkedTrackColor = palette.accent,
                                        uncheckedThumbColor = palette.inkMuted,
                                        uncheckedTrackColor = palette.cardBorder
                                    )
                                )
                                LiquidGlassIconOrb(
                                    onClick = {
                                        holder.deleteReplaceRule(rule.id)
                                        onDeleteReplaceRule(rule)
                                    },
                                    palette = palette,
                                    contentDescription = "删除 ${rule.name}"
                                ) {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = null,
                                        tint = palette.destructiveInk,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                if (state.highlightRules.isEmpty()) {
                    item(key = "empty_highlight") {
                        GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "暂无自定义高亮规则，点击右上角「+」新建对话/系统提示染色规则。",
                                fontSize = 13.sp,
                                color = palette.inkSecondary,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else {
                    items(state.highlightRules, key = { it.id }) { rule ->
                        val swatch = remember(rule.colorHex) {
                            ThemeColorUtils.parseHexColor(rule.colorHex) ?: palette.accent
                        }
                        GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = rule.name,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.inkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${rule.style.displayName} · ${rule.pattern}",
                                        fontSize = 12.sp,
                                        color = palette.inkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                LiquidGlassIconOrb(
                                    onClick = { editingHighlightRule = rule },
                                    palette = palette,
                                    contentDescription = "编辑 ${rule.name}"
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Switch(
                                    checked = rule.isEnabled,
                                    onCheckedChange = {
                                        holder.toggleHighlightRule(rule.id)
                                        onSaveHighlightRule(rule.copy(isEnabled = !rule.isEnabled))
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = palette.primaryButtonFg,
                                        checkedTrackColor = palette.accent,
                                        uncheckedThumbColor = palette.inkMuted,
                                        uncheckedTrackColor = palette.cardBorder
                                    )
                                )
                                LiquidGlassIconOrb(
                                    onClick = {
                                        holder.deleteHighlightRule(rule.id)
                                        onDeleteHighlightRule(rule)
                                    },
                                    palette = palette,
                                    contentDescription = "删除 ${rule.name}"
                                ) {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = null,
                                        tint = palette.destructiveInk,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showCreateReplaceDialog || editingReplaceRule != null) {
            ReplaceRuleEditorDialog(
                existing = editingReplaceRule,
                palette = palette,
                onSave = { name, pattern, replacement, isRegex, scope ->
                    val updated = editingReplaceRule?.copy(
                        name = name,
                        pattern = pattern,
                        replacement = replacement,
                        isRegex = isRegex,
                        scope = scope
                    ) ?: holder.createNewReplaceRule(name, pattern, replacement, isRegex, scope)
                    holder.upsertReplaceRule(updated)
                    onSaveReplaceRule(updated)
                    showCreateReplaceDialog = false
                    editingReplaceRule = null
                },
                onDismiss = {
                    showCreateReplaceDialog = false
                    editingReplaceRule = null
                }
            )
        }

        if (showCreateHighlightDialog || editingHighlightRule != null) {
            HighlightRuleEditorDialog(
                existing = editingHighlightRule,
                palette = palette,
                onSave = { name, pattern, isRegex, color, style, scope ->
                    val updated = editingHighlightRule?.copy(
                        name = name,
                        pattern = pattern,
                        isRegex = isRegex,
                        colorHex = color.hex,
                        styleRaw = style.rawValue,
                        scope = scope
                    ) ?: holder.createNewHighlightRule(name, pattern, isRegex, color, style, scope)
                    holder.upsertHighlightRule(updated)
                    onSaveHighlightRule(updated)
                    showCreateHighlightDialog = false
                    editingHighlightRule = null
                },
                onDismiss = {
                    showCreateHighlightDialog = false
                    editingHighlightRule = null
                }
            )
        }

        if (showImportJsonDialog) {
            var jsonInput by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showImportJsonDialog = false },
                containerColor = palette.cardElevated,
                titleContentColor = palette.inkPrimary,
                textContentColor = palette.inkSecondary,
                title = { Text("导入 Legado 替换规则 JSON") },
                text = {
                    OutlinedTextField(
                        value = jsonInput,
                        onValueChange = { jsonInput = it },
                        placeholder = { Text("粘贴单个对象或数组 JSON...") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    LiquidGlassProminentButton(
                        onClick = {
                            holder.importLegadoReplaceRulesJson(jsonInput).onSuccess { imported ->
                                onImportReplaceRules(imported)
                                showImportJsonDialog = false
                            }
                        },
                        enabled = jsonInput.isNotBlank(),
                        palette = palette
                    ) { Text("导入") }
                },
                dismissButton = {
                    LiquidGlassIconOrb(
                        onClick = { showImportJsonDialog = false },
                        palette = palette,
                        contentDescription = "取消"
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            )
        }
    }
}

@Composable
private fun ReplaceRuleEditorDialog(
    existing: ReplaceRuleEntity?,
    palette: AppSkinPalette,
    onSave: (name: String, pattern: String, replacement: String, isRegex: Boolean, scope: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var pattern by remember { mutableStateOf(existing?.pattern.orEmpty()) }
    var replacement by remember { mutableStateOf(existing?.replacement.orEmpty()) }
    var isRegex by remember { mutableStateOf(existing?.isRegex ?: true) }
    var scope by remember { mutableStateOf(existing?.scope.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.cardElevated,
        titleContentColor = palette.inkPrimary,
        textContentColor = palette.inkSecondary,
        title = { Text(if (existing == null) "新建替换规则" else "编辑替换规则") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("规则名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = pattern, onValueChange = { pattern = it }, label = { Text("匹配内容 / 正则") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = replacement, onValueChange = { replacement = it }, label = { Text("替换为（留空即删除）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = scope, onValueChange = { scope = it }, label = { Text("作用域书名（留空全局生效）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("启用正则表达式", fontSize = 13.sp, color = palette.inkPrimary)
                    Switch(checked = isRegex, onCheckedChange = { isRegex = it })
                }
            }
        },
        confirmButton = {
            LiquidGlassProminentButton(
                onClick = { onSave(name.trim().ifEmpty { pattern.trim() }, pattern.trim(), replacement, isRegex, scope.trim()) },
                enabled = pattern.isNotBlank(),
                palette = palette
            ) { Text("保存") }
        },
        dismissButton = {
            LiquidGlassIconOrb(onClick = onDismiss, palette = palette, contentDescription = "取消") {
                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    )
}

@Composable
private fun HighlightRuleEditorDialog(
    existing: HighlightRuleEntity?,
    palette: AppSkinPalette,
    onSave: (name: String, pattern: String, isRegex: Boolean, color: HighlightInkColor, style: HighlightRuleStyle, scope: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var pattern by remember { mutableStateOf(existing?.pattern.orEmpty()) }
    var isRegex by remember { mutableStateOf(existing?.isRegex ?: false) }
    var color by remember {
        mutableStateOf(HighlightInkColor.fromHex(existing?.colorHex) ?: HighlightInkColor.CINNABAR)
    }
    var style by remember { mutableStateOf(existing?.style ?: HighlightRuleStyle.TEXT_COLOR) }
    var scope by remember { mutableStateOf(existing?.scope.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.cardElevated,
        titleContentColor = palette.inkPrimary,
        textContentColor = palette.inkSecondary,
        title = { Text(if (existing == null) "新建高亮规则" else "编辑高亮规则") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("规则名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = pattern, onValueChange = { pattern = it }, label = { Text("匹配词 / 正则") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = scope, onValueChange = { scope = it }, label = { Text("作用域书名（留空全局）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HighlightInkColor.entries.forEach { ink ->
                        val selected = ink == color
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 36.dp)
                                .clip(CapsuleShape)
                                .background(if (selected) palette.accent.copy(alpha = 0.16f) else palette.groupedCanvas)
                                .clickable { color = ink }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(ink.displayName, fontSize = 12.sp, color = if (selected) palette.accent else palette.inkPrimary)
                        }
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HighlightRuleStyle.entries.forEach { st ->
                        val selected = st == style
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 36.dp)
                                .clip(CapsuleShape)
                                .background(if (selected) palette.accent.copy(alpha = 0.16f) else palette.groupedCanvas)
                                .clickable { style = st }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(st.displayName, fontSize = 12.sp, color = if (selected) palette.accent else palette.inkPrimary)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("启用正则表达式", fontSize = 13.sp, color = palette.inkPrimary)
                    Switch(checked = isRegex, onCheckedChange = { isRegex = it })
                }
            }
        },
        confirmButton = {
            LiquidGlassProminentButton(
                onClick = { onSave(name.trim().ifEmpty { pattern.trim() }, pattern.trim(), isRegex, color, style, scope.trim()) },
                enabled = pattern.isNotBlank(),
                palette = palette
            ) { Text("保存") }
        },
        dismissButton = {
            LiquidGlassIconOrb(onClick = onDismiss, palette = palette, contentDescription = "取消") {
                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    )
}
