package com.saldovault.app

import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class DatePresentationTest {
    private val at=Instant.parse("2026-01-02T00:05:06Z")
    @Test fun dateUsesTheSavedZoneAcrossMidnightAndExplicitEnglish() {
        val previous=Locale.getDefault()
        try {
            Locale.setDefault(Locale.FRENCH)
            assertEquals("Jan 1, 2026, 7:05 PM",displayDateTime(at,ZoneId.of("America/New_York"),false).replace('\u202f',' '))
            assertEquals("Jan 2, 2026, 12:05 AM",displayDateTime(at,ZoneId.of("UTC"),false).replace('\u202f',' '))
        } finally { Locale.setDefault(previous) }
    }
    @Test fun arabicIsLocalizedAndDoesNotExposeTechnicalTimestampParts() {
        val text=displayDateTime(at,ZoneId.of("America/New_York"),true)
        assertNotEquals(displayDateTime(at,ZoneId.of("America/New_York"),false),text)
        assertTrue(text.contains("2026"));assertFalse(text.contains("Jan"))
        assertFalse(text.contains("T00:05"));assertFalse(text.contains("America/"))
    }
}
