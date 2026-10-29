package com.saldovault.core

import java.time.*

data class ReportScope(val from:LocalDate,val through:LocalDate,val accountId:String?=null,val categoryId:String?=null) {
    init { require(through>=from) }
}
data class ReportTotal(val amount:Money,val complete:Boolean)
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
        val map=accounts.associateBy { it.id };val fx=snapshots.associateBy { it.id };val total=MinorUnitSum();var complete=true
        for(e in matchingEntries(accounts,entries,type,scope,zone)) {
            for(p in e.postings)if(map[p.accountId]?.type==type&&(scope?.categoryId==null||p.accountId=="${scope.categoryId}:${p.currency}")) {
                val m=Money(if(type==AccountType.INCOME)Math.negateExact(p.signedMinor)else p.signedMinor,p.currency)
                if(p.currency==target)total.add(m.minor)else fx[e.fxSnapshotId]?.let { total.add(m.minor,it.perUsd.getValue(target),it.perUsd.getValue(p.currency)) }?:run { if(m.minor!=0L)complete=false }
            }
        }
        return ReportTotal(Money(total.rounded(),target),complete)
    }
    fun goalCapacity(balance:Long,otherAllocations:List<Long>):Long {
        require(otherAllocations.all { it>=0 });val reserved=otherAllocations.fold(0L,Math::addExact)
        return maxOf(0,Math.subtractExact(balance,reserved))
    }
}
