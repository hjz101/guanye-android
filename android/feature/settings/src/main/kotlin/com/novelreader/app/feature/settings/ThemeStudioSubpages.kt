package com.novelreader.app.feature.settings

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novelreader.app.core.theme.AppSkinPalette
import com.novelreader.app.core.theme.CardNineSliceConfig
import com.novelreader.app.core.theme.ChapterTitleAlignment
import com.novelreader.app.core.theme.ChapterTitleDecoration
import com.novelreader.app.core.theme.CommentBubbleStyle
import com.novelreader.app.core.theme.GlassMaterialStyle
import com.novelreader.app.core.theme.LocalAppSkinPalette
import com.novelreader.app.core.theme.ReaderPaperTexture
import com.novelreader.app.core.theme.ThemeIconGroup
import com.novelreader.app.core.theme.ThemeIconOverride
import com.novelreader.app.core.theme.ThemeIconSlot
import com.novelreader.app.core.theme.ThemeListDensity
import com.novelreader.app.core.theme.ThemePack
import com.novelreader.app.core.theme.ThemePackEditorHelpers
import com.novelreader.app.core.theme.ThemeTitleFontStyle
import com.novelreader.app.core.uiglass.CapsuleShape
import com.novelreader.app.core.uiglass.GroupedStudyCanvas
import com.novelreader.app.core.uiglass.GroupedStudyCard
import com.novelreader.app.core.uiglass.LiquidGlassCapsuleButton
import com.novelreader.app.core.uiglass.LiquidGlassIconOrb
import com.novelreader.app.core.uiglass.LiquidGlassProminentButton
import com.novelreader.app.core.uiglass.PorcelainBentoCard
import com.novelreader.app.core.uiglass.SettingsBentoGlaze
import kotlin.math.roundToInt

/**
 * 6 In-App Theme Studio Visual Editor Subpages mirroring iOS `Views/Settings/ThemeSubpages/`.
 */
enum class ThemeStudioSubpage(
    val title: String,
    val subtitle: String,
    val glaze: SettingsBentoGlaze
) {
    PAGE_WALLPAPER("页面背景与壁纸", "双模壁纸 · 模糊 · 玻璃材质", SettingsBentoGlaze.ROSE_ACCENT),
    CARD_APPEARANCE("卡片外观与九宫格", "圆角 · 透明度 · 描边 · 高光", SettingsBentoGlaze.PARCHMENT_AMBER),
    READER_STYLE("阅读器样式中心", "纸张纹理 · 标题 · 气泡 · CSS", SettingsBentoGlaze.CELADON_JADE),
    TAB_ICONS("底栏与 100 槽位图标", "5 大分组 · 100 槽位覆写", SettingsBentoGlaze.TWILIGHT_INDIGO),
    BOOKSHELF_COVER("书架与封面工坊", "封面风格 · 字体 · 列表密度", SettingsBentoGlaze.PLUM_LAVENDER),
    VIBE_AND_EXPORT("氛围套件与导出", "白噪音氛围 · 导出 .qtheme", SettingsBentoGlaze.SKY_SLATE)
}

internal fun ThemeStudioSubpage.iconVector(): ImageVector = when (this) {
    ThemeStudioSubpage.PAGE_WALLPAPER -> Icons.Rounded.Image
    ThemeStudioSubpage.CARD_APPEARANCE -> Icons.Rounded.Layers
    ThemeStudioSubpage.READER_STYLE -> Icons.Rounded.Style
    ThemeStudioSubpage.TAB_ICONS -> Icons.Rounded.Widgets
    ThemeStudioSubpage.BOOKSHELF_COVER -> Icons.Rounded.Palette
    ThemeStudioSubpage.VIBE_AND_EXPORT -> Icons.Rounded.AutoAwesome
}

/**
 * Ambient vibe preset options for subpage #6 (`氛围套件与导出`).
 */
enum class ThemeAmbientVibePreset(val rawValue: String, val displayName: String, val subtitle: String) {
    NONE("none", "静音清朗", "不叠加背景白噪音"),
    RAIN_STUDY("rainStudy", "夜雨书房", "细雨落檐与纸页微响"),
    FOREST_WIND("forestWind", "松林清风", "山风拂叶的舒缓律动"),
    CAFE_WARM("cafeWarm", "暖灯茶室", "轻柔木屋茶室环境声"),
    NIGHT_FIRE("nightFire", "炉火夜读", "壁炉微火陪伴深夜阅读")
}

/**
 * Pure immutable [ThemePack] editor facade delegating to `:core:theme` [ThemePackEditorHelpers].
 */
object ThemeStudioSubpageEditorLogic {
    fun updateWallpaper(
        pack: ThemePack,
        blur: Double? = null,
        overlayOpacity: Double? = null,
        glassStyle: GlassMaterialStyle? = null,
        glassTintOpacity: Double? = null
    ): ThemePack = ThemePackEditorHelpers.withBackgroundConfig(
        pack = pack,
        backgroundBlur = blur,
        backgroundOverlayOpacity = overlayOpacity,
        glassStyle = glassStyle,
        glassTintOpacity = glassTintOpacity
    )

    fun updateCard(
        pack: ThemePack,
        cornerRadius: Double? = null,
        cardOpacity: Double? = null,
        borderWidth: Double? = null,
        specularHighlightEnabled: Boolean? = null,
        nineSliceEnabled: Boolean? = null
    ): ThemePack = ThemePackEditorHelpers.withCardAppearance(
        pack = pack,
        cardCornerRadius = cornerRadius,
        cardOpacity = cardOpacity,
        borderWidth = borderWidth,
        specularHighlightEnabled = specularHighlightEnabled,
        nineSlice = nineSliceEnabled?.let { enabled ->
            (pack.chrome.settingsCard.nineSlice ?: CardNineSliceConfig()).copy(isEnabled = enabled)
        }
    )

    fun updateReaderStyle(
        pack: ThemePack,
        texture: ReaderPaperTexture? = null,
        titleAlignment: ChapterTitleAlignment? = null,
        titleDecoration: ChapterTitleDecoration? = null,
        titleSizeDelta: Double? = null,
        bubbleStyle: CommentBubbleStyle? = null,
        godCommentMaxCount: Int? = null,
        chapterTitleCSS: String? = null,
        commentBubbleCSS: String? = null
    ): ThemePack = ThemePackEditorHelpers.withReaderPaperAndStyle(
        pack = pack,
        texture = texture,
        chapterTitleAlignment = titleAlignment,
        chapterTitleDecoration = titleDecoration,
        chapterTitleSizeDelta = titleSizeDelta,
        commentBubbleStyle = bubbleStyle,
        godCommentMaxCount = godCommentMaxCount,
        chapterTitleCSS = chapterTitleCSS,
        commentBubbleCSS = commentBubbleCSS
    )

    fun applyIconSymbolOverride(pack: ThemePack, slot: ThemeIconSlot, symbolName: String): ThemePack =
        ThemePackEditorHelpers.withIconOverride(pack, slot, ThemeIconOverride(symbolName = symbolName.trim()))

    fun resetIconOverride(pack: ThemePack, slot: ThemeIconSlot): ThemePack =
        ThemePackEditorHelpers.removingIconOverride(pack, slot)

    fun updateBookshelfCover(
        pack: ThemePack,
        titleFontStyle: ThemeTitleFontStyle? = null,
        listDensity: ThemeListDensity? = null,
        forceDefaultCover: Boolean? = null
    ): ThemePack = ThemePackEditorHelpers.withBookshelfAndCoverStyle(
        pack = pack,
        titleFontStyle = titleFontStyle,
        listDensity = listDensity,
        forceDefaultCover = forceDefaultCover
    )
}

/**
 * Hosts whichever of the 6 in-app Theme Studio visual editors is currently open.
 */
@Composable
internal fun ThemeStudioSubpageHost(
    subpage: ThemeStudioSubpage,
    activePack: ThemePack,
    ambientPreset: ThemeAmbientVibePreset,
    onSelectAmbientPreset: (ThemeAmbientVibePreset) -> Unit,
    onUpdateThemePack: (ThemePack) -> Unit,
    onImportWallpaper: () -> Unit,
    onExportThemePack: (ThemePack) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val palette = LocalAppSkinPalette.current
    val contrastItems = remember(activePack, palette.isDarkAppearance) {
        ThemePackEditorHelpers.auditActiveContrast(activePack, isDark = palette.isDarkAppearance)
    }

    GroupedStudyCanvas(modifier = modifier.fillMaxSize(), palette = palette) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "subpage_topbar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LiquidGlassIconOrb(onClick = onBack, palette = palette, contentDescription = "返回主题工坊") {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = palette.inkPrimary, modifier = Modifier.size(20.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = subpage.title,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.inkPrimary
                        )
                        Text(
                            text = "当前编辑：${activePack.name} · ${subpage.subtitle}",
                            fontSize = 12.sp,
                            color = palette.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            when (subpage) {
                ThemeStudioSubpage.PAGE_WALLPAPER -> {
                    item(key = "wallpaper_editor") {
                        PorcelainBentoCard(glaze = SettingsBentoGlaze.ROSE_ACCENT, palette = palette, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text("壁纸与玻璃材质", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.inkPrimary)
                                LiquidGlassProminentButton(
                                    onClick = onImportWallpaper,
                                    palette = palette,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text("导入浅色 / 深色双模壁纸")
                                }
                                Text(
                                    text = "背景高斯模糊：${activePack.chrome.backgroundBlur.roundToInt()} dp",
                                    fontSize = 13.sp,
                                    color = palette.inkPrimary
                                )
                                Slider(
                                    value = activePack.chrome.backgroundBlur.toFloat().coerceIn(0f, 40f),
                                    onValueChange = { v ->
                                        onUpdateThemePack(ThemeStudioSubpageEditorLogic.updateWallpaper(activePack, blur = v.toDouble()))
                                    },
                                    valueRange = 0f..40f,
                                    colors = editorSliderColors(palette)
                                )
                                Text(
                                    text = "壁纸遮罩对比度保护：${(activePack.chrome.backgroundOverlayOpacity * 100).roundToInt()}%",
                                    fontSize = 13.sp,
                                    color = palette.inkPrimary
                                )
                                Slider(
                                    value = activePack.chrome.backgroundOverlayOpacity.toFloat().coerceIn(0f, 1f),
                                    onValueChange = { v ->
                                        onUpdateThemePack(ThemeStudioSubpageEditorLogic.updateWallpaper(activePack, overlayOpacity = v.toDouble()))
                                    },
                                    valueRange = 0f..1f,
                                    colors = editorSliderColors(palette)
                                )
                                Text("液态玻璃材质风格", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    GlassMaterialStyle.entries.forEach { style ->
                                        EditorChoicePill(
                                            label = style.displayName,
                                            selected = activePack.chrome.glassStyle == style,
                                            palette = palette,
                                            onClick = {
                                                onUpdateThemePack(ThemeStudioSubpageEditorLogic.updateWallpaper(activePack, glassStyle = style))
                                            }
                                        )
                                    }
                                }
                                Text(
                                    text = "玻璃染色浓度：${(activePack.chrome.glassTintOpacity * 100).roundToInt()}%",
                                    fontSize = 13.sp,
                                    color = palette.inkPrimary
                                )
                                Slider(
                                    value = activePack.chrome.glassTintOpacity.toFloat().coerceIn(0f, 0.8f),
                                    onValueChange = { v ->
                                        onUpdateThemePack(ThemeStudioSubpageEditorLogic.updateWallpaper(activePack, glassTintOpacity = v.toDouble()))
                                    },
                                    valueRange = 0f..0.8f,
                                    colors = editorSliderColors(palette)
                                )
                            }
                        }
                    }
                }

                ThemeStudioSubpage.CARD_APPEARANCE -> {
                    item(key = "card_preview") {
                        val radius = activePack.chrome.cardCornerRadius.toFloat().coerceIn(4f, 28f).dp
                        val opacity = activePack.chrome.cardOpacity.toFloat().coerceIn(0.15f, 1f)
                        val borderW = activePack.chrome.settingsCard.borderWidth.toFloat().coerceIn(0f, 3f).dp
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(radius))
                                .background(palette.cardSurface.copy(alpha = opacity))
                                .border(borderW, palette.cardBorder, RoundedCornerShape(radius))
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("卡片实时预览", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.inkPrimary)
                            Text(
                                "圆角 ${activePack.chrome.cardCornerRadius.roundToInt()}dp · 不透明度 ${(opacity * 100).roundToInt()}% · 描边 ${"%.1f".format(activePack.chrome.settingsCard.borderWidth)}dp",
                                fontSize = 12.sp,
                                color = palette.inkSecondary
                            )
                        }
                    }
                    item(key = "card_controls") {
                        GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text("卡片圆角：${activePack.chrome.cardCornerRadius.roundToInt()} dp", fontSize = 13.sp, color = palette.inkPrimary)
                                Slider(
                                    value = activePack.chrome.cardCornerRadius.toFloat().coerceIn(4f, 28f),
                                    onValueChange = { v ->
                                        onUpdateThemePack(ThemeStudioSubpageEditorLogic.updateCard(activePack, cornerRadius = v.toDouble()))
                                    },
                                    valueRange = 4f..28f,
                                    colors = editorSliderColors(palette)
                                )
                                Text("卡片不透明度：${(activePack.chrome.cardOpacity * 100).roundToInt()}%", fontSize = 13.sp, color = palette.inkPrimary)
                                Slider(
                                    value = activePack.chrome.cardOpacity.toFloat().coerceIn(0.15f, 1f),
                                    onValueChange = { v ->
                                        onUpdateThemePack(ThemeStudioSubpageEditorLogic.updateCard(activePack, cardOpacity = v.toDouble()))
                                    },
                                    valueRange = 0.15f..1f,
                                    colors = editorSliderColors(palette)
                                )
                                Text("卡片描边宽度：${"%.1f".format(activePack.chrome.settingsCard.borderWidth)} dp", fontSize = 13.sp, color = palette.inkPrimary)
                                Slider(
                                    value = activePack.chrome.settingsCard.borderWidth.toFloat().coerceIn(0f, 3f),
                                    onValueChange = { v ->
                                        onUpdateThemePack(ThemeStudioSubpageEditorLogic.updateCard(activePack, borderWidth = v.toDouble()))
                                    },
                                    valueRange = 0f..3f,
                                    colors = editorSliderColors(palette)
                                )
                                EditorToggleRow(
                                    title = "菲涅尔镜面高光边（Specular Rim）",
                                    subtitle = "为液态玻璃卡片叠加顶部微光描边",
                                    checked = activePack.resolvedSurfaceTokens.specularHighlightEnabled,
                                    palette = palette,
                                    onCheckedChange = { enabled ->
                                        onUpdateThemePack(ThemeStudioSubpageEditorLogic.updateCard(activePack, specularHighlightEnabled = enabled))
                                    }
                                )
                                EditorToggleRow(
                                    title = "九宫格 .9 卡片纹理模式",
                                    subtitle = "启用后自动退让瓷釉渐变以完整呈现自定义贴图",
                                    checked = activePack.chrome.settingsCard.nineSlice?.isEnabled == true,
                                    palette = palette,
                                    onCheckedChange = { enabled ->
                                        onUpdateThemePack(ThemeStudioSubpageEditorLogic.updateCard(activePack, nineSliceEnabled = enabled))
                                    }
                                )
                            }
                        }
                    }
                }

                ThemeStudioSubpage.READER_STYLE -> {
                    item(key = "reader_style_editor") {
                        var titleCssDraft by remember(activePack.id, activePack.chapterTitleCSS) {
                            mutableStateOf(activePack.chapterTitleCSS.orEmpty())
                        }
                        var bubbleCssDraft by remember(activePack.id, activePack.commentBubbleCSS) {
                            mutableStateOf(activePack.commentBubbleCSS.orEmpty())
                        }
                        GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text("纸张底纹材质", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ReaderPaperTexture.entries.forEach { tex ->
                                        EditorChoicePill(
                                            label = tex.displayName,
                                            selected = activePack.readerPaper.texture == tex,
                                            palette = palette,
                                            onClick = {
                                                onUpdateThemePack(ThemeStudioSubpageEditorLogic.updateReaderStyle(activePack, texture = tex))
                                            }
                                        )
                                    }
                                }

                                Text("章节标题对齐与装饰", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ChapterTitleAlignment.entries.forEach { align ->
                                        EditorChoicePill(
                                            label = align.displayName,
                                            selected = activePack.chapterTitle.alignment == align,
                                            palette = palette,
                                            onClick = {
                                                onUpdateThemePack(ThemeStudioSubpageEditorLogic.updateReaderStyle(activePack, titleAlignment = align))
                                            }
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ChapterTitleDecoration.entries.forEach { deco ->
                                        EditorChoicePill(
                                            label = deco.displayName,
                                            selected = activePack.chapterTitle.decoration == deco,
                                            palette = palette,
                                            onClick = {
                                                onUpdateThemePack(ThemeStudioSubpageEditorLogic.updateReaderStyle(activePack, titleDecoration = deco))
                                            }
                                        )
                                    }
                                }

                                Text("章标题字号增量：+${activePack.chapterTitle.sizeDelta.roundToInt()} sp", fontSize = 13.sp, color = palette.inkPrimary)
                                Slider(
                                    value = activePack.chapterTitle.sizeDelta.toFloat().coerceIn(-4f, 16f),
                                    onValueChange = { v ->
                                        onUpdateThemePack(ThemeStudioSubpageEditorLogic.updateReaderStyle(activePack, titleSizeDelta = v.toDouble()))
                                    },
                                    valueRange = -4f..16f,
                                    colors = editorSliderColors(palette)
                                )

                                Text("段评气泡样式与神评上限（${activePack.commentStyle.godCommentMaxCount} 条）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CommentBubbleStyle.entries.forEach { bs ->
                                        EditorChoicePill(
                                            label = bs.displayName,
                                            selected = activePack.commentStyle.bubbleStyle == bs,
                                            palette = palette,
                                            onClick = {
                                                onUpdateThemePack(ThemeStudioSubpageEditorLogic.updateReaderStyle(activePack, bubbleStyle = bs))
                                            }
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    (1..5).forEach { count ->
                                        EditorChoicePill(
                                            label = "$count 条",
                                            selected = activePack.commentStyle.godCommentMaxCount == count,
                                            palette = palette,
                                            onClick = {
                                                onUpdateThemePack(ThemeStudioSubpageEditorLogic.updateReaderStyle(activePack, godCommentMaxCount = count))
                                            }
                                        )
                                    }
                                }

                                HorizontalDivider(color = palette.cardBorder)
                                Text("自定义章节标题 CSS", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.inkSecondary)
                                EditorCssField(value = titleCssDraft, onValueChange = { titleCssDraft = it }, placeholder = "例如：border-bottom: 1px solid accent; padding-bottom: 8px;", palette = palette)
                                Text("自定义段评气泡 CSS", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.inkSecondary)
                                EditorCssField(value = bubbleCssDraft, onValueChange = { bubbleCssDraft = it }, placeholder = "例如：border-radius: 10px; opacity: 0.9;", palette = palette)
                                LiquidGlassProminentButton(
                                    onClick = {
                                        onUpdateThemePack(
                                            ThemeStudioSubpageEditorLogic.updateReaderStyle(
                                                activePack,
                                                chapterTitleCSS = titleCssDraft.trim(),
                                                commentBubbleCSS = bubbleCssDraft.trim()
                                            )
                                        )
                                    },
                                    palette = palette,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("应用阅读器 CSS 样式")
                                }
                            }
                        }
                    }
                }

                ThemeStudioSubpage.TAB_ICONS -> {
                    item(key = "icon_group_tabs") {
                        var selectedGroup by remember { mutableStateOf(ThemeIconGroup.TAB_BAR) }
                        val slots = remember(selectedGroup) { ThemeIconSlot.slotsIn(selectedGroup) }
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "全应用共 ${ThemeIconSlot.entries.size} 个图标槽位 · 当前已覆写 ${activePack.iconOverrides.size} 个",
                                fontSize = 12.sp,
                                color = palette.inkSecondary
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ThemeIconGroup.entries.forEach { group ->
                                    EditorChoicePill(
                                        label = "${group.displayName} (${ThemeIconSlot.slotsIn(group).size})",
                                        selected = selectedGroup == group,
                                        palette = palette,
                                        onClick = { selectedGroup = group }
                                    )
                                }
                            }
                            GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    slots.forEachIndexed { idx, slot ->
                                        val override = activePack.iconOverrides[slot.rawValue]
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 52.dp)
                                                .padding(horizontal = 14.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = slot.displayName,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = palette.inkPrimary
                                                )
                                                Text(
                                                    text = override?.let { "覆写：${it.symbolName ?: it.imageFilename ?: "自定义图片"}" }
                                                        ?: slot.rawValue,
                                                    fontSize = 11.sp,
                                                    color = if (override != null) palette.accent else palette.inkMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (override != null) {
                                                LiquidGlassCapsuleButton(
                                                    onClick = {
                                                        onUpdateThemePack(ThemeStudioSubpageEditorLogic.resetIconOverride(activePack, slot))
                                                    },
                                                    palette = palette
                                                ) {
                                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                                    Text("重置", fontSize = 11.sp)
                                                }
                                            } else {
                                                LiquidGlassCapsuleButton(
                                                    onClick = {
                                                        onUpdateThemePack(
                                                            ThemeStudioSubpageEditorLogic.applyIconSymbolOverride(
                                                                activePack,
                                                                slot,
                                                                "custom_${slot.rawValue}"
                                                            )
                                                        )
                                                    },
                                                    palette = palette
                                                ) {
                                                    Text("覆写", fontSize = 11.sp)
                                                }
                                            }
                                        }
                                        if (idx < slots.lastIndex) {
                                            HorizontalDivider(color = palette.cardBorder, modifier = Modifier.padding(start = 14.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                ThemeStudioSubpage.BOOKSHELF_COVER -> {
                    item(key = "bookshelf_cover_editor") {
                        GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text("书架标题字体风格", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ThemeTitleFontStyle.entries.forEach { style ->
                                        EditorChoicePill(
                                            label = style.displayName,
                                            selected = activePack.chrome.titleFontStyle == style,
                                            palette = palette,
                                            onClick = {
                                                onUpdateThemePack(ThemeStudioSubpageEditorLogic.updateBookshelfCover(activePack, titleFontStyle = style))
                                            }
                                        )
                                    }
                                }
                                Text("书架列表密度", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.inkPrimary)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ThemeListDensity.entries.forEach { density ->
                                        EditorChoicePill(
                                            label = density.displayName,
                                            selected = activePack.chrome.listDensity == density,
                                            palette = palette,
                                            onClick = {
                                                onUpdateThemePack(ThemeStudioSubpageEditorLogic.updateBookshelfCover(activePack, listDensity = density))
                                            }
                                        )
                                    }
                                }
                                EditorToggleRow(
                                    title = "强制使用主题默认封面池",
                                    subtitle = "统一书架所有书籍封面视觉风格",
                                    checked = activePack.chrome.forceDefaultCover,
                                    palette = palette,
                                    onCheckedChange = { force ->
                                        onUpdateThemePack(ThemeStudioSubpageEditorLogic.updateBookshelfCover(activePack, forceDefaultCover = force))
                                    }
                                )
                            }
                        }
                    }
                }

                ThemeStudioSubpage.VIBE_AND_EXPORT -> {
                    item(key = "vibe_presets") {
                        PorcelainBentoCard(glaze = SettingsBentoGlaze.SKY_SLATE, palette = palette, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("伴读氛围白噪音预设", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.inkPrimary)
                                ThemeAmbientVibePreset.entries.forEach { preset ->
                                    val selected = preset == ambientPreset
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (selected) palette.accent.copy(alpha = 0.14f) else palette.cardSurface)
                                            .clickable { onSelectAmbientPreset(preset) }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = preset.displayName,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (selected) palette.accent else palette.inkPrimary
                                            )
                                            Text(text = preset.subtitle, fontSize = 11.sp, color = palette.inkSecondary)
                                        }
                                        if (selected) {
                                            Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "export_pack") {
                        GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("导出主题包（.qtheme / .qthemeset）", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.inkPrimary)
                                Text(
                                    text = "将当前配色、壁纸、100 槽位图标覆写与阅读器 CSS 完整打包为跨端兼容的 Schema v5 主题包。",
                                    fontSize = 12.sp,
                                    color = palette.inkSecondary
                                )
                                LiquidGlassProminentButton(
                                    onClick = { onExportThemePack(activePack) },
                                    palette = palette,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text("导出「${activePack.name}」.qtheme")
                                }
                            }
                        }
                    }
                }
            }

            if (contrastItems.isNotEmpty()) {
                item(key = "contrast_audit") {
                    GroupedStudyCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "WCAG 对比度自检（${if (palette.isDarkAppearance) "深色" else "浅色"}）",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.inkPrimary
                            )
                            contrastItems.forEach { item ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(text = item.title, fontSize = 12.sp, color = palette.inkSecondary)
                                    Text(
                                        text = "${"%.1f".format(item.ratio)}:1 ${item.gradeLabel}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (item.isHealthy) palette.accent else palette.destructiveInk
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun editorSliderColors(palette: AppSkinPalette) = SliderDefaults.colors(
    thumbColor = palette.accent,
    activeTrackColor = palette.accent,
    inactiveTrackColor = palette.cardBorder
)

@Composable
private fun EditorChoicePill(
    label: String,
    selected: Boolean,
    palette: AppSkinPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 40.dp)
            .clip(CapsuleShape)
            .background(if (selected) palette.accent.copy(alpha = 0.16f) else palette.groupedCanvas)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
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

@Composable
private fun EditorToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    palette: AppSkinPalette,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = palette.inkPrimary)
            Text(text = subtitle, fontSize = 11.sp, color = palette.inkSecondary)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.primaryButtonFg,
                checkedTrackColor = palette.accent,
                uncheckedThumbColor = palette.inkMuted,
                uncheckedTrackColor = palette.cardBorder
            )
        )
    }
}

@Composable
private fun EditorCssField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    palette: AppSkinPalette
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.groupedCanvas)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) {
            Text(text = placeholder, fontSize = 12.sp, color = palette.inkMuted)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(color = palette.inkPrimary, fontSize = 12.sp),
            cursorBrush = SolidColor(palette.accent),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
