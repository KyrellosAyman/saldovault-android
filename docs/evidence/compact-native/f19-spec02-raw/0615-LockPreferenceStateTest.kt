package com.saldovault.app

import org.junit.Assert.*
import org.junit.Test

class LockPreferenceStateTest {
    private fun unlocked()=LockPreferenceState().also { assertTrue(it.applySnapshot(it.revision,false));assertFalse(it.enabled) }
    @Test fun firstReadRemainsProtectedUntilSettingsAreKnown() {
        val state=LockPreferenceState();assertTrue(state.enabled)
        assertTrue(state.applySnapshot(state.revision,false));assertFalse(state.enabled)
    }
    @Test fun staleReadCannotUndoAnEnableRequest() {
        val state=unlocked();val old=state.revision;val token=state.begin(true)
        assertFalse(state.applySnapshot(old,false));assertTrue(state.enabled)
        assertTrue(state.applySnapshot(state.revision,false));assertTrue(state.enabled)
        assertTrue(state.confirm(token));assertTrue(state.enabled)
    }
    @Test fun disableStaysProtectedUntilSuccessfulPersistence() {
        val state=LockPreferenceState();val token=state.begin(false)
        assertTrue(state.enabled);assertTrue(state.applySnapshot(state.revision,false));assertTrue(state.enabled)
        assertTrue(state.confirm(token));assertFalse(state.enabled)
    }
    @Test fun failedDisableKeepsThePreviousProtection() {
        val state=LockPreferenceState();val token=state.begin(false)
        assertTrue(state.reject(token));assertTrue(state.enabled)
    }
    @Test fun completedWriteInvalidatesEarlierReadsAndDuplicateCallbacks() {
        val state=LockPreferenceState();val token=state.begin(false);val old=state.revision
        assertTrue(state.confirm(token));assertFalse(state.applySnapshot(old,true));assertFalse(state.enabled)
        assertFalse(state.confirm(token));assertFalse(state.reject(token));assertFalse(state.enabled)
    }
    @Test fun olderCompletionCannotOverwriteTheLatestRequest() {
        val state=unlocked();val first=state.begin(true);val second=state.begin(false)
        assertFalse(state.confirm(first));assertFalse(state.reject(first));assertTrue(state.enabled)
        assertTrue(state.confirm(second));assertFalse(state.enabled)
    }
}
