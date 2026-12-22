package com.novelreader.app.core.providers

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

// MARK: - Legado UI Bridge (Login & Verification Code Dialogs)

sealed interface LegadoUiPrompt {
    val requestId: String
    val sourceName: String
    val sourceUrl: String

    data class LoginForm(
        override val requestId: String = UUID.randomUUID().toString(),
        override val sourceName: String,
        override val sourceUrl: String,
        val loginUrl: String?,
        val fields: List<LegadoLoginUIItem>
    ) : LegadoUiPrompt

    data class VerificationCode(
        override val requestId: String = UUID.randomUUID().toString(),
        override val sourceName: String,
        override val sourceUrl: String,
        val imageUrl: String,
        val imageBytes: ByteArray? = null,
        val hint: String = "请输入验证码"
    ) : LegadoUiPrompt
}

sealed interface LegadoUiResponse {
    data class LoginValues(val values: Map<String, String>) : LegadoUiResponse
    data class VerificationText(val code: String) : LegadoUiResponse
    data object Cancelled : LegadoUiResponse
}

/**
 * StateFlow-backed bridge allowing background Legado providers to request user login forms
 * or verification-code input from Compose UI without holding any Activity/Context reference.
 */
class LegadoUIBridge {
    private val _activePrompt = MutableStateFlow<LegadoUiPrompt?>(null)
    val activePrompt: StateFlow<LegadoUiPrompt?> = _activePrompt.asStateFlow()

    private val lock = Any()
    private var pendingDeferred: Pair<String, CompletableDeferred<LegadoUiResponse>>? = null

    suspend fun requestLogin(
        sourceName: String,
        sourceUrl: String,
        loginUrl: String?,
        fields: List<LegadoLoginUIItem>
    ): Map<String, String>? {
        val prompt = LegadoUiPrompt.LoginForm(
            sourceName = sourceName,
            sourceUrl = sourceUrl,
            loginUrl = loginUrl,
            fields = fields
        )
        return when (val resp = request(prompt)) {
            is LegadoUiResponse.LoginValues -> resp.values
            else -> null
        }
    }

    suspend fun requestVerificationCode(
        sourceName: String,
        sourceUrl: String,
        imageUrl: String,
        imageBytes: ByteArray? = null
    ): String? {
        val prompt = LegadoUiPrompt.VerificationCode(
            sourceName = sourceName,
            sourceUrl = sourceUrl,
            imageUrl = imageUrl,
            imageBytes = imageBytes
        )
        return when (val resp = request(prompt)) {
            is LegadoUiResponse.VerificationText -> resp.code
            else -> null
        }
    }

    private suspend fun request(prompt: LegadoUiPrompt): LegadoUiResponse {
        val deferred = CompletableDeferred<LegadoUiResponse>()
        synchronized(lock) {
            pendingDeferred?.second?.complete(LegadoUiResponse.Cancelled)
            pendingDeferred = prompt.requestId to deferred
            _activePrompt.value = prompt
        }
        return try {
            deferred.await()
        } finally {
            synchronized(lock) {
                if (pendingDeferred?.first == prompt.requestId) {
                    pendingDeferred = null
                    _activePrompt.value = null
                }
            }
        }
    }

    fun submitLoginValues(requestId: String, values: Map<String, String>) {
        complete(requestId, LegadoUiResponse.LoginValues(values))
    }

    fun submitVerificationCode(requestId: String, code: String) {
        complete(requestId, LegadoUiResponse.VerificationText(code))
    }

    fun cancel(requestId: String? = null) {
        synchronized(lock) {
            val current = pendingDeferred ?: return
            if (requestId == null || current.first == requestId) {
                current.second.complete(LegadoUiResponse.Cancelled)
                pendingDeferred = null
                _activePrompt.value = null
            }
        }
    }

    private fun complete(requestId: String, response: LegadoUiResponse) {
        synchronized(lock) {
            val current = pendingDeferred ?: return
            if (current.first == requestId) {
                current.second.complete(response)
                pendingDeferred = null
                _activePrompt.value = null
            }
        }
    }
}

// MARK: - Off-Screen Backstage WebView Sniffer Contract

data class LegadoBackstageWebViewRequest(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val webJs: String? = null,
    val sourceRegex: String? = null,
    val delayMs: Int = 0,
    val timeoutMs: Long = 20_000L
)

data class LegadoBackstageWebViewResult(
    val finalUrl: String,
    val body: String,
    val statusCode: Int = 200,
    val headers: Map<String, String> = emptyMap(),
    val cookies: String = "",
    val sniffedResourceUrls: List<String> = emptyList(),
    val interceptedXhrBodies: Map<String, String> = emptyMap()
)

/**
 * Injectable off-screen WebView fetcher matching iOS `LegadoBackstageWebView.swift`.
 * Android runtime injects an off-screen `android.webkit.WebView` + `WebViewClient` implementation
 * while JVM unit tests inject deterministic pure-Kotlin fakes.
 */
fun interface LegadoBackstageWebViewFetcher {
    suspend fun fetch(request: LegadoBackstageWebViewRequest): LegadoBackstageWebViewResult
}
