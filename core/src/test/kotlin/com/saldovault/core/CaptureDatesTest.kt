package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class CaptureDatesTest {
    private val at=Instant.parse("2026-10-20T22:30:00Z") // Cairo is already 21 October.
    @Test fun yesterdayResolvesInCairoForEitherLanguage(){listOf("Yesterday I paid 50 EGP","امبارح دفعت خمسين جنيه").forEach { assertEquals(LocalDate.of(2026,10,20),CaptureDates.resolve(it,at).date) }}
    @Test fun dayBeforeYesterdayDoesNotBecomeYesterday(){listOf("day before yesterday paid 50 EGP","اول امبارح دفعت خمسين جنيه").forEach { assertEquals(LocalDate.of(2026,10,19),CaptureDates.resolve(it,at).date) }}
    @Test fun isoAndEgyptianDayFirstDatesSupportArabicDigits(){listOf("paid on 2026-10-18","دفعت يوم ١٨/١٠/٢٠٢٦").forEach { assertEquals(LocalDate.of(2026,10,18),CaptureDates.resolve(it,at).date) }}
    @Test fun invalidFutureAndConflictingDatesRequireReview(){assertTrue(CaptureDates.resolve("2026-02-30",at).issues.contains("invalid_payment_date"));assertTrue(CaptureDates.resolve("tomorrow",at).issues.contains("future_payment_date"));assertTrue(CaptureDates.resolve("yesterday and today",at).issues.contains("multiple_payment_dates_require_review"))}
    @Test fun unsupportedRelativeDateIsNotQuietlyChangedToToday(){assertTrue(CaptureDates.resolve("last Monday I paid",at).issues.contains("relative_payment_date_requires_review"))}
    @Test fun arabicLunchDoesNotMeanTomorrow(){
        listOf("دفعت ٢٣.٥٠ جنيه للغداء من Compact bank","دفعت ثمن الغداء").forEach { assertEquals(CaptureDateHint(null,emptySet()),CaptureDates.resolve(it,at)) }
        listOf("غدا","غداً، سأدفع","وغداً سأدفع","فغداً سأدفع","وبكرة","بكرة","tomorrow").forEach { assertEquals(CaptureDateHint(LocalDate.of(2026,10,22),setOf("future_payment_date")),CaptureDates.resolve(it,at)) }
    }
    @Test fun todayAndTomorrowWithConjunctionRequireReview(){assertEquals(CaptureDateHint(null,setOf("multiple_payment_dates_require_review","future_payment_date")),CaptureDates.resolve("اليوم وغداً",at))}
    @Test fun dateAndReferenceNumbersDoNotBecomeExpenses(){val bank=Account("bank","Bank",Currency.EGP,AccountType.ASSET);val c=FinancialParser.parse("Paid EGP 250 debit card ending 4821 on 18/10/2026 reference 100101 coffee",listOf(bank),listOf(Instrument("bank",PaymentMethod.DEBIT,"4821")),listOf(Category("food","Food","طعام","🍽","#D9B76A",listOf("coffee"))));assertEquals(1,c.size);assertEquals(25000L,c.single().amount!!.minor)}
}
