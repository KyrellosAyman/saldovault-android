package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

/** Authored financial text only. No recording or recognizer-accuracy claim. */
class PastPurchaseFinancialParsingTest {
    private val accounts = listOf(
        Account("cash-egp", "Cash EGP", Currency.EGP, AccountType.ASSET),
        Account("cash-usd", "Cash USD", Currency.USD, AccountType.ASSET),
        Account("salary-bank", "Salary bank", Currency.EGP, AccountType.ASSET),
    )
    private val instruments = listOf(
        Instrument("cash-egp", PaymentMethod.CASH),
        Instrument("cash-usd", PaymentMethod.CASH),
        Instrument("salary-bank", PaymentMethod.DEBIT, aliases = listOf("بنك المرتب", "Salary bank")),
    )
    private val categories = listOf(Category("food", "Food", "أكل", "x", "#275F50", listOf("coffee", "قهوة")))
    private fun parse(text: String) = FinancialParser.parse(text, accounts, instruments, categories)

    @Test fun pastPurchasesKeepAmountCurrencyAndAccount() {
        val examples = listOf(
            "I bought 185 EGP coffee cash" to "cash-egp",
            "I purchased 185 EGP coffee cash" to "cash-egp",
            "اشتريت 185 جنيه coffee كاش" to "cash-egp",
            "اشتريت185جنيه coffee كاش" to "cash-egp",
            "صرفت 185 جنيه coffee كاش" to "cash-egp",
            "اشتريت مية وخمسة وتمانين جنيه coffee كاش" to "cash-egp",
            "I bought 185 EGP coffee from بنك المرتب" to "salary-bank",
            "اشتريت 185 جنيه coffee من Salary bank" to "salary-bank",
        )
        for ((text, account) in examples) {
            val candidate = parse(text).single()
            assertEquals(text, EntryKind.EXPENSE, candidate.kind)
            assertEquals(text, Money(18500, Currency.EGP), candidate.amount)
            assertEquals(text, account, candidate.accountId)
            assertEquals(text, "food", candidate.categoryId)
            assertTrue("$text: ${candidate.issues}", candidate.issues.isEmpty())
            assertFalse(text, candidate.canAutoPost(false, true, false))
        }
    }

    @Test fun negatedAndFuturePurchasesRemainForReview() {
        val examples = listOf(
            "I didn't buy 185 EGP coffee cash",
            "I never purchased 185 EGP coffee cash",
            "I have not actually bought 185 EGP coffee cash",
            "I never said I bought 185 EGP coffee cash",
            "I would have bought 185 EGP coffee cash",
            "I will purchase 185 EGP coffee cash",
            "I am going to purchase 185 EGP coffee cash",
            "ما اشتريتش 185 جنيه coffee كاش",
            "ماشتريتش185جنيه coffee كاش",
            "مشتريتش 185 جنيه coffee كاش",
            "هشتري185جنيه coffee كاش",
            "حشتري 185 جنيه coffee كاش",
            "مش انا اللي اشتريت 185 جنيه coffee كاش",
            "ماصرفتش185جنيه coffee كاش",
            "مدفعتش185جنيه coffee كاش",
        )
        for (text in examples) {
            val candidates = parse(text)
            assertFalse(text, candidates.isEmpty())
            candidates.forEach { candidate ->
                assertTrue("$text: ${candidate.issues}", candidate.issues.contains("negation_or_future_intent"))
                assertFalse(text, candidate.canAutoPost(true, true, false))
            }
        }
    }

    @Test fun explicitlySeparatedMixedPurchasesKeepSeparateDraftCandidates() {
        for (text in listOf(
            "I bought 185 EGP coffee cash؛ واشتريت 50 جنيه قهوة كاش",
            "اشتريت 185 جنيه coffee كاش; I purchased 50 EGP coffee cash",
        )) {
            val candidates = parse(text)
            assertEquals(text, listOf(18500L, 5000L), candidates.map { it.amount?.minor })
            candidates.forEach { candidate ->
                assertEquals(text, EntryKind.EXPENSE, candidate.kind)
                assertTrue("$text: ${candidate.issues}", candidate.issues.isEmpty())
                assertFalse(text, candidate.canAutoPost(false, true, false))
            }
        }
    }

    @Test fun unrelatedArabicWordsAreNotPastPurchases() {
        for (text in listOf("تصرفت 185 جنيه coffee كاش", "اتصرفت185جنيه coffee كاش")) {
            val candidate = parse(text).single()
            assertNull(text, candidate.kind)
            assertFalse(text, candidate.canAutoPost(true, true, false))
        }
    }

    @Test fun purchaseCorrectionNeverChoosesAnAmountSilently() {
        val candidates = parse("اشتريت 185 جنيه coffee كاش مش 158")
        assertEquals(2, candidates.size)
        candidates.forEach { candidate ->
            assertTrue(candidate.issues.contains("multiple_amounts_require_review"))
            assertFalse(candidate.canAutoPost(true, true, false))
        }
    }
}
