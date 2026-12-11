package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class RecurringSuggestionsTest {
    private val cash=Account("cash","Cash",Currency.EGP,AccountType.ASSET)
    private val category=Category("subscriptions","Subscriptions","اشتراكات","★","#888888",emptyList())
    private val expense=Account("subscriptions:EGP","Subscriptions",Currency.EGP,AccountType.EXPENSE)
    private val zone=ZoneId.of("Africa/Cairo")
    private val today=LocalDate.of(2026,11,30)
    private fun paid(id:String,date:LocalDate,minor:Long=9999,note:String="Streaming service")=
        Ledger.payment(id,id,cash,expense,Money(minor,Currency.EGP),EntryKind.EXPENSE,note,date.atTime(12,0).atZone(zone).toInstant())
    private fun suggestions(vararg entries:JournalEntry)=RecurringSuggestions.find(listOf(cash,expense),listOf(category),entries.toList(),zone,today)

    @Test fun requiresConfirmationForThreePaidMonthlyEntriesAndSignalsPriceChange() {
        val records=arrayOf(paid("sept",today.minusMonths(2)),paid("oct",today.minusMonths(1)),paid("nov",today,11999))
        val one=suggestions(*records).single()
        assertEquals(RepeatUnit.MONTHS,one.unit)
        assertEquals(today.plusMonths(1),one.next)
        assertEquals(Money(11999,Currency.EGP),one.amount)
        assertEquals(records.toList(),one.evidence)
        assertTrue(one.amountChanged)
    }

    @Test fun ignoresReversedFeesIrregularDatesAndGenericCategoryNames() {
        val records=arrayOf(paid("1",today.minusWeeks(2)),paid("2",today.minusWeeks(1)),paid("3",today))
        assertEquals(RepeatUnit.WEEKS,suggestions(*records).single().unit)
        assertTrue(suggestions(*records,records[2].reversal("undo",records[2].occurredAt)).isEmpty())
        assertTrue(suggestions(*records.map { it.copy(note=category.english) }.toTypedArray()).isEmpty())
        assertTrue(suggestions(records[0],paid("wrong",today.minusDays(3)),records[2]).isEmpty())
    }
}
