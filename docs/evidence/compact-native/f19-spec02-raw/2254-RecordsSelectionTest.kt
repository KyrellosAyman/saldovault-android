package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class RecordsSelectionTest {
    private val month=YearMonth.of(2026,1)
    private val zone=ZoneId.of("Africa/Cairo")
    private val a=Account("a","A",Currency.EGP,AccountType.ASSET)
    private val b=Account("b","B",Currency.EGP,AccountType.ASSET)
    private val food=Account("food:EGP","Food",Currency.EGP,AccountType.EXPENSE)
    private val income=Account("income:EGP","Income",Currency.EGP,AccountType.INCOME)
    private fun at(day:Int)=month.atDay(day).atTime(12,0).atZone(zone).toInstant()
    private fun pay(id:String,account:Account,minor:Long,day:Int,kind:EntryKind,note:String)=Ledger.payment(id,id,account,if(kind==EntryKind.INCOME)income else food,Money(minor,Currency.EGP),kind,note,at(day))
    private val old=pay("old",a,1000,2,EntryKind.EXPENSE,"Original token")
    private val entries=listOf(old,old.reversal("reverse",at(2)).copy(id="reverse",note="Unrelated correction reason"),pay("work",a,2500,10,EntryKind.EXPENSE,"Work lunch"),pay("holiday",b,4000,20,EntryKind.EXPENSE,"Holiday"),pay("refund",b,500,20,EntryKind.REFUND,"Refund"),pay("salary",a,7000,10,EntryKind.INCOME,"Salary"),pay("outside",b,900,1,EntryKind.EXPENSE,"Outside").copy(occurredAt=at(1).minusSeconds(86400)))
    private val tags=mapOf("old" to listOf("Work"),"work" to listOf("Work"),"salary" to listOf("Work"),"holiday" to listOf("Holiday"),"refund" to listOf("Holiday"))
    private fun select(scope:ReportScope=RecordsSelection.scope(month),tag:String="",query:String="",day:Int?=null)=RecordsSelection.select(entries,{tags[it].orEmpty()},month,zone,scope,tag,query,day)
    @Test fun blankBoundsFollowMonthAndArabicDigitsUseExactDates() {
        assertEquals(ReportScope(LocalDate.of(2026,1,1),LocalDate.of(2026,1,31)),RecordsSelection.scope(month))
        assertEquals(ReportScope(LocalDate.of(2026,2,1),LocalDate.of(2026,2,28)),RecordsSelection.scope(month.plusMonths(1)))
        assertEquals(ReportScope(LocalDate.of(2026,1,10),LocalDate.of(2026,1,20),"a"),RecordsSelection.scope(month," ٢٠٢٦-٠١-١٠ ","٢٠٢٦-٠١-٢٠","a"))
    }
    @Test fun invalidBoundsAreRejectedAndDisjointValidBoundsStayEmpty() {
        for((from,through)in listOf("2026-02-30" to "","2026-01-20" to "2026-01-10","not-a-date" to ""))assertTrue(runCatching { RecordsSelection.scope(month,from,through) }.isFailure)
        assertTrue(select(RecordsSelection.scope(month,"2026-02-01","2026-02-28")).isEmpty())
        val explicit=RecordsSelection.scope(month,"2026-01-10","2026-01-20")
        assertTrue(select(explicit,day=2).isEmpty());assertEquals(LocalDate.of(2026,1,10),explicit.from);assertEquals(LocalDate.of(2026,1,20),explicit.through)
        assertTrue(runCatching { select(day=32) }.isFailure)
    }
    @Test fun monthAccountDateTagAndSearchIntersect() {
        val scope=RecordsSelection.scope(month,"2025-12-01","2026-01-20","a")
        assertEquals(listOf("work"),select(scope,"#work","lunch").map { it.id })
        assertEquals(listOf("work","salary"),select(scope,"Work",day=10).map { it.id })
        assertFalse(select().any { it.id=="outside" })
        assertTrue(select(query="no matching record").isEmpty())
    }
    @Test fun searchAndTagKeepTheReversalOfAMatchedOriginal() {
        val selected=select(tag="work",query="original token")
        assertEquals(listOf("old","reverse"),selected.map { it.id })
        assertEquals(0L,FinancialReports.total(listOf(a,b,food,income),selected,emptyList(),AccountType.EXPENSE,Currency.EGP).amount.minor)
        assertEquals(listOf("old","reverse","work","salary"),select(query="WORK").map { it.id })
    }
    @Test fun refundsAndReversalsProduceExactFilteredFlow() {
        val selected=select();val accounts=listOf(a,b,food,income)
        assertEquals(7000L,FinancialReports.total(accounts,selected,emptyList(),AccountType.INCOME,Currency.EGP).amount.minor)
        assertEquals(6000L,FinancialReports.total(accounts,selected,emptyList(),AccountType.EXPENSE,Currency.EGP).amount.minor)
        assertEquals(listOf("holiday","refund"),select(tag="Holiday").map { it.id })
    }
    @Test fun monthAndCalendarDayUseTheHomeTimezone() {
        val local=ZoneId.of("America/New_York");val boundary=old.copy(occurredAt=Instant.parse("2026-02-01T00:30:00Z"))
        assertEquals(listOf(boundary),RecordsSelection.select(listOf(boundary),{emptyList()},month,local,RecordsSelection.scope(month),day=31))
        assertTrue(RecordsSelection.select(listOf(boundary),{emptyList()},month,ZoneOffset.UTC,RecordsSelection.scope(month)).isEmpty())
    }
    @Test fun localizedDisplaySearchKeepsRawNotesTagsAndMatchedReversals() {
        val original=entries.toList()
        fun localized(entry:JournalEntry)=if(entry.id=="old")"القيد الأصلي"else entry.note
        fun search(query:String,tag:String="")=RecordsSelection.select(entries,{tags[it].orEmpty()},month,zone,RecordsSelection.scope(month,"","","a"),tag,query,displayNote=::localized)
        assertEquals(listOf("old","reverse"),search("الأصلي","work").map { it.id })
        assertEquals(listOf("old","reverse"),search("Original token","work").map { it.id })
        assertEquals(listOf("old","reverse","work","salary"),search("WORK").map { it.id })
        assertTrue(search("الأصلي","Holiday").isEmpty())
        assertEquals(0L,FinancialReports.total(listOf(a,b,food,income),search("الأصلي"),emptyList(),AccountType.EXPENSE,Currency.EGP).amount.minor)
        assertEquals(original,entries);assertEquals("Original token",old.note)
    }
    @Test fun localizedOriginalSearchRetainsItsInPeriodReversal() {
        val original=old.copy(occurredAt=at(1).minusSeconds(86400))
        val correction=old.reversal("correction",at(2)).copy(id="correction",note="Different correction reason")
        val selected=RecordsSelection.select(listOf(original,correction),{tags[it].orEmpty()},month,zone,RecordsSelection.scope(month),"work","الأصلي",
            displayNote={if(it.id==original.id)"القيد الأصلي"else it.note})
        assertEquals(listOf(correction),selected)
        assertEquals(-1000L,FinancialReports.total(listOf(a,b,food,income),selected,emptyList(),AccountType.EXPENSE,Currency.EGP).amount.minor)
        assertEquals("Original token",original.note);assertEquals("Different correction reason",correction.note)
    }
}
