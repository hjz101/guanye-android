package com.novelreader.app.feature.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.model.CharacterEntity
import com.novelreader.app.core.model.ForeshadowingEntity
import com.novelreader.app.core.model.ForeshadowingStatus
import com.novelreader.app.core.model.WorldbuildingCategory
import com.novelreader.app.core.model.WorldbuildingEntryEntity
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import java.util.UUID
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class AiCompanionUiMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val content: String,
    val reasoning: String = "",
    val isStreaming: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

sealed class AiCompanionStreamDelta {
    data class Text(val delta: String) : AiCompanionStreamDelta()
    data class Reasoning(val delta: String) : AiCompanionStreamDelta()
    data object Completed : AiCompanionStreamDelta()
    data class Error(val message: String) : AiCompanionStreamDelta()
}

data class CharacterGraphNode(
    val id: String,
    val name: String,
    val role: String,
    val xRatio: Float,
    val yRatio: Float,
    val appearanceCount: Int
)

data class CharacterGraphEdge(
    val fromId: String,
    val toId: String,
    val label: String
)

/**
 * Pure deterministic circular/hub node & relationship edge layout for [CharacterRelationGraphSheet].
 */
object CharacterGraphLayout {
    fun computeLayout(characters: List<CharacterEntity>): Pair<List<CharacterGraphNode>, List<CharacterGraphEdge>> {
        if (characters.isEmpty()) return emptyList<CharacterGraphNode>() to emptyList()
        val limited = characters.take(12)
        val nodes = if (limited.size == 1) {
            val c = limited[0]
            listOf(
                CharacterGraphNode(
                    id = c.id,
                    name = c.name,
                    role = c.role,
                    xRatio = 0.5f,
                    yRatio = 0.5f,
                    appearanceCount = maxOf(1, c.appearanceChapters.size)
                )
            )
        } else {
            val hub = limited.first()
            val satellites = limited.drop(1)
            val result = ArrayList<CharacterGraphNode>(limited.size)
            result.add(
                CharacterGraphNode(
                    id = hub.id,
                    name = hub.name,
                    role = hub.role,
                    xRatio = 0.5f,
                    yRatio = 0.5f,
                    appearanceCount = maxOf(1, hub.appearanceChapters.size)
                )
            )
            val radiusX = 0.34f
            val radiusY = 0.36f
            satellites.forEachIndexed { idx, c ->
                val angle = -PI / 2.0 + (2.0 * PI * idx) / satellites.size.toDouble()
                result.add(
                    CharacterGraphNode(
                        id = c.id,
                        name = c.name,
                        role = c.role,
                        xRatio = (0.5 + radiusX * cos(angle)).toFloat().coerceIn(0.12f, 0.88f),
                        yRatio = (0.5 + radiusY * sin(angle)).toFloat().coerceIn(0.14f, 0.86f),
                        appearanceCount = maxOf(1, c.appearanceChapters.size)
                    )
                )
            }
            result
        }

        val edges = ArrayList<CharacterGraphEdge>()
        val seenPairs = HashSet<String>()
        for (i in limited.indices) {
            val src = limited[i]
            val notes = src.relationshipNotes
            for (j in limited.indices) {
                if (i == j) continue
                val dst = limited[j]
                val mentioned = notes.contains(dst.name) || dst.aliasList.any { it.length >= 2 && notes.contains(it) }
                if (mentioned) {
                    val key = if (src.id < dst.id) "${src.id}|${dst.id}" else "${dst.id}|${src.id}"
                    if (seenPairs.add(key)) {
                        edges.add(CharacterGraphEdge(src.id, dst.id, dst.role.ifBlank { "关联" }))
                    }
                }
            }
        }
        // Connect hub to unconnected nodes so graph remains cohesive
        if (limited.size > 1 && edges.isEmpty()) {
            val hub = limited.first()
            for (sat in limited.drop(1)) {
                edges.add(CharacterGraphEdge(hub.id, sat.id, sat.role.ifBlank { "同书登场" }))
            }
        }
        return nodes to edges
    }
}

/**
 * Phase 4 AI Reading Companion Sheet (SSE streaming chat, spoiler-free quick prompts, cancel & clear).
 */
@Composable
fun AiReadingCompanionSheet(
    messages: List<AiCompanionUiMessage>,
    isStreaming: Boolean,
    errorMessage: String?,
    onSendPrompt: (String) -> Unit,
    onCancelStream: () -> Unit,
    onClearChat: () -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette
) {
    var draft by remember { mutableStateOf("") }
    val quickPrompts = listOf("无剧透回顾", "解析本段", "梳理人物", "分析伏笔")

    Phase3SheetFrame(title = "AI 伴读（无剧透守护）", onClose = onClose, palette = palette) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                quickPrompts.forEach { prompt ->
                    LiquidGlassCapsuleButton(
                        onClick = { onSendPrompt(prompt) },
                        enabled = !isStreaming,
                        palette = palette
                    ) {
                        Text(prompt, color = palette.inkPrimary, fontSize = 12.sp)
                    }
                }
                if (messages.isNotEmpty() && !isStreaming) {
                    LiquidGlassCapsuleButton(onClick = onClearChat, palette = palette) {
                        Text("清空", color = palette.inkSecondary, fontSize = 12.sp)
                    }
                }
            }

            if (messages.isEmpty()) {
                Text(
                    text = "仅基于已读章节对话，绝不泄露后续剧情。点击上方快捷提示或输入问题开始。",
                    color = palette.inkSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (msg.isUser) palette.accent.copy(alpha = 0.14f) else palette.cardSurface)
                                .border(1.dp, palette.cardBorder, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (msg.isUser) "你" else "观页 AI",
                                color = if (msg.isUser) palette.accent else palette.inkSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (msg.reasoning.isNotBlank()) {
                                Text(
                                    text = msg.reasoning,
                                    color = palette.inkMuted,
                                    fontSize = 11.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = msg.content.ifEmpty { if (msg.isStreaming) "思考中…" else "" },
                                color = palette.inkPrimary,
                                fontSize = 13.sp,
                                lineHeight = 19.sp
                            )
                        }
                    }
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Text(errorMessage, color = palette.destructiveInk, fontSize = 12.sp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("向 AI 伴读提问…", color = palette.inkMuted, fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                if (isStreaming) {
                    LiquidGlassCapsuleButton(onClick = onCancelStream, palette = palette) {
                        CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        Icon(Icons.Rounded.StopCircle, contentDescription = "停止生成", tint = palette.destructiveInk)
                    }
                } else {
                    LiquidGlassProminentButton(
                        onClick = {
                            if (draft.isNotBlank()) {
                                onSendPrompt(draft.trim())
                                draft = ""
                            }
                        },
                        palette = palette
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "发送", tint = palette.primaryButtonFg)
                    }
                }
            }
        }
    }
}

/**
 * Phase 4 Character Relation Graph & Appearance Timeline Sheet (Compose Canvas strictly using palette tokens).
 */
@Composable
fun CharacterRelationGraphSheet(
    characters: List<CharacterEntity>,
    onAddCharacter: (name: String, role: String, aliases: String, relations: String) -> Unit,
    onDeleteCharacter: (String) -> Unit,
    onJumpChapter: (Int) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette
) {
    val (nodes, edges) = remember(characters) { CharacterGraphLayout.computeLayout(characters) }
    var selectedNodeId by remember(characters) { mutableStateOf(nodes.firstOrNull()?.id) }
    var nameDraft by remember { mutableStateOf("") }
    var roleDraft by remember { mutableStateOf("") }
    var relationDraft by remember { mutableStateOf("") }
    val selectedCharacter = characters.firstOrNull { it.id == selectedNodeId }

    Phase3SheetFrame(title = "人物关系图谱 (${characters.size})", onClose = onClose, palette = palette) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (nodes.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.cardSurface)
                        .border(1.dp, palette.cardBorder, RoundedCornerShape(16.dp))
                        .pointerInput(nodes) {
                            detectTapGestures { tap ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val hit = nodes.minByOrNull { node ->
                                    hypot(node.xRatio * w - tap.x, node.yRatio * h - tap.y)
                                }
                                if (hit != null) selectedNodeId = hit.id
                            }
                        }
                ) {
                    val nodeMap = remember(nodes) { nodes.associateBy { it.id } }
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        edges.forEach { edge ->
                            val from = nodeMap[edge.fromId] ?: return@forEach
                            val to = nodeMap[edge.toId] ?: return@forEach
                            drawLine(
                                color = palette.cardBorder,
                                start = Offset(from.xRatio * size.width, from.yRatio * size.height),
                                end = Offset(to.xRatio * size.width, to.yRatio * size.height),
                                strokeWidth = 2.5f,
                                cap = StrokeCap.Round
                            )
                        }
                        nodes.forEach { node ->
                            val center = Offset(node.xRatio * size.width, node.yRatio * size.height)
                            val isSelected = node.id == selectedNodeId
                            val radius = if (isSelected) 22f else 17f
                            drawCircle(
                                color = if (isSelected) palette.accent else palette.cardElevated,
                                radius = radius,
                                center = center
                            )
                            drawCircle(
                                color = if (isSelected) palette.accent else palette.inkSecondary,
                                radius = radius,
                                center = center,
                                style = Stroke(width = 2.5f)
                            )
                        }
                    }
                    // Accessible node labels row at bottom of canvas
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        nodes.forEach { node ->
                            val isSelected = node.id == selectedNodeId
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 32.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) palette.accent.copy(alpha = 0.2f) else palette.cardElevated)
                                    .border(1.dp, if (isSelected) palette.accent else palette.cardBorder, RoundedCornerShape(10.dp))
                                    .clickable { selectedNodeId = node.id }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(node.name, color = if (isSelected) palette.accent else palette.inkPrimary, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            if (selectedCharacter != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.cardSurface)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${selectedCharacter.name}${if (selectedCharacter.role.isNotBlank()) " · ${selectedCharacter.role}" else ""}",
                            color = palette.inkPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (selectedCharacter.relationshipNotes.isNotBlank()) {
                            Text(selectedCharacter.relationshipNotes, color = palette.inkSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            text = "首次登场：第 ${selectedCharacter.firstChapterIndex + 1} 章（点击跳转）",
                            color = palette.accent,
                            fontSize = 11.sp,
                            modifier = Modifier.clickable { onJumpChapter(selectedCharacter.firstChapterIndex) }
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { onDeleteCharacter(selectedCharacter.id) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除人物", tint = palette.inkMuted)
                    }
                }
            }

            // Quick add character row
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    placeholder = { Text("人物名", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = roleDraft,
                    onValueChange = { roleDraft = it },
                    placeholder = { Text("身份/阵营", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = relationDraft,
                    onValueChange = { relationDraft = it },
                    placeholder = { Text("关系备注（如：与奥黛丽同属塔罗会）", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                LiquidGlassProminentButton(
                    onClick = {
                        if (nameDraft.isNotBlank()) {
                            onAddCharacter(nameDraft.trim(), roleDraft.trim(), "", relationDraft.trim())
                            nameDraft = ""
                            roleDraft = ""
                            relationDraft = ""
                        }
                    },
                    palette = palette
                ) {
                    Text("添加")
                }
            }
        }
    }
}

/**
 * Phase 4 Foreshadowing Tracker Sheet (`未回收`/`已回收`/`全部`, add clue, resolve, jump chapter).
 */
@Composable
fun ForeshadowingTrackerSheet(
    clues: List<ForeshadowingEntity>,
    onAddClue: (title: String, excerpt: String) -> Unit,
    onResolveClue: (clueId: String, resolutionNote: String) -> Unit,
    onDeleteClue: (String) -> Unit,
    onJumpChapter: (Int) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette
) {
    var filterStatus by remember { mutableStateOf<ForeshadowingStatus?>(ForeshadowingStatus.OPEN) }
    var titleDraft by remember { mutableStateOf("") }
    var excerptDraft by remember { mutableStateOf("") }

    val filtered = remember(clues, filterStatus) {
        if (filterStatus == null) clues else clues.filter { it.status == filterStatus }
    }

    Phase3SheetFrame(title = "伏笔线索追踪 (${clues.size})", onClose = onClose, palette = palette) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(
                    ForeshadowingStatus.OPEN to "未回收",
                    ForeshadowingStatus.RESOLVED to "已回收",
                    null to "全部"
                ).forEach { (status, label) ->
                    val selected = filterStatus == status
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) palette.accent.copy(alpha = 0.18f) else palette.cardSurface)
                            .border(1.dp, if (selected) palette.accent else palette.cardBorder, RoundedCornerShape(12.dp))
                            .clickable { filterStatus = status },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, color = if (selected) palette.accent else palette.inkPrimary, fontSize = 12.sp)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    placeholder = { Text("伏笔标题…", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                LiquidGlassProminentButton(
                    onClick = {
                        if (titleDraft.isNotBlank()) {
                            onAddClue(titleDraft.trim(), excerptDraft.trim())
                            titleDraft = ""
                            excerptDraft = ""
                        }
                    },
                    palette = palette
                ) { Text("记伏笔") }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 200.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filtered, key = { it.id }) { clue ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.cardSurface)
                            .clickable { onJumpChapter(clue.resolvedChapterIndex ?: clue.plantedChapterIndex) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${clue.title} · ${clue.status.displayName}",
                                color = if (clue.status == ForeshadowingStatus.RESOLVED) palette.accent else palette.inkPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "埋设：第 ${clue.plantedChapterIndex + 1} 章" +
                                    (clue.resolvedChapterIndex?.let { " → 回收：第 ${it + 1} 章" } ?: ""),
                                color = palette.inkSecondary,
                                fontSize = 11.sp
                            )
                        }
                        if (clue.status != ForeshadowingStatus.RESOLVED) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable { onResolveClue(clue.id, "已在本章收束") },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.CheckCircleOutline, contentDescription = "标记回收", tint = palette.accent)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable { onDeleteClue(clue.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除伏笔", tint = palette.inkMuted)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Phase 4 Worldbuilding Codex Sheet (`境界`/`势力`/`法宝`/`地点`/`设定`, search + CRUD).
 */
@Composable
fun WorldbuildingCodexSheet(
    entries: List<WorldbuildingEntryEntity>,
    onAddEntry: (category: WorldbuildingCategory, name: String, summary: String) -> Unit,
    onDeleteEntry: (String) -> Unit,
    onJumpChapter: (Int) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette
) {
    var selectedCategory by remember { mutableStateOf<WorldbuildingCategory?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var nameDraft by remember { mutableStateOf("") }
    var summaryDraft by remember { mutableStateOf("") }

    val filtered = remember(entries, selectedCategory, searchQuery) {
        entries.filter { entry ->
            val catOk = selectedCategory == null || entry.category == selectedCategory
            val qOk = searchQuery.isBlank() ||
                entry.name.contains(searchQuery, ignoreCase = true) ||
                entry.summary.contains(searchQuery, ignoreCase = true)
            catOk && qOk
        }
    }

    Phase3SheetFrame(title = "世界观词典 (${entries.size})", onClose = onClose, palette = palette) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val cats: List<WorldbuildingCategory?> = listOf(null) + WorldbuildingCategory.entries
                cats.forEach { cat ->
                    val selected = selectedCategory == cat
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 54.dp, minHeight = 44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) palette.accent.copy(alpha = 0.18f) else palette.cardSurface)
                            .border(1.dp, if (selected) palette.accent else palette.cardBorder, RoundedCornerShape(12.dp))
                            .clickable { selectedCategory = cat }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(cat?.displayName ?: "全部", color = if (selected) palette.accent else palette.inkPrimary, fontSize = 12.sp)
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("检索设定词条…", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    placeholder = { Text("词条名", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(0.45f)
                )
                OutlinedTextField(
                    value = summaryDraft,
                    onValueChange = { summaryDraft = it },
                    placeholder = { Text("设定简介", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(0.55f)
                )
                LiquidGlassProminentButton(
                    onClick = {
                        if (nameDraft.isNotBlank()) {
                            onAddEntry(selectedCategory ?: WorldbuildingCategory.LORE, nameDraft.trim(), summaryDraft.trim())
                            nameDraft = ""
                            summaryDraft = ""
                        }
                    },
                    palette = palette
                ) { Text("新增") }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 180.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filtered, key = { it.id }) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.cardSurface)
                            .clickable { onJumpChapter(entry.firstChapterIndex) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${entry.name} · ${entry.category.displayName}", color = palette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            if (entry.summary.isNotBlank()) {
                                Text(entry.summary, color = palette.inkSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable { onDeleteEntry(entry.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除词条", tint = palette.inkMuted)
                        }
                    }
                }
            }
        }
    }
}
