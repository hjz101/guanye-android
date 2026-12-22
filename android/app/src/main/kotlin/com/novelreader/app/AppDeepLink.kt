package com.novelreader.app

import android.net.Uri

/**
 * Parsed `guanye://` deep-link routes aligned 1:1 with iOS `MainTabView.swift` & `AppIntentRoutes.swift`.
 */
sealed interface GuanyeDeepLink {
    data object Resume : GuanyeDeepLink
    data object Appearance : GuanyeDeepLink
    data object Notes : GuanyeDeepLink
    data class Audio(val sleepMinutes: Int?) : GuanyeDeepLink
    data class OpenBook(val bookId: String?) : GuanyeDeepLink
    data class Search(val query: String?) : GuanyeDeepLink
    data class Unknown(val raw: String) : GuanyeDeepLink

    companion object {
        const val SCHEME = "guanye"

        fun parse(rawUri: String?): GuanyeDeepLink? {
            if (rawUri.isNullOrBlank()) return null
            val trimmed = rawUri.trim()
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
                "audio" -> Audio(sleepMinutes = query["sleepMinutes"]?.toIntOrNull())
                "open" -> OpenBook(bookId = query["bookId"] ?: query["id"])
                "search" -> Search(query = query["q"] ?: query["query"])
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
    }
}
