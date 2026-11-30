package com.saldovault.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class RecurringSuggestion(
    val merchant:String,
    val accountId:String,
    val categoryId:String,
    val amount:Money,
    val unit:RepeatUnit,
    val next:LocalDate,
    val evidence:List<JournalEntry>,
    val amountChanged:Boolean,
)

object RecurringSuggestions {
    private data class Key(val merchant:String,val funding:String,val category:String,val currency:Currency)
    private data class Payment(val at:LocalDate,val entry:JournalEntry,val minor:Long)

    /** Require three comparable paid records. Suggested schedules always await confirmation. */
    fun find(
        accounts:List<Account>,categories:List<Category>,entries:List<JournalEntry>,
        zone:ZoneId,today:LocalDate
    ):List<RecurringSuggestion> {
        val reversed=entries.mapNotNull { it.reversesId }.toSet()
        val eligible=accounts.filter(Ledger::isFundingAccount).map { it.id }.toSet()
        val expenseAccounts=categories.filter { it.archivedAt==null }.flatMap { c->
            Currency.entries.map { "${c.id}:$it" to c }
        }.toMap()
        val grouped=mutableMapOf<Key,MutableList<Payment>>()
        for(entry in entries) {
            if(entry.kind!=EntryKind.EXPENSE||entry.id in reversed||entry.postings.size!=2||entry.note.length !in 2..80)continue
            val debit=entry.postings.singleOrNull { it.accountId in eligible&&it.signedMinor<0 }?:continue
            val charge=entry.postings.singleOrNull { it.signedMinor>0 }?:continue
            val category=expenseAccounts[charge.accountId]?:continue
            if(debit.currency!=charge.currency||debit.signedMinor != -charge.signedMinor)continue
            val merchant=CategoryResolver.normalize(entry.note)
            if(merchant.length<2||merchant in listOf(CategoryResolver.normalize(category.english),CategoryResolver.normalize(category.arabic)))continue
            val day=entry.occurredAt.atZone(zone).toLocalDate()
            if(day<today.minusDays(120)||day>today)continue
            grouped.getOrPut(Key(merchant,debit.accountId,category.id,debit.currency)) { mutableListOf() }
                .add(Payment(day,entry,charge.signedMinor))
        }
        return grouped.mapNotNull { (key,payments)->
            val last=payments.sortedWith(compareBy<Payment> { it.at }.thenBy { it.entry.id }).takeLast(3)
            if(last.size!=3||last.map { it.at }.distinct().size!=3)return@mapNotNull null
            val dates=last.map { it.at }
            val gaps=dates.zipWithNext { a,b->ChronoUnit.DAYS.between(a,b) }
            val monthApart=dates.zipWithNext { a,b->
                b.dayOfMonth in a.dayOfMonth-3..a.dayOfMonth+3 && YearMonth.from(a).plusMonths(1)==YearMonth.from(b)
            }
            val latest=last.last()
            val (unit,next)=when {
                gaps.all { it in 6L..8L }->RepeatUnit.WEEKS to latest.at.plusWeeks(1)
                monthApart.all { it }->RepeatUnit.MONTHS to latest.at.plusMonths(1)
                else->return@mapNotNull null
            }
            if(next<today)return@mapNotNull null
            RecurringSuggestion(latest.entry.note,key.funding,key.category,Money(latest.minor,key.currency),unit,next,
                last.map { it.entry },last.map { it.minor }.distinct().size!=1)
        }.sortedWith(compareBy<RecurringSuggestion> { it.next }.thenBy { it.merchant }.thenBy { it.accountId })
    }
}
