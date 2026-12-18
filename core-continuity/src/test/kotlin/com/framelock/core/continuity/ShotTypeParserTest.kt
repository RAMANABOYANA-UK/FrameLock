package com.framelock.core.continuity

import com.framelock.core.model.Movement
import com.framelock.core.model.ShotFormat
import com.framelock.core.model.ShotLibrary
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ShotTypeParserTest {
    private fun response(vararg ids: String?): String {
        val shots = ids.mapIndexed { i, id ->
            val field = id?.let { ""","shotTypeId":"$it"""" }.orEmpty()
            """{"shotNumber":${i + 1},"title":"View","shotSize":"WIDE","subject":"BOTH","legalSide":"LEFT"$field}"""
        }
        return """{"sceneTitle":"Park","actorAName":"A","actorBName":"B","shots":[${shots.joinToString()}]}"""
    }

    @Test fun systemPromptFitsProxyAndIncludesEntireLibrary() {
        val prompt = ScriptParser.SYSTEM_PROMPT
        assertTrue(prompt.startsWith("You are a film continuity assistant"))
        assertTrue(prompt.toByteArray().size <= 1500)
        assertTrue(prompt.contains(ShotLibrary.load().joinToString("|") { it.id }))
    }

    @Test fun legacyResponseGetsValidSizeIds() {
        val shot = ScriptParser().validateAndBuild(response(null)).shots.single()
        assertEquals("wide", shot.shotTypeId)
        assertNotNull(ShotLibrary[shot.shotTypeId])
    }

    @Test fun unknownIdRetriesAndUsesRepairedDefaults() = runBlocking {
        var calls = 0
        val parser = ScriptParser(object : ScriptModelTransport {
            override suspend fun completeJson(systemPrompt: String, userPrompt: String): String {
                if (++calls == 1) return response("invented")
                assertTrue(userPrompt.contains("invalid shotTypeId"))
                return response("pan", "vertical_safe_zones")
            }
        })
        val result = parser.parseScript("A: Walk with me.")
        assertFalse(result.usedFallback)
        assertEquals(2, calls)
        assertEquals("pan", result.scenePlan.shots.first().shotTypeId)
        assertEquals(Movement.PAN, result.scenePlan.shots.first().movement)
        assertEquals(ShotFormat.PORTRAIT_9_16, result.scenePlan.shots.last().format)
    }

    @Test fun invalidIdsFallBackAfterTwoCallsWithLibraryBackedDemo() = runBlocking {
        for (bad in listOf(response("unknown"), response(""), response("pan", null),
            response("pan").replace("\"pan\"", "null"))) {
            var calls = 0
            val parser = ScriptParser(object : ScriptModelTransport {
                override suspend fun completeJson(systemPrompt: String, userPrompt: String): String {
                    calls++
                    return bad
                }
            })
            val result = parser.parseScript("A: Hello.")
            assertTrue(result.usedFallback)
            assertEquals(2, calls)
            assertTrue(result.scenePlan.shots.all { ShotLibrary[it.shotTypeId] != null })
        }
    }
}
