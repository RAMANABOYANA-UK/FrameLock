package com.framelock.core.continuity

import com.framelock.core.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RuleIntegrationTest {
    @Test fun liveLibraryIdsHaveBothMeasurementsAndApplicableRules() {
        val missing = ShotLibrary.load().filter { it.guidanceLevel == GuidanceLevel.LIVE }.flatMap { entry ->
            entry.rules.mapNotNull { id ->
                val rule = RuleRegistry[id]
                val valid = id in LiveRuleRegistry.ids && rule != null && rule.applies(entry.defaults) &&
                    (rule != PathRule || PathRule.measurementIds[entry.defaults.movement] == id)
                if (valid) null else "${entry.id}: $id"
            }
        }
        assertTrue("Missing live implementations: $missing", missing.isEmpty())
        val downgraded = listOf("tilt", "pedestal").filter { ShotLibrary[it]?.guidanceLevel == GuidanceLevel.FRAMING_GUIDE }
        println("Downgraded to framing guides: $downgraded")
        assertEquals(2, downgraded.size)
    }

    @Test fun advisoryFailuresAndMissingDataDoNotAffectPublishedReview() {
        val actors = ActorSetup("Riya", Vec2(0.0, 0.0), "Kabir", Vec2(1.8, 0.0))
        val shot = DemoSceneProvider.cafeScene().shots[2]
        val vision = List(4) { FrameVisionObservation(it * 500L, true, -14.0, 0.28, 0.5, 0.42) }
        val poses = PoseGenerator.hold(0.9, 1.2)
        val analyzer = TakeAnalyzer()
        val review = analyzer.analyzeTake(actors, shot, poses, vision)
        // Same scored inputs, with no applicable advisory rules.
        val baseline = analyzer.analyzeTake(actors, shot.copy(angle = ShotAngle.DUTCH, movement = Movement.TILT), poses, vision)
        assertTrue(baseline.extraChecks.isEmpty())
        assertEquals(baseline, review.copy(extraChecks = emptyList()))
        val failed = analyzer.analyzeTake(actors, shot.copy(targetDistanceM = 9.0), poses, vision)
        assertEquals(100, review.totalScore)
        assertFalse(review.recommendRetake)
        assertEquals(ScoreWeights(50, 30, 20), review.weights)
        assertEquals(review.copy(extraChecks = emptyList()), failed.copy(extraChecks = emptyList()))
        assertTrue(failed.extraChecks.all { it.weight == 0 && it.earnedPoints == 0 })
        assertTrue(failed.extraChecks.single { it.checkName == "pitch" }.inconclusive)
        assertTrue(failed.extraChecks.any { it.checkName == "distance" && !it.passed && !it.inconclusive })
        assertFalse(failed.extraChecks.any { it.checkName == "line" })
        val ctx = RuleContext(actors.toSceneSetup(), shot, poses)
        assertFalse(ctx.hasPitch)
        assertFalse(ctx.hasHeight)
    }

    @Test fun missingDialogueEndpointAndInvalidCoordinatesCannotPass() {
        val setup = ActorSetup(actorA = Vec2(0.0, 0.0), actorB = Vec2(2.0, 0.0)).toSceneSetup()
        val shot = DemoSceneProvider.cafeScene().shots[2].copy(targetDistanceM = 1.0)
        val ctx = RuleContext(setup.copy(subjects = setup.subjects.take(1)), shot, PoseGenerator.hold())
        assertEquals(RuleVerdict.UNVERIFIED, DistanceRule.evaluate(ctx).verdict)
        assertEquals(RuleVerdict.UNVERIFIED, LineRule.evaluate(ctx.copy(setup = setup, poses = PoseGenerator.hold(x = Double.NaN))).verdict)
    }

    @Test fun intentionalReviewRetainsOriginalPreviousLock() = runBlocking {
        val parser = ScriptParser(object : ScriptModelTransport {
            override suspend fun completeJson(systemPrompt: String, userPrompt: String) = """
                {"sceneTitle":"Test","actorAName":"A","actorBName":"B","shots":[
                  {"shotNumber":1,"title":"First","shotTypeId":"medium","shotSize":"MEDIUM","subject":"ACTOR_A","legalSide":"RIGHT"},
                  {"shotNumber":2,"title":"Second","shotTypeId":"medium","shotSize":"MEDIUM","subject":"ACTOR_A","legalSide":"RIGHT"}]}
            """
        })
        val coordinator = ContinuityCoordinator(parser)
        assertFalse(coordinator.parseScript("A: Hi").usedFallback)
        coordinator.setActorSetup(ActorSetup(actorA = Vec2(0.0, 0.0), actorB = Vec2(2.0, 0.0)))
        assertTrue(coordinator.lockAllFromMaster(Vec2(0.0, 1.0)) is LockResult.Locked)
        assertTrue(coordinator.startTakeRecording(1))
        PoseGenerator.hold().forEach(coordinator::onCameraPose)
        val original = coordinator.stopTakeAndAnalyze(emptyList())!!.extraChecks.single { it.checkName == "thirty_degree" }
        assertFalse(original.passed)
        assertFalse(original.inconclusive)
        assertTrue(coordinator.lockShot(0, Vec2(2.0, 1.0)) is LockResult.Locked)
        assertEquals(original, coordinator.keepLatestTakeAsIntentional(2)!!.extraChecks.single { it.checkName == "thirty_degree" })
    }
}
