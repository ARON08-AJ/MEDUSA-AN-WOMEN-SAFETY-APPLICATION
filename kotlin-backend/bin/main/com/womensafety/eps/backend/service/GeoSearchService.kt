package com.womensafety.eps.backend.service

import com.fasterxml.jackson.databind.JsonNode
import com.womensafety.eps.backend.AppConfig
import com.womensafety.eps.backend.BulkPoiMetrics
import com.womensafety.eps.backend.GeocodeResult
import com.womensafety.eps.backend.NearbyPoisResponse
import com.womensafety.eps.backend.PoiEntry
import com.womensafety.eps.backend.ReverseGeocodeResult
import com.womensafety.eps.backend.SearchResponse
import com.womensafety.eps.backend.SearchResult
import com.womensafety.eps.backend.SegmentData
import com.womensafety.eps.backend.WebData
import com.womensafety.eps.backend.JsonSupport
import com.womensafety.eps.backend.support.HttpSupport
import java.util.LinkedHashMap
import java.util.concurrent.ConcurrentHashMap
import org.w3c.dom.Element
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object GeoSearchService {
    private val searchCache = ConcurrentHashMap<String, List<SearchResult>>()

    suspend fun geocodePlaces(query: String, limit: Int): List<GeocodeResult> {
        val safeLimit = limit.coerceIn(1, 10)
        val url = buildString {
            append("https://nominatim.openstreetmap.org/search")
            append("?format=jsonv2")
            append("&q=")
            append(HttpSupport.urlEncode(query))
            append("&limit=")
            append(safeLimit)
            append("&addressdetails=1")
            append("&countrycodes=in")
        }

        val response = HttpSupport.requestText(
            uri = url,
            headers = mapOf("User-Agent" to HttpSupport.userAgent())
        )

        if (response.statusCode() != 200) {
            throw IllegalStateException("Geocoding service unavailable")
        }

        val payload = JsonSupport.mapper.readTree(response.body())
        if (!payload.isArray) {
            return emptyList()
        }

        return payload.mapNotNull { item ->
            val displayName = item.path("display_name").asText("")
            val address = item.path("address")
            val name = displayName.split(",").firstOrNull()?.trim().takeUnless { it.isNullOrBlank() }
                ?: item.path("name").asText("").takeUnless { it.isBlank() }
                ?: "Unknown place"
            val region = listOf(
                address.path("city").asText(""),
                address.path("town").asText(""),
                address.path("village").asText(""),
                address.path("county").asText(""),
                address.path("state").asText("")
            ).firstOrNull { it.isNotBlank() }

            val lat = item.path("lat").asText("").toDoubleOrNull() ?: return@mapNotNull null
            val lng = item.path("lon").asText("").toDoubleOrNull() ?: return@mapNotNull null

            GeocodeResult(
                name = name,
                region = region,
                lat = lat,
                lng = lng,
                displayName = displayName.takeIf { it.isNotBlank() }
            )
        }.take(safeLimit)
    }

    suspend fun reverseGeocode(lat: Double, lng: Double): ReverseGeocodeResult {
        val url = "https://photon.komoot.io/reverse?lat=$lat&lon=$lng"
        return try {
            val response = HttpSupport.requestText(
                uri = url,
                headers = mapOf("User-Agent" to HttpSupport.userAgent())
            )

            if (response.statusCode() != 200) {
                return ReverseGeocodeResult()
            }

            val payload = JsonSupport.mapper.readTree(response.body())
            val features = payload.path("features")
            if (!features.isArray || features.isEmpty) {
                return ReverseGeocodeResult()
            }

            val properties = features[0].path("properties")
            var road = properties.path("name").asText("")
            if (road.isBlank()) {
                road = properties.path("street").asText("")
            }
            var suburb = properties.path("district").asText("")
            if (suburb.isBlank()) {
                suburb = properties.path("locality").asText("")
            }
            val city = properties.path("city").asText("").ifBlank { properties.path("county").asText("") }
            val state = properties.path("state").asText("")
            if (road.isBlank() && suburb.isNotBlank()) {
                road = suburb
                suburb = ""
            }
            val displayName = listOfNotNull(
                road.takeIf { it.isNotBlank() },
                suburb.takeIf { it.isNotBlank() },
                city.takeIf { it.isNotBlank() }
            ).joinToString(", ")

            ReverseGeocodeResult(
                road = road,
                suburb = suburb,
                city = city,
                state = state,
                displayName = displayName
            )
        } catch (_: Exception) {
            ReverseGeocodeResult()
        }
    }

    suspend fun search(query: String): SearchResponse {
        val normalizedQuery = query.trim()
        val cached = searchCache[normalizedQuery]
        if (cached != null) {
            return SearchResponse(query = normalizedQuery, results = cached)
        }

        val results = LinkedHashMap<String, SearchResult>()

        runCatching { searchDuckDuckGoLite(normalizedQuery) }.getOrElse { emptyList() }.forEach { item ->
            results.putIfAbsent(item.url, item)
        }
        runCatching { searchGoogleNewsRss(normalizedQuery) }.getOrElse { emptyList() }.forEach { item ->
            results.putIfAbsent(item.url, item)
        }
        runCatching { searchBingNewsRss(normalizedQuery) }.getOrElse { emptyList() }.forEach { item ->
            results.putIfAbsent(item.url, item)
        }
        runCatching { searchWikipedia(normalizedQuery) }.getOrElse { emptyList() }.take(2).forEach { item ->
            results.putIfAbsent(item.url, item)
        }

        val unique = results.values.take(AppConfig.maxSearchResults * 4)
        searchCache[normalizedQuery] = unique
        return SearchResponse(query = normalizedQuery, results = unique)
    }

    suspend fun searchDuckDuckGoLite(query: String): List<SearchResult> {
        if (query.isBlank()) {
            return emptyList()
        }

        val requestBody = "q=${HttpSupport.urlEncode(query)}"
        val response = HttpSupport.requestText(
            uri = "https://lite.duckduckgo.com/lite/",
            method = "POST",
            body = requestBody,
            headers = mapOf(
                "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36",
                "Content-Type" to "application/x-www-form-urlencoded"
            )
        )

        if (response.statusCode() != 200) {
            return emptyList()
        }

        val document = org.jsoup.Jsoup.parse(response.body())
        val links = document.select("a.result-link")
        val snippets = document.select("td.result-snippet")
        val results = mutableListOf<SearchResult>()

        links.take(AppConfig.maxSearchResults).forEachIndexed { index, element ->
            val title = element.text().trim()
            val url = element.attr("href").trim()
            if (title.isBlank() || url.isBlank()) {
                return@forEachIndexed
            }
            val snippet = snippets.getOrNull(index)?.text()?.trim().orEmpty()
            results.add(
                SearchResult(
                    title = title,
                    url = url,
                    snippet = snippet.take(500),
                    source = "DuckDuckGo"
                )
            )
        }

        return results
    }

    suspend fun searchWikipedia(query: String): List<SearchResult> {
        if (query.isBlank()) {
            return emptyList()
        }

        val response = HttpSupport.requestText(
            uri = buildString {
                append("https://en.wikipedia.org/w/api.php")
                append("?action=query&list=search&srlimit=3&format=json&srsearch=")
                append(HttpSupport.urlEncode(query))
            },
            headers = mapOf("User-Agent" to HttpSupport.userAgent())
        )

        if (response.statusCode() != 200) {
            return emptyList()
        }

        val payload = JsonSupport.mapper.readTree(response.body())
        val searchResults = payload.path("query").path("search")
        if (!searchResults.isArray) {
            return emptyList()
        }

        return searchResults.mapNotNull { item ->
            val title = item.path("title").asText("").trim()
            if (title.isBlank()) {
                return@mapNotNull null
            }
            val snippet = HttpSupport.stripHtml(item.path("snippet").asText("")).take(500)
            SearchResult(
                title = "[Wikipedia] $title",
                url = "https://en.wikipedia.org/wiki/${title.replace(" ", "_")}",
                snippet = snippet,
                source = "Wikipedia"
            )
        }
    }

    suspend fun searchGoogleNewsRss(query: String): List<SearchResult> {
        if (query.isBlank()) {
            return emptyList()
        }

        val response = HttpSupport.requestText(
            uri = "https://news.google.com/rss/search?q=${HttpSupport.urlEncode(query)}&hl=en-IN&gl=IN&ceid=IN:en",
            headers = mapOf("User-Agent" to HttpSupport.userAgent())
        )

        if (response.statusCode() != 200) {
            return emptyList()
        }

        return parseRssResults(response.body(), defaultSource = "Google News")
            .map { result -> result.copy(title = "[${result.source}] ${result.title}") }
    }

    suspend fun searchBingNewsRss(query: String): List<SearchResult> {
        if (query.isBlank()) {
            return emptyList()
        }

        val response = HttpSupport.requestText(
            uri = "https://www.bing.com/news/search?q=${HttpSupport.urlEncode(query)}&format=rss",
            headers = mapOf("User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
        )

        if (response.statusCode() != 200) {
            return emptyList()
        }

        return parseRssResults(response.body(), defaultSource = "Bing News")
            .map { result -> result.copy(title = "[${result.source}] ${result.title}") }
    }

    suspend fun nearbyPois(lat: Double, lng: Double, radiusM: Int = 1000): NearbyPoisResponse {
        val query = """
            [out:json][timeout:10];
            (
              node["amenity"="police"](around:$radiusM,$lat,$lng);
              node["amenity"="hospital"](around:$radiusM,$lat,$lng);
              node["amenity"="clinic"](around:$radiusM,$lat,$lng);
              node["amenity"="restaurant"](around:$radiusM,$lat,$lng);
              node["amenity"="hotel"](around:$radiusM,$lat,$lng);
              node["shop"](around:$radiusM,$lat,$lng);
            );
            out body;
        """.trimIndent()

        return try {
            val response = HttpSupport.requestText(
                uri = "https://overpass-api.de/api/interpreter",
                method = "POST",
                body = query,
                headers = mapOf("User-Agent" to HttpSupport.userAgent())
            )

            if (response.statusCode() != 200) {
                return NearbyPoisResponse()
            }

            val payload = JsonSupport.mapper.readTree(response.body())
            val elements = payload.path("elements")
            if (!elements.isArray) {
                return NearbyPoisResponse()
            }

            val police = mutableListOf<PoiEntry>()
            val hospitals = mutableListOf<PoiEntry>()
            val restaurants = mutableListOf<PoiEntry>()
            val shops = mutableListOf<PoiEntry>()

            val seenIds = mutableSetOf<Long>()
            elements.forEach { element ->
                val id = element.path("id").asLong(-1)
                if (id == -1L || !seenIds.add(id)) {
                    return@forEach
                }
                val tags = element.path("tags")
                val elLat = element.path("lat").asDouble(Double.NaN)
                val elLng = element.path("lon").asDouble(Double.NaN)
                if (elLat.isNaN() || elLng.isNaN()) {
                    return@forEach
                }

                val dist = haversineMeters(lat, lng, elLat, elLng)
                val entry = PoiEntry(
                    name = tags.path("name").asText(tags.path("amenity").asText("Unknown")).ifBlank { "Unknown" },
                    phone = tags.path("phone").asText(tags.path("contact:phone").asText(tags.path("website").asText(""))),
                    distanceM = dist,
                    website = tags.path("website").asText("")
                )
                when {
                    tags.path("amenity").asText("") == "police" -> police.add(entry)
                    tags.path("amenity").asText("") in setOf("hospital", "clinic") -> hospitals.add(entry)
                    tags.path("amenity").asText("") in setOf("restaurant", "hotel", "cafe", "bar") -> restaurants.add(entry)
                    tags.path("shop").asText("").isNotBlank() -> shops.add(entry)
                }
            }

            NearbyPoisResponse(
                police = police.sortedBy { it.distanceM },
                hospitals = hospitals.sortedBy { it.distanceM },
                restaurants = restaurants.sortedBy { it.distanceM },
                shops = shops.sortedBy { it.distanceM }
            )
        } catch (_: Exception) {
            NearbyPoisResponse()
        }
    }

    suspend fun placesBulk(coords: List<List<Double>>): List<BulkPoiMetrics> {
        if (coords.isEmpty()) {
            return emptyList()
        }

        val query = buildString {
            append("[out:json][timeout:25];\n(")
            coords.forEach { coord ->
                val lat = coord.getOrNull(0) ?: return@forEach
                val lng = coord.getOrNull(1) ?: return@forEach
                append("\n  node[\"amenity\"=\"bar\"](around:1000,$lat,$lng);")
                append("\n  node[\"amenity\"=\"pub\"](around:1000,$lat,$lng);")
                append("\n  node[\"shop\"=\"alcohol\"](around:1000,$lat,$lng);")
                append("\n  node[\"amenity\"=\"police\"](around:2500,$lat,$lng);")
                append("\n  node[\"amenity\"=\"hospital\"](around:2500,$lat,$lng);")
            }
            append("\n);\nout body;")
        }

        return try {
            val response = HttpSupport.requestText(
                uri = "https://overpass-api.de/api/interpreter",
                method = "POST",
                body = query,
                headers = mapOf("User-Agent" to HttpSupport.userAgent())
            )

            if (response.statusCode() != 200) {
                return coords.map { BulkPoiMetrics() }
            }

            val payload = JsonSupport.mapper.readTree(response.body())
            val elements = payload.path("elements")
            if (!elements.isArray) {
                return coords.map { BulkPoiMetrics() }
            }

            val seenIds = mutableSetOf<Long>()
            val metrics = coords.map { MutableBulkPoiMetrics() }.toMutableList()

            elements.forEach { element ->
                val id = element.path("id").asLong(-1)
                if (id == -1L || !seenIds.add(id)) {
                    return@forEach
                }

                val tags = element.path("tags")
                val elLat = element.path("lat").asDouble(Double.NaN)
                val elLng = element.path("lon").asDouble(Double.NaN)
                if (elLat.isNaN() || elLng.isNaN()) {
                    return@forEach
                }

                coords.forEachIndexed { index, coord ->
                    val coordLat = coord.getOrNull(0) ?: return@forEachIndexed
                    val coordLng = coord.getOrNull(1) ?: return@forEachIndexed
                    val distanceKm = haversineKilometers(elLat, elLng, coordLat, coordLng)
                    val amenity = tags.path("amenity").asText("")
                    val shop = tags.path("shop").asText("")

                    when {
                        (amenity in setOf("bar", "pub") || shop == "alcohol") && distanceKm <= 1.0 -> {
                            if (amenity in setOf("bar", "pub")) {
                                metrics[index].barsAndPubs += 1
                            } else if (shop == "alcohol") {
                                metrics[index].alcoholShops += 1
                            }
                        }
                        amenity == "police" && distanceKm <= 2.5 -> metrics[index].policeStations += 1
                        amenity == "hospital" && distanceKm <= 2.5 -> metrics[index].hospitals += 1
                    }
                }
            }

            metrics.map { it.toImmutable() }
        } catch (_: Exception) {
            coords.map { BulkPoiMetrics() }
        }
    }

    suspend fun proxyOrs(pathAndQuery: String, method: String, body: String? = null): Pair<Int, String> {
        val targetPath = pathAndQuery.removePrefix("/ors")
        val targetUrl = "${AppConfig.orsBaseUrl}$targetPath"
        val headers = mutableMapOf(
            "Authorization" to AppConfig.orsApiKey,
            "User-Agent" to HttpSupport.userAgent()
        )
        if (method.equals("POST", ignoreCase = true)) {
            headers["Content-Type"] = "application/json"
        }

        val response = HttpSupport.requestText(
            uri = targetUrl,
            method = method,
            body = body,
            headers = headers
        )
        return response.statusCode() to response.body()
    }

    internal suspend fun fetchSourceBundle(query: String, locationQuery: String, includeLocationQuery: Boolean = true): List<SearchResult> {
        val combined = LinkedHashMap<String, SearchResult>()
        runCatching { searchDuckDuckGoLite(query) }.getOrElse { emptyList() }.forEach { combined.putIfAbsent(it.url, it) }
        runCatching { searchWikipedia(query) }.getOrElse { emptyList() }.forEach { combined.putIfAbsent(it.url, it) }
        if (includeLocationQuery) {
            runCatching { searchDuckDuckGoLite(locationQuery) }.getOrElse { emptyList() }.forEach { combined.putIfAbsent(it.url, it) }
        }
        return combined.values.take(AppConfig.maxSearchResults * 3)
    }

    private fun parseRssResults(xml: String, defaultSource: String): List<SearchResult> {
        val document = HttpSupport.parseXmlDocument(xml) ?: return emptyList()
        val items = document.getElementsByTagName("item")
        val results = mutableListOf<SearchResult>()
        for (index in 0 until items.length) {
            val item = items.item(index) as? Element ?: continue
            val title = HttpSupport.stripHtml(HttpSupport.textOf(item, "title")).trim()
            val link = HttpSupport.textOf(item, "link").trim()
            if (title.isBlank() || link.isBlank()) {
                continue
            }
            val description = HttpSupport.stripHtml(HttpSupport.textOf(item, "description")).trim()
            val source = HttpSupport.textOf(item, "source").takeIf { it.isNotBlank() } ?: defaultSource
            val published = HttpSupport.textOf(item, "pubDate").trim()
            val snippet = if (published.isNotBlank()) {
                "$description ($published)".trim()
            } else {
                description
            }
            results.add(
                SearchResult(
                    title = title,
                    url = link,
                    snippet = snippet.take(500),
                    source = source
                )
            )
        }
        return results
    }

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Int {
        val earthRadius = 6_371_000.0
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val deltaPhi = Math.toRadians(lat2 - lat1)
        val deltaLambda = Math.toRadians(lon2 - lon1)
        val a = sin(deltaPhi / 2).let { it * it } + cos(phi1) * cos(phi2) * sin(deltaLambda / 2).let { it * it }
        return (earthRadius * 2 * atan2(sqrt(a), sqrt(1 - a))).toInt()
    }

    private fun haversineKilometers(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        return haversineMeters(lat1, lon1, lat2, lon2) / 1000.0
    }

    private data class MutableBulkPoiMetrics(
        var barsAndPubs: Int = 0,
        var alcoholShops: Int = 0,
        var policeStations: Int = 0,
        var hospitals: Int = 0
    ) {
        fun toImmutable(): BulkPoiMetrics = BulkPoiMetrics(
            barsAndPubs = barsAndPubs,
            alcoholShops = alcoholShops,
            policeStations = policeStations,
            hospitals = hospitals
        )
    }
}
