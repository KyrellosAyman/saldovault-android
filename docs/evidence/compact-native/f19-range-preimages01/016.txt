package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class PersonalFinanceTest {
    @Test fun archivedCategoriesStayIdentifiableButAreNotSuggested() {
        val c=Category("food","Food","طعام","🍽","#D9B76A",listOf("coffee"),archivedAt=1)
        assertNull(CategoryResolver.resolve("coffee",listOf(c),mapOf("coffee" to c.id)).categoryId)
        CategoryRules.validateAll(listOf(c));assertEquals("food",c.id)
    }
    @Test fun tagsPreserveArabicAndEmojiAndNormalizeDuplicates() {
        assertEquals(listOf("Holiday","صيف","💎"),EntryTags.validate(listOf("#Holiday","holiday","صيف","💎")))
        assertTrue(runCatching { EntryTags.validate(listOf("bad\ntag")) }.isFailure)
    }
    @Test fun cardDatesClampMonthEndAndPutDueAfterStatement() {
        val cycle=CardCycle(31,5,100000)
        assertEquals(LocalDate.of(2026,2,28),cycle.nextStatement(LocalDate.of(2026,2,1)))
        assertEquals(LocalDate.of(2026,3,5),cycle.dueFor(LocalDate.of(2026,2,28)))
        assertEquals(LocalDate.of(2026,4,30),CardCycle(31,31,null).dueFor(LocalDate.of(2026,3,31)))
    }
    @Test fun balanceHistoryIncludesNativeOpeningAndLiabilitiesWithoutInventingRates() {
        val at=Instant.parse("2026-10-20T09:00:00Z")
        val accounts=listOf(Account("eur","Euro",Currency.EUR,AccountType.ASSET),Account("card","Card",Currency.EGP,AccountType.LIABILITY),Account("equity-eur","Equity",Currency.EUR,AccountType.EQUITY),Account("equity-egp","Equity",Currency.EGP,AccountType.EQUITY))
        val entries=listOf(JournalEntry("opening","one",EntryKind.OPENING,at,"Opening",listOf(Posting("eur",10000,Currency.EUR),Posting("equity-eur",-10000,Currency.EUR))),JournalEntry("card-open","two",EntryKind.OPENING,at,"Card",listOf(Posting("card",-2000,Currency.EGP),Posting("equity-egp",2000,Currency.EGP))))
        entries.forEach { it.validate(accounts.associateBy(Account::id)) }
        val points=BalanceHistory.daily(accounts,entries,emptyList(),Currency.EGP,LocalDate.of(2026,10,19),LocalDate.of(2026,10,20))
        assertTrue(points.first().complete);assertFalse(points.last().complete);assertEquals(-2000L,points.last().total.minor)
        val native=BalanceHistory.daily(accounts,entries,emptyList(),Currency.EUR,LocalDate.of(2026,10,20),LocalDate.of(2026,10,20),"eur")
        assertEquals(10000L,native.single().total.minor);assertTrue(native.single().complete)
    }
    @Test fun historyPreservesMinimumLongAndRejectsOverflowWithoutNewerAndroidApi() {
        val at=Instant.parse("2026-10-20T09:00:00Z");val day=LocalDate.of(2026,10,20)
        val accounts=listOf(Account("asset","Asset",Currency.EGP,AccountType.ASSET),Account("equity1","Equity",Currency.EGP,AccountType.EQUITY),Account("equity2","Equity",Currency.EGP,AccountType.EQUITY))
        val low=JournalEntry("low","low",EntryKind.OPENING,at,"Minimum",listOf(Posting("asset",Long.MIN_VALUE,Currency.EGP),Posting("equity1",Long.MAX_VALUE,Currency.EGP),Posting("equity2",1,Currency.EGP)))
        low.validate(accounts.associateBy { it.id });assertEquals(Long.MIN_VALUE,BalanceHistory.daily(accounts,listOf(low),emptyList(),Currency.EGP,day,day,"asset").single().total.minor)
        val high=JournalEntry("high","high",EntryKind.OPENING,at,"Maximum",listOf(Posting("asset",Long.MAX_VALUE,Currency.EGP),Posting("equity1",-Long.MAX_VALUE,Currency.EGP)))
        val extra=JournalEntry("extra","extra",EntryKind.ADJUSTMENT,at,"Overflow",listOf(Posting("asset",1,Currency.EGP),Posting("equity1",-1,Currency.EGP)))
        assertTrue(runCatching { BalanceHistory.daily(accounts,listOf(high,extra),emptyList(),Currency.EGP,day,day,"asset") }.isFailure)
    }

}
