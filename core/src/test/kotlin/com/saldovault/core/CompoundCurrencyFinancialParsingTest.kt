package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

/** Authored text fixtures, not recordings or recognition-accuracy measurements. */
class CompoundCurrencyFinancialParsingTest {
    private val accounts = listOf(
        Account("cash-egp", "Cash EGP", Currency.EGP, AccountType.ASSET),
        Account("cash-usd", "Cash USD", Currency.USD, AccountType.ASSET),
        Account("cash-eur", "Cash EUR", Currency.EUR, AccountType.ASSET),
    )
    private val instruments = accounts.map { Instrument(it.id, PaymentMethod.CASH) }
    private val categories = listOf(Category("food", "Food", "أكل", "x", "#275F50", listOf("coffee", "قهوة")))
    private fun parse(text: String) = FinancialParser.parse(text, accounts, instruments, categories)

    @Test fun explicitMajorAndMinorUnitsProduceOneReviewedDraftAmount() {
        val examples = listOf(
            Triple("دفعت ١٢ جنيه و ٢٥ قرش coffee كاش", 1225L, Currency.EGP),
            Triple("دفعت اتناشر جنيه وخمسة وعشرين قرش coffee كاش", 1225L, Currency.EGP),
            Triple("I paid twelve pounds and twenty five piastres coffee cash", 1225L, Currency.EGP),
            Triple("دفعت 12 EGP و twenty five قرش coffee كاش", 1225L, Currency.EGP),
            Triple("I paid 12 dollars and 25 cents coffee cash", 1225L, Currency.USD),
            Triple("دفعت twelve USD و خمسة وعشرين cents coffee كاش", 1225L, Currency.USD),
            Triple("I paid twelve euros and twenty five cents coffee cash", 1225L, Currency.EUR),
            Triple("I paid 12 EUR and 0 cents coffee cash", 1200L, Currency.EUR),
            Triple("دفعت 0 جنيه و25 قرش coffee كاش", 25L, Currency.EGP),
            Triple("دفعت اتناشر جنيه وواحد قرش coffee كاش", 1201L, Currency.EGP),
            Triple("I paid 12 EUROs AND 25 CENTS coffee cash", 1225L, Currency.EUR),
        )
        for ((text, minor, currency) in examples) {
            val candidates = parse(text)
            assertEquals("$text: $candidates", 1, candidates.size)
            val candidate = candidates.single()
            assertEquals(text, Money(minor, currency), candidate.amount)
            assertEquals(text, EntryKind.EXPENSE, candidate.kind)
            assertEquals(text, "cash-" + currency.name.lowercase(), candidate.accountId)
            assertEquals(text, "food", candidate.categoryId)
            val span = Digits.normalize(text).substring(candidate.evidenceStart, candidate.evidenceEnd)
            assertTrue("$text: $span", Regex("(?i)قرش|piastres?|cents?").containsMatchIn(span))
            assertTrue("$text: ${candidate.issues}", candidate.issues.isEmpty())
            assertFalse(text, candidate.canAutoPost(false, true, false))
            assertFalse(text, candidate.canAutoPost(true, false, false))
        }
    }

    @Test fun unlinkedOrConflictingAmountsNeverCollapseSilently() {
        for (text in listOf(
            "I paid 12 EGP coffee cash and 25 EGP coffee cash",
            "I paid 12 USD and 25 قرش coffee cash",
            "I paid 12 EGP and 125 piastres coffee cash",
            "I paid 12 EGP plus 25 piastres coffee cash",
            "I paid 12 EGP 25 piastres coffee cash",
            "I paid 12.50 EGP and 25 piastres coffee cash",
            "دفعت اتناشر جنيه واحد قرش coffee كاش",
            "دفعت اتناشر جنيه واحدة قرش coffee كاش",
            "I paid 12 EGP and 25.5 piastres coffee cash",
            "I paid 12 europe and 25 cents coffee cash",
        )) {
            val candidates = parse(text)
            assertEquals(text, 2, candidates.size)
            candidates.forEach {
                assertTrue("$text: ${it.issues}", "multiple_amounts_require_review" in it.issues)
                assertFalse(text, it.canAutoPost(true, true, false))
            }
        }
    }

    @Test fun standalonePiastresAreScaledAndConflictingUnitsStayForReview() {
        for (text in listOf("دفعت 25 قرش coffee كاش", "I paid twenty five piastres coffee cash")) {
            val candidate = parse(text).single()
            assertEquals(text, Money(25, Currency.EGP), candidate.amount)
            assertTrue("$text: ${candidate.issues}", candidate.issues.isEmpty())
            assertFalse(candidate.canAutoPost(false, true, false))
        }
        for (text in listOf("I paid USD 12 EGP coffee cash", "I paid EGP twelve USD coffee cash", "I paid EGP 25 piastres coffee cash")) {
            val candidate = parse(text).single()
            assertTrue("$text: ${candidate.issues}", "number_phrase_needs_review" in candidate.issues)
            assertFalse(candidate.canAutoPost(true, true, false))
        }
    }

    @Test fun compoundPurchaseStillRetainsNegationAndCorrectionGuards() {
        for (text in listOf(
            "I did not pay 12 EGP and 25 piastres coffee cash",
            "مدفعتش اتناشر جنيه وخمسة وعشرين قرش coffee كاش",
        )) {
            val candidate = parse(text).single()
            assertEquals(text, Money(1225, Currency.EGP), candidate.amount)
            assertTrue(text, "negation_or_future_intent" in candidate.issues)
            assertFalse(text, candidate.canAutoPost(true, true, false))
        }
        val correction = parse("دفعت 12 جنيه و25 قرش coffee كاش مش 15")
        assertEquals(2, correction.size)
        correction.forEach {
            assertTrue("multiple_amounts_require_review" in it.issues)
            assertFalse(it.canAutoPost(true, true, false))
        }
    }
}
