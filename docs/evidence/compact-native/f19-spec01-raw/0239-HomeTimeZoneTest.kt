package com.saldovault.app

import com.saldovault.app.data.DocumentRow
import com.saldovault.app.data.VaultState
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.util.TimeZone
import org.junit.Assert.*
import org.junit.Test

class HomeTimeZoneTest {
    private fun state(zone:String)=VaultState(documents=listOf(DocumentRow("setting:homeTimezone","setting",zone)))
    @Test fun legacyWalletKeepsItsCalendarWhenDeviceZoneChanges() {
        val original=TimeZone.getDefault()
        try { TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));assertEquals("Africa/Cairo",VaultState().homeZone().id) }
        finally { TimeZone.setDefault(original) }
    }
    @Test fun savedHomeZoneDefinesDayAtUtcMidnightBoundary() {
        val at=Instant.parse("2026-10-25T22:30:00Z")
        assertEquals(LocalDate.parse("2026-10-25"),at.atZone(state("UTC").homeZone()).toLocalDate())
        assertEquals(LocalDate.parse("2026-10-26"),at.atZone(state("Africa/Cairo").homeZone()).toLocalDate())
    }
    @Test fun invalidRestoredZoneIsRejectedInsteadOfChangingTheCalendar() {
        assertThrows(DateTimeException::class.java){state("Not/AZone").homeZone()}
    }
}
