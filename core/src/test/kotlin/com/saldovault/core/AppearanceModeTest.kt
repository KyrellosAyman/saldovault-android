package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

class AppearanceModeTest {
    @Test fun missingPreferenceFollowsPhone() {
        assertFalse(AppearanceMode.fromStored(null).isDark(false))
        assertTrue(AppearanceMode.fromStored(null).isDark(true))
    }
    @Test fun unknownPreferenceFallsBackToSystem() {
        for (value in listOf("", "legacy-unknown")) assertEquals(AppearanceMode.SYSTEM, AppearanceMode.fromStored(value))
    }
    @Test fun systemModeTracksBothPhoneStates() {
        assertFalse(AppearanceMode.fromStored("system").isDark(false))
        assertTrue(AppearanceMode.fromStored("system").isDark(true))
    }
    @Test fun darkOverrideIgnoresPhoneChanges() {
        assertTrue(AppearanceMode.fromStored("dark").isDark(false))
        assertTrue(AppearanceMode.fromStored("dark").isDark(true))
    }
    @Test fun lightOverrideIgnoresPhoneChanges() {
        assertFalse(AppearanceMode.fromStored("light").isDark(false))
        assertFalse(AppearanceMode.fromStored("light").isDark(true))
    }
    @Test fun storedSelectionIsNotReplacedWithResolvedPhoneState() {
        for (mode in AppearanceMode.entries) assertEquals(mode, AppearanceMode.fromStored(mode.name.lowercase()))
    }
}
