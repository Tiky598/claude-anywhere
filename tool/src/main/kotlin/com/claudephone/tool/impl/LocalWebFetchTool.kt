package com.claudephone.tool.impl

import androidx.core.text.HtmlCompat
import com.claudephone.domain.tool.Tool
import com.claudephone.domain.tool.ToolContext
import com.claudephone.domain.tool.ToolExecutionResult
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Named

class LocalWebFetchTool @Inject constructor(
    @Named("localResearch") private val httpClient: OkHttpClient
) : Tool {
    override val name = "web_fetch"
    override val description = """
        Fetch a web page and return the extracted text content.
        Use this after web_search when you need the actual page contents.
    """.trimIndent()

    override val inputSchema: Map<String, Any> = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "url" to mapOf("type" to "string", "description" to "URL to fetch"),
            "prompt" to mapOf("type" to "string", "description" to "Optional fetch intent for downstream reasoning")
        ),
        "required" to listOf("url")
    )

    override val requiresPermission = false

    override suspend fun execute(input: Map<String, Any?>, context: ToolContext): ToolExecutionResult {
        val url = input["url"] as? String
            ?: return ToolExecutionResult.Error("Missing required parameter: url")
        val prompt = input["prompt"] as? String

        return try {
            executeRequest(
                request = Request.Builder()
                    .url(url)
                    .header("User-Agent", BROWSER_USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "en-US,en;q=0.9,zh-CN;q=0.8")
                    .header("Cache-Control", "no-cache")
                    .build(),
                originalUrl = url,
                prompt = prompt,
                context = context,
                sourceLabel = "direct"
            ) ?: executeRequest(
                request = Request.Builder()
                    .url(buildJinaProxyUrl(url))
                    .header("User-Agent", BROWSER_USER_AGENT)
                    .header("Accept", "text/plain, text/markdown, */*;q=0.8")
                    .build(),
                originalUrl = url,
                prompt = prompt,
                context = context,
                sourceLabel = "jina_proxy",
                treatBodyAsPlainText = true
            ) ?: ToolExecutionResult.Error("Web fetch failed: no readable content returned")
        } catch (e: Exception) {
            Timber.tag("ClaudeApi").w(e, "Local web_fetch failed for url=%s", url)
            val detail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            ToolExecutionResult.Error("Web fetch failed: $detail")
        }
    }

    private fun executeRequest(
        request: Request,
        originalUrl: String,
        prompt: String?,
        context: ToolContext,
        sourceLabel: String,
        treatBodyAsPlainText: Boolean = false
    ): ToolExecutionResult? {
        Timber.tag("ClaudeApi").d(
            "Local web_fetch source=%s request url=%s prompt=%s",
            sourceLabel,
            request.url,
            prompt
        )

        val client = httpClient.newBuilder()
            .callTimeout(if (sourceLabel == "direct") 12 else 8, TimeUnit.SECONDS)
            .build()

        client.newCall(request).execute().use { response ->
            Timber.tag("ClaudeApi").d(
                "Local web_fetch source=%s response code=%d message=%s url=%s contentType=%s",
                sourceLabel,
                response.code,
                response.message,
                response.request.url,
                response.header("Content-Type")
            )
            if (!response.isSuccessful) {
                if (sourceLabel == "direct" && response.code in listOf(401, 403, 429, 500, 502, 503)) {
                    return null
                }
                return ToolExecutionResult.Error("Fetch failed with HTTP ${response.code}")
            }

            val contentType = response.header("Content-Type").orEmpty()
            if (!treatBodyAsPlainText &&
                (contentType.contains("pdf", ignoreCase = true) || originalUrl.endsWith(".pdf", ignoreCase = true))
            ) {
                return ToolExecutionResult.Error(
                    "Local web_fetch does not support PDF parsing. Try the official server tool path on Anthropic first."
                )
            }

            val body = response.body?.string().orEmpty()
            val title = if (treatBodyAsPlainText) {
                null
            } else {
                TITLE_REGEX.find(body)?.groupValues?.getOrNull(1)?.let(::decodeHtml)?.trim()
            }
            val text = if (treatBodyAsPlainText) {
                body.replace(WHITESPACE_REGEX, " ").trim()
            } else {
                body
                    .replace(SCRIPT_REGEX, " ")
                    .replace(STYLE_REGEX, " ")
                    .replace(TAG_REGEX, " ")
                    .let(::decodeHtml)
                    .replace(WHITESPACE_REGEX, " ")
                    .trim()
            }
            Timber.tag("ClaudeApi").d(
                "Local web_fetch source=%s extracted title=%s textChars=%d for url=%s",
                sourceLabel,
                title,
                text.length,
                originalUrl
            )

            if (text.isBlank()) {
                return if (sourceLabel == "direct") null else ToolExecutionResult.Error("Fetched page had no readable text content.")
            }

            val truncatedText = text.take(context.maxOutputSizeBytes)
            val content = buildString {
                title?.let {
                    appendLine("Title: $it")
                }
                appendLine("URL: $originalUrl")
                appendLine("Source: $sourceLabel")
                prompt?.takeIf { it.isNotBlank() }?.let {
                    appendLine("Prompt: $it")
                }
                appendLine()
                appendLine(truncatedText)
            }.trim()

            return ToolExecutionResult.Success(
                content = content,
                truncated = truncatedText.length < text.length
            )
        }
    }

    private fun buildJinaProxyUrl(url: String) =
        "https://r.jina.ai/http://${url.removePrefix("https://").removePrefix("http://")}".toHttpUrl()

    private fun decodeHtml(html: String): String =
        HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()

    companion object {
        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/123.0.0.0 Mobile Safari/537.36"
        private val TITLE_REGEX = Regex(
            """<title[^>]*>(.*?)</title>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val SCRIPT_REGEX = Regex(
            """<script[\s\S]*?</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val STYLE_REGEX = Regex(
            """<style[\s\S]*?</style>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val TAG_REGEX = Regex("""<[^>]+>""")
        private val WHITESPACE_REGEX = Regex("""\s+""")
    }
}
