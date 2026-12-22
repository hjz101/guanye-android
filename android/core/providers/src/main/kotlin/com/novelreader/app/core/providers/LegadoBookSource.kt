@file:OptIn(ExperimentalSerializationApi::class)

package com.novelreader.app.core.providers

import com.novelreader.app.core.model.BookSourceType
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

// MARK: - Lenient Legado 3.0 Primitive Serializers (matches iOS LegadoBookSource.swift)

object LenientIntSerializer : KSerializer<Int> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientInt", PrimitiveKind.INT)
    override fun serialize(encoder: Encoder, value: Int) = encoder.encodeInt(value)
    override fun deserialize(decoder: Decoder): Int {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeInt()
        val elem = jsonDecoder.decodeJsonElement()
        return (elem as? JsonPrimitive)?.let { p ->
            p.intOrNull ?: p.contentOrNull?.trim()?.toIntOrNull()
        } ?: 0
    }
}

object LenientNullableIntSerializer : KSerializer<Int?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientNullableInt", PrimitiveKind.INT)
    override fun serialize(encoder: Encoder, value: Int?) {
        if (value == null) encoder.encodeNull() else encoder.encodeInt(value)
    }
    override fun deserialize(decoder: Decoder): Int? {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeInt()
        val elem = jsonDecoder.decodeJsonElement()
        if (elem is JsonNull) return null
        return (elem as? JsonPrimitive)?.let { p ->
            p.intOrNull ?: p.contentOrNull?.trim()?.toIntOrNull()
        }
    }
}

object LenientNullableDoubleSerializer : KSerializer<Double?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientNullableDouble", PrimitiveKind.DOUBLE)
    override fun serialize(encoder: Encoder, value: Double?) {
        if (value == null) encoder.encodeNull() else encoder.encodeDouble(value)
    }
    override fun deserialize(decoder: Decoder): Double? {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeDouble()
        val elem = jsonDecoder.decodeJsonElement()
        if (elem is JsonNull) return null
        return (elem as? JsonPrimitive)?.let { p ->
            p.doubleOrNull ?: p.contentOrNull?.trim()?.toDoubleOrNull()
        }
    }
}

object LenientBoolTrueDefaultSerializer : KSerializer<Boolean> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientBoolTrue", PrimitiveKind.BOOLEAN)
    override fun serialize(encoder: Encoder, value: Boolean) = encoder.encodeBoolean(value)
    override fun deserialize(decoder: Decoder): Boolean = decodeLenientBool(decoder) ?: true
}

object LenientBoolFalseDefaultSerializer : KSerializer<Boolean> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientBoolFalse", PrimitiveKind.BOOLEAN)
    override fun serialize(encoder: Encoder, value: Boolean) = encoder.encodeBoolean(value)
    override fun deserialize(decoder: Decoder): Boolean = decodeLenientBool(decoder) ?: false
}

object LenientNullableBoolSerializer : KSerializer<Boolean?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientNullableBool", PrimitiveKind.BOOLEAN)
    override fun serialize(encoder: Encoder, value: Boolean?) {
        if (value == null) encoder.encodeNull() else encoder.encodeBoolean(value)
    }
    override fun deserialize(decoder: Decoder): Boolean? = decodeLenientBool(decoder)
}

object LenientNullableStringSerializer : KSerializer<String?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientNullableString", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: String?) {
        if (value == null) encoder.encodeNull() else encoder.encodeString(value)
    }
    override fun deserialize(decoder: Decoder): String? {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeString()
        val elem = jsonDecoder.decodeJsonElement()
        if (elem is JsonNull) return null
        return (elem as? JsonPrimitive)?.contentOrNull
    }
}

object LenientCharsListSerializer : KSerializer<List<String>?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientCharsList", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: List<String>?) {
        if (value == null) encoder.encodeNull() else encoder.encodeString(value.joinToString(","))
    }
    override fun deserialize(decoder: Decoder): List<String>? {
        val jsonDecoder = decoder as? JsonDecoder ?: return null
        val elem = jsonDecoder.decodeJsonElement()
        return when (elem) {
            is JsonNull -> null
            is JsonArray -> elem.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }.filter { it.isNotEmpty() }
            is JsonPrimitive -> elem.contentOrNull?.split(',', '\n')?.map { it.trim() }?.filter { it.isNotEmpty() }
            else -> null
        }
    }
}

private fun decodeLenientBool(decoder: Decoder): Boolean? {
    val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeBoolean()
    val elem = jsonDecoder.decodeJsonElement()
    if (elem is JsonNull) return null
    val p = elem as? JsonPrimitive ?: return null
    p.booleanOrNull?.let { return it }
    p.intOrNull?.let { return it != 0 }
    val s = p.contentOrNull?.trim()?.lowercase() ?: return null
    return when (s) {
        "true", "1" -> true
        "false", "0" -> false
        else -> null
    }
}

// MARK: - Legado 3.0 Source & Rule Models

data class ExploreCategory(val title: String, val url: String)

@Serializable
data class LegadoBookSource(
    val bookSourceUrl: String = "",
    val bookSourceName: String = "",
    val bookSourceGroup: String? = null,
    val bookSourceComment: String? = null,
    @Serializable(with = LenientIntSerializer::class)
    val bookSourceType: Int = 0,
    @Serializable(with = LenientNullableIntSerializer::class)
    val customOrder: Int? = null,
    @Serializable(with = LenientBoolTrueDefaultSerializer::class)
    val enabled: Boolean = true,
    @Serializable(with = LenientBoolFalseDefaultSerializer::class)
    val enabledCookieJar: Boolean = false,
    @Serializable(with = LenientNullableBoolSerializer::class)
    val customButton: Boolean? = null,
    @Serializable(with = LenientNullableBoolSerializer::class)
    val eventListener: Boolean? = null,
    val concurrentRate: String? = null,
    val header: String? = null,
    val jsLib: String? = null,
    val loginUrl: String? = null,
    val loginUi: String? = null,
    val searchUrl: String? = null,
    val exploreUrl: String? = null,
    val bookUrlPattern: String? = null,
    val ruleSearch: LegadoRuleSearch? = null,
    val ruleExplore: LegadoRuleSearch? = null,
    val ruleBookInfo: LegadoRuleBookInfo? = null,
    val ruleToc: LegadoRuleToc? = null,
    val ruleContent: LegadoRuleContent? = null
) {
    val isAudioSource: Boolean get() = bookSourceType == 1
    val isMangaSource: Boolean get() = bookSourceType == 2
    val isVideoSource: Boolean get() = bookSourceType == 3 || bookSourceType == 4

    val preferredBookSourceType: BookSourceType
        get() = when (bookSourceType) {
            1 -> BookSourceType.LEGADO_AUDIO
            2 -> BookSourceType.LEGADO_MANGA
            3, 4 -> BookSourceType.LEGADO_VIDEO
            else -> BookSourceType.LEGADO_SOURCE
        }

    val mediaCategoryLabel: String
        get() = when (bookSourceType) {
            1 -> "听书"
            2 -> "漫画"
            3, 4 -> "短剧"
            else -> "小说"
        }

    val hasExploreRules: Boolean get() = !exploreUrl.isNullOrBlank()
    val hasLoginConfig: Boolean get() = !loginUi.isNullOrBlank() || !loginUrl.isNullOrBlank()

    val parsedLoginUI: List<LegadoLoginUIItem>
        get() = loginUi?.let(::decodeLoginUI) ?: emptyList()

    /** Parses Legado `exploreUrl` lines (`"奇幻::/explore/fantasy/{{page}}"`). */
    val parsedExploreCategories: List<ExploreCategory>
        get() {
            val raw = exploreUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
            return raw.lines().mapNotNull { line ->
                val trimmed = line.trim()
                val idx = trimmed.indexOf("::")
                if (idx <= 0) return@mapNotNull null
                val title = trimmed.substring(0, idx).trim()
                val url = trimmed.substring(idx + 2).trim()
                if (title.isEmpty() || url.isEmpty()) null else ExploreCategory(title, url)
            }
        }

    companion object {
        val legadoJson = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
            explicitNulls = false
        }

        fun decodeLoginUI(raw: String): List<LegadoLoginUIItem> {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("[")) return emptyList()
            return runCatching {
                val arr = legadoJson.parseToJsonElement(trimmed) as? JsonArray ?: return emptyList()
                arr.mapNotNull { elem ->
                    runCatching { legadoJson.decodeFromJsonElement(LegadoLoginUIItem.serializer(), elem) }.getOrNull()
                }
            }.getOrDefault(emptyList())
        }

        /**
         * Decodes either a single Legado 3.0 source JSON object or a JSON array of sources,
         * matching iOS `LegadoBookSource.decodeSources(from:)`.
         */
        fun decodeSources(jsonString: String): List<LegadoBookSource> {
            val root: JsonElement = runCatching { legadoJson.parseToJsonElement(jsonString) }
                .getOrElse { throw BookProviderException.ParseError("JSON 格式无效：需要书源对象或书源数组", it) }

            val candidates: List<JsonElement> = when (root) {
                is JsonObject -> listOf(root)
                is JsonArray -> root.toList()
                else -> throw BookProviderException.ParseError("JSON 格式无效：需要书源对象或书源数组")
            }

            val decoded = mutableListOf<LegadoBookSource>()
            for (item in candidates) {
                if (item !is JsonObject) continue
                val source = runCatching { legadoJson.decodeFromJsonElement(serializer(), item) }.getOrNull()
                    ?: continue
                val cleanUrl = source.bookSourceUrl.trim()
                val cleanName = source.bookSourceName.trim()
                if (cleanUrl.isNotEmpty() && cleanName.isNotEmpty()) {
                    decoded.add(source.copy(bookSourceUrl = cleanUrl, bookSourceName = cleanName))
                }
            }
            if (decoded.isEmpty()) {
                throw BookProviderException.ParseError("未解析到任何有效的阅读 3.0 书源")
            }
            return decoded
        }
    }
}

@Serializable
data class LegadoLoginUIItem(
    val name: String = "",
    val type: String = "text",
    val action: String? = null,
    @Serializable(with = LenientCharsListSerializer::class)
    val chars: List<String>? = null,
    @SerialName("default")
    @Serializable(with = LenientNullableStringSerializer::class)
    val defaultValue: String? = null,
    val style: Style? = null
) {
    val id: String get() = "${type.lowercase()}:$name:${action.orEmpty()}"
    val isSelect: Boolean get() = type.equals("select", ignoreCase = true) && !chars.isNullOrEmpty()

    @Serializable
    data class Style(
        @Serializable(with = LenientNullableDoubleSerializer::class)
        val layout_flexGrow: Double? = null,
        @Serializable(with = LenientNullableDoubleSerializer::class)
        val layout_flexBasisPercent: Double? = null
    )
}

@Serializable
data class LegadoRuleSearch(
    val bookList: String? = null,
    val name: String? = null,
    val author: String? = null,
    val intro: String? = null,
    val kind: String? = null,
    val lastChapter: String? = null,
    val coverUrl: String? = null,
    val bookUrl: String? = null,
    val wordCount: String? = null,
    val checkKeyWord: String? = null
)

@Serializable
data class LegadoRuleBookInfo(
    @SerialName("init")
    val initRule: String? = null,
    val name: String? = null,
    val author: String? = null,
    val intro: String? = null,
    val kind: String? = null,
    val lastChapter: String? = null,
    val coverUrl: String? = null,
    val tocUrl: String? = null,
    val wordCount: String? = null
)

@Serializable
data class LegadoRuleToc(
    val chapterList: String? = null,
    val chapterName: String? = null,
    val chapterUrl: String? = null,
    val nextTocUrl: String? = null,
    val updateTime: String? = null,
    val isVolume: String? = null,
    val isVip: String? = null,
    val isPay: String? = null
)

@Serializable
data class LegadoRuleContent(
    val content: String? = null,
    val nextContentUrl: String? = null,
    val replaceRegex: String? = null,
    val imageStyle: String? = null,
    @Serializable(with = LenientNullableBoolSerializer::class)
    val webView: Boolean? = null,
    val sourceRegex: String? = null,
    val webJs: String? = null,
    val callBackJs: String? = null,
    val payAction: String? = null,
    val subContent: String? = null
)
