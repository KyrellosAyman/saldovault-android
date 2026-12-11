package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class CaptureSafetyTest {
    private val bank=Account("bank","Bank",Currency.EGP,AccountType.ASSET)
    private val card=Account("card","Card",Currency.EGP,AccountType.LIABILITY)
    private val food=Account("food:EGP","Food",Currency.EGP,AccountType.EXPENSE)
    private val categories=listOf(Category("food","Food","طعام","🍽","#D9B76A",listOf("coffee","قهوة")))
    private fun parse(text:String)=FinancialParser.parse(text,listOf(bank,card),listOf(Instrument("bank",PaymentMethod.DEBIT,"4821"),Instrument("card",PaymentMethod.CREDIT,"9216")),categories).single()
    @Test fun declinedAndPendingPurchasesCannotBeAutomated(){listOf("Paid EGP 250 debit card ending 4821 coffee declined","Paid EGP 250 debit card ending 4821 coffee pending","شراء ٢٥٠ جنيه credit card ending 9216 قهوة مرفوض").forEach { val c=parse(it);assertNull(c.kind);assertTrue(c.issues.contains("not_a_confirmed_payment"));assertFalse(c.canAutoPost(true,true,false)) }}
    @Test fun creditToLiabilityIsNeverSalaryByAssumption(){val c=parse("EGP 250 credited to credit card ending 9216");assertNull(c.kind);assertTrue(c.issues.contains("card_credit_requires_refund_or_transfer"))}
    @Test fun refundReducesExpenseRatherThanCreatingIncome(){val c=parse("Refund EGP 250 credited to credit card ending 9216 coffee");assertEquals(EntryKind.REFUND,c.kind);assertEquals("food",c.categoryId);assertTrue(c.issues.isEmpty())}
    @Test fun arabicRefundRecognized(){assertEquals(EntryKind.REFUND,parse("استرداد ٢٥٠ جنيه debit card ending 4821 قهوة").kind)}
    @Test fun explicitDebitCannotSilentlySelectMappedCreditCard(){val c=parse("Paid EGP 250 with debit card ending 9216 coffee");assertTrue(c.issues.contains("method_conflict"));assertFalse(c.canAutoPost(true,true,false))}
    @Test fun unknownCardSuffixCannotDefaultToOnlyBankAccount(){val c=parse("Paid EGP 250 with debit card ending 1111 coffee");assertTrue(c.issues.contains("unknown_card_suffix"));assertFalse(c.canAutoPost(true,true,false))}
    @Test fun severalDebitCardsKeepOneUnderlyingAccount() {
        val mapped=listOf(Instrument(bank.id,PaymentMethod.DEBIT,"4821",listOf("Salary card")),Instrument(bank.id,PaymentMethod.DEBIT,"9286",listOf("بطاقة المشتريات")))
        for(text in listOf("Paid EGP 25 debit card ending 4821 coffee","دفعت ٢٥ جنيه coffee من بطاقة المشتريات","Paid EGP 25 debit card ending 9286 coffee")) {
            val c=FinancialParser.parse(text,listOf(bank,card),mapped,categories).single()
            assertEquals(bank.id,c.accountId);assertEquals(PaymentMethod.DEBIT,c.method);assertEquals(2500L,c.amount!!.minor);assertTrue(c.canAutoPost(true,true,false))
        }
    }
    @Test fun incompatibleExplicitInstrumentCannotAutoPost() {
        for((account,method) in listOf(bank to PaymentMethod.CREDIT,card to PaymentMethod.DEBIT,card to PaymentMethod.CASH)) {
            val c=FinancialParser.parse("Paid EGP 25 coffee ending 4821",listOf(bank,card),listOf(Instrument(account.id,method,"4821")),categories).single()
            assertFalse("Incompatible $method on ${account.type} was trusted",c.canAutoPost(true,true,false))
            assertNull(c.accountId)
        }
    }
    @Test fun conflictingMethodsOnOneAccountStillRequireReview() {
        val mapped=listOf(Instrument(bank.id,PaymentMethod.DEBIT,aliases=listOf("Daily card")),Instrument(bank.id,PaymentMethod.CASH,aliases=listOf("Daily card")))
        val c=FinancialParser.parse("Paid EGP 25 debit with Daily card for coffee",listOf(bank),mapped,categories).single()
        assertTrue(c.issues.contains("method_conflict"));assertFalse(c.canAutoPost(true,true,false))
    }
    @Test fun suffixAndAliasDisagreementCannotBeResolvedByCurrencyAlone() {
        val euro=bank.copy(id="euro",currency=Currency.EUR)
        val mapped=listOf(Instrument(bank.id,PaymentMethod.DEBIT,"4821"),Instrument(euro.id,PaymentMethod.DEBIT,"9286",listOf("Daily card")))
        val c=FinancialParser.parse("Paid EGP 25 debit ending 4821 with Daily card for coffee",listOf(bank,euro),mapped,categories).single()
        assertTrue(c.issues.contains("method_conflict"));assertFalse(c.canAutoPost(true,true,false))
    }
    @Test fun bankTemplatePreservesAmountPolarity(){assertNotEquals(SmsTemplate.shape("Paid -250 EGP"),SmsTemplate.shape("Paid +250 EGP"));assertNotEquals(SmsTemplate.shape("Paid −250 EGP"),SmsTemplate.shape("Paid 250 EGP"))}
    private val at=Instant.parse("2026-10-20T12:00:00Z")
    private fun entry(id:String="one",time:Instant=at)=Ledger.payment(id,id,bank,food,Money(25000,Currency.EGP),EntryKind.EXPENSE,"Coffee",time)
    @Test fun matchingIsOnlyASuggestionAndKeepsRepeatedPurchases(){val a=entry();val b=entry("two",at.plusSeconds(60));assertEquals(listOf("one","two"),RecordMatcher.possible(listOf(a,b),"bank",Money(25000,Currency.EGP),EntryKind.EXPENSE,at).map { it.id })}
    @Test fun matchingRespectsAccountCurrencyDirectionAmountAndTime(){val e=entry();assertTrue(RecordMatcher.possible(listOf(e),"card",Money(25000,Currency.EGP),EntryKind.EXPENSE,at).isEmpty());assertTrue(RecordMatcher.possible(listOf(e),"bank",Money(25000,Currency.EUR),EntryKind.EXPENSE,at).isEmpty());assertTrue(RecordMatcher.possible(listOf(e),"bank",Money(25000,Currency.EGP),EntryKind.REFUND,at).isEmpty());assertTrue(RecordMatcher.possible(listOf(e),"bank",Money(25001,Currency.EGP),EntryKind.EXPENSE,at).isEmpty());assertTrue(RecordMatcher.possible(listOf(e),"bank",Money(25000,Currency.EGP),EntryKind.EXPENSE,at.plusSeconds(86401)).isEmpty())}
    @Test fun reversedEntryIsNotSuggested(){val e=entry();assertTrue(RecordMatcher.possible(listOf(e,e.reversal("void",at)),"bank",Money(25000,Currency.EGP),EntryKind.EXPENSE,at).isEmpty())}
    @Test fun bankMessagesCanLinkTheDebtCreditOfScheduledRepayment() {
        val charges=Account("interest:EGP","Charges",Currency.EGP,AccountType.EXPENSE)
        val payment=Ledger.installment("scheduled","scheduled",bank,card,charges,10000,2500,at,"Card installment",null)
        assertEquals(listOf(payment),RecordMatcher.possible(listOf(payment),bank.id,Money(12500,Currency.EGP),EntryKind.EXPENSE,at))
        assertEquals(listOf(payment),RecordMatcher.possible(listOf(payment),card.id,Money(10000,Currency.EGP),EntryKind.INCOME,at))
        assertTrue(RecordMatcher.possible(listOf(payment),card.id,Money(12500,Currency.EGP),EntryKind.INCOME,at).isEmpty())
        assertTrue(RecordMatcher.possible(listOf(payment),card.id,Money(10000,Currency.EGP),EntryKind.REFUND,at).isEmpty())
        assertTrue(RecordMatcher.possible(listOf(payment,payment.reversal("void",at)),card.id,Money(10000,Currency.EGP),EntryKind.INCOME,at).isEmpty())
    }
    @Test fun bankMessagesCanLinkBothSidesOfAlreadyRecordedCardRepayment(){val transfer=Ledger.transfer("repayment","repayment",bank,card,Money(25000,Currency.EGP),Money(25000,Currency.EGP),at,"Card repayment");assertEquals(1,RecordMatcher.possible(listOf(transfer),"bank",Money(25000,Currency.EGP),EntryKind.EXPENSE,at).size);assertEquals(1,RecordMatcher.possible(listOf(transfer),"card",Money(25000,Currency.EGP),EntryKind.INCOME,at).size);assertTrue(RecordMatcher.possible(listOf(transfer),"card",Money(25000,Currency.EGP),EntryKind.REFUND,at).isEmpty())}
}
