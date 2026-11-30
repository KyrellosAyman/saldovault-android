package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import java.math.BigInteger
import java.time.*

class FinanceTest {
    private val now=Instant.parse("2026-10-20T12:00:00Z")
    private fun fx(eurInEgp: String)=FxSnapshot("rate-$eurInEgp","fixture",now,now,now.plusSeconds(86400),mapOf(Currency.USD to BigDecimal.ONE,Currency.EGP to BigDecimal("50"),Currency.EUR to BigDecimal("50").divide(BigDecimal(eurInEgp),20,java.math.RoundingMode.HALF_EVEN)))
    @Test fun exactMoneyAndArabicDigits() { assertEquals(123456L,Money.parse("١٢٣٤٫٥٦",Currency.EGP).minor); assertEquals(10L,Money.parse("0.10",Currency.USD).minor) }
    @Test(expected=IllegalArgumentException::class) fun tooManyDecimalsRejected() { Money.parse("0.001",Currency.EGP) }
    @Test(expected=IllegalArgumentException::class) fun neverSumCurrencies() { Money(1,Currency.EUR)+Money(1,Currency.EGP) }
    @Test(expected=ArithmeticException::class) fun moneyOverflowRejected() { Money(Long.MAX_VALUE,Currency.EGP)+Money(1,Currency.EGP) }
    @Test fun exactSignedConversionAcceptsBothLimitsAndRejectsLoss() {
        val minimum=BigInteger.valueOf(Long.MIN_VALUE)
        val maximum=BigInteger.valueOf(Long.MAX_VALUE)
        assertEquals(Long.MIN_VALUE,minimum.checkedLongValue())
        assertEquals(Long.MAX_VALUE,maximum.checkedLongValue())
        assertThrows(ArithmeticException::class.java) { (minimum-BigInteger.ONE).checkedLongValue() }
        assertThrows(ArithmeticException::class.java) { (maximum+BigInteger.ONE).checkedLongValue() }
    }
    @Test fun euroStaysEuroAndRevalues() { val eur=Money(100000,Currency.EUR);assertEquals(5000000L,fx("50").convert(eur,Currency.EGP).minor);assertEquals(5500000L,fx("55").convert(eur,Currency.EGP).minor);assertEquals(100000L,eur.minor) }
    @Test fun oldSnapshotStillReportsOriginalSalary() { val recorded=fx("50");fx("55");assertEquals(5000000L,recorded.convert(Money(100000,Currency.EUR),Currency.EGP).minor) }
    @Test fun liabilitiesReduceNetWorth() { assertEquals(140000L,Valuator.total(listOf(Money(100000,Currency.EGP),Money(1000,Currency.EUR),Money(-10000,Currency.EGP)),Currency.EGP,fx("50")).total.minor) }
    @Test fun missingRatesAreNotZeroSilently() { val x=Valuator.total(listOf(Money(500,Currency.EGP),Money(100,Currency.EUR)),Currency.EGP,null);assertFalse(x.complete);assertEquals(setOf(Currency.EUR),x.missingCurrencies);assertEquals(500L,x.total.minor) }
    @Test fun snapshotFreshnessAndRegression() { val q=fx("50");assertFalse(q.staleAt(now));assertTrue(q.staleAt(now.plusSeconds(31*3600)));assertFalse(q.copy(effectiveAt=now.minusSeconds(1)).acceptsAfter(q)) }
    @Test fun unfinishedWesternHomeDayUsesCurrentTimeRatherThanAFutureClosingTime() {
        val at=Instant.parse("2026-10-28T12:00:00Z");val start=Instant.parse("2026-10-28T00:00:00Z");val day=LocalDate.parse("2026-10-28")
        val q=fx("50").copy(effectiveAt=start,fetchedAt=at,nextUpdateAt=start.plusSeconds(86400))
        val bank=Account("eur","Euro",Currency.EUR,AccountType.ASSET);val equity=Account("equity","Opening",Currency.EUR,AccountType.EQUITY)
        val entry=Ledger.payment("opening","opening",bank,equity,Money(10000,Currency.EUR),EntryKind.OPENING,"Opening",at.minusSeconds(1))
        val later=entry.copy(id="future",idempotencyKey="future",occurredAt=at.plusSeconds(6*3600))
        val point=BalanceHistory.daily(listOf(bank,equity),listOf(entry,later),listOf(q),Currency.EGP,day,day,zone=ZoneId.of("America/New_York"),asOf=at).single()
        assertTrue("Current fresh reference rates remain usable before UTC expiry",point.complete);assertEquals(500000L,point.total.minor)
    }
    @Test fun historicalWealthDoesNotCarryAnExpiredQuoteIntoAnUnresolvedDay() {
        val day=LocalDate.parse("2026-10-20");val start=day.atStartOfDay(ZoneOffset.UTC).toInstant()
        val q=fx("50").copy(effectiveAt=start,fetchedAt=start,nextUpdateAt=start.plusSeconds(86400))
        val bank=Account("eur","Euro",Currency.EUR,AccountType.ASSET);val equity=Account("equity","Opening",Currency.EUR,AccountType.EQUITY)
        val entry=Ledger.payment("opening","opening",bank,equity,Money(10000,Currency.EUR),EntryKind.OPENING,"Opening",start.plusSeconds(3600))
        val points=BalanceHistory.daily(listOf(bank,equity),listOf(entry),listOf(q),Currency.EGP,day,day.plusDays(1),zone=ZoneOffset.UTC)
        assertTrue(points.first().complete);assertEquals(500000L,points.first().total.minor)
        assertFalse("A later day without a valid saved quote remains unresolved",points.last().complete)
        assertNull(points.last().fxId)
        val native=BalanceHistory.daily(listOf(bank,equity),listOf(entry),listOf(q),Currency.EUR,day.plusDays(1),day.plusDays(1),zone=ZoneOffset.UTC).single()
        assertTrue(native.complete);assertEquals(10000L,native.total.minor)
    }
    @Test fun utcPublicationDeadlineSurvivesHomeDayAndDstRollover() {
        val effective=Instant.parse("2026-10-29T00:00:00Z")
        val q=fx("50").copy(effectiveAt=effective,fetchedAt=effective,nextUpdateAt=null)
        val deadline=effective.plusSeconds(86400)
        for(zone in listOf("UTC","Africa/Cairo","America/New_York","Pacific/Auckland")) {
            val home=ZoneId.of(zone)
            val homeMidnight=LocalDate.parse("2026-10-30").atStartOfDay(home).toInstant()
            assertEquals(homeMidnight>=deadline,q.refreshDueAt(homeMidnight))
            assertFalse(q.refreshDueAt(deadline.minusMillis(1)))
            assertTrue(q.refreshDueAt(deadline))
            assertTrue(q.refreshDueAt(deadline.plusSeconds(86400)))
            assertFalse(q.refreshDueAt(effective.minusSeconds(86400)))
        }
    }
    @Test fun dailyRefreshBoundaryAndDeclaredProviderDeadline() {
        val fallback=fx("50").copy(effectiveAt=Instant.parse("2026-10-20T00:00:00Z"),nextUpdateAt=null)
        val midnight=Instant.parse("2026-10-21T00:00:00Z")
        assertFalse(fallback.refreshDueAt(midnight.minusNanos(1)));assertTrue(fallback.refreshDueAt(midnight));assertTrue(fallback.refreshDueAt(midnight.plusNanos(1)))
        for(deadline in listOf(Instant.parse("2026-10-20T21:00:00Z"),Instant.parse("2026-10-21T03:00:00Z"))) {
            val declared=fallback.copy(nextUpdateAt=deadline)
            assertFalse(declared.refreshDueAt(deadline.minusNanos(1)));assertTrue(declared.refreshDueAt(deadline));assertTrue(declared.refreshDueAt(deadline.plusNanos(1)))
        }
    }
    @Test fun halfEvenRounding() { val q=FxSnapshot("q","fixture",now,now,null,mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal("2"),Currency.EGP to BigDecimal.ONE));assertEquals(0L,q.convert(Money(1,Currency.EUR),Currency.EGP).minor);assertEquals(2L,q.convert(Money(3,Currency.EUR),Currency.EGP).minor) }
    @Test fun totalsRoundOnce() { val q=FxSnapshot("q","fixture",now,now,null,mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal("2"),Currency.EGP to BigDecimal.ONE));assertEquals(1L,Valuator.total(listOf(Money(1,Currency.EUR),Money(1,Currency.EUR)),Currency.EGP,q).total.minor) }
    @Test fun fxDoesNotTurnValuesEitherSideOfHalfMinorIntoTies() {
        val belowTwo=FxSnapshot("below","fixture",now,now,null,mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal("1.99999999999999999999"),Currency.EGP to BigDecimal.ONE))
        val aboveTwo=belowTwo.copy(id="above",perUsd=belowTwo.perUsd+(Currency.EUR to BigDecimal("2.00000000000000000001")))
        // One divided by just under two is above a half; three divided by just over two is below 1.5.
        for(sign in listOf(1L,-1L)) {
            assertEquals(sign,belowTwo.convert(Money(sign,Currency.EUR),Currency.USD).minor)
            assertEquals(sign,aboveTwo.convert(Money(3*sign,Currency.EUR),Currency.USD).minor)
        }
    }
    @Test fun valuationKeepsExactFractionsUntilTheFinalMinorUnit() {
        val q=FxSnapshot("fraction","fixture",now,now,null,mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal("1.99999999999999999999"),Currency.EGP to BigDecimal("2.00000000000000000001")))
        assertEquals(1L,Valuator.total(listOf(Money(1,Currency.EUR)),Currency.USD,q).total.minor)
        assertEquals(1L,Valuator.total(listOf(Money(3,Currency.EGP)),Currency.USD,q).total.minor)
        assertEquals(1L,Valuator.total(listOf(Money(1,Currency.EUR),Money(1,Currency.EGP)),Currency.USD,q).total.minor)
    }
    @Test fun historicalReportKeepsExactSavedRateFractions() {
        val q=FxSnapshot("saved","fixture",now,now,null,mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal("1.99999999999999999999"),Currency.EGP to BigDecimal.ONE))
        val bank=Account("eur","Euro",Currency.EUR,AccountType.ASSET);val income=Account("salary","Salary",Currency.EUR,AccountType.INCOME)
        val entry=Ledger.payment("salary","salary",bank,income,Money(1,Currency.EUR),EntryKind.INCOME,"Salary",now,q.id)
        val newer=q.copy(id="newer",effectiveAt=now.plusSeconds(1),fetchedAt=now.plusSeconds(1),perUsd=q.perUsd+(Currency.EUR to BigDecimal("3")))
        assertEquals(1L,FinancialReports.total(listOf(bank,income),listOf(entry),listOf(q,newer),AccountType.INCOME,Currency.USD).amount.minor)
        assertEquals(1L,Ledger.balance(bank.id,listOf(entry)))
    }
    @Test fun exactFxHandlesNegativeTiesDecimalScalesCancellationAndOverflow() {
        val q=FxSnapshot("ties","fixture",now,now,null,mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal("2"),Currency.EGP to BigDecimal.ONE))
        for((minor,expected) in listOf(-7L to -4L,-5L to -2L,-3L to -2L,-1L to 0L,1L to 0L,3L to 2L,5L to 2L,7L to 4L)) {
            assertEquals(expected,q.convert(Money(minor,Currency.EUR),Currency.USD).minor)
            assertEquals(expected,Valuator.total(listOf(Money(minor,Currency.EUR)),Currency.USD,q).total.minor)
        }
        val scaled=q.copy(perUsd=q.perUsd+(Currency.EUR to BigDecimal("0.02"))+(Currency.EGP to BigDecimal("2E+1")))
        assertEquals(1000L,scaled.convert(Money(1,Currency.EUR),Currency.EGP).minor)
        assertEquals(1L,scaled.convert(Money(1000,Currency.EGP),Currency.EUR).minor)
        assertEquals(-1L,Valuator.total(listOf(Money(Long.MIN_VALUE,Currency.USD),Money(Long.MAX_VALUE,Currency.USD)),Currency.USD,q).total.minor)
        assertTrue(runCatching { Valuator.total(listOf(Money(Long.MAX_VALUE,Currency.USD),Money(1,Currency.USD)),Currency.USD,q) }.exceptionOrNull() is ArithmeticException)
    }
    @Test fun creditPurchaseAndRepaymentAreNotDoubleExpense() {
        val bank=Account("bank","Bank",Currency.EGP,AccountType.ASSET);val card=Account("card","Card",Currency.EGP,AccountType.LIABILITY);val food=Account("food","Food",Currency.EGP,AccountType.EXPENSE)
        val e=Ledger.payment("buy","buy",card,food,Money(25000,Currency.EGP),EntryKind.EXPENSE,"Dinner",now)
        val repay=Ledger.transfer("repay","repay",bank,card,Money(25000,Currency.EGP),Money(25000,Currency.EGP),now,"Repayment")
        val accounts=listOf(bank,card,food).associateBy { it.id };e.validate(accounts);repay.validate(accounts)
        assertEquals(0L,Ledger.balance("card",listOf(e,repay)));assertEquals(25000L,Ledger.balance("food",listOf(e,repay)))
    }
    @Test fun crossCurrencyTransferAndFeeBalanceSeparately() {
        val a=Account("eur","Euro",Currency.EUR,AccountType.ASSET);val b=Account("egp","Pound",Currency.EGP,AccountType.ASSET);val fee=Account("fees","Fees",Currency.EUR,AccountType.EXPENSE)
        val systems=Currency.entries.map { Account(Ledger.clearingId(it),"Clearing",it,AccountType.CLEARING) }
        val e=Ledger.transfer("fx","fx",a,b,Money(10000,Currency.EUR),Money(550000,Currency.EGP),now,"Exchange",Money(200,Currency.EUR),fee)
        e.validate((systems+listOf(a,b,fee)).associateBy { it.id });assertEquals(-10200L,Ledger.balance(a.id,listOf(e)));assertEquals(200L,Ledger.balance(fee.id,listOf(e)))
    }
    @Test(expected=IllegalArgumentException::class) fun unbalancedEntryRejected() { val a=Account("a","A",Currency.EGP,AccountType.ASSET);JournalEntry("x","x",EntryKind.ADJUSTMENT,now,"",listOf(Posting("a",1,Currency.EGP),Posting("a",1,Currency.EGP))).validate(mapOf(a.id to a)) }
    @Test fun refundsAndReversalsUndoBalances() { val a=Account("a","A",Currency.EGP,AccountType.ASSET);val f=Account("f","F",Currency.EGP,AccountType.EXPENSE);val e=Ledger.payment("e","e",a,f,Money(250,Currency.EGP),EntryKind.EXPENSE,"",now);assertEquals(0L,Ledger.balance(a.id,listOf(e,e.reversal("undo",now)))) }
    @Test fun monthEndReturnsToOriginalAnchor() { val r=Recurrence("m",LocalDate.parse("2027-01-31"));assertEquals(listOf("2027-01-31","2027-02-28","2027-03-31"),(0L..2L).map { r.dateAt(it).toString() }) }
    @Test fun leapYearReturnsToFebruary29() { val r=Recurrence("y",LocalDate.parse("2024-02-29"),unit=RepeatUnit.YEARS);assertEquals("2025-02-28",r.dateAt(1).toString());assertEquals("2028-02-29",r.dateAt(4).toString()) }
    @Test fun lastFridayAndEveryTwoWeeks() { val r=Recurrence("f",LocalDate.parse("2027-01-01"),unit=RepeatUnit.MONTH_WEEKDAY);assertEquals("2027-01-29",r.dateAt(0).toString());assertEquals("2027-02-26",r.dateAt(1).toString());assertEquals("2026-11-13",Recurrence("w",LocalDate.parse("2026-10-30"),every=2,unit=RepeatUnit.WEEKS).dateAt(1).toString()) }
    @Test fun oldDailyRuleUsesBoundedWindow() { val r=Recurrence("d",LocalDate.parse("1990-01-01"),unit=RepeatUnit.DAYS);assertEquals(3,r.between(LocalDate.parse("2026-10-20"),LocalDate.parse("2026-10-22")).size) }
    @Test fun recurrenceEndsAndIdsStable() { val r=Recurrence("m",LocalDate.parse("2026-10-20"),unit=RepeatUnit.DAYS,maxCount=2);val a=r.between(r.anchor,r.anchor.plusDays(30));assertEquals(2,a.size);assertEquals(a,r.between(r.anchor,r.anchor.plusDays(30))) }
    @Test fun partialInterestAndFeesDoNotPayPrincipal() { val o=Installment("o",3500000,now).allocate(Allocation("p",100000,5000,1000));assertEquals(3400000L,o.remaining());assertEquals(InstallmentStatus.PARTIAL,o.status(now.plusSeconds(1)));assertEquals(106000L,o.allocations.first().total());assertEquals(o,o.allocate(o.allocations.first())) }
    @Test fun priorDeficitIncludedInShortfall() { assertEquals(460000L,Installment("o",60000,now).shortfall(3160000,3560000)) }
    @Test fun paidOnlyAfterFullPrincipalAllocation() { val o=Installment("o",100,now);assertEquals(InstallmentStatus.OVERDUE,o.status(now.plusSeconds(1)));assertEquals(InstallmentStatus.PAID,o.allocate(Allocation("p",100,10,0)).status(now)) }
    @Test fun weekWarningIsCalendarBased() { val zone=ZoneId.of("Africa/Cairo");val due=ZonedDateTime.of(2026,10,27,9,0,0,0,zone);val o=Installment("o",100,due.toInstant());assertFalse(o.warningDue(due.minusDays(7).minusSeconds(1).toInstant(),zone));assertTrue(o.warningDue(due.minusDays(7).toInstant(),zone)) }
}
