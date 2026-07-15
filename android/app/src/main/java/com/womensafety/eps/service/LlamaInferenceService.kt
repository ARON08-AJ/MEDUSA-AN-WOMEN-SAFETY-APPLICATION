package com.womensafety.eps.service

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.BreakIterator
import java.util.Locale

/**
 * Kotlin-only local safety analysis engine for the Android app.
 *
 * The app remains fully usable even when no model file is present.
 * If a GGUF model is sideloaded later, this service can still detect it,
 * but the current analysis path stays self-contained in Kotlin so the app
 * can run as an individual product without external Python services.
 */
class LlamaInferenceService(private val context: Context) {

    private val TAG = "LlamaInferenceService"
    private var isModelLoaded = false

    private val modelFileName = "llama-3.2-1b-instruct-q4_k_m.gguf"
    private val tokenRegex = Regex("[A-Za-z][A-Za-z'\\-]{2,}")

    private val stopWords = setOf(
        "the", "and", "for", "with", "that", "this", "from", "are", "was", "were",
        "have", "has", "had", "into", "onto", "your", "you", "their", "there",
        "about", "after", "before", "near", "city", "road", "area", "route", "safety",
        "safe", "caution", "unsafe", "segment", "local", "report", "news", "update",
        "woman", "women", "travel", "traveling", "travelled", "journey", "place", "places"
    )

    private val riskSignals = linkedMapOf(
        "unsafe" to 8,
        "danger" to 8,
        "robbery" to 7,
        "assault" to 7,
        "harassment" to 7,
        "stalking" to 6,
        "theft" to 6,
        "attack" to 6,
        "crime" to 5,
        "threat" to 5,
        "violence" to 6,
        "dangerous" to 7,
        "deserted" to 5,
        "isolated" to 5,
        "dark" to 4,
        "poor lighting" to 5,
        "night" to 4,
        "late" to 3,
        "alcohol" to 4,
        "bar" to 4,
        "pub" to 4,
        "liquor" to 4,
        "police" to 3,
        "hospital" to 2,
        "clinic" to 2,
        "crowded" to 2,
        "busy" to 1,
        "public" to 1,
        "lit" to 2,
        "lighted" to 2
    )

    private val cautionSignals = setOf(
        "caution",
        "watch",
        "alert",
        "night",
        "late",
        "dark",
        "isolated",
        "deserted",
        "crowded",
        "busy",
        "uncertain",
        "suspicious"
    )

    private val safeSignals = setOf(
        "safe",
        "well lit",
        "busy",
        "police",
        "hospital",
        "clinic",
        "public",
        "daylight",
        "crowded",
        "market",
        "station",
        "metro"
    )

    private val modelPath: String
        get() = resolveModelFile().absolutePath

    fun isLocalModelAvailable(): Boolean = resolveModelFile().exists()

    suspend fun loadModel(): Boolean = withContext(Dispatchers.IO) {
        if (isModelLoaded) return@withContext true

        try {
            if (isLocalModelAvailable()) {
                Log.i(TAG, "Optional model file detected at: $modelPath")
            } else {
                Log.i(TAG, "No sideloaded model found at: $modelPath. Using Kotlin heuristic engine.")
            }
            isModelLoaded = true
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize local analysis engine", e)
            false
        }
    }

    suspend fun summarizeAndExtractIfAvailable(webContent: String): Pair<String, List<String>> =
        withContext(Dispatchers.Default) {
            if (!isModelLoaded && !loadModel()) {
                return@withContext fallbackSummary(webContent)
            }
            summarizeAndExtractInternal(webContent)
        }

    suspend fun summarizeAndExtract(webContent: String): Pair<String, List<String>> =
        withContext(Dispatchers.Default) {
            if (!isModelLoaded && !loadModel()) {
                return@withContext fallbackSummary(webContent)
            }
            summarizeAndExtractInternal(webContent)
        }

    private fun summarizeAndExtractInternal(webContent: String): Pair<String, List<String>> {
        val normalized = normalizeContent(webContent)

        if (normalized.isBlank()) {
            return Pair(
                "No source content was available for local safety analysis.",
                listOf("unknown")
            )
        }

        Log.d(TAG, "Running local inference on ${webContent.length} chars of text...")

        val sentences = splitSentences(normalized)
        val keywords = extractKeywords(normalized)
        val leadSentence = pickLeadSentence(sentences, keywords, normalized)
        val summary = buildSummary(leadSentence, keywords)

        return Pair(summary, keywords)
    }

    private fun fallbackSummary(webContent: String): Pair<String, List<String>> {
        val normalized = normalizeContent(webContent)
        if (normalized.isBlank()) {
            return Pair(
                "No source content was available for local safety analysis.",
                listOf("unknown")
            )
        }

        val keywords = extractKeywords(normalized).ifEmpty { listOf("caution") }
        val leadSentence = pickLeadSentence(splitSentences(normalized), keywords, normalized)

        return Pair(
            buildSummary(leadSentence, keywords),
            keywords
        )
    }

    private fun normalizeContent(content: String): String {
        return content
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun splitSentences(text: String): List<String> {
        val iterator = BreakIterator.getSentenceInstance(Locale.getDefault())
        iterator.setText(text)

        val sentences = mutableListOf<String>()
        var start = iterator.first()
        var end = iterator.next()

        while (end != BreakIterator.DONE) {
            val sentence = text.substring(start, end).trim()
            if (sentence.isNotBlank()) {
                sentences.add(sentence)
            }
            start = end
            end = iterator.next()
        }

        return sentences
    }

    private fun extractKeywords(text: String): List<String> {
        val lower = text.lowercase(Locale.getDefault())
        val directMatches = riskSignals.keys.filter { lower.contains(it) }

        val frequencyMap = linkedMapOf<String, Int>()
        tokenRegex.findAll(lower).forEach { match ->
            val token = match.value.lowercase(Locale.getDefault())
            if (token.length < 3 || token in stopWords) {
                return@forEach
            }
            frequencyMap[token] = (frequencyMap[token] ?: 0) + 1
        }

        val frequentTerms = frequencyMap.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }
            .filter { token -> token !in directMatches }

        return (directMatches + frequentTerms).distinct().take(8)
    }

    private fun pickLeadSentence(sentences: List<String>, keywords: List<String>, normalized: String): String {
        if (sentences.isEmpty()) {
            return normalized.take(180)
        }

        val best = sentences.maxByOrNull { sentence ->
            scoreSentence(sentence, keywords)
        }?.trim().orEmpty()

        return best.ifBlank { sentences.first().trim() }
    }

    private fun scoreSentence(sentence: String, keywords: List<String>): Double {
        val lower = sentence.lowercase(Locale.getDefault())
        var score = 0.0

        riskSignals.forEach { (term, weight) ->
            if (lower.contains(term)) {
                score += weight
            }
        }

        keywords.take(5).forEach { keyword ->
            if (lower.contains(keyword)) {
                score += 1.5
            }
        }

        if (lower.length in 35..220) {
            score += 1.0
        }
        if (lower.contains("night") || lower.contains("dark") || lower.contains("late")) {
            score += 1.0
        }
        if (lower.contains("police") || lower.contains("hospital") || lower.contains("clinic") || lower.contains("help")) {
            score += 0.75
        }

        return score
    }

    private fun buildSummary(leadSentence: String, keywords: List<String>): String {
        val lead = leadSentence.replace(Regex("\\s+"), " ").trim().trimEnd('.', '!', '?')
        val keywordList = keywords.take(4).joinToString(", ").ifBlank { "general safety context" }

        val tone = when {
            keywords.any { it in riskSignals.keys || it in setOf("unsafe", "danger", "robbery", "assault", "harassment", "stalking", "theft") } -> {
                "Elevated risk cues were detected."
            }
            keywords.any { it in cautionSignals } -> {
                "Caution is advised based on the available text."
            }
            keywords.any { it in safeSignals } -> {
                "The available text leans toward a safer setting."
            }
            else -> {
                "No strong danger cues were detected."
            }
        }

        return "$tone Key cues: $keywordList. $lead"
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(260)
    }

    private fun resolveModelFile(): File {
        val external = context.getExternalFilesDir(null)?.let {
            File(it, "models/$modelFileName")
        }
        val internal = File(context.filesDir, "models/$modelFileName")

        return when {
            external?.exists() == true -> external
            internal.exists() -> internal
            external != null -> external
            else -> internal
        }
    }
}