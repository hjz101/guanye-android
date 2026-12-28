package com.novelreader.app.core.theme

/**
 * Pure immutable [ThemePack] mutation helpers for the 6 in-app Theme Studio visual editors
 * plus active-mode WCAG contrast auditing wrapping [ThemeContrastAuditor].
 */
object ThemePackEditorHelpers {

    /**
     * Updates global background wallpaper, blur, overlay opacity, and Liquid Glass material/tint settings.
     * Pass `null` for any parameter you want to leave unchanged (use [clearLightWallpaper]/[clearDarkWallpaper] to remove).
     */
    fun withBackgroundConfig(
        pack: ThemePack,
        lightImageFilename: String? = null,
        clearLightWallpaper: Boolean = false,
        darkImageFilename: String? = null,
        clearDarkWallpaper: Boolean = false,
        backgroundBlur: Double? = null,
        backgroundOverlayOpacity: Double? = null,
        glassStyle: GlassMaterialStyle? = null,
        glassTintHex: String? = null,
        darkGlassTintHex: String? = null,
        glassTintOpacity: Double? = null
    ): ThemePack {
        val nextChrome = pack.chrome.copy(
            backgroundImageFilename = when {
                clearLightWallpaper -> null
                lightImageFilename != null -> lightImageFilename.ifBlank { null }
                else -> pack.chrome.backgroundImageFilename
            },
            darkBackgroundImageFilename = when {
                clearDarkWallpaper -> null
                darkImageFilename != null -> darkImageFilename.ifBlank { null }
                else -> pack.chrome.darkBackgroundImageFilename
            },
            backgroundBlur = backgroundBlur ?: pack.chrome.backgroundBlur,
            backgroundOverlayOpacity = backgroundOverlayOpacity ?: pack.chrome.backgroundOverlayOpacity,
            glassStyle = glassStyle ?: pack.chrome.glassStyle,
            glassTintHex = glassTintHex ?: pack.chrome.glassTintHex,
            darkGlassTintHex = darkGlassTintHex ?: pack.chrome.darkGlassTintHex,
            glassTintOpacity = glassTintOpacity ?: pack.chrome.glassTintOpacity
        )
        return pack.copy(chrome = nextChrome).normalized()
    }

    /**
     * Updates card geometry, opacity, border, specular highlight rim, and 9-slice configuration.
     */
    fun withCardAppearance(
        pack: ThemePack,
        cardCornerRadius: Double? = null,
        cardOpacity: Double? = null,
        cardSurfaceHex: String? = null,
        darkCardSurfaceHex: String? = null,
        borderColorHex: String? = null,
        borderWidth: Double? = null,
        specularHighlightEnabled: Boolean? = null,
        specularRimIntensity: Double? = null,
        nineSlice: CardNineSliceConfig? = null
    ): ThemePack {
        val nextSettingsCard = pack.chrome.settingsCard.copy(
            cardOpacity = cardOpacity ?: pack.chrome.settingsCard.cardOpacity,
            borderColorHex = borderColorHex ?: pack.chrome.settingsCard.borderColorHex,
            borderWidth = borderWidth ?: pack.chrome.settingsCard.borderWidth,
            nineSlice = nineSlice ?: pack.chrome.settingsCard.nineSlice
        )
        val nextChrome = pack.chrome.copy(
            cardCornerRadius = cardCornerRadius ?: pack.chrome.cardCornerRadius,
            cardOpacity = cardOpacity ?: pack.chrome.cardOpacity,
            cardSurfaceHex = cardSurfaceHex ?: pack.chrome.cardSurfaceHex,
            darkCardSurfaceHex = darkCardSurfaceHex ?: pack.chrome.darkCardSurfaceHex,
            settingsCard = nextSettingsCard
        )
        val baseTokens = pack.surfaceTokens ?: ThemeSurfaceTokens.resolved(pack)
        val nextTokens = baseTokens.copy(
            specularHighlightEnabled = specularHighlightEnabled ?: baseTokens.specularHighlightEnabled,
            specularRimIntensity = specularRimIntensity ?: baseTokens.specularRimIntensity
        )
        return pack.copy(chrome = nextChrome, surfaceTokens = nextTokens).normalized()
    }

    /**
     * Updates reader paper colors/texture, chapter title style, comment bubbles, god-comment cap (`1..5`), and CSS.
     */
    fun withReaderPaperAndStyle(
        pack: ThemePack,
        lightBackgroundHex: String? = null,
        lightTextHex: String? = null,
        darkBackgroundHex: String? = null,
        darkTextHex: String? = null,
        texture: ReaderPaperTexture? = null,
        textureIntensity: Double? = null,
        chapterTitleAlignment: ChapterTitleAlignment? = null,
        chapterTitleDecoration: ChapterTitleDecoration? = null,
        chapterTitleSizeDelta: Double? = null,
        commentBubbleStyle: CommentBubbleStyle? = null,
        godCommentMaxCount: Int? = null,
        chapterTitleCSS: String? = null,
        commentBubbleCSS: String? = null,
        godCommentCSS: String? = null
    ): ThemePack {
        val nextPaper = pack.readerPaper.copy(
            lightBackgroundHex = lightBackgroundHex ?: pack.readerPaper.lightBackgroundHex,
            lightTextHex = lightTextHex ?: pack.readerPaper.lightTextHex,
            darkBackgroundHex = darkBackgroundHex ?: pack.readerPaper.darkBackgroundHex,
            darkTextHex = darkTextHex ?: pack.readerPaper.darkTextHex,
            texture = texture ?: pack.readerPaper.texture,
            textureIntensity = textureIntensity ?: pack.readerPaper.textureIntensity,
            linkPaperColors = if (lightBackgroundHex != null || darkBackgroundHex != null) true else pack.readerPaper.linkPaperColors
        )
        val nextTitle = pack.chapterTitle.copy(
            alignment = chapterTitleAlignment ?: pack.chapterTitle.alignment,
            decoration = chapterTitleDecoration ?: pack.chapterTitle.decoration,
            sizeDelta = chapterTitleSizeDelta ?: pack.chapterTitle.sizeDelta
        )
        val nextComments = pack.commentStyle.copy(
            bubbleStyle = commentBubbleStyle ?: pack.commentStyle.bubbleStyle,
            godCommentMaxCount = godCommentMaxCount?.coerceIn(1, 5) ?: pack.commentStyle.godCommentMaxCount
        )
        return pack.copy(
            readerPaper = nextPaper,
            chapterTitle = nextTitle,
            commentStyle = nextComments,
            chapterTitleCSS = chapterTitleCSS ?: pack.chapterTitleCSS,
            commentBubbleCSS = commentBubbleCSS ?: pack.commentBubbleCSS,
            godCommentCSS = godCommentCSS ?: pack.godCommentCSS
        ).normalized()
    }

    /** Adds or updates a single icon slot override by [ThemeIconSlot]. */
    fun withIconOverride(
        pack: ThemePack,
        slot: ThemeIconSlot,
        override: ThemeIconOverride
    ): ThemePack = withIconOverride(pack, slot.rawValue, override)

    /** Adds or updates a single icon slot override by string key. */
    fun withIconOverride(
        pack: ThemePack,
        slotKey: String,
        override: ThemeIconOverride
    ): ThemePack {
        val key = slotKey.trim()
        if (key.isEmpty()) return pack
        val updated = pack.iconOverrides.toMutableMap()
        updated[key] = override
        return pack.copy(iconOverrides = updated)
    }

    /** Removes an icon slot override by [ThemeIconSlot]. */
    fun removingIconOverride(pack: ThemePack, slot: ThemeIconSlot): ThemePack =
        removingIconOverride(pack, slot.rawValue)

    /** Removes an icon slot override by string key. */
    fun removingIconOverride(pack: ThemePack, slotKey: String): ThemePack {
        if (slotKey !in pack.iconOverrides) return pack
        val updated = pack.iconOverrides.toMutableMap()
        updated.remove(slotKey)
        return pack.copy(iconOverrides = updated)
    }

    /** Updates bookshelf cover images/defaults, title font style, list density, and accent colors. */
    fun withBookshelfAndCoverStyle(
        pack: ThemePack,
        defaultCoverLightFilenames: List<String>? = null,
        defaultCoverDarkFilenames: List<String>? = null,
        forceDefaultCover: Boolean? = null,
        titleFontStyle: ThemeTitleFontStyle? = null,
        listDensity: ThemeListDensity? = null,
        accentHex: String? = null,
        darkAccentHex: String? = null
    ): ThemePack {
        val nextChrome = pack.chrome.copy(
            defaultCoverLightFilenames = defaultCoverLightFilenames ?: pack.chrome.defaultCoverLightFilenames,
            defaultCoverDarkFilenames = defaultCoverDarkFilenames ?: pack.chrome.defaultCoverDarkFilenames,
            forceDefaultCover = forceDefaultCover ?: pack.chrome.forceDefaultCover,
            titleFontStyle = titleFontStyle ?: pack.chrome.titleFontStyle,
            listDensity = listDensity ?: pack.chrome.listDensity,
            accentHex = accentHex ?: pack.chrome.accentHex,
            darkAccentHex = darkAccentHex ?: pack.chrome.darkAccentHex
        )
        return pack.copy(chrome = nextChrome).normalized()
    }

    /**
     * Runs [ThemeContrastAuditor.audit] and returns the active light or dark mode audit items
     * (paper/ink, card/ink, accent/canvas).
     */
    fun auditActiveContrast(pack: ThemePack, isDark: Boolean): List<ThemeContrastAuditor.AuditItem> =
        ThemeContrastAuditor.audit(pack).filter { it.isDark == isDark }
}
