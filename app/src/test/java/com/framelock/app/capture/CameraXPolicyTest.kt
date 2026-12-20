package com.framelock.app.capture

import org.junit.Assert.*
import org.junit.Test

class CameraXPolicyTest {
    @Test fun tierNeedsSupport() {
        assertEquals(Tier.Enhanced,tier(true,true,false))
        assertEquals(Tier.Standard,tier(true,false,false))
        assertEquals(Tier.Standard,tier(false,true,false))
        assertEquals(Tier.Original,tier(true,true,true))
    }
    @Test fun zoomStaysInRange() {
        assertEquals(listOf(1f),zoomChips(1f,1.5f))
        assertEquals(listOf(.5f,1f,2f),zoomChips(.5f,8f))
    }
    @Test fun unsupportedChoiceUsesDefaultOrder() {
        val order=listOf("UHD","FHD","HD")
        assertEquals(order,orderedChoices(order,"SD"))
        assertEquals(listOf("HD","UHD","FHD"),orderedChoices(order,"HD"))
    }
}
