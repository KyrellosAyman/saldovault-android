package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class JournalOperationsTest {
    private val bank=Account("bank","Euro bank",Currency.EUR,AccountType.ASSET)
    private val food=Account("food","Food",Currency.EUR,AccountType.EXPENSE)
    private val travel=Account("travel","Travel",Currency.EUR,AccountType.EXPENSE)
    private val equity=Account("equity","Equity",Currency.EUR,AccountType.EQUITY)
    private val at=Instant.parse("2026-10-20T10:00:00Z")
    @Test fun splitBalancesAndDebitsAccountOnlyOnce(){val e=Ledger.splitPayment("e","k",bank,listOf(food to Money(1234,Currency.EUR),travel to Money(2000,Currency.EUR)),at,"Shared purchase");e.validate(listOf(bank,food,travel).associateBy { it.id });assertEquals(-3234L,Ledger.balance(bank.id,listOf(e)));assertEquals(1234L,Ledger.balance(food.id,listOf(e)))}
    @Test(expected=IllegalArgumentException::class) fun splitRejectsMixedCurrencies(){Ledger.splitPayment("e","k",bank,listOf(food to Money(100,Currency.USD)),at,"")}
    @Test(expected=IllegalArgumentException::class) fun splitRejectsZeroLine(){Ledger.splitPayment("e","k",bank,listOf(food to Money(0,Currency.EUR)),at,"")}
    @Test(expected=ArithmeticException::class) fun splitRejectsOverflow(){Ledger.splitPayment("e","k",bank,listOf(food to Money(Long.MAX_VALUE,Currency.EUR),travel to Money(1,Currency.EUR)),at,"")}
    @Test fun reconciliationHasNoIncomeOrExpense(){val e=Ledger.reconcile("r","r",bank,equity,10000,Money(9000,Currency.EUR),at,"Bank statement")!!;e.validate(listOf(bank,equity).associateBy { it.id });assertEquals(EntryKind.ADJUSTMENT,e.kind);assertEquals(-1000L,Ledger.balance(bank.id,listOf(e)));assertTrue(e.postings.none { it.accountId in listOf(food.id,travel.id) })}
    @Test fun equalStatementNeedsNoJournal(){assertNull(Ledger.reconcile("r","r",bank,equity,500,Money(500,Currency.EUR),at,""))}
    @Test fun balanceUsesTheExactTotalRegardlessOfJournalOrder(){
        fun journals(amounts:List<Long>)=amounts.mapIndexed { n,amount->JournalEntry("b$n","b$n",EntryKind.ADJUSTMENT,at,"",listOf(Posting(bank.id,amount,Currency.EUR),Posting(equity.id,Math.negateExact(amount),Currency.EUR))) }
        for(amounts in listOf(listOf(Long.MAX_VALUE,1L,-1L),listOf(-Long.MAX_VALUE,-2L,1L))) {
            val expected=if(amounts.first()>0)Long.MAX_VALUE else Long.MIN_VALUE
            for(order in listOf(amounts,amounts.reversed(),listOf(amounts[1],amounts[0],amounts[2])))assertEquals(expected,Ledger.balance(bank.id,journals(order)))
        }
    }
    @Test fun balancedJournalAllowsExactCancellationAtTheIntegerBoundary(){
        val accounts=listOf(bank,food,travel,equity).associateBy { it.id }
        val amounts=listOf(Long.MAX_VALUE,1L,-1L,-Long.MAX_VALUE)
        JournalEntry("boundary","boundary",EntryKind.ADJUSTMENT,at,"",accounts.values.zip(amounts).map { (a,n)->Posting(a.id,n,Currency.EUR) }).validate(accounts)
    }
    @Test fun csvKeepsNativeMoneyAndQuotesAndPreventsFormulaInjection(){val e=Ledger.splitPayment("e","k",bank,listOf(food to Money(1234,Currency.EUR)),at,"=HYPERLINK(\"bad\")\nline, two");val csv=LedgerCsv.export(listOf(e),listOf(bank,food).associateBy { it.id });assertTrue(csv.contains("EUR,-12.34"));assertTrue(csv.contains("\"'=HYPERLINK(\"\"bad\"\")\nline, two\""));assertEquals(2,csv.split("2026-10-20T10:00:00Z").size-1)}
}
