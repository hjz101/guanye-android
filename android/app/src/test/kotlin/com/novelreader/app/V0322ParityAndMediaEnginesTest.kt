package com.novelreader.app

import android.graphics.Bitmap
import android.graphics.Color
import com.novelreader.app.core.model.BookSourceType
import com.novelreader.app.core.providers.ExploreCategory
import com.novelreader.app.core.providers.SearchBookResult
import com.novelreader.app.core.reader.media.MangaJmUnscrambler
import com.novelreader.app.core.reader.tts.AmbientMixerState
import com.novelreader.app.core.reader.tts.AmbientSoundTrackKind
import com.novelreader.app.core.reader.tts.AmbientTrackState
import com.novelreader.app.core.reader.tts.TtsEngineConfig
import com.novelreader.app.core.reader.tts.TtsEngineKind
import com.novelreader.app.core.reader.tts.TtsPlaybackController
import com.novelreader.app.core.reader.tts.TtsPlaybackStatus
import com.novelreader.app.core.uiglass.RootTab
import com.novelreader.app.feature.discover.DiscoverExploreHelper
import com.novelreader.app.system.AndroidAmbientSoundEngine
import com.novelreader.app.system.AndroidTtsSpeechDriver
import com.novelreader.app.system.EdgeTtsWebSocketSynthesizer
import com.novelreader.app.system.ProceduralAmbientMixerDsp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V0322ParityAndMediaEnginesTest {

    @Test
    fun `DiscoverExploreHelper preserves personal bookshelf endpoints and deduplicates paginated feeds`() {
        // Real personal bookshelf endpoints must NOT be filtered out (iOS 20ea6ce)
        assertFalse(
            DiscoverExploreHelper.isSettingsActionCategory(
                ExploreCategory("番茄个人中心", "https://fanqie.example/bookshelf?page={{page}}")
            )
        )
        assertFalse(
            DiscoverExploreHelper.isSettingsActionCategory(
                ExploreCategory("大灰狼个人中心", "{{baseUrl}}/get_book_shelf?p={{page}}")
            )
        )
        // Pure JS/settings/login actions ARE filtered
        assertTrue(
            DiscoverExploreHelper.isSettingsActionCategory(
                ExploreCategory("个人中心", "@js:java.longToast('请先登录')")
            )
        )
        assertTrue(
            DiscoverExploreHelper.isSettingsActionCategory(
                ExploreCategory("登录账号", "https://site.example/login")
            )
        )

        val b1 = SearchBookResult(
            id = "src::1",
            title = "书1",
            author = "作者",
            sourceType = BookSourceType.LEGADO_SOURCE,
            sourceIdentifier = "src",
            sourceName = "测试书源",
            bookUrl = "https://example.com/1"
        )
        val b2 = b1.copy(id = "src::2", title = "书2", bookUrl = "https://example.com/2")
        val page1 = DiscoverExploreHelper.mergeUniqueBooks(emptyList(), listOf(b1, b1))
        assertEquals(1, page1.merged.size)
        assertEquals(1, page1.addedCount)

        val dupPage = DiscoverExploreHelper.mergeUniqueBooks(page1.merged, listOf(b1))
        assertEquals(1, dupPage.merged.size)
        assertEquals(0, dupPage.addedCount)

        val page2 = DiscoverExploreHelper.mergeUniqueBooks(page1.merged, listOf(b1, b2))
        assertEquals(2, page2.merged.size)
        assertEquals(1, page2.addedCount)
    }

    @Test
    fun `RootTab transitionDirection matches iOS horizontal glide order`() {
        assertEquals(1f, RootTab.transitionDirection(RootTab.BOOKSHELF, RootTab.DISCOVER))
        assertEquals(-1f, RootTab.transitionDirection(RootTab.SETTINGS, RootTab.JOURNAL))
        assertEquals(1f, RootTab.transitionDirection(RootTab.SETTINGS, RootTab.SEARCH))
        assertEquals(0f, RootTab.transitionDirection(RootTab.DISCOVER, RootTab.DISCOVER))
    }

    @Test
    fun `EdgeTtsWebSocketSynthesizer generates 64-hex Sec-MS-GEC token and escapes SSML`() {
        val token1 = EdgeTtsWebSocketSynthesizer.generateSecMsGec(1_700_000_100L)
        val token2 = EdgeTtsWebSocketSynthesizer.generateSecMsGec(1_700_000_250L)
        assertEquals(64, token1.length)
        assertTrue(token1.all { it in '0'..'9' || it in 'A'..'F' })
        // Same 5-minute window produces identical quantized token
        assertEquals(token1, token2)

        val ssml = EdgeTtsWebSocketSynthesizer.buildSsml(
            text = "A < B & C > \"D\"",
            voiceId = "zh-CN-XiaoxiaoNeural",
            rate = 1.25f,
            pitch = 1.1f
        )
        assertTrue(ssml.contains("zh-CN-XiaoxiaoNeural"))
        assertTrue(ssml.contains("rate='+25%'"))
        assertTrue(ssml.contains("A &lt; B &amp; C &gt; &quot;D&quot;"))
    }

    @Test
    fun `ProceduralAmbientMixerDsp renders non-zero PCM when enabled and silence when muted`() {
        val dsp = ProceduralAmbientMixerDsp()
        val silentBuf = ShortArray(512)
        dsp.fillPcm16(silentBuf, AmbientMixerState())
        assertTrue(silentBuf.all { it == 0.toShort() })

        val activeState = AmbientMixerState(
            tracks = AmbientSoundTrackKind.entries.map {
                AmbientTrackState(it, enabled = it == AmbientSoundTrackKind.NIGHT_RAIN || it == AmbientSoundTrackKind.OCEAN_WAVE, volume = 0.6f)
            }
        )
        val activeBuf = ShortArray(512)
        dsp.fillPcm16(activeBuf, activeState)
        assertTrue("Expected audible non-zero PCM samples", activeBuf.any { it != 0.toShort() })
        assertNotEquals(activeBuf[10], activeBuf[200])
    }

    @Test
    fun `MangaJmUnscrambler unscrambleBitmap restores reversed vertical strips pixel-for-pixel`() {
        // Construct a 4x40 image with 4 horizontal colored bands in reversed order
        val colors = intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
        val scrambled = Bitmap.createBitmap(4, 40, Bitmap.Config.ARGB_8888)
        for (band in 0 until 4) {
            val yStart = band * 10
            for (y in yStart until yStart + 10) {
                for (x in 0 until 4) {
                    scrambled.setPixel(x, y, colors[3 - band])
                }
            }
        }
        val restored = MangaJmUnscrambler.unscrambleBitmap(scrambled, stripCount = 4)
        assertEquals(Color.RED, restored.getPixel(0, 5))
        assertEquals(Color.GREEN, restored.getPixel(0, 15))
        assertEquals(Color.BLUE, restored.getPixel(0, 25))
        assertEquals(Color.YELLOW, restored.getPixel(0, 35))
        scrambled.recycle()
        restored.recycle()
    }

    @Test
    fun `OpenAI speech request injects Bearer key, LIKE escapes wildcards, and sleep timer pauses at zero`() {
        val req = AndroidTtsSpeechDriver.buildOpenAiSpeechRequest(
            text = "你好观页",
            rate = 1.2f,
            config = TtsEngineConfig(
                activeEngine = TtsEngineKind.OPENAI_COMPAT,
                openAiBaseUrl = "https://tts.example/v1",
                openAiApiKey = "sk-test-123"
            )
        )
        assertEquals("Bearer sk-test-123", req.header("Authorization"))
        assertEquals("https://tts.example/v1/audio/speech", req.url.toString())

        assertEquals("100\\%\\_a\\\\b", escapeSqlLike("100%_a\\b"))

        val controller = TtsPlaybackController()
        controller.loadChapter("b1", "测试书", 0, "第一章", "第一段正文", autoPlay = true)
        controller.setSleepTimerMinutes(1)
        assertEquals(TtsPlaybackStatus.PLAYING, controller.state.value.status)
        controller.tickSleepTimerSeconds(60)
        assertEquals(TtsPlaybackStatus.PAUSED, controller.state.value.status)

        val engine = AndroidAmbientSoundEngine()
        val s0 = engine.currentSessionId
        engine.stop()
        assertTrue(engine.currentSessionId > s0)
    }
}
