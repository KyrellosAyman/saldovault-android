package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Authored text fixtures, not ASR measurements or recordings from the owner. */
@RunWith(Parameterized::class)
class MixedSentenceFinancialParsingTest(private val fixture: Fixture) {
    data class Fixture(
        val id: String,
        val text: String,
        val minor: Long? = null,
        val currency: Currency = Currency.EGP,
        val account: String = "cash-egp",
        val kind: EntryKind = EntryKind.EXPENSE,
        val requiredIssue: String? = null,
    ) { override fun toString() = id }

    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}")
        fun cases(): Collection<Array<Any>> = listOf(
            Fixture("arabic-english-item", "دفعت 185 جنيه coffee من الكاش", 18500),
            Fixture("arabic-digits-english-item", "دفعت ١٨٥ جنيه coffee كاش", 18500),
            Fixture("egyptian-number-english-item", "دفعت مية وخمسة وتمانين جنيه for coffee كاش", 18500),
            Fixture("english-number-arabic-sentence", "دفعت one hundred eighty five جنيه coffee كاش", 18500),
            Fixture("english-decimal-arabic-sentence", "دفعت fifty point five جنيه coffee كاش", 5050),
            Fixture("egyptian-half-english-sentence", "I paid خمسين ونص جنيه coffee cash", 5050),
            Fixture("english-decimal", "I paid 12.25 EGP coffee cash", 1225),
            Fixture("arabic-decimal-separator", "دفعت ١٢٫٢٥ جنيه coffee كاش", 1225),
            Fixture("arabic-account-english-item", "دفعت 200 جنيه coffee من بنك المرتب", 20000, account = "salary-bank"),
            Fixture("english-sentence-arabic-account", "I paid 200 EGP from بنك المرتب for coffee", 20000, account = "salary-bank"),
            Fixture("usd-english-number", "دفعت twenty five USD coffee cash", 2500, Currency.USD, "cash-usd"),
            Fixture("usd-arabic-currency", "دفعت 25 دولار coffee cash", 2500, Currency.USD, "cash-usd"),
            Fixture("euro-account", "I paid 30 EUR coffee with Euro bank", 3000, Currency.EUR, "euro-bank"),
            Fixture("mixed-refund", "استرداد 85 جنيه coffee كاش", 8500, kind = EntryKind.REFUND),
            Fixture("mixed-income", "استلمت two thousand جنيه salary كاش", 200000, kind = EntryKind.INCOME),
            Fixture("less-than-one-pound", "دفعت 0.50 جنيه coffee كاش", 50),
            Fixture("english-thousand-arabic-intent", "دفعت one thousand two hundred EGP coffee cash", 120000),
            Fixture("did-not-pay", "I did not pay 185 EGP coffee cash", requiredIssue = "negation_or_future_intent"),
            Fixture("did-not-spend", "I did not spend 185 EGP coffee cash", requiredIssue = "negation_or_future_intent"),
            Fixture("have-not-paid-contraction", "I haven't paid 185 EGP coffee cash", requiredIssue = "negation_or_future_intent"),
            Fixture("have-not-spent-contraction", "I haven't spent 185 EGP coffee cash", requiredIssue = "negation_or_future_intent"),
            Fixture("future-spending", "I will spend 185 EGP coffee cash", requiredIssue = "negation_or_future_intent"),
            Fixture("egyptian-unpaid", "مدفعتش 185 جنيه coffee كاش", requiredIssue = "negation_or_future_intent"),
            Fixture("egyptian-unspent", "ما صرفتش 185 جنيه coffee كاش", requiredIssue = "negation_or_future_intent"),
            Fixture("egyptian-not-paid", "مش دفعت 185 جنيه coffee كاش", requiredIssue = "negation_or_future_intent"),
            Fixture("egyptian-not-yet-paid", "لسه مدفعتش 185 جنيه coffee كاش", requiredIssue = "negation_or_future_intent"),
            Fixture("egyptian-future-payment", "هدفع 185 جنيه coffee كاش", requiredIssue = "negation_or_future_intent"),
            Fixture("correction-keeps-both-amounts-for-review", "دفعت 185 جنيه coffee كاش مش 158", requiredIssue = "multiple_amounts_require_review"),
            Fixture("transfer-not-expense", "تحويل 185 جنيه من cash إلى بنك المرتب", requiredIssue = "transfer_requires_source_and_destination"),
        ).map { arrayOf<Any>(it) }
    }

    @Test fun preservesFinancialFieldsOrRequiresReview() {
        val accounts = listOf(
            Account("cash-egp", "Cash EGP", Currency.EGP, AccountType.ASSET),
            Account("cash-usd", "Cash USD", Currency.USD, AccountType.ASSET),
            Account("salary-bank", "Salary bank", Currency.EGP, AccountType.ASSET),
            Account("euro-bank", "Euro bank", Currency.EUR, AccountType.ASSET),
        )
        val instruments = listOf(
            Instrument("cash-egp", PaymentMethod.CASH), Instrument("cash-usd", PaymentMethod.CASH),
            Instrument("salary-bank", PaymentMethod.DEBIT, aliases = listOf("بنك المرتب", "Salary bank")),
            Instrument("euro-bank", PaymentMethod.DEBIT, aliases = listOf("Euro bank", "بنك اليورو")),
        )
        val categories = listOf(Category("food", "Food", "أكل", "x", "#275F50", listOf("coffee", "قهوة")))
        val candidates = FinancialParser.parse(fixture.text, accounts, instruments, categories)
        assertFalse(fixture.id, candidates.isEmpty())
        if (fixture.requiredIssue != null) {
            candidates.forEach { candidate ->
                assertTrue("${fixture.id}: ${candidate.issues}", candidate.issues.contains(fixture.requiredIssue))
                assertFalse(fixture.id, candidate.canAutoPost(true, true, false))
            }
        } else {
            assertEquals(fixture.id, 1, candidates.size)
            val candidate = candidates.single()
            assertEquals(fixture.id, fixture.minor, candidate.amount?.minor)
            assertEquals(fixture.id, fixture.currency, candidate.amount?.currency)
            assertEquals(fixture.id, fixture.account, candidate.accountId)
            assertEquals(fixture.id, fixture.kind, candidate.kind)
            assertEquals(fixture.id, if (fixture.kind == EntryKind.INCOME) "income" else "food", candidate.categoryId)
            assertTrue("${fixture.id}: ${candidate.issues}", candidate.issues.isEmpty())
            // Syntactically clear text is still not permission to auto-post speech.
            assertFalse(fixture.id, candidate.canAutoPost(false, true, false))
            assertFalse(fixture.id, candidate.canAutoPost(true, false, false))
            assertFalse(fixture.id, candidate.canAutoPost(true, true, true))
        }
    }
}
