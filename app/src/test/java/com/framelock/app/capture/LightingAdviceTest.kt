package com.framelock.app.capture

import com.framelock.app.vision.*
import org.junit.Assert.*
import org.junit.Test

class LightingAdviceTest {
    @Test fun darkCentreAdviceRespectsIntentAndPrioritisesClipping() {
        val scene=Appearance(.22,.63,.1,.02,.04,.08,.02)
        assertTrue(scene.advice(LightIntent.BALANCED)!!.contains("centre"))
        assertNull(scene.advice(LightIntent.SILHOUETTE))
        assertNull(scene.advice(LightIntent.BACK))
        assertTrue(scene.copy(highlights=.23).advice(LightIntent.SOFT)!!.contains("bright"))
    }
}
