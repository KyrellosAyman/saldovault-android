package com.saldovault.core

import org.junit.Test
import org.junit.Assert.*
import java.time.YearMonth

class BudgetCalendarTest {
    private val jan=YearMonth.of(2026,1)
    @Test fun datedTargetsCarryOnlyUnusedAndNeverCarryDebt() {
        val amounts=listOf(700L,1500L,100L)
        val p=BudgetCalendar.periods(jan,jan.plusMonths(2),listOf(BudgetRule(jan,1000,BudgetRollover.UNUSED),BudgetRule(jan.plusMonths(2),2000,BudgetRollover.UNUSED))){ReportTotal(Money(amounts[it.monthValue-1],Currency.EGP),true)}
        assertEquals(listOf(1000L,1300L,2000L),p.map { it.available });assertEquals(-200L,p[1].remaining)
    }
    @Test fun resetRecoversAfterUnknownConversionButCarryRemainsIncomplete() {
        val rules=listOf(BudgetRule(jan,1000,BudgetRollover.UNUSED),BudgetRule(jan.plusMonths(2),900,BudgetRollover.RESET))
        val p=BudgetCalendar.periods(jan,jan.plusMonths(2),rules){ReportTotal(Money(200,Currency.EGP),it!=jan)}
        assertFalse(p[0].complete);assertFalse(p[1].complete);assertTrue(p[2].complete);assertEquals(900L,p[2].available)
    }
    @Test fun refundsAreNetSpendingAndLaterRuleCannotRewriteJanuary() {
        val p=BudgetCalendar.periods(jan,jan.plusMonths(1),listOf(BudgetRule(jan,1000,BudgetRollover.UNUSED),BudgetRule(jan.plusMonths(1),500,BudgetRollover.UNUSED))){ReportTotal(Money(-100,Currency.EGP),true)}
        assertEquals(1000L,p[0].target);assertEquals(1600L,p[1].available)
    }
    @Test fun checkedArithmeticRejectsOverflow() {
        assertTrue(runCatching { BudgetCalendar.periods(jan,jan.plusMonths(1),listOf(BudgetRule(jan,Long.MAX_VALUE,BudgetRollover.UNUSED))){ReportTotal(Money(0,Currency.EGP),true)} }.isFailure)
    }
}
