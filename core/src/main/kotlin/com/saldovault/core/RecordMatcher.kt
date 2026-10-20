package com.saldovault.core

import java.time.Duration
import java.time.Instant

/** Suggestions only. Equal amount/date never establish that two payments are the same. */
object RecordMatcher {
    fun possible(entries:List<JournalEntry>,accountId:String,amount:Money,kind:EntryKind,at:Instant):List<JournalEntry> {
        require(amount.minor>0&&kind in setOf(EntryKind.EXPENSE,EntryKind.INCOME,EntryKind.REFUND))
        val reversed=entries.mapNotNull { it.reversesId }.toSet()
        val signed=if(kind==EntryKind.EXPENSE)Math.negateExact(amount.minor)else amount.minor
        return entries.filter { e->(e.kind==kind||kind==EntryKind.EXPENSE&&e.kind==EntryKind.INSTALLMENT||kind in setOf(EntryKind.EXPENSE,EntryKind.INCOME)&&e.kind==EntryKind.TRANSFER)&&e.id !in reversed&&Duration.between(e.occurredAt,at).abs()<=Duration.ofHours(24)&&
            e.postings.filter { it.accountId==accountId }.let { rows->rows.isNotEmpty()&&rows.all { it.currency==amount.currency }&&rows.fold(0L){n,p->Math.addExact(n,p.signedMinor)}==signed }
        }.sortedBy { Duration.between(it.occurredAt,at).abs() }
    }
}
