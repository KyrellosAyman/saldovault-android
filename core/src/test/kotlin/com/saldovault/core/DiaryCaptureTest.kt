package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

class DiaryCaptureTest {
    private val accounts=listOf(
        Account("cash","Cash EGP",Currency.EGP,AccountType.ASSET),
        Account("cib","CIB",Currency.EGP,AccountType.ASSET),
        Account("dollars","USD Cash",Currency.USD,AccountType.ASSET),
        Account("unmapped","Savings Bank",Currency.EGP,AccountType.ASSET),
        Account("credit","Credit Card",Currency.EGP,AccountType.LIABILITY)
    )
    private val instruments=listOf(
        Instrument("cash",PaymentMethod.CASH,aliases=listOf("Cash EGP","الكاش")),
        Instrument("cib",PaymentMethod.DEBIT,"1234",listOf("CIB","بنك سي اي بي")),
        Instrument("dollars",PaymentMethod.CASH,aliases=listOf("USD Cash")),
        Instrument("credit",PaymentMethod.CREDIT,"4321",listOf("Credit Card"))
    )
    private val categories=listOf(
        Category("food","Food","طعام","wallet","#D9B76A",listOf("coffee","قهوة")),
        Category("groceries","Groceries","البقالة","wallet","#D9B76A",listOf("groceries","بقالة")),
        Category("transport","Transport","المواصلات","wallet","#D9B76A",listOf("taxi","تاكسي")),
        Category("health","Health","الصحة","wallet","#D9B76A",listOf("doctor","دكتور"))
    )

    private fun parse(text:String)=DiaryCapture.parse(text,accounts,instruments,categories)

    @Test fun bilingualPaymentsAndDirectAccountNamesResolveExactly() {
        data class Example(val text:String,val minor:Long,val currency:Currency,val account:String,val category:String)
        val cases=listOf(
            Example("دفعت مية خمسة وعشرين جنيه for groceries من حساب CIB",12500,Currency.EGP,"cib","groceries"),
            Example("I paid 180 EGP for groceries using CIB",18000,Currency.EGP,"cib","groceries"),
            Example("دفعت ٢٥ دولار for coffee cash",2500,Currency.USD,"dollars","food"),
            Example("I paid 12.25 EGP for parking using Savings Bank",1225,Currency.EGP,"unmapped","transport"),
            Example("دفعت 150 جنيه بنزين من حساب CIB",15000,Currency.EGP,"cib","transport"),
            Example("I paid 50 EGP for medicine in cash",5000,Currency.EGP,"cash","health"),
            Example("I paid 250 EGP coffee with debit card ending 1234",25000,Currency.EGP,"cib","food"),
            Example("I paid 1234 EGP for coffee debit card ending 1234",123400,Currency.EGP,"cib","food"),
            Example("دفعت 3 آلاف جنيه for groceries using CIB",300000,Currency.EGP,"cib","groceries"),
            Example("I spent 1.25 thousand EGP on groceries using CIB",125000,Currency.EGP,"cib","groceries"),
            Example("دفعت 25 ونص جنية for coffee من حساب CIB",2550,Currency.EGP,"cib","food"),
            Example("I paid 50 EGP and a quarter for coffee in cash",5025,Currency.EGP,"cash","food"),
            Example("I paid twenty five US dollars for coffee cash",2500,Currency.USD,"dollars","food")
        )
        cases.forEach { case->
            val draft=parse(case.text).single()
            val payment=draft.payment
            assertEquals(case.text,Money(case.minor,case.currency),payment.amount)
            assertEquals(case.text,case.account,payment.accountId)
            assertEquals(case.text,case.category,payment.categoryId)
            assertEquals(case.text,EntryKind.EXPENSE,payment.kind)
            assertNull(case.text,draft.accountSuggestion)
            assertNull(case.text,draft.categorySuggestion)
            assertFalse(payment.canAutoPost(false,true,false))
        }
    }

    @Test fun missingEntitiesProduceEditableGroundedSuggestions() {
        val note="I paid 25 USD for piano lessons from my Travel Wallet"
        val draft=parse(note).single()
        assertEquals(Money(2500,Currency.USD),draft.payment.amount)
        assertEquals(EntryKind.EXPENSE,draft.payment.kind)
        assertNull(draft.payment.accountId)
        assertNull(draft.payment.categoryId)
        assertEquals("Travel Wallet",draft.accountSuggestion)
        assertEquals("piano lessons",draft.categorySuggestion)
        assertTrue(draft.payment.issues.containsAll(setOf("account_ambiguous","category_unknown")))
        assertEquals(note,draft.payment.text)
        val ar=parse("دفعت 180 جنيه ثمن دروس البيانو من حساب CIB").single()
        assertEquals("cib",ar.payment.accountId)
        assertEquals("دروس البيانو",ar.categorySuggestion)
        val earlierPurpose=parse("I paid for piano lessons 25 USD from my Travel Wallet").single()
        assertEquals("piano lessons",earlierPurpose.categorySuggestion)
        assertEquals("Travel Wallet",earlierPurpose.accountSuggestion)
        assertEquals(Money(2500,Currency.USD),earlierPurpose.payment.amount)
    }

    @Test fun namedWalletWithWrongCurrencyCannotReinterpretAmount() {
        val draft=parse("I paid 25 USD for coffee from my CIB").single()
        assertEquals(Money(2500,Currency.USD),draft.payment.amount)
        assertNull(draft.payment.accountId)
        assertEquals("CIB",draft.accountSuggestion)
        assertNull(DiaryCapture.draftMoney("25",Currency.USD,Currency.EGP))
        assertEquals(Money(2500,Currency.USD),DiaryCapture.draftMoney("25",Currency.USD,Currency.USD))
        assertNull(DiaryCapture.draftMoney("25",null,Currency.EGP))
    }

    @Test fun newlyCreatedNamedCategoryAndAccountAreRecognizedInFutureDiaries() {
        val addedAccount=Account("travel","Travel Wallet",Currency.USD,AccountType.ASSET)
        val addedCategory=Category("piano","piano lessons","دروس البيانو","wallet","#D9B76A",listOf("piano lessons"))
        val draft=DiaryCapture.parse("I paid 35 USD for piano lessons from my Travel Wallet",
            accounts+addedAccount,instruments+Instrument("travel",PaymentMethod.DEBIT),categories+addedCategory).single()
        assertEquals("travel",draft.payment.accountId)
        assertEquals("piano",draft.payment.categoryId)
        assertEquals(Money(3500,Currency.USD),draft.payment.amount)
        assertNull(draft.accountSuggestion)
        assertNull(draft.categorySuggestion)
    }

    @Test fun quantitiesTimesAndCardSuffixesAreNotExtraPayments() {
        val payment=parse("I bought two coffees for 150 EGP using CIB at 14:30").single().payment
        assertEquals(Money(15000,Currency.EGP),payment.amount)
        assertEquals("cib",payment.accountId)
        assertEquals("food",payment.categoryId)
        assertEquals(EntryKind.EXPENSE,payment.kind)
        assertTrue(parse("I walked 5 km today").isEmpty())
    }

    @Test fun independentMixedPurchasesKeepTheirEvidenceAndAmount() {
        val drafts=parse("دفعت 125 جنيه for groceries من حساب CIB ودفعت 40 جنيه coffee cash. I paid 20 USD for piano lessons cash")
        assertEquals(listOf(12500L,4000L,2000L),drafts.map { it.payment.amount?.minor })
        assertEquals(listOf(Currency.EGP,Currency.EGP,Currency.USD),drafts.map { it.payment.amount?.currency })
        assertEquals(listOf("cib","cash","dollars"),drafts.map { it.payment.accountId })
        assertEquals(listOf("groceries","food",null),drafts.map { it.payment.categoryId })
        assertEquals("piano lessons",drafts.last().categorySuggestion)
        assertTrue(drafts.map { it.payment.fingerprint }.distinct().size==3)
    }

    @Test fun unsupportedCurrencyAndUnclearNumbersRemainUnresolved() {
        val foreign=parse("I paid 70 SAR for parking in cash").single()
        assertNull(foreign.payment.amount)
        assertNull(foreign.payment.accountId)
        assertEquals("SAR",foreign.spokenCurrency)
        for(note in listOf("I paid 12.345 EGP coffee","I paid -50 EGP coffee","I paid one two EGP coffee")) {
            val draft=parse(note).single().payment
            assertNull(note,draft.amount)
            assertTrue(note,"number_phrase_needs_review" in draft.issues)
        }
    }

    @Test fun absentAmountAndNonPaymentsDoNotInventMoneyOrIntent() {
        val missing=parse("I bought coffee using CIB").single()
        assertEquals(EntryKind.EXPENSE,missing.payment.kind)
        assertNull(missing.payment.amount)
        assertEquals("cib",missing.payment.accountId)
        for(note in listOf("I didn't pay 125 EGP for books","Tomorrow I will buy 80 EGP of groceries","I paid 40 EGP pending")) {
            val draft=parse(note).single()
            assertNull(note,draft.payment.kind)
        }
        assertTrue(parse("It was a nice day").isEmpty())
    }

    @Test fun ownTransfersKeepAccountDirectionAndOtherIntentsStaySeparate() {
        val draft=parse("I transferred 1000 EGP from CIB to my Cash EGP").single()
        assertEquals(EntryKind.TRANSFER,draft.payment.kind)
        assertEquals("cib",draft.payment.accountId)
        assertEquals("cash",draft.destinationAccount)
        assertEquals(Money(100000,Currency.EGP),draft.payment.amount)
        assertNull(draft.payment.categoryId)
        val earned=parse("قبضت 5000 جنيه في حساب CIB").single().payment
        assertEquals(EntryKind.INCOME,earned.kind)
        assertEquals("cib",earned.accountId)
        assertEquals("income",earned.categoryId)
        val salary=parse("I got paid 1000 EGP from my employer into CIB").single().payment
        assertEquals(EntryKind.INCOME,salary.kind)
        assertEquals("cib",salary.accountId)
        assertEquals(EntryKind.REFUND,parse("رجعلي 75 جنيه for groceries من حساب CIB").single().payment.kind)
        assertNull(parse("I transferred 300 EGP to Ahmed").single().payment.kind)
    }

    @Test fun explicitCrossCurrencyReceiptFormsOneBalancedTransferDraft() {
        val draft=parse("I transferred 100 USD from USD Cash to CIB and received 5000 EGP").single()
        assertEquals(EntryKind.TRANSFER,draft.payment.kind)
        assertEquals("dollars",draft.payment.accountId)
        assertEquals("cib",draft.destinationAccount)
        assertEquals(Money(10000,Currency.USD),draft.payment.amount)
        assertEquals(Money(500000,Currency.EGP),draft.received)
        val entry=CaptureTransfer.build("transfer","draft",null,accounts[2],accounts[1],draft.payment.amount!!,draft.received,
            java.time.Instant.EPOCH,draft.payment.text,null)
        entry.validate(accounts.associateBy { it.id }+mapOf(
            Ledger.clearingId(Currency.USD) to Account(Ledger.clearingId(Currency.USD),"FX",Currency.USD,AccountType.CLEARING),
            Ledger.clearingId(Currency.EGP) to Account(Ledger.clearingId(Currency.EGP),"FX",Currency.EGP,AccountType.CLEARING)
        ))
    }

    @Test fun leadingDatesStayWithTheCorrectBilingualPaymentClause() {
        val reference=java.time.Instant.parse("2026-12-05T10:00:00Z")
        val yesterday=java.time.LocalDate.of(2026,12,4)
        for(note in listOf("امبارح I paid EGP 125 debit card ending 1234 coffee",
            "Yesterday I paid 125 EGP for coffee using CIB")) {
            val draft=parse(note).single().payment
            assertEquals(note,Money(12500,Currency.EGP),draft.amount)
            assertEquals(note,yesterday,CaptureDates.resolve(draft.text,reference).date)
        }
        val explicit=parse("2026-10-20 I paid 30 EGP for coffee using CIB").single().payment
        assertEquals(java.time.LocalDate.of(2026,10,20),CaptureDates.resolve(explicit.text,reference).date)
        val future=parse("Tomorrow I paid 25 EGP for coffee using CIB").single().payment
        assertNull(future.kind)
        assertTrue("future_payment_date" in CaptureDates.resolve(future.text,reference).issues)
        val two=parse("I paid 10 EGP for coffee today using CIB and yesterday I paid 20 EGP for taxi using CIB")
        assertEquals(listOf(1000L,2000L),two.map { it.payment.amount?.minor })
        assertEquals(listOf(java.time.LocalDate.of(2026,12,5),yesterday),two.map { CaptureDates.resolve(it.payment.text,reference).date })
    }

    @Test fun merchantInPurchaseDoesNotBecomeSuggestedAccount() {
        val draft=parse("I bought shoes for 500 EGP from Amazon").single()
        assertEquals(Money(50000,Currency.EGP),draft.payment.amount)
        assertNull(draft.payment.accountId)
        assertNull(draft.accountSuggestion)
        assertEquals("shoes",draft.categorySuggestion)
    }

    @Test fun categoryNameInAnAccountIsNotProofOfSpendingPurpose() {
        val card=Account("food-card","Food Card",Currency.EGP,AccountType.LIABILITY)
        val draft=DiaryCapture.parse("I paid 30 EGP with Food Card",accounts+card,
            instruments+Instrument(card.id,PaymentMethod.CREDIT),categories).single()
        assertEquals(card.id,draft.payment.accountId)
        assertNull(draft.payment.categoryId)
    }

    @Test fun groceryPurchasesUseExistingFoodHierarchyBeforeSuggestingCreation() {
        val food = categories.first { it.id == "food" }
        val groceries = categories.first { it.id == "groceries" }
        val home = Category("home-food", "Home", "البيت", "wallet", "#D9B76A", emptyList(), parentId = food.id)
        val unrelatedHome = home.copy(id = "housing", parentId = null)
        val notes = listOf(
            "دفعت 300 جنيه ثمن كيلو لحمة من حساب CIB",
            "دفعت 300 جنيه for meat من حساب CIB",
            "I paid 300 EGP for chicken using CIB"
        )
        for (note in notes) {
            fun draft(available: List<Category>) = DiaryCapture.parse(note, accounts, instruments, available).single()
            assertEquals(note, "home-food", draft(listOf(food, home)).payment.categoryId)
            assertEquals(note, "groceries", draft(listOf(food, home, groceries.copy(parentId = food.id))).payment.categoryId)
            assertEquals(note, "food", draft(listOf(food, unrelatedHome)).payment.categoryId)
            assertEquals(note, "groceries", draft(listOf(groceries)).payment.categoryId)
            val missing = draft(listOf(unrelatedHome))
            assertNull(note, missing.payment.categoryId)
            assertEquals(note, "Food", missing.categorySuggestion)
            assertEquals(note, Money(30000, Currency.EGP), missing.payment.amount)
            assertEquals(note, "cib", missing.payment.accountId)
        }
    }

    @Test fun groceryQuantityWithoutPriceIsOnlyAnUnresolvedCategoryDraft() {
        val food = categories.first { it.id == "food" }
        val home = Category("home-food", "Home", "البيت", "wallet", "#D9B76A", emptyList(), parentId = food.id)
        for (note in listOf("كيلو لحمة", "one kilo of meat", "2 kg chicken")) {
            val existing = DiaryCapture.parse(note, accounts, instruments, listOf(food, home)).single()
            assertEquals(note, "home-food", existing.payment.categoryId)
            assertNull(note, existing.payment.amount)
            assertNull(note, existing.payment.kind)
            assertNull(note, existing.payment.accountId)
            assertTrue(note, "intent_ambiguous" in existing.payment.issues)
            val missing = DiaryCapture.parse(note, accounts, instruments, emptyList()).single()
            assertEquals(note, "Food", missing.categorySuggestion)
            assertNull(note, missing.payment.amount)
            assertNull(note, missing.payment.kind)
        }
        assertTrue(parse("I like meat").isEmpty())
        assertTrue(parse("كيلو لحمة وصفة للشوربة").isEmpty())
    }

}
