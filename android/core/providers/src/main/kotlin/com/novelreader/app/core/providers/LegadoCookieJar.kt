package com.novelreader.app.core.providers

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe persistent Cookie & loginHeader store for Legado 3.0 sources matching iOS `LegadoRuntimeStore`.
 * Keyed by `(sourceKey, host)` so sources with `enabledCookieJar = true` stay isolated from each other.
 * Protects existing auth cookies from HTML modal / non-HTTP URLs (`13b5ef6`) and purges cleanly on source delete.
 */
class LegadoCookieJar {
    @Serializable
    data class CookieSnapshot(
        val cookiesBySourceAndHost: Map<String, Map<String, String>> = emptyMap(),
        val loginHeadersBySource: Map<String, String> = emptyMap()
    )

    private val store = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()
    private val loginHeaders = ConcurrentHashMap<String, String>()

    fun setCookie(sourceKey: String, urlOrHost: String, name: String, value: String) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        val bucketKey = bucketKey(sourceKey, extractHost(urlOrHost))
        val map = store.computeIfAbsent(bucketKey) { ConcurrentHashMap() }
        if (value.isEmpty()) map.remove(cleanName) else map[cleanName] = value
    }

    fun mergeSetCookieHeaders(sourceKey: String, url: String, setCookieHeaders: List<String>): Map<String, String> {
        if (setCookieHeaders.isEmpty()) return emptyMap()
        val host = extractHost(url)
        val bucketKey = bucketKey(sourceKey, host)
        val map = store.computeIfAbsent(bucketKey) { ConcurrentHashMap() }
        val parsed = linkedMapOf<String, String>()
        for (raw in setCookieHeaders) {
            val firstPair = raw.substringBefore(';').trim()
            val eq = firstPair.indexOf('=')
            if (eq <= 0) continue
            val name = firstPair.substring(0, eq).trim()
            val value = firstPair.substring(eq + 1).trim()
            if (name.isEmpty()) continue
            val lowerRaw = raw.lowercase()
            val isExpired = lowerRaw.contains("max-age=0") || value.isEmpty()
            if (isExpired) {
                map.remove(name)
            } else {
                map[name] = value
                parsed[name] = value
            }
        }
        return parsed
    }

    fun getCookieHeader(sourceKey: String, url: String): String {
        val host = extractHost(url)
        val merged = linkedMapOf<String, String>()
        // Include parent domain cookies first, then exact host cookies
        val parts = host.split('.')
        if (parts.size >= 2) {
            val parent = parts.takeLast(2).joinToString(".")
            if (parent != host) {
                store[bucketKey(sourceKey, parent)]?.let { merged.putAll(it) }
            }
        }
        store[bucketKey(sourceKey, host)]?.let { merged.putAll(it) }
        return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun getCookieMap(sourceKey: String, url: String): Map<String, String> {
        val host = extractHost(url)
        return store[bucketKey(sourceKey, host)]?.toMap() ?: emptyMap()
    }

    fun setRawCookieString(
        sourceKey: String,
        url: String,
        rawCookieHeader: String,
        protectFromHtmlModal: Boolean = true
    ) {
        if (protectFromHtmlModal && isNonPersistentModalUrl(url)) return
        val trimmed = rawCookieHeader.trim()
        // Never let an empty or HTML-fragment string wipe existing authenticated cookies (commit 13b5ef6).
        if (trimmed.isEmpty() || (protectFromHtmlModal && looksLikeHtmlFragment(trimmed))) return
        val host = extractHost(url)
        if (host.isEmpty()) return
        val map = store.computeIfAbsent(bucketKey(sourceKey, host)) { ConcurrentHashMap() }
        for (part in trimmed.split(';')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            val name = part.substring(0, eq).trim()
            val value = part.substring(eq + 1).trim()
            if (name.isNotEmpty() && !name.contains('<') && !name.contains('>')) {
                map[name] = value
            }
        }
    }

    fun setLoginHeader(sourceKey: String, rawHeaderJson: String) {
        val key = sourceKey.trim()
        if (key.isEmpty()) return
        val trimmed = rawHeaderJson.trim()
        if (trimmed.isEmpty()) {
            loginHeaders.remove(key)
        } else {
            loginHeaders[key] = trimmed
        }
    }

    fun getLoginHeader(sourceKey: String): String =
        loginHeaders[sourceKey.trim()].orEmpty()

    fun getLoginHeaderMap(sourceKey: String): Map<String, String> {
        val raw = getLoginHeader(sourceKey).trim()
        if (!raw.startsWith("{")) return emptyMap()
        val obj = runCatching {
            LegadoBookSource.legadoJson.parseToJsonElement(raw) as? JsonObject
        }.getOrNull() ?: return emptyMap()
        val out = linkedMapOf<String, String>()
        for ((k, v) in obj) {
            val str = (v as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (k.isNotBlank() && str.isNotEmpty()) out[k] = str
        }
        return out
    }

    fun removeLoginHeader(sourceKey: String) {
        loginHeaders.remove(sourceKey.trim())
    }

    fun removeCookies(sourceKey: String) {
        val prefix = "${sourceKey.trim()}|"
        store.keys.filter { it.startsWith(prefix) }.forEach { store.remove(it) }
    }

    /** Purges ALL persisted cookies and login headers for a deleted book source (`13b5ef6`). */
    fun purgeSourceState(sourceKey: String) {
        removeCookies(sourceKey)
        removeLoginHeader(sourceKey)
    }

    fun clearAll() {
        store.clear()
        loginHeaders.clear()
    }

    fun exportJson(): String {
        val snap = CookieSnapshot(
            cookiesBySourceAndHost = store.mapValues { it.value.toMap() },
            loginHeadersBySource = loginHeaders.toMap()
        )
        return LegadoBookSource.legadoJson.encodeToString(CookieSnapshot.serializer(), snap)
    }

    fun importJson(json: String) {
        val snap = runCatching {
            LegadoBookSource.legadoJson.decodeFromString(CookieSnapshot.serializer(), json)
        }.getOrNull() ?: return
        for ((k, v) in snap.cookiesBySourceAndHost) {
            store[k] = ConcurrentHashMap(v)
        }
        for ((k, v) in snap.loginHeadersBySource) {
            if (k.isNotBlank() && v.isNotBlank()) loginHeaders[k] = v
        }
    }

    private fun isNonPersistentModalUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.isEmpty() ||
            lower.startsWith("about:") ||
            lower.startsWith("data:") ||
            lower.startsWith("javascript:") ||
            lower.startsWith("file:")
    }

    private fun looksLikeHtmlFragment(raw: String): Boolean {
        val lower = raw.lowercase()
        return lower.contains("<html") || lower.contains("<body") || lower.contains("<div") || lower.contains("<script")
    }

    private fun bucketKey(sourceKey: String, host: String): String = "${sourceKey.trim()}|${host.lowercase()}"

    private fun extractHost(urlOrHost: String): String {
        val trimmed = urlOrHost.trim()
        if (!trimmed.contains("://")) return trimmed.substringBefore('/').substringBefore(':').lowercase()
        return runCatching { URI(trimmed).host?.lowercase().orEmpty() }.getOrDefault(trimmed.lowercase())
    }
}
