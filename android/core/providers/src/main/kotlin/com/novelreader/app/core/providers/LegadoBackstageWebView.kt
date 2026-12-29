package com.novelreader.app.core.providers

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Off-screen Android `WebView` + `WebViewClient` implementation of [LegadoBackstageWebViewFetcher]
 * matching iOS `LegadoBackstageWebView.swift` (zero GMS).
 * Supports `webView = true` book sources, optional `webJs` evaluation, Cookie harvesting,
 * and `sourceRegex` media/XHR URL sniffing.
 */
class AndroidBackstageWebViewFetcher(
    private val context: Context
) : LegadoBackstageWebViewFetcher {

    @SuppressLint("SetJavaScriptEnabled")
    override suspend fun fetch(request: LegadoBackstageWebViewRequest): LegadoBackstageWebViewResult {
        if (!isAllowedWebViewUrl(request.url)) {
            return LegadoBackstageWebViewResult(
                finalUrl = request.url,
                body = "",
                statusCode = 403,
                sniffedResourceUrls = emptyList()
            )
        }
        val resultDeferred = CompletableDeferred<LegadoBackstageWebViewResult>()
        val sniffedUrls = CopyOnWriteArrayList<String>()
        val sourceRegex = request.sourceRegex?.takeIf { it.isNotBlank() }?.let { runCatching { Regex(it) }.getOrNull() }
        val mainHandler = Handler(Looper.getMainLooper())
        var webViewRef: WebView? = null

        withContext(Dispatchers.Main) {
            val webView = WebView(context.applicationContext)
            webViewRef = webView
            webView.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                loadsImagesAutomatically = false
                blockNetworkImage = true
                request.headers.entries.firstOrNull { it.key.equals("user-agent", ignoreCase = true) }?.value?.let {
                    userAgentString = it
                }
            }

            webView.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, req: WebResourceRequest?): Boolean {
                    val targetUrl = req?.url?.toString().orEmpty()
                    return !isAllowedWebViewUrl(targetUrl)
                }

                override fun shouldInterceptRequest(view: WebView?, req: WebResourceRequest?): WebResourceResponse? {
                    val reqUrl = req?.url?.toString()
                    if (reqUrl != null && !isAllowedWebViewUrl(reqUrl)) {
                        return WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), java.io.ByteArrayInputStream(ByteArray(0)))
                    }
                    if (reqUrl != null && sourceRegex != null && sourceRegex.containsMatchIn(reqUrl)) {
                        sniffedUrls.addIfAbsent(reqUrl)
                    }
                    return super.shouldInterceptRequest(view, req)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    val currentView = view ?: return
                    val finalUrl = url ?: request.url
                    if (!isAllowedWebViewUrl(finalUrl)) {
                        if (!resultDeferred.isCompleted) {
                            resultDeferred.complete(
                                LegadoBackstageWebViewResult(
                                    finalUrl = finalUrl,
                                    body = "",
                                    statusCode = 403,
                                    sniffedResourceUrls = sniffedUrls.toList()
                                )
                            )
                        }
                        return
                    }
                    val finishAction = Runnable {
                        if (resultDeferred.isCompleted) return@Runnable
                        val script = request.webJs?.takeIf { it.isNotBlank() }
                            ?: "document.documentElement.outerHTML"
                        currentView.evaluateJavascript(script) { raw ->
                            val decoded = decodeJsStringResult(raw)
                            val cookies = runCatching { CookieManager.getInstance().getCookie(finalUrl).orEmpty() }.getOrDefault("")
                            resultDeferred.complete(
                                LegadoBackstageWebViewResult(
                                    finalUrl = finalUrl,
                                    body = decoded,
                                    statusCode = 200,
                                    cookies = cookies,
                                    sniffedResourceUrls = sniffedUrls.toList()
                                )
                            )
                        }
                    }
                    if (request.delayMs > 0) {
                        mainHandler.postDelayed(finishAction, request.delayMs.toLong())
                    } else {
                        finishAction.run()
                    }
                }
            }

            if (request.headers.isNotEmpty()) {
                webView.loadUrl(request.url, request.headers)
            } else {
                webView.loadUrl(request.url)
            }
        }

        val outcome = withTimeoutOrNull(request.timeoutMs.coerceAtLeast(1_000L)) {
            resultDeferred.await()
        } ?: LegadoBackstageWebViewResult(
            finalUrl = request.url,
            body = "",
            statusCode = 504,
            sniffedResourceUrls = sniffedUrls.toList()
        )

        withContext(Dispatchers.Main) {
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.destroy()
            }
        }
        return outcome
    }

    companion object {
        /** Allows only external `http`/`https` URLs and blocks `file://`, `content://`, and loopback/link-local hosts. */
        fun isAllowedWebViewUrl(rawUrl: String): Boolean =
            LegadoUrlSafetyGuard.isAllowedExternalUrl(rawUrl, allowLoopback = false)

        internal fun decodeJsStringResult(raw: String?): String {
            if (raw.isNullOrEmpty() || raw == "null") return ""
            return runCatching {
                LegadoBookSource.legadoJson.parseToJsonElement(raw).jsonPrimitive.content
            }.getOrElse { raw.trim('"') }
        }
    }
}
