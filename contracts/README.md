# Guanye (观页) Cross-Platform Contracts & Golden Fixtures

This directory is the single source of truth for **iOS ↔ Android 1:1 behavioral and byte-level compatibility** in the Guanye (`com.novelreader.app`, deep-link `guanye://`) monorepo.

- **Authoritative iOS baseline**: `NovelReader/` (v0.3.9, Swift 6 / iOS 26.0+)
- **Target Android platform**: `android/` (`minSdk = 33`, `targetSdk = 36`, Kotlin + Jetpack Compose + AGSL, **zero GMS**)
- **Shared theme distribution assets**: repository root `Themes/` (35 external `.qtheme` packs; **NOT bundled inside APK assets** — used for external import and automated parser tests)

---

## Contract Index

| Document | Scope | Authoritative iOS Sources |
| :--- | :--- | :--- |
| [theme-pack-v5.md](theme-pack-v5.md) | `ThemePack` Schema v5 (backward-compatible v4), 3 built-in skins (`pureGlass`, `mistCeladon`, `midnightPrism`) + `AppSkinPalette` RGB/RGBA tokens & dark-mode harmonization, `.qtheme` / `.qthemeset` / `.guanyesplash` / `.guanyeloader` / `.guanyewidget` / `.qipreset` archive layouts, and `ThemeLiveBridgeServer` LAN HTTP protocol. | `NovelReader/Theme/ThemePack.swift`, `ThemePackCoreEnums.swift`, `ThemePackConfigs.swift`, `ThemeSurfaceTokens.swift`, `ThemeChromeAndCardConfigs.swift`, `ThemeNineSlice.swift`, `BookDetailThemeConfig.swift`, `AppSkin.swift`, `ThemeColorExtractor.swift`, `ThemeArchiveService.swift`, `ThemeCollectionArchiveService.swift`, `LaunchAnimationStore.swift`, `LoadingAnimationStore.swift`, `ThemeLiveBridgeServer.swift`, `NovelReader/Models/JournalWidgetModels.swift` |
| [backup-and-sync.md](backup-and-sync.md) | WebDAV `NovelReaderBackupPayload` Schema v4 JSON, conditional write (`If-Match` / `If-None-Match` / `If-Unmodified-Since`) & merge semantics, AND `.guanyebackup` local Time Machine ZIP + AES-256-GCM envelope byte format (exact CryptoKit ↔ JVM `javax.crypto` parity). | `NovelReader/Providers/WebDAVBackupModels.swift`, `WebDAVExtendedBackup.swift`, `WebDAVSyncService.swift`, `WebDAVSyncService+SnapshotSync.swift`, `NovelReader/Models/PendingTXTRecovery.swift`, `NovelReader/Models/LocalBackupSnapshotService.swift` |
| [reader-and-dock.md](reader-and-dock.md) | Fixed `4+1` floating Liquid Glass Dock layout, scroll-collapse state machine & spring physics, `LiquidGlassSurface` 4 material modes, `InkSpreadTransitionView` geometry & shader equations (Metal → AGSL), `TextPaginator` + `ReaderTypographyConfig` pagination & UTF-16 `charOffset` recovery, and `TXTChapterScanner` encoding/chapter-split rules. | `NovelReader/App/MainTabView.swift`, `AdaptiveLayoutMetrics.swift`, `NovelReader/Theme/LiquidGlassSurface.swift`, `NovelReader/ReaderEngine/InkSpreadTransitionView.swift`, `ReaderTypographyConfig.swift`, `TextPaginator.swift`, `ReaderTheme.swift`, `NovelReader/Providers/TXTChapterScanner.swift`, `LocalTXTProvider.swift` |
| [phase3-multimodal-and-comments.md](phase3-multimodal-and-comments.md) | `ChapterCommentsBundle` JSON contract, SPA load-more UI noise filter (`5771a74`), 1–5 god comments per paragraph & removal (`af903c0`), `EdgeTTSDRM` v2 `Sec-MS-GEC` hash algorithm + reference vectors, and Markdown / Obsidian / Vocabulary export formats. | `NovelReader/Models/ChapterComment.swift`, `NovelReader/ReaderEngine/EdgeTTSDRM.swift`, `NovelReader/Providers/NotesExportService.swift`, `NovelReader/Providers/ObsidianNotesExportService.swift`, `NovelReader/Models/VocabularyStore.swift` |
| [phase4-ai-widgets-and-release.md](phase4-ai-widgets-and-release.md) | Complete iOS↔Android v1.0 Feature Parity Matrix, `ReadingWidgetSnapshot` JSON schema & Glance/Tile deep-links, AI SSE spoiler-free boundary contract, WebDAV v4 Phase 4 `extendedData` merge rules, and R8 Release APK checklist. | `SharedWidgetKit/ReadingWidgetShared.swift`, `docs/FEATURE_COMPLETION_SPEC.md`, `docs/RELIABILITY.md`, `NovelReader/Providers/AIReadingCompanionService*.swift` |
| [v0.3.21-parity-delta.md](v0.3.21-parity-delta.md) | Complete iOS `v0.3.10 → v0.3.21` alignment delta: `5+1` Dock + AI Hub, Porcelain Bento Settings & Search, ThemeStore (`themes.huaiju.xyz`) & Cloud Space APIs, Legado AES/KV/`loginHeader`, MOBI/AZW3, JM unscrambler, CJK zero-offset kerning, incremental local-wins backup + unselected category preservation + full theme asset remap + `BackgroundBackupCoordinator`, and Room DB v4 + startup rescue. | `NovelReader/Providers/BackgroundBackupCoordinator.swift`, `WebDAVBackupModels.swift`, `WebDAVSyncService*.swift`, `WebDAVExtendedBackup.swift`, `App/SwiftDataStoreRecovery.swift` |

---

## Golden Test Fixtures (`contracts/fixtures/`)

| Fixture File | Contract | Purpose |
| :--- | :--- | :--- |
| [fixtures/theme-pack-v5-sample.json](fixtures/theme-pack-v5-sample.json) | `theme-pack-v5.md` | Full Schema v5 `ThemePack` JSON exercising `surfaceTokens`, `chrome`, `settingsCard` (including `nineSlice`), `readerPaper`, `chapterTitle`, `commentStyle` + `chapterBar`, `headerFooter` (including `freeWidgets`), `typographyPreset`, 4-state `iconOverrides`, CSS overrides, and `bookDetail`. |
| [fixtures/webdav-v4-sample.json](fixtures/webdav-v4-sample.json) | `backup-and-sync.md` | Complete `NovelReaderBackupPayload` (`schemaVersion = 4`) JSON with ISO-8601 dates, online + local TXT books (`txtDirectoryIdentity`), bookmarks, Legado source, replace rule, custom theme, notes, reading sessions, `preferences` (including legacy `tabBarFourPlusOneEnabled` compatibility field), and `extendedData`. |
| [fixtures/guanyebackup-crypto-vector.json](fixtures/guanyebackup-crypto-vector.json) | `backup-and-sync.md` | Authentic Apple `CryptoKit` test vector for `.guanyebackup` `GYBKENC1` AES-256-GCM encryption + 10,001-round iterative SHA-256 key derivation. |
| [fixtures/txt-chapters-sample.txt](fixtures/txt-chapters-sample.txt) & [fixtures/txt-chapters-expected.json](fixtures/txt-chapters-expected.json) | `reader-and-dock.md` | UTF-8 normalized TXT novel sample (with emoji, leading preface, pasted empty-body TOC block, prose-line decoy, and standard Chinese chapters) paired with exact expected `ChapterMeta` (`index`, `title`, UTF-8 `byteOffset`, `byteLength`). |
| [fixtures/legado-source-sample.json](fixtures/legado-source-sample.json) | Legado 3.0 (`LegadoBookSource.swift`) | Lenient Legado 3.0 book source array covering string-typed ints/bools, `loginUi` JSON string, CSS/XPath/JSONPath/regex rules, and multi-media `bookSourceType` (`0` novel, `1` audio, `2` manga, `3` video). |

---

## How Android Tests Consume Contracts

Android unit tests (`:core:theme`, `:core:sync`, `:core:reader`, `:core:providers`) resolve this directory relative to the Gradle root (`android/` → parent `../contracts/` and `../Themes/`):

```kotlin
val repoRoot = File(System.getProperty("user.dir")).let { dir ->
    generateSequence(dir) { it.parentFile }
        .first { File(it, "contracts/README.md").isFile }
}
val fixturesDir = File(repoRoot, "contracts/fixtures")
val themesDir = File(repoRoot, "Themes")
```

### Mandatory Cross-Platform Test Gates
1. **`:core:theme`**:
   - Decode `contracts/fixtures/theme-pack-v5-sample.json` and round-trip without losing fields.
   - Parse every `.qtheme` archive under root `Themes/` (ignoring `widgets/` directory per contract) and verify zero crashes, valid `AppSkinPalette` resolution in both Light and Dark modes, and zip-slip / zip-bomb protection.
   - Verify `ThemeLiveBridgeServer` deep-merge semantics (`NSNull`/JSON `null` deletes key; nested objects merge recursively).
2. **`:core:sync`**:
   - Decode `contracts/fixtures/webdav-v4-sample.json` (`schemaVersion == 4`, ISO-8601 timestamps) and verify `tabBarFourPlusOneEnabled` is accepted without error and ignored by the fixed 4+1 Android Dock.
   - Verify `LocalBackupCrypto` against `contracts/fixtures/guanyebackup-crypto-vector.json`: derived 32-byte key hex matches byte-for-byte, decrypting `envelopeHex` yields exact plaintext, and re-encrypting with fixed nonce produces identical `envelopeHex`.
3. **`:core:reader`**:
   - Run `TxtChapterScanner.scanAutomatic` on `contracts/fixtures/txt-chapters-sample.txt` and assert exact equality with `contracts/fixtures/txt-chapters-expected.json` (`index`, `title`, `byteOffset`, `byteLength`).
   - Verify `TextPaginator` duplicate leading title stripping, dual-column threshold (`width >= 600 && width > height && usableWidth >= 440`), and `pageIndex(forCharOffset)` binary search.
4. **`:core:providers`**:
   - Decode `contracts/fixtures/legado-source-sample.json` with lenient int/bool/loginUi decoding and validate `preferredBookSourceType` mapping (`0 -> legadoSource`, `1 -> legadoAudio`, `2 -> legadoManga`, `3|4 -> legadoVideo`).
