package com.novelreader.app.core.providers

import com.novelreader.app.core.model.BookSourceType
import com.novelreader.app.core.model.ChapterMeta
import kotlinx.serialization.Serializable

/**
 * Value-type search result returned by online providers (Custom API / Legado 3.0).
 * Matches iOS `SearchBookResult` (`NovelReader/Providers/BookContentProvider.swift`).
 */
@Serializable
data class SearchBookResult(
    val id: String,
    val title: String,
    val author: String,
    val intro: String = "",
    val coverUrl: String? = null,
    val bookUrl: String,
    val tocUrl: String = "",
    val latestChapter: String? = null,
    val sourceName: String,
    val sourceIdentifier: String,
    val sourceType: BookSourceType,
    val wordCount: String? = null,
    val kind: String? = null
)

/**
 * Unified descriptor passed to providers so providers remain decoupled from Room DAOs.
 */
data class BookDescriptor(
    val id: String,
    val title: String,
    val sourceType: BookSourceType,
    val sourceIdentifier: String,
    val bookUrl: String = "",
    val tocUrl: String = ""
)

sealed class BookProviderException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class FileNotFound(detail: String) : BookProviderException("找不到文件：$detail")
    class UnsupportedEncoding : BookProviderException("无法识别该文本文件的字符编码")
    class InvalidEpub(detail: String) : BookProviderException("EPUB 解析失败：$detail")
    class NetworkError(detail: String, cause: Throwable? = null) : BookProviderException("网络请求失败：$detail", cause)
    class ParseError(detail: String, cause: Throwable? = null) : BookProviderException("内容解析失败：$detail", cause)
    class NotConfigured(detail: String) : BookProviderException("配置缺失：$detail")
    class Timeout(detail: String = "书源执行超过时间预算") : BookProviderException(detail)
}

/**
 * Unified content provider contract implemented by Local TXT/EPUB, Custom API, and Legado 3.0.
 */
interface BookContentProvider {
    suspend fun fetchChapters(book: BookDescriptor): List<ChapterMeta>
    suspend fun fetchContent(book: BookDescriptor, chapter: ChapterMeta): String
}
