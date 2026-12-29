package com.novelreader.app.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Spellcheck
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.reader.tts.EdgeVoicePreset
import com.novelreader.app.core.reader.tts.TtsEngineKind
import com.novelreader.app.core.reader.tts.TtsPlaybackController
import com.novelreader.app.core.reader.tts.TtsPronunciationStore
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.HideMainDockEffect
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.liquidGlassSurface
import kotlin.math.roundToInt

private enum class AudiobookSheet {
    NONE,
    SLEEP_TIMER,
    AMBIENT_MIXER,
    VOICE_ENGINE,
    CHAPTERS,
    PRONUNCIATION,
    AI_PODCAST,
    EXCERPTS
}

data class AudioExcerptClipUi(
    val noteId: String,
    val chapterTitle: String,
    val excerptText: String,
    val durationLabel: String,
    val voiceLabel: String
)

/**
 * Phase 3 Audiobook & TTS Console Screen (100% AppSkinPalette-driven, >= 44x44dp hit targets).
 */
@Composable
fun AudiobookPlayerScreen(
    controller: TtsPlaybackController,
    chapters: List<ReaderChapterItem>,
    onSelectChapter: (Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    excerptClips: List<AudioExcerptClipUi> = emptyList(),
    onCaptureAudioExcerpt: () -> Unit = {},
    onPlayAudioExcerpt: (noteId: String) -> Unit = {},
    onDeleteAudioExcerpt: (noteId: String) -> Unit = {},
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    HideMainDockEffect(active = true)

    val state by controller.state.collectAsState()
    var activeSheet by remember { mutableStateOf(AudiobookSheet.NONE) }
    val pronunciationStore = remember { TtsPronunciationStore() }
    val coverColor = remember(state.bookId) { AppSkinPalette.covers.cloth(state.bookId.ifBlank { state.bookTitle }) }

    GroupedStudyCanvas(palette = palette, modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LiquidGlassIconOrb(
                    onClick = onBack,
                    palette = palette,
                    contentDescription = "退出听书"
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = palette.inkPrimary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.bookTitle.ifEmpty { "听书控制台" },
                        color = palette.inkPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${state.engineConfig.activeEngine.displayName} · 语速 ${String.format("%.2fx", state.speechRate)}",
                        color = palette.inkSecondary,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
                LiquidGlassIconOrb(
                    onClick = {
                        onCaptureAudioExcerpt()
                        activeSheet = AudiobookSheet.EXCERPTS
                    },
                    palette = palette,
                    contentDescription = "一键语音摘录"
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, tint = palette.accent)
                }
                LiquidGlassIconOrb(
                    onClick = { activeSheet = if (activeSheet == AudiobookSheet.EXCERPTS) AudiobookSheet.NONE else AudiobookSheet.EXCERPTS },
                    palette = palette,
                    tint = if (activeSheet == AudiobookSheet.EXCERPTS) palette.accent.copy(alpha = 0.2f) else null,
                    contentDescription = "语音摘录列表"
                ) {
                    Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = if (activeSheet == AudiobookSheet.EXCERPTS) palette.accent else palette.inkPrimary)
                }
                LiquidGlassIconOrb(
                    onClick = { activeSheet = if (activeSheet == AudiobookSheet.CHAPTERS) AudiobookSheet.NONE else AudiobookSheet.CHAPTERS },
                    palette = palette,
                    contentDescription = "章节列表"
                ) {
                    Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = null, tint = palette.inkPrimary)
                }
            }

            // Center book stage & current paragraph card
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 148.dp, height = 198.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Brush.verticalGradient(listOf(coverColor.top, coverColor.bottom)))
                        .border(1.dp, palette.cardBorder, RoundedCornerShape(20.dp))
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = state.bookTitle.ifEmpty { "观页听书" },
                        color = palette.primaryButtonFg,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = state.chapterTitle.ifEmpty { "未加载章节" },
                            color = palette.accent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = state.currentParagraphText.ifEmpty { "点击下方播放按钮开始朗读正文。" },
                            color = palette.inkPrimary,
                            fontSize = 15.sp,
                            lineHeight = 23.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (state.errorMessage != null) {
                            Text(
                                text = state.errorMessage.orEmpty(),
                                color = palette.destructiveInk,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            // Expandable sub-sheets
            when (activeSheet) {
                AudiobookSheet.SLEEP_TIMER -> {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("定时关闭 · ${state.sleepTimer.displayLabel}", color = palette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                listOf(15, 30, 45, 60).forEach { mins ->
                                    LiquidGlassCapsuleButton(
                                        onClick = { controller.setSleepTimerMinutes(mins) },
                                        palette = palette,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("${mins}分", color = palette.inkPrimary, fontSize = 12.sp)
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                LiquidGlassCapsuleButton(
                                    onClick = { controller.setSleepTimerEndOfChapter() },
                                    palette = palette,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("本章结束", color = palette.accent, fontSize = 12.sp)
                                }
                                LiquidGlassCapsuleButton(
                                    onClick = { controller.cancelSleepTimer() },
                                    palette = palette,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("取消定时", color = palette.inkSecondary, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                AudiobookSheet.AMBIENT_MIXER -> {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("环境白噪音混音 (${state.ambientMixer.activeTrackCount} 轨开启)", color = palette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            state.ambientMixer.tracks.forEach { track ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 44.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(track.kind.displayName, color = palette.inkPrimary, fontSize = 13.sp, modifier = Modifier.weight(0.32f))
                                    Slider(
                                        value = track.volume,
                                        onValueChange = { controller.setAmbientTrackVolume(track.kind, it) },
                                        colors = SliderDefaults.colors(
                                            thumbColor = palette.accent,
                                            activeTrackColor = palette.accent,
                                            inactiveTrackColor = palette.cardBorder
                                        ),
                                        modifier = Modifier.weight(0.48f)
                                    )
                                    Switch(
                                        checked = track.enabled,
                                        onCheckedChange = { controller.toggleAmbientTrack(track.kind) },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = palette.primaryButtonFg,
                                            checkedTrackColor = palette.accent
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                AudiobookSheet.VOICE_ENGINE -> {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("语音引擎与智能变速", color = palette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                listOf(TtsEngineKind.SYSTEM, TtsEngineKind.EDGE_TTS, TtsEngineKind.CUSTOM_HTTP).forEach { kind ->
                                    val selected = state.engineConfig.activeEngine == kind
                                    LiquidGlassCapsuleButton(
                                        onClick = { controller.updateEngineConfig { it.copy(activeEngine = kind) } },
                                        palette = palette,
                                        tint = if (selected) palette.accent.copy(alpha = 0.2f) else null,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(kind.displayName.take(4), color = if (selected) palette.accent else palette.inkPrimary, fontSize = 12.sp)
                                    }
                                }
                            }
                            if (state.engineConfig.activeEngine == TtsEngineKind.EDGE_TTS) {
                                LazyColumn(modifier = Modifier.heightIn(max = 120.dp)) {
                                    items(EdgeVoicePreset.BUILTIN_PRESETS, key = { it.id }) { preset ->
                                        val selected = state.engineConfig.edgeVoiceId == preset.id
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 44.dp)
                                                .clickable { controller.updateEngineConfig { it.copy(edgeVoiceId = preset.id) } }
                                                .padding(horizontal = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(preset.displayName, color = if (selected) palette.accent else palette.inkPrimary, fontSize = 13.sp)
                                            Text(preset.genderLabel, color = palette.inkMuted, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 44.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("智能跳过静音", color = palette.inkPrimary, fontSize = 13.sp)
                                Switch(
                                    checked = state.smartSpeed.enabled,
                                    onCheckedChange = { enabled -> controller.updateSmartSpeed { it.copy(enabled = enabled) } },
                                    colors = SwitchDefaults.colors(checkedThumbColor = palette.primaryButtonFg, checkedTrackColor = palette.accent)
                                )
                            }
                        }
                    }
                }

                AudiobookSheet.CHAPTERS -> {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 180.dp),
                            contentPadding = PaddingValues(10.dp)
                        ) {
                            items(chapters, key = { it.index }) { ch ->
                                val selected = ch.index == state.chapterIndex
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 44.dp)
                                        .clickable {
                                            onSelectChapter(ch.index)
                                            activeSheet = AudiobookSheet.NONE
                                        }
                                        .padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = ch.title,
                                        color = if (selected) palette.accent else palette.inkPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                AudiobookSheet.PRONUNCIATION -> {
                    TtsPronunciationSheet(
                        store = pronunciationStore,
                        bookId = state.bookId.ifBlank { null },
                        onClose = { activeSheet = AudiobookSheet.NONE },
                        palette = palette
                    )
                }

                AudiobookSheet.AI_PODCAST -> {
                    AiDualHostPodcastSheet(
                        bookId = state.bookId,
                        bookTitle = state.bookTitle.ifEmpty { "观页听书" },
                        chapterRangeLabel = state.chapterTitle.ifEmpty { "第 ${state.chapterIndex + 1} 章" },
                        contextHighlights = state.paragraphs.take(3),
                        onClose = { activeSheet = AudiobookSheet.NONE },
                        palette = palette
                    )
                }

                AudiobookSheet.EXCERPTS -> {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "语音摘录（${excerptClips.size} 条）",
                                    color = palette.inkPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                LiquidGlassCapsuleButton(onClick = onCaptureAudioExcerpt, palette = palette) {
                                    Text("摘录当前段", color = palette.accent, fontSize = 12.sp)
                                }
                            }
                            if (excerptClips.isEmpty()) {
                                Text(
                                    text = "听书时点右上角摘录按钮，可同步保存当前朗读正文与语音片段。",
                                    color = palette.inkSecondary,
                                    fontSize = 12.sp
                                )
                            } else {
                                LazyColumn(modifier = Modifier.heightIn(max = 170.dp)) {
                                    items(excerptClips, key = { it.noteId }) { clip ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 48.dp)
                                                .clickable { onPlayAudioExcerpt(clip.noteId) }
                                                .padding(vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = "回放", tint = palette.accent)
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = clip.excerptText.ifBlank { clip.chapterTitle },
                                                    color = palette.inkPrimary,
                                                    fontSize = 13.sp,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${clip.chapterTitle} · ${clip.durationLabel} · ${clip.voiceLabel}",
                                                    color = palette.inkMuted,
                                                    fontSize = 11.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                                    .clickable { onDeleteAudioExcerpt(clip.noteId) },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    Icons.Rounded.DeleteOutline,
                                                    contentDescription = "删除语音摘录",
                                                    tint = palette.inkSecondary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                AudiobookSheet.NONE -> Unit
            }

            // Bottom floating Liquid Glass transport deck
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(28.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val maxPara = (state.paragraphs.size - 1).coerceAtLeast(1)
                Slider(
                    value = state.currentParagraphIndex.toFloat().coerceIn(0f, maxPara.toFloat()),
                    onValueChange = { controller.jumpToParagraph(it.roundToInt()) },
                    valueRange = 0f..maxPara.toFloat(),
                    enabled = state.paragraphs.size > 1,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = palette.accent,
                        inactiveTrackColor = palette.cardBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassIconOrb(
                        onClick = { controller.previousParagraph() },
                        palette = palette,
                        contentDescription = "上一段"
                    ) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = null, tint = palette.inkPrimary)
                    }
                    LiquidGlassProminentButton(
                        onClick = { controller.togglePlayPause() },
                        palette = palette,
                        contentDescription = if (state.isPlaying) "暂停朗读" else "开始朗读"
                    ) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = palette.primaryButtonFg
                        )
                        Text(if (state.isPlaying) "暂停" else "播放")
                    }
                    LiquidGlassIconOrb(
                        onClick = { controller.nextParagraph() },
                        palette = palette,
                        contentDescription = "下一段"
                    ) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = null, tint = palette.inkPrimary)
                    }
                }

                // Utility pills row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassCapsuleButton(
                        onClick = {
                            val nextRate = when {
                                state.speechRate < 1.0f -> 1.0f
                                state.speechRate < 1.25f -> 1.25f
                                state.speechRate < 1.5f -> 1.5f
                                state.speechRate < 2.0f -> 2.0f
                                else -> 0.75f
                            }
                            controller.setSpeechRate(nextRate)
                        },
                        palette = palette
                    ) {
                        Text("${String.format("%.2gx", state.speechRate)}", color = palette.inkPrimary, fontSize = 12.sp)
                    }
                    LiquidGlassIconOrb(
                        onClick = { activeSheet = if (activeSheet == AudiobookSheet.SLEEP_TIMER) AudiobookSheet.NONE else AudiobookSheet.SLEEP_TIMER },
                        palette = palette,
                        tint = if (state.sleepTimer.isActive) palette.accent.copy(alpha = 0.2f) else null,
                        contentDescription = "定时关闭"
                    ) {
                        Icon(Icons.Rounded.Timer, contentDescription = null, tint = if (state.sleepTimer.isActive) palette.accent else palette.inkPrimary)
                    }
                    LiquidGlassIconOrb(
                        onClick = { activeSheet = if (activeSheet == AudiobookSheet.AMBIENT_MIXER) AudiobookSheet.NONE else AudiobookSheet.AMBIENT_MIXER },
                        palette = palette,
                        tint = if (state.ambientMixer.activeTrackCount > 0) palette.accent.copy(alpha = 0.2f) else null,
                        contentDescription = "环境白噪音"
                    ) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = if (state.ambientMixer.activeTrackCount > 0) palette.accent else palette.inkPrimary)
                    }
                    LiquidGlassIconOrb(
                        onClick = { activeSheet = if (activeSheet == AudiobookSheet.VOICE_ENGINE) AudiobookSheet.NONE else AudiobookSheet.VOICE_ENGINE },
                        palette = palette,
                        contentDescription = "语音引擎与音色"
                    ) {
                        Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = palette.inkPrimary)
                    }
                    LiquidGlassIconOrb(
                        onClick = { activeSheet = if (activeSheet == AudiobookSheet.PRONUNCIATION) AudiobookSheet.NONE else AudiobookSheet.PRONUNCIATION },
                        palette = palette,
                        tint = if (activeSheet == AudiobookSheet.PRONUNCIATION) palette.accent.copy(alpha = 0.2f) else null,
                        contentDescription = "TTS 发音词典"
                    ) {
                        Icon(
                            Icons.Rounded.Spellcheck,
                            contentDescription = null,
                            tint = if (activeSheet == AudiobookSheet.PRONUNCIATION) palette.accent else palette.inkPrimary
                        )
                    }
                    LiquidGlassIconOrb(
                        onClick = { activeSheet = if (activeSheet == AudiobookSheet.AI_PODCAST) AudiobookSheet.NONE else AudiobookSheet.AI_PODCAST },
                        palette = palette,
                        tint = if (activeSheet == AudiobookSheet.AI_PODCAST) palette.accent.copy(alpha = 0.2f) else null,
                        contentDescription = "AI 双人播客"
                    ) {
                        Icon(
                            Icons.Rounded.Podcasts,
                            contentDescription = null,
                            tint = if (activeSheet == AudiobookSheet.AI_PODCAST) palette.accent else palette.inkPrimary
                        )
                    }
                }
            }
        }
    }
}
