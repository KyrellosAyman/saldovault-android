package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.time.*
import java.math.BigDecimal

class ReportsTest {
    private val a=Account("a","Bank",Currency.EUR,AccountType.ASSET)
    private val b=Account("b","Cash",Currency.EUR,AccountType.ASSET)
    private val food=Account("food:EUR","Food",Currency.EUR,AccountType.EXPENSE)
    private val travel=Account("travel:EUR","Travel",Currency.EUR,AccountType.EXPENSE)
    private val accounts=listOf(a,b,food,travel)
    private val at=Instant.parse("2026-10-20T12:00:00Z")
    private val scope=ReportScope(LocalDate.of(2026,10,1),LocalDate.of(2026,10,31),"a","food")
    private val fx=FxSnapshot("locked","fixture",at,at,null,mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal.ONE,Currency.EGP to BigDecimal("50")))
    private fun total(entries:List<JournalEntry>,cur:Currency=Currency.EUR,quotes:List<FxSnapshot> = emptyList())=FinancialReports.total(accounts,entries,quotes,AccountType.EXPENSE,cur,scope)
    @Test fun budgetScopesSplitPurchaseByAccountCategoryAndMonth(){val split=Ledger.splitPayment("one","one",a,listOf(food to Money(1000,Currency.EUR),travel to Money(2000,Currency.EUR)),at,"Split");val other=Ledger.payment("two","two",b,food,Money(9000,Currency.EUR),EntryKind.EXPENSE,"Other account",at);assertEquals(1000L,total(listOf(split,other,split.copy(id="old",occurredAt=at.minusSeconds(40*86400)))).amount.minor)}
    @Test fun refundsAndReversalsReduceTheSameBudget(){val e=Ledger.payment("one","one",a,food,Money(1000,Currency.EUR),EntryKind.EXPENSE,"Meal",at);val refund=Ledger.payment("refund","refund",a,food,Money(250,Currency.EUR),EntryKind.REFUND,"Refund",at);assertEquals(750L,total(listOf(e,refund)).amount.minor);assertEquals(0L,total(listOf(e,e.reversal("reverse",at))).amount.minor)}
    @Test fun missingHistoricalFxRemainsIncomplete(){val e=Ledger.payment("one","one",a,food,Money(1000,Currency.EUR),EntryKind.EXPENSE,"Meal",at);assertFalse(total(listOf(e),Currency.EGP).complete);assertEquals(50000L,total(listOf(e.copy(fxSnapshotId="locked")),Currency.EGP,listOf(fx)).amount.minor)}
    @Test fun updatedWealthRateDoesNotRewriteHistoricalBudget(){val e=Ledger.payment("one","one",a,food,Money(1000,Currency.EUR),EntryKind.EXPENSE,"Meal",at,"locked");val newer=fx.copy(id="new",perUsd=fx.perUsd+(Currency.EGP to BigDecimal("55")));assertEquals(50000L,total(listOf(e),Currency.EGP,listOf(fx,newer)).amount.minor)}
    @Test fun goalReservationsDoNotInventAvailableSavings(){assertEquals(400L,FinancialReports.goalCapacity(1000,listOf(400,200)));assertEquals(0L,FinancialReports.goalCapacity(100,listOf(200)));assertEquals(0L,FinancialReports.goalCapacity(-100,emptyList()))}
    @Test(expected=IllegalArgumentException::class) fun negativeGoalAllocationRejected(){FinancialReports.goalCapacity(1000,listOf(-1))}
    @Test fun matchingEntriesShareTheExactScopeWithoutRoundingAwaySourceRecords() {
        val split=Ledger.splitPayment("split","split",a,listOf(food to Money(1,Currency.EUR),travel to Money(200,Currency.EUR)),at,"Split")
        val refund=Ledger.payment("refund","refund",a,food,Money(1,Currency.EUR),EntryKind.REFUND,"Refund",at)
        val reversed=split.reversal("reversed",at)
        val other=Ledger.payment("other","other",b,food,Money(200,Currency.EUR),EntryKind.EXPENSE,"Other",at)
        val entries=listOf(split,refund,reversed,other,split.copy(id="previous",occurredAt=at.minusSeconds(40*86400)),Ledger.payment("travel","travel",a,travel,Money(1000,Currency.EUR),EntryKind.EXPENSE,"Travel",at))
        val selected=FinancialReports.matchingEntries(accounts,entries,AccountType.EXPENSE,scope)
        assertEquals(listOf("split","refund",reversed.id),selected.map { it.id })
        assertEquals(total(entries),total(selected))
        assertEquals(ReportTotal(Money(0,Currency.EGP),false),total(selected,Currency.EGP))
        assertTrue(FinancialReports.matchingEntries(accounts,entries,AccountType.EXPENSE,scope.copy(through=LocalDate.of(2026,10,1))).isEmpty())
        val fractional=fx.copy(perUsd=fx.perUsd+(Currency.EGP to BigDecimal("0.3")))
        val tiny=split.copy(fxSnapshotId="locked");val two=listOf(tiny,tiny.copy(id="tiny2"))
        assertEquals(2,FinancialReports.matchingEntries(accounts,two,AccountType.EXPENSE,scope).size)
        assertEquals(1L,FinancialReports.total(accounts,two,listOf(fractional),AccountType.EXPENSE,Currency.EGP,scope).amount.minor)
        assertEquals(FinancialReports.total(accounts,two,listOf(fractional),AccountType.EXPENSE,Currency.EGP,scope),FinancialReports.total(accounts,FinancialReports.matchingEntries(accounts,two,AccountType.EXPENSE,scope),listOf(fractional),AccountType.EXPENSE,Currency.EGP,scope))
    }

    @Test fun summaryPreservesExactScopedCategoryAndMonthlyTotals() {
        val salary=Account("income:EUR","Income",Currency.EUR,AccountType.INCOME)
        val fullAccounts=accounts+salary
        val previous=at.minusSeconds(30*86_400)
        val split=Ledger.splitPayment("split","split",a,listOf(food to Money(1,Currency.EUR),travel to Money(4,Currency.EUR)),at,"Split","locked")
        val entries=listOf(
            split,split.copy(id="split2",idempotencyKey="split2"),
            Ledger.payment("refund","refund",a,food,Money(1,Currency.EUR),EntryKind.REFUND,"Refund",at,"locked"),
            Ledger.payment("income","income",a,salary,Money(50,Currency.EUR),EntryKind.INCOME,"Salary",previous,"locked"),
            Ledger.payment("missing","missing",b,travel,Money(9,Currency.EUR),EntryKind.EXPENSE,"Missing rate",previous),
            Ledger.transfer("move","move",a,b,Money(40,Currency.EUR),Money(40,Currency.EUR),at,"Transfer")
        )
        val latest=fx.copy(id="new",perUsd=fx.perUsd+(Currency.EGP to BigDecimal("999")))
        val quotes=listOf(fx.copy(perUsd=fx.perUsd+(Currency.EGP to BigDecimal("0.3"))),latest)
        val zone=ZoneId.of("Africa/Cairo")
        for(account in listOf(null,a.id,b.id))for(category in listOf(null,"food","travel")) {
            val filter=ReportScope(LocalDate.of(2026,9,1),LocalDate.of(2026,10,31),account,category)
            val target=Currency.EGP
            val summary=FinancialReports.spendingSummary(fullAccounts,entries,quotes,target,filter,zone)
            fun expected(type:AccountType,scope:ReportScope)=FinancialReports.total(fullAccounts,entries,quotes,type,target,scope,zone)
            assertEquals(expected(AccountType.INCOME,filter),summary.totals.income)
            assertEquals(expected(AccountType.EXPENSE,filter),summary.totals.expense)
            for((categoryId,value) in summary.byCategory)
                assertEquals(expected(AccountType.EXPENSE,filter.copy(categoryId=categoryId)),value)
            for((month,totals) in summary.byMonth) {
                val monthly=filter.copy(from=month.atDay(1),through=month.atEndOfMonth())
                assertEquals(expected(AccountType.INCOME,monthly),totals.income)
                assertEquals(expected(AccountType.EXPENSE,monthly),totals.expense)
            }
        }
    }
}
