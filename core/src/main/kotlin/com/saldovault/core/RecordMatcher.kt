package com.saldovault.core

import java.time.Duration
import java.time.Instant
import java.util.TreeSet
import java.math.BigInteger

/** Suggestions only. Equal amount/date never establish that two payments are the same. */
object RecordMatcher {
    private val window=Duration.ofHours(24)
    private val paymentKinds=setOf(EntryKind.EXPENSE,EntryKind.INCOME,EntryKind.REFUND)
    private val ambiguousKinds=setOf(EntryKind.TRANSFER,EntryKind.INSTALLMENT)

    fun possible(entries:List<JournalEntry>,accountId:String,amount:Money,kind:EntryKind,at:Instant):List<JournalEntry> {
        require(amount.minor>0&&kind in paymentKinds)
        val reversed=entries.mapNotNull { it.reversesId }.toSet()
        val signed=if(kind==EntryKind.EXPENSE)Math.negateExact(amount.minor)else amount.minor
        return entries.filter { e->(e.kind==kind||kind!=EntryKind.REFUND&&e.kind in ambiguousKinds)&&e.id !in reversed&&Duration.between(e.occurredAt,at).abs()<=window&&
            e.postings.filter { it.accountId==accountId }.let { rows->rows.isNotEmpty()&&rows.all { it.currency==amount.currency }&&rows.sumOf { BigInteger.valueOf(it.signedMinor) }==BigInteger.valueOf(signed) }
        }.sortedBy { Duration.between(it.occurredAt,at).abs() }
    }

    /** Existence-only lookup for batch import. Rows accepted earlier in the batch are candidates too. */
    class BatchIndex(activeEntries:List<JournalEntry>,private val accountIds:Set<String>) {
        private data class Key(val accountId:String,val currency:Currency,val kind:EntryKind,val signedMinor:Long)
        private val dates=mutableMapOf<Key,TreeSet<Instant>>()

        init { activeEntries.forEach(::add) }

        fun add(entry:JournalEntry) {
            if(entry.kind !in paymentKinds&&entry.kind !in ambiguousKinds)return
            for((account,postings) in entry.postings.filter { it.accountId in accountIds }.groupBy { it.accountId }) {
                val currency=postings.first().currency
                if(postings.any { it.currency!=currency })continue
                val exact=postings.sumOf { BigInteger.valueOf(it.signedMinor) }
                if(exact.signum()==0||exact.bitLength()>63)continue
                val signed=exact.toLong()
                val kind=if(entry.kind in ambiguousKinds) {
                    if(signed<0)EntryKind.EXPENSE else EntryKind.INCOME
                } else entry.kind
                dates.getOrPut(Key(account,currency,kind,signed)) { TreeSet() }.add(entry.occurredAt)
            }
        }

        fun contains(accountId:String,amount:Money,kind:EntryKind,at:Instant):Boolean {
            require(amount.minor>0&&kind in paymentKinds)
            val signed=if(kind==EntryKind.EXPENSE)-amount.minor else amount.minor
            val match=dates[Key(accountId,amount.currency,kind,signed)]?.ceiling(at.minus(window))
            return match!=null&&match<=at.plus(window)
        }
    }
}
