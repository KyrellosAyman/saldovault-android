package com.saldovault.core

import java.time.YearMonth

enum class BudgetRollover { RESET, UNUSED }
data class BudgetRule(val effective:YearMonth,val target:Long,val rollover:BudgetRollover) {
    init { require(target>0) }
}
data class BudgetPeriod(val month:YearMonth,val target:Long,val carried:Long,val available:Long,val spent:Long,val complete:Boolean) {
    val remaining:Long get()=Math.subtractExact(available,spent)
}
object BudgetCalendar {
    /** Unknown historical conversion stops carry-forward rather than inventing an allowance. */
    fun periods(start:YearMonth,through:YearMonth,rules:List<BudgetRule>,spending:(YearMonth)->ReportTotal):List<BudgetPeriod> {
        require(through>=start&&java.time.temporal.ChronoUnit.MONTHS.between(start,through)<=1200)
        require(rules.isNotEmpty()&&rules.map { it.effective }.distinct().size==rules.size)
        val sorted=rules.sortedBy { it.effective };require(sorted.first().effective<=start)
        var month=start;var prior:BudgetPeriod?=null;val result=mutableListOf<BudgetPeriod>()
        while(month<=through) {
            val rule=sorted.last { it.effective<=month };val spend=spending(month)
            val carry=if(rule.rollover==BudgetRollover.UNUSED)prior?.takeIf { it.complete }?.remaining?.coerceAtLeast(0)?:0 else 0
            val complete=spend.complete&&(rule.rollover==BudgetRollover.RESET||prior?.complete!=false)
            val p=BudgetPeriod(month,rule.target,carry,Math.addExact(rule.target,carry),spend.amount.minor,complete)
            result+=p;prior=p;month=month.plusMonths(1)
        }
        return result
    }
}
