package com.womensafety.eps.backend.support

import com.womensafety.eps.backend.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

internal object HttpSupport {
    private val client: HttpClient = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(20))
        .build()

    suspend fun requestText(
        uri: String,
        method: String = "GET",
        body: String? = null,
        headers: Map<String, String> = emptyMap()
    ): HttpResponse<String> = withContext(Dispatchers.IO) {
        val requestBuilder = HttpRequest.newBuilder(URI.create(uri))
            .timeout(Duration.ofSeconds(45))

        headers.forEach { (key, value) ->
            requestBuilder.header(key, value)
        }

        when (method.uppercase()) {
            "GET" -> requestBuilder.GET()
            "POST" -> {
                if (body == null) {
                    requestBuilder.POST(HttpRequest.BodyPublishers.noBody())
                } else {
                    requestBuilder.POST(HttpRequest.BodyPublishers.ofString(body))
                }
            }
            "DELETE" -> {
                if (body == null) {
                    requestBuilder.DELETE()
                } else {
                    requestBuilder.method("DELETE", HttpRequest.BodyPublishers.ofString(body))
                }
            }
            else -> requestBuilder.method(method.uppercase(), HttpRequest.BodyPublishers.ofString(body ?: ""))
        }

        client.send(requestBuilder.build(), HttpResponse.BodyHandlers.ofString())
    }

    fun parseXmlDocument(xml: String): Document? {
        return runCatching {
            val factory = DocumentBuilderFactory.newInstance()
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            factory.isNamespaceAware = false
            factory.isExpandEntityReferences = false
            val builder = factory.newDocumentBuilder()
            builder.parse(InputSource(StringReader(xml)))
        }.getOrNull()
    }

    fun textOf(element: Element?, tagName: String): String {
        if (element == null) {
            return ""
        }
        val nodes = element.getElementsByTagName(tagName)
        if (nodes.length == 0) {
            return ""
        }
        return nodes.item(0)?.textContent?.trim().orEmpty()
    }

    fun stripHtml(html: String): String = Jsoup.parse(html).text()

    fun joinNonBlank(vararg parts: String): String {
        return parts.map { it.trim() }.filter { it.isNotBlank() }.joinToString(", ")
    }

    fun urlEncode(value: String): String = java.net.URLEncoder.encode(value, Charsets.UTF_8)

    fun safeLimit(limit: Int, fallback: Int = 5, minimum: Int = 1, maximum: Int = 10): Int {
        return limit.coerceIn(minimum, maximum).takeIf { it > 0 } ?: fallback
    }

    fun userAgent(): String = AppConfig.userAgent
}
