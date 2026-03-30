package com.claudephone.tool.impl

import androidx.core.net.toUri
import androidx.core.text.HtmlCompat
import com.claudephone.domain.tool.Tool
import com.claudephone.domain.tool.ToolContext
import com.claudephone.domain.tool.ToolExecutionResult
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.net.URLDecoder
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Named

class LocalWebSearchTool @Inject constructor(
    @Named("localResearch") private val httpClient: OkHttpClient
) : Tool {
    override val name = "web_search"
    override val description = """
        Search the public web and return a shortlist of result titles and URLs.
        Use this when you need current information, documentation, or external sources.
    """.trimIndent()

    override val inputSchema: Map<String, Any> = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "query" to mapOf("type" to "string", "description" to "Search query"),
            "allowed_domains" to mapOf(
                "type" to "array",
                "items" to mapOf("type" to "string"),
                "description" to "Only include results from these domains"
            ),
            "blocked_domains" to mapOf(
                "type" to "array",
                "items" to mapOf("type" to "string"),
                "description" to "Never include results from these domains"
            )
        ),
        "required" to listOf("query")
    )

    override val requiresPermission = false

    override suspend fun execute(input: Map<String, Any?>, context: ToolContext): ToolExecutionResult {
        val query = input["query"] as? String
            ?: return ToolExecutionResult.Error("Missing required parameter: query")
        val allowedDomains = (input["allowed_domains"] as? List<*>)?.map { it.toString().lowercase() }?.toSet().orEmpty()
        val blockedDomains = (input["blocked_domains"] as? List<*>)?.map { it.toString().lowercase() }?.toSet().orEmpty()

        val providers = listOf(
            SearchProvider(
                name = "bing_rss",
                url = "https://www.bing.com/search".toHttpUrl().newBuilder()
                    .addQueryParameter("format", "rss")
                    .addQueryParameter("cc", "us")
                    .addQueryParameter("mkt", "en-US")
                    .addQueryParameter("setlang", "en-US")
                    .addQueryParameter("q", query)
                    .build(),
                acceptHeader = "application/rss+xml, application/xml, text/xml;q=0.9, */*;q=0.8",
                parser = ::parseBingRss
            ),
            SearchProvider(
                name = "duckduckgo_html",
                url = "https://html.duckduckgo.com/html/".toHttpUrl().newBuilder()
                    .addQueryParameter("q", query)
                    .build(),
                acceptHeader = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                parser = ::parseDuckDuckGoHtml
            )
        )

        val failures = mutableListOf<String>()
        val client = httpClient.newBuilder()
            .callTimeout(12, TimeUnit.SECONDS)
            .build()

        providers.forEach { provider ->
            try {
                val request = Request.Builder()
                    .url(provider.url)
                    .header("User-Agent", BROWSER_USER_AGENT)
                    .header("Accept", provider.acceptHeader)
                    .header("Accept-Language", "en-US,en;q=0.9,zh-CN;q=0.8")
                    .header("Cache-Control", "no-cache")
                    .build()
                Timber.tag("ClaudeApi").d(
                    "Local web_search provider=%s url=%s query=%s allowed=%s blocked=%s",
                    provider.name,
                    provider.url,
                    query,
                    allowedDomains,
                    blockedDomains
                )

                client.newCall(request).execute().use { response ->
                    Timber.tag("ClaudeApi").d(
                        "Local web_search provider=%s response code=%d message=%s url=%s",
                        provider.name,
                        response.code,
                        response.message,
                        response.request.url
                    )
                    if (!response.isSuccessful) {
                        failures += "${provider.name}: HTTP ${response.code}"
                        return@use
                    }
                    val body = response.body?.string().orEmpty()
                    val results = provider.parser(body)
                        .mapNotNull { result ->
                            val normalizedUrl = result.url.normalizeResultUrl() ?: return@mapNotNull null
                            val host = normalizedUrl.toUri().host.orEmpty().lowercase()
                            if (allowedDomains.isNotEmpty() && allowedDomains.none { host == it || host.endsWith(".$it") }) {
                                return@mapNotNull null
                            }
                            if (blockedDomains.any { host == it || host.endsWith(".$it") }) {
                                return@mapNotNull null
                            }
                            result.copy(url = normalizedUrl)
                        }
                        .distinctBy { it.url }
                        .take(8)
                    Timber.tag("ClaudeApi").d(
                        "Local web_search provider=%s parsed %d results for query=%s",
                        provider.name,
                        results.size,
                        query
                    )

                    if (results.isNotEmpty()) {
                        val content = buildString {
                            appendLine("Search results for: $query")
                            appendLine()
                            results.forEachIndexed { index, result ->
                                appendLine("${index + 1}. ${result.title}")
                                appendLine("   ${result.url}")
                            }
                        }.trim()
                        return ToolExecutionResult.Success(content)
                    }

                    failures += "${provider.name}: no results"
                }
            } catch (e: Exception) {
                Timber.tag("ClaudeApi").w(e, "Local web_search provider=%s failed for query=%s", provider.name, query)
                val detail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                failures += "${provider.name}: $detail"
            }
        }

        return if (failures.all { it.endsWith("no results") }) {
            ToolExecutionResult.Success("No web search results found for: $query")
        } else {
            ToolExecutionResult.Error("Web search failed across providers: ${failures.joinToString("; ")}")
        }
    }

    private fun normalizeDuckDuckGoUrl(rawUrl: String): String? {
        val decoded = rawUrl.replace("&amp;", "&")
        if (!decoded.startsWith("//duckduckgo.com/l/?")) {
            return decoded
        }
        val uri = "https:$decoded".toUri()
        val target = uri.getQueryParameter("uddg") ?: return null
        return URLDecoder.decode(target, Charsets.UTF_8.name())
    }

    private fun parseDuckDuckGoHtml(html: String): List<SearchResult> {
        return RESULT_LINK.findAll(html)
            .mapNotNull { match ->
                val rawUrl = match.groupValues[1]
                val title = decodeHtml(match.groupValues[2]).trim()
                val normalizedUrl = normalizeDuckDuckGoUrl(rawUrl) ?: return@mapNotNull null
                SearchResult(title = title, url = normalizedUrl)
            }
            .toList()
    }

    private fun parseBingRss(xml: String): List<SearchResult> {
        return BING_RSS_ITEM.findAll(xml)
            .mapNotNull { match ->
                val title = decodeHtml(match.groupValues[1]).trim()
                val link = decodeHtml(match.groupValues[2]).trim()
                if (title.isBlank() || link.isBlank()) return@mapNotNull null
                SearchResult(title = title, url = link)
            }
            .toList()
    }

    private fun String.normalizeResultUrl(): String? {
        val decoded = replace("&amp;", "&").trim()
        if (decoded.isBlank()) return null
        return normalizeDuckDuckGoUrl(decoded) ?: decoded
    }

    private fun decodeHtml(html: String): String =
        HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()

    companion object {
        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/123.0.0.0 Mobile Safari/537.36"

        private val RESULT_LINK = Regex(
            """<a[^>]*class="[^"]*result__a[^"]*"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val BING_RSS_ITEM = Regex(
            """<item>\s*<title>(.*?)</title>\s*<link>(.*?)</link>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
    }
}

private data class SearchProvider(
    val name: String,
    val url: okhttp3.HttpUrl,
    val acceptHeader: String,
    val parser: (String) -> List<SearchResult>
)

private data class SearchResult(
    val title: String,
    val url: String
)
