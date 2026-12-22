package com.novelreader.app.core.providers

import com.novelreader.app.core.model.BookSourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.charset.StandardCharsets

class LegadoBookSourceAndRuleEngineTest {

    private fun loadLegadoSampleFixture(): String {
        val candidates = listOf(
            File("../../../contracts/fixtures/legado-source-sample.json"),
            File("../../contracts/fixtures/legado-source-sample.json"),
            File("../contracts/fixtures/legado-source-sample.json"),
            File("contracts/fixtures/legado-source-sample.json")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate contracts/fixtures/legado-source-sample.json from cwd=${File(".").canonicalPath}")
        return file.readText(StandardCharsets.UTF_8)
    }

    @Test
    fun decodesGoldenLegadoFixtureWithLenientTypesAndLoginUi() {
        val sources = LegadoBookSource.decodeSources(loadLegadoSampleFixture())
        assertEquals(4, sources.size)

        val novel = sources[0]
        assertEquals("https://demo.example.com", novel.bookSourceUrl)
        assertEquals("示例文学源", novel.bookSourceName)
        assertEquals(0, novel.bookSourceType)
        assertEquals(BookSourceType.LEGADO_SOURCE, novel.preferredBookSourceType)
        assertTrue(novel.enabled)
        assertTrue(novel.enabledCookieJar)
        assertEquals(false, novel.ruleContent?.webView)
        assertEquals(2, novel.parsedExploreCategories.size)
        assertEquals("奇幻", novel.parsedExploreCategories[0].title)
        assertEquals("/explore/fantasy/{{page}}", novel.parsedExploreCategories[0].url)

        val loginItems = novel.parsedLoginUI
        assertEquals(3, loginItems.size)
        assertEquals("reader@example.com", loginItems[0].defaultValue)
        assertTrue(loginItems[1].isSelect)
        assertEquals(listOf("主线", "备用"), loginItems[1].chars)
        assertEquals(1.0, loginItems[2].style?.layout_flexGrow ?: 0.0, 0.001)

        val audio = sources[1]
        assertTrue(audio.isAudioSource)
        assertEquals(BookSourceType.LEGADO_AUDIO, audio.preferredBookSourceType)
        assertEquals(true, audio.ruleContent?.webView)

        val manga = sources[2]
        assertTrue(manga.isMangaSource)
        assertEquals(BookSourceType.LEGADO_MANGA, manga.preferredBookSourceType)

        val drama = sources[3]
        assertTrue(drama.isVideoSource)
        assertEquals(BookSourceType.LEGADO_VIDEO, drama.preferredBookSourceType)
        assertEquals(true, drama.ruleContent?.webView)
    }

    @Test
    fun evaluatesFixtureCssXPathAndRegexRulesAgainstHtml() {
        val sources = LegadoBookSource.decodeSources(loadLegadoSampleFixture())
        val novel = sources[0]
        val engine = LegadoRuleEngine(baseUrl = novel.bookSourceUrl, keyword = "诡秘", page = 2)

        assertEquals(
            "https://demo.example.com/search?q=诡秘&page=2",
            engine.buildRequestUrl(novel.searchUrl!!)
        )

        val searchHtml = """
            <div class="result-list">
              <div class="item">
                <a href="/book/1001">【完结】诡秘之主</a>
                <span class="author">作者：爱潜水的乌贼</span>
                <p class="intro">蒸汽与机械的浪潮中，谁能触及非凡？</p>
                <img src="/covers/1001.jpg"/>
              </div>
              <div class="item">
                <a href="/book/1002">【连载】宿命之环</a>
                <span class="author">作者：爱潜水的乌贼</span>
                <img data-src="/covers/1002_hd.jpg" src="/covers/placeholder.jpg"/>
              </div>
            </div>
        """.trimIndent()

        val searchRule = novel.ruleSearch!!
        val items = engine.evaluateList(searchRule.bookList, searchHtml)
        assertEquals(2, items.size)

        assertEquals("诡秘之主", engine.evaluateString(searchRule.name, items[0]))
        assertEquals("爱潜水的乌贼", engine.evaluateString(searchRule.author, items[0]))
        assertEquals("https://demo.example.com/book/1001", engine.evaluateString(searchRule.bookUrl, items[0], isUrl = true))
        assertEquals("https://demo.example.com/covers/1001.jpg", engine.evaluateString(searchRule.coverUrl, items[0], isUrl = true))

        // `||` fallback from ruleExplore.coverUrl (`img@data-src||img@src`)
        val exploreCoverRule = novel.ruleExplore!!.coverUrl
        assertEquals("https://demo.example.com/covers/1002_hd.jpg", engine.evaluateString(exploreCoverRule, items[1], isUrl = true))
        assertEquals("https://demo.example.com/covers/1001.jpg", engine.evaluateString(exploreCoverRule, items[0], isUrl = true))

        // XPath + replaceRegex from ruleContent
        val chapterHtml = """
            <html><body>
              <div id="content">
                <p>第一段正文。广告请访问某某网站结束</p>
                <p>第二段正文。</p>
              </div>
              <a class="next-page" href="/book/1001/2.html">下一页</a>
            </body></html>
        """.trimIndent()
        val contentRule = novel.ruleContent!!
        val rawBody = engine.evaluateString(contentRule.content, chapterHtml)
        val cleaned = engine.applyRegexDirectives(rawBody, contentRule.replaceRegex!!)
        assertEquals("第一段正文。\n第二段正文。", cleaned)
        assertEquals(
            "https://demo.example.com/book/1001/2.html",
            engine.evaluateString(contentRule.nextContentUrl, chapterHtml, isUrl = true)
        )
    }

    @Test
    fun evaluatesJsonPathCombinatorsAndTemplates() {
        val sources = LegadoBookSource.decodeSources(loadLegadoSampleFixture())
        val audio = sources[1]
        val engine = LegadoRuleEngine(baseUrl = audio.bookSourceUrl, keyword = "凡人")

        val jsonPayload = """
            {
              "data": {
                "items": [
                  { "id": "a1", "title": "凡人修仙传有声剧", "anchor": "桑梓", "cover": "/img/a1.jpg", "vip": false },
                  { "id": "a2", "title": "遮天有声剧", "anchor": "头陀渊", "cover": "/img/a2.jpg", "vip": true }
                ]
              }
            }
        """.trimIndent()

        val audioSearch = audio.ruleSearch!!
        val list = engine.evaluateList(audioSearch.bookList, jsonPayload)
        assertEquals(2, list.size)
        assertEquals("凡人修仙传有声剧", engine.evaluateString(audioSearch.name, list[0]))
        assertEquals("桑梓", engine.evaluateString(audioSearch.author, list[0]))

        // Filter expression & recursive descent
        val freeOnly = engine.evaluateList("$.data.items[?(@.vip==false)]", jsonPayload)
        assertEquals(1, freeOnly.size)
        assertEquals("a1", engine.evaluateString("$.id", freeOnly[0]))

        val allTitles = engine.evaluateList("$..title", jsonPayload)
        assertEquals(listOf("凡人修仙传有声剧", "遮天有声剧"), allTitles)

        // Combinators: `&&` and `%%`
        val html = "<ul class='a'><li>A1</li><li>A2</li></ul><ul class='b'><li>B1</li><li>B2</li></ul>"
        val combined = engine.evaluateString(".a li.0@text&&.b li.0@text", html)
        assertEquals("A1\nB1", combined)

        val interleaved = engine.evaluateList(".a li%%.b li", html)
        assertEquals(4, interleaved.size)
        assertTrue(interleaved[0].contains("A1"))
        assertTrue(interleaved[1].contains("B1"))
        assertTrue(interleaved[2].contains("A2"))
        assertTrue(interleaved[3].contains("B2"))

        // Template interpolation
        val tpl = engine.evaluateString("书名：{{$.title}} / 主播：{{$.anchor}}", list[0])
        assertEquals("书名：凡人修仙传有声剧 / 主播：桑梓", tpl)
    }
}
