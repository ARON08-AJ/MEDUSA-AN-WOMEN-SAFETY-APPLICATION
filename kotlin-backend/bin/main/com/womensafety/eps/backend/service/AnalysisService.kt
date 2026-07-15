package com.womensafety.eps.backend.service

import com.womensafety.eps.backend.AnalyzeRequest
import com.womensafety.eps.backend.AppConfig
import com.womensafety.eps.backend.BulkPoiMetrics
import com.womensafety.eps.backend.CachedAnalysisRequest
import com.womensafety.eps.backend.GeocodeResult
import com.womensafety.eps.backend.HomeFeedFeatured
import com.womensafety.eps.backend.HomeFeedItem
import com.womensafety.eps.backend.HomeFeedRequest
import com.womensafety.eps.backend.HomeFeedResponse
import com.womensafety.eps.backend.HomeFeedSection
import com.womensafety.eps.backend.LocalSummarySubmission
import com.womensafety.eps.backend.RouteAnalysisRequest
import com.womensafety.eps.backend.RouteAnalysisResponse
import com.womensafety.eps.backend.SafetyStatus
import com.womensafety.eps.backend.SegmentData
import com.womensafety.eps.backend.SegmentResult
import com.womensafety.eps.backend.ScrapeRouteResponse
import com.womensafety.eps.backend.SearchResult
import com.womensafety.eps.backend.WebData
import com.womensafety.eps.backend.DatabaseManager
import com.womensafety.eps.backend.JsonSupport
import com.womensafety.eps.backend.support.HttpSupport
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.slf4j.LoggerFactory
import java.time.Instant
import java.util.UUID
import kotlin.math.abs

object AnalysisService {
    private val logger = LoggerFactory.getLogger(AnalysisService::class.java)

    suspend fun homeFeed(request: HomeFeedRequest): HomeFeedResponse {
        val areaLabel = normalizeAreaLabel(request.area, request.username)
        val results = collectHomeFeedSources(areaLabel, request.maxResults.coerceAtLeast(3))
        return buildHomeFeed(areaLabel, request.username, results)
    }

    suspend fun analyzeRoute(request: RouteAnalysisRequest): RouteAnalysisResponse {
        val routeId = request.routeId.ifBlank { UUID.randomUUID().toString() }
        val results = mutableListOf<SegmentResult>()

        request.segments.sortedBy { it.segmentOrder }.forEach { segment ->
            DatabaseManager.latestDecision(segment.segmentId)?.let {
                results.add(it)
                return@forEach
            }

            val webData = fetchWebDataForSegment(segment)
            val result = analyzeSegmentWithWebData(
                segmentId = segment.segmentId,
                roadName = segment.roadName,
                webData = webData,
                routeId = routeId,
                modelName = AppConfig.nvidiaAnalysisModel,
                travelHour = -1,
                poiData = emptyMap(),
                saveRouteId = routeId
            )
            results.add(result)
        }

        return RouteAnalysisResponse(
            routeId = routeId,
            segmentResults = results,
            processedAt = now()
        )
    }

    suspend fun scrapeRoute(request: RouteAnalysisRequest): ScrapeRouteResponse {
        val routeId = request.routeId.ifBlank { UUID.randomUUID().toString() }
        val segmentData = linkedMapOf<String, List<WebData>>()

        request.segments.sortedBy { it.segmentOrder }.forEach { segment ->
            segmentData[segment.segmentId] = fetchWebDataForSegment(segment)
        }

        return ScrapeRouteResponse(
            routeId = routeId,
            segmentData = segmentData
        )
    }

    suspend fun getCachedAnalysis(segmentIds: List<String>): RouteAnalysisResponse {
        val results = DatabaseManager.latestDecisions(segmentIds)
        return RouteAnalysisResponse(
            routeId = UUID.randomUUID().toString(),
            segmentResults = results,
            processedAt = now()
        )
    }

    suspend fun submitLocalSummary(summary: LocalSummarySubmission): SegmentResult {
        val result = reasonFromLocalSummary(
            segmentId = summary.segmentId,
            summary = summary.summary,
            keywords = summary.keywords,
            crimeTypes = summary.crimeTypes,
            severityHint = summary.severityHint
        )
        return result
    }

    suspend fun analyzeWebRequest(request: AnalyzeRequest): SegmentResult {
        DatabaseManager.latestDecision(request.segmentId)?.let { cached ->
            return cached
        }

        return analyzeSegmentWithWebData(
            segmentId = request.segmentId,
            roadName = request.roadName,
            webData = request.webData,
            routeId = null,
            modelName = AppConfig.nvidiaWebModel,
            travelHour = request.travelHour,
            poiData = request.poiData,
            saveRouteId = null
        )
    }

    private suspend fun fetchWebDataForSegment(segment: SegmentData): List<WebData> {
        val query = "${segment.roadName} safety crime news"
        val locationQuery = "${segment.roadName} ${segment.startLat},${segment.startLng} crime safety"
        val results = GeoSearchService.fetchSourceBundle(query, locationQuery)
        return results.map { result ->
            WebData(
                source = result.source,
                title = result.title,
                content = result.snippet,
                url = result.url
            )
        }
    }

    private suspend fun collectHomeFeedSources(areaLabel: String, maxResults: Int): List<SearchResult> = coroutineScope {
        val queries = listOf(
            "$areaLabel women safety news",
            "$areaLabel crime safety updates",
            "$areaLabel travel advisory safety"
        )

        val ddgTasks = queries.map { query ->
            async {
                runCatching { GeoSearchService.searchDuckDuckGoLite(query) }.getOrDefault(emptyList())
            }
        }
        val wikiTask = async {
            runCatching { GeoSearchService.searchWikipedia("$areaLabel safety") }.getOrDefault(emptyList())
        }

        val batches = (ddgTasks + wikiTask).awaitAll()
        val deduped = linkedMapOf<String, SearchResult>()
        batches.forEach { batch ->
            batch.forEach { result ->
                if (deduped.size < maxResults && !deduped.containsKey(result.url)) {
                    deduped[result.url] = result
                }
            }
        }

        deduped.values.take(maxResults)
    }

    private fun buildHomeFeed(areaLabel: String, username: String?, results: List<SearchResult>): HomeFeedResponse {
        val displayName = humanizeUsername(username)
        val featuredSource = results.firstOrNull()
        val featuredDescription = normalizeSnippet(featuredSource?.snippet.orEmpty())

        val featured = HomeFeedFeatured(
            id = "featured_home_feed",
            title = "Latest safety news for $areaLabel",
            subtitle = "Hello $displayName • personalized bulletin",
            description = featuredDescription.ifBlank {
                "Recent area-based advisories and public updates for $areaLabel."
            },
            previewUrl = "",
            badge = "Live"
        )

        val localUpdates = buildItemsFromResults(results.take(3), "local", areaLabel).ifEmpty {
            fallbackItems(areaLabel, "local")
        }
        val newsDigest = buildItemsFromResults(results.drop(3).take(3), "news", areaLabel).ifEmpty {
            fallbackItems(areaLabel, "news")
        }

        val recommendedActions = listOf(
            HomeFeedItem(
                id = "action_1",
                title = "Open map before travel",
                subtitle = "Check the safest route for your area",
                cardTint = safeCardTint(3),
                progress = 0.24f,
                isLive = false
            ),
            HomeFeedItem(
                id = "action_2",
                title = "Share your journey",
                subtitle = "Send live trip details to trusted contacts",
                cardTint = safeCardTint(4),
                progress = 0.20f,
                isLive = false
            ),
            HomeFeedItem(
                id = "action_3",
                title = "Emergency trigger ready",
                subtitle = "Power + volume shortcut remains active",
                cardTint = safeCardTint(5),
                progress = 0.16f,
                isLive = true
            )
        )

        return HomeFeedResponse(
            featured = featured,
            rails = listOf(
                HomeFeedSection(
                    id = "local_updates",
                    title = "Top updates near $areaLabel",
                    items = localUpdates
                ),
                HomeFeedSection(
                    id = "recommended_actions",
                    title = "Recommended for you",
                    items = recommendedActions
                ),
                HomeFeedSection(
                    id = "news_digest",
                    title = "News digest for $areaLabel",
                    items = newsDigest
                )
            ),
            updatedAt = now(),
            sourceArea = areaLabel
        )
    }

    private suspend fun analyzeSegmentWithWebData(
        segmentId: String,
        roadName: String,
        webData: List<WebData>,
        routeId: String?,
        modelName: String,
        travelHour: Int,
        poiData: Map<String, Int>,
        saveRouteId: String?
    ): SegmentResult {
        val contextText = buildSegmentContext(webData)
        val parsed = callNvidiaModel(
            prompt = buildAnalysisPrompt(roadName, contextText, poiData, travelHour),
            model = modelName,
            maxTokens = 2048
        )

        val result = parsed?.let {
            SegmentResult(
                segmentId = segmentId,
                safetyStatus = it.safetyStatus,
                confidence = it.confidence,
                summary = it.summary,
                keywords = it.keywords,
                crimeTypes = it.crimeTypes,
                explanation = it.explanation,
                sourcesCount = webData.size
            )
        } ?: fallbackDecision(
            segmentId = segmentId,
            roadName = roadName,
            contextText = contextText,
            poiData = poiData,
            travelHour = travelHour,
            sourcesCount = webData.size
        )

        val reasoningContent = parsed?.reasoningContent
        DatabaseManager.saveDecision(
            segmentId = segmentId,
            routeId = saveRouteId ?: routeId,
            result = result,
            reasoningContent = reasoningContent,
            modelUsed = modelName
        )
        return result
    }

    private suspend fun reasonFromLocalSummary(
        segmentId: String,
        summary: String,
        keywords: List<String>,
        crimeTypes: List<String>,
        severityHint: String?
    ): SegmentResult {
        val prompt = buildLocalSummaryPrompt(summary, keywords, crimeTypes, severityHint)
        val parsed = callNvidiaModel(prompt = prompt, model = AppConfig.nvidiaAnalysisModel, maxTokens = 1024)

        val result = parsed?.let {
            SegmentResult(
                segmentId = segmentId,
                safetyStatus = it.safetyStatus,
                confidence = it.confidence,
                summary = it.summary.ifBlank { summary.take(200) },
                keywords = if (it.keywords.isNotEmpty()) it.keywords else keywords,
                crimeTypes = if (it.crimeTypes.isNotEmpty()) it.crimeTypes else crimeTypes,
                explanation = it.explanation,
                sourcesCount = 1
            )
        } ?: fallbackLocalSummaryDecision(segmentId, summary, keywords, crimeTypes, severityHint)

        DatabaseManager.saveDecision(
            segmentId = segmentId,
            routeId = null,
            result = result,
            reasoningContent = parsed?.reasoningContent,
            modelUsed = AppConfig.nvidiaAnalysisModel
        )
        DatabaseManager.saveSummary(
            segmentId = segmentId,
            rawContent = summary,
            summaryText = result.summary,
            keywords = result.keywords,
            crimeTypes = result.crimeTypes,
            severityHint = severityHint,
            modelUsed = AppConfig.nvidiaAnalysisModel
        )
        return result
    }

    private fun buildItemsFromResults(results: List<SearchResult>, prefix: String, areaLabel: String): List<HomeFeedItem> {
        val items = mutableListOf<HomeFeedItem>()
        results.forEachIndexed { index, result ->
            val subtitle = normalizeSnippet("$areaLabel • ${result.source} • ${result.snippet}").ifBlank {
                "$areaLabel • ${result.source}"
            }
            items.add(
                HomeFeedItem(
                    id = "${prefix}_${index + 1}",
                    title = result.title.ifBlank { "$prefix update ${index + 1}" },
                    subtitle = subtitle,
                    cardTint = safeCardTint(index),
                    progress = (0.82f - (index * 0.18f)).coerceIn(0.08f, 0.92f),
                    isLive = index == 0
                )
            )
        }
        return items
    }

    private fun fallbackItems(areaLabel: String, titlePrefix: String): List<HomeFeedItem> {
        return listOf(
            HomeFeedItem(
                id = "${titlePrefix}_1",
                title = "$areaLabel safety briefing",
                subtitle = "$areaLabel • live advisory board",
                cardTint = safeCardTint(0),
                progress = 0.78f,
                isLive = true
            ),
            HomeFeedItem(
                id = "${titlePrefix}_2",
                title = "$areaLabel commute watch",
                subtitle = "$areaLabel • route attention",
                cardTint = safeCardTint(1),
                progress = 0.52f,
                isLive = false
            ),
            HomeFeedItem(
                id = "${titlePrefix}_3",
                title = "$areaLabel community alerts",
                subtitle = "$areaLabel • neighborhood update",
                cardTint = safeCardTint(2),
                progress = 0.31f,
                isLive = false
            )
        )
    }

    private fun safeCardTint(index: Int): Int {
        val palette = listOf(
            0xFF0F4C81.toInt(),
            0xFF124E66.toInt(),
            0xFF2F3E75.toInt(),
            0xFF4A2F73.toInt(),
            0xFF5F3A64.toInt(),
            0xFF5E3C2A.toInt(),
            0xFF204B5A.toInt(),
            0xFF145A78.toInt(),
            0xFF1E4E3D.toInt()
        )
        return palette[index % palette.size]
    }

    private fun normalizeSnippet(text: String, limit: Int = 140): String {
        val cleaned = text.trim().replace(Regex("\\s+"), " ")
        return if (cleaned.length <= limit) cleaned else cleaned.take(limit - 1).trimEnd() + "…"
    }

    private fun normalizeAreaLabel(area: String?, username: String?): String {
        val cleanedArea = area?.trim().orEmpty()
        if (cleanedArea.isNotBlank()) {
            return cleanedArea
        }
        val cleanedUser = username?.trim().orEmpty()
        return if (cleanedUser.isNotBlank()) cleanedUser else "your area"
    }

    private fun humanizeUsername(username: String?): String {
        val cleaned = username?.trim().orEmpty()
        if (cleaned.isBlank()) {
            return "there"
        }
        return cleaned.replaceFirstChar { char -> if (char.isLowerCase()) char.titlecase() else char.toString() }
    }

    private fun buildSegmentContext(webData: List<WebData>): String {
        if (webData.isEmpty()) {
            return "No web data available."
        }

        return webData.take(8).mapIndexed { index, item ->
            "Source ${index + 1}:\nTitle: ${item.title}\nContent: ${item.content.take(400)}"
        }.joinToString("\n---\n")
    }

    private fun buildAnalysisPrompt(
        roadName: String,
        context: String,
        poiData: Map<String, Int>,
        travelHour: Int
    ): String {
        val resolvedTime = if (travelHour < 0) Instant.now().atZone(java.time.ZoneId.systemDefault()).hour else travelHour
        val timeContext = describeTimeContext(resolvedTime)
        val barsCount = poiData["bars_and_pubs"] ?: 0
        val alcoholCount = poiData["alcohol_shops"] ?: 0
        val policeCount = poiData["police_stations"] ?: 0
        val hospitalsCount = poiData["hospitals"] ?: 0
        val sourcesCount = context.lines().count { it.startsWith("Source ") }

        return """
            You are a practical, experienced local woman evaluating road safety in India. Make a balanced, realistic judgment — not paranoid, not naive.

            LOCATION: $roadName

            TRAVEL TIME: $timeContext

            INFRASTRUCTURE AROUND THIS SPOT:
            - $barsCount bars/pubs (risk: drunk people at night)
            - $alcoholCount liquor shops (risk: drunk people)
            - $policeCount police stations (PROTECTIVE: you can run there if in danger)
            - $hospitalsCount hospitals/clinics (PROTECTIVE: emergency help is available)

            NEWS ARTICLES ABOUT THIS AREA ($sourcesCount found):
            $context

            CRITICAL RULES FOR YOUR JUDGMENT:
            1. TIME IS EVERYTHING: If it is NIGHT (8PM-6AM), you must be MUCH stricter. A road that is SAFE at noon can be UNSAFE at midnight.
            2. NO POLICE + NIGHT = DANGER: If there are 0 police stations nearby AND it is nighttime, this is a serious red flag. A woman alone cannot get help quickly.
            3. CRIME NEWS + NIGHT + NO POLICE = UNSAFE: If news reports mention crimes against women in this district AND it is nighttime AND there are no police stations, classify as UNSAFE. Period.
            4. ISOLATED HIGHWAY AT NIGHT = UNSAFE: Long stretches of highway (like NH roads) at night with no police, no hospitals = UNSAFE. These are where most highway crimes occur.
            5. BARS + NIGHT = HIGH RISK: Even 1-2 bars at night means drunk men on the road. With no police nearby, this is UNSAFE.
            6. DAYTIME IS FORGIVING: During the day, roads are generally safe if there are no ongoing dangers or heavy crime reports. Lack of police/hospitals during the daytime does NOT automatically make it CAUTION or UNSAFE if the area is otherwise normal.

            CLASSIFICATION RULES:
            - SAFE: Daytime with no specific crime risks or hazards. (Lack of police during the day is fine). At night, ONLY classify as SAFE if it's a very active, highly policed commercial center.
            - CAUTION: Nighttime on a normal road (meaning you must be vigilant), OR Daytime with some known risks/isolated stretches.
            - UNSAFE: Night + no police + crime reports or isolated highway, OR Any time + high risk elements (many bars/liquor) with crime news.
            Respond ONLY with this JSON (no markdown, no thinking tags):
            {"safety_status": "SAFE|CAUTION|UNSAFE", "confidence": 0.0-1.0, "summary": "One natural sentence", "explanation": "2-3 sentences with critical reasoning about whether a woman alone would be safe HERE at THIS TIME, citing news sources and infrastructure", "keywords": ["keyword1"], "crime_types": ["type1"]}
        """.trimIndent()
    }

    private fun buildLocalSummaryPrompt(
        summary: String,
        keywords: List<String>,
        crimeTypes: List<String>,
        severityHint: String?
    ): String {
        return """
            You are analyzing a road segment for women's safety using a summary generated by an on-device AI.

            Local AI Summary:
            $summary

            Keywords: ${keywords.joinToString(", ")}
            Crime Types: ${crimeTypes.joinToString(", ")}
            Severity Hint: ${severityHint ?: "Not specified"}

            Based on this summary, classify this road segment's safety level as:
            - SAFE: Generally safe, no significant concerns
            - CAUTION: Some concerns, advise vigilance
            - UNSAFE: High risk, recommend avoidance if possible

            Provide your decision in JSON format:
            {
                "safety_status": "SAFE|CAUTION|UNSAFE",
                "confidence": 0.0-1.0,
                "summary": "Brief explanation of the decision",
                "explanation": "Brief explanation of the decision",
                "keywords": ["keyword1", "keyword2"],
                "crime_types": ["type1", "type2"]
            }
        """.trimIndent()
    }

    private suspend fun callNvidiaModel(prompt: String, model: String, maxTokens: Int): ParsedDecision? {
        if (AppConfig.nvidiaApiKey.isBlank()) {
            return null
        }

        return try {
            val response = HttpSupport.requestText(
                uri = "${AppConfig.nvidiaBaseUrl.trimEnd('/')}/chat/completions",
                method = "POST",
                body = JsonSupport.mapper.writeValueAsString(
                    mapOf(
                        "model" to model,
                        "messages" to listOf(mapOf("role" to "user", "content" to prompt)),
                        "temperature" to 0.3,
                        "top_p" to 0.95,
                        "max_tokens" to maxTokens
                    )
                ),
                headers = mapOf(
                    "Content-Type" to "application/json",
                    "Authorization" to "Bearer ${AppConfig.nvidiaApiKey}",
                    "User-Agent" to HttpSupport.userAgent()
                )
            )

            if (response.statusCode() !in 200..299) {
                logger.warn("NVIDIA API returned status {}", response.statusCode())
                return null
            }

            val payload = JsonSupport.mapper.readTree(response.body())
            val content = payload.path("choices").firstOrNull()
                ?.path("message")
                ?.path("content")
                ?.asText("")
                .orEmpty()
            val reasoningContent = payload.path("choices").firstOrNull()
                ?.path("message")
                ?.path("reasoning_content")
                ?.asText("")
                .orEmpty()

            parseModelDecision(content, reasoningContent)
        } catch (error: Exception) {
            logger.warn("NVIDIA analysis failed: {}", error.message)
            null
        }
    }

    private fun parseModelDecision(content: String, reasoningContent: String): ParsedDecision? {
        val stripped = content.replace(Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL), "").trim()
        val jsonStart = stripped.indexOf('{')
        val jsonEnd = stripped.lastIndexOf('}')
        if (jsonStart == -1 || jsonEnd <= jsonStart) {
            return null
        }

        return runCatching {
            val tree = JsonSupport.mapper.readTree(stripped.substring(jsonStart, jsonEnd + 1))
            val status = runCatching {
                SafetyStatus.valueOf(tree.path("safety_status").asText("UNKNOWN").uppercase())
            }.getOrDefault(SafetyStatus.UNKNOWN)
            ParsedDecision(
                safetyStatus = status,
                confidence = tree.path("confidence").asDouble(0.5).toFloat().coerceIn(0f, 1f),
                summary = tree.path("summary").asText("").take(200),
                explanation = tree.path("explanation").asText("").ifBlank { tree.path("summary").asText("") },
                keywords = tree.path("keywords").takeIf { it.isArray }?.mapNotNull { it.asText().takeIf { text -> text.isNotBlank() } }.orEmpty(),
                crimeTypes = tree.path("crime_types").takeIf { it.isArray }?.mapNotNull { it.asText().takeIf { text -> text.isNotBlank() } }.orEmpty(),
                reasoningContent = reasoningContent.takeIf { it.isNotBlank() }
            )
        }.getOrNull()
    }

    private fun fallbackDecision(
        segmentId: String,
        roadName: String,
        contextText: String,
        poiData: Map<String, Int>,
        travelHour: Int,
        sourcesCount: Int
    ): SegmentResult {
        val resolvedHour = if (travelHour < 0) Instant.now().atZone(java.time.ZoneId.systemDefault()).hour else travelHour
        val keywords = extractRiskKeywords("$roadName $contextText")
        val riskScore = calculateRiskScore(roadName, contextText, keywords, poiData, resolvedHour)
        val status = when {
            riskScore >= 0.72f -> SafetyStatus.UNSAFE
            riskScore >= 0.45f -> SafetyStatus.CAUTION
            else -> SafetyStatus.SAFE
        }
        val confidence = (0.55f + abs(riskScore - 0.5f) * 0.7f).coerceIn(0.55f, 0.96f)
        val summary = when {
            keywords.isNotEmpty() -> "Local analysis found ${keywords.take(3).joinToString(", ")} indicators near $roadName."
            status == SafetyStatus.UNSAFE -> "$roadName shows elevated safety risk signals."
            status == SafetyStatus.CAUTION -> "$roadName needs caution and active monitoring."
            else -> "$roadName does not show strong risk indicators right now."
        }
        val explanation = buildString {
            append(describeTimeContext(resolvedHour).description)
            append(' ')
            append("Risk score ${(riskScore * 100).toInt()}%. ")
            append(
                when (status) {
                    SafetyStatus.UNSAFE -> "This segment has elevated risk signals."
                    SafetyStatus.CAUTION -> "This segment needs caution and active monitoring."
                    else -> "No strong risk indicators were found right now."
                }
            )
        }
        return SegmentResult(
            segmentId = segmentId,
            safetyStatus = status,
            confidence = confidence,
            summary = summary,
            keywords = keywords.distinct().take(6),
            crimeTypes = keywords.filter { it in crimeTypeKeywords }.distinct().take(6),
            explanation = explanation,
            sourcesCount = sourcesCount
        )
    }

    private fun fallbackLocalSummaryDecision(
        segmentId: String,
        summary: String,
        keywords: List<String>,
        crimeTypes: List<String>,
        severityHint: String?
    ): SegmentResult {
        val summaryLower = summary.lowercase()
        val severityLower = severityHint?.lowercase().orEmpty()
        val riskScore = buildList {
            if (summaryLower.contains("unsafe") || summaryLower.contains("danger")) add(0.35f)
            if (summaryLower.contains("crime") || summaryLower.contains("assault") || summaryLower.contains("harass")) add(0.30f)
            if (severityLower.contains("high")) add(0.20f)
            if (severityLower.contains("medium")) add(0.10f)
            if (severityLower.contains("low")) add(-0.05f)
        }.sum().coerceIn(0f, 1f)

        val status = when {
            riskScore >= 0.72f -> SafetyStatus.UNSAFE
            riskScore >= 0.45f -> SafetyStatus.CAUTION
            else -> SafetyStatus.SAFE
        }
        val confidence = (0.55f + abs(riskScore - 0.5f) * 0.7f).coerceIn(0.55f, 0.96f)
        val explanation = when (status) {
            SafetyStatus.UNSAFE -> "The local summary suggests a high-risk segment that should be avoided if possible."
            SafetyStatus.CAUTION -> "The local summary suggests some concerns, so active vigilance is recommended."
            else -> "The local summary does not show strong risk indicators."
        }

        return SegmentResult(
            segmentId = segmentId,
            safetyStatus = status,
            confidence = confidence,
            summary = summary.take(200).ifBlank { "Analysis unavailable" },
            keywords = if (keywords.isNotEmpty()) keywords else extractRiskKeywords(summary),
            crimeTypes = if (crimeTypes.isNotEmpty()) crimeTypes else extractCrimeTypes(summary),
            explanation = explanation,
            sourcesCount = 1
        )
    }

    private fun extractRiskKeywords(text: String): List<String> {
        if (text.isBlank()) {
            return emptyList()
        }

        val lower = text.lowercase()
        val candidates = listOf(
            "harassment",
            "robbery",
            "stalking",
            "assault",
            "theft",
            "violence",
            "crime",
            "unsafe",
            "attack",
            "mugging",
            "kidnap",
            "molest",
            "rape",
            "night",
            "dark",
            "isolated",
            "drunk",
            "police",
            "hospital"
        )
        return candidates.filter { lower.contains(it) }
    }

    private fun extractCrimeTypes(text: String): List<String> {
        val keywords = extractRiskKeywords(text)
        return keywords.filter { it in crimeTypeKeywords }
    }

    private fun calculateRiskScore(
        roadName: String,
        contextText: String,
        keywords: List<String>,
        poiData: Map<String, Int>,
        travelHour: Int
    ): Float {
        var score = 0.18f
        val night = travelHour >= 18 || travelHour < 6
        val lateNight = travelHour >= 22 || travelHour < 4

        if (night) score += 0.25f
        if (lateNight) score += 0.10f
        score += ((poiData["bars_and_pubs"] ?: 0).coerceAtMost(5) * 0.08f)
        score += ((poiData["alcohol_shops"] ?: 0).coerceAtMost(5) * 0.05f)
        score -= ((poiData["police_stations"] ?: 0).coerceAtMost(5) * 0.05f)
        score -= ((poiData["hospitals"] ?: 0).coerceAtMost(5) * 0.03f)

        if (keywords.any { it in crimeTypeKeywords }) {
            score += 0.18f
        }
        if (contextText.contains("crime", ignoreCase = true)) {
            score += 0.08f
        }
        if (contextText.contains("harass", ignoreCase = true) || contextText.contains("assault", ignoreCase = true)) {
            score += 0.08f
        }
        if ((roadName.contains("highway", ignoreCase = true) || roadName.contains("nh", ignoreCase = true)) && night) {
            score += 0.12f
        }

        return score.coerceIn(0f, 1f)
    }

    private fun describeTimeContext(travelHour: Int): TimeContext {
        val isNight = travelHour >= 18 || travelHour < 6
        val isLateNight = travelHour >= 22 || travelHour < 4
        val isEvening = travelHour >= 18 && travelHour < 20
        val ampm = if (travelHour < 12) "AM" else "PM"
        var displayHour = travelHour % 12
        if (displayHour == 0) displayHour = 12
        val timeLabel = "$displayHour:00 $ampm"
        val description = when {
            isLateNight -> "⚠️ LATE NIGHT ($timeLabel): Streets are deserted, shops closed, minimal visibility. Even normally safe areas become risky. Police response times are longer. This is the most dangerous time for women traveling alone."
            isNight && !isEvening -> "🌙 NIGHT TIME ($timeLabel): Dark outside, reduced visibility, fewer people on streets, many shops closed. Areas near bars become riskier as drunk people appear. Isolated stretches with no street lights are dangerous."
            isEvening -> "🌆 EVENING ($timeLabel): Getting dark, visibility reducing. Streets are still somewhat active but will empty soon. This is a transitional period - areas without street lights and police become risky."
            else -> "☀️ DAYTIME ($timeLabel): Normal visibility, people around, shops open. Generally safer. Even areas with some crime history are manageable during busy hours."
        }
        return TimeContext(
            hour = travelHour,
            label = timeLabel,
            description = description,
            isNight = isNight,
            isLateNight = isLateNight,
            isEvening = isEvening
        )
    }

    private fun now(): Long = Instant.now().toEpochMilli()

    private data class TimeContext(
        val hour: Int,
        val label: String,
        val description: String,
        val isNight: Boolean,
        val isLateNight: Boolean,
        val isEvening: Boolean
    )

    private data class ParsedDecision(
        val safetyStatus: SafetyStatus,
        val confidence: Float,
        val summary: String,
        val explanation: String,
        val keywords: List<String>,
        val crimeTypes: List<String>,
        val reasoningContent: String?
    )

    private val crimeTypeKeywords = setOf(
        "harassment",
        "robbery",
        "stalking",
        "assault",
        "theft",
        "violence",
        "crime",
        "attack",
        "mugging",
        "kidnap",
        "molest",
        "rape"
    )
}
