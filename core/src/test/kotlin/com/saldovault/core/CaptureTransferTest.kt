package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class CaptureTransferTest {
    private val bank=Account("bank","Bank",Currency.EGP,AccountType.ASSET)
    private val cash=Account("cash","Cash",Currency.EGP,AccountType.ASSET)
    private val usd=Account("usd","Dollar",Currency.USD,AccountType.ASSET)
    private val at=Instant.parse("2026-11-24T10:00:00Z")
    private val accounts=(listOf(bank,cash,usd)+listOf(Currency.EGP,Currency.USD).map { Account(Ledger.clearingId(it),"FX",it,AccountType.CLEARING) }).associateBy { it.id }
    private fun egp(m:Long)=Money(m,Currency.EGP)

    @Test fun sameCurrencyTransferIsBalancedAndEvidenceLinked() {
        val e=CaptureTransfer.build("e1","candidate:x:2","source:x",bank,cash,egp(100000),null,at,"Transfer",null)
        e.validate(accounts)
        assertEquals(EntryKind.TRANSFER,e.kind);assertEquals("candidate:x:2",e.idempotencyKey);assertEquals("source:x",e.evidenceId)
        assertEquals(0L,e.postings.sumOf { it.signedMinor })
        assertEquals(-100000L,Ledger.balance("bank",listOf(e)));assertEquals(100000L,Ledger.balance("cash",listOf(e)))
    }
    @Test fun deposit_neverCreatesOneSidedIncomeOrExpense() {
        val e=CaptureTransfer.build("e1","k",null,bank,cash,egp(5),null,at,"t",null)
        assertTrue(e.postings.none { it.categoryId!=null })
        assertTrue(e.postings.all { it.accountId in setOf("bank","cash") })
    }
    @Test fun crossCurrencyNeedsAnExplicitReceivedAmountAndNeverFabricatesOne() {
        assertThrows(IllegalArgumentException::class.java) { CaptureTransfer.build("e","k",null,bank,usd,egp(100000),null,at,"t",null) }
        val e=CaptureTransfer.build("e","k",null,bank,usd,egp(100000),Money(2000,Currency.USD),at,"t","fx1")
        e.validate(accounts)
        assertEquals(0L,e.postings.filter { it.currency==Currency.EGP }.sumOf { it.signedMinor })
        assertEquals(0L,e.postings.filter { it.currency==Currency.USD }.sumOf { it.signedMinor })
        assertEquals("fx1",e.fxSnapshotId)
    }
    @Test fun invalidChoicesAreRejected() {
        fun bad(f:()->Unit)=assertThrows(IllegalArgumentException::class.java,f)
        bad { CaptureTransfer.build("e","k",null,bank,bank,egp(1),null,at,"t",null) }
        bad { CaptureTransfer.build("e","k",null,bank,cash,egp(0),null,at,"t",null) }
        bad { CaptureTransfer.build("e","k",null,bank,cash,Money(1,Currency.USD),null,at,"t",null) }
        bad { CaptureTransfer.build("e","k",null,bank.copy(archived=true),cash,egp(1),null,at,"t",null) }
        bad { CaptureTransfer.build("e","k",null,bank,usd,egp(1),egp(1),at,"t",null) }
    }
    @Test fun reversalNetsToZero() {
        val e=CaptureTransfer.build("e1","k",null,bank,cash,egp(100000),null,at,"t",null)
        val r=e.reversal("reverse:e1",at)
        assertEquals(0L,Ledger.balance("bank",listOf(e,r)));assertEquals(0L,Ledger.balance("cash",listOf(e,r)))
    }
    @Test fun duplicateSuggestionIsWithin24hSameAccountsSameAmountAndIgnoresReversed() {
        val e=CaptureTransfer.build("e1","k",null,bank,cash,egp(100000),null,at,"t",null)
        assertEquals(1,CaptureTransfer.possibleDuplicates(listOf(e),bank,cash,egp(100000),at.plusSeconds(3600)).size)
        assertEquals(0,CaptureTransfer.possibleDuplicates(listOf(e),bank,cash,egp(100001),at).size)
        assertEquals(0,CaptureTransfer.possibleDuplicates(listOf(e),bank,cash,egp(100000),at.plusSeconds(90000)).size)
        assertEquals(0,CaptureTransfer.possibleDuplicates(listOf(e,e.reversal("r",at)),bank,cash,egp(100000),at).size)
    }
}
