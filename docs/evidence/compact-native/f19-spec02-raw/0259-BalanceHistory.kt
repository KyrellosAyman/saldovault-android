package com.saldovault.core

import java.math.BigInteger
import java.time.*
import java.time.temporal.ChronoUnit

data class BalancePoint(val day:LocalDate,val total:Money,val complete:Boolean,val fxId:String?)
object BalanceHistory {
    fun daily(accounts:List<Account>,entries:List<JournalEntry>,quotes:List<FxSnapshot>,target:Currency,from:LocalDate,through:LocalDate,accountId:String?=null,zone:ZoneId=ZoneId.of("Africa/Cairo"),asOf:Instant=Instant.now()):List<BalancePoint> {
        require(through>=from&&ChronoUnit.DAYS.between(from,through)<=3660)
        val selected=accounts.filter { it.type in Ledger.userTypes&&(accountId==null||it.id==accountId) }
        require(accountId==null||selected.isNotEmpty())
        val ids=selected.map { it.id }.toSet();val balances=selected.associate { it.id to BigInteger.ZERO }.toMutableMap()
        val ordered=entries.sortedWith(compareBy<JournalEntry> { it.occurredAt }.thenBy { it.id });var cursor=0
        val fx=quotes.sortedWith(compareBy<FxSnapshot>{it.effectiveAt}.thenBy { it.fetchedAt });var rateCursor=0;var current:FxSnapshot?=null
        return generateSequence(from){it.plusDays(1)}.takeWhile { it<=through }.map { day->
            val end=day.plusDays(1).atStartOfDay(zone).toInstant()
            val valuationAt=minOf(end.minusNanos(1),asOf)
            while(cursor<ordered.size&&ordered[cursor].occurredAt<=valuationAt) {
                ordered[cursor++].postings.filter { it.accountId in ids }.forEach { p->balances[p.accountId]=balances.getValue(p.accountId)+BigInteger.valueOf(p.signedMinor) }
            }
            while(rateCursor<fx.size&&fx[rateCursor].effectiveAt<=valuationAt)current=fx[rateCursor++]
            val valid=current?.takeUnless { it.refreshDueAt(valuationAt) }
            val result=Valuator.total(selected.map { Money(balances.getValue(it.id).let { n->if(n.bitLength()>63)throw ArithmeticException("Balance exceeds supported integer range");n.toLong() },it.currency) },target,valid)
            BalancePoint(day,result.total,result.complete,valid?.id)
        }.toList()
    }
}
