package com.saldovault.core

import java.time.*

data class ReportScope(val from:LocalDate,val through:LocalDate,val accountId:String?=null,val categoryId:String?=null) {
    init { require(through>=from) }
}
data class ReportTotal(val amount:Money,val complete:Boolean)
data class CashFlowTotals(val income:ReportTotal,val expense:ReportTotal)
data class SpendingSummary(
    val totals:CashFlowTotals,
    val byCategory:Map<String,ReportTotal>,
    val byMonth:Map<YearMonth,CashFlowTotals>,
    val byIncomeCategory:Map<String,ReportTotal> = emptyMap(),
)

object FinancialReports {
    fun matchingEntries(accounts:List<Account>,entries:List<JournalEntry>,type:AccountType,scope:ReportScope?=null,zone:ZoneId=ZoneId.of("Africa/Cairo")):List<JournalEntry> {
        require(type in setOf(AccountType.INCOME,AccountType.EXPENSE))
        val map=accounts.associateBy { it.id }
        return entries.filter { e->
            val day=e.occurredAt.atZone(zone).toLocalDate()
            (scope==null||(day in scope.from..scope.through&&(scope.accountId==null||e.postings.any { it.accountId==scope.accountId })))&&
                e.postings.any { map[it.accountId]?.type==type&&(scope?.categoryId==null||it.accountId=="${scope.categoryId}:${it.currency}") }
        }
    }
    fun total(accounts:List<Account>,entries:List<JournalEntry>,snapshots:List<FxSnapshot>,type:AccountType,target:Currency,scope:ReportScope?=null,zone:ZoneId=ZoneId.of("Africa/Cairo")):ReportTotal {
        require(type in setOf(AccountType.INCOME,AccountType.EXPENSE))
        val map=accounts.associateBy { it.id };val fx=snapshots.associateBy { it.id };val total=ReportAccumulator(target)
        for(e in matchingEntries(accounts,entries,type,scope,zone)) {
            for(p in e.postings)if(map[p.accountId]?.type==type&&(scope?.categoryId==null||p.accountId=="${scope.categoryId}:${p.currency}")) {
                val minor=if(type==AccountType.INCOME)Math.negateExact(p.signedMinor)else p.signedMinor
                total.add(minor,p.currency,fx[e.fxSnapshotId])
            }
        }
        return total.total()
    }
    /** Aggregate all report sections in one pass, with exact rounding per displayed total. */
    fun spendingSummary(accounts:List<Account>,entries:List<JournalEntry>,snapshots:List<FxSnapshot>,
        target:Currency,scope:ReportScope,zone:ZoneId,monthStart:Int=1
    ):SpendingSummary {
        val accountTypes=accounts.associate { it.id to it.type }
        val fx=snapshots.associateBy { it.id }
        val total=CashFlowAccumulator(target)
        val categories=mutableMapOf<String,ReportAccumulator>()
        val months=mutableMapOf<YearMonth,CashFlowAccumulator>()
        val incomeCategories=mutableMapOf<String,ReportAccumulator>()
        for(entry in entries) {
            val date=entry.occurredAt.atZone(zone).toLocalDate()
            if(date !in scope.from..scope.through||scope.accountId!=null&&entry.postings.none { it.accountId==scope.accountId })continue
            val snapshot=fx[entry.fxSnapshotId]
            val month=LedgerPeriods.monthFor(date,monthStart)
            for(posting in entry.postings) {
                val type=accountTypes[posting.accountId]
                if(type!=AccountType.INCOME&&type!=AccountType.EXPENSE)continue
                val group=posting.accountId.removeSuffix(":${posting.currency}")
                if(scope.categoryId!=null&&posting.accountId!="${scope.categoryId}:${posting.currency}")continue
                val amount=if(type==AccountType.INCOME)Math.negateExact(posting.signedMinor)else posting.signedMinor
                total.add(type,amount,posting.currency,snapshot)
                months.getOrPut(month) { CashFlowAccumulator(target) }.add(type,amount,posting.currency,snapshot)
                if(posting.accountId.endsWith(":${posting.currency}")) {
                    (if(type==AccountType.INCOME)incomeCategories else categories).getOrPut(group) { ReportAccumulator(target) }.add(amount,posting.currency,snapshot)
                }
            }
        }
        return SpendingSummary(total.total(),categories.mapValues { it.value.total() },months.mapValues { it.value.total() },incomeCategories.mapValues { it.value.total() })
    }

    fun goalCapacity(balance:Long,otherAllocations:List<Long>):Long {
        require(otherAllocations.all { it>=0 });val reserved=otherAllocations.fold(0L,Math::addExact)
        return maxOf(0,Math.subtractExact(balance,reserved))
    }
}


private class CashFlowAccumulator(currency:Currency) {
    private val income=ReportAccumulator(currency)
    private val expenses=ReportAccumulator(currency)

    fun add(type:AccountType,minor:Long,currency:Currency,snapshot:FxSnapshot?) {
        (if(type==AccountType.INCOME)income else expenses).add(minor,currency,snapshot)
    }

    fun total()=CashFlowTotals(income.total(),expenses.total())
}

private class ReportAccumulator(private val target:Currency) {
    private val sum=MinorUnitSum()
    private var complete=true

    fun add(minor:Long,currency:Currency,snapshot:FxSnapshot?) {
        if(currency==target)sum.add(minor)
        else if(snapshot!=null)sum.add(minor,snapshot.perUsd.getValue(target),snapshot.perUsd.getValue(currency))
        else if(minor!=0L)complete=false
    }

    fun total()=ReportTotal(Money(sum.rounded(),target),complete)
}
