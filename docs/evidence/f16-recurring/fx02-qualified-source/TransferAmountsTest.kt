package com.saldovault.core

import org.junit.Test
import org.junit.Assert.*
import java.time.Instant

class TransferAmountsTest {
    @Test fun total250WithFee5Debits250AndCredits245() {
        val amounts=TransferAmounts.fromTotal(Money(25000,Currency.EGP),Money(500,Currency.EGP),Currency.EGP,null)
        val from=Account("bank","Bank",Currency.EGP,AccountType.ASSET);val to=Account("card","Card",Currency.EGP,AccountType.LIABILITY);val fee=Account("fee","Fees",Currency.EGP,AccountType.EXPENSE)
        val e=Ledger.transfer("id","key",from,to,amounts.principal,amounts.received,Instant.now(),"Transfer",amounts.fee,fee)
        e.validate(listOf(from,to,fee).associateBy { it.id });assertEquals(-25000L,e.postings.filter { it.accountId=="bank" }.sumOf { it.signedMinor });assertEquals(24500L,e.postings.single { it.accountId=="card" }.signedMinor)
    }
    @Test fun crossCurrencyRequiresActualCreditAndFeeCannotExceedDebit() {
        assertTrue(runCatching { TransferAmounts.fromTotal(Money(100,Currency.EUR),Money(100,Currency.EUR),Currency.EGP,Money(5000,Currency.EGP)) }.isFailure)
        assertTrue(runCatching { TransferAmounts.fromTotal(Money(1000,Currency.EUR),Money(0,Currency.EUR),Currency.EGP,null) }.isFailure)
        val a=TransferAmounts.fromTotal(Money(1000,Currency.EUR),Money(100,Currency.EUR),Currency.EGP,Money(45000,Currency.EGP));assertEquals(900L,a.principal.minor);assertEquals(45000L,a.received.minor)
    }
    @Test fun foreignTransferFeeUsesItsSavedHistoricalSnapshotInReports() {
        val from=Account("eur","Euro",Currency.EUR,AccountType.ASSET);val to=Account("egp","Pounds",Currency.EGP,AccountType.ASSET);val fee=Account("fee:EUR","Fee",Currency.EUR,AccountType.EXPENSE)
        val clearing=listOf(Account(Ledger.clearingId(Currency.EUR),"Clearing",Currency.EUR,AccountType.CLEARING),Account(Ledger.clearingId(Currency.EGP),"Clearing",Currency.EGP,AccountType.CLEARING))
        val old=FxSnapshot("old","Synthetic",Instant.EPOCH,Instant.EPOCH,null,mapOf(Currency.USD to java.math.BigDecimal.ONE,Currency.EUR to java.math.BigDecimal.ONE,Currency.EGP to java.math.BigDecimal("50")))
        val later=old.copy(id="later",effectiveAt=Instant.EPOCH.plusSeconds(86400),fetchedAt=Instant.EPOCH.plusSeconds(86400),perUsd=old.perUsd+(Currency.EGP to java.math.BigDecimal("55")))
        val entry=Ledger.transfer("fee-transfer","key",from,to,Money(10000,Currency.EUR),Money(500000,Currency.EGP),Instant.EPOCH,"Transfer",Money(100,Currency.EUR),fee,old.id)
        val accounts=listOf(from,to,fee)+clearing;entry.validate(accounts.associateBy { it.id })
        val result=FinancialReports.total(accounts,listOf(entry),listOf(old,later),AccountType.EXPENSE,Currency.EGP);assertTrue(result.complete);assertEquals(5000L,result.amount.minor)
    }

}
