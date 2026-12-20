package com.framelock.app.ar

import com.google.ar.core.ArCoreApk.Availability
import org.junit.Assert.*
import org.junit.Test

class ArAvailabilityTest {
    @Test fun installedEnablesArWithoutInstallAction() {
        val state = classifyArAvailability(Availability.SUPPORTED_INSTALLED)
        assertEquals(ArAvailability.SUPPORTED_INSTALLED,state)
        assertTrue(state.canOpen)
        assertFalse(state.canInstall)
    }

    @Test fun missingAndOldServicesOfferInstallWithoutOpeningAr() {
        val variants = mapOf(Availability.SUPPORTED_APK_TOO_OLD to ArAvailability.SUPPORTED_APK_OLD,
            Availability.SUPPORTED_NOT_INSTALLED to ArAvailability.NOT_INSTALLED)
        for ((availability,expected) in variants) {
            val state = classifyArAvailability(availability)
            assertEquals(expected,state)
            assertFalse(state.canOpen)
            assertTrue(state.canInstall)
        }
    }

    @Test fun unsupportedDeviceOffersNeitherAction() {
        val state = classifyArAvailability(Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE)
        assertEquals(ArAvailability.UNSUPPORTED,state)
        assertFalse(state.canOpen)
        assertFalse(state.canInstall)
    }

    @Test fun pendingTimeoutErrorAndMissingValuesAreUnknown() {
        for (value in listOf(Availability.UNKNOWN_CHECKING, Availability.UNKNOWN_ERROR,
            Availability.UNKNOWN_TIMED_OUT, null)) {
            val state = classifyArAvailability(value)
            assertEquals(ArAvailability.UNKNOWN,state)
            assertFalse(state.canOpen)
            assertFalse(state.canInstall)
        }
    }
}
