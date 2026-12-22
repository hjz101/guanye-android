package com.novelreader.app.core.reader.tts

import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/**
 * Bit-exact Kotlin port of iOS `EdgeTTSDRM.swift` (`rany2/edge-tts` v2 DRM).
 * Generates `Sec-MS-GEC` (`<CS64_HEX>-<CUSTOM_SHA256_HEX>`), `MUID`, and WebSocket/voice URLs.
 */
@OptIn(ExperimentalUnsignedTypes::class)
object EdgeTtsDrm {
    const val BASE_URL = "speech.platform.bing.com/consumer/speech/synthesize/readaloud"
    const val TRUSTED_CLIENT_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
    const val CHROMIUM_FULL_VERSION = "143.0.3650.75"
    const val CHROMIUM_MAJOR_VERSION = "143"
    const val SEC_MS_GEC_VERSION = "2-$CHROMIUM_FULL_VERSION"

    private const val WIN_EPOCH = 11_644_473_600.0
    private const val S_TO_NS = 1e9

    private val skewLock = Any()
    @Volatile
    private var clockSkewSeconds: Double = 0.0

    private val secureRandom = SecureRandom()

    fun adjustClockSkew(serverDateHeader: String, nowSeconds: Double = System.currentTimeMillis() / 1000.0): Boolean {
        val formatter = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("GMT")
            isLenient = false
        }
        val parsed = runCatching { formatter.parse(serverDateHeader) }.getOrNull() ?: return false
        val serverSeconds = parsed.time / 1000.0
        synchronized(skewLock) {
            val currentClient = nowSeconds + clockSkewSeconds
            val correction = serverSeconds - currentClient
            if (!correction.isFinite() || abs(correction) <= 1.0) return false
            clockSkewSeconds += correction
            return true
        }
    }

    fun resetClockSkewForTesting() {
        synchronized(skewLock) {
            clockSkewSeconds = 0.0
        }
    }

    fun currentAdjustedTimestamp(): Double = synchronized(skewLock) {
        System.currentTimeMillis() / 1000.0 + clockSkewSeconds
    }

    fun generateMuid(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return bytes.toUpperHex()
    }

    fun buildWebSocketUrl(connectionId: String, unixTimestamp: Double? = null): String {
        val secMsGec = generateSecMsGecV2(unixTimestamp)
        return "wss://$BASE_URL/edge/v1?TrustedClientToken=$TRUSTED_CLIENT_TOKEN" +
            "&ConnectionId=$connectionId&Sec-MS-GEC=$secMsGec&Sec-MS-GEC-Version=$SEC_MS_GEC_VERSION"
    }

    fun buildVoicesListUrl(unixTimestamp: Double? = null): String {
        val secMsGec = generateSecMsGecV2(unixTimestamp)
        return "https://$BASE_URL/voices/list?trustedclienttoken=$TRUSTED_CLIENT_TOKEN" +
            "&Sec-MS-GEC=$secMsGec&Sec-MS-GEC-Version=$SEC_MS_GEC_VERSION"
    }

    fun userAgent(): String =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/$CHROMIUM_MAJOR_VERSION.0.0.0 Safari/537.36 Edg/$CHROMIUM_MAJOR_VERSION.0.0.0"

    /**
     * Generates the exact v2 `Sec-MS-GEC` token (`CS64-SHA256`) matching `EdgeTTSDRM.generateSecMSGECv2`.
     */
    fun generateSecMsGecV2(unixTimestamp: Double? = null): String {
        var ticks = unixTimestamp ?: currentAdjustedTimestamp()
        ticks += WIN_EPOCH
        ticks -= ticks % 300.0
        ticks *= S_TO_NS / 100.0
        val strToHash = String.format(Locale.US, "%.0f%s", ticks, TRUSTED_CLIENT_TOKEN)
        val data = strToHash.toByteArray(Charsets.UTF_8)
        val digest = sha256Digest(data)
        val (w0, w1) = cs64Digest(data, digest)

        val cs64Bytes = byteArrayOf(
            (w0 and 0xFFu).toByte(),
            ((w0 shr 8) and 0xFFu).toByte(),
            ((w0 shr 16) and 0xFFu).toByte(),
            ((w0 shr 24) and 0xFFu).toByte(),
            (w1 and 0xFFu).toByte(),
            ((w1 shr 8) and 0xFFu).toByte(),
            ((w1 shr 16) and 0xFFu).toByte(),
            ((w1 shr 24) and 0xFFu).toByte()
        )
        return "${cs64Bytes.toUpperHex()}-${digest.toUpperHex()}"
    }

    // MARK: - Custom v2 SHA-256 + CS64 Constants & Primitives

    private val sha256Initial = uintArrayOf(
        0x6A09E667u, 0xBB67AE85u, 0x3C6EF372u, 0xA54FF53Au,
        0x510E527Fu, 0x9B05688Cu, 0x1F83D9ABu, 0x5BE0CD19u
    )

    private val sha256State = uintArrayOf(
        0xFD9FBEA2u, 0x91243CE7u, 0xBE499094u, 0xCD2E1E0Au,
        0x6C006F49u, 0x04BD35ABu, 0xFEB0A7E4u, 0x03EFFBD2u
    )

    private val sha256Schedule = uintArrayOf(
        0xEB24BF9Eu, 0x1558691Fu, 0xA0C09EE2u, 0x0CFA32BAu,
        0xA622EE8Cu, 0xD1DD9491u, 0xC0DD25A0u, 0xF9E70AB6u,
        0xF0C31573u, 0x7058CE4Eu, 0x7188E606u, 0x00E5AB33u,
        0xD258B060u, 0x72766564u
    )

    private val sha256RoundConstants = uintArrayOf(
        0x428A2F98u, 0x71374491u, 0xB5C0FBCFu, 0xE9B5DBA5u, 0x3956C25Bu, 0x59F111F1u, 0x923F82A4u, 0xAB1C5ED5u,
        0xD807AA98u, 0x12835B01u, 0x243185BEu, 0x550C7DC3u, 0x72BE5D74u, 0x80DEB1FEu, 0x9BDC06A7u, 0xC19BF174u,
        0xE49B69C1u, 0xEFBE4786u, 0x0FC19DC6u, 0x240CA1CCu, 0x2DE92C6Fu, 0x4A7484AAu, 0x5CB0A9DCu, 0x76F988DAu,
        0x983E5152u, 0xA831C66Du, 0xB00327C8u, 0xBF597FC7u, 0xC6E00BF3u, 0xD5A79147u, 0x06CA6351u, 0x14292967u,
        0x27B70A85u, 0x2E1B2138u, 0x4D2C6DFCu, 0x53380D13u, 0x650A7354u, 0x766A0ABBu, 0x81C2C92Eu, 0x92722C85u,
        0xA2BFE8A1u, 0xA81A664Bu, 0xC24B8B70u, 0xC76C51A3u, 0xD192E819u, 0xD6990624u, 0xF40E3585u, 0x106AA070u,
        0x19A4C116u, 0x1E376C08u, 0x2748774Cu, 0x34B0BCB5u, 0x391C0CB3u, 0x4ED8AA4Au, 0x5B9CCA4Fu, 0x682E6FF3u,
        0x748F82EEu, 0x78A5636Fu, 0x84C87814u, 0x8CC70208u, 0x90BEFFFAu, 0xA4506CEBu, 0xBEF9A3F7u, 0xC67178F2u
    )

    private const val SHA256_ADJUSTMENT = 0xC9DC06A7u
    private const val SHA256_SIGMA0_ADJUSTMENT = 0x059C0B80u
    private const val SHA256_SIGMA1_ADJUSTMENT = 0x000B92C0u

    private val cs64Coefficients = arrayOf(
        0xE82E91B1u to 0xB32700D0u, 0x44DE24C6u to 0x88DFF51Du, 0x3BEB65BCu to 0x29514038u,
        0xC89C5933u to 0xB328CBDFu, 0x8D1EC211u to 0xD405B4D5u, 0x314EF5D5u to 0x26E55F3Cu,
        0xE92491B1u to 0x607801C6u, 0xF0A5B9D5u to 0x82B2C1FBu, 0x06064CF3u to 0xFA51A3DAu,
        0xDA79FA60u to 0x207CC464u, 0xBED20560u to 0x3C3C74F3u, 0x89F9C9F8u to 0xD2D14B61u,
        0x35FA38C6u to 0xBB04A2C1u, 0xCB49E3C6u to 0xC5626167u
    )

    private const val CS64_FACTOR = 0x82893933u
    private const val CS64_ADJUSTMENT0 = 0xF2F90B1Au
    private const val CS64_ADJUSTMENT1 = 0x0B1A0000u

    private fun rotr(x: UInt, n: Int): UInt = (x shr n) or (x shl (32 - n))
    private fun rol16(x: UInt): UInt = (x shl 16) or (x shr 16)
    private fun sigma0(x: UInt): UInt = rotr(x, 7) xor rotr(x, 18) xor (x shr 3)
    private fun sigma1(x: UInt): UInt = rotr(x, 17) xor rotr(x, 19) xor (x shr 10)

    private fun expandSchedule(words: UIntArray, from: Int) {
        for (i in from until 64) {
            val s1 = sigma1(words[i - 2])
            val s0 = sigma0(words[i - 15])
            words[i] = s1 + words[i - 7] + s0 + words[i - 16]
        }
    }

    private fun runSha256Rounds(state: UIntArray, words: UIntArray, firstRound: Int = 0): UIntArray {
        var a = state[0]
        var b = state[1]
        var c = state[2]
        var d = state[3]
        var e = state[4]
        var f = state[5]
        var g = state[6]
        var h = state[7]

        for (idx in firstRound until 64) {
            val k = if (firstRound == 14 && idx == 14) SHA256_ADJUSTMENT else sha256RoundConstants[idx]
            val s1 = rotr(e, 6) xor rotr(e, 11) xor rotr(e, 25)
            val ch = (e and f) xor (e.inv() and g)
            val t1 = h + s1 + ch + k + words[idx]
            val s0 = rotr(a, 2) xor rotr(a, 13) xor rotr(a, 22)
            val maj = (a and b) xor (a and c) xor (b and c)
            val t2 = s0 + maj

            h = g
            g = f
            f = e
            e = d + t1
            d = c
            c = b
            b = a
            a = t1 + t2
        }
        return uintArrayOf(a, b, c, d, e, f, g, h)
    }

    private fun sha256Init(data: ByteArray): UIntArray {
        val words = UIntArray(64)
        words[14] = (data[0].toUByte().toUInt() shl 16) or
            (data[1].toUByte().toUInt() shl 8) or
            data[2].toUByte().toUInt()
        words[15] = (data[3].toUByte().toUInt() shl 24) or
            (data[4].toUByte().toUInt() shl 16) or
            (data[5].toUByte().toUInt() shl 8) or
            data[6].toUByte().toUInt()

        for (index in 16 until 30) {
            var value = sha256Schedule[index - 16]
            if (index - 2 >= 14) {
                val s1 = sigma1(words[index - 2])
                value += if (index == 16) (s1 xor SHA256_SIGMA1_ADJUSTMENT) else s1
            }
            if (index - 7 >= 14) {
                value += words[index - 7]
            }
            if (index - 15 >= 14) {
                val s0 = sigma0(words[index - 15])
                value += if (index == 29) (s0 xor SHA256_SIGMA0_ADJUSTMENT) else s0
            }
            words[index] = value
        }

        words[30] = sigma1(words[28]) +
            words[23] +
            sigma0(words[15]) +
            words[14] +
            SHA256_ADJUSTMENT -
            sha256RoundConstants[14]
        expandSchedule(words, 31)

        val working = runSha256Rounds(sha256State, words, firstRound = 14)
        return UIntArray(8) { sha256Initial[it] + working[it] }
    }

    private fun sha256Digest(data: ByteArray): ByteArray {
        require(data.size >= 7)
        val totalLength = 57UL + data.size.toULong()
        val rem = (55 - (totalLength % 64UL).toInt() + 64) % 64
        val tailLen = data.size - 7
        val padded = ByteArray(tailLen + 1 + rem + 8)
        System.arraycopy(data, 7, padded, 0, tailLen)
        padded[tailLen] = 0x80.toByte()
        val bitLen = totalLength * 8UL
        val bitStart = tailLen + 1 + rem
        for (i in 0 until 8) {
            val shift = 56 - i * 8
            padded[bitStart + i] = ((bitLen shr shift) and 0xFFUL).toByte()
        }

        var state = sha256Init(data)
        var offset = 0
        while (offset < padded.size) {
            val words = UIntArray(64)
            for (i in 0 until 16) {
                val base = offset + i * 4
                words[i] = (padded[base].toUByte().toUInt() shl 24) or
                    (padded[base + 1].toUByte().toUInt() shl 16) or
                    (padded[base + 2].toUByte().toUInt() shl 8) or
                    padded[base + 3].toUByte().toUInt()
            }
            expandSchedule(words, 16)
            val working = runSha256Rounds(state, words)
            state = UIntArray(8) { state[it] + working[it] }
            offset += 64
        }

        val out = ByteArray(32)
        for (i in 0 until 8) {
            val w = state[i]
            out[i * 4] = ((w shr 24) and 0xFFu).toByte()
            out[i * 4 + 1] = ((w shr 16) and 0xFFu).toByte()
            out[i * 4 + 2] = ((w shr 8) and 0xFFu).toByte()
            out[i * 4 + 3] = (w and 0xFFu).toByte()
        }
        return out
    }

    private fun wordsLe4Even(data: ByteArray): List<UInt> {
        val padCount = (4 - (data.size % 4)) % 4
        val padded = if (padCount > 0) data + ByteArray(padCount) else data
        if (padded.isEmpty()) return emptyList()
        val words = ArrayList<UInt>(padded.size / 4 + 1)
        var i = 0
        while (i < padded.size) {
            val w = padded[i].toUByte().toUInt() or
                (padded[i + 1].toUByte().toUInt() shl 8) or
                (padded[i + 2].toUByte().toUInt() shl 16) or
                (padded[i + 3].toUByte().toUInt() shl 24)
            words.add(w)
            i += 4
        }
        if (words.size % 2 != 0) words.add(0u)
        return words
    }

    private fun cs64Digest(data: ByteArray, digest: ByteArray): Pair<UInt, UInt> {
        var keyA = digest[0].toUByte().toUInt() or
            (digest[1].toUByte().toUInt() shl 8) or
            (digest[2].toUByte().toUInt() shl 16) or
            (digest[3].toUByte().toUInt() shl 24)
        var keyB = digest[4].toUByte().toUInt() or
            (digest[5].toUByte().toUInt() shl 8) or
            (digest[6].toUByte().toUInt() shl 16) or
            (digest[7].toUByte().toUInt() shl 24)
        keyA = keyA or 1u
        keyB = keyB or 1u

        val factor0 = keyA * CS64_FACTOR
        val factor1 = keyB * CS64_FACTOR

        val terms = ArrayList<UInt>(cs64Coefficients.size + data.size / 4 + 4)
        val offsets = ArrayList<UInt>(cs64Coefficients.size + data.size / 4 + 4)
        cs64Coefficients.forEachIndexed { idx, (c0, c1) ->
            terms.add(c0 * if (idx % 2 == 0) factor0 else factor1)
            offsets.add(c1)
        }

        val prefixed = ByteArray(data.size + 1)
        System.arraycopy(data, 0, prefixed, 1, data.size)

        wordsLe4Even(prefixed).forEachIndexed { idx, word ->
            var term = word * if (idx % 2 == 0) keyA else keyB
            var offset = rol16(word) * if (idx % 2 == 0) 0xEF0569FBu else 0xC31713DBu
            if (idx == 0) {
                term += CS64_ADJUSTMENT0 * factor0
                offset += CS64_ADJUSTMENT1
            }
            terms.add(term)
            offsets.add(offset)
        }

        var swapAcc = 0u
        var swapLast = 0u
        var state = 0u
        var acc = 0u

        var idx = 0
        while (idx < terms.size) {
            val x = terms[idx]
            val y = terms[idx + 1]

            var t = rol16(offsets[idx] + x)
            var q = t * 0x76F50F34u
            swapAcc += rol16(q) * 0xC3EFEA97u + q

            t = rol16(offsets[idx + 1] + y)
            q = t * 0x1881CE3Cu
            swapLast = rol16(q) * 0x35BD1EC9u + q
            swapAcc += swapLast

            state = state * keyA + x
            state = rol16(state) * 0xCF98B111u
            state = rol16(state) * 0x87085B9Fu
            state = rol16(state) * 0x12CEB96Du
            state = rol16(state) * 0x257E1D83u
            acc += state

            t = state * keyB + y
            t = rol16(t) * 0xA27416F5u
            t = rol16(t) * 0xD38396FFu
            state = rol16(rol16(t) * 0x7C932B89u) * 0xBFA49F69u
            acc += state

            idx += 2
        }
        return (swapLast xor state) to (swapAcc xor acc)
    }

    private fun ByteArray.toUpperHex(): String {
        val chars = "0123456789ABCDEF"
        val sb = StringBuilder(size * 2)
        for (b in this) {
            val v = b.toInt() and 0xFF
            sb.append(chars[v ushr 4])
            sb.append(chars[v and 0x0F])
        }
        return sb.toString()
    }
}
