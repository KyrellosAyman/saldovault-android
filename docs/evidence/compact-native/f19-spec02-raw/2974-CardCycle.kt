package com.saldovault.core

import java.time.LocalDate
import java.time.YearMonth

data class CardCycle(val statementDay:Int,val dueDay:Int,val creditLimit:Long?) {
    init { require(statementDay in 1..31&&dueDay in 1..31&&(creditLimit==null||creditLimit>0)) }
    private fun day(month:YearMonth,n:Int)=month.atDay(minOf(n,month.lengthOfMonth()))
    fun nextStatement(today:LocalDate):LocalDate {
        val month=YearMonth.from(today);val thisMonth=day(month,statementDay)
        return if(thisMonth>=today)thisMonth else day(month.plusMonths(1),statementDay)
    }
    fun dueFor(statement:LocalDate):LocalDate {
        val month=YearMonth.from(statement);val date=day(month,dueDay)
        return if(date>statement)date else day(month.plusMonths(1),dueDay)
    }
}
