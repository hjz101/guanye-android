package com.novelreader.app.core.providers

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe persistent Cookie store for Legado 3.0 sources matching iOS `LegadoRuntimeStore` cookies.
 * Keyed by `(sourceKey, host)` so sources with `enabledCookieJar = true` stay isolated from each other.
 */
class LegadoCookieJar {
    @Serializable
    data class CookieSnapshot(
        val cookiesBySourceAndHost: Map<String, Map<String, String>> = emptyMap()
    )

    private val store = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()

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

    fun setRawCookieString(sourceKey: String, url: String, rawCookieHeader: String) {
        val host = extractHost(url)
        val map = store.computeIfAbsent(bucketKey(sourceKey, host)) { ConcurrentHashMap() }
        for (part in rawCookieHeader.split(';')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            val name = part.substring(0, eq).trim()
            val value = part.substring(eq + 1).trim()
            if (name.isNotEmpty()) map[name] = value
        }
    }

    fun removeCookies(sourceKey: String) {
        val prefix = "$sourceKey|"
        store.keys.filter { it.startsWith(prefix) }.forEach { store.remove(it) }
    }

    fun clearAll() = store.clear()

    fun exportJson(): String {
        val snap = CookieSnapshot(store.mapValues { it.value.toMap() })
        return LegadoBookSource.legadoJson.encodeToString(CookieSnapshot.serializer(), snap)
    }

    fun importJson(json: String) {
        val snap = runCatching {
            LegadoBookSource.legadoJson.decodeFromString(CookieSnapshot.serializer(), json)
        }.getOrNull() ?: return
        for ((k, v) in snap.cookiesBySourceAndHost) {
            store[k] = ConcurrentHashMap(v)
        }
    }

    private fun bucketKey(sourceKey: String, host: String): String = "${sourceKey.trim()}|${host.lowercase()}"

    private fun extractHost(urlOrHost: String): String {
        val trimmed = urlOrHost.trim()
        if (!trimmed.contains("://")) return trimmed.substringBefore('/').substringBefore(':').lowercase()
        return runCatching { URI(trimmed).host?.lowercase().orEmpty() }.getOrDefault(trimmed.lowercase())
    }
}
