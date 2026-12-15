package incident.server.ai

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaJsonOutputFormat
import com.anthropic.models.beta.messages.BetaMessage
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.MessageCreateParams
import incident.core.incidents.IncidentStatistics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory

/**
 * [AiAssistant] on the Claude API (Claude Opus 5.5).
 *
 * Credentials come from the environment, as the Anthropic SDK resolves them: `ANTHROPIC_API_KEY`,
 * or on a developer machine the profile of `ant auth login`. Without credentials every call throws
 * [AiUnavailableException], and the endpoints answer 503; the rest of the server is unaffected.
 *
 * Refusals: the requests opt into the server-side fallback (`fallbacks: "default"`), so a request
 * that Claude Opus 5.5 declines is retried by a suitable model instead of failing.
 */
class ClaudeAiAssistant(
    clientFactory: () -> AnthropicClient = { AnthropicOkHttpClient.fromEnv() },
    private val model: String = DEFAULT_MODEL
) : AiAssistant {

    companion object {
        const val DEFAULT_MODEL = "claude-opus-5-5"
        private val log = LoggerFactory.getLogger(ClaudeAiAssistant::class.java)
        private val json = Json { ignoreUnknownKeys = true }
    }

    // Created on first use, so a server without credentials still starts
    private val client: AnthropicClient? by lazy {
        try {
            clientFactory()
        } catch (e: Exception) {
            log.warn("Claude API client could not be created; AI features are disabled: {}", e.message)
            null
        }
    }

    override suspend fun findSimilar(
        incident: IncidentForAi,
        candidates: List<IncidentForAi>,
        language: String
    ): List<SimilarityMatch> {
        if (candidates.isEmpty()) return emptyList()

        val input = SimilarityInput(incident.toPrompt(), candidates.map { it.toPrompt() })
        val params = baseParams()
            .system(SIMILARITY_SYSTEM_PROMPT)
            .outputConfig(
                BetaOutputConfig.builder()
                    // a judgement over a short list: low effort is enough and keeps it fast
                    .effort(BetaOutputConfig.Effort.LOW)
                    .format(BetaJsonOutputFormat.builder().schema(similaritySchema()).build())
                    .build()
            )
            .addUserMessage(
                "Answer language: ${languageName(language)}.\n\n" +
                        "Incidents (JSON):\n" + Json.encodeToString(input)
            )
            .build()

        val text = send(params)
        val answer = try {
            json.decodeFromString<SimilarityAnswer>(text)
        } catch (e: Exception) {
            throw AiUnavailableException("Claude returned an answer that could not be read", e)
        }

        // Only ids that were offered, each once: never trust an id the model might have made up
        val candidateIds = candidates.map { it.id }.toSet()
        return answer.matches
            .filter { it.id in candidateIds && it.id != incident.id }
            .distinctBy { it.id }
            .map { SimilarityMatch(it.id, it.reason.trim()) }
    }

    override suspend fun analyseStatistics(statistics: IncidentStatistics, language: String): String {
        val params = baseParams()
            .system(ANALYSIS_SYSTEM_PROMPT)
            .outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.MEDIUM).build())
            .addUserMessage(
                "Answer language: ${languageName(language)}.\n\n" +
                        "Incident statistics (JSON):\n" + Json.encodeToString(statistics.toPrompt())
            )
            .build()
        return send(params).trim()
    }

    private fun baseParams(): MessageCreateParams.Builder =
        MessageCreateParams.builder()
            .model(model)
            .maxTokens(16_000L)
            // server-side fallback when the request is declined (refusal), routed by category
            .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
            .fallbacksDefault()

    // Sends the request off the request thread (the SDK call blocks) and returns the answer text
    private suspend fun send(params: MessageCreateParams): String {
        val client = client ?: throw AiUnavailableException("No Claude API credentials configured")
        val message: BetaMessage = try {
            withContext(Dispatchers.IO) { client.beta().messages().create(params) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: UnauthorizedException) {
            // no or an invalid API key: one line is enough, the stack trace adds nothing
            log.warn("Claude API credentials missing or invalid (401); set ANTHROPIC_API_KEY")
            throw AiUnavailableException("No valid Claude API credentials", e)
        } catch (e: Exception) {
            log.warn("Claude API request failed", e)
            throw AiUnavailableException("The Claude API request failed", e)
        }

        if (message.stopReason().orElse(null) == BetaStopReason.REFUSAL) {
            log.info("Claude declined the request: {}", message.stopDetails().orElse(null))
            throw AiUnavailableException("Claude declined the request")
        }
        val text = message.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString("")
        if (text.isBlank()) throw AiUnavailableException("Claude returned no text")
        return text
    }

    private fun languageName(code: String): String = when (code.lowercase()) {
        "nl" -> "Dutch"
        "en" -> "English"
        else -> code
    }

    private fun similaritySchema(): BetaJsonOutputFormat.Schema {
        val match = mapOf(
            "type" to "object",
            "properties" to mapOf(
                "id" to mapOf("type" to "integer", "description" to "id of a candidate incident"),
                "reason" to mapOf("type" to "string", "description" to "why it is similar, one short sentence")
            ),
            "required" to listOf("id", "reason"),
            "additionalProperties" to false
        )
        return BetaJsonOutputFormat.Schema.builder()
            .putAdditionalProperty("type", JsonValue.from("object"))
            .putAdditionalProperty("properties", JsonValue.from(mapOf("matches" to mapOf("type" to "array", "items" to match))))
            .putAdditionalProperty("required", JsonValue.from(listOf("matches")))
            .putAdditionalProperty("additionalProperties", JsonValue.from(false))
            .build()
    }
}

private val SIMILARITY_SYSTEM_PROMPT = """
    You help officials of a Dutch municipality who handle incident reports from citizens (litter,
    broken street lights, nuisance, unsafe traffic situations and the like). An official is looking
    at one incident and wants to know which other reports are about the same problem, so duplicates
    can be handled together and recurring problems are noticed.

    You get that incident and a list of candidate incidents nearby. For each candidate, judge whether
    it is about the same problem as the incident: the same issue at (roughly) the same place, the
    same vehicle (license plate), or a clear repetition of the same kind of problem at that spot.
    A candidate that only shares the category or the neighbourhood is not similar.

    Return the similar candidates, most similar first, at most 5. For each, give one short sentence
    (at most 25 words) in the requested language that tells the official what connects the two,
    concretely (for example the place, the object or the license plate). Return an empty list when
    no candidate is about the same problem. Use only ids from the candidate list.
""".trimIndent()

private val ANALYSIS_SYSTEM_PROMPT = """
    You are an analyst for the team of a Dutch municipality that handles incident reports from
    citizens. Officials and administrators read your analysis on the statistics screen of their
    app, to decide where attention is needed.

    You get the current figures: totals, open and overdue incidents, average resolution time,
    counts per status, category and priority, and new reports per day for the last 14 days.
    Write a concise analysis in the requested language, at most about 250 words:
    a two-sentence summary, then what stands out in the figures, then two or three concrete
    points for attention. Use short headings and lines starting with "- "; no tables, no other
    markup. Base every statement on the figures you got and do not invent numbers; when the
    figures are too few to say something meaningful, say so.
""".trimIndent()

@Serializable
private data class PromptIncident(
    val id: Long,
    val category: String,
    val status: String,
    val description: String,
    val reportedOn: String,
    val distanceMeters: Int,
    val licensePlate: String? = null
)

@Serializable
private data class SimilarityInput(val incident: PromptIncident, val candidates: List<PromptIncident>)

@Serializable
private data class SimilarityAnswer(val matches: List<Match> = emptyList()) {
    @Serializable
    data class Match(val id: Long, val reason: String)
}

private fun IncidentForAi.toPrompt() = PromptIncident(
    id = id,
    category = category.name,
    status = status.name,
    description = description,
    reportedOn = createdAt.date.toString(),
    distanceMeters = distanceMeters,
    licensePlate = licensePlate
)

@Serializable
private data class PromptStatistics(
    val total: Int,
    val open: Int,
    val overdue: Int,
    val averageResolutionHours: Double?,
    val byStatus: Map<String, Int>,
    val byCategory: Map<String, Int>,
    val byPriority: Map<String, Int>,
    val newReportsPerDay: Map<String, Int>
)

private fun IncidentStatistics.toPrompt() = PromptStatistics(
    total = total,
    open = open,
    overdue = overdue,
    averageResolutionHours = averageResolutionTime?.inWholeMinutes?.let { kotlin.math.round(it / 6.0) / 10.0 },
    byStatus = byStatus.associate { it.status.name to it.count },
    byCategory = byCategory.associate { it.category.name to it.count },
    byPriority = byPriority.associate { it.priority.name to it.count },
    newReportsPerDay = perDay.associate { it.date.toString() to it.count }
)
