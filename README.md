# 观页 Android（Guanye Android）

观页（[iOS 原仓库 hjz101/guanye](https://github.com/hjz101/guanye)）的原生 Android 1:1 复刻端，面向 **Android 13+（API 33+）**，采用 **Kotlin + Jetpack Compose + AGSL 液态玻璃 + Room + QuickJS + Media3**，全程 **零 GMS / 零 Google Play Services / 零 ML Kit** 依赖，国内机型开箱即用。

## 核心特性
- **视觉与主题**：Android 13+ AGSL `RuntimeShader` + `RenderEffect` 液态玻璃、固定 `4+1` 悬浮玻璃 Dock（含平板自适应侧栏）、`AppSkinPalette` 全语义色板、`.qtheme`（Schema v5/v4）与 `.qthemeset`/`.guanyesplash`/`.guanyeloader`/`.guanyewidget`/`.red`/`.qitheme`/`.qipreset`/`.styles` 全格式互通，以及局域网 `ThemeLiveBridgeServer`。
- **多模态阅读引擎**：自研分页排版（`charOffset` 恢复、横屏双栏）、4 种翻页 + AGSL 水墨扩散转场、TXT（UTF-8/GB18030/Big5/UTF-16 自动嗅探与分章）/ EPUB / CBZ 漫画 / PDF 智能重排 / 短剧播放 / TTS（系统 + EdgeTTS v2 DRM + 自定义 HTTP + Media3 前台锁屏听书）。
- **书源与跨端同步**：Legado 3.0 书源引擎（原生 `quickjs-kt` 沙箱、Jsoup/XPath/JSONPath/正则、`QueryTTF`、离屏 WebView 嗅探）、追更雷达（4 worker / 3 路并发 / 30s 限时）、自有 API / OPDS / Wi-Fi 传书、WebDAV Schema v4 增量合并同步、加密 `.guanyebackup`（与 iOS CryptoKit 字节级互通）及 AndroidKeyStore 凭证存储。
- **精读、AI 伴读与系统生态**：段评/1–5 条神评与 SPA 噪声过滤、批注/全库搜索/生词本/Markdown & Obsidian 导出、无剧透流式 SSE AI 伴读、人物关系图谱/伏笔/世界观词典、12 周阅读热力图与月报年报、3D/弧形书脊书架、Jetpack Glance 桌面微件、下拉 `TileService` 快捷磁贴及 `BiometricPrompt` + `FLAG_SECURE` 隐私锁。

## 项目结构

```text
android/        # Gradle 多模块 Android 工程（12 个模块：app, core/*, feature/*）
contracts/      # 与 iOS 1:1 对齐的跨端契约规范与 Golden Test Fixtures
docs/           # 架构设计方案
```

## 本地构建与测试

环境要求：JDK 17/21、Android SDK（API 36，配置 `ANDROID_HOME` 或 `android/local.properties`）。

```bash
cd android

# 运行全量单元测试（12 模块）
./gradlew testDebugUnitTest

# 编译 Debug APK
./gradlew :app:assembleDebug

# 编译 R8 瘦身 Release APK（未配置正式签名环境变量时回退 Debug 签名）
./gradlew :app:assembleRelease
```

使用正式签名打包 Release APK 时设置以下环境变量：
`GUANYE_KEYSTORE_PATH`、`GUANYE_KEYSTORE_PASSWORD`、`GUANYE_KEY_ALIAS`、`GUANYE_KEY_PASSWORD`。
