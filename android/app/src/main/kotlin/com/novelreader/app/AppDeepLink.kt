package com.novelreader.app

import android.net.Uri
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Parsed `guanye://` and `legado://` deep-link routes aligned 1:1 with iOS v0.3.21
 * (`MainTabView.swift`, `AppIntentRoutes.swift`, and `legado://import/bookSource`).
 */
sealed interface GuanyeDeepLink {
    data object Resume : GuanyeDeepLink
    data object Appearance : GuanyeDeepLink
    data object Notes : GuanyeDeepLink
    data object AiCompanion : GuanyeDeepLink
    data class Audio(val sleepMinutes: Int?) : GuanyeDeepLink
    data class OpenBook(val bookId: String?) : GuanyeDeepLink
    data class Search(val query: String?) : GuanyeDeepLink
    data class LegadoImportBookSource(val srcUrl: String?) : GuanyeDeepLink
    data class Unknown(val raw: String) : GuanyeDeepLink

    companion object {
        const val SCHEME = "guanye"
        const val LEGADO_SCHEME = "legado"

        fun parse(rawUri: String?): GuanyeDeepLink? {
            if (rawUri.isNullOrBlank()) return null
            val trimmed = rawUri.trim()

            if (trimmed.startsWith("$LEGADO_SCHEME://", ignoreCase = true)) {
                val remainder = trimmed.substring("$LEGADO_SCHEME://".length)
                val questionIdx = remainder.indexOf('?')
                val hostAndPath = (if (questionIdx >= 0) remainder.substring(0, questionIdx) else remainder).lowercase()
                val queryString = if (questionIdx >= 0) remainder.substring(questionIdx + 1) else ""
                val query = parseQuery(queryString)
                return if (hostAndPath.startsWith("import/booksource") || hostAndPath == "import") {
                    val src = query["src"]?.let(::decodePercent)?.takeIf { it.isNotBlank() }
                    LegadoImportBookSource(srcUrl = src)
                } else {
                    Unknown(trimmed)
                }
            }

            if (!trimmed.startsWith("$SCHEME://", ignoreCase = true)) return null
            val remainder = trimmed.substring("$SCHEME://".length)
            val questionIdx = remainder.indexOf('?')
            val hostAndPath = if (questionIdx >= 0) remainder.substring(0, questionIdx) else remainder
            val queryString = if (questionIdx >= 0) remainder.substring(questionIdx + 1) else ""
            val host = hostAndPath.substringBefore('/').lowercase()
            val query = parseQuery(queryString)

            return when (host) {
                "resume" -> Resume
                "appearance", "theme" -> Appearance
                "notes", "journal" -> Notes
                "ai", "companion" -> AiCompanion
                "audio" -> Audio(sleepMinutes = query["sleepMinutes"]?.toIntOrNull())
                "open" -> OpenBook(bookId = query["bookId"] ?: query["id"])
                "search" -> Search(query = (query["q"] ?: query["query"])?.let(::decodePercent))
                else -> Unknown(trimmed)
            }
        }

        fun parse(uri: Uri?): GuanyeDeepLink? = parse(uri?.toString())

        private fun parseQuery(queryString: String): Map<String, String> {
            if (queryString.isBlank()) return emptyMap()
            return buildMap {
                for (pair in queryString.split('&')) {
                    if (pair.isBlank()) continue
                    val eq = pair.indexOf('=')
                    if (eq <= 0) continue
                    val key = pair.substring(0, eq).trim()
                    val value = pair.substring(eq + 1).trim()
                    if (key.isNotEmpty()) put(key, value)
                }
            }
        }

        private fun decodePercent(raw: String): String =
            runCatching { URLDecoder.decode(raw, StandardCharsets.UTF_8.name()) }.getOrDefault(raw)
    }
}
