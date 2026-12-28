package com.novelreader.app.core.providers

import kotlinx.serialization.Serializable

/**
 * Genre-adaptive worldbuilding taxonomy matching iOS commit `21072fa`
 * (`WorldbuildingCodexStore.swift`): adapts codex labels and AI extraction prompts
 * for Xianxia, Fantasy, SciFi, Urban, Mystery, Historical, and General books.
 */
@Serializable
enum class BookWorldbuildingGenre(val rawValue: String, val displayName: String) {
    XIANXIA("xianxia", "仙侠修真"),
    FANTASY("fantasy", "奇幻玄幻"),
    SCIFI("scifi", "科幻末世"),
    URBAN("urban", "都市现实"),
    MYSTERY("mystery", "悬疑推理"),
    HISTORICAL("historical", "历史架空"),
    GENERAL("general", "通用文学");

    val codexEmptySubtitle: String
        get() = when (this) {
            XIANXIA -> "境界阶梯、宗门势力、功法法宝与地图秘境会自动归类在此。"
            FANTASY -> "实力位阶、王国教派、神器魔导与大陆疆域会自动归类在此。"
            SCIFI -> "序列等级、星际势力、科技造物与星域地标会自动归类在此。"
            URBAN -> "职级体系、机构阵营、关键规则与城市地标会自动归类在此。"
            MYSTERY -> "案件脉络、涉案阵营、关键证物与案发现场会自动归类在此。"
            HISTORICAL -> "官职爵阶、军政势力、典章器物与地理城池会自动归类在此。"
            GENERAL -> "等级体系、势力组织、制度器物与地名疆域会自动归类在此。"
        }

    val extractionCategoryHint: String
        get() {
            val names = WorldbuildingTaxonomyCategory.entries.joinToString("、") { it.displayName(this) }
            return when (this) {
                XIANXIA -> "类别仅从以下选项中选择：$names（对应：修为境界 / 宗门世家 / 功法丹药法宝 / 城池秘境 / 天地法则）。"
                FANTASY -> "类别仅从以下选项中选择：$names（对应：实力位阶 / 王国教派 / 神器魔法 / 大陆疆域 / 世界设定）。"
                SCIFI -> "类别仅从以下选项中选择：$names（对应：序列或能力等级 / 阵营舰队组织 / 科技装备造物 / 星域基地地标 / 物理或社会法则）。"
                URBAN -> "类别仅从以下选项中选择：$names（对应：职级头衔阶层 / 公司部门机构 / 关键规则物件 / 城市建筑地点 / 背景设定）。"
                MYSTERY -> "类别仅从以下选项中选择：$names（对应：权限或层级 / 涉案团伙机构 / 关键证物线索 / 案发现场地点 / 隐秘规则）。"
                HISTORICAL -> "类别仅从以下选项中选择：$names（对应：官品爵位军阶 / 朝堂军队与政权势力 / 兵制法令典章器物 / 州府城池关隘 / 典制风俗）。"
                GENERAL -> "类别仅从以下选项中选择：$names。"
            }
        }

    companion object {
        private val historicalKeywords = listOf(
            "历史", "架空历史", "绍宋", "大宋", "南宋", "北宋", "大明", "明朝", "大唐", "汉朝", "三国", "魏晋", "隋唐", "清朝",
            "官家", "皇帝", "朝堂", "宰相", "枢密", "户部", "御营", "北伐", "密札", "奏折", "女真", "金军", "西夏",
            "科举", "士大夫", "将军", "禁军", "侯府", "王爷", "世子", "锦衣卫", "东厂", "内阁", "藩王", "节度使"
        )
        private val xianxiaKeywords = listOf(
            "修仙", "仙侠", "修真", "灵气", "灵根", "筑基", "金丹", "元婴", "化神", "渡劫", "飞升",
            "宗门", "功法", "法宝", "丹药", "秘境", "道侣", "仙尊", "剑仙", "炼气"
        )
        private val fantasyKeywords = listOf(
            "玄幻", "奇幻", "魔法", "法师", "魔教", "斗气", "魂环", "武魂", "精灵", "巨龙", "王国", "圣骑士", "神明", "大陆"
        )
        private val scifiKeywords = listOf(
            "科幻", "星际", "太空", "机甲", "赛博", "末世", "丧尸", "废土", "序列", "克苏鲁", "诡秘", "非凡特性",
            "基因", "殖民", "舰队", "光年", "异能", "病毒", "人工智能", "量子"
        )
        private val mysteryKeywords = listOf(
            "悬疑", "推理", "侦探", "刑侦", "刑警", "凶手", "密室", "案件", "证物", "法医", "诡异", "谜案", "谍战"
        )
        private val urbanKeywords = listOf(
            "都市", "现代", "职场", "商战", "金融", "医生", "律师", "黑客", "校园", "娱乐圈", "财阀", "公司", "总裁", "年代文"
        )

        fun detect(
            bookTitle: String,
            bookIntro: String = "",
            sampleText: String = "",
            existingSummaries: List<String> = emptyList()
        ): BookWorldbuildingGenre {
            val corpus = buildString {
                append(bookTitle).append(' ')
                append(bookIntro).append(' ')
                append(sampleText.take(2_000)).append(' ')
                append(existingSummaries.take(24).joinToString(" "))
            }.lowercase()
            val lowerTitle = bookTitle.lowercase()

            fun score(keywords: List<String>): Int {
                var total = 0
                for (kw in keywords) {
                    if (lowerTitle.contains(kw)) total += 4
                    else if (corpus.contains(kw)) total += 1
                }
                return total
            }

            val ranked = listOf(
                HISTORICAL to score(historicalKeywords),
                XIANXIA to score(xianxiaKeywords),
                FANTASY to score(fantasyKeywords),
                SCIFI to score(scifiKeywords),
                MYSTERY to score(mysteryKeywords),
                URBAN to score(urbanKeywords)
            )
            val best = ranked.maxByOrNull { it.second }
            return if (best != null && best.second > 0) best.first else GENERAL
        }
    }
}

@Serializable
enum class WorldbuildingTaxonomyCategory(val rawValue: String) {
    REALM("REALM"),
    FACTION("FACTION"),
    ITEM("ITEM"),
    LOCATION("LOCATION"),
    LORE("LORE");

    fun displayName(genre: BookWorldbuildingGenre = BookWorldbuildingGenre.GENERAL): String = when (genre) {
        BookWorldbuildingGenre.XIANXIA -> when (this) {
            REALM -> "境界阶梯"
            FACTION -> "宗门势力"
            ITEM -> "功法法宝"
            LOCATION -> "地图秘境"
            LORE -> "天地法则"
        }
        BookWorldbuildingGenre.FANTASY -> when (this) {
            REALM -> "实力位阶"
            FACTION -> "王国教派"
            ITEM -> "神器魔导"
            LOCATION -> "大陆疆域"
            LORE -> "世界设定"
        }
        BookWorldbuildingGenre.SCIFI -> when (this) {
            REALM -> "序列等级"
            FACTION -> "星际势力"
            ITEM -> "科技造物"
            LOCATION -> "星域地标"
            LORE -> "星海法则"
        }
        BookWorldbuildingGenre.URBAN -> when (this) {
            REALM -> "职级体系"
            FACTION -> "机构阵营"
            ITEM -> "规则物件"
            LOCATION -> "城市地标"
            LORE -> "行业潜规"
        }
        BookWorldbuildingGenre.MYSTERY -> when (this) {
            REALM -> "案件层级"
            FACTION -> "涉案阵营"
            ITEM -> "关键证物"
            LOCATION -> "案发现场"
            LORE -> "作案规则"
        }
        BookWorldbuildingGenre.HISTORICAL -> when (this) {
            REALM -> "官职爵阶"
            FACTION -> "军政势力"
            ITEM -> "典章器物"
            LOCATION -> "地理城池"
            LORE -> "礼制风俗"
        }
        BookWorldbuildingGenre.GENERAL -> when (this) {
            REALM -> "等级体系"
            FACTION -> "势力组织"
            ITEM -> "制度器物"
            LOCATION -> "地名疆域"
            LORE -> "背景设定"
        }
    }
}

data class WorldbuildingStarterEntry(
    val category: WorldbuildingTaxonomyCategory,
    val name: String,
    val summary: String,
    val tierRank: Int? = null
)

data class WorldbuildingStarterTemplate(
    val id: String,
    val genre: BookWorldbuildingGenre,
    val title: String,
    val subtitle: String,
    val entries: List<WorldbuildingStarterEntry>
)

object WorldbuildingTaxonomy {

    fun buildAiExtractionPrompt(
        genre: BookWorldbuildingGenre,
        bookTitle: String,
        sampleExcerpt: String
    ): Pair<String, String> {
        val systemPrompt = """
            你是「观页」世界观设定整理助手。当前作品题材已识别为：${genre.displayName}。
            ${genre.extractionCategoryHint}
            严格遵守防剧透原则，只整理已提供正文里明确出现过的条目。
            请严格输出 JSON：{"entries":[{"category":"REALM|FACTION|ITEM|LOCATION|LORE","name":"条目名","summary":"简洁说明"}]}
        """.trimIndent()
        val userPrompt = "作品：《$bookTitle》\n\n【已读正文片段】\n${sampleExcerpt.take(4_500)}"
        return systemPrompt to userPrompt
    }

    fun starterTemplatesFor(genre: BookWorldbuildingGenre): List<WorldbuildingStarterTemplate> =
        starterTemplates.sortedBy { if (it.genre == genre) 0 else 1 }

    val starterTemplates: List<WorldbuildingStarterTemplate> = listOf(
        WorldbuildingStarterTemplate(
            id = "historical_song_ming",
            genre = BookWorldbuildingGenre.HISTORICAL,
            title = "古代官品与爵阶参考",
            subtitle = "九品至一品 · 县/州/路/中枢 · 男/子/伯/侯/公/王",
            entries = listOf(
                WorldbuildingStarterEntry(WorldbuildingTaxonomyCategory.REALM, "九品至七品（基层官）", "县尉、县令、主簿、通判等地方亲民与佐贰官", 1),
                WorldbuildingStarterEntry(WorldbuildingTaxonomyCategory.REALM, "六品至五品（州郡官）", "知州、知府、郎中、御史等州郡主官与京堂属官", 2),
                WorldbuildingStarterEntry(WorldbuildingTaxonomyCategory.REALM, "四品至三品（监司侍从）", "转运使、侍郎、翰林学士、节度观察留后等", 3),
                WorldbuildingStarterEntry(WorldbuildingTaxonomyCategory.REALM, "二品至一品（宰执重臣）", "参知政事、枢密使、左右仆射、同中书门下平章事", 4)
            )
        ),
        WorldbuildingStarterTemplate(
            id = "xianxia_classic",
            genre = BookWorldbuildingGenre.XIANXIA,
            title = "经典修仙境界阶梯",
            subtitle = "炼气 → 筑基 → 金丹 → 元婴 → 化神 → 渡劫 → 大乘",
            entries = listOf(
                WorldbuildingStarterEntry(WorldbuildingTaxonomyCategory.REALM, "炼气期", "引气入体，开启修仙之路", 1),
                WorldbuildingStarterEntry(WorldbuildingTaxonomyCategory.REALM, "筑基期", "灵气液化筑就道基，可御剑飞行", 2),
                WorldbuildingStarterEntry(WorldbuildingTaxonomyCategory.REALM, "金丹期", "凝结金丹，宗门中坚战力", 3),
                WorldbuildingStarterEntry(WorldbuildingTaxonomyCategory.REALM, "元婴期", "碎丹成婴，肉身毁而元婴不灭", 4),
                WorldbuildingStarterEntry(WorldbuildingTaxonomyCategory.REALM, "化神期", "感悟天地法则，神识覆万里", 5)
            )
        ),
        WorldbuildingStarterTemplate(
            id = "scifi_sequence",
            genre = BookWorldbuildingGenre.SCIFI,
            title = "诡秘 / 序列途径模板",
            subtitle = "序列 9 → 序列 5 中序列 → 序列 4 半神 → 序列 0 真神",
            entries = listOf(
                WorldbuildingStarterEntry(WorldbuildingTaxonomyCategory.REALM, "序列 9 – 8（低序列）", "初具非凡特性，需防失控", 1),
                WorldbuildingStarterEntry(WorldbuildingTaxonomyCategory.REALM, "序列 7 – 5（中序列）", "战力质变，掌握核心非凡能力", 2),
                WorldbuildingStarterEntry(WorldbuildingTaxonomyCategory.REALM, "序列 4 – 3（半神半人）", "质变神话生物形态，圣者位格", 3),
                WorldbuildingStarterEntry(WorldbuildingTaxonomyCategory.REALM, "序列 0（真神）", "容纳唯一性，途径顶点", 4)
            )
        )
    )
}
