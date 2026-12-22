# WebDAV v4 Backup & `.guanyebackup` Encrypted Snapshot Contract

Authoritative iOS sources:
- `NovelReader/Providers/WebDAVBackupModels.swift`
- `NovelReader/Providers/WebDAVExtendedBackup.swift`
- `NovelReader/Providers/WebDAVSyncService.swift`
- `NovelReader/Providers/WebDAVSyncService+SnapshotSync.swift`
- `NovelReader/Models/PendingTXTRecovery.swift`
- `NovelReader/Models/LocalBackupSnapshotService.swift`
- `NovelReader/Providers/LocalArchiveSafety.swift`

Golden fixtures:
- [fixtures/webdav-v4-sample.json](fixtures/webdav-v4-sample.json)
- [fixtures/guanyebackup-crypto-vector.json](fixtures/guanyebackup-crypto-vector.json)

---

## Part A: WebDAV Sync & `NovelReaderBackupPayload` (Schema v4)

### A.1 Transport, Remote Layout & Versioning
- **Protocol**: HTTPS-only WebDAV (`scheme == "https"`, cleartext HTTP rejected) with HTTP Basic Auth (`Authorization: Basic base64(username:password)`).
- **Default server**: `https://dav.jianguoyun.com/dav/`, default remote folder: `NovelReader`.
- **Remote paths**:
  - `<serverURL>/<remoteFolder>/novelreader_backup.json` — main `NovelReaderBackupPayload` JSON
  - `<serverURL>/<remoteFolder>/ThemeAssets/<filename>` — incremental custom theme images (main JSON omits `assetsBase64` during WebDAV upload to stay compact)
  - `<serverURL>/<remoteFolder>/LocalBooks/...` — optional local book file sync
- **Date encoding**: **ISO-8601** (`JSONEncoder.dateEncodingStrategy = .iso8601`, e.g. `"2026-12-22T12:00:00Z"`).
- **UUID encoding**: standard hyphenated uppercase or lowercase RFC 4122 string (case-insensitive on decode).
- **Optimistic concurrency (unless `skipConditionalWriteHeaders == true`)**:
  - Brand-new remote (`GET` returned `404`): `PUT` sends `If-None-Match: *`.
  - Updating known base with strong `ETag` (starts and ends with `"`, no `W/` prefix): `PUT` sends `If-Match: <etag>`.
  - Updating known base with strong `Last-Modified` (RFC 9110 §8.8.2.2: `Date - Last-Modified >= 60s`): `PUT` sends `If-Unmodified-Since: <lastModified>`.
  - Weak `ETag` (`W/"..."`) or missing validator NEVER authorizes a blind overwrite; client MUST fail closed and require merge/restore first.
  - Per-endpoint+account version baseline is persisted independently and protected by a serial operation gate.
- **Auto-sync cooldowns**: silent background sync cooldown `30s`, foreground resume sync cooldown `60s`, silent scope disables `localBooks` and theme image uploads.

### A.2 `NovelReaderBackupPayload` (Schema v4)

Supported versions on decode: `1...4` (default `1` if omitted; reject `< 1` or `> 4`).

| Field | Type | Required / Default | Notes |
| :--- | :--- | :--- | :--- |
| `schemaVersion` | `Int` | `4` (decode fallback `1`) | Must satisfy `1 <= schemaVersion <= 4` |
| `exportedAt` | `ISO8601 Date` | Required | |
| `books` | `[BookBackupDTO]` | `[]` | Only books with `isInBookshelf == true` |
| `bookSources` | `[BookSourceBackupDTO]` | `[]` | `{ sourceURL, name, groupName, enabled, rawJSON }` |
| `replaceRules` | `[ReplaceRuleBackupDTO]` | `[]` | `{ name, pattern, replacement, isRegex, isEnabled, scope }` |
| `themes` | `ThemeBackupDTO?` | `null` | `{ customPacks: [ThemePack], activePackID?, readerPackID?, bookThemeBindings?: Map<String,String>, assetsBase64?: Map<String,String> }` |
| `notes` | `[ReaderNoteBackupDTO]` | `[]` | `{ id: UUID, bookID: UUID, chapterIndex, paragraphIndex, paragraphExcerpt, content, highlightColorHex, bookTitle, chapterTitle, createdAt }` |
| `readingSessions` | `[ReadingSessionBackupDTO]` | `[]` | `{ id: UUID, bookID: UUID, bookTitle, dayKey ("yyyy-MM-dd"), durationSeconds, recordedAt, activityKindRaw?, startedAt? }` |
| `pendingTXTRecoveries` | `[PendingTXTRecoveryPayload]` | `[]` | `{ book: BookBackupDTO, notes: [ReaderNoteBackupDTO], reason: String }` |
| `preferences` | `AppPreferencesBackupDTO?` | `null` | See §A.4 |
| `extendedData` | `ExtendedUserBackupDTO?` | `null` | See §A.5 |

### A.3 `BookBackupDTO`, `BookmarkBackupDTO`, `ChapterBackupDTO`, `TXTDirectoryIdentity`

`BookBackupDTO`:
- `id: UUID`, `title: String`, `author: String`, `intro: String`
- `sourceTypeRaw: String` — one of 10 `BookSourceType` raw values: `localTXT`, `localEPUB`, `localAudio`, `localPDF`, `localCBZ`, `customAPI`, `legadoSource`, `legadoAudio`, `legadoManga`, `legadoVideo`
- `sourceIdentifier: String`, `bookURL: String`, `tocURL: String`, `coverRemoteURL: String?`, `coverLocalPath: String?`
- `currentChapterIndex: Int`, `currentCharOffset: Int`
- `audioResumeSeconds: Int?`, `audioProgressVersion: Int?` — legacy audio migration: if `audioResumeSeconds == nil && audioProgressVersion == nil && sourceType.isAudio`, treat `max(0, currentCharOffset)` as `audioResumeSeconds`
- `totalChapters: Int`, `isPinned: Bool`, `shelfGroup: String`, `lastReadAt: Date`
- `bookmarks: [BookmarkBackupDTO]` — `{ id?: UUID, chapterIndex, chapterTitle, charOffset, excerpt, note, createdAt, positionKindRaw? }`
- `txtChapterConfiguration: TXTChapterConfiguration?` — `{ rule: TXTChapterRule }`
- `txtDirectoryIdentity: TXTDirectoryIdentity?` — `{ rule: TXTChapterRule, fileSHA256: String, directorySHA256: String }`
  - `fileSHA256`: lowercase hex SHA-256 of normalized UTF-8 TXT file bytes.
  - `directorySHA256`: lowercase hex SHA-256 of `sortedKeys`-encoded JSON array of `ChapterMeta` (`{ index, title, byteOffset, byteLength }`).
  - **Safety rule**: for `localTXT`, progress/bookmarks/notes are ONLY applied if `local.txtDirectoryIdentity == remote.txtDirectoryIdentity`; otherwise quarantined into `pendingTXTRecoveries`.
- `localChapters: [ChapterBackupDTO]?` — `{ index, title, url, byteOffset: Int64, byteLength: Int }`
- `readingStatusRaw: String?` — one of 6 `BookReadingStatus`: `reading`, `fattening`, `wantToRead`, `finished`, `masterpiece`, `dropped`
- `fattenTargetChapters: Int?`

### A.4 `AppPreferencesBackupDTO`
```json
{
  "chapterPreloadCount": 2,
  "tabBarFourPlusOneEnabled": true,
  "eyeCare": {
    "isEnabled": false, "scopeRaw": "readerOnly", "colorTemperature": 0.35,
    "tintIntensity": 0.25, "eInkEnabled": false, "eInkContrast": 1.15,
    "eInkHighContrastPaper": false, "eInkAutoFlashTransition": true
  },
  "animationBindings": {
    "launchEnabled": true, "launchActiveID": "builtin.pageTurn", "launchThemeBindings": {},
    "loadingActiveID": "builtin.loader.flipBook", "loadingIndicatorSizeRaw": "regular",
    "loadingCustomText": "", "loadingThemeBindings": {}
  },
  "journalBoardEntries": [],
  "customJournalWidgets": []
}
```
> **Android Dock Compatibility Rule**: Android fixes its main navigation to `4+1` (no `3+1` toggle). Android MUST leniently decode `tabBarFourPlusOneEnabled` (ignore its value on restore) and emit `true` on export so iOS round-trips cleanly.

### A.5 `ExtendedUserBackupDTO`
Every field is optional so v1–v3 backups decode cleanly:
`readerSettings`, `contextualTypesetting`, `webNovelSmartFormat`, `highlightRules`, `bookDetailTemplates`, `monthlyReportTemplates`, `monthlyReportPreferences`, `sourceSubscriptions`, `tasteProfile`, `bookCollections`, `crossMediaLinks`, `privateBookIDs`, `vocabularyEntries`, `characterEntries`, `foreshadowingClues`, `worldbuildingEntries`, `chapterStudyNotesData` (base64), `chapterDwellHeatData` (base64), `bookReviewMeta`, `sceneAutomation`, `themeAutoRulesEnabled`, `themeAutoRules`.

---

## Part B: `.guanyebackup` Local Time Machine Format & AES-GCM Binary Envelope

### B.1 Outer Envelope Detection
A `.guanyebackup` file is either:
1. **Plain ZIP archive** (starts with `PK\x03\x04` = `0x50 0x4B 0x03 0x04`) when exported without a password; OR
2. **AES-256-GCM Encrypted Envelope** when exported with a non-empty password.

Encrypted detection rule (`LocalBackupCrypto.isEncryptedEnvelope`):
```text
data.size > 24 && data[0..7] == ASCII("GYBKENC1")
```

### B.2 Exact Binary Byte Layout (CryptoKit ↔ JVM `javax.crypto`)

```text
Offset   Length   Field
-------  -------  ---------------------------------------------------------
0        8        Magic header: ASCII "GYBKENC1" (47 59 42 4B 45 4E 43 31)
8        16       Salt: 16 cryptographically random bytes
24       12       AES-GCM Nonce (IV): 12 cryptographically random bytes
36       N        AES-256-GCM Ciphertext (encrypted raw ZIP bytes, no AAD)
36 + N   16       AES-256-GCM Authentication Tag (128-bit)
```
Total overhead = **52 bytes** (`8 + 16 + 12 + 16`).
In Apple CryptoKit, `AES.GCM.SealedBox.combined` is literally `nonce (12B) || ciphertext (NB) || tag (16B)` with **empty AAD**.
In JVM `javax.crypto`:
- Algorithm: `Cipher.getInstance("AES/GCM/NoPadding")`
- Key: `SecretKeySpec(derivedKey32Bytes, "AES")`
- Parameter: `GCMParameterSpec(128, nonce12Bytes)`
- `cipher.doFinal(plaintext)` outputs `ciphertext || tag16Bytes` directly (matching CryptoKit byte-for-byte).
- `cipher.doFinal(envelope.copyOfRange(36, envelope.size))` verifies the trailing 16-byte tag and returns raw ZIP plaintext bytes.

### B.3 Exact Key Derivation Function (**CRITICAL — NOT PBKDF2 / NOT HKDF**)

iOS `LocalBackupCrypto.deriveKey(password:salt:)` uses **10,001 iterative SHA-256 rounds** (1 initial hash + 10,000 loop iterations):

1. Trim leading/trailing whitespace & newlines from `password` (`password.trim()`). Reject if empty (`passwordRequired`).
2. `digest = SHA256(UTF8(trimmedPassword) || salt)` — 32 bytes.
3. Repeat **10,000 times**:
   `digest = SHA256(digest || salt)` — hashing 48 bytes (`32B digest + 16B salt`) into 32 bytes each iteration.
4. The resulting 32-byte `digest` is the raw AES-256 key.

Reference Kotlin/JVM implementation:
```kotlin
fun deriveKey(password: String, salt: ByteArray): ByteArray {
    require(salt.size == 16)
    val md = MessageDigest.getInstance("SHA-256")
    val pwdBytes = password.trim().toByteArray(Charsets.UTF_8)
    md.update(pwdBytes)
    md.update(salt)
    var digest = md.digest()
    repeat(10_000) {
        md.reset()
        md.update(digest)
        md.update(salt)
        digest = md.digest()
    }
    return digest
}
```

### B.4 Golden CryptoKit Test Vector
Generated directly by Apple `CryptoKit` (also stored in [fixtures/guanyebackup-crypto-vector.json](fixtures/guanyebackup-crypto-vector.json)):
- `password`: `"Guanye-Test-2026"`
- `saltHex` (16B): `00112233445566778899aabbccddeeff`
- `derivedKeyHex` (32B): `11725db5239bdcea4e835413d6d7e994db4af3ae4be900dae7d63595c94c3dde`
- `nonceHex` (12B): `a1b2c3d4e5f60718293a4b5c`
- `plaintextUTF8Hex` (24B, `"PK\u0003\u0004guanye-backup-vector"`): `504b03046775616e79652d6261636b75702d766563746f72`
- `ciphertextHex` (24B): `67f6c787ef312cf1cc2290cde601e0b4de7f252f760b5ec5`
- `tagHex` (16B): `cc6e35c3c4efa7322269767ffeba644e`
- `envelopeHex` (76B): `4759424b454e433100112233445566778899aabbccddeeffa1b2c3d4e5f60718293a4b5c67f6c787ef312cf1cc2290cde601e0b4de7f252f760b5ec5cc6e35c3c4efa7322269767ffeba644e`

### B.5 Inner ZIP Archive Structure & Checksum Verification
All JSON files inside the ZIP use ISO-8601 dates, `prettyPrinted`, and `sortedKeys` (DEFLATE compressed).
Filename convention: `guanye_<label>_<yyyyMMdd_HHmmss>_<4hex>.guanyebackup`. Rolling retention keeps newest **5** files (`maxRollingSnapshots = 5`).

| Archive Path | Schema / Contents |
| :--- | :--- |
| `manifest.json` | `BackupSnapshotManifest`: `{ schemaVersion: 1, deviceName, createdAt (ISO8601), label, isEncrypted, moduleCounts: Map<String,Int>, sha256Checksums: Map<String,String> }` |
| `books_progress.json` | `{ books: [BackupBookProgressRecord], bookmarks: [BackupBookmarkRecord], reviewMeta: Map<String, BookReviewMeta> }` |
| `replace_rules.json` | `[BackupReplaceRuleRecord]` (`id`, `name`, `pattern`, `replacement`, `isRegex`, `isEnabled`, `scope`) |
| `reader_settings.json` | `{ fontSize, lineSpacing, paragraphSpacing, verticalWritingEnabled, verticalWritingStandardTapDirection, chapterPreloadCount, shelfLayoutModeRaw }` |
| `themes/index.json` | `[{ id, name, baseSkinRaw }]` |
| `worldbuilding_codex.json` | JSON array of worldbuilding entries |
| `highlight_rules.json` | JSON array of `HighlightRule` |
| `book_detail_templates.json` | JSON array of user `BookDetailTemplate` |
| `private_bookshelf.json` | JSON array of UUID strings |
| `chapter_dwell.json` | Dwell heat map JSON |
| `study_notes_bundle.json` | Per-book study notes bundle JSON |
| `feature_prefs.json` | `{ dataBlobsBase64, stringValues, boolValues, intValues, doubleValues }` |

**Verification & Safety Rules on Restore**:
1. Run `LocalArchiveSafety` preflight on ZIP (max entries `10,000`, max single file `64 MiB`, max total `256 MiB`, path-traversal & symlink rejection).
2. Decode `manifest.json` (ISO-8601 dates).
3. For EVERY `(relPath, expectedHex)` in `manifest.sha256Checksums`: validate `relPath` stays inside extraction root, compute lowercase hex SHA-256 of extracted file bytes, and abort with `checksumMismatch` on any mismatch.
4. Before mutating local DB, automatically create an unencrypted `label = "safety_point"` snapshot.
