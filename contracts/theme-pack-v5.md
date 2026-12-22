# ThemePack Schema v5, AppSkinPalette, Archives & Live Bridge Contract

Authoritative iOS sources:
- `NovelReader/Theme/ThemePack.swift`
- `NovelReader/Theme/ThemePackCoreEnums.swift`
- `NovelReader/Theme/ThemePackConfigs.swift`
- `NovelReader/Theme/ThemeSurfaceTokens.swift`
- `NovelReader/Theme/ThemeChromeAndCardConfigs.swift`
- `NovelReader/Theme/ThemeNineSlice.swift`
- `NovelReader/Theme/BookDetailThemeConfig.swift`
- `NovelReader/Theme/AppSkin.swift`
- `NovelReader/Theme/ThemeColorExtractor.swift`
- `NovelReader/Theme/ThemeArchiveService.swift`
- `NovelReader/Theme/ThemeCollectionArchiveService.swift`
- `NovelReader/Theme/LaunchAnimationStore.swift`
- `NovelReader/Theme/LoadingAnimationStore.swift`
- `NovelReader/Theme/ThemeLiveBridgeServer.swift`
- `NovelReader/Models/JournalWidgetModels.swift`

Golden fixture: [fixtures/theme-pack-v5-sample.json](fixtures/theme-pack-v5-sample.json)

---

## 1. Built-In Skins (`AppSkinKind`) & Built-In Theme Packs

### 1.1 `AppSkinKind` Enum
Raw string values (unknown values MUST leniently fall back to `"pureGlass"`):
- `pureGlass` — displayName: `"原生清朗"`, tagline: `"极净纯色与清透液态玻璃"`
- `mistCeladon` — displayName: `"青岚琉璃"`, tagline: `"淡青护眼与青瓷液态玻璃"`
- `midnightPrism` — displayName: `"静谧深海"`, tagline: `"冷净画布与深海靛蓝玻璃"`

### 1.2 Built-In Packs
Android bundles **3 code-defined built-in packs** (`pureGlass`, `mistCeladon`, `midnightPrism`); the 35 external `.qtheme` files under repository root `Themes/` are NEVER bundled into APK assets.
> Note: iOS `ThemePack.builtInPacks` also defines a 4th code-only pack `builtin.warmIvoryGlass` (`baseSkin: .pureGlass`, `accentHex: "#B4532A"`, `canvasTintHex: "#FBF8F3"`, `darkAccentHex: "#E8875A"`, `darkCanvasTintHex: "#110F0D"`, `titleFontStyle: .bookSerif`, `texture: .xuanPaper`, `textureIntensity: 0.25`, `lightBackgroundHex: "#F7F2E7"`, `lightTextHex: "#241D15"`, `darkBackgroundHex: "#14110E"`, `darkTextHex: "#D8CEC0"`). If an imported WebDAV backup references `activePackID == "builtin.warmIvoryGlass"`, Android should fall back cleanly to `builtin.pureGlass` (or optionally recognize the preset).

| Field | `builtin.pureGlass` | `builtin.mistCeladon` | `builtin.midnightPrism` |
| :--- | :--- | :--- | :--- |
| `id` | `"builtin.pureGlass"` | `"builtin.mistCeladon"` | `"builtin.midnightPrism"` |
| `baseSkin` | `"pureGlass"` | `"mistCeladon"` | `"midnightPrism"` |
| `chrome.cardCornerRadius` | `20` | `20` | `22` |
| `chrome.cardOpacity` | `1.0` | `1.0` | `1.0` |
| `chrome.glassStyle` | `"clear"` | `"regular"` | `"regular"` |
| `chrome.glassTintHex` / `darkGlassTintHex` | `null` / `null` | `"#0D9488"` / `"#2DD4BF"` | `"#4F46E5"` / `"#38BDF8"` |
| `chrome.glassTintOpacity` | `0.0` | `0.10` | `0.12` |
| `chrome.titleFontStyle` / `listDensity` | `"systemModern"` / `"standard"` | `"systemModern"` / `"standard"` | `"systemModern"` / `"standard"` |
| `readerPaper.linkPaperColors` | `true` | `true` | `true` |
| `readerPaper.lightBackgroundHex` / `lightTextHex` | `"#FFFFFF"` / `"#1A1A1D"` | `"#EFF6F2"` / `"#182822"` | `"#F5F7FB"` / `"#181E2B"` |
| `readerPaper.darkBackgroundHex` / `darkTextHex` | `"#0D0F12"` / `"#DCE2EC"` | `"#0A1411"` / `"#CBE0D8"` | `"#090E16"` / `"#D4E0EE"` |
| `chapterTitle` (`alignment`/`sizeDelta`/`decoration`/`top`/`bottom`/`split`) | `left`/`5`/`none`/`8`/`20`/`true` | `left`/`5`/`thinLine`/`8`/`20`/`true` | `left`/`5`/`none`/`8`/`20`/`true` |
| `commentStyle` (`bubbleStyle`/`radius`/`godCommentStyle`) | `capsule`/`8`/`tintedCard` | `capsule`/`8`/`tintedCard` | `minimal`/`8`/`accentBar` |
| `headerFooter` (`fontSize`/`opacity`/`chromeStyle`/`progressBarStyle`) | `11`/`0.45`/`minimal`/`hairline` | `11`/`0.48`/`glassCapsule`/`hairline` | `11`/`0.48`/`glassCapsule`/`chapterTicks` |

All 3 built-ins use `headerFooter`: `headerLeft="chapterTitle"`, `headerCenter="none"`, `headerRight="progressPercent"`, `footerLeft="progressPercent"`, `footerCenter="none"`, `footerRight="timeAndBattery"`, `showHeaderDivider=false`.

---

## 2. `AppSkinPalette` Semantic Tokens (Exact Linear sRGB Values)

Every UI color in Android MUST come from `AppSkinPalette` (no hardcoded `Color(0x...)` in feature/glass UI).

### 2.1 Base Palettes (`AppSkinPalette.palette(for: skin, colorScheme:)`)

All float triples are sRGB `(R, G, B)` in `[0.0, 1.0]`, with optional alpha `A`.

| Token | `pureGlass` Light | `pureGlass` Dark | `mistCeladon` Light | `mistCeladon` Dark | `midnightPrism` Light | `midnightPrism` Dark |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `canvasTop` | `(1.0, 1.0, 1.0)` | `(0.0, 0.0, 0.0)` | `(0.965, 0.985, 0.978)` | `(0.035, 0.065, 0.058)` | `(0.968, 0.976, 0.992)` | `(0.032, 0.045, 0.075)` |
| `canvasBottom` | `(0.949, 0.949, 0.969)` | `(0.0, 0.0, 0.0)` | `(0.925, 0.960, 0.948)` | `(0.025, 0.050, 0.045)` | `(0.932, 0.948, 0.976)` | `(0.022, 0.032, 0.056)` |
| `cardSurface` | `(1.0, 1.0, 1.0)` | `(0.11, 0.11, 0.118)` | `(1.0, 1.0, 1.0)` | `(0.085, 0.125, 0.115)` | `(1.0, 1.0, 1.0)` | `(0.082, 0.105, 0.155)` |
| `cardElevated` | `(0.949, 0.949, 0.969)` | `(0.173, 0.173, 0.18)` | `(0.915, 0.955, 0.942)` | `(0.125, 0.175, 0.162)` | `(0.925, 0.942, 0.972)` | `(0.125, 0.155, 0.215)` |
| `cardBorder` | `black @ 0.065` | `white @ 0.11` | `(0.05, 0.35, 0.30) @ 0.08` | `(0.55, 0.92, 0.85) @ 0.14` | `(0.18, 0.25, 0.45) @ 0.08` | `(0.55, 0.76, 1.0) @ 0.14` |
| `cardBorderWidth` | `0.5` | `0.5` | `0.5` | `0.5` | `0.5` | `0.5` |
| `inkPrimary` | `(0.07, 0.07, 0.08)` | `(0.96, 0.96, 0.97)` | `(0.07, 0.14, 0.12)` | `(0.93, 0.97, 0.96)` | `(0.08, 0.10, 0.16)` | `(0.94, 0.96, 0.99)` |
| `inkSecondary` | `(0.36, 0.36, 0.39)` | `(0.68, 0.68, 0.70)` | `(0.28, 0.40, 0.37)` | `(0.67, 0.78, 0.75)` | `(0.34, 0.39, 0.49)` | `(0.68, 0.74, 0.84)` |
| `inkMuted` | `(0.55, 0.55, 0.58)` | `(0.56, 0.56, 0.58)` | `(0.46, 0.56, 0.53)` | `(0.50, 0.62, 0.59)` | `(0.50, 0.55, 0.65)` | `(0.52, 0.58, 0.68)` |
| `accent` / `primaryButtonBg` | `(0.0, 0.478, 1.0)` | `(0.04, 0.52, 1.0)` | `(0.05, 0.58, 0.53)` | `(0.18, 0.83, 0.75)` | `(0.31, 0.275, 0.898)` | `(0.22, 0.74, 0.97)` |
| `primaryButtonFg` | `(1.0, 1.0, 1.0)` | `(1.0, 1.0, 1.0)` | `(1.0, 1.0, 1.0)` | `(0.04, 0.12, 0.10)` | `(1.0, 1.0, 1.0)` | `(0.03, 0.08, 0.14)` |
| `shelfTop` | `(0.95, 0.95, 0.96)` | `(0.14, 0.14, 0.15)` | `(0.90, 0.94, 0.92)` | `(0.11, 0.16, 0.15)` | `(0.91, 0.93, 0.97)` | `(0.11, 0.14, 0.20)` |
| `shelfBottom` | `(0.91, 0.91, 0.93)` | `(0.10, 0.10, 0.11)` | `(0.84, 0.90, 0.87)` | `(0.08, 0.12, 0.11)` | `(0.86, 0.89, 0.95)` | `(0.08, 0.10, 0.15)` |
| `shelfShadow` | `black @ 0.09` | `black @ 0.42` | `(0.05, 0.25, 0.20) @ 0.10` | `black @ 0.45` | `(0.10, 0.16, 0.32) @ 0.10` | `black @ 0.48` |
| `glassMaterialStyle` | `clear` | `clear` | `regular` | `regular` | `regular` | `regular` |

Derived tokens:
- `groupedCanvas`: dark → `canvasTop`; light + `pureGlass` → `(0.949, 0.949, 0.969)` (`#F2F2F7`); light + others → `canvasBottom`.
- `destructiveInk`: dark → `(1.0, 0.41, 0.43)`; light → `(0.85, 0.17, 0.20)`.
- `scaledCornerRadius(base)`: `clamp(base * (cardCornerRadius / 20.0), 4, 28)`.

### 2.2 Pack Override Resolution (`AppSkinPalette.palette(for: pack, colorScheme:)`)
- **Hex parsing**: strip non-alphanumerics; require exactly 6 hex digits (`RRGGBB`), alpha = `1.0`.
- **Perceived dark check** (`isPerceivedDark`): `0.299 * r + 0.587 * g + 0.114 * b < 0.45`.
- **Linear sRGB blend** (`blend(base, overlay, t)`): `c1 * (1 - t) + c2 * t` per RGBA channel, `t` clamped `[0, 1]`.
- **Dark-mode harmonization when dark hex is omitted**:
  - `harmonizeAccentForDarkMode(color)`: in HSB `(h, s, b)`, if `b >= 0.56` keep as-is; else `(h, max(s * 0.85, 0.32), 0.76)`.
  - `harmonizeCanvasForDarkMode(color)`: if `isPerceivedDark` keep as-is; else `(h, clamp(s * 1.4, 0.06, 0.26), 0.11)`.
- **Derived surfaces from `resolvedCanvasUI`** (when explicit `cardSurfaceHex`/`darkCardSurfaceHex` is absent):
  - `canvasBottom = blend(canvasUI, isDark ? black : rgb(0.90, 0.91, 0.94), isDark ? 0.16 : 0.25)`
  - `cardSurface = blend(canvasUI, white, isDark ? 0.08 : 0.72)`
  - `cardElevated = blend(customCard ?? canvasUI, isDark ? white : rgb(0.88, 0.89, 0.92), customCard != nil ? (isDark ? 0.12 : 0.18) : (isDark ? 0.14 : 0.24))`
- **`primaryButtonFg`**: if `resolvedAccentUI != nil`, `isPerceivedDark ? white : rgb(0.07, 0.07, 0.08)`; else `base.primaryButtonFg`.
- **Ink contrast under dark wallpapers** (`hasWallpaper && isDark`):
  - `inkSecondary`: `customInk @ 0.86` (or `white @ 0.86` if no custom ink); without dark wallpaper: `customInk @ 0.68` or `base.inkSecondary`.
  - `inkMuted`: `customInk @ 0.70` (or `white @ 0.70` if no custom ink); without dark wallpaper: `customInk @ 0.50` or `base.inkMuted`.
- **Palette clamps**:
  - `cardCornerRadius`: `[8, 30]` (JSON decode clamps `[0, 100]`, palette resolves `[8, 30]`)
  - `cardOpacity`: `[0.0, 1.0]`
  - `backgroundBlur`: `[0, 32]` (JSON decode `[0, 100]`, palette `[0, 32]`)
  - `backgroundOverlayOpacity`: `[0.0, 0.95]`
  - `glassTintOpacity`: `[0.0, 0.45]`
  - `specularRimIntensity`: `[0.0, 1.0]` (default `0.28`)

---

## 3. `ThemePack` JSON Schema (v5, Backward-Compatible with v4)

### 3.1 Top-Level Fields & Validation Rule
A JSON object is valid as a `ThemePack` **only if** it contains at least one identifying key:
`baseSkin`, `chrome`, `readerPaper`, `chapterTitle`, `commentStyle`, `headerFooter`, `typographyPreset`, `iconOverrides`, `chapterTitleCSS`, `commentBubbleCSS`, `godCommentCSS`, `surfaceTokens`, `bookDetail`. Otherwise decoding MUST fail.

All enum decoders MUST be **lenient** (unknown raw strings fall back to default enum case instead of failing the entire decode). All numeric decoders MUST reject non-finite values (`NaN`/`Infinity`) and clamp to the specified bounds.

| Key | Type | Default | Notes |
| :--- | :--- | :--- | :--- |
| `id` | `String` | new UUID | Replaced with fresh UUID on external `.qtheme` / `.qthemeset` import |
| `version` | `Int` | `5` | Current schema version is `5`; v4 packs omit `surfaceTokens` / `bookDetail` |
| `name` | `String` | `"自定义主题"` | |
| `tagline` | `String` | `"自定义液态玻璃主题"` | |
| `isBuiltIn` | `Bool` | `false` | Always forced `false` on export and import |
| `baseSkin` | `AppSkinKind` | `"pureGlass"` | `pureGlass \| mistCeladon \| midnightPrism` |
| `chrome` | `ChromeThemeConfig` | default | See §3.2 |
| `readerPaper` | `ReaderPaperThemeConfig` | default | See §3.3 |
| `chapterTitle` | `ChapterTitleThemeConfig` | default | See §3.4 |
| `commentStyle` | `CommentStyleThemeConfig` | default | See §3.5 |
| `headerFooter` | `ReaderHeaderFooterConfig` | default | See §3.6 |
| `typographyPreset` | `ThemeTypographyPreset?` | `null` | See §3.7 |
| `iconOverrides` | `Map<String, ThemeIconOverride>` | `{}` | Key is `ThemeIconSlot.rawValue` (72 slots); see §3.8 |
| `chapterTitleCSS` | `String?` | `null` | Optional CSS box override |
| `commentBubbleCSS` | `String?` | `null` | Optional CSS box override |
| `godCommentCSS` | `String?` | `null` | Optional CSS box override |
| `surfaceTokens` | `ThemeSurfaceTokens?` | `null` | Schema v5; see §3.9 |
| `bookDetail` | `BookDetailThemeConfig?` | `null` | Book detail layout/CSS/HTML; see §3.10 |

### 3.2 `ChromeThemeConfig`
- Optional hex strings: `accentHex`, `canvasTintHex`, `darkAccentHex`, `darkCanvasTintHex`, `cardSurfaceHex`, `darkCardSurfaceHex`, `inkPrimaryHex`, `darkInkPrimaryHex`, `cardBorderHex`, `darkCardBorderHex`, `glassTintHex`, `darkGlassTintHex`.
- Asset filenames (relative basename inside `assets/` when archived): `backgroundImageFilename`, `darkBackgroundImageFilename`, `landscapeBackgroundImageFilename`, `darkLandscapeBackgroundImageFilename`, `themeBadgeImageFilename`, `defaultCoverLightFilenames: [String]`, `defaultCoverDarkFilenames: [String]`.
- `forceDefaultCover: Bool` (default `false`).
- Default cover deterministic hash: **FNV-1a 64-bit** over `bookKey.utf8` (`offsetBasis = 14695981039346656037UL`, `prime = 1099511628211UL`, `index = (hash % pool.count).toInt()`). Dark mode prefers `defaultCoverDarkFilenames` → `defaultCoverLightFilenames`; light mode prefers light → dark.
- `backgroundBlur: Double` (default `0`, decode clamp `[0, 100]`), `backgroundOverlayOpacity: Double` (default `0.65`, `[0, 1]`), `cardCornerRadius: Double` (default `20`, `[0, 100]`), `cardOpacity: Double` (default `1.0`, `[0, 1]`), `glassTintOpacity: Double` (default `0.0`, `[0, 1]`), `canvasGlowIntensity: Double` (default `0.0`, `[0, 1]`).
- Enums:
  - `glassStyle`: `clear | regular | frosted | solid` (default `clear`)
  - `titleFontStyle`: `systemModern | bookSerif | rounded` (default `systemModern`)
  - `listDensity`: `compact` (row padding 9pt) | `standard` (13pt) | `airy` (16pt) (default `standard`)
- `tabWallpaperOverrides: Map<String, TabWallpaperOverride>`: `{ lightImageFilename?, darkImageFilename?, blur? [0..100], overlayOpacity? [0..1] }`.
- `settingsCard: SettingsCardThemeConfig`:
  - `iconBadgeStyle`: `tintedRounded | glassCircle | outline | plain` (default `tintedRounded`)
  - `titleColorHex?`, `subtitleColorHex?`, `cardTintHex?`, `borderColorHex?`
  - `cardOpacity: Double` (default `1.0`, `[0.15, 1.0]`), `borderWidth: Double` (default `0.8`, `[0.0, 3.0]`)
  - `backgroundImageFilename?`, `backgroundImageOpacity: Double` (default `0.24`, `[0.05, 0.75]`)
  - `nineSlice?: CardNineSliceConfig`: `{ isEnabled (false), lightImageFilename?, darkImageFilename?, mode ("nineSlice"|"stretch"|"cover"), sliceInsets: { top/left/bottom/right: Double default 16 [0..512] }, opacity (0.85, [0.05..1.0]) }`
  - `decorationSVG?`, `decorationPosition`: `topTrailing | bottomTrailing | topLeading | headerStrip` (default `topTrailing`), `ornamentDisplayMode`: `cornerPerch | subtleWatermark | largeCardsOnly` (default `cornerPerch`), `ornamentCSS?`, `iconBadgeCSS?`, `customCSS?`.

### 3.3 `ReaderPaperThemeConfig`
- `backgroundImageFilename?`, `darkBackgroundImageFilename?`
- `backgroundBlur` (`0`, `[0..100]`), `backgroundTileMode` (`false`), `backgroundOverlayOpacity` (`0.65`, `[0..1]`)
- `texture`: `none | xuanPaper | kraft | parchment | gridJournal` (default `none`; deterministic seeds: `1`, `0xA11CE501`, `0xB00C2A47`, `0xC4A917E3`, `0xD77F0091`), `textureIntensity` (`0.45`, `[0..1]`)
- `linkPaperColors` (`false`), `lightBackgroundHex?`, `lightTextHex?`, `darkBackgroundHex?`, `darkTextHex?`
- `dialogueColorHex?`, `dialogueHighlightStyle`: `textColor | liquidGlassBubbles | bookQuoteBar | highlighterBand | lightNovelBox | stageScript | magazineInterview | cinemaSubtitle | xuanPaperSeal | mangaWireframe | speakerColorRail` (default `textColor`), `dialogueBubbleStripQuotes` (`true`)
- `immersiveEffects: ImmersiveReadingEffectsConfig`: 6 booleans (all default `false`): `thoughtBubblesEnabled`, `systemAndLetterCardsEnabled`, `poetryCardsEnabled`, `sceneTransitionDividersEnabled`, `hotParagraphGlowBarEnabled`, `emotionVolumeEnabled`.
- `ttsHighlightStyle`: `tintPill | underline | leftBar` (default `tintPill`), `ttsHighlightHex?`.

### 3.4 `ChapterTitleThemeConfig`
- `alignment`: `left | center` (default `left`)
- `sizeDelta`: `4` (`[-20..40]`), `colorHex?`
- `decoration`: `none | thinLine | doubleBookLine | cinnabarStamp | bannerTint | diamondOrnament` (default `none`)
- `topSpacing`: `4` (`[0..120]`), `bottomSpacing`: `18` (`[0..100]`)
- `splitChapterNumber`: `false`, `fontFamily?: ReaderFontFamily` (`system | songti | kaiti | pingfang`), `isBold`: `true`, `dropCapEnabled`: `false`.

### 3.5 `CommentStyleThemeConfig`
- `bubbleStyle`: `brackets | capsule | stamp | minimal` (default `brackets`)
- `bubbleFillHex?`, `bubbleTextHex?`, `bubbleBorderHex?`
- `bubbleCornerRadius` (`7`, `[0..100]`), `bubbleFontScale` (`0.72`, `[0.2..3]`), `bubbleOpacity` (`1.0`, `[0..1]`), `bubbleShowIcon` (`false`), `minHotCommentCount` (`1`)
- `godCommentStyle`: `accentBar | tintedCard | classicBox` (default `accentBar`), `godCommentMaxLines` (`0`, `[0..6]`), `godCommentMaxCount` (`1`, `[1..5]`)
- `bubbleScale` (`1.0`, `[0.5..2.5]`), `bubbleWidth` (`0`, `[0..120]`), `bubbleHeight` (`0`, `[0..96]`), `bubbleTextSize` (`0`, `[0..36]`), `bubbleTextOffsetX` (`0`, `[-36..36]`), `bubbleTextOffsetY` (`0`, `[-36..36]`), `bubbleBaselineOffset` (`0`, `[-16..16]`)
- `chapterBar: ChapterCommentBarThemeConfig`: `isEnabled` (`true`), `style` (`liquidGlass | frostedCard | paperCard | minimalBanner`), `previewCount` (`3`, `[0..5]`), `cornerRadius` (`18`, `[6..28]`), `fillOpacity` (`0.62`, `[0.08..1.0]`), `fillColorHex?`, `borderColorHex?`, `borderWidth` (`0.8`, `[0..2.5]`), `accentColorHex?`, `textColorHex?`, `showAuthorAndLikes` (`true`), `headerTitle?` (max 16 chars, fallback `"本章说"`), `decorationSVG?`, `customCSS?`.

### 3.6 `ReaderHeaderFooterConfig`
- 6 classic slots (`none | bookTitle | chapterTitle | progressPercent | pageNumber | time | battery | timeAndBattery`):
  `headerLeft` (`chapterTitle`), `headerCenter` (`none`), `headerRight` (`none`), `footerLeft` (`progressPercent`), `footerCenter` (`timeAndBattery`), `footerRight` (`pageNumber`).
- `fontSize` (`11.5`, `[6..24]`), `opacity` (`0.55`, `[0..1]`), `showHeaderDivider` (`false`), `chromeStyle` (`minimal | glassCapsule`), `progressBarStyle` (`hairline | chapterTicks | glowCapsule | hidden`), `layoutMode` (`classicGrid | freeCanvas`).
- `freeWidgets: [ReaderFreeMarginWidget]`, `firstPageWidgets: [ReaderFreeMarginWidget]`, `useSeparateFirstPageLayout` (`false`).
  - `ReaderFreeMarginWidget`: `id: UUID`, `kind` (`bookTitle`, `chapterTitle`, `chapterTitleShort`, `pageNumber`, `chapterPageText`, `progressPercent`, `progressBar`, `chapterCount`, `chapterCountShort`, `time`, `timeWithSeconds`, `currentDate`, `customDateFormat`, `weekday`, `batteryPercent`, `battery`, `batteryIconWithNumber`, `batteryBar`, `timeAndBattery`, `readingDuration`, `remainingTime`, `customText`), `xRatio` (`[0..1]`), `yRatio` (`[0..1]`), `anchor` (`leading | center | trailing`), `fontSize?` (`[8..22]`), `opacity?` (`[0.15..1.0]`), `rotationDegrees` (`0`, `[-180..180]`), `widthRatio?` (`[0.15..1.0]`), `customText?`, `customDateFormat?`.
- `headerHeight` (`28`, `[14..72]`), `footerHeight` (`26`, `[14..72]`), `progressBarHeight` (`2.0`, `[1.0..8.0]`), `progressBarCornerRadius` (`1.0`, `[0.0..4.0]`), `progressBarWidthRatio` (`1.0`, `[0.2..1.0]`), `progressBarFillColorHex?`, `progressBarTrackColorHex?`.

### 3.7 `ThemeTypographyPreset`
- `fontFamily` (`system | songti | kaiti | pingfang`, default `songti`), `customFontPostScriptName?`, `fontSize` (`19`, `[12..40]`), `lineSpacing` (`10`, `[0..40]`), `paragraphSpacing` (`14`, `[0..60]`), `horizontalMargin` (`22`, `[8..100]`), `leftMargin?` (`[8..100]`), `rightMargin?` (`[8..100]`), `firstLineIndentEnabled` (`true`), `letterSpacing` (`0.4`, `[-1..8]`), `verticalMarginTop` (`14`, `[0..64]`), `verticalMarginBottom` (`14`, `[0..64]`), `textAlignment` (`justified | leading`, default `justified`).

### 3.8 `ThemeIconOverride` & 4-State Fallback
Fields: `symbolName?`, `imageFilename?`, `selectedImageFilename?`, `darkImageFilename?`, `darkSelectedImageFilename?`, `useOriginalColors: Bool` (default `false`).
Resolution order:
- Dark + Selected: `darkSelectedImageFilename -> darkImageFilename -> selectedImageFilename -> imageFilename`
- Dark + Normal: `darkImageFilename -> imageFilename`
- Light + Selected: `selectedImageFilename -> imageFilename`
- Light + Normal: `imageFilename`

### 3.9 `ThemeSurfaceTokens` (Schema v5)
```json
{
  "canvasTint": { "light": "#F5F9FA", "dark": "#0E181E" },
  "glassTint": { "light": "#247F96", "dark": "#7AD0E4" },
  "cardSurface": { "light": "#FFFFFF", "dark": "#16262F" },
  "cardBorder": { "light": "#C8E3EC", "dark": "#284452" },
  "specularHighlightEnabled": true,
  "specularRimIntensity": 0.28
}
```
When omitted (v4 pack), `resolvedSurfaceTokens` synthesizes pairs from `pack.chrome.*Hex` and defaults `specularHighlightEnabled = true`, `specularRimIntensity = 0.28`.

### 3.10 `BookDetailThemeConfig`
- `layoutStyle`: `bento | centered` (default `bento`)
- Booleans (all default `true`): `autoPreloadTOC`, `enableAICharacters`, `showWordCount`, `showChapterCount`, `showSourceCount`, `showStatus`, `showTags`, `showTOC`, `showComments`, `showIntro`, `showSources`
- `introLineLimit` (`4`, `[2..12]`), `tocPreviewCount` (`3`, `[0..8]`), `customCSS?`, `htmlTemplate?`, `htmlHeight` (`220`, `[96..520]`).

---

## 4. Archive & Companion Package Formats

### 4.1 `.qtheme` (Unified Theme ZIP Archive)
Magic detection: first 2 bytes `0x50 0x4B` (`PK`) → ZIP archive; otherwise plain UTF-8 `ThemePack` JSON (max 16 MB).

ZIP layout (either at archive root or nested one folder deep):
```text
theme.json                 # Required: ThemePack JSON (v4 or v5)
assets/<filename>          # Wallpapers, covers, badges, nine-slice, icons (referenced by basename)
bundle.json                # Optional: { formatVersion: 2, builtInSplashID?, builtInLoaderID?, builtInAmbientID? }
splash/splash.guanyesplash # Optional: LaunchAnimationPackage JSON (or raw mp4/mov/m4v/gif/webp/apng/png/html/htm/svg)
loader/loader.guanyeloader # Optional: LoadingAnimationPackage JSON (or raw gif/webp/apng/png/jpg/jpeg/html/htm/svg)
ambient/<name>.<ext>       # Optional: ambient audio clip
fonts/<name>.ttf|otf|ttc   # Optional: up to 8 fonts, max 25 MB each
widgets/                   # LEGACY — MUST BE IGNORED on import (never auto-add journal widgets)
```

Security limits (`ThemeArchiveService.safelyExtractArchive`):
- Max entries: `128`
- Max total uncompressed bytes: `80 MiB` (`83,886,080` bytes)
- Zip-bomb ratio guard: reject if `uncompressedSize > 256 KiB` AND `uncompressedSize / compressedSize > 120`
- Reject leading `/`, `..`, `\`, symlinks, and canonical paths escaping destination root.

### 4.2 `.qthemeset` (Multi-Theme Collection ZIP Archive)
```text
themes.json                # { formatVersion: 1, exportedAt: ISO8601, packs: [ThemePack] }
assets/<filename>          # Deduplicated assets shared across packs
```
Filename convention: `GuanyeThemes_<count>套_<yyyyMMdd>.qthemeset`.

### 4.3 `.guanyesplash` (Single-File JSON Launch Animation Package)
Max file size: `32 MiB` (decoded video max `25 MiB`, animated image max `12 MiB`, HTML max `256 KiB`).
```json
{
  "schemaVersion": 1,
  "name": "Ink Opening",
  "author": "Creator",
  "tagline": "Optional description",
  "kind": "htmlBundle",
  "suggestedDuration": 2.1,
  "htmlContent": "<html>...</html>",
  "mediaBase64": null,
  "mediaExtension": null
}
```
`kind`: `builtInPageTurn | builtInLiquidRipple | builtInInkWash | video | animatedImage | htmlBundle`.
Built-in IDs: `builtin.pageTurn`, `builtin.liquidRipple`, `builtin.inkWash`.

### 4.4 `.guanyeloader` (Single-File JSON Loading Animation Package)
Max file size: `12 MiB` (decoded media max `8 MiB`, HTML max `128 KiB`).
```json
{
  "schemaVersion": 1,
  "name": "Flipping Ink",
  "author": "Creator",
  "kind": "customSticker",
  "stickerMotion": "bounce",
  "htmlContent": null,
  "mediaBase64": "<base64>",
  "mediaExtension": "png"
}
```
`kind`: `systemSpinner | builtInFlipBook | builtInInkDots | builtInOrbitRing | animatedImage | customSticker | htmlBundle`.
`stickerMotion`: `bounce | pulse | spin`.
Built-in IDs: `builtin.loader.system`, `builtin.loader.flipBook`, `builtin.loader.inkDots`, `builtin.loader.orbitRing`.

### 4.5 `.guanyewidget` / `.guanyewidget.json` (Reading Journal Widget Package)
Max template characters: `262,144` (256K chars).
```json
{
  "schemaVersion": 1,
  "id": "widget.sample",
  "name": "今日打卡",
  "author": "观页",
  "version": "1.0",
  "summary": "展示今日阅读时长与连续天数",
  "engine": "declarative",
  "supportedSizes": ["small", "medium", "large"],
  "defaultSize": "medium",
  "accentHex": "#0D9488",
  "backgroundHex": null,
  "useLiquidGlass": true,
  "blocks": [
    { "id": "b1", "kind": "metric", "field": "todayMinutes", "title": "今日阅读" },
    { "id": "b2", "kind": "progressRing", "field": "goalProgress" }
  ],
  "htmlTemplate": null,
  "cssTemplate": null,
  "isBuiltInTemplate": false
}
```
- `engine`: `declarative | html`
- `supportedSizes` / `defaultSize`: `small` (1×1, 168dp), `medium` (2×1, 164dp), `large` (2×2, 316dp)
- `blocks[].kind`: `metric | progressRing | progressBar | sparkline | miniHeatmap | bookCovers | quote | text`
- `blocks[].field` (and `{{field}}` placeholders for HTML engine): `todayMinutes`, `goalMinutes`, `goalProgress`, `streakDays`, `longestStreakDays`, `totalMinutes`, `totalHours`, `weekTotalMinutes`, `booksCount`, `notesCount`, `recentBookTitle`, `latestQuote`, `topMediaLabel`, `topMediaPercent`.

### 4.6 `.qipreset` (Leaflow-Compatible Typography + Paper ZIP)
Contains `manifest.json` (`{ formatVersion: 1, preset: { name, isDark, fontSize, lineSpacing, paragraphSpacing, leftPageMargin, rightPageMargin, textIndent (2|0), letterSpacing, topInsetExtra, bottomInsetExtra, textAlignmentRaw ("left"|"justified"), backgroundColorHex?, textColorHex? }, backgroundAssetFileName? }`) + optional `assets/<file>`.

---

## 5. `ThemeLiveBridgeServer` LAN HTTP Protocol

Compatible with `guanye-theme-mcp` live authoring tools.
- **Bind**: opt-in only, preferred TCP port `8765` (fallback ephemeral port `0`).
- **Authentication**: 6-digit random numeric pairing token (`100000...999999`), verified in **constant time** via `Authorization: Bearer <token>` OR query param `?token=<token>` / `?t=<token>`. Failure → `401 Unauthorized`.
- **Host allowlist** (anti-DNS-rebinding): `Host` header hostname MUST match `{advertisedLANIP, "127.0.0.1", "localhost"}` (case-insensitive, port stripped). Failure → `403 Forbidden`.
- **Limits**: max header `16 KiB` (`431`), max body `16 MiB` (`413`), max single uploaded image `12 MiB` (`413`), max concurrent connections `8`, idle timeout `25s`, response headers always include `Cache-Control: no-store` and `Connection: close`.
- **Error JSON**: `{ "ok": false, "error": "<message>" }`.

| Method & Path | Request | Response (`200 OK`) |
| :--- | :--- | :--- |
| `GET /api/ping` | — | `{ ok: true, app: "观页", version, appearanceMode, activePackID, activePackName }` |
| `GET /api/theme/current` | — | `{ ok: true, appearanceMode, pack: <ThemePack>, customPackIDs: [String] }` |
| `GET /api/theme/asset?name=<file>` | Query `name` (basename sanitized) | Raw image bytes (`image/png`, `image/webp`, or `image/jpeg`), or `404` |
| `POST /api/theme/apply` | `{ pack?: <ThemePack>, patch?: <Object>, name?: String, activate?: Bool (default true) }` | `{ ok: true, packID, packName, appearanceMode }`. If active pack is built-in, auto-duplicates to `"<active.name> · AI 联调"` first. `patch` uses recursive `deepMerge` where JSON `null` **removes** the key. |
| `POST /api/theme/asset` | `{ slot: String, dataBase64: String, filename?: String }` | `{ ok: true, slot, filename, packID }`. Supported slots: `chrome_bg`/`global_light`, `chrome_dark_bg`/`global_dark`, `reader_bg`/`reader_light`, `reader_dark_bg`/`reader_dark`, `settings_card_bg`/`theme_tile_cover`, `icon:<ThemeIconSlot.rawValue>`. |
| `POST /api/theme/appearance` | `{ mode: "light" \| "dark" \| "system" }` | `{ ok: true, appearanceMode }` |
| `POST /api/theme/save` | `{ name?: String, tagline?: String, author?: String }` | `{ ok: true, packID, packName }`. Persists & prunes orphan assets. |
