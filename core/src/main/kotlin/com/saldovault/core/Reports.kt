package com.saldovault.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.*

data class ReportScope(val from:LocalDate,val through:LocalDate,val accountId:String?=null,val categoryId:String?=null) {
    init { require(through>=from) }
}
data class ReportTotal(val amount:Money,val complete:Boolean)
object FinancialReports {
    fun total(accounts:List<Account>,entries:List<JournalEntry>,snapshots:List<FxSnapshot>,type:AccountType,target:Currency,scope:ReportScope?=null,zone:ZoneId=ZoneId.of("Africa/Cairo")):ReportTotal {
        require(type in setOf(AccountType.INCOME,AccountType.EXPENSE))
        val map=accounts.associateBy { it.id };val fx=snapshots.associateBy { it.id };var total=BigDecimal.ZERO;var complete=true
        for(e in entries) {
            val day=e.occurredAt.atZone(zone).toLocalDate()
            if(scope!=null&&(day<scope.from||day>scope.through||scope.accountId!=null&&e.postings.none { it.accountId==scope.accountId }))continue
            for(p in e.postings)if(map[p.accountId]?.type==type&&(scope?.categoryId==null||p.accountId=="${scope.categoryId}:${p.currency}")) {
                val m=Money(if(type==AccountType.INCOME)Math.negateExact(p.signedMinor)else p.signedMinor,p.currency)
                if(p.currency==target)total+=m.decimal()else fx[e.fxSnapshotId]?.let { total+=it.convertUnrounded(m,target) }?:run { if(m.minor!=0L)complete=false }
            }
        }
        return ReportTotal(Money(total.movePointRight(2).setScale(0,RoundingMode.HALF_EVEN).longValueExact(),target),complete)
    }
    fun goalCapacity(balance:Long,otherAllocations:List<Long>):Long {
        require(otherAllocations.all { it>=0 });val reserved=otherAllocations.fold(0L,Math::addExact)
        return maxOf(0,Math.subtractExact(balance,reserved))
    }
}
