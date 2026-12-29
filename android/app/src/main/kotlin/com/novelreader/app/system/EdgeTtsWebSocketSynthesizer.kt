package com.novelreader.app.system

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Pure OkHttp WebSocket neural TTS synthesizer for Microsoft Edge Read-Aloud (`TtsEngineKind.EDGE_TTS`).
 * Produces real 24kHz mono MP3 audio bytes with zero extra dependencies and zero GMS.
 */
object EdgeTtsWebSocketSynthesizer {

    private const val TRUSTED_CLIENT_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
    private const val CHROMIUM_FULL_VERSION = "130.0.2849.68"
    private const val SEC_MS_GEC_VERSION = "1-$CHROMIUM_FULL_VERSION"
    private const val WIN_EPOCH_OFFSET_SECONDS = 11_644_473_600L

    private val RFC1123_GMT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'", Locale.US)
            .withZone(ZoneOffset.UTC)

    /**
     * Generates the 5-minute-quantized SHA-256 `Sec-MS-GEC` token required by Edge Read-Aloud WebSocket.
     */
    fun generateSecMsGec(epochSeconds: Long = Instant.now().epochSecond): String {
        var ticks = epochSeconds + WIN_EPOCH_OFFSET_SECONDS
        ticks -= (ticks % 300L)
        val windowsTicks = ticks * 10_000_000L
        val payload = "${windowsTicks}$TRUSTED_CLIENT_TOKEN"
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(StandardCharsets.US_ASCII))
        return digest.joinToString("") { "%02X".format(it) }
    }

    fun buildSsml(text: String, voiceId: String, rate: Float, pitch: Float): String {
        val safeVoice = voiceId.trim().ifBlank { "zh-CN-XiaoxiaoNeural" }
        val ratePercent = ((rate.coerceIn(0.5f, 2.5f) - 1.0f) * 100f).roundToInt()
        val rateStr = if (ratePercent >= 0) "+${ratePercent}%" else "${ratePercent}%"
        val pitchHz = ((pitch.coerceIn(0.5f, 2.0f) - 1.0f) * 50f).roundToInt()
        val pitchStr = if (pitchHz >= 0) "+${pitchHz}Hz" else "${pitchHz}Hz"
        val escaped = escapeXml(text.trim())
        return "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='zh-CN'>" +
            "<voice name='$safeVoice'>" +
            "<prosody pitch='$pitchStr' rate='$rateStr' volume='+0%'>$escaped</prosody>" +
            "</voice></speak>"
    }

    fun synthesizeMp3(
        client: OkHttpClient,
        text: String,
        voiceId: String,
        rate: Float,
        pitch: Float,
        timeoutSeconds: Long = 18L
    ): ByteArray? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        val connectionId = UUID.randomUUID().toString().replace("-", "")
        val requestId = UUID.randomUUID().toString().replace("-", "")
        val gec = generateSecMsGec()
        val wsUrl = "wss://speech.platform.bing.com/consumer/speech/synthesize/readaloud/edge/v1" +
            "?TrustedClientToken=$TRUSTED_CLIENT_TOKEN" +
            "&Sec-MS-GEC=$gec" +
            "&Sec-MS-GEC-Version=$SEC_MS_GEC_VERSION" +
            "&ConnectionId=$connectionId"

        val request = Request.Builder()
            .url(wsUrl)
            .header("Pragma", "no-cache")
            .header("Cache-Control", "no-cache")
            .header("Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$CHROMIUM_FULL_VERSION Safari/537.36 Edg/$CHROMIUM_FULL_VERSION")
            .build()

        val audioOut = ByteArrayOutputStream()
        val latch = CountDownLatch(1)
        var failed = false
        val timestamp = RFC1123_GMT.format(Instant.now())
        val ssml = buildSsml(trimmed, voiceId, rate, pitch)

        val ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val configMsg = "X-Timestamp:$timestamp\r\n" +
                    "Content-Type:application/json; charset=utf-8\r\n" +
                    "Path:speech.config\r\n\r\n" +
                    """{"context":{"synthesis":{"audio":{"metadataoptions":{"sentenceBoundaryEnabled":"false","wordBoundaryEnabled":"false"},"outputFormat":"audio-24khz-48kbitrate-mono-mp3"}}}}"""
                webSocket.send(configMsg)

                val ssmlMsg = "X-RequestId:$requestId\r\n" +
                    "Content-Type:application/ssml+xml\r\n" +
                    "X-Timestamp:${timestamp}Z\r\n" +
                    "Path:ssml\r\n\r\n" +
                    ssml
                webSocket.send(ssmlMsg)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text.contains("Path:turn.end")) {
                    webSocket.close(1000, "done")
                    latch.countDown()
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                val raw = bytes.toByteArray()
                if (raw.size < 2) return
                val headerLen = ((raw[0].toInt() and 0xFF) shl 8) or (raw[1].toInt() and 0xFF)
                val dataOffset = 2 + headerLen
                if (dataOffset < raw.size) {
                    synchronized(audioOut) {
                        audioOut.write(raw, dataOffset, raw.size - dataOffset)
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                failed = true
                latch.countDown()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                latch.countDown()
            }
        })

        val completed = latch.await(timeoutSeconds, TimeUnit.SECONDS)
        if (!completed) {
            ws.cancel()
            return null
        }
        val bytes = synchronized(audioOut) { audioOut.toByteArray() }
        return if (!failed && bytes.isNotEmpty()) bytes else null
    }

    private fun escapeXml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
