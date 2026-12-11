package com.saldovault.core

import java.time.*

/** Shared Records selection; reversing a matched original must not create a false positive flow. */
object RecordsSelection {
    fun scope(month:YearMonth,from:String="",through:String="",accountId:String?=null,startDay:Int=1)=ReportScope(
        if(from.isBlank())LedgerPeriods.bounds(month,startDay).start else LocalDate.parse(Digits.normalize(from.trim())),
        if(through.isBlank())LedgerPeriods.bounds(month,startDay).endInclusive else LocalDate.parse(Digits.normalize(through.trim())),accountId?.takeIf { it.isNotBlank() })
    fun select(entries:List<JournalEntry>,tags:(String)->List<String>,month:YearMonth,zone:ZoneId,scope:ReportScope,tag:String="",query:String="",day:Int?=null,displayNote:(JournalEntry)->String={it.note},startDay:Int=1,calendarDate:LocalDate?=null):List<JournalEntry> {
        require(day==null||day in 1..month.lengthOfMonth())
        val tagged=EntryTags.select(entries,tags,tag);val search=query.trim()
        val matching=if(search.isBlank())emptySet()else tagged.filter { it.note.contains(search,ignoreCase=true)||displayNote(it).contains(search,ignoreCase=true)||tags(it.id).any { value->value.contains(search,ignoreCase=true) } }.map { it.id }.toSet()
        return tagged.filter { entry->
            val date=entry.occurredAt.atZone(zone).toLocalDate()
            (search.isBlank()||entry.id in matching||entry.reversesId in matching)&&date in LedgerPeriods.bounds(month,startDay)&&date in scope.from..scope.through&&(calendarDate==null||date==calendarDate)&&(day==null||date.dayOfMonth==day)&&
                (scope.accountId==null||entry.postings.any { it.accountId==scope.accountId })&&
                (scope.categoryId==null||entry.postings.any { it.categoryId==scope.categoryId||it.accountId=="${scope.categoryId}:${it.currency}" })
        }
    }
}
