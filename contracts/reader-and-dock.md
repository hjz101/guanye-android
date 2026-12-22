# Reader Engine, Floating 4+1 Dock, Liquid Glass & TXT Scanning Contract

Authoritative iOS sources:
- `NovelReader/App/MainTabView.swift`
- `NovelReader/App/AdaptiveLayoutMetrics.swift`
- `NovelReader/Theme/LiquidGlassSurface.swift`
- `NovelReader/ReaderEngine/InkSpreadTransitionView.swift`
- `NovelReader/ReaderEngine/ReaderTypographyConfig.swift`
- `NovelReader/ReaderEngine/TextPaginator.swift`
- `NovelReader/ReaderEngine/ReaderTheme.swift`
- `NovelReader/Providers/TXTChapterScanner.swift`
- `NovelReader/Providers/LocalTXTProvider.swift`

Golden fixtures:
- [fixtures/txt-chapters-sample.txt](fixtures/txt-chapters-sample.txt)
- [fixtures/txt-chapters-expected.json](fixtures/txt-chapters-expected.json)

---

## 1. Fixed `4+1` Floating Liquid Glass Dock (`MainTabView.swift`)

### 1.1 Fixed Tab Structure (No `3+1` Toggle on Android)
Android implements ONLY the `4+1` layout:
- **Primary capsule (4 tabs)**: `bookshelf` (`"书架"` / `.tabBookshelf`), `discover` (`"发现"` / `.tabDiscover`), `journal` (`"手账"` / `.tabJournal`), `settings` (`"设置"` / `.tabSettings`).
- **Detached circular search orb (+1)**: `search` (`"搜索"` / `.tabSearch`).
- **Wide-screen breakpoint**: when window width `>= 820dp` (`AdaptiveLayoutMetrics.wideSplitThreshold`), switch to the left vertical Liquid Glass navigation sidebar (`IPadLeftNavigationSidebar` equivalent).

### 1.2 Exact Dimensions & Visual Geometry (pt → dp 1:1)
- Spacing between primary capsule and search orb: `10dp` (`GlassEffectContainer(spacing: 10)`).
- Primary capsule inner padding: `horizontal = 4dp`, `vertical = 4dp`, shape = `Capsule` (`CircleShape` / pill).
- **Expanded tab item (4-tab mode)**:
  - Cell size: `width = 60dp`, `height = 50dp` (total capsule height = `58dp`, ≥ 44×44dp hit target guaranteed).
  - Icon size: `20dp` (custom theme image: `27dp`), wrapped in `height = 26dp` container, `2dp` vertical gap to label.
  - Label font: `10sp`, weight `SemiBold` when selected / `Medium` when unselected, `maxLines = 1`.
  - Active selection pill (`dock-active-pill`, shared-element / matched-geometry sliding capsule): `palette.inkPrimary.copy(alpha = if (isDark) 0.14f else 0.08f)`.
  - Foreground tint: selected → `palette.accent`, unselected → `palette.inkPrimary`.
- **Collapsed pill (single active tab)**:
  - Displays ONLY `[activeDockTab]` in horizontal layout (`spacing = 7dp`, icon `20dp` / custom `26dp`, caption SemiBold title, `horizontalPadding = 16dp`, `height = 50dp`).
  - Inserts flexible `Spacer` between collapsed pill (pinned leading) and search orb (pinned trailing).
- **Detached Search Orb**:
  - Size: `56dp × 56dp` circle, icon `22dp` (custom image `30dp`), SemiBold.
  - When `selectedTab == search`: inner circle fill `palette.accent.copy(alpha = 0.14f)`, icon `palette.accent`; otherwise `palette.inkPrimary`.

### 1.3 `DockVisibilityStore` Scroll-Collapse State Machine & Spring Physics
- **Secondary-page token hiding**: `hiddenTokens: Map<RootTab, Set<UUID>>`. Dock is hidden whenever ANY tab holds ≥ 1 token (`!hiddenTokens.values.all { it.isEmpty() }`). Always release token on `DisposableEffect` / `onDisappear`.
- **Scroll offset quantization**: quantize `(scrollOffsetY)` to `8dp` buckets (`round(offsetY / 8f) * 8f`) before calling `handleScrollOffset`.
- **Exact collapse/expand thresholds**:
  1. If `isHidden`: ignore scroll updates.
  2. If `offsetY <= 12dp`: set `lastScrollOffsetY = offsetY`; expand (`isDockCollapsed = false`).
  3. Let `delta = offsetY - lastScrollOffsetY`:
     - If `delta > 24dp && offsetY > 36dp`: set `lastScrollOffsetY = offsetY`; collapse (`isDockCollapsed = true`).
     - Else if `delta < -18dp`: set `lastScrollOffsetY = offsetY`; expand (`isDockCollapsed = false`).
- **Direct swipe gesture on Dock**: vertical drag with `minimumDistance = 12dp` and `|dy| > |dx|`:
  - `dy < -14dp` (swipe up) → collapse (`true`).
  - `dy > 14dp` (swipe down) → expand (`false`).
- **Tapping collapsed pill or search orb**: expands Dock (`setCollapsed(false)`) and switches/activates target tab.
- **Spring animation parameters** (map SwiftUI `spring(response, dampingFraction)` to Compose `spring(dampingRatio, stiffness)` where `stiffness = (2π / response)²`):
  - Collapse / expand morph: `response = 0.34`, `dampingFraction = 0.84` (`stiffness ≈ 341.5f`, `dampingRatio = 0.84f`).
  - Tab selection indicator: `response = 0.26`, `dampingFraction = 0.86` (`stiffness ≈ 584.0f`, `dampingRatio = 0.86f`).
  - Layout count change: `response = 0.30`, `dampingFraction = 0.85` (`stiffness ≈ 438.6f`, `dampingRatio = 0.85f`).

---

## 2. `LiquidGlassSurface` 4 Material Modes (`LiquidGlassSurface.swift`)

Tint resolution:
```kotlin
val resolvedTint: Color? = tintOverride ?: run {
    if (palette.glassTintOpacity > 0.01) {
        (palette.glassTintColor ?: palette.accent).copy(alpha = palette.glassTintOpacity.toFloat())
    } else null
}
```

| Mode | Condition | Rendering Contract |
| :--- | :--- | :--- |
| **`solid`** (also forced when system Reduce Transparency / battery-saver fallback is active) | `reduceTransparency \|\| style == solid` | Fill `palette.cardSurface`, drop shadow `palette.shelfShadow @ 0.45` (`radius = 10dp`, `offsetY = 4dp`), stroke `palette.cardBorder` (`width = max(0.5dp, palette.cardBorderWidth)`). |
| **`frosted`** | `style == frosted` | Ultra-thin backdrop blur + fill `resolvedTint ?: palette.cardSurface @ 0.42`, drop shadow `palette.shelfShadow @ 0.55` (`radius = 12dp`, `offsetY = 5dp`), inner stroke `white @ (isDark ? 0.18 : 0.75)` (`width = 0.75dp`). |
| **`clear`** | `style == clear` | Real-time API 33+ AGSL Liquid Glass (`RenderEffect` blur + subtle lens refraction + Fresnel specular rim honoring `specularHighlightEnabled` & `specularRimIntensity`), low-opacity clear base + optional `resolvedTint`, press spring feedback when `interactive == true`. |
| **`regular`** | `style == regular` | Real-time API 33+ AGSL Liquid Glass with fuller optical blur + lens refraction + Fresnel specular rim + optional `resolvedTint`, press feedback when `interactive == true`. |

**Android Performance Guardrail**:
- Real-time AGSL glass is used ONLY on floating chrome (Dock, top orbs, reader HUD, floating capsules), NEVER on scrolling list items (`cardSurface` only).
- During fast fling on lower-end GPUs, background sampling may throttle (e.g. 30Hz) while foreground UI stays 60/120Hz; on sustained frame drops or power-save / reduce-transparency mode, degrade smoothly to `frosted` → `solid`.
- `LiquidGlassIconOrb`: default `size = 44dp` (minimum `44×44dp` touch target), circular shape, `interactive = true`.
- Prominent / Capsule buttons: `minHeight = 44dp`, press scale `0.97` (`140ms` ease-out; prominent button also dims opacity to `0.88`).

---

## 3. `InkSpreadTransitionView` Geometry & Shader Equations (Metal → AGSL)

### 3.1 Pure Geometry Functions (`InkSpreadGeometry`)
1. **`normalizedOrigin(point, size, isForward)`**:
   - If `point == null` or `size.width <= 1` or `size.height <= 1`: return `(0.82, 0.62)` if `isForward` else `(0.18, 0.62)`.
   - Otherwise clamp `u = clamp(point.x / size.width, 0.04, 0.96)`, `v = clamp(point.y / size.height, 0.04, 0.96)`.
2. **`maxCornerDistance(origin, aspect)`** (`aspect = max(0.1, width / max(1, height))`):
   - Maximum of `hypot((cx - origin.x) * aspect, cy - origin.y)` over `(cx, cy) ∈ {(0,0), (1,0), (0,1), (1,1)}`.
3. **`spreadProgress(rawProgress)`**:
   - `p = clamp(rawProgress, 0, 1)`
   - `spreadT = p * 0.62 + sqrt(p) * 0.38` (equivalent to `mix(p, sqrt(p), 0.38)`).
4. **`effectiveRadius(rawProgress, maxR, feather, noiseAmp)`**:
   - `endPad = feather + noiseAmp * 0.65 + 0.04`
   - `radius = (maxR + endPad) * spreadProgress(rawProgress)`
5. **`resolvedInkTint(paperColor / isDark, accentHex)`**:
   - `isDark = (0.299*r + 0.587*g + 0.114*b) < 0.45`
   - Base tint: dark → `rgb(0.56, 0.68, 0.82)`, light → `rgb(0.11, 0.14, 0.18)`.
   - If `accentHex` parses: linear RGB mix with ratio `0.34` (dark) or `0.24` (light).

### 3.2 Uniform Parameters (`intensity` clamped `[0.3, 1.6]`, default `1.0`)
- `seed`: random float in `[0.0, 40.0]` per turn.
- `feather = 0.068 * (0.65 + 0.35 * amp)`
- `noiseAmp = 0.135 * (0.55 + 0.45 * amp)`
- `rimStrength = min(1.0, 0.62 * amp)`
- Snapshot capture scale cap: `min(displayScale, 2.0)` to cut Frame-1 render cost on 3× displays.

### 3.3 Exact Fragment Shader Equations (1:1 AGSL Port)
```glsl
// Hash & 4-octave FBM
float inkHash21(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}
float inkValueNoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(inkHash21(i), inkHash21(i + float2(1.0, 0.0)), f.x),
        mix(inkHash21(i + float2(0.0, 1.0)), inkHash21(i + float2(1.0, 1.0)), f.x),
        f.y
    );
}
float inkFbm(float2 p) {
    float v = 0.0; float amp = 0.55;
    float2 shift = float2(19.7, 37.3);
    for (int i = 0; i < 4; ++i) {
        v += amp * inkValueNoise(p);
        p = p * 2.07 + shift;
        amp *= 0.5;
    }
    return v - 0.5;
}
```
Main fragment body for normalized `uv ∈ [0,1]²`:
- `scale = float2(aspect, 1.0)`, `delta = (uv - origin) * scale`, `d = length(delta)`, `radialDir = (d > 0.0001) ? delta / d : float2(1.0, 0.0)`.
- Gates: `spreadT = mix(p, sqrt(p), 0.38)`, `startGate = smoothstep(0.0, 0.018, p)`, `endGate = smoothstep(0.0, 0.12, 1.0 - p)`, `noiseEnvelope = smoothstep(0.0, 0.12, p) * smoothstep(0.0, 0.10, 1.0 - p)`, `rimEnvelope = smoothstep(0.0, 0.025, p) * endGate`.
- Dual-layer domain-warped FBM:
  - `seedOffset = float2(seed, seed * 0.71)`
  - `coarse = inkFbm(uv * float2(aspect * 4.4, 4.4) + seedOffset)`
  - `fine = inkFbm(uv * float2(aspect * 10.5, 10.5) + float2(coarse * 1.45, -coarse * 1.15) + seedOffset * 1.3)`
  - `organic = coarse * 0.72 + fine * 0.36`
- Signed distance & mask:
  - `localFeather = feather * (0.45 + 0.55 * smoothstep(0.0, 0.12, p))`
  - `activeNoise = organic * noiseAmp * (0.22 + 0.78 * noiseEnvelope)`
  - `radius = (maxR + feather + noiseAmp * 0.65 + 0.04) * spreadT`
  - `signedDist = d + activeNoise - radius`
  - `mask = (1.0 - smoothstep(-localFeather, localFeather, signedDist)) * startGate`
- Wet-paper refraction:
  - `waveBand = exp(-pow(signedDist / max(localFeather * 1.15, 0.01), 2.0)) * rimEnvelope`
  - `uvOffset = (radialDir * (0.0075 * waveBand) + float2(fine, -coarse) * (0.0045 * waveBand)) / scale`
  - Sample `oldTex` at `clamp(uv + uvOffset * (1.0 - mask), 0, 1)` and `newTex` at `clamp(uv - uvOffset * mask, 0, 1)`, then `blended = mix(oldCol, newCol, mask)`.
- 3-layer wavefront & Porter-Duff Source-Over premultiplied composite:
  - `frontCore = exp(-pow((signedDist + localFeather * 0.12) / max(localFeather * 0.62, 0.01), 2.0))`
  - `outerHalo = exp(-pow((signedDist - localFeather * 0.95) / max(localFeather * 1.45, 0.01), 2.0))`
  - `innerWash = exp(-pow((signedDist + localFeather * 1.05) / max(localFeather * 1.35, 0.01), 2.0))`
  - `grain = clamp(0.68 + fine * 0.95 + coarse * 0.45, 0.30, 1.35)`
  - `inkAlpha = clamp((frontCore * 0.62 + outerHalo * 0.24 + innerWash * 0.20) * grain * rimStrength * rimEnvelope, 0.0, 0.68)`
  - `outRGB = inkColor.rgb * inkAlpha + blended.rgb * (1.0 - inkAlpha)`, `outA = inkAlpha + blended.a * (1.0 - inkAlpha)`.

---

## 4. `TextPaginator` & `ReaderTypographyConfig` Pagination Contract

### 4.1 Geometry & Dual-Column Rules
- **Minimum valid bounds**: `pageSize.width > 40`, `pageSize.height > 80`, `usableWidth >= 40`, `usableHeight >= 60`, `fontSize > 0`, `fontSize + chapterTitle.sizeDelta > 0`, all numeric typography values finite and `>= 0`.
- **Single-column max measure (`ReaderSingleColumnWidthMode`)**:
  - `comfortable` → `680dp`, `wide` → `820dp`, `full` → unbounded (`null`).
  - When `!verticalWritingEnabled && !isDualColumnActive` and `naturalUsable > maxMeasure`: add `floor((naturalUsable - maxMeasure) * 0.5)` equally to both left and right padding.
- **Dual-column activation (`isDualColumnActive`)**:
  - Active iff `dualColumnInLandscape == true && !verticalWritingEnabled && width >= 600 && width > height && (width - leftMargin - rightMargin) >= 440`.
  - Center gutter: `clamp(floor(width * 0.055), 36, 56)`.
  - Column width: `floor((singleRect.width - gutter) * 0.5)`; abort back to single column if `colWidth < 180`.
- **Chapter title top lead-in (`chapterTitleTopOffset`)**:
  - When column starts on a chapter kicker or title line: `offset = clamp(28 + cssTopMargin + cssTopPadding, 0, availableHeight * 0.35)` (applied only if `offset > 0.5 && rect.height - offset >= 60`).
- **Atomic keep-together boundaries**:
  - Never split the chapter-end comment glass bar (`novelCommentBubbleKind == "chapter"`) across columns/pages unless it starts at `startOffset`.
  - Never leave a scene transition divider (`novelImmersiveBlockKind == "transition"`) orphaned at the bottom of a page; push it to the top of the next column/page.

### 4.2 Duplicate Leading Title Stripping (`stripDuplicateLeadingTitle`)
1. Normalize heading via `ChapterTitleThemeConfig.splitHeading(raw)` regex:
   `^(第\s*[0-9一二三四五六七八九十百千万零两〇]+\s*[章节回卷集部话篇]|Chapter\s*\d+|卷[0-9一二三四五六七八九十]+)\s*[:：\-—·\s]+\s*(.+)$` (case-insensitive).
2. Concatenate `(kicker ?? "") + mainTitle`, strip all whitespace/newlines, lowercase.
3. Require `normalizedTitle.length >= 2`.
4. Split content by `\n` (after normalizing `\r\n` → `\n`), find first non-whitespace line.
5. If `normalizeHeadingForMatch(firstLine) == normalizedTitle`, remove that line and shift every comment anchor with `paragraphIndex > 0` down by `1`.

### 4.3 `PageSlice` & UTF-16 `charOffset` Recovery
- `PageSlice`: `{ pageIndex: Int, startOffset: Int, length: Int, plainTextPreview: String }` where offsets are **UTF-16 code units** (matching both `NSString` on iOS and Kotlin/JVM `String.length`!).
- `plainTextPreview`: up to 60 UTF-16 units aligned to composed character boundaries, newlines replaced with `" "`, trimmed.
- Continuation-paragraph rule (`pageAttributedSubstring`): if `slice.startOffset > 0` and `text[startOffset - 1]` is neither `\n` (`0x0A`) nor `\r` (`0x0D`), zero out `firstLineHeadIndent` (or set to `headIndent` for dialogue/immersive blocks) and `paragraphSpacingBefore = 0` on the slice's first paragraph.
- **O(log N) binary search (`pageIndex(forCharOffset: offset, in: slices)`)**:
  - Empty slices → `0`.
  - `clamped = max(0, offset)`.
  - Find slice where `slice.start <= clamped < slice.end`.
  - If `< slices.first().start` → `slices.first().pageIndex`; if `>= slices.last().end` → `slices.last().pageIndex`.
- Dialogue highlight regex: `[“「『][^”」』\n]+[”」』]`.

---

## 5. `TXTChapterScanner` Encoding & Chapter-Splitting Contract

### 5.1 Encoding Detection Priority (`LocalTXTProvider.decodeText`)
1. Empty bytes → `""`.
2. BOM checks:
   - `EF BB BF` → UTF-8 (strip 3-byte BOM)
   - `FF FE` → UTF-16LE (strip 2-byte BOM)
   - `FE FF` → UTF-16BE (strip 2-byte BOM)
3. Strict UTF-8 (reject malformed byte sequences).
4. GB18030 vs Big5 disambiguation (prefer statistical/language detector; fallback strict GB18030 → Big5).
5. Fallback UTF-16 → ISO-8859-1 (Latin-1).
6. Normalize line endings: `\r\n` → `\n`, then `\r` → `\n`, and persist normalized UTF-8 file. All `ChapterMeta.byteOffset` / `byteLength` values are **exact byte offsets into the normalized UTF-8 file**.

### 5.2 Safety Limits & Rules (`TXTChapterScanner`)
- `maximumChapters = 10_000` (if exceeded, reject with `tooManyChapters(totalMatched)` instead of OOM).
- Default scan timeout: `10s`, custom regex max length `512` UTF-16 units, single line only (no newlines).
- Custom / non-automatic rule candidate line cap: `line.utf16.count <= 1024`; automatic rule candidate line cap: `lineBytes <= 240` UTF-8 bytes and trimmed `title.length <= 60` chars.
- Trimming set for automatic headings: standard whitespace + `\u00A0`, `\u200B`, `\u200C`, `\u200D`, `\uFEFF`.

### 5.3 Prose-Line Rejection (`isLikelyProseSentence`)
Reject a candidate line if ANY of:
1. Starts with opening quote: `“`, `「`, `『`, `"`, `‘`.
2. Ends with sentence punctuation or bare colon: `。`, `，`, `；`, `：`, `:`.
3. Contains `，` AND (`。` OR `；`).

### 5.4 Tiered Automatic Detection (`scanAutomatic`, `fallbackChunkBytes = 24_000`)
All regexes run case-insensitively on the trimmed line:
- **Tier 1 (`defaultHeadingPattern`)**: standard Chinese/English chapter/volume/frontmatter headings (with optional `正文卷`/`VIP卷` prefix, decorative symbols, brackets, `第X章/回/节/卷/部/篇/集/话`, `序/前言/楔子/引子/尾声/终章/大结局/后记/完本感言/番外`, `Chapter/Part/Volume/Book/Section N`, `Prologue/Epilogue`).
  - `chapterLevelIndicatorRegex` counts real chapter-level hits (`第...章/回/节/话/集` or `Chapter ...`) separately from volume/frontmatter headers.
- **Tier 2 (`compactChineseHeadingPattern`)**: `^[\t \u3000]*[【〔\[（(]?第[\t \u3000]*[零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟萬廿卅0-9０-９]{1,9}[\t \u3000]*[章回节话集][^\n]{1,32}$` (candidate `title.length <= 36`, collected only while `tier1ChapterCount < 2`).
- **Tier 3 (`numericHeadingPattern`)**: numeric/Chinese-numeral list headings (`001 初遇`, `1、启程`, `（一）开端`, `title.length <= 40`, collected while `tier1ChapterCount < 2 && tier2.size < 2`).

Post-scan cleanup & selection:
1. **Repeated boilerplate label stripping**: if any generic label in `{"序","序言","序章","前言","楔子","引子","后记","完本感言"}` appears `>= 3` times in Tier 1, remove all occurrences of that label.
2. **Empty-body pasted TOC block stripping (`stripEmptyTOCBlocks`)**: if `candidates.size >= 4`, any run of `>= 3` consecutive candidates with only whitespace/newlines between `lineEndByteOffset` and the next candidate's `byteOffset` is dropped (keeping the first heading that actually has body text).
3. **Tier selection**:
   - If `tier1ChapterCount >= 2` → use cleaned Tier 1.
   - Else if cleaned Tier 2 has `>= 2` entries → merge cleaned Tier 1 + Tier 2 by `byteOffset` (deduped) and re-run `stripEmptyTOCBlocks`.
   - Else if cleaned Tier 3 has `>= 3` entries AND `cleanedTier3.size > cleanedTier1.size` AND median body size `>= 120` UTF-8 bytes → merge cleaned Tier 1 + Tier 3 and re-run `stripEmptyTOCBlocks`.
   - Else → cleaned Tier 1.
4. **Fallback chunking**: if empty, split into `24_000`-byte chunks walking back to the nearest `\n` (or UTF-8 scalar boundary if no newline). Single chunk title = `"正文"`; multiple chunks = `"第 1 节"`, `"第 2 节"`, ...
5. **Materialization**: if first heading `byteOffset > 0` and leading bytes contain non-whitespace, prepend `ChapterMeta(index = 0, title = "序言", byteOffset = 0, byteLength = first.byteOffset)`. Each chapter spans `[point.byteOffset, nextPoint.byteOffset)` (last chapter to `totalBytes`).
6. **Lazy body cleanup (`cleanChapterBody`)**: drop leading empty lines, drop first line if trimmed line equals trimmed `chapter.title`, trim each line, drop empty lines, join with `\n`.
