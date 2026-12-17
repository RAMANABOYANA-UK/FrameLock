package com.framelock.core.continuity

import com.framelock.core.model.LegalSide
import com.framelock.core.model.PlanSource
import com.framelock.core.model.ScreenDirection
import com.framelock.core.model.ShotSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptParserTest {

    private val validCloudJson = """
        {
          "sceneTitle": "Rooftop Confrontation",
          "actorAName": "Maya",
          "actorBName": "Arjun",
          "shots": [
            {
              "shotNumber": 1,
              "title": "Rooftop Wide",
              "shotSize": "WIDE",
              "angle": "EYE_LEVEL",
              "subject": "BOTH",
              "legalSide": "RIGHT",
              "notes": "Establish skyline"
            },
            {
              "shotNumber": 2,
              "title": "Maya Close-Up",
              "shotSize": "CLOSE_UP",
              "angle": "EYE_LEVEL",
              "subject": "ACTOR_A",
              "legalSide": "RIGHT",
              "notes": "Maya confronts Arjun"
            }
          ]
        }
    """.trimIndent()

    private fun buildJsonWithShots(count: Int, shotSize: String = "MEDIUM", extraField: String = ""): String {
        val shotsJson = (1..count).joinToString(",") { n ->
            """
            {
              "shotNumber": $n,
              "title": "Shot $n",
              "shotSize": "$shotSize",
              "angle": "EYE_LEVEL",
              "subject": "ACTOR_A",
              "legalSide": "RIGHT",
              "notes": "Note $n"$extraField
            }
            """.trimIndent()
        }
        return """
            {
              "sceneTitle": "Generated Scene",
              "actorAName": "Maya",
              "actorBName": "Arjun",
              "shots": [$shotsJson]
            }
        """.trimIndent()
    }

    @Test
    fun `valid strict json parses into scene plan with derived screen directions`() = runBlocking {
        var sentUserPrompt = ""
        val parser = ScriptParser(transport = object : ScriptModelTransport {
            override suspend fun completeJson(systemPrompt: String, userPrompt: String): String {
                sentUserPrompt = userPrompt
                return validCloudJson
            }
        })

        val result = parser.parseScript("MAYA: Why did you come here?\nARJUN: Because I had to.")

        assertFalse(result.usedFallback)
        assertEquals(1, result.attemptsUsed)
        assertEquals(PlanSource.CLOUD_PARSED, result.scenePlan.source)
        assertEquals("Rooftop Confrontation", result.scenePlan.title)
        assertEquals(2, result.scenePlan.shots.size)
        assertEquals(ShotSize.CLOSE_UP, result.scenePlan.shots[1].shotSize)
        assertEquals(ScreenDirection.LEFT_TO_RIGHT, result.scenePlan.shots[1].expectedEyeline)
        assertTrue(sentUserPrompt.contains("MAYA: Why did you come here?"))
    }

    @Test
    fun `json wrapped in code fence with preamble sentence parses on first attempt`() = runBlocking {
        var calls = 0
        val parser = ScriptParser(transport = object : ScriptModelTransport {
            override suspend fun completeJson(systemPrompt: String, userPrompt: String): String {
                calls++
                return "Here is the shot plan you requested:\n```json\n$validCloudJson\n```\nHope this helps!"
            }
        })

        val result = parser.parseScript("MAYA: Ready?")
        assertEquals(1, calls)
        assertEquals(1, result.attemptsUsed)
        assertFalse(result.usedFallback)
        assertEquals("Rooftop Confrontation", result.scenePlan.title)
    }

    @Test
    fun `OVER-THE-SHOULDER and over the shoulder both map to OVER_THE_SHOULDER`() = runBlocking {
        val hyphenJson = buildJsonWithShots(1, shotSize = "OVER-THE-SHOULDER")
        val spaceJson = buildJsonWithShots(1, shotSize = "over the shoulder")

        val p1 = ScriptParser(object : ScriptModelTransport {
            override suspend fun completeJson(systemPrompt: String, userPrompt: String) = hyphenJson
        }).parseScript("MAYA: Hi.")
        val p2 = ScriptParser(object : ScriptModelTransport {
            override suspend fun completeJson(systemPrompt: String, userPrompt: String) = spaceJson
        }).parseScript("MAYA: Hi.")

        assertFalse(p1.usedFallback)
        assertFalse(p2.usedFallback)
        assertEquals(ShotSize.OVER_THE_SHOULDER, p1.scenePlan.shots.first().shotSize)
        assertEquals(ShotSize.OVER_THE_SHOULDER, p2.scenePlan.shots.first().shotSize)
    }

    @Test
    fun `13 shots is rejected and parser falls back after retry`() = runBlocking {
        var calls = 0
        val thirteenShots = buildJsonWithShots(13)
        val parser = ScriptParser(transport = object : ScriptModelTransport {
            override suspend fun completeJson(systemPrompt: String, userPrompt: String): String {
                calls++
                return thirteenShots
            }
        })

        val result = parser.parseScript("MAYA: Long scene.")
        assertEquals(2, calls)
        assertTrue(result.usedFallback)
        assertEquals(PlanSource.CLOUD_FALLBACK_DEMO, result.scenePlan.source)
        assertTrue(result.fallbackReason.orEmpty().contains("At most 12 shots"))
    }

    @Test
    fun `invalid json on first attempt triggers one retry with raw snippet and succeeds if repaired`() = runBlocking {
        var calls = 0
        var retryPrompt = ""
        val parser = ScriptParser(transport = object : ScriptModelTransport {
            override suspend fun completeJson(systemPrompt: String, userPrompt: String): String {
                calls++
                return if (calls == 1) {
                    """{"sceneTitle": "Broken", "shots": []}"""
                } else {
                    retryPrompt = userPrompt
                    validCloudJson
                }
            }
        })

        val result = parser.parseScript("MAYA: Wait.")
        assertEquals(2, calls)
        assertEquals(2, result.attemptsUsed)
        assertFalse(result.usedFallback)
        assertTrue(retryPrompt.contains("Previous response (first 500 chars):"))
        assertTrue(retryPrompt.contains("Broken"))
    }

    @Test
    fun `transport throwing CancellationException rethrows with no retry and no fallback`() = runBlocking {
        var calls = 0
        val parser = ScriptParser(transport = object : ScriptModelTransport {
            override suspend fun completeJson(systemPrompt: String, userPrompt: String): String {
                calls++
                throw CancellationException("User left screen")
            }
        })

        var caughtCancellation = false
        try {
            parser.parseScript("MAYA: Cancelled.")
        } catch (_: CancellationException) {
            caughtCancellation = true
        }

        assertTrue(caughtCancellation)
        assertEquals(1, calls)
    }

    @Test
    fun `7000-character script and multi-byte UTF-8 script over 4000 bytes fall back without calling transport`() = runBlocking {
        var calls = 0
        val parser = ScriptParser(transport = object : ScriptModelTransport {
            override suspend fun completeJson(systemPrompt: String, userPrompt: String): String {
                calls++
                return validCloudJson
            }
        })

        val longAsciiResult = parser.parseScript("A".repeat(7000))
        assertEquals(0, calls)
        assertTrue(longAsciiResult.usedFallback)
        assertEquals(0, longAsciiResult.attemptsUsed)
        assertEquals(PlanSource.CLOUD_FALLBACK_DEMO, longAsciiResult.scenePlan.source)

        // 1,600 Telugu chars = 4,800 UTF-8 bytes (> 4,000-byte cap even though char length < 4,000)
        val teluguResult = parser.parseScript("అ".repeat(1600))
        assertEquals(0, calls)
        assertTrue(teluguResult.usedFallback)
        assertEquals(0, teluguResult.attemptsUsed)
    }

    @Test
    fun `bad enum, missing field, empty list, plain text, and extra unknown fields behave properly`() = runBlocking {
        val badEnumJson = buildJsonWithShots(1, shotSize = "MEGA_ZOOM")
        val missingFieldJson = """{"sceneTitle": "No Actors", "shots": [{"shotNumber": 1, "title": "A", "shotSize": "WIDE", "subject": "BOTH", "legalSide": "RIGHT"}]}"""
        val emptyShotsJson = """{"sceneTitle": "Empty", "actorAName": "A", "actorBName": "B", "shots": []}"""
        val plainText = "Sorry, I cannot parse this script right now."

        for (bad in listOf(badEnumJson, missingFieldJson, emptyShotsJson, plainText)) {
            val res = ScriptParser(object : ScriptModelTransport {
                override suspend fun completeJson(systemPrompt: String, userPrompt: String) = bad
            }).parseScript("MAYA: Hello.")
            assertTrue("Expected fallback for payload: $bad", res.usedFallback)
        }

        val withExtraFields = buildJsonWithShots(1, extraField = """, "cameraBody": "Moto Edge 50", "focalLengthMm": 35""")
        val okRes = ScriptParser(object : ScriptModelTransport {
            override suspend fun completeJson(systemPrompt: String, userPrompt: String) = withExtraFields
        }).parseScript("MAYA: Hello.")
        assertFalse(okRes.usedFallback)
        assertEquals(1, okRes.scenePlan.shots.size)
        assertEquals(LegalSide.RIGHT, okRes.scenePlan.shots.first().legalSide)
    }

    @Test
    fun `falls back to hardcoded cafe scene when transport throws`() = runBlocking {
        val parser = ScriptParser(transport = object : ScriptModelTransport {
            override suspend fun completeJson(systemPrompt: String, userPrompt: String): String {
                error("Network timeout")
            }
        })

        val result = parser.parseScript("RIYA: Test.")
        assertTrue(result.usedFallback)
        assertEquals(2, result.attemptsUsed)
        assertEquals(DemoSceneProvider.cafeScene(PlanSource.CLOUD_FALLBACK_DEMO), result.scenePlan)
    }

    @Test
    fun `privacy statement explicitly confirms script text only`() {
        assertTrue(ScriptParser.PRIVACY_STATEMENT.contains("Script text only"))
        assertTrue(ScriptParser.PRIVACY_STATEMENT.contains("never leaves"))
    }
}
