package com.saldovault.app

import com.saldovault.core.*
import com.saldovault.core.Currency
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.util.UUID

class GoldGroupsTest {
    private val at=Instant.parse("2026-01-01T00:00:00Z")
    private fun id()=UUID.randomUUID().toString()
    private fun piece(weight:String,karat:Int=24,price:Long=12345L,currency:Currency=Currency.EGP): GoldPiece {
        val header=GoldWeight.newHolding(id(),weight,karat,currency,price)
        return GoldPiece(header,weight.toBigDecimal(),karat,at,false,Money(price,currency))
    }

    @Test fun customWeightsSortedNumericallyWithoutRoundingOrMixingPurities() {
        val grouped=groupGold(listOf(piece("31.1"),piece("10"),piece("31.10"),piece("10.001"),piece("5"),piece("10.0",21),piece("10.00")))
        assertEquals(listOf("5 g · 24K","10 g · 24K","10 g · 21K","10.001 g · 24K","31.1 g · 24K"),grouped.map { it.name })
        assertEquals(listOf(1,2,1,1,2),grouped.map { it.pieces.size })
        assertEquals("62.2",grouped.last().weight)
    }

    @Test fun valuesAreSummedPerPieceAndMissingFxIsPartial() {
        val a=piece("8",price=123)
        val b=piece("8",price=321)
        val c=piece("8",price=200,currency=Currency.USD)
        val group=groupGold(listOf(a,b,c)).single()
        val value=Valuator.total(group.pieces.map { it.value },Currency.EGP,null)
        assertEquals(444L,value.total.minor)
        assertEquals(setOf(Currency.USD),value.missingCurrencies)
        assertEquals(3,group.pieces.distinctBy { it.accountId }.size)
    }

    @Test fun sellExactlyOneThenReverseItsSaleWithoutChangingTheOtherPurchase() {
        val a=piece("7.25",price=20000L)
        val b=piece("7.25",price=17000L)
        val bank=Account("bank","Test",Currency.EGP,AccountType.ASSET)
        val accounts=listOf(ManualAssets.account(a.header),ManualAssets.account(b.header),ManualAssets.equity(Currency.EGP),bank)
        val events=mutableListOf<ManualAssetEvent>()
        val entries=mutableListOf<JournalEntry>()
        fun append(item:GoldPiece, action:ManualAssetAction, second:Long) {
            val history=events.filter { it.assetId==item.header.id }
            val request=ManualAssetRequest(id(),id(),"manual-asset:"+id(),history.size,at.plusSeconds(second),at.plusSeconds(entries.size+10L),action)
            val change=ManualAssets.prepare(item.header,history,request,accounts,entries)
            events+=change.event
            change.journal?.let { entries+=it }
        }
        fun inventory()=groupGold(listOf(a,b).map { p ->
            p.copy(sold=ManualAssets.replay(p.header,events.filter { it.assetId==p.header.id }).disposed)
        }).single().pieces
        append(a,ManualAssetAction.Create(a.value.minor),1)
        append(b,ManualAssetAction.Create(b.value.minor),2)
        assertEquals(2,inventory().size)
        append(a,ManualAssetAction.Dispose(22200,bank.id),3)
        assertEquals(b,inventory().single())
        assertEquals(22200L,entries.last().postings.single { it.accountId==bank.id }.signedMinor)
        append(a,ManualAssetAction.Void(2,"Undo test sale"),3)
        assertEquals(setOf(a,b),inventory().toSet())
        ManualAssets.validate(listOf(a.header,b.header),events,accounts,entries)
    }

    @Test fun noZeroCountGroupAfterFinalSale() {
        assertTrue(groupGold(listOf(piece("4.9").copy(sold=true))).isEmpty())
    }
}
