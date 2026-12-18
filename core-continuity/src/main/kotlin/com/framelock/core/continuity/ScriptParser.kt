package com.framelock.core.continuity

import com.framelock.core.model.LegalSide
import com.framelock.core.model.PlanSource
import com.framelock.core.model.ScenePlan
import com.framelock.core.model.ShotAngle
import com.framelock.core.model.ShotLibrary
import com.framelock.core.model.ShotSize
import com.framelock.core.model.SubjectFocus
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Transport abstraction for cloud script parsing.
 * Only script text is transmitted—video footage is never uploaded.
 */
interface ScriptModelTransport {
    suspend fun completeJson(systemPrompt: String, userPrompt: String): String
}

data class ScriptParseResult(
    val scenePlan: ScenePlan,
    val attemptsUsed: Int,
    val usedFallback: Boolean,
    val fallbackReason: String? = null
)

@Serializable
internal data class RawScriptPlanDto(
    val sceneTitle: String? = null,
    val actorAName: String? = null,
    val actorBName: String? = null,
    val shots: List<RawShotDto>? = null
)

@Serializable
internal data class RawShotDto(
    val shotTypeId: String? = null,
    val shotNumber: Int? = null,
    val title: String? = null,
    val shotSize: String? = null,
    val angle: String? = null,
    val subject: String? = null,
    val legalSide: String? = null,
    val notes: String? = null
)

/**
 * Parses script text into a validated [ScenePlan] using a strict JSON schema.
 * Retries once on validation failure, then falls back to [DemoSceneProvider.cafeScene].
 */
class ScriptParser(
    private val transport: ScriptModelTransport? = null,
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = false }
) {
    companion object {
        const val MAX_SCRIPT_BYTES = 4000
        const val MAX_SHOTS = 12
        const val PRIVACY_STATEMENT =
            "Script text only is sent for shot planning. Video footage never leaves your phone."

        // The existing proxy accepts at most 1,500 UTF-8 bytes for this prompt.
        val SYSTEM_PROMPT: String by lazy {
            """
                You are a film continuity assistant. Convert the script to JSON only. Use 1-$MAX_SHOTS sequential shots from 1. Choose one option per field.
                {"sceneTitle":"string","actorAName":"string","actorBName":"string","shots":[
                {"shotNumber":1,"title":"string","shotTypeId":"${ShotLibrary.load().joinToString("|") { it.id }}",
                "shotSize":"${ShotSize.values().joinToString("|")}","angle":"${ShotAngle.values().joinToString("|")}",
                "subject":"BOTH|ACTOR_A|ACTOR_B","legalSide":"LEFT|RIGHT","notes":"string"}]}
                Include shotTypeId on every shot. Keep legalSide consistent unless crossing deliberately.
            """.trimIndent()
        }
    }

    suspend fun parseScript(scriptText: String): ScriptParseResult {
        val trimmed = scriptText.trim()
        if (trimmed.isEmpty()) {
            return ScriptParseResult(
                scenePlan = DemoSceneProvider.cafeScene(PlanSource.CLOUD_FALLBACK_DEMO),
                attemptsUsed = 0,
                usedFallback = true,
                fallbackReason = "Script text was empty; loaded offline café demo scene."
            )
        }

        if (trimmed.toByteArray(Charsets.UTF_8).size > MAX_SCRIPT_BYTES) {
            return ScriptParseResult(
                scenePlan = DemoSceneProvider.cafeScene(PlanSource.CLOUD_FALLBACK_DEMO),
                attemptsUsed = 0,
                usedFallback = true,
                fallbackReason = "Script exceeds $MAX_SCRIPT_BYTES UTF-8 bytes; paste one scene at a time."
            )
        }

        if (transport == null) {
            return ScriptParseResult(
                scenePlan = DemoSceneProvider.cafeScene(PlanSource.CLOUD_FALLBACK_DEMO),
                attemptsUsed = 0,
                usedFallback = true,
                fallbackReason = "Cloud parser not configured; loaded offline café demo scene."
            )
        }

        var lastError: String? = null
        var lastRawResponse: String? = null
        val maxAttempts = 2 // Initial attempt + 1 retry

        for (attempt in 1..maxAttempts) {
            val userPrompt = if (attempt == 1) {
                "Script text:\n$trimmed"
            } else {
                val snippet = lastRawResponse?.take(500).orEmpty()
                "Your previous JSON failed validation with error: $lastError\n" +
                    (if (snippet.isNotEmpty()) "Previous response (first 500 chars):\n$snippet\n" else "") +
                    "Return corrected JSON ONLY for this script text:\n$trimmed"
            }

            try {
                val rawResponse = transport.completeJson(SYSTEM_PROMPT, userPrompt)
                lastRawResponse = rawResponse
                val validated = validateAndBuild(rawResponse)
                return ScriptParseResult(
                    scenePlan = validated,
                    attemptsUsed = attempt,
                    usedFallback = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e.message ?: e::class.simpleName ?: "Unknown validation error"
            }
        }

        return ScriptParseResult(
            scenePlan = DemoSceneProvider.cafeScene(PlanSource.CLOUD_FALLBACK_DEMO),
            attemptsUsed = maxAttempts,
            usedFallback = true,
            fallbackReason = "Cloud validation failed after retry ($lastError); loaded offline café demo scene."
        )
    }

    internal fun validateAndBuild(rawJson: String): ScenePlan {
        val cleaned = extractJsonObject(rawJson)
        val root = json.parseToJsonElement(cleaned)
        val dto = json.decodeFromJsonElement(RawScriptPlanDto.serializer(), root)

        val sceneTitle = dto.sceneTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("Missing or blank sceneTitle")
        val actorAName = dto.actorAName?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("Missing or blank actorAName")
        val actorBName = dto.actorBName?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("Missing or blank actorBName")
        val rawShots = dto.shots?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("shots array must be non-empty")
        if (rawShots.size > MAX_SHOTS) {
            throw IllegalArgumentException("At most $MAX_SHOTS shots allowed, got ${rawShots.size}")
        }

        // Only pre-library responses omit the key on every shot. Explicit null is invalid.
        val legacy = root.jsonObject.getValue("shots").jsonArray.none { "shotTypeId" in it.jsonObject }
        val validatedShots = rawShots.mapIndexed { index, raw ->
            val shotNumber = raw.shotNumber ?: throw IllegalArgumentException("Shot[$index] missing shotNumber")
            if (shotNumber != index + 1) {
                throw IllegalArgumentException("Shot[$index] shotNumber must be ${index + 1}, got $shotNumber")
            }
            val title = raw.title?.trim()?.takeIf { it.isNotEmpty() }
                ?: throw IllegalArgumentException("Shot $shotNumber missing title")
            val shotSize = parseEnum<ShotSize>(raw.shotSize, "shotSize", shotNumber)
            val id = if (legacy) shotSize.name.lowercase() else raw.shotTypeId
                ?: throw IllegalArgumentException("Shot $shotNumber missing shotTypeId")
            val defaults = ShotLibrary[id]?.defaults
                ?: throw IllegalArgumentException("Shot $shotNumber has invalid shotTypeId '${id.take(64)}'")
            val angle = parseEnum<ShotAngle>(raw.angle ?: defaults.angle.name, "angle", shotNumber)
            val subject = parseEnum<SubjectFocus>(raw.subject, "subject", shotNumber)
            val legalSide = parseEnum<LegalSide>(raw.legalSide, "legalSide", shotNumber)
            if (legalSide == LegalSide.ON_LINE) {
                throw IllegalArgumentException("Shot $shotNumber legalSide cannot be ON_LINE")
            }

            val subjectName = when (subject) {
                SubjectFocus.BOTH -> "$actorAName & $actorBName"
                SubjectFocus.ACTOR_A -> actorAName
                SubjectFocus.ACTOR_B -> actorBName
            }
            val expectedDir = ActionLine.expectedScreenDirection(legalSide, subject)

            defaults.copy(
                shotNumber = shotNumber,
                title = title,
                shotSize = shotSize,
                angle = angle,
                subject = subject,
                subjectName = subjectName,
                expectedEyeline = expectedDir,
                expectedScreenDirection = expectedDir,
                legalSide = legalSide,
                notes = raw.notes?.trim().orEmpty()
            )
        }

        return ScenePlan(
            sceneId = "cloud-${sceneTitle.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')}",
            title = sceneTitle,
            actorAName = actorAName,
            actorBName = actorBName,
            shots = validatedShots,
            source = PlanSource.CLOUD_PARSED
        )
    }

    private inline fun <reified T : Enum<T>> parseEnum(
        rawValue: String?,
        fieldName: String,
        shotNumber: Int
    ): T {
        val normalized = rawValue?.trim()?.uppercase()?.replace(Regex("[ -]"), "_")
            ?: throw IllegalArgumentException("Shot $shotNumber missing $fieldName")
        return enumValues<T>().firstOrNull { it.name == normalized }
            ?: throw IllegalArgumentException("Shot $shotNumber has invalid $fieldName '$rawValue'")
    }

    private fun extractJsonObject(input: String): String {
        val start = input.indexOf('{')
        val end = input.lastIndexOf('}')
        require(start >= 0 && end > start) { "Response contains no JSON object" }
        return input.substring(start, end + 1)
    }
}
