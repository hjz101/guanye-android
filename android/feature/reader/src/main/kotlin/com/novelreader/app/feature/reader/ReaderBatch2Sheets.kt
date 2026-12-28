package com.novelreader.app.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.novelreader.app.core.model.HighlightInkColor
import com.novelreader.app.core.reader.PageTurnMode
import com.novelreader.app.core.reader.ReaderTextAlignment
import com.novelreader.app.core.reader.ReaderTheme
import com.novelreader.app.core.reader.ReaderTypographyConfig
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.theme.ReaderHeaderFooterConfig
import com.novelreader.app.core.theme.ReaderMarginLayoutMode
import com.novelreader.app.core.theme.ReaderMarginSlot
import com.novelreader.app.core.theme.ReaderPaperTexture
import com.novelreader.app.core.theme.ThemeColorUtils
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.liquidGlassSurface
import kotlin.math.roundToInt

/**
 * Full 3-Tab iOS Reader Typography & Settings Sheet (`排版` / `外观与翻页` / `页眉与页脚`),
 * mirroring iOS `ReaderSettingsSheet+MainPanel.swift`.
 */
@Composable
fun ReaderTypographyFullSheet(
    state: ReaderUiState,
    onUpdateTypography: ((ReaderTypographyConfig) -> ReaderTypographyConfig) -> Unit,
    onSelectPageTurnMode: (PageTurnMode) -> Unit,
    onSelectReaderTheme: (ReaderTheme) -> Unit,
    onUpdateEyeCare: (enabled: Boolean?, warmth: Float?) -> Unit,
    onToggleSwipeUpToExit: (Boolean) -> Unit,
    onToggleVolumeKeyTurn: (Boolean) -> Unit,
    onUpdateHeaderFooter: ((ReaderHeaderFooterConfig) -> ReaderHeaderFooterConfig) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabLabels = listOf("排版", "外观与翻页", "页眉与页脚")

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
            Text("阅读设置", color = palette.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭设置", tint = palette.inkPrimary)
            }
        }

        // 3-Tab Segmented Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.cardSurface)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            tabLabels.forEachIndexed { idx, label ->
                val active = selectedTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) palette.accent.copy(alpha = 0.18f) else palette.cardSurface)
                        .border(
                            width = 1.dp,
                            color = if (active) palette.accent else palette.cardBorder.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { selectedTab = idx },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (active) palette.accent else palette.inkPrimary,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1
                    )
                }
            }
        }

        HorizontalDivider(color = palette.cardBorder.copy(alpha = 0.45f))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (selectedTab) {
                0 -> {
                    // Tab 1: 排版
                    val cfg = state.typography
                    TypographyStepperSliderRow(
                        label = "字号 ${cfg.fontSize.roundToInt()}pt",
                        value = cfg.fontSize,
                        range = 12f..34f,
                        onStep = { delta -> onUpdateTypography { it.copy(fontSize = (it.fontSize + delta).coerceIn(12f, 34f)) } },
                        onSlide = { v -> onUpdateTypography { it.copy(fontSize = v.roundToInt().toFloat().coerceIn(12f, 34f)) } },
                        palette = palette
                    )
                    TypographyStepperSliderRow(
                        label = "行距 ${cfg.lineSpacing.roundToInt()}dp",
                        value = cfg.lineSpacing,
                        range = 2f..24f,
                        onStep = { delta -> onUpdateTypography { it.copy(lineSpacing = (it.lineSpacing + delta * 2f).coerceIn(2f, 24f)) } },
                        onSlide = { v -> onUpdateTypography { it.copy(lineSpacing = v.roundToInt().toFloat().coerceIn(2f, 24f)) } },
                        palette = palette
                    )
                    TypographySimpleSliderRow(
                        label = "段距 ${cfg.paragraphSpacing.roundToInt()}dp",
                        value = cfg.paragraphSpacing,
                        range = 4f..32f,
                        onSlide = { v -> onUpdateTypography { it.copy(paragraphSpacing = v.roundToInt().toFloat().coerceIn(4f, 32f)) } },
                        palette = palette
                    )
                    TypographySimpleSliderRow(
                        label = "字距 ${String.format("%.1f", cfg.letterSpacing)}sp",
                        value = cfg.letterSpacing,
                        range = 0f..4f,
                        onSlide = { v -> onUpdateTypography { it.copy(letterSpacing = (v * 2f).roundToInt() / 2f) } },
                        palette = palette
                    )
                    TypographySimpleSliderRow(
                        label = "左右边距 ${cfg.horizontalMargin.roundToInt()}dp",
                        value = cfg.horizontalMargin,
                        range = 8f..48f,
                        onSlide = { v ->
                            val m = v.roundToInt().toFloat().coerceIn(8f, 48f)
                            onUpdateTypography { it.copy(leftMargin = m, rightMargin = m) }
                        },
                        palette = palette
                    )
                    TypographySimpleSliderRow(
                        label = "上下留白 ${cfg.verticalInsetTop.roundToInt()}dp",
                        value = cfg.verticalInsetTop,
                        range = 20f..80f,
                        onSlide = { v ->
                            val m = v.roundToInt().toFloat().coerceIn(20f, 80f)
                            onUpdateTypography { it.copy(verticalInsetTop = m, verticalInsetBottom = m) }
                        },
                        palette = palette
                    )

                    // Text Alignment chips: START / JUSTIFY / CENTER
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReaderTextAlignment.entries.forEach { align ->
                            val selected = cfg.textAlignment == align
                            TypographyChoiceChip(
                                label = align.displayName,
                                selected = selected,
                                onClick = { onUpdateTypography { it.copy(textAlignment = align) } },
                                palette = palette,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    TypographySwitchRow(
                        label = "中文微距精排（盘古留白与标点挤压）",
                        checked = cfg.cjkEditorialKerningEnabled,
                        onCheckedChange = { v -> onUpdateTypography { it.copy(cjkEditorialKerningEnabled = v) } },
                        palette = palette
                    )
                    TypographySwitchRow(
                        label = "段首缩进两字符",
                        checked = cfg.firstLineIndentEnabled,
                        onCheckedChange = { v -> onUpdateTypography { it.copy(firstLineIndentEnabled = v) } },
                        palette = palette
                    )
                    TypographySwitchRow(
                        label = "横屏双栏排版",
                        checked = cfg.dualColumnInLandscape,
                        onCheckedChange = { v -> onUpdateTypography { it.copy(dualColumnInLandscape = v) } },
                        palette = palette
                    )
                }

                1 -> {
                    // Tab 2: 外观与翻页
                    Text("阅读纸张底色", color = palette.inkSecondary, fontSize = 12.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (theme in ReaderTheme.presetCases) {
                            val swatchBg = ThemeColorUtils.parseHexColor(theme.backgroundHex) ?: palette.cardSurface
                            val swatchFg = ThemeColorUtils.parseHexColor(theme.textHex) ?: palette.inkPrimary
                            val selected = state.typography.theme == theme
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(swatchBg)
                                    .border(if (selected) 2.5.dp else 1.dp, if (selected) palette.accent else palette.cardBorder, CircleShape)
                                    .clickable { onSelectReaderTheme(theme) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(theme.displayName.take(1), color = swatchFg, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }

                    Text("纸张质感纹理", color = palette.inkSecondary, fontSize = 12.sp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReaderPaperTexture.entries.forEach { texture ->
                            TypographyChoiceChip(
                                label = texture.displayName,
                                selected = state.typography.paperTexture == texture,
                                onClick = { onUpdateTypography { it.copy(paperTexture = texture) } },
                                palette = palette
                            )
                        }
                    }

                    Text("翻页动画", color = palette.inkSecondary, fontSize = 12.sp)
                    val turnModes = listOf(
                        PageTurnMode.SIMULATION,
                        PageTurnMode.SLIDE,
                        PageTurnMode.INK_SPREAD,
                        PageTurnMode.SCROLL,
                        PageTurnMode.NONE
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        turnModes.forEach { mode ->
                            TypographyChoiceChip(
                                label = mode.displayName,
                                selected = state.pageTurnMode == mode,
                                onClick = { onSelectPageTurnMode(mode) },
                                palette = palette
                            )
                        }
                    }

                    TypographySwitchRow(
                        label = "护眼暖色滤镜",
                        checked = state.eyeCareEnabled,
                        onCheckedChange = { onUpdateEyeCare(it, null) },
                        palette = palette
                    )
                    if (state.eyeCareEnabled) {
                        TypographySimpleSliderRow(
                            label = "暖色色温强度 ${(state.eyeCareWarmth * 100).roundToInt()}%",
                            value = state.eyeCareWarmth,
                            range = 0f..1f,
                            onSlide = { onUpdateEyeCare(true, it) },
                            palette = palette
                        )
                    }
                    TypographySwitchRow(
                        label = "上滑退出阅读",
                        checked = state.swipeUpToExitEnabled,
                        onCheckedChange = onToggleSwipeUpToExit,
                        palette = palette
                    )
                    TypographySwitchRow(
                        label = "音量键翻页",
                        checked = state.volumeKeyTurnEnabled,
                        onCheckedChange = onToggleVolumeKeyTurn,
                        palette = palette
                    )
                }

                else -> {
                    // Tab 3: 页眉与页脚
                    val hf = state.typography.headerFooterStyle
                    val slotChoices = listOf(
                        ReaderMarginSlot.BOOK_TITLE,
                        ReaderMarginSlot.CHAPTER_TITLE,
                        ReaderMarginSlot.PROGRESS_PERCENT,
                        ReaderMarginSlot.PAGE_NUMBER,
                        ReaderMarginSlot.TIME,
                        ReaderMarginSlot.NONE
                    )
                    HeaderFooterSlotPickerRow(
                        title = "页眉左侧",
                        current = hf.headerLeft,
                        choices = slotChoices,
                        onSelect = { slot -> onUpdateHeaderFooter { it.copy(headerLeft = slot) } },
                        palette = palette
                    )
                    HeaderFooterSlotPickerRow(
                        title = "页眉右侧",
                        current = hf.headerRight,
                        choices = slotChoices,
                        onSelect = { slot -> onUpdateHeaderFooter { it.copy(headerRight = slot) } },
                        palette = palette
                    )
                    HeaderFooterSlotPickerRow(
                        title = "页脚左侧",
                        current = hf.footerLeft,
                        choices = slotChoices,
                        onSelect = { slot -> onUpdateHeaderFooter { it.copy(footerLeft = slot) } },
                        palette = palette
                    )
                    HeaderFooterSlotPickerRow(
                        title = "页脚右侧",
                        current = hf.footerRight,
                        choices = slotChoices,
                        onSelect = { slot -> onUpdateHeaderFooter { it.copy(footerRight = slot) } },
                        palette = palette
                    )
                    TypographySwitchRow(
                        label = "自由画布页眉页脚模式（Free Canvas）",
                        checked = hf.layoutMode == ReaderMarginLayoutMode.FREE_CANVAS,
                        onCheckedChange = { free ->
                            onUpdateHeaderFooter {
                                it.copy(
                                    layoutMode = if (free) ReaderMarginLayoutMode.FREE_CANVAS else ReaderMarginLayoutMode.CLASSIC_GRID
                                )
                            }
                        },
                        palette = palette
                    )
                }
            }
        }
    }
}

@Composable
private fun TypographyStepperSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onStep: (Float) -> Unit,
    onSlide: (Float) -> Unit,
    palette: AppSkinPalette
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = palette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidGlassCapsuleButton(onClick = { onStep(-1f) }, palette = palette, contentDescription = "减小") {
                    Icon(Icons.Rounded.Remove, contentDescription = null, tint = palette.inkPrimary, modifier = Modifier.size(16.dp))
                }
                LiquidGlassCapsuleButton(onClick = { onStep(+1f) }, palette = palette, contentDescription = "增大") {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.inkPrimary, modifier = Modifier.size(16.dp))
                }
            }
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onSlide,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = palette.accent,
                activeTrackColor = palette.accent,
                inactiveTrackColor = palette.cardBorder
            )
        )
    }
}

@Composable
private fun TypographySimpleSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onSlide: (Float) -> Unit,
    palette: AppSkinPalette
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = palette.inkPrimary, fontSize = 13.sp)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onSlide,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = palette.accent,
                activeTrackColor = palette.accent,
                inactiveTrackColor = palette.cardBorder
            )
        )
    }
}

@Composable
private fun TypographySwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    palette: AppSkinPalette
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = palette.inkPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.primaryButtonFg,
                checkedTrackColor = palette.accent,
                uncheckedThumbColor = palette.inkSecondary,
                uncheckedTrackColor = palette.cardSurface
            )
        )
    }
}

@Composable
private fun TypographyChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    palette: AppSkinPalette,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 60.dp, minHeight = 44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) palette.accent.copy(alpha = 0.18f) else palette.cardSurface)
            .border(1.dp, if (selected) palette.accent else palette.cardBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) palette.accent else palette.inkPrimary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
private fun HeaderFooterSlotPickerRow(
    title: String,
    current: ReaderMarginSlot,
    choices: List<ReaderMarginSlot>,
    onSelect: (ReaderMarginSlot) -> Unit,
    palette: AppSkinPalette
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = palette.inkSecondary, fontSize = 12.sp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            choices.forEach { slot ->
                TypographyChoiceChip(
                    label = slot.displayName,
                    selected = current == slot,
                    onClick = { onSelect(slot) },
                    palette = palette
                )
            }
        }
    }
}

/**
 * Side-by-side Split Companion Pane (`双栏伴读`) rendered as a 320dp trailing pane on wide screens
 * (>= 700dp) or a clean slide-over glass card on phones, housing Chapter Study Notes + quick AI ask.
 */
@Composable
fun ReaderSplitCompanionPane(
    state: ReaderUiState,
    onSendAiPrompt: (String) -> Unit,
    onAddNote: (String) -> Unit,
    onOpenFullAiCompanion: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    var quickNote by remember { mutableStateOf("") }
    var quickAiPrompt by remember { mutableStateOf("") }
    val chapterNotes = remember(state.notes, state.currentChapterIndex) {
        state.notes.filter { it.chapterIndex == state.currentChapterIndex }
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(24.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                Text("双栏伴读", color = palette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭双栏伴读", tint = palette.inkPrimary)
            }
        }

        HorizontalDivider(color = palette.cardBorder.copy(alpha = 0.45f))

        Text(
            text = "当前章节：${state.currentChapterTitle.ifEmpty { "正文" }}",
            color = palette.inkSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        // Quick AI Ask
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = quickAiPrompt,
                onValueChange = { quickAiPrompt = it },
                label = { Text("零剧透提问本章", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            LiquidGlassCapsuleButton(
                onClick = {
                    if (quickAiPrompt.isNotBlank()) {
                        onSendAiPrompt(quickAiPrompt.trim())
                        quickAiPrompt = ""
                        onOpenFullAiCompanion()
                    }
                },
                palette = palette
            ) {
                Text("问 AI", color = palette.accent, fontSize = 12.sp)
            }
        }

        // Quick Study Note
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = quickNote,
                onValueChange = { quickNote = it },
                label = { Text("记录本章随笔", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            LiquidGlassCapsuleButton(
                onClick = {
                    if (quickNote.isNotBlank()) {
                        onAddNote(quickNote.trim())
                        quickNote = ""
                    }
                },
                palette = palette
            ) {
                Text("记下", color = palette.inkPrimary, fontSize = 12.sp)
            }
        }

        Text("本章批注笔记 (${chapterNotes.size})", color = palette.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 8.dp)
        ) {
            if (chapterNotes.isEmpty()) {
                item {
                    Text(
                        text = "本章尚无批注，可在上方快速记录想法或长按正文划线。",
                        color = palette.inkMuted,
                        fontSize = 12.sp
                    )
                }
            } else {
                items(chapterNotes, key = { it.id }) { note ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.cardSurface)
                            .border(1.dp, palette.cardBorder, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (note.paragraphExcerpt.isNotBlank()) {
                            Text(
                                text = "「${note.paragraphExcerpt}」",
                                color = palette.inkSecondary,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(text = note.content, color = palette.inkPrimary, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

enum class QuotePaperPreset(
    val displayName: String,
    val colors: AppSkinPalette.QuotePaperColors
) {
    WARM_LINEN("素宣浅纸", AppSkinPalette.QuotePaperColors.WarmLinen),
    PARCHMENT("羊皮古卷", AppSkinPalette.QuotePaperColors.Parchment),
    CELADON("青瓷淡碧", AppSkinPalette.QuotePaperColors.Celadon),
    WALNUT_NIGHT("胡桃夜墨", AppSkinPalette.QuotePaperColors.WalnutNight)
}

/**
 * Editorial Quote Card Studio Sheet (`金句卡片`) backed strictly by `AppSkinPalette.QuotePaperColors`.
 */
@Composable
fun QuoteCardSheet(
    bookTitle: String,
    chapterTitle: String,
    initialQuote: String,
    onExportQuoteCard: (quoteText: String, paperName: String) -> Unit,
    onCopyQuote: (String) -> Unit,
    onClose: () -> Unit,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    var selectedPaper by remember { mutableStateOf(QuotePaperPreset.PARCHMENT) }
    var quoteText by remember(initialQuote) { mutableStateOf(initialQuote.ifBlank { "好书如友，静读片刻。" }) }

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
                Icon(Icons.Rounded.FormatQuote, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                Text("金句明信片", color = palette.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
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

        // Live Editorial Postcard Preview
        val quoteColors = selectedPaper.colors
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(quoteColors.paper)
                .border(1.dp, quoteColors.accent.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "“",
                color = quoteColors.accent,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = quoteText,
                color = quoteColors.ink,
                fontSize = 15.sp,
                lineHeight = 24.sp,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis
            )
            HorizontalDivider(color = quoteColors.accent.copy(alpha = 0.28f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("《$bookTitle》", color = quoteColors.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (chapterTitle.isNotBlank()) {
                        Text(chapterTitle, color = quoteColors.ink.copy(alpha = 0.68f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .border(1.dp, quoteColors.accent, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("观页藏书", color = quoteColors.accent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // 4 Quote Paper Presets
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
                    Text(preset.displayName.take(2), color = preset.colors.ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        OutlinedTextField(
            value = quoteText,
            onValueChange = { quoteText = it },
            label = { Text("微调金句摘录", fontSize = 11.sp) },
            maxLines = 3,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LiquidGlassCapsuleButton(
                onClick = { onCopyQuote("「$quoteText」——《$bookTitle》") },
                palette = palette,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = palette.inkPrimary, modifier = Modifier.size(16.dp))
                Text("复制文案", color = palette.inkPrimary, fontSize = 13.sp)
            }
            LiquidGlassCapsuleButton(
                onClick = { onExportQuoteCard(quoteText, selectedPaper.displayName) },
                palette = palette,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                Text("导出卡片", color = palette.accent, fontSize = 13.sp)
            }
        }
    }
}

/**
 * Zoomable EPUB Illustration Gallery Sheet (`EPUB 插图画廊`) using Coil 3 `AsyncImage` + pinch-zoom.
 */
@Composable
fun EpubIllustrationGallerySheet(
    illustrations: List<String>,
    chapterTitle: String,
    onClose: () -> Unit,
    palette: AppSkinPalette = LocalAppSkinPalette.current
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
                Icon(Icons.Rounded.Image, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                Text("EPUB 插图画廊 (${illustrations.size})", color = palette.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭插图画廊", tint = palette.inkPrimary)
            }
        }

        if (illustrations.isEmpty()) {
            Text(
                text = "「${chapterTitle.ifEmpty { "当前章节" }}」暂未包含内嵌插图。",
                color = palette.inkSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 28.dp)
            )
        } else {
            val pagerState = rememberPagerState(pageCount = { illustrations.size })
            var zoom by remember(pagerState.currentPage) { mutableFloatStateOf(1f) }
            var pan by remember(pagerState.currentPage) { mutableStateOf(Offset.Zero) }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.cardSurface)
            ) { page ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(page) {
                            detectTransformGestures { _, dragPan, gestureZoom, _ ->
                                val next = (zoom * gestureZoom).coerceIn(1f, 3.5f)
                                zoom = next
                                pan = if (next <= 1.01f) Offset.Zero else pan + dragPan
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = illustrations[page],
                        contentDescription = "插图 ${page + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = zoom
                                scaleY = zoom
                                translationX = pan.x
                                translationY = pan.y
                            }
                    )
                }
            }

            Text(
                text = "第 ${pagerState.currentPage + 1} / ${illustrations.size} 张 · 支持双指缩放",
                color = palette.inkSecondary,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Double-tap / Word Selection Floating Liquid Glass Dock mirroring iOS `ReaderView+OverlayDocks.swift` L499-560
 * (`AI 伴读`, `纠错`, `人物`, `加高亮`, `词典`, `生词本`, `复制`).
 */
@Composable
fun TextSelectionFloatingDock(
    selectedWord: String,
    onAskAi: (String) -> Unit,
    onCorrection: () -> Unit,
    onOpenCharacter: () -> Unit,
    onAddHighlight: (String) -> Unit,
    onSaveVocabulary: () -> Unit,
    onCopy: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    var showDictionaryCard by remember(selectedWord) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .liquidGlassSurface(palette = palette, shape = RoundedCornerShape(24.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "已选词句：「$selectedWord」",
                color = palette.inkPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭选词栏", tint = palette.inkPrimary)
            }
        }

        if (showDictionaryCard) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.cardSurface)
                    .border(1.dp, palette.cardBorder, RoundedCornerShape(14.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("词典速查 · $selectedWord", color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "字数：${selectedWord.length} 字 · 可一键加入生词本或呼出 AI 伴读结合当前章节语境释义。",
                    color = palette.inkSecondary,
                    fontSize = 12.sp
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SelectionDockPill(Icons.Rounded.AutoAwesome, "AI 伴读", { onAskAi(selectedWord) }, palette)
            SelectionDockPill(Icons.Rounded.AutoFixHigh, "纠错", onCorrection, palette)
            SelectionDockPill(Icons.Rounded.Person, "人物", onOpenCharacter, palette)
            SelectionDockPill(Icons.Rounded.Highlight, "加高亮", { onAddHighlight(selectedWord) }, palette)
            SelectionDockPill(Icons.Rounded.Book, "词典", { showDictionaryCard = !showDictionaryCard }, palette)
            SelectionDockPill(Icons.AutoMirrored.Rounded.MenuBook, "生词本", onSaveVocabulary, palette)
            SelectionDockPill(Icons.Rounded.ContentCopy, "复制", { onCopy(selectedWord) }, palette)
        }
    }
}

@Composable
private fun SelectionDockPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    palette: AppSkinPalette
) {
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.cardSurface)
            .border(1.dp, palette.cardBorder, RoundedCornerShape(14.dp))
            .semantics {
                role = Role.Button
                contentDescription = label
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, contentDescription = null, tint = palette.inkPrimary, modifier = Modifier.size(16.dp))
        Text(label, color = palette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/**
 * Non-intercepting Eye-Care warm amber & dim screen filter overlay over the reading canvas.
 * Zero hardcoded color literals: strictly derived from `HighlightInkColor.AMBER` & `palette.shelfShadow`.
 */
@Composable
fun EyeCareScreenFilterOverlay(
    enabled: Boolean,
    warmthIntensity: Float,
    dimAlpha: Float = 0f,
    palette: AppSkinPalette = LocalAppSkinPalette.current
) {
    if (!enabled) return
    val amberTint = ThemeColorUtils.parseHexColor(HighlightInkColor.AMBER.hex) ?: palette.accent
    val clampedWarmth = warmthIntensity.coerceIn(0f, 1f)
    val clampedDim = dimAlpha.coerceIn(0f, 0.55f)

    Box(modifier = Modifier.fillMaxSize()) {
        if (clampedWarmth > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(amberTint.copy(alpha = clampedWarmth * 0.24f))
            )
        }
        if (clampedDim > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.shelfShadow.copy(alpha = clampedDim))
            )
        }
    }
}
