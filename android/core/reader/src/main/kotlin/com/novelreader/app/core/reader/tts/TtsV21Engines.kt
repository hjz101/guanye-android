package com.novelreader.app.core.reader.tts

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import java.util.UUID

// MARK: - 1. TTS Pronunciation Override Store (mirroring TTSPronunciationStore.swift, commit 683080d)

@Serializable
data class TtsPronunciationRule(
    val id: String = UUID.randomUUID().toString(),
    val source: String,
    val spoken: String,
    val bookId: String? = null,
    val isEnabled: Boolean = true,
    val note: String = ""
)

data class TtsPronunciationPreset(
    val source: String,
    val spoken: String,
    val note: String
)

/**
 * Manages global and per-book TTS-only polyphone & proper-noun pronunciation overrides.
 * Applied strictly to spoken text without modifying visible reader prose or exported EPUB text.
 */
class TtsPronunciationStore(
    initialRules: List<TtsPronunciationRule> = emptyList(),
    initialEnabled: Boolean = true
) {
    private val _isEnabled = MutableStateFlow(initialEnabled)
    val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

    private val _rules = MutableStateFlow(initialRules)
    val rules: StateFlow<List<TtsPronunciationRule>> = _rules.asStateFlow()

    var revision: Long = 0L
        private set

    fun setEnabled(enabled: Boolean) {
        if (_isEnabled.value != enabled) {
            _isEnabled.value = enabled
            revision++
        }
    }

    fun rulesForBook(bookId: String?, scopedOnly: Boolean = false): List<TtsPronunciationRule> {
        val all = _rules.value
        if (scopedOnly) {
            if (bookId == null) return emptyList()
            return all.filter { it.bookId == bookId }
        }
        return all.filter { it.bookId == null || it.bookId == bookId }
    }

    fun activeRuleCount(bookId: String?): Int {
        if (!_isEnabled.value) return 0
        return _rules.value.count {
            it.isEnabled && it.source.isNotEmpty() && it.source != it.spoken && (it.bookId == null || it.bookId == bookId)
        }
    }

    fun upsertRule(
        source: String,
        spoken: String,
        bookId: String? = null,
        note: String = ""
    ): Boolean {
        val cleanSource = source.trim()
        val cleanSpoken = spoken.trim()
        val cleanNote = note.trim()
        if (cleanSource.isEmpty() || cleanSpoken.isEmpty() || cleanSource == cleanSpoken) return false

        _rules.update { list ->
            val existingIdx = list.indexOfFirst { it.source == cleanSource && it.bookId == bookId }
            if (existingIdx >= 0) {
                list.mapIndexed { idx, item ->
                    if (idx == existingIdx) {
                        item.copy(
                            spoken = cleanSpoken,
                            isEnabled = true,
                            note = cleanNote.ifEmpty { item.note }
                        )
                    } else item
                }
            } else {
                listOf(
                    TtsPronunciationRule(
                        source = cleanSource,
                        spoken = cleanSpoken,
                        bookId = bookId,
                        isEnabled = true,
                        note = cleanNote
                    )
                ) + list
            }
        }
        revision++
        return true
    }

    fun toggleRule(id: String) {
        _rules.update { list -> list.map { if (it.id == id) it.copy(isEnabled = !it.isEnabled) else it } }
        revision++
    }

    fun deleteRule(id: String) {
        _rules.update { list -> list.filterNot { it.id == id } }
        revision++
    }

    /** Idempotently installs the 20 built-in Chinese classic/historical polyphone presets (global scope). */
    fun installClassicPresets(): Int {
        var added = 0
        val current = _rules.value.toMutableList()
        for (preset in BUILTIN_CLASSIC_PRESETS) {
            val exists = current.any { it.bookId == null && it.source == preset.source }
            if (!exists) {
                current.add(
                    TtsPronunciationRule(
                        source = preset.source,
                        spoken = preset.spoken,
                        bookId = null,
                        isEnabled = true,
                        note = preset.note
                    )
                )
                added++
            }
        }
        if (added > 0) {
            _rules.value = current
            revision++
        }
        return added
    }

    fun apply(text: String, bookId: String?): String {
        if (!_isEnabled.value || text.isEmpty() || _rules.value.isEmpty()) return text
        return apply(rules = _rules.value, text = text, bookId = bookId)
    }

    companion object {
        val BUILTIN_CLASSIC_PRESETS: List<TtsPronunciationPreset> = listOf(
            TtsPronunciationPreset("单于", "蝉于", "匈奴君主称谓"),
            TtsPronunciationPreset("可汗", "克寒", "游牧君主称谓"),
            TtsPronunciationPreset("冒顿", "墨毒", "匈奴单于名"),
            TtsPronunciationPreset("龟兹", "秋慈", "西域古国"),
            TtsPronunciationPreset("大宛", "大渊", "西域古国"),
            TtsPronunciationPreset("吐蕃", "土波", "古代政权"),
            TtsPronunciationPreset("吐谷浑", "土玉魂", "古代政权"),
            TtsPronunciationPreset("月氏", "肉支", "西域古族"),
            TtsPronunciationPreset("阿房宫", "额旁宫", "秦代宫殿"),
            TtsPronunciationPreset("长孙", "掌孙", "复姓"),
            TtsPronunciationPreset("尉迟", "玉迟", "复姓"),
            TtsPronunciationPreset("万俟", "墨齐", "复姓"),
            TtsPronunciationPreset("澹台", "谈台", "复姓"),
            TtsPronunciationPreset("重瞳", "虫瞳", "双瞳孔"),
            TtsPronunciationPreset("秘色", "闭色", "秘色瓷"),
            TtsPronunciationPreset("六安", "陆安", "地名"),
            TtsPronunciationPreset("亳州", "博州", "地名"),
            TtsPronunciationPreset("歙县", "社县", "地名"),
            TtsPronunciationPreset("大夫", "代夫", "官职/医者"),
            TtsPronunciationPreset("说客", "睡客", "游说之士")
        )

        /**
         * Single-pass longest-match pronunciation rewriter; per-book rules override global rules
         * for identical source terms.
         */
        fun apply(rules: List<TtsPronunciationRule>, text: String, bookId: String?): String {
            if (text.isEmpty() || rules.isEmpty()) return text
            val resolvedBySource = LinkedHashMap<String, TtsPronunciationRule>()
            for (rule in rules) {
                if (!rule.isEnabled || rule.source.isEmpty() || rule.source == rule.spoken) continue
                if (rule.bookId != null && rule.bookId != bookId) continue
                val existing = resolvedBySource[rule.source]
                if (existing == null || (existing.bookId == null && rule.bookId != null)) {
                    resolvedBySource[rule.source] = rule
                }
            }
            if (resolvedBySource.isEmpty()) return text

            val buckets = HashMap<Char, MutableList<TtsPronunciationRule>>()
            for (rule in resolvedBySource.values) {
                buckets.getOrPut(rule.source[0]) { mutableListOf() }.add(rule)
            }
            for (list in buckets.values) {
                list.sortByDescending { it.source.length }
            }

            val out = StringBuilder(text.length + 16)
            var idx = 0
            while (idx < text.length) {
                val candidates = buckets[text[idx]]
                var matched: TtsPronunciationRule? = null
                if (candidates != null) {
                    for (cand in candidates) {
                        if (text.startsWith(cand.source, startIndex = idx)) {
                            matched = cand
                            break
                        }
                    }
                }
                if (matched != null) {
                    out.append(matched.spoken)
                    idx += matched.source.length
                } else {
                    out.append(text[idx])
                    idx++
                }
            }
            return out.toString()
        }
    }
}

// MARK: - 2. TTS Author PS / Promo Skip Filter (mirroring commit 1ceee86)

object TtsPromoSkipFilter {

    private val prefixMarkers = listOf(
        "ps:", "ps：", "p.s.", "p.s:", "p.s：", "ps.", "ps ", "附言：", "附言:",
        "作者有话说", "作者的话", "作者感言", "题外话：", "题外话:", "推书：", "推书:",
        "（ps", "(ps", "【ps", "[ps"
    )

    private val exactShortMarkers = setOf(
        "本章完", "（本章完）", "(本章完)", "未完待续", "（未完待续）", "(未完待续)"
    )

    private val promoKeywords = listOf(
        "求月票", "求推荐票", "求订阅", "求收藏", "求打赏", "求追读", "求票", "投月票",
        "保底月票", "双倍月票", "推一本", "请记住本书首发域名", "手机版阅读网址",
        "请收藏本站", "天才一秒记住", "无弹窗小说网", "最新章节请访问"
    )

    private val sectionHeaders = listOf(
        "ps:", "ps：", "p.s.", "作者有话说", "作者的话", "作者感言", "题外话"
    )

    fun isSkippableAuthorNoteParagraph(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.length > 160) return false
        val lowered = trimmed.lowercase()
        if (prefixMarkers.any { lowered.startsWith(it) }) return true
        if (trimmed in exactShortMarkers) return true
        if (trimmed.length <= 95 && promoKeywords.any { trimmed.contains(it) }) return true
        return false
    }

    private fun isAuthorNoteSectionHeader(line: String): Boolean {
        val lowered = line.trim().lowercase()
        return sectionHeaders.any { lowered.startsWith(it) }
    }

    fun splitSpeakableChunks(
        title: String,
        text: String,
        skipAuthorNotes: Boolean = true
    ): List<String> {
        val chunks = ArrayList<String>()
        val cleanTitle = title.trim()
        if (cleanTitle.isNotEmpty()) chunks.add(cleanTitle)

        val rawLines = text
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        if (skipAuthorNotes && rawLines.size > 1) {
            val tailThreshold = maxOf(1, (rawLines.size * 0.70).toInt())
            val filtered = ArrayList<String>(rawLines.size)
            var inTrailingAuthorPs = false
            rawLines.forEachIndexed { idx, line ->
                if (idx >= tailThreshold && isAuthorNoteSectionHeader(line)) {
                    inTrailingAuthorPs = true
                    return@forEachIndexed
                }
                if (inTrailingAuthorPs && line.length <= 160) {
                    return@forEachIndexed
                }
                if (isSkippableAuthorNoteParagraph(line)) {
                    return@forEachIndexed
                }
                filtered.add(line)
            }
            chunks.addAll(if (filtered.isEmpty()) rawLines else filtered)
        } else {
            chunks.addAll(rawLines)
        }
        return chunks
    }
}

// MARK: - 3. NotebookLM-style Dual-Host AI Podcast Engine (mirroring AIDualHostPodcastEngine.swift, commit 1862727)

@Serializable
enum class PodcastHostSlot(
    val defaultName: String,
    val defaultEdgeVoice: String,
    val defaultOpenAiVoice: String
) {
    HOST_A("林晓", "zh-CN-XiaoxiaoNeural", "nova"),
    HOST_B("陈墨", "zh-CN-YunxiNeural", "onyx")
}

@Serializable
data class PodcastScriptTurn(
    val id: String = UUID.randomUUID().toString(),
    val host: PodcastHostSlot,
    val speakerName: String,
    val text: String
)

@Serializable
data class AiPodcastEpisode(
    val id: String = UUID.randomUUID().toString(),
    val bookId: String,
    val bookTitle: String,
    val title: String,
    val chapterRangeLabel: String,
    val turns: List<PodcastScriptTurn>,
    val durationSeconds: Double = turns.sumOf { maxOf(2.2, it.text.length * 0.24) },
    val createdAt: Long = System.currentTimeMillis()
) {
    val formattedDuration: String
        get() {
            val secs = maxOf(1, durationSeconds.toInt())
            return String.format("%d:%02d", secs / 60, secs % 60)
        }
}

object AiDualHostPodcastEngine {

    private val stageDirectionRegex = Regex("""[（(【\[][^）)】\]]{1,24}[）)】\]]""")
    private val markdownNoiseRegex = Regex("""[*#`_~>]+""")

    fun buildPodcastPrompt(
        bookTitle: String,
        author: String,
        chapterRangeLabel: String,
        contextSummary: String,
        hostAName: String = PodcastHostSlot.HOST_A.defaultName,
        hostBName: String = PodcastHostSlot.HOST_B.defaultName
    ): Pair<String, String> {
        val system = """
            你是「观页书房电台」的播客制片人。请把用户提供的已读小说剧情整理成一段自然松弛、像真人聊天一样的双人播客对谈稿（严禁剧透未提供的后续内容）。
            主播设定：
            - A（$hostAName）：好奇活泼的主持人，善于抓剧情高潮、抛悬念与提问。
            - B（$hostBName）：沉稳敏锐的书评嘉宾，善于梳理人物动机、草蛇灰线和伏笔呼应。
            格式铁律（严格遵守，不要输出任何额外说明或 Markdown）：
            每行一条，格式为 `A|台词` 或 `B|台词`，共 10 到 16 轮对话，每句 25-70 字，适合直接语音播报，不要带舞台动作括号。
        """.trimIndent()
        val user = """
            书名：《$bookTitle》（作者：${author.ifBlank { "未知" }}）
            讨论范围：$chapterRangeLabel（严格止步于此，不可剧透后续）

            --- 已读剧情与档案素材 ---
            ${contextSummary.take(8000)}
        """.trimIndent()
        return system to user
    }

    fun parsePodcastTurns(
        reply: String,
        hostAName: String = PodcastHostSlot.HOST_A.defaultName,
        hostBName: String = PodcastHostSlot.HOST_B.defaultName
    ): List<PodcastScriptTurn> {
        val turns = ArrayList<PodcastScriptTurn>()
        for (rawLine in reply.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val pipeIdx = line.indexOf('|')
            if (pipeIdx > 0) {
                val tag = line.substring(0, pipeIdx)
                val body = cleanSpokenLine(line.substring(pipeIdx + 1))
                if (body.isEmpty()) continue
                val slot = if (isHostBLabel(tag, hostAName, hostBName)) PodcastHostSlot.HOST_B else PodcastHostSlot.HOST_A
                turns.add(
                    PodcastScriptTurn(
                        host = slot,
                        speakerName = if (slot == PodcastHostSlot.HOST_A) hostAName else hostBName,
                        text = body
                    )
                )
            } else {
                val colonIdx = line.indexOfFirst { it == '：' || it == ':' }
                if (colonIdx > 0 && colonIdx <= 12) {
                    val tag = line.substring(0, colonIdx)
                    val body = cleanSpokenLine(line.substring(colonIdx + 1))
                    if (body.isEmpty()) continue
                    val slot = if (isHostBLabel(tag, hostAName, hostBName)) PodcastHostSlot.HOST_B else PodcastHostSlot.HOST_A
                    turns.add(
                        PodcastScriptTurn(
                            host = slot,
                            speakerName = if (slot == PodcastHostSlot.HOST_A) hostAName else hostBName,
                            text = body
                        )
                    )
                }
            }
        }
        return turns
    }

    /** Deterministic offline fallback podcast episode when no LLM key is configured. */
    fun generateOfflineEpisode(
        bookId: String,
        bookTitle: String,
        chapterRangeLabel: String,
        keyHighlights: List<String>,
        hostAName: String = PodcastHostSlot.HOST_A.defaultName,
        hostBName: String = PodcastHostSlot.HOST_B.defaultName
    ): AiPodcastEpisode {
        val highlights = keyHighlights.map { it.trim() }.filter { it.isNotEmpty() }.take(4)
        val turns = mutableListOf(
            PodcastScriptTurn(
                host = PodcastHostSlot.HOST_A,
                speakerName = hostAName,
                text = "欢迎来到观页书房电台，今天我们聊聊《$bookTitle》$chapterRangeLabel 的精彩剧情，完全不剧透后续哦！"
            ),
            PodcastScriptTurn(
                host = PodcastHostSlot.HOST_B,
                speakerName = hostBName,
                text = "这一阶段的节奏铺陈很紧凑，人物动机和线索衔接得相当自然，有几个细节非常耐人寻味。"
            )
        )
        highlights.forEachIndexed { idx, snippet ->
            val slot = if (idx % 2 == 0) PodcastHostSlot.HOST_A else PodcastHostSlot.HOST_B
            val prefix = if (slot == PodcastHostSlot.HOST_A) "我印象最深的一处是：" else "没错，这正好呼应了前文的铺垫："
            turns.add(
                PodcastScriptTurn(
                    host = slot,
                    speakerName = if (slot == PodcastHostSlot.HOST_A) hostAName else hostBName,
                    text = "$prefix${snippet.take(64)}"
                )
            )
        }
        turns.add(
            PodcastScriptTurn(
                host = PodcastHostSlot.HOST_A,
                speakerName = hostAName,
                text = "好了，今天的书房漫谈就到这里，祝你接下来翻页愉快！"
            )
        )
        return AiPodcastEpisode(
            bookId = bookId,
            bookTitle = bookTitle,
            title = "《$bookTitle》$chapterRangeLabel 对谈",
            chapterRangeLabel = chapterRangeLabel,
            turns = turns
        )
    }

    private fun isHostBLabel(rawLabel: String, hostAName: String, hostBName: String): Boolean {
        val upper = rawLabel.trim().uppercase()
        val aUpper = hostAName.trim().uppercase()
        val bUpper = hostBName.trim().uppercase()
        if (aUpper.isNotEmpty() && (upper == aUpper || upper == "A" || upper == "HOSTA" || upper == "HOST A" || upper == "主持A")) {
            return false
        }
        if (upper == "B" || upper == "HOSTB" || upper == "HOST B" || upper == "主持B" || upper == "嘉宾") {
            return true
        }
        if (bUpper.isNotEmpty() && (upper == bUpper || upper.contains(bUpper))) return true
        return upper.contains("嘉宾")
    }

    private fun cleanSpokenLine(raw: String): String = raw
        .replace(stageDirectionRegex, "")
        .replace(markdownNoiseRegex, "")
        .replace(Regex("""\s+"""), " ")
        .trim()
}

// MARK: - 4. AI Audio Drama 2.0 Script Director & Ambient Scene Cues (mirroring AIAudioDramaScriptEngine.swift, commit 9fb334e)

@Serializable
enum class AudioDramaAmbientScene(
    val rawValue: String,
    val displayName: String,
    val linkedTrack: AmbientSoundTrackKind?
) {
    NONE("none", "静默", null),
    NIGHT_RAIN("nightRain", "夜雨书斋", AmbientSoundTrackKind.NIGHT_RAIN),
    FIREPLACE("fireplace", "围炉暖火", AmbientSoundTrackKind.FIREPLACE),
    OCEAN_WAVE("oceanWave", "江海潮声", AmbientSoundTrackKind.OCEAN_WAVE),
    BREEZE_LEAVES("breezeLeaves", "竹林清风", AmbientSoundTrackKind.BREEZE_LEAVES);

    companion object {
        private val rainKeys = listOf("大雨", "暴雨", "细雨", "夜雨", "雷雨", "雨滴", "雨声", "倾盆", "雷鸣", "雷声", "电闪")
        private val fireKeys = listOf("篝火", "火堆", "炉火", "柴火", "炭火", "火光", "客栈", "酒馆", "烛火", "灯火")
        private val waveKeys = listOf("海浪", "大海", "海面", "涛声", "波涛", "船舱", "渡口", "江面", "江风", "海风")
        private val windKeys = listOf("竹林", "山风", "林间", "树叶", "清风", "微风", "寒风", "朔风", "草原", "荒野", "松涛")

        fun detect(text: String): AudioDramaAmbientScene = when {
            rainKeys.any { text.contains(it) } -> NIGHT_RAIN
            fireKeys.any { text.contains(it) } -> FIREPLACE
            waveKeys.any { text.contains(it) } -> OCEAN_WAVE
            windKeys.any { text.contains(it) } -> BREEZE_LEAVES
            else -> NONE
        }

        fun parse(raw: String): AudioDramaAmbientScene = when (raw.trim().lowercase()) {
            "nightrain", "rain", "夜雨", "雨", "雷雨" -> NIGHT_RAIN
            "fireplace", "fire", "炉火", "篝火", "室内" -> FIREPLACE
            "oceanwave", "ocean", "sea", "海浪", "江海", "江河" -> OCEAN_WAVE
            "breezeleaves", "wind", "forest", "竹林", "清风", "山风", "树林" -> BREEZE_LEAVES
            else -> NONE
        }
    }
}

@Serializable
data class AudioDramaScriptLine(
    val id: String = UUID.randomUUID().toString(),
    val paragraphIndex: Int,
    /** `"narration"` or `"dialogue"`. */
    val role: String,
    val speaker: String? = null,
    val emotion: String = "neutral",
    val text: String,
    val ambientCue: AudioDramaAmbientScene = AudioDramaAmbientScene.NONE
)

@Serializable
data class AudioDramaChapterScript(
    val bookId: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val mode: String = "local",
    val dominantAmbient: AudioDramaAmbientScene = AudioDramaAmbientScene.NONE,
    val castNames: List<String> = emptyList(),
    val lines: List<AudioDramaScriptLine> = emptyList(),
    val generatedAt: Long = System.currentTimeMillis()
) {
    fun ambientCueForParagraph(paragraphIndex: Int): AudioDramaAmbientScene =
        lines.firstOrNull { it.paragraphIndex == paragraphIndex && it.ambientCue != AudioDramaAmbientScene.NONE }
            ?.ambientCue
            ?: dominantAmbient
}

object AiAudioDramaScriptEngine {

    private val quotedDialogueRegex = Regex("""[“「『"]([^”」』"\n]+)[”」』"]""")
    private val speakerBeforeQuoteRegex =
        Regex("""(?:^|[，,。！？\s])([\u4E00-\u9FFF]{2,4}?)(?:冷声|轻声|低声|大声|怒|笑|沉声|叹|急|问|喊|喝|说|道){1,2}[：:，, ]*$""")

    /**
     * Zero-latency offline Audio Drama 2.0 chapter director: splits paragraphs into verbatim
     * narration/dialogue script lines, infers speaker names, emotions, and ambient soundscape cues.
     */
    fun directChapterLocally(
        bookId: String,
        chapterIndex: Int,
        chapterTitle: String,
        chapterText: String
    ): AudioDramaChapterScript {
        val paragraphs = chapterText
            .replace("\r\n", "\n")
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        val lines = ArrayList<AudioDramaScriptLine>()
        val cast = LinkedHashSet<String>()
        val sceneCounts = HashMap<AudioDramaAmbientScene, Int>()

        paragraphs.forEachIndexed { pIdx, para ->
            val paraAmbient = AudioDramaAmbientScene.detect(para)
            if (paraAmbient != AudioDramaAmbientScene.NONE) {
                sceneCounts[paraAmbient] = (sceneCounts[paraAmbient] ?: 0) + 1
            }

            val matches = quotedDialogueRegex.findAll(para).toList()
            if (matches.isEmpty()) {
                lines.add(
                    AudioDramaScriptLine(
                        paragraphIndex = pIdx,
                        role = "narration",
                        speaker = null,
                        emotion = inferEmotion(para),
                        text = para,
                        ambientCue = paraAmbient
                    )
                )
            } else {
                var cursor = 0
                var lastSpeaker: String? = null
                for (m in matches) {
                    if (m.range.first > cursor) {
                        val narr = para.substring(cursor, m.range.first).trim()
                        if (narr.isNotEmpty()) {
                            speakerBeforeQuoteRegex.find(narr)?.groupValues?.getOrNull(1)?.let {
                                lastSpeaker = it
                                cast.add(it)
                            }
                            lines.add(
                                AudioDramaScriptLine(
                                    paragraphIndex = pIdx,
                                    role = "narration",
                                    speaker = null,
                                    emotion = "neutral",
                                    text = narr,
                                    ambientCue = paraAmbient
                                )
                            )
                        }
                    }
                    val dialogue = m.groupValues[1].trim()
                    if (dialogue.isNotEmpty()) {
                        lines.add(
                            AudioDramaScriptLine(
                                paragraphIndex = pIdx,
                                role = "dialogue",
                                speaker = lastSpeaker,
                                emotion = inferEmotion(dialogue),
                                text = dialogue,
                                ambientCue = paraAmbient
                            )
                        )
                    }
                    cursor = m.range.last + 1
                }
                if (cursor < para.length) {
                    val tail = para.substring(cursor).trim()
                    if (tail.isNotEmpty()) {
                        lines.add(
                            AudioDramaScriptLine(
                                paragraphIndex = pIdx,
                                role = "narration",
                                speaker = null,
                                emotion = "neutral",
                                text = tail,
                                ambientCue = paraAmbient
                            )
                        )
                    }
                }
            }
        }

        val dominant = sceneCounts.maxByOrNull { it.value }?.key ?: AudioDramaAmbientScene.NONE
        return AudioDramaChapterScript(
            bookId = bookId,
            chapterIndex = chapterIndex,
            chapterTitle = chapterTitle,
            mode = "local",
            dominantAmbient = dominant,
            castNames = cast.toList(),
            lines = lines
        )
    }

    private fun inferEmotion(text: String): String = when {
        text.contains('！') || text.contains('!') -> "intense"
        text.contains('？') || text.contains('?') -> "curious"
        text.contains("低声") || text.contains("轻声") || text.contains("呢喃") -> "whisper"
        text.contains("笑") -> "warm"
        else -> "neutral"
    }
}
