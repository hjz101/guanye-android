package com.novelreader.app.core.providers

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.net.URI
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.xml.parsers.SAXParserFactory

data class OPDSCatalog(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val url: String,
    val hasCredentials: Boolean = false
)

data class OPDSLink(
    val href: String,
    val relation: OPDSEntry.LinkRelation,
    val mediaType: String? = null,
    val title: String? = null
) {
    /** Resolves a possibly relative [href] against [feedUrl]. */
    fun absoluteUrl(feedUrl: String): String? = runCatching {
        URI(feedUrl).resolve(href).toString()
    }.getOrNull()
}

data class OPDSEntry(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val author: String? = null,
    val links: List<OPDSLink> = emptyList(),
    val updated: String? = null
) {
    enum class LinkRelation {
        NAVIGATION,
        ACQUISITION,
        SEARCH,
        IMAGE,
        ALTERNATE,
        OTHER
    }

    val navigationLinks: List<OPDSLink> get() = links.filter { it.relation == LinkRelation.NAVIGATION }
    val acquisitionLinks: List<OPDSLink> get() = links.filter { it.relation == LinkRelation.ACQUISITION }
    val thumbnail: OPDSLink? get() = links.firstOrNull { it.relation == LinkRelation.IMAGE }
}

data class OPDSFeed(
    val title: String,
    val entries: List<OPDSEntry>,
    val searchTemplate: String? = null,
    val nextPage: String? = null,
    val searchDescription: String? = null,
    val sourceUrl: String? = null
)

/**
 * XXE-safe Atom XML parser for OPDS 1.2 catalogs matching iOS `OPDSFeedParser` (`OPDSCatalogStore.swift`).
 */
object OPDSFeedParser {

    fun parse(xmlBytes: ByteArray): OPDSFeed? {
        if (xmlBytes.isEmpty()) return null
        val factory = createSafeSaxFactory()
        val handler = FeedHandler()
        return runCatching {
            factory.newSAXParser().parse(ByteArrayInputStream(xmlBytes), handler)
            if (!handler.sawFeed) null
            else OPDSFeed(
                title = handler.feedTitle,
                entries = handler.entries,
                searchTemplate = handler.searchTemplate,
                nextPage = handler.nextPage,
                searchDescription = handler.searchDescription
            )
        }.getOrNull()
    }

    fun parse(xmlString: String): OPDSFeed? = parse(xmlString.toByteArray(Charsets.UTF_8))

    internal fun createSafeSaxFactory(): SAXParserFactory = SAXParserFactory.newInstance().apply {
        isNamespaceAware = true
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
    }

    private class FeedHandler : DefaultHandler() {
        var sawFeed = false
        var feedTitle = ""
        val entries = mutableListOf<OPDSEntry>()
        var searchTemplate: String? = null
        var searchDescription: String? = null
        var nextPage: String? = null

        private val elementStack = ArrayDeque<String>()
        private val textBuf = StringBuilder()

        private var inEntry = false
        private var inAuthor = false
        private var entryId = ""
        private var entryTitle = ""
        private var entrySubtitle = ""
        private var entryAuthor: String? = null
        private var entryUpdated: String? = null
        private var entryLinks = mutableListOf<OPDSLink>()

        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
            val local = (localName?.takeIf { it.isNotEmpty() } ?: qName?.substringAfterLast(':') ?: "").lowercase()
            elementStack.addLast(local)
            textBuf.setLength(0)

            when (local) {
                "feed" -> sawFeed = true
                "entry" -> {
                    inEntry = true
                    inAuthor = false
                    entryId = ""
                    entryTitle = ""
                    entrySubtitle = ""
                    entryAuthor = null
                    entryUpdated = null
                    entryLinks = mutableListOf()
                }
                "author" -> if (inEntry) inAuthor = true
                "link" -> {
                    val href = attributes.getValue("href")?.trim().orEmpty()
                    val rel = attributes.getValue("rel")?.trim().orEmpty()
                    val type = attributes.getValue("type")?.trim()
                    val title = attributes.getValue("title")?.trim()
                    if (href.isNotEmpty()) {
                        if (inEntry) {
                            entryLinks.add(OPDSLink(href = href, relation = classifyRelation(rel), mediaType = type, title = title))
                        } else {
                            if (rel == "search" && type?.contains("opensearchdescription", ignoreCase = true) == true) {
                                searchDescription = href
                            } else if (rel == "search" && href.contains("{searchTerms")) {
                                searchTemplate = href
                            } else if (rel == "next") {
                                nextPage = href
                            }
                        }
                    }
                }
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            textBuf.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val local = (localName?.takeIf { it.isNotEmpty() } ?: qName?.substringAfterLast(':') ?: "").lowercase()
            val trimmed = textBuf.toString().trim()
            val depth = elementStack.size
            if (elementStack.isNotEmpty()) elementStack.removeLast()

            if (!inEntry) {
                if (local == "title" && depth <= 2) {
                    feedTitle = trimmed
                }
            } else {
                when (local) {
                    "title" -> if (!inAuthor) entryTitle = trimmed
                    "id" -> entryId = trimmed
                    "subtitle", "summary", "content" -> if (entrySubtitle.isEmpty() || local != "content") entrySubtitle = trimmed
                    "name" -> if (inAuthor && trimmed.isNotEmpty()) entryAuthor = trimmed
                    "author" -> inAuthor = false
                    "updated" -> if (trimmed.isNotEmpty()) entryUpdated = trimmed
                    "entry" -> {
                        entries.add(
                            OPDSEntry(
                                id = entryId.ifEmpty { UUID.randomUUID().toString() },
                                title = entryTitle.ifEmpty { "未命名" },
                                subtitle = entrySubtitle,
                                author = entryAuthor,
                                links = entryLinks.toList(),
                                updated = entryUpdated
                            )
                        )
                        inEntry = false
                    }
                }
            }
            textBuf.setLength(0)
        }

        private fun classifyRelation(rawRel: String): OPDSEntry.LinkRelation = when {
            rawRel.contains("acquisition", ignoreCase = true) -> OPDSEntry.LinkRelation.ACQUISITION
            rawRel.contains("image", ignoreCase = true) || rawRel.contains("thumbnail", ignoreCase = true) -> OPDSEntry.LinkRelation.IMAGE
            rawRel.equals("search", ignoreCase = true) -> OPDSEntry.LinkRelation.SEARCH
            rawRel.equals("subsection", ignoreCase = true) ||
                rawRel.equals("navigation", ignoreCase = true) ||
                rawRel.equals("http://opds-spec.org/group", ignoreCase = true) -> OPDSEntry.LinkRelation.NAVIGATION
            rawRel.equals("alternate", ignoreCase = true) -> OPDSEntry.LinkRelation.ALTERNATE
            else -> OPDSEntry.LinkRelation.OTHER
        }
    }
}

/**
 * Parses OpenSearch description XML referenced by OPDS `<link rel="search" type="application/opensearchdescription+xml">`.
 */
object OPDSOpenSearchParser {
    fun template(xmlBytes: ByteArray, descriptionUrl: String): String? {
        if (xmlBytes.isEmpty()) return null
        val factory = OPDSFeedParser.createSafeSaxFactory()
        val handler = object : DefaultHandler() {
            var sawDescription = false
            var bestTemplate: String? = null
            var bestPriority = 0

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
                val local = (localName?.takeIf { it.isNotEmpty() } ?: qName?.substringAfterLast(':') ?: "")
                if (local.equals("OpenSearchDescription", ignoreCase = true)) {
                    sawDescription = true
                    return
                }
                if (!sawDescription || !local.equals("Url", ignoreCase = true)) return
                val method = (attributes.getValue("method") ?: "GET").uppercase()
                if (method != "GET") return
                val rel = (attributes.getValue("rel") ?: "results").split(' ')
                if ("results" !in rel) return
                val type = attributes.getValue("type")?.lowercase() ?: return
                if (type.substringBefore(';').trim() != "application/atom+xml") return
                val candidate = attributes.getValue("template") ?: return
                if (!candidate.contains("{searchTerms")) return
                val priority = if (type.contains("kind=acquisition")) 3 else if (type.contains("profile=opds-catalog")) 2 else 1
                if (priority > bestPriority) {
                    bestPriority = priority
                    bestTemplate = candidate
                }
            }
        }
        return runCatching {
            factory.newSAXParser().parse(ByteArrayInputStream(xmlBytes), handler)
            val tpl = handler.bestTemplate ?: return null
            val escaped = tpl.replace("{", "%7B").replace("}", "%7D")
            URI(descriptionUrl).resolve(escaped).toString()
                .replace("%7B", "{")
                .replace("%7D", "}")
        }.getOrNull()
    }
}

/**
 * OPDS 1.2 HTTP client matching iOS `OPDSClient.swift`:
 * - Basic Auth credentials travel ONLY over HTTPS (or localhost for tests).
 * - Enforces `8 MiB` max feed size.
 */
object OPDSClient {
    const val MAXIMUM_FEED_BYTES = 8 * 1024 * 1024

    private val defaultClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun isSafeForCredentials(url: HttpUrl, hasCredentials: Boolean): Boolean {
        if (!hasCredentials) return true
        return url.scheme.equals("https", ignoreCase = true) ||
            url.host == "127.0.0.1" ||
            url.host.equals("localhost", ignoreCase = true)
    }

    suspend fun fetchFeed(
        url: String,
        username: String? = null,
        password: String? = null,
        client: OkHttpClient = defaultClient
    ): OPDSFeed = withContext(Dispatchers.IO) {
        val parsed = url.toHttpUrlOrNull()
            ?: throw BookProviderException.NetworkError("无效的 OPDS 地址: $url")
        val hasCreds = !username.isNullOrEmpty() || !password.isNullOrEmpty()
        if (!isSafeForCredentials(parsed, hasCreds)) {
            throw BookProviderException.NetworkError("账号密码只能通过 HTTPS 发送")
        }

        val reqBuilder = Request.Builder().url(parsed).get()
        if (hasCreds) {
            reqBuilder.header("Authorization", Credentials.basic(username.orEmpty(), password.orEmpty()))
        }

        client.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw BookProviderException.NetworkError("OPDS HTTP ${response.code}")
            }
            val bytes = response.body?.bytes() ?: ByteArray(0)
            if (bytes.size > MAXIMUM_FEED_BYTES) {
                throw BookProviderException.ParseError("OPDS 页面超过 8 MB 大小限制")
            }
            val feed = OPDSFeedParser.parse(bytes)
                ?: throw BookProviderException.ParseError("OPDS 服务返回了无法解析的 Atom XML")
            feed.copy(sourceUrl = response.request.url.toString())
        }
    }
}
