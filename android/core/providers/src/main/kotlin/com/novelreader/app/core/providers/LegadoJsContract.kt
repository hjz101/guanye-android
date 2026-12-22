package com.novelreader.app.core.providers

/**
 * Execution context passed to [LegadoJsEvaluator] when running `@js:`, `<js>...</js>`,
 * or JS expressions inside `{{...}}`.
 */
data class LegadoJsContext(
    val result: String,
    val rawContent: String = result,
    val baseUrl: String = "",
    val keyword: String = "",
    val page: Int = 1,
    val source: LegadoBookSource? = null,
    val book: BookDescriptor? = null,
    val variables: MutableMap<String, String> = linkedMapOf(),
    val networkClient: LegadoNetworkClient? = null,
    val ruleEngine: LegadoRuleEngine? = null,
    val timeoutMs: Long = DEFAULT_JS_TIMEOUT_MS
) {
    companion object {
        const val DEFAULT_JS_TIMEOUT_MS = 5_000L
    }
}

/**
 * Sandboxed JS evaluator interface implemented by `LegadoJsSandbox`.
 */
fun interface LegadoJsEvaluator {
    fun evaluate(script: String, context: LegadoJsContext): String
}
