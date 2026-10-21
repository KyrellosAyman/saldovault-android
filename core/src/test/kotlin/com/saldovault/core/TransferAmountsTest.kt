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
}
