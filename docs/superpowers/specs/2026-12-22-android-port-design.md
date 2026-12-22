# 观页（Guanye / NovelReader）Android 1:1 复刻架构设计方案

- **日期**：2026-12-22
- **状态**：待终审批准
- **iOS 基准**：`main` 分支（v0.3.9，Swift 6 / iOS 26.0+，约 193,981 行 Swift，450+ 文件）
- **目标平台**：Android 13+（`minSdk = 33`，`targetSdk = 36`），国内直装签名 APK 为主，**全栈免 GMS**
- **应用标识**：`applicationId = "com.novelreader.app"`，深链协议 `guanye://`（与 iOS `Info.plist` 完全对齐）

---

## 1. 背景与目标

### 1.1 意图与为什么这样做
观页 iOS 端已完成全量功能开发（本地书架、CoreText 排版与 4 种翻页、3+1/4+1 悬浮液态玻璃导航、`.qtheme` Schema v5 主题系统、Legado 3.0 书源与追更雷达、TTS/听书/漫画/PDF/短剧多模态阅读、AI 伴读、阅读手账、WebDAV 备份与加密时光机备份等）。现在需要将其完整复刻到 Android 端，使双端在**功能、页面布局、交互手势、视觉呈现与全部用户数据格式**上保持一致。

### 1.2 目标（Goals）
1. **视觉与交互 1:1 对齐**：
   - 完整复刻主导航 **固定 `4+1` 悬浮液态玻璃 Dock**（`书架 / 发现 / 手账 / 设置` + 独立搜索球，不提供 `3+1` 切换；WebDAV 导入时兼容解析并忽略旧 `tabBarFourPlusOneEnabled` 字段）与滚动折叠/展开弹簧动效、浅一级/深二级页面架构、双模壁纸、`AppSkinPalette` 语义色板、阅读器 HUD 与 ≥44×44dp 热区、4 种翻页物理交互与水墨扩散转场。
2. **全量格式与协议 100% 字节级跨端互通（v1.0 范围）**：
   - **主题与扩展包**：`.qtheme`（Schema v5，向后兼容 v4）、`.qthemeset`（主题合集）、`.guanyesplash`（启动动画包）、`.guanyeloader`（加载动画包）、`.guanyewidget`（手账微件包），以及第三方外部主题适配器（`.red` / `.qitheme` / `.qipreset` / `.styles`）。
   - **主题实时调试**：内置 `ThemeLiveBridgeServer`，直接兼容现有 `guanye-theme-mcp` 对 Android 真机实时推皮肤。
   - **云同步与本地时光机**：WebDAV `NovelReaderBackupPayload`（Schema v4）增量合并同步 + 加密 `.guanyebackup` 快照（与 iOS `CryptoKit` 加密参数字节级互通）。
   - **书源与传输**：Legado 3.0 书源 JSON、替换规则、高亮规则、自有后端 REST API、OPDS、局域网 Wi-Fi 传书。
3. **免 GMS 国内可用 & 安装包轻量**：
   - 全功能零 Google Play Services 依赖，华为/鸿蒙、小米、vivo、OPPO 等国内无 GMS 机型开箱即用。
   - 对齐 iOS 打包策略：**仅内置 3 套代码预设主题**（`pureGlass`、`mistCeladon`、`midnightPrism`），**不把仓库 268 MB 的 `Themes/` 打进 APK**；**不内置大体积中文字体包**，仅用系统默认字体 + 本地 `.ttf`/`.otf` 导入，控制 APK 体积轻量。
4. **不破坏已完工的 iOS 端**：iOS 代码零侵入，双端通过同仓共享 `contracts/` 契约文档与 Golden Fixtures 保持行为一致。

### 1.3 非目标（Non-Goals）
- 不兼容 Android 12 及以下设备（API ≤ 32）。
- 不接入 Google Play 专属限制流程（不强制受限于 Play 200 MB / 远程脚本限制，不依赖 Google Play Services / ML Kit）。
- 不尝试使用代码转译工具（如 Skip）自动翻译现有 Swift 代码，也不反向改造 iOS 接入 KMP / Flutter。
- 不实现 Apple CloudKit 私有库直连（跨端云同步统一走 WebDAV Schema v4 + `.guanyebackup`）。

### 1.4 反目标（Anti-Goals，出现即视为失败）
- 在 UI 代码中硬编码颜色值、绕过 `AppSkinPalette` 导致浅色/深色/自定义壁纸下对比度失效或文字发灰。
- 引入任何隐性 GMS 依赖（如 ML Kit / Firebase / Play Services）导致国内无 GMS 机型崩溃或下载模型失败。
- 在阅读正文区堆砌高噪玻璃或额外装饰，导致正文翻页掉帧。
- 使用 Material 3 默认导航栏/默认卡片样式替代观页的悬浮液态玻璃 Dock 与 InsetGrouped 卡片视觉。
- 一口气全量编写 19 万行等价代码而不分阶段真机验证。

---

## 2. 技术路线对比与最终选型

| 方案 | 技术栈 | 优势 | 代价与放弃原因 |
| :--- | :--- | :--- | :--- |
| **方案 A（已选）**：纯原生 Android + 共享跨端契约 | **Kotlin + Jetpack Compose + AGSL + Room + QuickJS + Jsoup + OkHttp + Media3 + ONNX Runtime** | 1. 零侵入现有 19.4 万行 iOS；<br>2. Canvas 排版、物理翻页、AGSL 液态玻璃、Media3 听书、音量键、Glance 微件、TileService 零桥接损耗；<br>3. Legado 3.0 生态原发于 Android Kotlin，复刻最顺手；<br>4. 全栈可控，轻松做到 100% 免 GMS | 双端各维护一套 UI/业务代码，靠共享 `contracts/` Schema 与黄金测试夹具防止行为漂移 |
| 方案 B：KMP 抽共享业务层 + 原生 UI | Kotlin Multiplatform + Compose + SwiftUI | 未来可双端共享解析/书源逻辑 | 需要反拆已完工的 iOS Swift 6 / SwiftData 代码，风险高且工期翻倍 |
| 方案 C：Flutter / Skip.tools | Dart/Flutter 或 Swift 转译 | 单一 UI 框架或尝试复用 Swift | Skip 无法转译 138 个 UIKit 文件、CoreText、Metal 与 SwiftData；Flutter 在安卓深度系统集成与 AGSL 玻璃上反增原生桥接复杂度 |

### 2.1 仓库结构与本机环境
- **同仓库单仓（Monorepo）**：在现有仓库根目录新建 `android/` 与 `contracts/`，与既有目录协同：
  - `NovelReader/`：既有 iOS 源码（只读参考）
  - `Themes/`：35 套外部 `.qtheme` 主题包（**不打进 APK**，作为双端共享的分发包与自动化解析验收测试资产）
  - `contracts/`：从 iOS 提取的跨端契约规范与 Golden Test Fixtures（`.qtheme` v5、WebDAV v4、加密 `.guanyebackup` 样本、`.qthemeset`/`.guanyesplash`/`.guanyeloader`/`.guanyewidget`、外部主题适配器样本、Legado 3.0 规则测试集、TXT 分章编码样例）
- **本机工具链**：Java 21 + Android SDK（`ANDROID_HOME`）与 `adb`，Gradle 通过 `android/gradlew` 自包含管理。

---

## 3. Android 多模块架构与免 GMS 技术栈

```text
android/
├── gradle/libs.versions.toml # 统一依赖版本目录
├── app/                      # Application、MainActivity、深链路由、权限、Glance 微件、TileService、Share Intent
├── core/
│   ├── model/                # Room Entity、DTO、Domain Enum（1:1 映射 iOS Models/）
│   ├── theme/                # AppSkinPalette、3 套内置代码主题、.qtheme v5 / .qthemeset / 启动加载微件包 / 外部主题适配器、ReaderCSS、ThemeLiveBridgeServer
│   ├── ui-glass/             # AGSL Liquid Glass Shader、LiquidGlassSurface、LiquidGlassIconOrb、3+1/4+1 Dock、InsetGroupedCard
│   ├── reader/               # 自研排版分页引擎、4 种翻页、AGSL 水墨转场、TTS/听书、漫画、PDF、短剧引擎
│   ├── providers/            # Local TXT/EPUB/PDF/CBZ、Legado 3.0（QuickJS/Jsoup）、CustomAPI、OPDS、Wi-Fi 传书、AI 伴读、免 GMS OCR/语音
│   └── sync/                 # WebDAV v4 合并同步、冲突中心、加密 .guanyebackup 编解码（AES-GCM 兼容 CryptoKit）
└── feature/
    ├── bookshelf/            # 书架多布局（网格/列表/木板/3D书脊/弧形书脊）、追更雷达、分类胶囊、合集、导入、海报
    ├── discover/             # 发现页、多源聚合搜索、书籍详情页（含自定义 HTML 模板沙箱）
    ├── reader/               # 小说阅读页、HUD、批注/段评/神评、听书台、漫画页、PDF 页、短剧页、AI 伴读抽屉
    ├── journal/              # 阅读手账、统计热力图、月报/年报海报工作室、每日金句、词库与笔记中心
    └── settings/             # 设置树、主题工坊与子页、书源管理与调试器、WebDAV 与时光机备份、隐私锁、诊断日志
```

### 3.1 核心第三方库选型（全部成熟开源、100% 免 GMS）

| 能力域 | iOS 现有方案 | Android 免 GMS 选型 | 说明 |
| :--- | :--- | :--- | :--- |
| UI & 动效 | SwiftUI + UIKit | **Jetpack Compose + Compose Animation** | 全部页面容器、按钮与卡片由 `:core:ui-glass` 封装，禁用裸 Material 配色 |
| 液态玻璃 & 水墨 | iOS 26 `.glassEffect` + Metal | **Android 13+ AGSL `RuntimeShader` + `RenderEffect`** | 统一 `Modifier.liquidGlassSurface(...)` 与 `InkSpreadShader` |
| 持久化 & 安全存储 | SwiftData + UserDefaults + Keychain | **Room (SQLite) + DataStore + Android Keystore (AES-GCM)** | Keystore 存 Token/密码，DataStore 存阅读设置，Room 存全量书架/章节/书源/笔记 |
| 加密备份互通 | CryptoKit (AES-GCM / SHA256) | **JVM `javax.crypto` (AES/GCM/NoPadding + PBKDF2/HKDF)** | 与 iOS `.guanyebackup` 密文头、盐值、Nonce、Tag 字节级对齐 |
| 网络 & 本地 HTTP | URLSession + `NWListener` | **OkHttp 4 + Kotlinx Serialization + Ktor CIO / NanoHTTPD** | 嵌入式 HTTP 同时支撑 **Wi-Fi 传书** 与 **`ThemeLiveBridgeServer`** |
| HTML / XML / JSONPath | SwiftSoup + 自定义解析器 | **Jsoup + Jayway JsonPath + 自定义组合器（`||`/`&&`/`%%`）** | 完整复刻 Legado 3.0 规则语义 |
| JS 书源沙箱 | JavaScriptCore | **QuickJS Android** | 轻量沙箱，注入 `java.*` / `source` / `book` / `cookie` 桥接，无 Rhino 反射隐患 |
| 后台 WebView 嗅探 | WKWebView | **离屏 Android `WebView` + `WebViewClient` 请求拦截** | 支撑 `webView: true` 书源、登录态、验证码与 XHR/fetch 段评抓取 |
| 音视频 & TTS | AVFoundation + MediaPlayer + AVKit | **AndroidX Media3 (`ExoPlayer` + `MediaSessionService`) + 系统 `TextToSpeech` + EdgeTTS/HTTP TTS** | 锁屏/蓝牙车机控制、后台听书、智能跳过静音、短剧播放 |
| 压缩/PDF/SVG/图片 | ZIPFoundation + PDFKit + SwiftDraw | **java.util.zip + Android `PdfRenderer` + Coil 3 (`coil-svg`)** | EPUB、CBZ、`.qtheme` 等全归档解析、PDF 渲染、SVG 图标与封面缓存 |
| 端侧 OCR（免 GMS） | Vision | **RapidOCR / PaddleOCR（ONNX Runtime Android，按需或精简模型）+ 可选视觉 AI API** | 支撑漫画气泡识别与实体书扫页桥接，零 Google 依赖 |
| 翻译 & 语音识别（免 GMS） | Translation + Speech | **翻译：在线翻译源 + 已有 AI 伴读接口；语音：Sherpa-ONNX 端侧离线 / 设备本地 `SpeechRecognizer` 降级** | 国内无代理、无 GMS 网络环境下完全可用 |
| 后台 & 系统扩展 | BackgroundTasks + WidgetKit + ActivityKit | **WorkManager + Jetpack Glance + `TileService` + Android 16 Live Updates / Foreground Notification** | 定时追更、静默 WebDAV 同步、桌面微件、快捷磁贴、进度通知 |

---

## 4. 关键子系统 1:1 对齐设计

### 4.1 视觉、字体与液态玻璃体系（`:core:ui-glass` + `:core:theme`）

1. **`AppSkinPalette` 与双模壁纸**：
   - 完整移植 iOS `NovelReader/Theme/AppSkin.swift` 全部语义令牌，并通过 `LocalAppSkinPalette` 下发至全应用；任何控件不得硬编码色值。
   - 默认内置 **3 套代码定义主题**（与 iOS `ThemePack.builtInPacks` 一致：`pureGlass` 原生清朗、`mistCeladon`、`midnightPrism`）；其余 35 套仓库 `Themes/` 中的 `.qtheme` 作为标准外部导入包与自动化回归样本。
2. **中文字体策略（用户确认）**：
   - APK **不内置任何大体积中文字体文件**，默认使用安卓系统原生字体（`Typeface.SANS_SERIF` / `Typeface.SERIF` / `Noto Sans CJK`）。
   - 完整复刻 `CustomFontManager` 与 `AppGlobalFontStore`：用户导入本地 `.ttf`/`.otf` 后即可在全局与阅读器内自由切换；`.qtheme` 的 `typographyPreset.fontFamily`（如 `songti`/`kaiti`/`fangsong`）优先匹配用户已导入的同名/同类字体，未导入时优雅映射至系统 Serif/Sans，避免乱码或崩溃。
3. **AGSL 液态玻璃引擎与性能护栏（API 33+）**：
   - 完整实现 iOS `NovelReader/Theme/LiquidGlassSurface.swift` 的 4 种材质：`regular`（实时背景模糊 + AGSL 折射位移 + 菲涅尔高光描边 + Tint + 按压弹性交互）、`clear`（高通透低模糊折射）、`frosted`（磨砂半透明 + 细描边）、`solid`（高对比纯色卡片）。
   - **性能与降级护栏（架构决策）**：
     - 全量 API 33+ 设备默认启用 AGSL 实时液态玻璃，但**仅用于悬浮层**（底部 Dock、顶部浮球、阅读器 HUD、悬浮胶囊），列表项保持轻量 `cardSurface`。
     - 在低端 GPU 上高帧率高速惯性滚动（fling）期间允许节流背景重采样频率（如 30Hz 采样背景、前景 UI 仍 120Hz 渲染）；当系统开启「降低透明度 / 省电模式」或监测到持续超时掉帧时，平滑退阶至 `frosted`/`solid`，确保正文阅读与书架滚动绝不卡顿。
4. **主导航固定 `4+1` 悬浮液态玻璃 Dock（对齐 iOS `NovelReader/App/MainTabView.swift`）**：
   - 直接固定为 `4+1` 布局（`书架 / 发现 / 手账 / 设置` + 独立悬浮圆形搜索球，不提供 `3+1` 切换；WebDAV `AppPreferencesBackupDTO` 保留字段容错解析）；平板/折叠屏大窗自动切换左侧导航栏。
   - `DockVisibilityStore` 状态机与参数严格对齐：二级页 token 隐藏；`offsetY <= 12dp` 展开、下滚 `delta > 24dp && offsetY > 36dp` 折叠、上滚 `delta < -18dp` 展开；弹簧曲线 `spring(response = 0.34, dampingFraction = 0.84)`。
5. **全量主题与扩展归档格式（v1.0 字节级兼容）**：
   - `.qtheme`（Schema v5 / v4）：完整解析全部字段、资源槽位（`AssetSlot`）、九宫格贴图、SVG 图标覆盖、`chapterTitleCSS` / `commentBubbleCSS` / `godCommentCSS` 与 `bookDetail` 模板。
   - `.qthemeset`（多主题合集导入导出）、`.guanyesplash`（冷启动动画包）、`.guanyeloader`（加载动画包）、`.guanyewidget`（手账微件配置包）。
   - 外部主题适配器（对齐 `ExternalThemeImportAdapter.swift` / `ExternalStylesImporter.swift`）：支持 `.red`、`.qitheme`、`.qipreset`、`.styles` 一键导入转换。
   - `ThemeLiveBridgeServer`：保留与 iOS 完全一致的局域网 HTTP 路由与深度合并补丁逻辑，让 `guanye-theme-mcp` 直接实时操控 Android 真机。

### 4.2 自研阅读排版与翻页引擎（`:core:reader`）

1. **排版与分页核心（对齐 `TextPaginator` + `VerticalTextPaginator` + `ReaderTypographyConfig`）**：
   - Compose `Canvas` + Android `StaticLayout` / 自定义中英文混排断行器（标点避头尾、首行缩进、段距、字距、行高、插图混排、对话气泡内联排版 `ParagraphBubbleRunPayload`、高亮规则与替换规则）。
   - 支持横屏双栏与竖排分页；重排时按 `charOffset` 精准恢复页码位置；配备章节级离屏缓存（`ReaderPageRenderCache`）与邻章预加载。
   - 完整移植 `ReaderCSSBoxRenderer` 与装饰层（划线批注、高亮、段评角标热区、1–5 条神评卡片）。
2. **4 种翻页交互 + AGSL 水墨扩散转场**：
   - **仿真翻页**：贝塞尔卷页网格 + 阴影 + 背面透光，支持跟手拖拽、惯性回弹与点击热区（`TapZoneConfiguration`）。
   - **水平平移 / 覆盖翻页**：自定义手势物理引擎 + 跨章无缝衔接。
   - **上下滚动流**：`LazyColumn` 章节无缝拼接 + 滚动至章末判定已读。
   - **水墨扩散转场**：将 iOS `NovelReader/ReaderEngine/InkSpreadTransitionView.swift` 的 Metal shader 1:1 改写为 AGSL `RuntimeShader`，沿用 `InkSpreadGeometry` 的全部几何与配色公式。
3. **多格式与多模态引擎**：
   - **TXT**：UTF-8 / GB18030 / Big5 / UTF-16 自动嗅探、归一化 UTF-8 缓存与 `byteOffset`/`byteLength` 按章懒加载、正则分章与目录修复。
   - **EPUB / CBZ / PDF / 短剧 / 听书 TTS**：EPUB 目录与插图解析；漫画条漫/日漫/双页 + 智能分镜 + 画质增强 + 免 GMS OCR 气泡翻译；PDF 分块渲染 + 智能重排；Media3 短剧播放与缓存；系统/EdgeTTS/自定义 HTTP TTS + 多角色对话拆分 + 智能变速跳过静音 + 睡眠定时 + Media3 锁屏与蓝牙控制。

### 4.3 书源、追更雷达与网络提供层（`:core:providers`）

- **Legado 3.0 引擎**：完整兼容 `LegadoBookSource` JSON，支持 CSS（Jsoup）、XPath、JSONPath、正则、组合器、模板、`@js:`/`<js>`（QuickJS）、`QueryTTF`、Cookie 持久化、登录/验证码弹窗桥接（`LegadoUIBridge`）、离屏 WebView 嗅探与 XHR/fetch 段评捕获（过滤 SPA 加载更多噪声并支持 1–5 条神评）。
- **并发与追更雷达契约**：共享 **4 个执行工作器**；追更雷达默认 **3 路并发**，单书含排队与预缓存限时 **30 秒**，支持取消、隐私锁中断、迟到结果防写回、「自动预缓存最新章」开关、封面 `+N` 未读数与「最近更新」排序规则，严格对齐 iOS `README.md`。
- **导入与外部源**：自有后端 REST API、OPDS、局域网 Wi-Fi 传书（天然作为 iOS↔Android 跨端局域网直传通道）、SAF + 本地文件访问（国内直装 APK 支持完整本地文件夹扫描导入）与系统 `ACTION_SEND` 分享接收。

### 4.4 数据模型、WebDAV 与 `.guanyebackup` 互通（`:core:model` + `:core:sync`）

- **Room 数据库**：1:1 映射 `Book`（10 种 `BookSourceType`、4 种 `BookMediaCategory`、6 种 `BookReadingStatus`）、`Chapter`、`Bookmark`、`BookSourceRecord`、`ReplaceRule`、`HighlightRule`、`ReadingSession`、`ReaderNote`、角色/伏笔/世界观/词库等模型。
- **双端双向备份互通**：
  - WebDAV 严格遵循 `NovelReaderBackupPayload`（`schemaVersion = 4`）JSON Schema 与合并冲突逻辑。
  - `.guanyebackup` 本地时光机严格按 iOS `LocalBackupSnapshotService.swift` 的加密格式与归档结构实现，确保 iOS 导出的 `.guanyebackup` 可在 Android 一键解密恢复，反之亦然。

### 4.5 iOS 独占能力的安卓原生等价映射

| iOS 能力 | Android 13+ 落地实现 |
| :--- | :--- |
| 灵动岛 `ActivityKit` | Android 16 Live Updates + 高优先级前台常驻进度通知（听书/下载/追更） |
| `WidgetKit` 桌面微件 | **Jetpack Glance** AppWidget（每日金句、最近在读、手账卡片） |
| 控制中心控件 | **`TileService`** 下拉快捷磁贴（继续阅读 / 一键听书） |
| `ShareExtension` | `ACTION_SEND` / `ACTION_VIEW` Intent Filter（网页文章、书籍、书源、全部自定义归档包） |
| `AppLockManager` (Face ID) | **`BiometricPrompt`** + `FLAG_SECURE` 隐私遮罩（切后台自动触发遮罩并中断追更雷达） |
| `MultipeerConnectivity` | 以现有 **Wi-Fi HTTP 传书** 作为 iOS↔Android 互通主通道；安卓间可按需补充纯局域网 NSD/Socket 直传（不依赖 GMS Nearby） |
| `CoreSpotlight` / 音量键 / 触感 | `ShortcutManagerCompat` + `dispatchKeyEvent` 音量键翻页 + `VibrationEffect.Composition` |

---

## 5. 分期实施路线图与验收门禁

### Phase 0：跨端契约冻结、Gradle 骨架与 AGSL 液态玻璃基准
- 建立 `contracts/` 并从 iOS 导出黄金测试夹具（`.qtheme` v5、WebDAV v4、加密 `.guanyebackup` 样本、Legado 规则测试集、TXT 编码/分章样例）。
- 初始化 `android/` Gradle 多模块工程（`minSdk = 33`，`applicationId = com.novelreader.app`，`guanye://`）。
- 实现 `:core:theme`（`AppSkinPalette` + 3 套代码内置主题）与 `:core:ui-glass`（AGSL `LiquidGlassSurface` 4 材质 + `LiquidGlassIconOrb` + `3+1 / 4+1` Dock 原型）。
- **门禁**：真机验证 AGSL 玻璃帧率（含高速滑动节流与降级保护）及浅色/深色/壁纸三态对比度。

### Phase 1：视觉主框架、本地阅读核心闭环与完整主题引擎
- 主导航（`3+1/4+1` Dock、滚动折叠、平板侧栏、冷启动与加载动画、基础设置）。
- 书架核心（基础网格/列表/木板布局、分类弹出胶囊、长按菜单、本地 TXT/EPUB 导入与分章、自定义字体 `.ttf`/`.otf` 导入）。
- 自研排版分页引擎（横屏双栏、竖排、字符偏移恢复、目录跳转、4 种翻页 + AGSL 水墨扩散、HUD、音量键、点击热区）。
- 完整主题包引擎：`.qtheme` v5、`.qthemeset`、`.guanyesplash`、`.guanyeloader`、外部主题适配器与 `ThemeLiveBridgeServer`（接通 `guanye-theme-mcp` 真机实测）。
- **门禁**：同一本 TXT/EPUB + 从仓库 `Themes/` 导入同一套 `.qtheme`，在 iOS 与 Android 真机并排比对布局、主题与翻页手感一致。

### Phase 2：Legado 3.0 书源、追更雷达与双端数据互通
- Legado 3.0 引擎（QuickJS 沙箱、Jsoup/XPath/JSONPath/正则/组合器、Cookie、登录/验证码桥接、离屏 WebView 嗅探、QueryTTF）。
- 发现页、多源聚合搜索、书籍详情页（含自定义 HTML 模板）、书源管理与单源调试器。
- 追更雷达（4 worker / 3 并发 / 30s 限时 / 自动预缓存 / `+N` 未读 / 最近更新排序）、离线下载中心、静音换源。
- 自有后端 API、OPDS、Wi-Fi 传书、WebDAV Schema v4 合并同步与冲突中心、加密 `.guanyebackup` 双向导入导出。
- **门禁**：iOS↔Android WebDAV 双向同步与 `.guanyebackup` 双向加解密恢复 100% 通过；Legado Golden Test 全通过。

### Phase 3：多模态阅读、听书与精读工具
- TTS（系统 + EdgeTTS + 自定义 HTTP + 多角色对话拆分 + 离线缓存）与 Media3 听书控制台（锁屏/车机/环境音/智能变速/睡眠定时）。
- 漫画阅读器（CBZ + Legado 漫画、智能分镜、画质增强、免 GMS ONNX OCR + 在线/AI 气泡翻译）、PDF 阅读器（含智能重排）、短剧播放器。
- 书签、划线批注、章节评论/段评/1–5 条神评（XHR/fetch 捕获 + CSS 渲染）、高亮规则、替换规则、全书/全库搜索、TXT 纠错、双语翻译、生词本与语音跟读（免 GMS）。
- **门禁**：后台锁屏听书稳态运行、段评神评视觉对齐 iOS、漫画 OCR 与翻译在无 GMS 环境下正常运行。

### Phase 4：AI 伴读、阅读手账、创意书架与系统生态
- AI 伴读流式对话（SSE）、无剧透回顾、AI 书源诊断、角色关系图谱/出场时间轴、伏笔追踪、世界观词典。
- 阅读手账、目标与养肥提醒、每日金句、统计/热力图、自定义月报/年报与书单海报、Obsidian/笔记导出、书架健康检查、3D/弧形书脊创意布局、`.guanyewidget` 导入导出。
- Glance 桌面微件、TileService 下拉磁贴、Android 16 Live Updates / 进度通知、Share Intent、生物识别隐私锁与诊断日志中心。
- **门禁**：对照 `docs/FEATURE_COMPLETION_SPEC.md` 与 `docs/RELIABILITY.md` 完成全量验收，产出国内直装签名 Release APK。

---

## 6. 设计阶段由架构师代定的调用清单（供审阅核对）

以下非阻塞细节已在文档中给出明确默认方案，审阅时如不同意可直接调整：
1. **内置主题数量**：严格对齐 iOS，仅在代码内置 3 套轻量预设主题，不把仓库 268 MB `Themes/` 打进 APK。
2. **应用标识与深链**：`applicationId = com.novelreader.app`，深链 `guanye://`，与 iOS 保持一致。
3. **Dock 模式**：已按用户要求直接固定 `4+1`（`书架 / 发现 / 手账 / 设置` + 独立搜索球），不提供 `3+1` 切换，WebDAV 保留字段容错兼容。
4. **AGSL 液态玻璃性能护栏**：API 33+ 默认全开实时 AGSL，但限定于悬浮层，并允许在低端 GPU 高速滑动或系统降低透明度/省电时自动节流或平滑退阶至 `frosted`/`solid`，以守住正文 60/120fps 底线。
5. **近场互传**：iOS↔Android 局域网互传收敛到已有 Wi-Fi HTTP 传书，不强行实现苹果私有 `MultipeerConnectivity` 协议。

## 7. 留给实施阶段决定的工程微细节（Builder Discretion）
- DI 框架选用 Hilt 还是 Koin。
- Compose 导航选用 `Navigation Compose` (type-safe routes) 还是 `Navigation 3`。
- QuickJS 绑定库版本与内存回收桥接细节（Phase 2 前小 Spike 验证）。
- Room 索引与 FTS4/FTS5 全文检索表结构，以及 3D/弧形书脊的具体 Compose `graphicsLayer` 相机矩阵参数。
