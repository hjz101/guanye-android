package com.novelreader.app.core.providers

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.math.abs

// MARK: - Bilingual Translation Models (Zero GMS / Zero ML Kit)

enum class BilingualDisplayMode(val displayName: String) {
    OFF("原文"),
    BILINGUAL("双语对照"),
    TRANSLATED_ONLY("仅看译文");

    val nextMode: BilingualDisplayMode
        get() = when (this) {
            OFF -> BILINGUAL
            BILINGUAL -> TRANSLATED_ONLY
            TRANSLATED_ONLY -> OFF
        }
}

enum class BilingualTargetLanguage(
    val code: String,
    val displayName: String,
    val promptName: String
) {
    SIMPLIFIED_CHINESE("zh-Hans", "简体中文", "Simplified Chinese (简体中文)"),
    ENGLISH("en", "English", "natural idiomatic English"),
    JAPANESE("ja", "日本語", "natural Japanese (日本語)");

    companion object {
        fun fromCode(code: String?): BilingualTargetLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: SIMPLIFIED_CHINESE
    }
}

data class BilingualTranslatorConfig(
    val endpointUrl: String,
    val apiKey: String = "",
    val model: String = "gpt-4o-mini",
    val customHeaders: Map<String, String> = emptyMap(),
    val timeoutMs: Long = 30_000L
) {
    val isConfigured: Boolean
        get() = endpointUrl.trim().startsWith("http://", ignoreCase = true) ||
            endpointUrl.trim().startsWith("https://", ignoreCase = true)
}

interface BilingualTranslator {
    suspend fun translateParagraphs(
        paragraphs: Map<Int, String>,
        targetLanguage: BilingualTargetLanguage,
        bookId: String? = null,
        chapterHash: String? = null
    ): Map<Int, String>

    suspend fun translateText(
        text: String,
        targetLanguage: BilingualTargetLanguage
    ): String {
        val mapped = translateParagraphs(mapOf(0 to text), targetLanguage)
        return mapped[0].orEmpty()
    }
}

@Serializable
data class BilingualCacheRecord(
    val chapterHash: String,
    val targetLanguage: String,
    val translations: Map<Int, String>,
    val updatedAtMs: Long
)

/** SHA-256 disk cache matching iOS `ChapterBilingualDiskCache`. */
class BilingualDiskCache(private val rootDir: File) {
    fun load(bookId: String, chapterHash: String, targetLanguage: BilingualTargetLanguage): Map<Int, String>? {
        val file = cacheFile(bookId, chapterHash, targetLanguage)
        if (!file.exists()) return null
        val record = runCatching {
            LegadoBookSource.legadoJson.decodeFromString(BilingualCacheRecord.serializer(), file.readText())
        }.getOrNull() ?: return null
        return record.translations.takeIf { record.chapterHash == chapterHash && it.isNotEmpty() }
    }

    fun save(
        bookId: String,
        chapterHash: String,
        targetLanguage: BilingualTargetLanguage,
        translations: Map<Int, String>
    ) {
        if (translations.isEmpty()) return
        val file = cacheFile(bookId, chapterHash, targetLanguage)
        file.parentFile?.mkdirs()
        val record = BilingualCacheRecord(
            chapterHash = chapterHash,
            targetLanguage = targetLanguage.code,
            translations = translations,
            updatedAtMs = System.currentTimeMillis()
        )
        runCatching {
            file.writeText(LegadoBookSource.legadoJson.encodeToString(record))
        }
    }

    fun clearBook(bookId: String) {
        File(rootDir, sanitizePathSegment(bookId)).deleteRecursively()
    }

    fun clearAll() {
        rootDir.deleteRecursively()
    }

    private fun cacheFile(bookId: String, chapterHash: String, lang: BilingualTargetLanguage): File {
        val safeHash = chapterHash.filter { it.isLetterOrDigit() }.ifEmpty { sha256Hex(chapterHash) }
        val safeLang = lang.code.filter { it.isLetterOrDigit() || it == '-' }
        return File(File(rootDir, sanitizePathSegment(bookId)), "${safeHash}_${safeLang}.json")
    }

    companion object {
        fun sha256Hex(text: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        private fun sanitizePathSegment(raw: String): String =
            raw.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.ifEmpty { "default" }
    }
}

/**
 * GMS-free OpenAI-compatible (and custom HTTP) sentence-aligned bilingual translator with disk caching.
 */
class OpenAiCompatibleTranslator(
    private val config: BilingualTranslatorConfig,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
    private val diskCache: BilingualDiskCache? = null,
    private val batchSize: Int = 10
) : BilingualTranslator {

    override suspend fun translateParagraphs(
        paragraphs: Map<Int, String>,
        targetLanguage: BilingualTargetLanguage,
        bookId: String?,
        chapterHash: String?
    ): Map<Int, String> = withContext(Dispatchers.IO) {
        if (paragraphs.isEmpty()) return@withContext emptyMap()
        if (!config.isConfigured) {
            throw BookProviderException.NotConfigured("请先在「设置 → 翻译与 OCR」配置翻译接口地址")
        }

        val resolvedHash = chapterHash ?: BilingualDiskCache.sha256Hex(
            paragraphs.toSortedMap().entries.joinToString("\n") { "${it.key}:${it.value}" }
        )
        if (diskCache != null && !bookId.isNullOrBlank()) {
            val cached = diskCache.load(bookId, resolvedHash, targetLanguage)
            if (cached != null && paragraphs.keys.all { cached.containsKey(it) }) {
                return@withContext cached
            }
        }

        val merged = LinkedHashMap<Int, String>()
        val entries = paragraphs.toSortedMap().entries.toList()
        val safeBatch = batchSize.coerceIn(1, 30)

        for (chunk in entries.chunked(safeBatch)) {
            val payloadObj = buildJsonObject {
                put("model", config.model)
                put("temperature", 0.2)
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "system")
                        put(
                            "content",
                            "You are a literary translator. Translate each numbered paragraph into ${targetLanguage.promptName}. " +
                                "Return ONLY valid JSON of the form {\"translations\":{\"0\":\"...\"}} matching every input key."
                        )
                    })
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", buildJsonObject {
                            put("targetLanguage", targetLanguage.code)
                            put("paragraphs", buildJsonObject {
                                for ((idx, text) in chunk) {
                                    put(idx.toString(), text)
                                }
                            })
                        }.toString())
                    })
                })
            }

            val reqBuilder = Request.Builder()
                .url(config.endpointUrl.trim())
                .post(payloadObj.toString().toRequestBody(JSON_MEDIA_TYPE))
                .header("Content-Type", "application/json")
            if (config.apiKey.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer ${config.apiKey.trim()}")
            }
            for ((k, v) in config.customHeaders) {
                reqBuilder.header(k, v)
            }

            val rawResponse = httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw BookProviderException.NetworkError("翻译请求失败（HTTP ${resp.code}）")
                }
                resp.body?.string().orEmpty()
            }

            val parsed = parseTranslatorResponse(rawResponse)
            merged.putAll(parsed)
        }

        if (diskCache != null && !bookId.isNullOrBlank() && merged.isNotEmpty()) {
            diskCache.save(bookId, resolvedHash, targetLanguage, merged)
        }
        merged
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /**
         * Parses either OpenAI `choices[0].message.content` JSON or direct `{"translations": {...}}`
         * custom HTTP translator JSON, stripping optional markdown code fences cleanly.
         */
        fun parseTranslatorResponse(raw: String): Map<Int, String> {
            val root = runCatching { LegadoBookSource.legadoJson.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            if (root != null) {
                // Direct `{"translations": {"0": "..."}}`
                (root["translations"] as? JsonObject)?.let { return decodeIndexMap(it) }
                // OpenAI `choices[0].message.content`
                val content = ((root["choices"] as? JsonArray)
                    ?.firstOrNull() as? JsonObject)
                    ?.let { it["message"] as? JsonObject }
                    ?.let { (it["content"] as? JsonPrimitive)?.contentOrNull }
                if (!content.isNullOrBlank()) {
                    return parseTranslationBatchJson(content)
                }
            }
            return parseTranslationBatchJson(raw)
        }

        fun parseTranslationBatchJson(raw: String): Map<Int, String> {
            var cleaned = raw.trim()
            if (cleaned.startsWith("```")) {
                val lines = cleaned.lines()
                val dropLast = if (lines.lastOrNull()?.trim()?.startsWith("```") == true) 1 else 0
                cleaned = lines.drop(1).dropLast(dropLast).joinToString("\n").trim()
            }
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) return emptyMap()
            val slice = cleaned.substring(start, end + 1)
            val obj = runCatching { LegadoBookSource.legadoJson.parseToJsonElement(slice) as? JsonObject }
                .getOrNull() ?: return emptyMap()
            val mapObj = (obj["translations"] as? JsonObject) ?: obj
            return decodeIndexMap(mapObj)
        }

        private fun decodeIndexMap(obj: JsonObject): Map<Int, String> {
            val result = LinkedHashMap<Int, String>()
            for ((k, v) in obj) {
                val idx = k.toIntOrNull() ?: continue
                val text = (v as? JsonPrimitive)?.contentOrNull?.trim() ?: continue
                if (text.isNotEmpty()) result[idx] = text
            }
            return result
        }
    }
}

// MARK: - GMS-Free OCR & Manga Speech Bubble Translation Pipeline

@Serializable
data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    fun expanded(dx: Float, dy: Float): NormalizedRect = NormalizedRect(
        left = left - dx,
        top = top - dy,
        right = right + dx,
        bottom = bottom + dy
    )

    fun intersects(other: NormalizedRect): Boolean =
        left < other.right && right > other.left && top < other.bottom && bottom > other.top

    fun union(other: NormalizedRect): NormalizedRect = NormalizedRect(
        left = minOf(left, other.left),
        top = minOf(top, other.top),
        right = maxOf(right, other.right),
        bottom = maxOf(bottom, other.bottom)
    )

    fun clamped(): NormalizedRect = NormalizedRect(
        left = left.coerceIn(0f, 1f),
        top = top.coerceIn(0f, 1f),
        right = right.coerceIn(0f, 1f),
        bottom = bottom.coerceIn(0f, 1f)
    )
}

@Serializable
data class OcrTextRegion(
    val text: String,
    val boundingBox: NormalizedRect,
    val confidence: Float = 1.0f
)

@Serializable
data class TranslatedBubbleOverlay(
    val id: String,
    val boundingBox: NormalizedRect,
    val sourceText: String,
    val translatedText: String
)

enum class OcrProviderMode(val displayName: String) {
    LOCAL_ONNX("本地 ONNX 模型"),
    VISION_AI_API("视觉 AI API"),
    DISABLED("关闭")
}

/** Zero-GMS / zero-ML-Kit OCR contract. */
interface GmsFreeOcrEngine {
    val mode: OcrProviderMode
    val isAvailable: Boolean
    suspend fun recognizeTextRegions(imageBytes: ByteArray): List<OcrTextRegion>
}

/**
 * Vision AI API OCR fallback using user-configured OpenAI-compatible multimodal endpoint (zero GMS).
 */
class AiVisionOcrEngine(
    private val config: BilingualTranslatorConfig,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()
) : GmsFreeOcrEngine {
    override val mode: OcrProviderMode = OcrProviderMode.VISION_AI_API
    override val isAvailable: Boolean get() = config.isConfigured

    override suspend fun recognizeTextRegions(imageBytes: ByteArray): List<OcrTextRegion> =
        withContext(Dispatchers.IO) {
            if (!isAvailable || imageBytes.isEmpty()) return@withContext emptyList()
            val base64 = Base64.getEncoder().encodeToString(imageBytes)
            val dataUrl = "data:image/jpeg;base64,$base64"

            val bodyJson = buildJsonObject {
                put("model", config.model)
                put("temperature", 0.0)
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", buildJsonArray {
                            add(buildJsonObject {
                                put("type", "text")
                                put(
                                    "text",
                                    "Detect all manga speech bubble text regions. Return ONLY valid JSON: " +
                                        "{\"regions\":[{\"text\":\"...\",\"box\":[left,top,right,bottom]}]} " +
                                        "with normalized [0,1] coordinates."
                                )
                            })
                            add(buildJsonObject {
                                put("type", "image_url")
                                put("image_url", buildJsonObject { put("url", dataUrl) })
                            })
                        })
                    })
                })
            }

            val req = Request.Builder()
                .url(config.endpointUrl.trim())
                .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .apply {
                    if (config.apiKey.isNotBlank()) header("Authorization", "Bearer ${config.apiKey.trim()}")
                    for ((k, v) in config.customHeaders) header(k, v)
                }
                .build()

            val raw = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw BookProviderException.NetworkError("视觉 OCR 请求失败（HTTP ${resp.code}）")
                }
                resp.body?.string().orEmpty()
            }
            parseRegionsResponse(raw)
        }

    companion object {
        fun parseRegionsResponse(raw: String): List<OcrTextRegion> {
            val root = runCatching { LegadoBookSource.legadoJson.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            val innerText = if (root != null && root["regions"] == null) {
                ((root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject)
                    ?.let { it["message"] as? JsonObject }
                    ?.let { (it["content"] as? JsonPrimitive)?.contentOrNull }
                    ?: raw
            } else {
                raw
            }
            val start = innerText.indexOf('{')
            val end = innerText.lastIndexOf('}')
            if (start < 0 || end <= start) return emptyList()
            val obj = runCatching {
                LegadoBookSource.legadoJson.parseToJsonElement(innerText.substring(start, end + 1)) as? JsonObject
            }.getOrNull() ?: return emptyList()
            val regions = obj["regions"] as? JsonArray ?: return emptyList()
            return regions.mapNotNull { elem ->
                val item = elem as? JsonObject ?: return@mapNotNull null
                val text = (item["text"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                val box = item["box"] as? JsonArray ?: return@mapNotNull null
                if (text.isEmpty() || box.size < 4) return@mapNotNull null
                val left = (box[0] as? JsonPrimitive)?.floatOrNull ?: return@mapNotNull null
                val top = (box[1] as? JsonPrimitive)?.floatOrNull ?: return@mapNotNull null
                val right = (box[2] as? JsonPrimitive)?.floatOrNull ?: return@mapNotNull null
                val bottom = (box[3] as? JsonPrimitive)?.floatOrNull ?: return@mapNotNull null
                val confidence = (item["confidence"] as? JsonPrimitive)?.floatOrNull ?: 1.0f
                OcrTextRegion(
                    text = text,
                    boundingBox = NormalizedRect(left, top, right, bottom).clamped(),
                    confidence = confidence
                )
            }
        }
    }
}

/**
 * Local ONNX OCR hook for optional user-installed RapidOCR / PaddleOCR `.onnx` model files.
 * Zero heavy model weights are bundled in the APK.
 */
class OnnxOcrEngineStub(
    val modelDirectory: File? = null,
    private val runtimeDelegate: (suspend (ByteArray, List<File>) -> List<OcrTextRegion>)? = null
) : GmsFreeOcrEngine {
    override val mode: OcrProviderMode = OcrProviderMode.LOCAL_ONNX

    fun installedModelFiles(): List<File> =
        modelDirectory
            ?.takeIf { it.exists() && it.isDirectory }
            ?.listFiles { file -> file.isFile && file.extension.equals("onnx", ignoreCase = true) }
            ?.sortedBy { it.name }
            .orEmpty()

    override val isAvailable: Boolean
        get() = installedModelFiles().isNotEmpty() && runtimeDelegate != null

    override suspend fun recognizeTextRegions(imageBytes: ByteArray): List<OcrTextRegion> {
        val models = installedModelFiles()
        val delegate = runtimeDelegate
        if (models.isEmpty() || delegate == null) return emptyList()
        return delegate(imageBytes, models)
    }
}

/**
 * Deterministic Union-Find spatial bubble clusterer matching iOS `MangaBubbleClusterer`.
 */
object MangaBubbleClusterer {
    fun cluster(regions: List<OcrTextRegion>): List<OcrTextRegion> {
        val valid = regions
            .map { it.copy(text = it.text.trim()) }
            .filter { it.text.isNotEmpty() && it.boundingBox.width > 0.004f && it.boundingBox.height > 0.004f }
        if (valid.isEmpty()) return emptyList()

        val parent = IntArray(valid.size) { it }
        fun find(i: Int): Int {
            var x = i
            while (parent[x] != x) {
                parent[x] = parent[parent[x]]
                x = parent[x]
            }
            return x
        }
        fun unite(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[rb] = ra
        }

        for (i in valid.indices) {
            val ri = valid[i].boundingBox
            val padI = maxOf(minOf(ri.width, ri.height) * 1.4f, 0.03f)
            val expI = ri.expanded(padI * 0.65f, padI * 0.65f)
            for (j in (i + 1) until valid.size) {
                val rj = valid[j].boundingBox
                val padJ = maxOf(minOf(rj.width, rj.height) * 1.4f, 0.03f)
                val expJ = rj.expanded(padJ * 0.65f, padJ * 0.65f)
                if (expI.intersects(expJ)) unite(i, j)
            }
        }

        val groups = LinkedHashMap<Int, MutableList<OcrTextRegion>>()
        for (i in valid.indices) {
            groups.getOrPut(find(i)) { mutableListOf() }.add(valid[i])
        }

        val bubbles = mutableListOf<OcrTextRegion>()
        for (group in groups.values) {
            var unionBox = group[0].boundingBox
            var verticalCount = 0
            for (item in group) {
                unionBox = unionBox.union(item.boundingBox)
                if (item.boundingBox.height > item.boundingBox.width * 1.35f) verticalCount++
            }
            val isVertical = verticalCount > group.size / 2
            val ordered = group.sortedWith { a, b ->
                if (isVertical) {
                    if (abs(a.boundingBox.centerX - b.boundingBox.centerX) > 0.015f) {
                        b.boundingBox.centerX.compareTo(a.boundingBox.centerX)
                    } else {
                        a.boundingBox.top.compareTo(b.boundingBox.top)
                    }
                } else {
                    if (abs(a.boundingBox.centerY - b.boundingBox.centerY) > 0.015f) {
                        a.boundingBox.top.compareTo(b.boundingBox.top)
                    } else {
                        a.boundingBox.left.compareTo(b.boundingBox.left)
                    }
                }
            }
            val separator = if (isVertical) "" else " "
            val mergedText = ordered.joinToString(separator) { it.text }
            val avgConf = ordered.map { it.confidence }.average().toFloat()
            bubbles.add(OcrTextRegion(mergedText, unionBox.clamped(), avgConf))
        }

        // Order bubbles top-to-bottom, right-to-left for natural manga flow
        return bubbles.sortedWith { a, b ->
            if (abs(a.boundingBox.top - b.boundingBox.top) > 0.08f) {
                a.boundingBox.top.compareTo(b.boundingBox.top)
            } else {
                b.boundingBox.right.compareTo(a.boundingBox.right)
            }
        }
    }
}

/**
 * End-to-end GMS-free manga speech bubble translation pipeline:
 * Disk cache check -> [GmsFreeOcrEngine] -> [MangaBubbleClusterer] -> [BilingualTranslator] -> overlays.
 */
class MangaBubbleTranslationPipeline(
    private val ocrEngine: GmsFreeOcrEngine,
    private val translator: BilingualTranslator,
    private val cacheDir: File? = null
) {
    suspend fun translatePage(
        imageBytes: ByteArray,
        imageKey: String,
        targetLanguage: BilingualTargetLanguage
    ): List<TranslatedBubbleOverlay> {
        val cacheFile = cacheDir?.let { dir ->
            val hash = BilingualDiskCache.sha256Hex("$imageKey|${targetLanguage.code}")
            File(dir, "$hash.json")
        }
        if (cacheFile != null && cacheFile.exists()) {
            runCatching {
                LegadoBookSource.legadoJson.decodeFromString<List<TranslatedBubbleOverlay>>(cacheFile.readText())
            }.getOrNull()?.let { return it }
        }

        val rawRegions = ocrEngine.recognizeTextRegions(imageBytes)
        val clustered = MangaBubbleClusterer.cluster(rawRegions)
        if (clustered.isEmpty()) return emptyList()

        val sourceMap = clustered.mapIndexed { idx, r -> idx to r.text }.toMap()
        val translatedMap = translator.translateParagraphs(sourceMap, targetLanguage)
        val overlays = clustered.mapIndexed { idx, region ->
            TranslatedBubbleOverlay(
                id = "bubble-$idx-${region.text.hashCode()}",
                boundingBox = region.boundingBox,
                sourceText = region.text,
                translatedText = translatedMap[idx].orEmpty().ifBlank { region.text }
            )
        }

        if (cacheFile != null) {
            cacheFile.parentFile?.mkdirs()
            runCatching {
                cacheFile.writeText(LegadoBookSource.legadoJson.encodeToString(overlays))
            }
        }
        return overlays
    }
}

// MARK: - GMS-Free Speech / Cross-Media Sentence Sync Engine (matches iOS CrossMediaSentenceSync.swift)

@Serializable
data class AudioTextSyncCue(
    val startTimeSeconds: Double,
    val text: String,
    /** UTF-16 character offset inside chapter plain text (`-1` if unmatched). */
    val charOffset: Int,
    val confidence: Double
) {
    val id: String get() = "${(startTimeSeconds * 1000).toLong()}_$charOffset"
}

data class SentenceMatchResult(
    val charOffset: Int,
    val confidence: Double,
    val matchedExcerpt: String
)

interface GmsFreeSpeechAlignmentEngine {
    suspend fun alignTranscript(
        cues: List<Pair<Double, String>>,
        chapterText: String,
        minConfidence: Double = 0.55
    ): List<AudioTextSyncCue>
}

/**
 * Pure-Kotlin bigram Jaccard + character overlap sentence alignment engine for cross-media
 * shadowing & audiobook-to-text sync (zero GMS / zero cloud dependency).
 */
class CrossMediaSentenceSyncEngine : GmsFreeSpeechAlignmentEngine {

    override suspend fun alignTranscript(
        cues: List<Pair<Double, String>>,
        chapterText: String,
        minConfidence: Double
    ): List<AudioTextSyncCue> = cues.sortedBy { it.first }.map { (timeSec, spoken) ->
        val match = matchOffset(spoken, chapterText, minConfidence)
        AudioTextSyncCue(
            startTimeSeconds = timeSec,
            text = spoken,
            charOffset = match?.charOffset ?: -1,
            confidence = match?.confidence ?: 0.0
        )
    }

    companion object {
        private val lrcTagRegex = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
        private val sentenceDelimiters = charArrayOf('。', '！', '？', '；', '，', '\n', '!', '?', ';', ',', '\r')

        fun parseLrc(rawText: String): List<Pair<Double, String>> {
            val normalized = rawText.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
            val result = mutableListOf<Pair<Double, String>>()
            for (rawLine in normalized.split('\n')) {
                val line = rawLine.trim()
                if (line.isEmpty()) continue
                val matches = lrcTagRegex.findAll(line).toList()
                if (matches.isEmpty()) continue
                val lyric = line.substring(matches.last().range.last + 1).trim()
                if (lyric.isEmpty()) continue
                for (m in matches) {
                    val mins = m.groupValues[1].toDoubleOrNull() ?: continue
                    val secs = m.groupValues[2].toDoubleOrNull() ?: continue
                    val fracStr = m.groupValues[3]
                    val frac = if (fracStr.isEmpty()) 0.0 else {
                        val v = fracStr.toDoubleOrNull() ?: 0.0
                        when (fracStr.length) {
                            2 -> v / 100.0
                            3 -> v / 1000.0
                            else -> v / 10.0
                        }
                    }
                    result.add((mins * 60.0 + secs + frac) to lyric)
                }
            }
            return result.sortedBy { it.first }
        }

        fun normalizeForMatching(raw: String): String = buildString(raw.length) {
            for (ch in raw.lowercase()) {
                if (ch.isLetterOrDigit() || ch.code in 0x4E00..0x9FFF) {
                    append(ch)
                }
            }
        }

        fun similarity(a: String, b: String): Double {
            val na = normalizeForMatching(a)
            val nb = normalizeForMatching(b)
            if (na.isEmpty() || nb.isEmpty()) return 0.0
            if (na == nb || nb.contains(na) || na.contains(nb)) {
                val ratio = minOf(na.length, nb.length).toDouble() / maxOf(na.length, nb.length).toDouble()
                return maxOf(0.85, ratio)
            }
            val bgA = ngrams(na, 2)
            val bgB = ngrams(nb, 2)
            val bgInter = bgA.count { it in bgB }
            val bgUnion = bgA.size + bgB.size - bgInter
            val bigramScore = if (bgUnion > 0) bgInter.toDouble() / bgUnion else 0.0

            val chA = na.toSet()
            val chB = nb.toSet()
            val chInter = chA.count { it in chB }
            val chUnion = chA.size + chB.size - chInter
            val charScore = if (chUnion > 0) chInter.toDouble() / chUnion else 0.0

            return bigramScore * 0.65 + charScore * 0.35
        }

        fun matchOffset(
            spokenQuery: String,
            chapterText: String,
            minConfidence: Double = 0.65
        ): SentenceMatchResult? {
            val normalizedQuery = normalizeForMatching(spokenQuery)
            if (normalizedQuery.length < 2 || chapterText.isEmpty()) return null

            val trimmedQuery = spokenQuery.trim()
            val exactIdx = chapterText.indexOf(trimmedQuery)
            if (exactIdx >= 0) {
                return SentenceMatchResult(
                    charOffset = exactIdx,
                    confidence = 1.0,
                    matchedExcerpt = trimmedQuery
                )
            }

            // Sentence segmentation preserving exact character offsets
            val candidates = mutableListOf<Pair<Int, String>>()
            var cursor = 0
            while (cursor < chapterText.length) {
                var end = chapterText.indexOfAny(sentenceDelimiters, startIndex = cursor)
                end = if (end < 0) chapterText.length else end + 1
                val span = chapterText.substring(cursor, end)
                val trimmed = span.trim()
                if (trimmed.length >= 2) {
                    val leadingWs = span.indexOf(trimmed.first()).coerceAtLeast(0)
                    candidates.add((cursor + leadingWs) to trimmed)
                }
                cursor = end
            }

            var best: SentenceMatchResult? = null
            for (i in candidates.indices) {
                val (offset, candidate) = candidates[i]
                val s1 = similarity(spokenQuery, candidate)
                if (best == null || s1 > best.confidence) {
                    best = SentenceMatchResult(offset, s1, candidate)
                }
                if (i + 1 < candidates.size) {
                    val combined = candidate + candidates[i + 1].second
                    val s2 = similarity(spokenQuery, combined)
                    if (s2 > best.confidence) {
                        best = SentenceMatchResult(offset, s2, combined)
                    }
                }
            }
            return best?.takeIf { it.confidence >= minConfidence }
        }

        fun activeCue(cues: List<AudioTextSyncCue>, playbackTimeSeconds: Double): AudioTextSyncCue? {
            if (cues.isEmpty()) return null
            var lo = 0
            var hi = cues.lastIndex
            var candidate = -1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (cues[mid].startTimeSeconds <= playbackTimeSeconds) {
                    candidate = mid
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            return if (candidate >= 0) cues[candidate] else null
        }

        private fun ngrams(normalized: String, n: Int): Set<String> {
            if (normalized.isEmpty()) return emptySet()
            if (normalized.length < n) return setOf(normalized)
            val set = HashSet<String>(normalized.length - n + 1)
            for (i in 0..(normalized.length - n)) {
                set.add(normalized.substring(i, i + n))
            }
            return set
        }
    }
}
