package com.saldovault.app

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class InterfaceStateTest {
    @Test fun nestedReviewReturnsViaVoiceToTheSameLedger() {
        val path = listOf("transactions","voice","review").fold(listOf("home"), ::visitPage)
        assertEquals(listOf("home","transactions","voice"), previousPage(path))
        assertEquals(listOf("home","transactions"), previousPage(previousPage(path)))
        assertEquals(listOf("accounts"), visitPage(path, "accounts"))
        assertEquals(listOf("home"), previousPage(listOf("accounts")))
    }

    @Test fun openingSettingsTwiceDoesNotMakeALoop() {
        val trail = listOf("more","settings","manageAccounts")
        assertEquals(listOf("more","settings"), visitPage(trail,"settings"))
        assertEquals(listOf("home"),previousPage(listOf("home")))
    }

    @Test fun calendarKeepsLeapDaysAndNormalizesArabicDigits() {
        val millis = Instant.parse("2024-02-29T00:00:00Z").toEpochMilli()
        assertEquals(millis, pickerMillis("٢٠٢٤-٠٢-٢٩"))
        assertEquals("2024-02-29", pickerDay(millis))
        assertNull(pickerMillis("2026-02-29"))
        assertNull(pickerMillis(""))
        assertNull(pickerMillis("2200-01-01"))
    }

    @Test fun optionSearchMatchesVisibleLabelsAndPreservesDuplicateNames() {
        val shown = listOf("internal" to "كاش ١٢ · EGP", "2" to "كاش 12 · EGP", "3" to "Bank · USD")
        assertEquals(shown.take(2), matchingChoices(shown,"egp   12"))
        assertEquals(shown.take(2), matchingChoices(shown,"كاش ۱۲"))
        assertTrue(matchingChoices(shown,"internal").isEmpty())
        assertSame(shown, matchingChoices(shown,"   "))
    }
}
