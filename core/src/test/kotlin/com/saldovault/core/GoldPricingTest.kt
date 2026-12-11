package com.saldovault.core

import java.math.BigDecimal
import java.math.BigInteger
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class GoldPricingTest {
    @Test fun totalPaidIsNotMultipliedByGramsOrReplacedBySpotEstimate() {
        val at=Instant.parse("2026-12-11T13:00:00Z")
        val quote=GoldQuote(BigDecimal("3100"),at,at)
        val purchase=Money.parse("50000",Currency.EGP).minor
        val header=ManualAssetHeader("id","Gold",ManualAssetKind.GOLD,Currency.EGP,purchase,"10","g 21K")
        val spot=quote.valueMinor(GoldWeight.grams(header)!!,GoldWeight.karat(header)!!,BigDecimal("50"))
        assertNotEquals(purchase,spot)
        assertEquals(5_000_000L,GoldPurchase.initialRecognitionMinor(header,spot))
        assertEquals(purchase,GoldPurchase.initialRecognitionMinor(header.copy(units="20",unitLabel="g 24K"),spot))
        assertEquals(purchase,GoldPurchase.initialRecognitionMinor(header,null))
        assertEquals(0L,GoldPurchase.initialRecognitionMinor(header.copy(costBasisMinor=0),spot))
        assertEquals(spot,GoldPurchase.initialRecognitionMinor(header.copy(costBasisMinor=null),spot))
        assertEquals(0L,GoldPurchase.initialRecognitionMinor(header.copy(costBasisMinor=null),null))
    }

    @Test fun groupingIsExactAndLocaleIndependent() {
        assertEquals("2,737,286.3",MoneyDisplay.grouped(273728630L))
        assertEquals("-51,577.82",MoneyDisplay.grouped(-5157782L))
        assertEquals("1,000,000.32",MoneyDisplay.grouped(100000032L))
        assertEquals("0",MoneyDisplay.grouped(0L))
        assertEquals("-92,233,720,368,547,758.08",MoneyDisplay.grouped(Long.MIN_VALUE))
        assertEquals("100,000,000,000,000,000",MoneyDisplay.grouped(BigInteger("10000000000000000000")))
    }
    @Test fun spotQuoteWeightPurityAndFxUseSingleExactRounding() {
        val at=Instant.parse("2026-12-11T13:00:00Z")
        val quote=GoldQuote(BigDecimal("3100"),at,at)
        assertEquals(310000L,quote.valueMinor(BigDecimal("31.1034768"),24,BigDecimal.ONE))
        assertEquals(271250L,quote.valueMinor(BigDecimal("31.1034768"),21,BigDecimal.ONE))
        assertEquals(13562500L,quote.valueMinor(BigDecimal("31.1034768"),21,BigDecimal("50")))
        assertFalse(quote.staleAt(at.plusSeconds(3599)))
        assertTrue(quote.staleAt(at.plusSeconds(86401)))
        val h=ManualAssetHeader("id","Gold",ManualAssetKind.GOLD,Currency.EGP,units="2",unitLabel="oz 21K")
        assertEquals(BigDecimal("62.2069536"),GoldWeight.grams(h))
        assertEquals(21,GoldWeight.karat(h))
        assertNull(GoldWeight.grams(h.copy(unitLabel="pieces")))
    }
}
