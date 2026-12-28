package com.novelreader.app.feature.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.model.ReaderNoteEntity
import com.novelreader.app.core.model.VocabularyEntity
import com.novelreader.app.core.reader.ChapterDiffEngine
import com.novelreader.app.core.reader.ContextualBlockKind
import com.novelreader.app.core.reader.ContextualTypesettingEngine
import com.novelreader.app.core.reader.DiffLineKind
import com.novelreader.app.core.reader.InBookSearchEngine
import com.novelreader.app.core.reader.InBookSearchHit
import com.novelreader.app.core.reader.ReviewQuality
import com.novelreader.app.core.reader.RsvpTokenizer
import com.novelreader.app.core.reader.SearchableChapter
import com.novelreader.app.core.reader.Sm2CardState
import com.novelreader.app.core.reader.Sm2ReviewScheduler
import com.novelreader.app.core.reader.StoryPacingAnalyzer
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.liquidGlassSurface
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

// 1. RSVP Speed Reader Sheet (150-900 WPM + ORP focal highlight)
@Composable
fun RsvpSpeedReaderSheet(
    chapterTitle: String,
    chapterText: String,
    onClose: () -> Unit,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    val chunks = remember(chapterText) { RsvpTokenizer.tokenize(chapterText) }
    var wpm by remember { mutableIntStateOf(360) }
    var isPlaying by remember { mutableStateOf(false) }
    var index by remember(chapterText) { mutableIntStateOf(0) }

    LaunchedEffect(isPlaying, index, wpm, chunks) {
        if (isPlaying && chunks.isNotEmpty()) {
            val current = chunks[index.coerceIn(0, chunks.lastIndex)]
            delay(RsvpTokenizer.delayMillisForChunk(current, wpm))
            if (index + 1 < chunks.size) {
                index++
            } else {
                isPlaying = false
            }
        }
    }

    WorkshopSheetCard(title = "RSVP 闪电速读", icon = Icons.Rounded.FlashOn, onClose = onClose, palette = palette) {
        Text(
            text = chapterTitle.ifEmpty { "当前章节" },
            color = palette.inkSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        val current = chunks.getOrNull(index)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(palette.cardSurface)
                .border(1.dp, palette.cardBorder, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (current == null) {
                Text("本章暂无可速读正文", color = palette.inkMuted, fontSize = 14.sp)
            } else {
                val orpText = buildAnnotatedString {
                    val s = current.text
                    val pivot = current.orpIndex.coerceIn(0, s.lastIndex)
                    if (pivot > 0) append(s.substring(0, pivot))
                    withStyle(SpanStyle(color = palette.accent, fontWeight = FontWeight.Bold)) {
                        append(s[pivot])
                    }
                    if (pivot + 1 < s.length) append(s.substring(pivot + 1))
                }
                Text(
                    text = orpText,
                    color = palette.inkPrimary,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }
        }

        val progress = if (chunks.isEmpty()) 0f else (index + 1).toFloat() / chunks.size.toFloat()
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            color = palette.accent,
            trackColor = palette.cardBorder,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("语速 $wpm 字/分", color = palette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text("${(index + 1).coerceAtMost(chunks.size)} / ${chunks.size}", color = palette.inkSecondary, fontSize = 12.sp)
        }
        Slider(
            value = wpm.toFloat(),
            onValueChange = { wpm = (it / 10f).roundToInt() * 10 },
            valueRange = 150f..900f,
            colors = SliderDefaults.colors(
                thumbColor = palette.accent,
                activeTrackColor = palette.accent,
                inactiveTrackColor = palette.cardBorder
            )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LiquidGlassCapsuleButton(
                onClick = { isPlaying = !isPlaying },
                palette = palette,
                modifier = Modifier.weight(1f)
            ) {
                Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, tint = palette.accent)
                Text(if (isPlaying) "暂停" else "开始速读", color = palette.inkPrimary, fontSize = 13.sp)
            }
            LiquidGlassCapsuleButton(
                onClick = {
                    isPlaying = false
                    index = 0
                },
                palette = palette,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Replay, contentDescription = null, tint = palette.inkPrimary)
                Text("从头开始", color = palette.inkPrimary, fontSize = 13.sp)
            }
        }
    }
}

// 2. Focus Ritual Sheet (Pomodoro 15/25/45/60m + Reading Ruler toggle) & Draggable ReadingRulerOverlay
@Composable
fun FocusRitualSheet(
    readingRulerEnabled: Boolean,
    onToggleReadingRuler: (Boolean) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    var selectedMinutes by remember { mutableIntStateOf(25) }
    var remainingSeconds by remember { mutableIntStateOf(25 * 60) }
    var running by remember { mutableStateOf(false) }

    LaunchedEffect(running, remainingSeconds) {
        if (running && remainingSeconds > 0) {
            delay(1000L)
            remainingSeconds--
        } else if (remainingSeconds == 0) {
            running = false
        }
    }

    WorkshopSheetCard(title = "专注番茄与阅读尺", icon = Icons.Rounded.Timer, onClose = onClose, palette = palette) {
        val mins = remainingSeconds / 60
        val secs = remainingSeconds % 60
        Text(
            text = String.format("%02d:%02d", mins, secs),
            color = palette.accent,
            fontSize = 36.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(15, 25, 45, 60).forEach { m ->
                val active = selectedMinutes == m
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) palette.accent.copy(alpha = 0.18f) else palette.cardSurface)
                        .border(1.dp, if (active) palette.accent else palette.cardBorder, RoundedCornerShape(14.dp))
                        .clickable {
                            selectedMinutes = m
                            remainingSeconds = m * 60
                            running = false
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("${m}分", color = if (active) palette.accent else palette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LiquidGlassCapsuleButton(
                onClick = { running = !running },
                palette = palette,
                modifier = Modifier.weight(1f)
            ) {
                Icon(if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, tint = palette.accent)
                Text(if (running) "暂停计时" else "开始专注", color = palette.inkPrimary, fontSize = 13.sp)
            }
            LiquidGlassCapsuleButton(
                onClick = {
                    running = false
                    remainingSeconds = selectedMinutes * 60
                },
                palette = palette,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Replay, contentDescription = null, tint = palette.inkPrimary)
                Text("重置", color = palette.inkPrimary, fontSize = 13.sp)
            }
        }

        HorizontalDivider(color = palette.cardBorder.copy(alpha = 0.45f))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("可拖拽阅读聚焦尺", color = palette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text("上下拖动光带辅助逐行专注阅读", color = palette.inkSecondary, fontSize = 11.sp)
            }
            Switch(
                checked = readingRulerEnabled,
                onCheckedChange = onToggleReadingRuler,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.primaryButtonFg,
                    checkedTrackColor = palette.accent
                )
            )
        }
    }
}

@Composable
fun ReadingRulerOverlay(
    enabled: Boolean,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    if (!enabled) return
    var bandCenterFraction by remember { mutableFloatStateOf(0.45f) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val totalHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val bandHeightPx = 112f
        val topY = (bandCenterFraction * totalHeightPx - bandHeightPx * 0.5f)
            .coerceIn(0f, (totalHeightPx - bandHeightPx).coerceAtLeast(0f))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, topY.roundToInt()) }
                .height(48.dp)
                .background(palette.accent.copy(alpha = 0.12f))
                .border(1.dp, palette.accent.copy(alpha = 0.45f))
                .pointerInput(totalHeightPx) {
                    detectVerticalDragGestures { change, dragAmount ->
                        change.consume()
                        bandCenterFraction = ((bandCenterFraction * totalHeightPx + dragAmount) / totalHeightPx)
                            .coerceIn(0.12f, 0.88f)
                    }
                }
        )
    }
}

// 3. Story Pacing Radar Sheet (Compose Canvas tension + dialogue curves + tap chapter jump)
@Composable
fun StoryPacingRadarSheet(
    chapters: List<ReaderChapterItem>,
    currentChapterIndex: Int,
    onJumpChapter: (Int) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    val points = remember(chapters) {
        StoryPacingAnalyzer.analyze(chapters.take(40).map { Triple(it.index, it.title, it.content) })
    }

    WorkshopSheetCard(title = "剧情节奏雷达", icon = Icons.AutoMirrored.Rounded.ShowChart, onClose = onClose, palette = palette) {
        if (points.isEmpty()) {
            Text("暂无已缓存章节可供节奏分析。", color = palette.inkSecondary, fontSize = 13.sp)
        } else {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.cardSurface)
                    .border(1.dp, palette.cardBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp)
            ) {
                val count = points.size
                val stepX = if (count <= 1) size.width else size.width / (count - 1).toFloat()
                val tensionPath = Path()
                val dialoguePath = Path()
                points.forEachIndexed { idx, pt ->
                    val x = idx * stepX
                    val yT = size.height * (1f - pt.tensionScore.coerceIn(0f, 1f))
                    val yD = size.height * (1f - pt.dialogueRatio.coerceIn(0f, 1f))
                    if (idx == 0) {
                        tensionPath.moveTo(x, yT)
                        dialoguePath.moveTo(x, yD)
                    } else {
                        tensionPath.lineTo(x, yT)
                        dialoguePath.lineTo(x, yD)
                    }
                    if (pt.chapterIndex == currentChapterIndex) {
                        drawCircle(color = palette.accent, radius = 6f, center = Offset(x, yT))
                    }
                }
                drawPath(tensionPath, color = palette.accent, style = Stroke(width = 4f, cap = StrokeCap.Round))
                drawPath(dialoguePath, color = palette.inkSecondary.copy(alpha = 0.6f), style = Stroke(width = 2.5f, cap = StrokeCap.Round))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("— 张力曲线", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text("— 对话密度", color = palette.inkSecondary, fontSize = 11.sp)
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 180.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(points, key = { it.chapterIndex }) { pt ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (pt.chapterIndex == currentChapterIndex) palette.accent.copy(alpha = 0.14f) else palette.cardSurface)
                            .clickable { onJumpChapter(pt.chapterIndex) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = pt.chapterTitle,
                            color = palette.inkPrimary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "张力 ${(pt.tensionScore * 100).roundToInt()}% · ${pt.wordCount}字",
                            color = palette.inkSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

// 4. Chapter Diff Sheet (LCS diff highlighting additions & removals)
@Composable
fun ChapterDiffSheet(
    currentChapterTitle: String,
    currentChapterText: String,
    referenceTitle: String,
    referenceText: String,
    onClose: () -> Unit,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    var customCompareText by remember(referenceText) { mutableStateOf(referenceText) }
    val diff = remember(currentChapterText, customCompareText) {
        ChapterDiffEngine.diffLines(oldText = customCompareText, newText = currentChapterText)
    }

    WorkshopSheetCard(title = "章节文本对比", icon = Icons.AutoMirrored.Rounded.CompareArrows, onClose = onClose, palette = palette) {
        Text(
            text = "对比：$referenceTitle ↔ $currentChapterTitle（+${diff.addedCount} / -${diff.removedCount} / =${diff.equalCount}）",
            color = palette.inkSecondary,
            fontSize = 12.sp,
            maxLines = 2
        )

        OutlinedTextField(
            value = customCompareText,
            onValueChange = { customCompareText = it },
            label = { Text("基准对比文本（可粘贴他源章节）", fontSize = 11.sp) },
            maxLines = 3,
            modifier = Modifier.fillMaxWidth()
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 220.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(diff.lines.indices.toList()) { idx ->
                val line = diff.lines[idx]
                val (prefix, tint, bg) = when (line.kind) {
                    DiffLineKind.ADDED -> Triple("+", palette.accent, palette.accent.copy(alpha = 0.12f))
                    DiffLineKind.REMOVED -> Triple("-", palette.destructiveInk, palette.destructiveInk.copy(alpha = 0.12f))
                    DiffLineKind.EQUAL -> Triple(" ", palette.inkSecondary, palette.cardSurface)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(bg)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(prefix, color = tint, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(line.text, color = palette.inkPrimary, fontSize = 12.sp, lineHeight = 17.sp)
                }
            }
        }
    }
}

// 5. SM-2 Spaced Repetition Review Sheet
private data class ReviewFlashcard(
    val id: String,
    val front: String,
    val back: String,
    val subtitle: String
)

@Composable
fun SpacedRepetitionReviewSheet(
    vocabulary: List<VocabularyEntity>,
    notes: List<ReaderNoteEntity>,
    onClose: () -> Unit,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    val cards = remember(vocabulary, notes) {
        buildList {
            vocabulary.forEach { v ->
                add(ReviewFlashcard("v_${v.id}", v.word, v.definition.ifBlank { v.contextSentence }, v.phonetic))
            }
            notes.forEach { n ->
                add(
                    ReviewFlashcard(
                        "n_${n.id}",
                        n.paragraphExcerpt.ifBlank { n.chapterTitle },
                        n.content,
                        n.chapterTitle
                    )
                )
            }
        }
    }
    var currentIdx by remember { mutableIntStateOf(0) }
    var revealed by remember(currentIdx) { mutableStateOf(false) }
    val cardStates = remember { mutableStateMapOf<String, Sm2CardState>() }
    var lastStatus by remember { mutableStateOf("") }

    WorkshopSheetCard(title = "SM-2 间隔记忆复习", icon = Icons.Rounded.School, onClose = onClose, palette = palette) {
        if (cards.isEmpty()) {
            Text(
                text = "当前书籍暂无生词或批注卡片，长按正文添加批注或生词即可开始间隔复习。",
                color = palette.inkSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 16.dp)
            )
        } else {
            val card = cards[currentIdx % cards.size]
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 130.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.cardSurface)
                    .border(1.dp, palette.cardBorder, RoundedCornerShape(18.dp))
                    .clickable { revealed = !revealed }
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "卡片 ${(currentIdx % cards.size) + 1} / ${cards.size}" +
                        if (card.subtitle.isNotBlank()) " · ${card.subtitle}" else "",
                    color = palette.inkMuted,
                    fontSize = 11.sp
                )
                Text(text = card.front, color = palette.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (revealed) {
                    HorizontalDivider(color = palette.cardBorder.copy(alpha = 0.45f))
                    Text(text = card.back, color = palette.accent, fontSize = 14.sp, lineHeight = 20.sp)
                } else {
                    Text("轻点卡片翻转查看释义/批注", color = palette.inkSecondary, fontSize = 12.sp)
                }
            }

            if (lastStatus.isNotBlank()) {
                Text(lastStatus, color = palette.accent, fontSize = 12.sp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ReviewQuality.entries.forEach { quality ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.cardSurface)
                            .border(1.dp, palette.cardBorder, RoundedCornerShape(12.dp))
                            .clickable {
                                val next = Sm2ReviewScheduler.schedule(
                                    current = cardStates[card.id] ?: Sm2CardState(),
                                    quality = quality
                                )
                                cardStates[card.id] = next
                                lastStatus = "「${quality.displayName}」→ ${next.intervalDays} 天后复习（EF ${String.format("%.2f", next.easeFactor)}）"
                                currentIdx = (currentIdx + 1) % cards.size
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = quality.displayName,
                            color = if (quality == ReviewQuality.AGAIN) palette.destructiveInk else palette.inkPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

// 6. Book Completion Card Sheet (Finishing souvenir card on AppSkinPalette.QuotePaperColors)
@Composable
fun BookCompletionCardSheet(
    bookTitle: String,
    chapterCount: Int,
    estimatedWordCount: Int,
    notesCount: Int,
    defaultQuote: String,
    onExportCompletionCard: (summaryText: String, stars: Int) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    var selectedPaper by remember { mutableStateOf(QuotePaperPreset.PARCHMENT) }
    var ratingStars by remember { mutableIntStateOf(5) }
    var favoriteQuote by remember(defaultQuote) { mutableStateOf(defaultQuote.ifBlank { "掩卷长思，余韵悠长。" }) }

    WorkshopSheetCard(title = "完本纪念卡", icon = Icons.Rounded.AutoStories, onClose = onClose, palette = palette) {
        val colors = selectedPaper.colors
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.paper)
                .border(1.dp, colors.accent.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("观页 · 完本纪念", color = colors.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text("《$bookTitle》", color = colors.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            val estHours = ((estimatedWordCount / 18_000.0).coerceAtLeast(0.2))
            Text(
                text = "共 $chapterCount 章 · 约 ${estimatedWordCount / 1000}K 字 · 约 ${String.format("%.1f", estHours)} 小时 · $notesCount 条批注",
                color = colors.ink.copy(alpha = 0.72f),
                fontSize = 12.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (s in 1..5) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clickable { ratingStars = s },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (s <= ratingStars) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = "$s 星",
                            tint = colors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Text("「$favoriteQuote」", color = colors.ink, fontSize = 13.sp, lineHeight = 20.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuotePaperPreset.entries.forEach { preset ->
                val active = selectedPaper == preset
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(preset.colors.paper)
                        .border(if (active) 2.dp else 1.dp, if (active) palette.accent else palette.cardBorder, RoundedCornerShape(12.dp))
                        .clickable { selectedPaper = preset },
                    contentAlignment = Alignment.Center
                ) {
                    Text(preset.displayName.take(2), color = preset.colors.ink, fontSize = 12.sp)
                }
            }
        }

        OutlinedTextField(
            value = favoriteQuote,
            onValueChange = { favoriteQuote = it },
            label = { Text("完本心头金句", fontSize = 11.sp) },
            maxLines = 2,
            modifier = Modifier.fillMaxWidth()
        )

        LiquidGlassCapsuleButton(
            onClick = {
                val summary = "《$bookTitle》完本纪念 · ${ratingStars}★ · 共 $chapterCount 章\n「$favoriteQuote」"
                onExportCompletionCard(summary, ratingStars)
            },
            palette = palette,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Share, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
            Text("导出完本纪念卡", color = palette.accent, fontSize = 13.sp)
        }
    }
}

// 7. Panic Screen Overlay (Boss-key disguise strictly via AppSkinPalette; triple-tap or top-right exit)
@Composable
fun PanicScreenOverlay(
    onDismiss: () -> Unit,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    var tapCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(tapCount) {
        if (tapCount > 0) {
            delay(850L)
            tapCount = 0
        }
    }

    val mockTasks = remember {
        listOf(
            "Q4 需求评审与里程碑排期确认" to "进行中 · 85%",
            "跨端接口契约联调与性能回归基准" to "进行中 · 60%",
            "周会纪要整理及下周风险项同步" to "待归档",
            "核心模块单元测试覆盖率核查" to "已完成"
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvasTop)
            .statusBarsPadding()
            .navigationBarsPadding()
            .pointerInput(Unit) {
                detectTapGestures {
                    tapCount++
                    if (tapCount >= 3) {
                        tapCount = 0
                        onDismiss()
                    }
                }
            }
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("工作备忘 / 季度进度", color = palette.inkPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text("内部迭代清单 · 连点屏幕三次返回", color = palette.inkSecondary, fontSize = 12.sp)
            }
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("返回", color = palette.inkMuted, fontSize = 12.sp)
            }
        }

        HorizontalDivider(color = palette.cardBorder.copy(alpha = 0.5f))

        mockTasks.forEach { (title, status) ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.cardSurface)
                    .border(1.dp, palette.cardBorder, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(title, color = palette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(status, color = palette.inkSecondary, fontSize = 12.sp)
            }
        }
    }
}

// 8. Contextual Typesetting Sheet (Letter / Poem / System Panel / Dialogue preview + toggle)
@Composable
fun ContextualTypesettingSheet(
    enabled: Boolean,
    chapterText: String,
    onToggleEnabled: (Boolean) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    val blocks = remember(chapterText) {
        ContextualTypesettingEngine.classifyParagraphs(chapterText).take(30)
    }
    val counts = remember(blocks) {
        ContextualBlockKind.entries.associateWith { kind -> blocks.count { it.kind == kind } }
    }

    WorkshopSheetCard(title = "语境精排引擎", icon = Icons.Rounded.Style, onClose = onClose, palette = palette) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("自动识别书信 / 诗词 / 系统面板 / 对话", color = palette.inkPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Switch(
                checked = enabled,
                onCheckedChange = onToggleEnabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.primaryButtonFg,
                    checkedTrackColor = palette.accent
                )
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ContextualBlockKind.entries.filter { it != ContextualBlockKind.PROSE }.forEach { kind ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.cardSurface)
                        .border(1.dp, palette.cardBorder, RoundedCornerShape(10.dp))
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("${kind.displayName.take(2)} ${counts[kind] ?: 0}", color = palette.inkPrimary, fontSize = 11.sp)
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 200.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(blocks, key = { it.paragraphIndex }) { block ->
                val isSpecial = block.kind != ContextualBlockKind.PROSE
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSpecial && enabled) palette.accent.copy(alpha = 0.1f) else palette.cardSurface)
                        .border(
                            1.dp,
                            if (isSpecial && enabled) palette.accent.copy(alpha = 0.45f) else palette.cardBorder,
                            RoundedCornerShape(12.dp)
                        )
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = block.kind.displayName,
                        color = if (isSpecial) palette.accent else palette.inkMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = block.text,
                        color = palette.inkPrimary,
                        fontSize = 12.sp,
                        textAlign = if (block.kind == ContextualBlockKind.POEM && enabled) TextAlign.Center else TextAlign.Start,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

// 9. Physical Book Bridge Sheet (Paper page snippet / OCR text -> exact digital chapter + charOffset jump)
@Composable
fun PhysicalBookBridgeSheet(
    chapters: List<ReaderChapterItem>,
    onJumpHit: (InBookSearchHit) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    var snippet by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<InBookSearchHit>>(emptyList()) }

    WorkshopSheetCard(title = "纸书扫段接力", icon = Icons.Rounded.Search, onClose = onClose, palette = palette) {
        Text(
            text = "输入纸质书当前页的任意一句正文（或 OCR 识别片段），立即同步电子书精准位置。",
            color = palette.inkSecondary,
            fontSize = 12.sp
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = snippet,
                onValueChange = { snippet = it },
                label = { Text("输入纸书正文片段", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            LiquidGlassCapsuleButton(
                onClick = {
                    val searchable = chapters.map { SearchableChapter(it.index, it.title, it.content) }
                    hits = InBookSearchEngine.search(searchable, query = snippet.trim(), isRegex = false)
                },
                palette = palette
            ) {
                Text("定位", color = palette.accent, fontSize = 12.sp)
            }
        }

        if (hits.isEmpty() && snippet.isNotBlank()) {
            Text("未找到完全匹配片段，可尝试缩短为 6-10 个连续汉字。", color = palette.inkMuted, fontSize = 12.sp)
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 200.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(hits.take(12), key = { "${it.chapterIndex}_${it.charOffset}" }) { hit ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.cardSurface)
                            .clickable { onJumpHit(hit) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(hit.chapterTitle, color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(hit.snippet, color = palette.inkPrimary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkshopSheetCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClose: () -> Unit,
    palette: AppSkinPalette,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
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
                Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                Text(title, color = palette.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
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
        HorizontalDivider(color = palette.cardBorder.copy(alpha = 0.45f))
        content()
        Spacer(modifier = Modifier.height(2.dp))
    }
}
