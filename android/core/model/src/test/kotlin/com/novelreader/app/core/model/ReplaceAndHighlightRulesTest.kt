package com.novelreader.app.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplaceAndHighlightRulesTest {

    @Test
    fun `ReplaceRuleEngine applies regex and literal rules with scope and span tracking`() {
        val rules = listOf(
            ReplaceRuleSnapshot(
                name = "去广告",
                pattern = "\\[广告\\]",
                replacement = "",
                isRegex = true,
                isEnabled = true,
                scope = ""
            ),
            ReplaceRuleSnapshot(
                name = "单书生效",
                pattern = "张三",
                replacement = "克莱恩",
                isRegex = false,
                isEnabled = true,
                scope = "诡秘之主, 宿命之环"
            ),
            ReplaceRuleSnapshot(
                name = "不匹配书名",
                pattern = "克莱恩",
                replacement = "路人",
                isRegex = false,
                isEnabled = true,
                scope = "别的书"
            )
        )

        val source = "[广告]你好张三，欢迎来到灰雾之上。"
        val anchorSpan = ReplaceRuleEngine.TextSpan(start = source.indexOf("灰雾之上"), length = 4)
        val tracked = ReplaceRuleEngine.apply(rules, source, bookTitle = "诡秘之主", tracking = listOf(anchorSpan))

        assertEquals("你好克莱恩，欢迎来到灰雾之上。", tracked.text)
        val mapped = tracked.ranges.single()
        assertFalse(mapped.wasReplaced)
        assertEquals(
            "灰雾之上",
            tracked.text.substring(mapped.range.start, mapped.range.end)
        )
    }

    @Test
    fun `HighlightRule matches multi-keyword literal and regex patterns`() {
        val keywordRule = HighlightRule(
            name = "人名",
            pattern = "克莱恩、奥黛丽|阿尔杰",
            isRegex = false,
            style = HighlightRuleStyle.LIQUID_GLASS_PILL
        )
        val text = "克莱恩看着奥黛丽和阿尔杰点了点头。"
        val hits = keywordRule.matchRanges(text).map { text.substring(it) }
        assertEquals(listOf("克莱恩", "奥黛丽", "阿尔杰"), hits)

        val scoped = keywordRule.copy(scope = "诡秘")
        assertTrue(scoped.appliesToBookTitle("诡秘之主"))
        assertFalse(scoped.appliesToBookTitle("道诡异仙"))
    }
}
