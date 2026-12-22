# Phase 4 AI Companion, Widgets, System Integration & Release Verification Contract

Authoritative iOS references:
- `SharedWidgetKit/ReadingWidgetShared.swift`
- `docs/FEATURE_COMPLETION_SPEC.md`
- `docs/RELIABILITY.md`
- `NovelReader/Providers/AIReadingCompanionService*.swift`
- `NovelReader/Providers/AppDiagnosticLog.swift`

---

## 1. iOS ↔ Android v1.0 Feature Parity Matrix

Cross-referenced against `docs/FEATURE_COMPLETION_SPEC.md` and `docs/RELIABILITY.md`:

| Domain | iOS Baseline (`NovelReader/`) | Android v1.0 Implementation (`android/`) | Contract / Parity Status |
| :--- | :--- | :--- | :--- |
| **Visual System & Liquid Glass** | `AppSkinPalette`, 3 primary skins (`pureGlass`, `mistCeladon`, `midnightPrism`), iOS 26 `.glassEffect` (4 material modes), dual-mode wallpapers | `:core:theme` (`AppSkinPalette`, `LocalAppSkinPalette`, 3 built-in packs) + `:core:ui-glass` (API 33+ AGSL `RuntimeShader` + `RenderEffect`, 4 modes, fling throttle & Reduce Transparency fallback) | **1:1 Parity** (`contracts/theme-pack-v5.md`, `reader-and-dock.md`); 0 hardcoded UI colors |
| **Main Navigation Dock** | Floating Liquid Glass Dock (`MainTabView.swift`), scroll-collapse thresholds (`<=12`, `>24 && >36`, `<-18`), spring `(0.34, 0.84)`, wide sidebar `>= 820pt` | `:core:ui-glass` `FloatingGlassDock` (**fixed `4+1`**: 书架/发现/手账/设置 + detached 56dp search orb; no `3+1` toggle; WebDAV leniently ignores legacy `tabBarFourPlusOneEnabled`), `AdaptiveLeftGlassRail` (`>= 820dp`) | **1:1 Parity** (`contracts/reader-and-dock.md`) |
| **Theme Archives & Live Bridge** | `.qtheme` v5/v4 (ignoring legacy `widgets/`), `.qthemeset`, `.guanyesplash`, `.guanyeloader`, `.guanyewidget`, `.red`/`.qitheme`/`.qipreset`/`.styles`, `ThemeLiveBridgeServer` | `:core:theme` (`ThemeArchiveService`, `CompanionArchiveCodecs`, `ExternalThemeImportAdapter`, `ThemeLiveBridgeServer` w/ 6-digit Bearer auth + Host allowlist + `deepMerge`), root `Themes/` NOT bundled in APK | **1:1 Byte Parity** (`contracts/theme-pack-v5.md`) |
| **Bookshelf & Creative Layouts** | Grid / List / WoodenPlank / 3D Spine / Curved 3D Spine, 4-category popout capsule (`BookMediaCategory.popoutChoices`), Update Radar, Fatten Goals, Collections, Health Check, Booklist Poster | `:feature:bookshelf` + `:core:model` (`FattenGoalEvaluator`, `BookshelfHealthChecker`, `BookCollectionEntity`) + `:core:providers` (`BookshelfUpdateRadarService`, `OfflineDownloadManager`) | **1:1 Parity** |
| **Reader Pagination & Page Turns** | CoreText `TextPaginator`, landscape dual-column (`>=600`, `usable>=440`), UTF-16 `charOffset` recovery, 4 page-turn modes + Metal `InkSpreadTransitionView`, 3×3 `TapZoneConfiguration`, volume keys | `:core:reader` (`TextPaginator`, `ReaderTypographyConfig`, `TapZoneConfiguration`) + `:core:ui-glass` (AGSL `InkSpreadTransition`) + `:feature:reader` (`ReaderScreen`, Simulation/Slide/Scroll/InkSpread, HUD ≥44×44dp) | **1:1 Parity** (`contracts/reader-and-dock.md`) |
| **Local Formats & Multi-Modal** | TXT (UTF-8/GB18030/Big5/UTF-16 + 3-tier regex), EPUB, CBZ + Guided View, PDF + Smart Reflow, TTS (System/EdgeTTS v2 DRM/HTTP + dialogue splitter + smart speed + ambient + sleep timer), Short Drama | `:core:reader` (`TxtEncodingSniffer`, `TxtChapterScanner`, `LocalEpubParser`, `LocalCbzParser`, `MangaPanelDetector`, `LocalPdfEngine`, `EdgeTtsDrm` v2, `GuanyeAudioPlaybackService` Media3) + `:feature:reader` (`AudiobookPlayerScreen`, `MangaReaderScreen`, `PdfReaderScreen`, `ShortDramaPlayerScreen`) | **1:1 Parity** (`contracts/phase3-multimodal-and-comments.md`) |
| **Legado 3.0 & Network Sources** | `LegadoBookSource`, CSS/XPath/JSONPath/regex/combinators, JS sandbox, `QueryTTF`, CookieJar, Backstage WebView, 4 workers / 3-way Radar / 30s timeout, CustomAPI, OPDS, Wi-Fi Transfer, CircuitBreaker & SilentFailover | `:core:providers` (`LegadoBookSource`, `LegadoRuleEngine`, native `quickjs-kt` 1.1.4 sandbox, `LegadoQueryTTF`, `LegadoProvider`, `LegadoExecutionPool`, `CustomAPIProvider`, `OPDSClient`, `WiFiTransferServer`, `SourceCircuitBreakerStore`, `SilentSourceFailoverEngine`) | **1:1 Parity** (`contracts/fixtures/legado-source-sample.json`) |
| **Comments, Search, Translation, OCR** | XHR/fetch comment capture + SPA noise filter (`5771a74`), 1–5 god comments (`af903c0`), In-Book & Full-Library Search, Bilingual Translation, Manga OCR | `:core:providers` (`ChapterCommentsService`, `LocalLibrarySearchService`, GMS-free `OpenAiCompatibleTranslator` / `AiVisionOcrEngine` / `OnnxOcrEngineStub` / `MangaBubbleTranslationPipeline`) | **1:1 Parity, 0 GMS** (`contracts/phase3-multimodal-and-comments.md`) |
| **Cloud Sync & Time Machine** | WebDAV Schema v4 (`If-Match`/`If-None-Match`, `TXTDirectoryIdentity` quarantine, `SyncConflictCenter`), `.guanyebackup` (`GYBKENC1` + 10,001 SHA-256 + AES-256-GCM), Keychain | `:core:sync` (`WebDAVClient`, `WebDAVSyncMerger`, `SyncConflictCenter`, `WebDAVBackgroundSyncWorker`, `LocalBackupCrypto`, `LocalBackupArchiveCodec`, `AndroidKeystoreCredentialStore`, `NotesAndVocabularyExporter`) | **1:1 Byte Parity** (`contracts/backup-and-sync.md`) |
| **AI Companion, Codex & Journal** | SSE streaming AI Companion (strict spoiler-free boundary), Spoiler-Free Recall, AI Source Diagnostics, Character Graph, Foreshadowing, Worldbuilding Codex, Reading Heatmap, Monthly/Annual Reports, Diagnostic Logs | `:core:providers` (`AiReadingCompanionService`, `SpoilerFreeRecallService`, `BookSourceAiDiagnosticService`, `MonthlyReportCalculator`, `AppDiagnosticLogStore`) + `:core:model` (Room v3 `MIGRATION_2_3`) + `:feature:reader` + `:feature:journal` + `:feature:settings` | **1:1 Parity** |
| **System Ecosystem** | WidgetKit, Control Center, ActivityKit, ShareExtension, Face ID (`AppLockManager`), CoreSpotlight | `:app` Jetpack Glance widgets (`DailyQuoteGlanceWidget`, `RecentReadingGlanceWidget` backed by `ReadingWidgetSnapshotStore`), `TileService` (`ContinueReadingTileService`, `QuickListenTileService`), `BiometricPrompt` + `FLAG_SECURE`, Progress Notifications, `ShortcutManagerCompat`, `ACTION_VIEW`/`ACTION_SEND`/`guanye://` | **Native Android 13+ Equivalent, 0 GMS** |

---

## 2. `ReadingWidgetSnapshot` JSON Schema (`ReadingWidgetSnapshotStore`)

Persisted atomically to `<appFilesDir>/reading_widget_snapshot.json` so `:app` and Jetpack Glance widgets share identical data without querying Room directly inside widget binder callbacks.

```json
{
  "recentBookId": "A1B2C3D4-E5F6-4789-ABCD-000000000001",
  "recentBookTitle": "诡秘之主",
  "recentBookAuthor": "爱潜水的乌贼",
  "recentBookChapterTitle": "第十三章 占卜俱乐部",
  "recentBookProgress": 0.42,
  "dailyQuoteText": "绯红的月光照在斑驳的窗台上。",
  "dailyQuoteSource": "《诡秘之主》",
  "todayReadingMinutes": 24,
  "dailyGoalMinutes": 30,
  "streakDays": 7,
  "paletteCanvasHex": "#FFFFFF",
  "paletteCardHex": "#FFFFFF",
  "paletteInkHex": "#121214",
  "paletteAccentHex": "#007AFF",
  "updatedAtEpochMs": 1766404800000,
  "recent28DayMinutes": [0, 15, 30, 45],
  "dailyQuoteBookId": "A1B2C3D4-E5F6-4789-ABCD-000000000001",
  "dailyQuoteChapterIndex": 12,
  "dailyQuoteParagraphIndex": 3
}
```

### Deep-Link Contract (Glance Widgets & `TileService`)
- Resume reading: `guanye://resume` or `guanye://open?bookId=<id>`
- Jump to daily quote highlight: `guanye://open?bookId=<id>&chapter=<idx>&paragraph=<idx>`
- Quick Listen tile: `guanye://audio`
- Appearance / Notes shortcuts: `guanye://appearance`, `guanye://notes`, `guanye://search`

---

## 3. AI Companion SSE & Spoiler-Free Boundary Contract (per `docs/RELIABILITY.md`)

1. **Strict Spoiler-Free Context Barrier**:
   - Current chapter context is strictly sliced to already-displayed text (`0..currentCharOffset`, capped at most **4,000 characters**).
   - Previous chapters are strictly restricted to indices `< currentChapterIndex` using cached text only (prioritizing most recent chapters, total prompt context capped at **10,000 characters**).
   - Unread chapters (`> currentChapterIndex`), unread tail of the current chapter (`> currentCharOffset`), and inline paragraph/god comments MUST NEVER enter AI prompts.
   - If chapter text is loading or unavailable, do NOT fall back to sending full chapter text.
2. **SSE Streaming**:
   - OpenAI-compatible `POST <endpointUrl>` with `stream: true` and `Authorization: Bearer <apiKey>`.
   - Parse `data: <json>` lines (`choices[0].delta.content`, optional `choices[0].delta.reasoning_content`) until `data: [DONE]`; cancel OkHttp call immediately on coroutine cancellation.
3. **Secret Redaction (`AppDiagnosticLogStore`)**:
   - Exported diagnostic logs MUST redact `Authorization` headers, `Bearer <token>`, `apiKey`, and `password` values before leaving the app.

---

## 4. WebDAV Schema v4 Phase 4 `extendedData` Compatibility

All Phase 4 fields inside `ExtendedUserBackupDto` are optional (`null` when omitted) so v1–v4 iOS & Android backups stay 100% forward/backward compatible:
- `characters: [CharacterBackupDto]?` — deduped by `id` (case-insensitive), remapped via `bookIdMap`.
- `foreshadowing: [ForeshadowingBackupDto]?` — deduped by `id`; promotes `OPEN` → `RESOLVED` when remote has resolved clue metadata.
- `worldbuilding: [WorldbuildingBackupDto]?` — deduped by `id`, remapped via `bookIdMap`.
- `collections: [BookCollectionBackupDto]?` — deduped by `id`, merges `bookIds` by set union.
- `fattenGoals: Map<String, Int>?` — per-book unread target chapters clamped `5..500`, preserving local overrides while adding remote-only entries.

---

## 5. R8 Release APK Verification Checklist

Before declaring v1.0 release ready:
1. **Zero iOS Modifications**: `git status --short -- NovelReader NovelReader.xcodeproj NovelReaderWidgets NovelReaderShareExtension SharedWidgetKit NovelReaderTests GuanyeFeatureUITests` is empty.
2. **Zero GMS (Debug + Release)**: `./gradlew :app:dependencies --configuration debugRuntimeClasspath` AND `releaseRuntimeClasspath` contain **0** matches for `com.google.android.gms`, `mlkit`, `firebase`, `play-services`.
3. **Zero Hardcoded UI Colors**: 0 raw color literals bypassing `AppSkinPalette` (Glance widgets read hex strings from `ReadingWidgetSnapshot`).
4. **Zero Compiler Warnings**: `./gradlew compileDebugKotlin compileDebugUnitTestKotlin --rerun-tasks --console=plain` yields **0 `w:`** and **0 `e:`**.
5. **R8 Shrunk Release APK**: `./gradlew testDebugUnitTest assembleDebug assembleRelease` exits 0; inspect `app-release-unsigned.apk` / `app-release.apk` via `unzip -l` to verify:
   - **0 `.qtheme`**, **0 `Themes/`**, **0 bundled CJK fonts**
   - ProGuard/R8 keeps Kotlinx Serialization `$$serializer`, Room `_Impl`, `quickjs-kt` JNI natives, OkHttp, Media3, and Glance receivers
   - `AndroidManifest.xml` registers `GuanyeAudioPlaybackService`, `DailyQuoteGlanceWidgetReceiver`, `RecentReadingGlanceWidgetReceiver`, `ContinueReadingTileService`, `QuickListenTileService`, `USE_BIOMETRIC`, and `guanye://`.
