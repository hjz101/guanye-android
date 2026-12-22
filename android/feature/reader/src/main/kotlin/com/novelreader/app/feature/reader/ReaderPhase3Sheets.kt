package com.novelreader.app.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.model.ChapterCommentsBundle
import com.novelreader.app.core.model.CommentAnchorKind
import com.novelreader.app.core.model.HighlightInkColor
import com.novelreader.app.core.model.ReaderNoteEntity
import com.novelreader.app.core.reader.InBookSearchHit
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.ThemeColorUtils
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.liquidGlassSurface

/**
 * Phase 3 deep-reading Liquid Glass sheets:
 * Comments & 1-5 God Comments + Chapter-End Glass Card, Notes/Annotations, In-Book Search,
 * Inline Text Correction, Bilingual Translation, and Vocabulary Quick-Add.
 */
@Composable
internal fun Phase3SheetFrame(
    title: String,
    onClose: () -> Unit,
    palette: AppSkinPalette,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title, color = palette.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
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
        HorizontalDivider(color = palette.cardBorder.copy(alpha = 0.6f))
        Spacer(modifier = Modifier.height(8.dp))
        content()
    }
}

@Composable
internal fun ReaderCommentsSheet(
    bundle: ChapterCommentsBundle,
    onRemoveGodComment: (String) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette
) {
    val godAnchors = bundle.anchors.filter { it.kind == CommentAnchorKind.GOD_COMMENT }.take(5)
    val paragraphAnchors = bundle.anchors.filter { it.kind == CommentAnchorKind.PARAGRAPH }
    val chapterAnchor = bundle.chapterAnchor

    Phase3SheetFrame(title = "本章说与神评 (${bundle.anchors.size})", onClose = onClose, palette = palette) {
        if (bundle.anchors.isEmpty()) {
            Text(
                text = "当前章节暂无已捕获的段评或神评。",
                color = palette.inkSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 12.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (godAnchors.isNotEmpty()) {
                    item {
                        Text("精选神评 (${godAnchors.size}/5)", color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    items(godAnchors, key = { it.id }) { anchor ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.cardSurface)
                                .border(1.dp, palette.cardBorder, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("神评 · 第 ${anchor.paragraphIndex + 1} 段", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                Text(anchor.previewText, color = palette.inkPrimary, fontSize = 13.sp, lineHeight = 19.sp)
                            }
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable { onRemoveGodComment(anchor.id) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "移除此条神评", tint = palette.inkMuted)
                            }
                        }
                    }
                }

                if (chapterAnchor != null) {
                    item {
                        ChapterEndCommentsGlassCard(
                            title = chapterAnchor.title,
                            previewText = chapterAnchor.previewText,
                            count = chapterAnchor.count,
                            palette = palette
                        )
                    }
                }

                if (paragraphAnchors.isNotEmpty()) {
                    item {
                        Text("段评热区 (${paragraphAnchors.size})", color = palette.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                    items(paragraphAnchors, key = { it.id }) { anchor ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 44.dp)
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "第 ${anchor.paragraphIndex + 1} 段 · ${anchor.previewText.ifBlank { anchor.title }}",
                                color = palette.inkPrimary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text("〔${anchor.count}〕", color = palette.accent, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChapterEndCommentsGlassCard(
    title: String,
    previewText: String,
    count: Int,
    palette: AppSkinPalette,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title.ifBlank { "本章说" }, color = palette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text("$count 条讨论", color = palette.accent, fontSize = 11.sp)
        }
        if (previewText.isNotBlank()) {
            Text(previewText, color = palette.inkSecondary, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun ReaderNotesSheet(
    notes: List<ReaderNoteEntity>,
    onAddNote: (content: String, colorHex: String) -> Unit,
    onDeleteNote: (String) -> Unit,
    onJumpChapter: (Int) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette
) {
    var noteDraft by remember { mutableStateOf("") }
    var selectedColorHex by remember { mutableStateOf(HighlightInkColor.CINNABAR.hex) }

    Phase3SheetFrame(title = "批注与划线 (${notes.size})", onClose = onClose, palette = palette) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = noteDraft,
                onValueChange = { noteDraft = it },
                placeholder = { Text("记录当前页批注想法…", color = palette.inkMuted, fontSize = 13.sp) },
                singleLine = false,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HighlightInkColor.entries.forEach { ink ->
                        val col = ThemeColorUtils.parseHexColor(ink.hex) ?: palette.accent
                        val selected = selectedColorHex == ink.hex
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(col)
                                .border(if (selected) 2.dp else 1.dp, if (selected) palette.inkPrimary else palette.cardBorder, CircleShape)
                                .clickable { selectedColorHex = ink.hex }
                        )
                    }
                }
                LiquidGlassProminentButton(
                    onClick = {
                        if (noteDraft.isNotBlank()) {
                            onAddNote(noteDraft, selectedColorHex)
                            noteDraft = ""
                        }
                    },
                    palette = palette
                ) {
                    Text("保存批注")
                }
            }
            if (notes.isNotEmpty()) {
                LazyColumn(modifier = Modifier.heightIn(max = 170.dp)) {
                    items(notes, key = { it.id }) { note ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { onJumpChapter(note.chapterIndex) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(note.content, color = palette.inkPrimary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(note.chapterTitle.ifBlank { "第 ${note.chapterIndex + 1} 章" }, color = palette.inkMuted, fontSize = 11.sp)
                            }
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable { onDeleteNote(note.id) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除批注", tint = palette.inkMuted)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReaderInBookSearchSheet(
    query: String,
    hits: List<InBookSearchHit>,
    onSearch: (String) -> Unit,
    onJumpHit: (InBookSearchHit) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette
) {
    var draft by remember(query) { mutableStateOf(query) }
    Phase3SheetFrame(title = "书内全文搜索 (${hits.size} 处)", onClose = onClose, palette = palette) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("输入关键词或人物名", color = palette.inkMuted, fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                LiquidGlassCapsuleButton(onClick = { onSearch(draft) }, palette = palette) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.accent)
                    Text("搜索", color = palette.inkPrimary, fontSize = 13.sp)
                }
            }
            LazyColumn(modifier = Modifier.heightIn(max = 200.dp)) {
                items(hits) { hit ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onJumpHit(hit) }
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        Text(hit.chapterTitle, color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Text(hit.snippet, color = palette.inkPrimary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReaderInlineCorrectionSheet(
    onApplyCorrection: (selectedText: String, correctedText: String) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette
) {
    var wrongText by remember { mutableStateOf("") }
    var rightText by remember { mutableStateOf("") }

    Phase3SheetFrame(title = "错别字内联纠错", onClose = onClose, palette = palette) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = wrongText,
                onValueChange = { wrongText = it },
                label = { Text("原文错字/噪声词", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = rightText,
                onValueChange = { rightText = it },
                label = { Text("替换为（留空表示删除）", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            LiquidGlassProminentButton(
                onClick = { onApplyCorrection(wrongText, rightText) },
                palette = palette,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("立即应用并保存为本书替换规则")
            }
        }
    }
}

@Composable
internal fun ReaderBilingualTranslationSheet(
    pairs: List<BilingualPair>,
    isTranslating: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette
) {
    Phase3SheetFrame(title = "双语对照翻译", onClose = onClose, palette = palette) {
        when {
            isTranslating -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.size(10.dp))
                    Text("正在生成双语对照…", color = palette.inkSecondary, fontSize = 13.sp)
                }
            }
            errorMessage != null -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(errorMessage, color = palette.destructiveInk, fontSize = 13.sp)
                    LiquidGlassCapsuleButton(onClick = onRetry, palette = palette) {
                        Text("重新翻译", color = palette.inkPrimary, fontSize = 13.sp)
                    }
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(pairs) { pair ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.cardSurface)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(pair.original, color = palette.inkPrimary, fontSize = 13.sp)
                            Text(pair.translated, color = palette.inkSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReaderVocabularySheet(
    onSaveVocabulary: (word: String, phonetic: String, definition: String) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette
) {
    var word by remember { mutableStateOf("") }
    var phonetic by remember { mutableStateOf("") }
    var definition by remember { mutableStateOf("") }

    Phase3SheetFrame(title = "快速收藏生词", onClose = onClose, palette = palette) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = word,
                onValueChange = { word = it },
                label = { Text("单词 / 词组", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = phonetic,
                onValueChange = { phonetic = it },
                label = { Text("音标（可选）", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = definition,
                onValueChange = { definition = it },
                label = { Text("释义", fontSize = 12.sp) },
                singleLine = false,
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
            LiquidGlassProminentButton(
                onClick = { onSaveVocabulary(word, phonetic, definition) },
                palette = palette,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("加入生词本")
            }
        }
    }
}
