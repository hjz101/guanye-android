package com.novelreader.app.core.providers

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Serializable
data class SourceRuleFixSuggestion(
    val fieldPath: String,
    val currentValue: String = "",
    val suggestedValue: String,
    val reason: String
)

@Serializable
data class AiSourceDiagnosticReport(
    val summary: String,
    val rootCause: String,
    val failedStage: String,
    val suggestedRuleFixes: List<SourceRuleFixSuggestion> = emptyList(),
    val usedAi: Boolean = false
)

/**
 * Diagnoses broken Legado 3.0 book sources from [DebugTraceStep] failures using
 * [AiReadingCompanionService] when configured, with a deterministic offline heuristic fallback.
 */
class BookSourceAiDiagnosticService(
    private val companionService: AiReadingCompanionService = AiReadingCompanionService()
) {
    suspend fun diagnose(
        source: LegadoBookSource,
        debugSteps: List<DebugTraceStep>,
        config: AiEndpointConfig? = null,
        userNote: String = ""
    ): AiSourceDiagnosticReport {
        if (config != null && config.isConfigured) {
            val systemPrompt = """
                你是精通阅读 3.0（Legado）书源规则的工程师。
                根据书源配置与调试步骤日志，严格输出单个 JSON 对象：
                {
                  "summary": "一句话总结修复方案",
                  "rootCause": "具体故障原因",
                  "failedStage": "搜索 / 详情 / 目录 / 正文 / 网络 之一",
                  "suggestedRuleFixes": [
                    {"fieldPath": "ruleSearch.bookList", "currentValue": "...", "suggestedValue": "...", "reason": "..."}
                  ]
                }
            """.trimIndent()

            val userPrompt = buildString {
                append("书源名称：").append(source.bookSourceName).append('\n')
                append("书源地址：").append(source.bookSourceUrl).append('\n')
                append("searchUrl：").append(source.searchUrl.orEmpty()).append('\n')
                append("ruleSearch：").append(source.ruleSearch.toString()).append('\n')
                append("ruleBookInfo：").append(source.ruleBookInfo.toString()).append('\n')
                append("ruleToc：").append(source.ruleToc.toString()).append('\n')
                append("ruleContent：").append(source.ruleContent.toString()).append('\n')
                if (userNote.isNotBlank()) {
                    append("用户补充：").append(userNote.trim()).append('\n')
                }
                append("\n调试流水线日志：\n")
                for (step in debugSteps) {
                    val mark = if (step.success) "成功" else "失败"
                    append("[").append(step.stage).append("] ").append(mark)
                        .append(" (").append(step.durationMs).append("ms): ")
                        .append(step.summary).append('\n')
                    if (step.detail.isNotBlank()) {
                        append(step.detail.take(500)).append('\n')
                    }
                }
            }

            val aiResult = companionService.completeOnce(config, systemPrompt, userPrompt, maxTokens = 2048)
            aiResult.getOrNull()?.let { raw ->
                parseAiReport(raw)?.let { return it }
            }
        }

        return diagnoseOfflineHeuristic(source, debugSteps, userNote)
    }

    fun diagnoseOfflineHeuristic(
        source: LegadoBookSource,
        debugSteps: List<DebugTraceStep>,
        userNote: String = ""
    ): AiSourceDiagnosticReport {
        val firstFailure = debugSteps.firstOrNull { !it.success }
        val combinedDetail = buildString {
            if (firstFailure != null) {
                append(firstFailure.summary).append(' ').append(firstFailure.detail)
            }
            if (userNote.isNotBlank()) append(' ').append(userNote)
        }
        val lower = combinedDetail.lowercase()
        val suggestions = mutableListOf<SourceRuleFixSuggestion>()

        // Static structural checks
        if (source.searchUrl.isNullOrBlank()) {
            suggestions.add(
                SourceRuleFixSuggestion(
                    fieldPath = "searchUrl",
                    currentValue = "",
                    suggestedValue = "/search?q={{key}}",
                    reason = "书源未配置 searchUrl，搜索阶段无法构造请求地址。"
                )
            )
        }
        if (source.ruleSearch?.bookList.isNullOrBlank()) {
            suggestions.add(
                SourceRuleFixSuggestion(
                    fieldPath = "ruleSearch.bookList",
                    currentValue = source.ruleSearch?.bookList.orEmpty(),
                    suggestedValue = ".result-list .item",
                    reason = "缺少搜索结果列表选择器 bookList。"
                )
            )
        }
        if (source.ruleToc?.chapterList.isNullOrBlank()) {
            suggestions.add(
                SourceRuleFixSuggestion(
                    fieldPath = "ruleToc.chapterList",
                    currentValue = source.ruleToc?.chapterList.orEmpty(),
                    suggestedValue = "#list dd a",
                    reason = "缺少目录列表选择器 chapterList。"
                )
            )
        }
        if (source.ruleContent?.content.isNullOrBlank()) {
            suggestions.add(
                SourceRuleFixSuggestion(
                    fieldPath = "ruleContent.content",
                    currentValue = source.ruleContent?.content.orEmpty(),
                    suggestedValue = "#content@html",
                    reason = "缺少正文内容提取规则 content。"
                )
            )
        }

        // Failure signature heuristics
        val (summary, rootCause, stage) = when {
            firstFailure == null && suggestions.isEmpty() -> Triple(
                "书源核心规则与最近一次调试均正常",
                "四阶段调试未发现报错。",
                "正常"
            )
            lower.contains("403") || lower.contains("cloudflare") || lower.contains("验证码") -> {
                if (!source.enabledCookieJar) {
                    suggestions.add(
                        SourceRuleFixSuggestion(
                            fieldPath = "enabledCookieJar",
                            currentValue = "false",
                            suggestedValue = "true",
                            reason = "开启 Cookie 持久化有助于保留站点的反爬/登录会话。"
                        )
                    )
                }
                Triple(
                    "目标站点触发反爬拦截（HTTP 403 / 验证盾）",
                    "站点返回访问拒绝或安全校验，建议开启 CookieJar、补充真实 User-Agent / Referer 或启用 webView 模式。",
                    firstFailure?.stage ?: "网络"
                )
            }
            lower.contains("timeout") || lower.contains("超时") || lower.contains("504") || lower.contains("502") -> Triple(
                "目标书源响应超时或上游网关不可用",
                "网络连接超时或目标站点 5xx 故障，建议检查域名是否更换或适当放宽限流配置。",
                firstFailure?.stage ?: "网络"
            )
            lower.contains("404") -> Triple(
                "请求路径返回 404，站点 URL 结构可能已变更",
                "当前 searchUrl / tocUrl 模板可能已失效，需核对目标站点最新路径。",
                firstFailure?.stage ?: "搜索"
            )
            lower.contains("0 本") || lower.contains("0 章") || lower.contains("空") -> {
                val failedStage = firstFailure?.stage ?: "解析"
                if (failedStage.contains("搜索")) {
                    suggestions.add(
                        SourceRuleFixSuggestion(
                            fieldPath = "ruleSearch.bookList",
                            currentValue = source.ruleSearch?.bookList.orEmpty(),
                            suggestedValue = "检查页面真实 DOM 列表容器 class/id",
                            reason = "搜索请求返回成功但列表规则匹配 0 条记录，页面 DOM 可能已改版。"
                        )
                    )
                } else if (failedStage.contains("目录")) {
                    suggestions.add(
                        SourceRuleFixSuggestion(
                            fieldPath = "ruleToc.chapterList",
                            currentValue = source.ruleToc?.chapterList.orEmpty(),
                            suggestedValue = "检查目录页真实章节列表节点",
                            reason = "目录规则未能匹配到章节链接。"
                        )
                    )
                } else if (failedStage.contains("正文")) {
                    suggestions.add(
                        SourceRuleFixSuggestion(
                            fieldPath = "ruleContent.content",
                            currentValue = source.ruleContent?.content.orEmpty(),
                            suggestedValue = "检查正文容器选择器或开启 webView 渲染",
                            reason = "正文规则提取结果为空。"
                        )
                    )
                }
                Triple(
                    "${failedStage}规则未匹配到有效内容",
                    firstFailure?.detail?.ifBlank { firstFailure.summary } ?: "页面结构与当前选择器不匹配。",
                    failedStage
                )
            }
            else -> Triple(
                "检测到 ${firstFailure?.stage ?: "规则"} 阶段异常",
                firstFailure?.detail?.ifBlank { firstFailure.summary } ?: "规则配置不完整，请按建议逐项修复。",
                firstFailure?.stage ?: "配置"
            )
        }

        return AiSourceDiagnosticReport(
            summary = summary,
            rootCause = rootCause,
            failedStage = stage,
            suggestedRuleFixes = suggestions,
            usedAi = false
        )
    }

    companion object {
        fun parseAiReport(raw: String): AiSourceDiagnosticReport? {
            var cleaned = raw.trim()
            if (cleaned.startsWith("```")) {
                val lines = cleaned.lines()
                val dropLast = if (lines.lastOrNull()?.trim()?.startsWith("```") == true) 1 else 0
                cleaned = lines.drop(1).dropLast(dropLast).joinToString("\n").trim()
            }
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val obj = runCatching {
                LegadoBookSource.legadoJson.parseToJsonElement(cleaned.substring(start, end + 1)) as? JsonObject
            }.getOrNull() ?: return null

            val summary = (obj["summary"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val rootCause = (obj["rootCause"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val failedStage = (obj["failedStage"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (summary.isEmpty() && rootCause.isEmpty()) return null

            val fixes = (obj["suggestedRuleFixes"] as? JsonArray).orEmpty().mapNotNull { elem ->
                val fObj = elem as? JsonObject ?: return@mapNotNull null
                val path = (fObj["fieldPath"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                val suggested = (fObj["suggestedValue"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (path.isEmpty() || suggested.isEmpty()) return@mapNotNull null
                SourceRuleFixSuggestion(
                    fieldPath = path,
                    currentValue = (fObj["currentValue"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                    suggestedValue = suggested,
                    reason = (fObj["reason"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                )
            }
            return AiSourceDiagnosticReport(
                summary = summary.ifEmpty { "已完成 AI 书源诊断" },
                rootCause = rootCause.ifEmpty { summary },
                failedStage = failedStage.ifEmpty { "解析" },
                suggestedRuleFixes = fixes,
                usedAi = true
            )
        }
    }
}
