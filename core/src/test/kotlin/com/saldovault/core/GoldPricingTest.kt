package com.saldovault.core

import java.math.BigDecimal
import java.math.BigInteger
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class GoldPricingTest {
    private val at=Instant.parse("2026-12-11T13:00:00Z")
    private val quote=GoldQuote(mapOf(14 to "3933.25",18 to "5057.25",21 to "5900",22 to "6181",24 to "6742.75")
        .mapValues { it.value.toBigDecimal() },at,at)

    @Test fun goldNameUsesOnlyCanonicalGramsAndSelectedKarat() {
        val id=java.util.UUID.randomUUID().toString()
        val h=GoldWeight.newHolding(id," ٠١٠٫٥٠٠ ",21,Currency.EGP,5000000)
        assertEquals("10.5 g · 21K",h.name)
        assertEquals("10.5",h.units)
        assertEquals("g 21K",h.unitLabel)
        assertEquals("10.5 g · 18K",GoldWeight.name(GoldWeight.grams(h)!!,18))
        assertEquals("10 g · 24K",GoldWeight.newHolding(id,"10.00",24,Currency.USD,null).name)
        for (bad in listOf("","0","-1","1E2","1.2.3"))
            assertThrows(IllegalArgumentException::class.java) { GoldWeight.newHolding(id,bad,21,Currency.EGP,null) }
    }

    @Test fun totalPaidIsNotMultipliedByGramsOrReplacedBySpotEstimate() {
        val purchase=Money.parse("50000",Currency.EGP).minor
        val header=ManualAssetHeader("id","Gold",ManualAssetKind.GOLD,Currency.EGP,purchase,"10","g 21K")
        val spot=quote.valueMinor(GoldWeight.grams(header)!!,GoldWeight.karat(header)!!,Currency.EGP)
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
    @Test fun egyptianKaratsUseDirectPricesWithoutFxOrDoublePurity() {
        assertEquals(5_900_000L,quote.valueMinor(BigDecimal.TEN,21,Currency.EGP))
        assertEquals(618100L,quote.valueMinor(BigDecimal.ONE,22,Currency.EGP))
        assertEquals(50572L,quote.valueMinor(BigDecimal("0.1"),18,Currency.EGP))
        assertEquals(2528531L,quote.valueMinor(BigDecimal.TEN,9,Currency.EGP))
        assertThrows(IllegalArgumentException::class.java) { quote.valueMinor(BigDecimal.ONE,21,Currency.USD) }
        val fx=FxSnapshot("fx","test",at,at,null,mapOf(Currency.USD to BigDecimal.ONE,
            Currency.EGP to BigDecimal("50"),Currency.EUR to BigDecimal("0.90")))
        assertEquals(11800L,quote.valueMinor(BigDecimal.ONE,21,Currency.USD,fx))
        assertEquals(10620L,quote.valueMinor(BigDecimal.ONE,21,Currency.EUR,fx))
        assertFalse(quote.staleAt(at.plusSeconds(3599)))
        assertTrue(quote.staleAt(at.plusSeconds(86401)))
        val h=ManualAssetHeader("id","Gold",ManualAssetKind.GOLD,Currency.EGP,units="2",unitLabel="oz 21K")
        assertEquals(BigDecimal("62.2069536"),GoldWeight.grams(h))
        assertEquals(21,GoldWeight.karat(h))
        assertNull(GoldWeight.grams(h.copy(unitLabel="pieces")))
    }
}
