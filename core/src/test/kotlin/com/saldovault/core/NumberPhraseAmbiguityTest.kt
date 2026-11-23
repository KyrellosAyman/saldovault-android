package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

/** Authored text only. Ambiguity flags are not recognizer confidence scores. */
class NumberPhraseAmbiguityTest {
    @Test fun consecutiveUnclearNumbersAreNotSilentlyTrustedAsTheirSum() {
        for (phrase in listOf("one two", "twenty thirty", "five twenty", "twenty five six", "one and twenty three", "واحد اتنين", "خمسة عشرين", "خمسة وعشرين تلاتة", "ميتين تلتمية", "fifty half", "خمسين نص")) {
            val number = NumberWords.find(phrase).single()
            assertTrue("$phrase: $number", number.ambiguous)
            val candidate = FinancialParser.parse(
                "I paid $phrase EGP coffee cash",
                listOf(Account("cash", "Cash", Currency.EGP, AccountType.ASSET)),
                listOf(Instrument("cash", PaymentMethod.CASH)),
                listOf(Category("food", "Food", "أكل", "x", "#275F50", listOf("coffee"))),
            ).single()
            assertTrue(phrase, "number_phrase_needs_review" in candidate.issues)
            assertFalse(phrase, candidate.canAutoPost(true, true, false))
        }
    }

    @Test fun usualEnglishArabicAndMixedNumberPhrasesRemainUsable() {
        for ((phrase, expected) in listOf(
            "twenty five" to "25", "one hundred twenty five" to "125",
            "two hundred and thirty five" to "235", "خمسة وعشرين" to "25",
            "مية خمسة وعشرين" to "125", "ميتين وخمسين" to "250",
            "خمس وعشرين" to "25", "خمسة عشر" to "15",
            "مية and twenty five" to "125", "fifty ونص" to "50.5",
            "fifty point two five" to "50.25", "one thousand two hundred and five" to "1205",
            "خمسين وربع" to "50.25", "fifty وربع" to "50.25", "twelve and a quarter" to "12.25",
        )) {
            val number = NumberWords.find(phrase).single()
            assertEquals(phrase, 0, expected.toBigDecimal().compareTo(number.value))
            assertFalse("$phrase: $number", number.ambiguous)
        }
    }
}
