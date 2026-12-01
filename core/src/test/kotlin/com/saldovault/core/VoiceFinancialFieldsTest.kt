package com.saldovault.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceFinancialFieldsTest {
    @Test fun recognizesBilingualNumbersAndPreservesArabicEvidenceOffsets() {
        val examples = listOf(
            Triple("دفعت مِئَة جُنَيْهًا كاش", 10_000L, Currency.EGP),
            Triple("دفعت مِئَتَا جنيهًا نقدي", 20_000L, Currency.EGP),
            Triple("دفعت اثنتا عشرة دولارًا كاش", 1_200L, Currency.USD),
            Triple("دفعت إحدى عشرة جنيهًا نقدي", 1_100L, Currency.EGP),
            Triple("دفعت تلاتين dollars in cash for groceries", 3_000L, Currency.USD),
            Triple("I paid خمستاشر جنيه in cash for lunch", 1_500L, Currency.EGP),
            Triple("اشتريت قهوة خمسة دولارات كاش", 500L, Currency.USD),
            Triple("I spent fourteen dollars in cash", 1_400L, Currency.USD)
        )
        for ((text, minor, currency) in examples) {
            val candidate = FinancialParser.parse(text, emptyList(), emptyList(), emptyList()).single()
            assertEquals(text, Money(minor, currency), candidate.amount)
            assertEquals(text, EntryKind.EXPENSE, candidate.kind)
            assertEquals(text, PaymentMethod.CASH, candidate.method)
            assertFalse(text, "number_phrase_needs_review" in candidate.issues)
            assertTrue(text, text.substring(candidate.evidenceStart, candidate.evidenceEnd).contains(' '))
            assertFalse(candidate.canAutoPost(false, true, false))
        }
    }

    @Test fun keepsUnsupportedInflectionsFromBecomingAnExplicitCurrency() {
        val note = "دفعت عشرين جنيهاوي كاش"
        val candidate = FinancialParser.parse(note, emptyList(), emptyList(), emptyList()).single()
        assertEquals(null, candidate.amount)
        assertTrue("currency_not_stated" in candidate.issues)
    }
}
