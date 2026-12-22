# Phase 3 Multimodal, Comments, EdgeTTS DRM & Notes Export Contract

Authoritative iOS sources:
- `NovelReader/Models/ChapterComment.swift` (commits `5771a74` & `af903c0`)
- `NovelReader/ReaderEngine/EdgeTTSDRM.swift`
- `NovelReader/Providers/NotesExportService.swift`
- `NovelReader/Providers/ObsidianNotesExportService.swift`
- `NovelReader/Models/VocabularyStore.swift`

---

## 1. `ChapterCommentsBundle` JSON Contract

Used in `ChapterEntity.cachedCommentsJSON` and rendered by Reader paragraph bubbles, inline 1–5 god-comment cards, and the chapter-end "本章说" glass bar.

```json
{
  "anchors": [
    {
      "id": "para-0",
      "paragraphIndex": 0,
      "kind": "paragraph",
      "count": 42,
      "previewText": "周明瑞缓缓睁开眼睛。",
      "remoteURL": "https://source.example.com/comments/p/0",
      "title": "段评",
      "nativeComments": []
    },
    {
      "id": "god-extra-0-0-12345",
      "paragraphIndex": 0,
      "kind": "godComment",
      "count": 1280,
      "previewText": "梦开始的地方！",
      "remoteURL": "https://source.example.com/comments/p/0",
      "title": "神评",
      "nativeComments": []
    },
    {
      "id": "chapter-end",
      "paragraphIndex": -1,
      "kind": "chapter",
      "count": 310,
      "previewText": "",
      "remoteURL": "https://source.example.com/comments/ch/1",
      "title": "本章说",
      "nativeComments": [
        {
          "id": "c-1",
          "author": "愚者信徒",
          "content": "重温第五遍依然震撼。",
          "likes": 886,
          "isGodComment": true,
          "createdAt": "2小时前"
        }
      ]
    }
  ]
}
```

### Key Semantic Rules
- `CommentAnchorKind`: `"paragraph" | "godComment" | "chapter"`.
- `paragraphIndex`: `0`-based index inside cleaned chapter body; `-1` for chapter-level `"本章说"`.
- **Strict Separation (`hotCommentPreviews`)**: chapter-end `"本章说"` glass bar previews MUST read ONLY `chapterAnchor.nativeComments` (sorted by `likes` desc, then `isGodComment` true first) plus local chapter notes — NEVER fall back to inline paragraph `godComment` anchors so `"本章说"` and `"神评"` stay strictly distinct. Deduplicate by first 36 lowercased characters.

---

## 2. SPA Load-More UI Noise Filter (Commit `5771a74`)

When capturing comments from Legado XHR/fetch JSON or HTML DOM:
1. **DOM element stripping before extraction**: remove `script, style, nav, header, footer, button, [role='button'], [class*='load'], [class*='more'], [class*='btn'], [class*='empty']`.
2. **Length bounds**: JSON candidate `2..400` chars; HTML candidate `2..320` chars; deduplicate by first 40 lowercased chars.
3. **`isUINoiseText(raw)`**: collapse whitespace (`\s+` → `" "`) and trim. Reject if empty, OR:
   - Exact match in the 42-item UI label set:
     `加载中`, `正在加载`, `加载更多`, `加载更多评论`, `点击加载更多`, `点击加载更多评论`, `查看更多`, `查看更多评论`, `没有更多`, `没有更多了`, `没有更多评论`, `没有更多评论了`, `已加载全部`, `已经到底了`, `到底了`, `暂无评论`, `暂无热评`, `还没有评论`, `展开全部`, `收起`, `写评论`, `发表评论`, `写本章说`, `返回`, `关闭`, `刷新`, `登录`, `重新加载`, `点击重试`, `全部评论`, `热门`, `最新`, `热门评论`, `最新评论`, `按热度`, `按时间`, `本章说`, `本章讨论`, `段评`, `神评`, `热评`, `回复`, `点赞`, `举报`.
   - When `s.length <= 18`:
     - Contains any short noise phrase: `加载更多`, `正在加载`, `加载中`, `点击加载`, `没有更多`, `已加载全部`, `暂无评论`, `暂无热评`, `还没有评论`, `展开全部`, `点击展开查看`, `登录后查看`, `请先登录`, `加载失败`, `网络错误`, `点击重试`, `快来抢沙发`.
     - Matches pure counter regex: `^(?:共\s*)?\d+\s*条(?:评论|热评|回复|本章说|段评)?$`.

---

## 3. 1–5 God Comments per Paragraph & Removal Semantics (Commit `af903c0`)

- Configured by `CommentStyleThemeConfig.godCommentMaxCount` (clamped `1..5`, default `1`).
- **Ranking**: sort fetched candidates per paragraph by `isGodComment == true` first, then `likes` descending.
- **Stem normalization**: strip `"..."`, `"…"`, and all whitespace (`\s+`), trim, lowercase.
- **Truncation upgrade**: before appending new god comments, if an existing `godComment` anchor's 10-char stem prefix is contained inside a longer fetched candidate's stem, upgrade `previewText` in place and update `count = max(existing.count, candidate.likes)`.
- **Deduplication**: skip candidates whose 14-char stem prefix is a substring of any already-kept stem for that paragraph (or vice versa), and skip any item failing `isUINoiseText`.
- **Cap enforcement**: append until `currentCount == cap` (`max(1, min(5, maxPerParagraph))`).
- **Single-item removal**: removing a single god-comment anchor by `anchor.id` removes ONLY that `CommentAnchor` from `ChapterCommentsBundle.anchors` without affecting sibling god comments or the paragraph's `"paragraph"` count badge.

---

## 4. Microsoft Edge TTS v2 DRM (`EdgeTTSDRM.swift`)

Bit-exact port of `rany2/edge-tts` v2 `drm.py` (NOTE: v2 is **custom modified SHA-256 + CS64**, NOT plain standard SHA-256!):

- **Base URL**: `speech.platform.bing.com/consumer/speech/synthesize/readaloud`
- **Trusted Client Token**: `6A5AA1D4EAFF4E9FB37E23D68491D6F4`
- **Chromium Version**: `143.0.3650.75` (`Sec-MS-GEC-Version = 2-143.0.3650.75`)
- **Timestamp to Windows FILETIME ticks**:
  1. `ticks = unixTimestamp + 11_644_473_600.0` (seconds from 1601-01-01 to 1970-01-01)
  2. Round down to 5-minute (300s) bucket: `ticks -= ticks % 300.0`
  3. Convert to 100-nanosecond intervals: `ticks *= 1e9 / 100.0` (`10_000_000.0`)
  4. Input string: `String.format("%.0f%s", ticks, trustedClientToken)` (UTF-8 bytes)
- **Output format**: `"<CS64_HEX_16_UPPER>-<SHA256V2_HEX_64_UPPER>"` (81 characters total: 8-byte little-endian `(w0, w1)` CS64 prefix + `-` + 32-byte custom v2 SHA-256 digest).
- **Clock skew correction**: parse server HTTP `Date` header (RFC 1123 GMT); if `|server - adjustedClient| > 1s`, add delta to skew.

### Verified Authentic iOS Reference Vectors
Generated directly by executing `NovelReader/ReaderEngine/EdgeTTSDRM.swift`:

| Input `unixTimestamp` | 300s Bucket | Expected `generateSecMSGECv2(unixTimestamp:)` |
| :--- | :--- | :--- |
| `1766400000.0` | `1766400000` | `FD647B89CB4589B2-60103B750EC7109A7C9A581C817578D476C2367DB5B457E5F4F5FD9394F14507` |
| `1766400123.45` | `1766400000` (same bucket) | `FD647B89CB4589B2-60103B750EC7109A7C9A581C817578D476C2367DB5B457E5F4F5FD9394F14507` |
| `1766400300.0` | `1766400300` (next bucket) | `C3C0749BD4E6FB77-D8D7F30DE4AF9290CCADF2A23B1889E98E8461BBD4E84C96F3FB39CD4838F05D` |

---

## 5. Markdown, Obsidian & Vocabulary Export Contract

### 5.1 Obsidian Markdown Frontmatter & Callouts
- **YAML Frontmatter** (delimiters `---`):
  - `title`: double-quoted YAML-escaped string (`\` → `\\`, `"` → `\"`, `\r\n`/`\r`/`\n` → space).
  - `author`: double-quoted YAML-escaped string (fallback `"佚名"`).
  - `updated`: ISO-8601 date (`yyyy-MM-dd`).
  - `source`: `"观页 Guanye"`.
  - `tags`: YAML sequence (e.g. `reading/guanye`, `reading-notes`, optional `shelfGroup`).
- **Callout Blocks**:
  - Excerpts use Obsidian quote callout:
    ```markdown
    > [!quote] 摘录
    > <each line of excerpt prefixed with "> ">
    ```
  - Personal notes use Obsidian note callout:
    ```markdown
    > [!note] 批注
    > <each line of note prefixed with "> ">
    ```
- **Filename sanitization**: replace `/`, `\`, `:`, `*`, `?`, `"`, `<`, `>`, `|` with `-`, trim whitespace, fallback `"观页读书笔记"`.
- **Vault ZIP layout**: `GuanyeNotes/<sanitizedBookTitle>.md` (append `-<4charId>` on duplicate titles).

### 5.2 Vocabulary Export Formats
- **JSON**: array of `VocabularyExportItem` (`id`, `word`, `phonetic`, `definition`, `translation`, `contextSentence`, `bookTitle`, `chapterTitle`, `masteryLevel`, `isMastered`, `createdAt`) — round-trips cleanly between iOS `VocabularyEntry` and Android `VocabularyEntity`.
- **RFC-4180 CSV**: header `word,phonetic,definition,contextSentence,bookTitle,chapterTitle,masteryLevel,isMastered,createdAt`; quote any field containing `,`, `"`, `\r`, or `\n` and double internal `"` as `""`.
- **Markdown Study Sheet**:
  ```markdown
  # 观页生词本

  - [ ] **serendipity** — 意外发现珍奇事物的运气
    > It was pure serendipity.
    *来源：《书名》 · 第一章*
  ```
