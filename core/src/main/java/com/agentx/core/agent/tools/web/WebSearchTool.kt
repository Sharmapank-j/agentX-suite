package com.agentx.core.agent.tools.web

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

@Serializable
data class SearchCitation(
    val title: String,
    val url: String,
    val snippet: String
)

/**
 * Pure-Kotlin live web search client using DuckDuckGo HTML search (no API key required)
 * plus a clean HTML-to-text [WebPageReader].
 */
object WebSearchTool {

    suspend fun search(query: String, maxResults: Int = 5): Result<List<SearchCitation>> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            val url = URL("https://html.duckduckgo.com/html/?q=$encoded")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; AgentX)")
                connectTimeout = 10_000
                readTimeout = 10_000
            }
            val code = conn.responseCode
            require(code in 200..299) { "Web search returned HTTP $code" }
            val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseDuckDuckGoHtml(html, maxResults)
        }
    }

    private val LINK_REGEX = Regex(
        """<a[^>]*class="[^"]*result__a[^"]*"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val SNIPPET_REGEX = Regex(
        """<a[^>]*class="[^"]*result__snippet[^"]*"[^>]*>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    fun parseDuckDuckGoHtml(html: String, maxResults: Int = 5): List<SearchCitation> {
        val links = LINK_REGEX.findAll(html).toList()
        val snippets = SNIPPET_REGEX.findAll(html).toList()

        return links.take(maxResults).mapIndexed { idx, match ->
            val rawHref = decodeHtmlEntities(match.groupValues[1].trim())
            val resolvedUrl = resolveDuckDuckGoRedirect(rawHref)
            val title = stripTags(match.groupValues[2]).trim()
            val snippet = snippets.getOrNull(idx)?.let { stripTags(it.groupValues[1]).trim() }.orEmpty()
            SearchCitation(
                title = title.ifBlank { resolvedUrl },
                url = resolvedUrl,
                snippet = snippet
            )
        }
    }

    fun formatCitationsMarkdown(citations: List<SearchCitation>): String {
        if (citations.isEmpty()) return "No web results found."
        return citations.mapIndexed { idx, c ->
            val desc = if (c.snippet.isNotBlank()) " — ${c.snippet}" else ""
            "${idx + 1}. [${c.title}](${c.url})$desc"
        }.joinToString("\n")
    }

    private fun resolveDuckDuckGoRedirect(href: String): String {
        val uddgIndex = href.indexOf("uddg=")
        if (uddgIndex != -1) {
            val encodedTarget = href.substring(uddgIndex + 5).substringBefore("&")
            return runCatching { java.net.URLDecoder.decode(encodedTarget, "UTF-8") }.getOrDefault(href)
        }
        return if (href.startsWith("//")) "https:$href" else href
    }
}

object WebPageReader {

    suspend fun fetchReadableText(urlString: String, maxChars: Int = 4000): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(urlString.startsWith("http://") || urlString.startsWith("https://")) {
                "Only HTTP/HTTPS URLs are supported"
            }
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; AgentX)")
                connectTimeout = 10_000
                readTimeout = 10_000
            }
            val code = conn.responseCode
            require(code in 200..299) { "Fetch URL returned HTTP $code" }
            val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            extractReadableText(html, maxChars)
        }
    }

    private val SCRIPT_REGEX = Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE)
    private val STYLE_REGEX = Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE)
    private val NOSCRIPT_REGEX = Regex("<noscript[\\s\\S]*?</noscript>", RegexOption.IGNORE_CASE)
    private val WHITESPACE_REGEX = Regex("\\s+")

    fun extractReadableText(html: String, maxChars: Int = 4000): String {
        val noScripts = html
            .replace(SCRIPT_REGEX, " ")
            .replace(STYLE_REGEX, " ")
            .replace(NOSCRIPT_REGEX, " ")
        val cleaned = stripTags(noScripts)
            .replace(WHITESPACE_REGEX, " ")
            .trim()
        return if (cleaned.length <= maxChars) cleaned else cleaned.take(maxChars) + "..."
    }
}

private val HTML_TAG_REGEX = Regex("<[^>]+>")

internal fun stripTags(raw: String): String =
    decodeHtmlEntities(raw.replace(HTML_TAG_REGEX, " "))

internal fun decodeHtmlEntities(raw: String): String = raw
    .replace("&amp;", "&")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace("&nbsp;", " ")
