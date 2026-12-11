package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class LedgerViewsTest {
    @Test fun accountingMonthsClampAndDoNotOverlap() {
        val feb = YearMonth.of(2026, 2)
        assertEquals(LocalDate.of(2026, 2, 28), LedgerPeriods.start(feb, 31))
        assertEquals(LocalDate.of(2026, 3, 30), LedgerPeriods.bounds(feb, 31).endInclusive)
        assertEquals(feb, LedgerPeriods.monthFor(LocalDate.of(2026, 3, 30), 31))
        assertEquals(feb.plusMonths(1), LedgerPeriods.monthFor(LocalDate.of(2026, 3, 31), 31))
        assertEquals(LocalDate.of(2028, 2, 29), LedgerPeriods.start(YearMonth.of(2028,2),31))
    }
    @Test fun configurableWeekMatchesCalendarGrid() {
        val date=LocalDate.of(2026,8,1)
        assertEquals(LocalDate.of(2026,7,26), LedgerPeriods.weekStart(date,DayOfWeek.SUNDAY))
        assertEquals(LocalDate.of(2026,7,27), LedgerPeriods.weekStart(date,DayOfWeek.MONDAY))
        val weeks=LedgerPeriods.calendar(YearMonth.from(date),DayOfWeek.SUNDAY)
        assertEquals(date,weeks.first().last());assertTrue(weeks.all { it.size==7 })
        assertEquals(31,weeks.flatten().filterNotNull().size)
    }
    @Test fun groupsArchiveAndReorderNeverDropAccounts() {
        val original=AccountOrganization.defaults()
        val custom=original.copy(groups=original.groups+AccountGroup("custom","Emergency"))
        val assigned=custom.assign("a","custom").validate(setOf("a"))
        assertTrue(runCatching { assigned.archive("custom",true) }.isFailure)
        assertTrue(runCatching { assigned.archive("cash",true) }.isFailure)
        val moved=assigned.move("custom",-1)
        assertEquals("custom",moved.groups[moved.groups.lastIndex-1].id)
        assertEquals(assigned.assignments,moved.assignments)
        assertTrue(moved.assign("a",null).archive("custom",true).validate(setOf("a")).groups.last { it.id=="custom" }.archived)
        assertTrue(runCatching { custom.assign("missing","custom").validate(setOf("a")) }.isFailure)
    }
    @Test fun balancesKeepNativeSignsAndMissingCurrencies() {
        val v=wealthBreakdown(listOf(Money(1000,Currency.EGP),Money(-300,Currency.EGP),Money(400,Currency.EUR)),Currency.EGP,null)
        assertEquals(1000L,v.assets.total.minor);assertEquals(-300L,v.liabilities.total.minor);assertEquals(700L,v.net.total.minor)
        assertEquals(setOf(Currency.EUR),v.net.missingCurrencies);assertFalse(v.assets.complete);assertTrue(v.liabilities.complete)
    }
    @Test fun incomeBreakdownTracksReversalsAndFinancialMonths() {
        val bank=Account("bank","Bank",Currency.EGP,AccountType.ASSET)
        val salary=Account("income-category-salary:EGP","Salary",Currency.EGP,AccountType.INCOME)
        val default=Account("income:EGP","Income",Currency.EGP,AccountType.INCOME)
        val date=Instant.parse("2026-09-03T12:00:00Z")
        val first=Ledger.payment("salary","salary",bank,salary,Money(3000,Currency.EGP),EntryKind.INCOME,"Salary",date)
        val second=Ledger.payment("other","other",bank,default,Money(500,Currency.EGP),EntryKind.INCOME,"Other",date)
        val reverse=first.reversal("reverse-salary",date)
        val scope=ReportScope(LocalDate.of(2026,8,15),LocalDate.of(2026,9,14))
        val summary=FinancialReports.spendingSummary(listOf(bank,salary,default),listOf(first,second,reverse),emptyList(),Currency.EGP,scope,ZoneOffset.UTC,15)
        assertEquals(500L,summary.totals.income.amount.minor)
        assertEquals(0L,summary.byIncomeCategory.getValue("income-category-salary").amount.minor)
        assertEquals(500L,summary.byIncomeCategory.getValue("income").amount.minor)
        assertEquals(500L,summary.byMonth.getValue(YearMonth.of(2026,8)).income.amount.minor)
        assertEquals(listOf(first,second,reverse),RecordsSelection.select(listOf(first,second,reverse),{emptyList()},YearMonth.of(2026,8),ZoneOffset.UTC,scope,startDay=15))
        assertTrue(RecordsSelection.select(listOf(first),{emptyList()},YearMonth.of(2026,8),ZoneOffset.UTC,scope).isEmpty())
    }
}
