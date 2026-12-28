package com.novelreader.app.feature.reader

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RecordVoiceOver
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.model.CharacterEntity
import com.novelreader.app.core.model.WorldbuildingEntryEntity
import com.novelreader.app.core.reader.ReaderJumpOrigin
import com.novelreader.app.core.reader.tts.AiDualHostPodcastEngine
import com.novelreader.app.core.reader.tts.AiPodcastEpisode
import com.novelreader.app.core.reader.tts.PodcastHostSlot
import com.novelreader.app.core.reader.tts.TtsPronunciationStore
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.liquidGlassSurface
import kotlinx.coroutines.delay

/**
 * Floating Liquid Glass "返回原位" capsule surfaced after non-sequential chapter jumps
 * (TOC, in-book search, bookmark, foreshadowing), mirroring iOS `ReaderJumpBackCapsuleHostView.swift`.
 */
@Composable
fun ReaderJumpBackCapsule(
    origin: ReaderJumpOrigin?,
    stackDepth: Int,
    onJumpBack: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    AnimatedVisibility(
        visible = origin != null,
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
        modifier = modifier
    ) {
        val current = origin ?: return@AnimatedVisibility
        val label = remember(current) {
            val trimmed = current.chapterTitle.trim()
            if (trimmed.isNotEmpty() && trimmed.length <= 12) "返回原位 · $trimmed"
            else "返回原位 · 第 ${current.chapterIndex + 1} 章"
        }

        Row(
            modifier = Modifier
                .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(50)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(RoundedCornerShape(topStart = 50f, bottomStart = 50f))
                    .semantics {
                        role = Role.Button
                        contentDescription = label
                    }
                    .clickable(onClick = onJumpBack)
                    .padding(start = 14.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Undo,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = label,
                    color = palette.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (stackDepth > 1) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(palette.accent)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stackDepth.toString(),
                            color = palette.primaryButtonFg,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(18.dp)
                    .background(palette.cardBorder.copy(alpha = 0.5f))
            )

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .semantics {
                        role = Role.Button
                        contentDescription = "关闭返回原位提示"
                    }
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = palette.inkMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

data class MatchedReaderEntityChip(
    val id: String,
    val label: String,
    val isCharacter: Boolean
)

/**
 * Zero-latency matched character & worldbuilding entity strip for the active reading page/paragraph.
 */
@Composable
fun ReaderParagraphEntityChipsStrip(
    pageText: String,
    characters: List<CharacterEntity>,
    worldbuildingEntries: List<WorldbuildingEntryEntity>,
    onSelectCharacter: () -> Unit,
    onSelectWorldbuilding: () -> Unit,
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    val chips = remember(pageText, characters, worldbuildingEntries) {
        if (pageText.isBlank()) {
            emptyList()
        } else {
            val matched = ArrayList<MatchedReaderEntityChip>()
            for (ch in characters) {
                val names = listOf(ch.name) + ch.aliasList
                if (names.any { n -> n.length >= 2 && pageText.contains(n) }) {
                    matched.add(MatchedReaderEntityChip(id = "char_${ch.id}", label = ch.name, isCharacter = true))
                }
            }
            for (wb in worldbuildingEntries) {
                if (wb.name.length >= 2 && pageText.contains(wb.name)) {
                    matched.add(MatchedReaderEntityChip(id = "wb_${wb.id}", label = wb.name, isCharacter = false))
                }
            }
            matched.distinctBy { it.label }.take(8)
        }
    }

    if (chips.isEmpty()) return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        chips.forEach { chip ->
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(RoundedCornerShape(50))
                    .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(50))
                    .semantics {
                        role = Role.Button
                        contentDescription = chip.label
                    }
                    .clickable {
                        if (chip.isCharacter) onSelectCharacter() else onSelectWorldbuilding()
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = if (chip.isCharacter) Icons.Rounded.Person else Icons.Rounded.Public,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = chip.label,
                    color = palette.inkPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Floating AI Companion Mascot Orb + expandable inline quick card, mirroring `ReaderAIMascotOrb.swift`.
 */
@Composable
fun ReaderAiMascotOrb(
    bookTitle: String,
    chapterTitle: String,
    onOpenAiCompanion: () -> Unit,
    onOpenDualHostPodcast: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes mascotDrawableResId: Int? = null,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    var expanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 })
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(22.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "AI 伴读灵狐 · 零剧透",
                        color = palette.inkPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { expanded = false },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "收起伴读卡片",
                            tint = palette.inkMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Text(
                    text = "当前定位：《$bookTitle》${chapterTitle.ifEmpty { "当前章" }}",
                    color = palette.inkSecondary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LiquidGlassCapsuleButton(
                        onClick = {
                            expanded = false
                            onOpenAiCompanion()
                        },
                        palette = palette,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                        Text("对话伴读", color = palette.inkPrimary, fontSize = 12.sp, maxLines = 1)
                    }
                    LiquidGlassCapsuleButton(
                        onClick = {
                            expanded = false
                            onOpenDualHostPodcast()
                        },
                        palette = palette,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Podcasts, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                        Text("双人播客", color = palette.inkPrimary, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }

        LiquidGlassIconOrb(
            onClick = { expanded = !expanded },
            palette = palette,
            tint = if (expanded) palette.accent.copy(alpha = 0.22f) else null,
            contentDescription = "AI 伴读浮球"
        ) {
            if (mascotDrawableResId != null) {
                Image(
                    painter = painterResource(id = mascotDrawableResId),
                    contentDescription = "AI 伴读吉祥物",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = palette.accent
                )
            }
        }
    }
}

/**
 * Liquid Glass sheet for managing TTS-only polyphone & proper-noun pronunciation overrides
 * (mirroring `TTSPronunciationSheet.swift`).
 */
@Composable
fun TtsPronunciationSheet(
    store: TtsPronunciationStore,
    bookId: String?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    val enabled by store.isEnabled.collectAsState()
    val allRules by store.rules.collectAsState()
    val visibleRules = remember(allRules, bookId) { store.rulesForBook(bookId) }

    var sourceInput by remember { mutableStateOf("") }
    var spokenInput by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                Text("TTS 发音纠偏词典", color = palette.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = palette.inkPrimary)
            }
        }

        HorizontalDivider(color = palette.cardBorder.copy(alpha = 0.5f))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("仅朗读时替换（不改原文）", color = palette.inkPrimary, fontSize = 13.sp)
            Switch(
                checked = enabled,
                onCheckedChange = { store.setEnabled(it) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.primaryButtonFg,
                    checkedTrackColor = palette.accent
                )
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = sourceInput,
                onValueChange = { sourceInput = it },
                label = { Text("原文词", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = spokenInput,
                onValueChange = { spokenInput = it },
                label = { Text("读作", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            LiquidGlassCapsuleButton(
                onClick = {
                    if (store.upsertRule(sourceInput, spokenInput, bookId = bookId)) {
                        sourceInput = ""
                        spokenInput = ""
                    }
                },
                palette = palette
            ) {
                Text("添加", color = palette.accent, fontSize = 12.sp)
            }
        }

        LiquidGlassCapsuleButton(
            onClick = { store.installClassicPresets() },
            palette = palette,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "一键载入 20 条古籍/历史多音字预设（单于、龟兹、冒顿…）",
                color = palette.inkPrimary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 220.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            items(visibleRules, key = { it.id }) { rule ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.cardSurface)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${rule.source} → ${rule.spoken}",
                            color = if (rule.isEnabled) palette.inkPrimary else palette.inkMuted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        if (rule.note.isNotBlank()) {
                            Text(text = rule.note, color = palette.inkSecondary, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                    Switch(
                        checked = rule.isEnabled,
                        onCheckedChange = { store.toggleRule(rule.id) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = palette.primaryButtonFg,
                            checkedTrackColor = palette.accent
                        )
                    )
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { store.deleteRule(rule.id) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除规则", tint = palette.inkMuted)
                    }
                }
            }
        }
    }
}

/**
 * NotebookLM-style Dual-Host AI Podcast Sheet (mirroring `AIDualHostPodcastSheet.swift`).
 */
@Composable
fun AiDualHostPodcastSheet(
    bookId: String,
    bookTitle: String,
    chapterRangeLabel: String,
    contextHighlights: List<String>,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    var episode by remember(bookId, chapterRangeLabel) {
        mutableStateOf<AiPodcastEpisode?>(
            AiDualHostPodcastEngine.generateOfflineEpisode(
                bookId = bookId,
                bookTitle = bookTitle,
                chapterRangeLabel = chapterRangeLabel,
                keyHighlights = contextHighlights
            )
        )
    }
    var isPlaying by remember { mutableStateOf(false) }
    var activeTurnIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(isPlaying, activeTurnIndex, episode) {
        val currentEp = episode ?: return@LaunchedEffect
        if (isPlaying && currentEp.turns.isNotEmpty()) {
            delay(2600L)
            if (activeTurnIndex + 1 < currentEp.turns.size) {
                activeTurnIndex++
            } else {
                isPlaying = false
                activeTurnIndex = 0
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Podcasts, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                Text("AI 双人书房播客", color = palette.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = palette.inkPrimary)
            }
        }

        HorizontalDivider(color = palette.cardBorder.copy(alpha = 0.5f))

        val ep = episode
        if (ep != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(ep.title, color = palette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "${ep.turns.size} 轮对谈 · 约 ${ep.formattedDuration} · 零剧透边界",
                        color = palette.inkSecondary,
                        fontSize = 11.sp
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                LiquidGlassCapsuleButton(
                    onClick = { isPlaying = !isPlaying },
                    palette = palette
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(if (isPlaying) "暂停" else "播报", color = palette.inkPrimary, fontSize = 12.sp)
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                items(ep.turns.indices.toList(), key = { ep.turns[it].id }) { idx ->
                    val turn = ep.turns[idx]
                    val isCurrent = isPlaying && idx == activeTurnIndex
                    val isHostA = turn.host == PodcastHostSlot.HOST_A
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isCurrent) palette.accent.copy(alpha = 0.14f) else palette.cardSurface)
                            .border(
                                width = 1.dp,
                                color = if (isCurrent) palette.accent else palette.cardBorder,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                activeTurnIndex = idx
                                isPlaying = true
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = if (isHostA) "${turn.speakerName} · 主持" else "${turn.speakerName} · 嘉宾",
                            color = if (isHostA) palette.accent else palette.inkSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = turn.text,
                            color = palette.inkPrimary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    }
                }
            }
        }
    }
}
