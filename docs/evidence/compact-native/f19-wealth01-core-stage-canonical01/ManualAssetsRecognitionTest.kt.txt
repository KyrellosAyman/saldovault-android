package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class ManualAssetsRecognitionTest {
    private val header=ManualAssetHeader("10000000-0000-4000-8000-000000000001","Gold holding",ManualAssetKind.GOLD,Currency.EUR,100000L,"2.5","oz")
    private val managedId="managed:wealth:10000000-0000-4000-8000-000000000001"
    private val equityId="system:valuation:EUR"
    private val at=Instant.parse("2026-10-20T10:00:00Z")
    private fun entry(current:Long,value:Long)=ManualAssets.valuationEntry(header,current,value,"30000000-0000-4000-8000-000000000001","manual-asset:40000000-0000-4000-8000-000000000001",at,"estimate-evidence")

    @Test fun recognitionPostsTheWholeEnteredValueAgainstValuationEquity() {
        val result=entry(0,100000)
        assertNotNull("Nonzero initial recognition must create its journal",result)
        val journal=requireNotNull(result)
        assertEquals(EntryKind.ADJUSTMENT,journal.kind)
        assertEquals(listOf(Posting(managedId,100000,Currency.EUR),Posting(equityId,-100000,Currency.EUR)),journal.postings)
        assertEquals("30000000-0000-4000-8000-000000000001",journal.id)
        assertEquals("manual-asset:40000000-0000-4000-8000-000000000001",journal.idempotencyKey)
        assertEquals(at,journal.occurredAt);assertEquals("estimate-evidence",journal.evidenceId)
        assertNull(journal.fxSnapshotId);assertNull(journal.reversesId)
    }

    @Test fun estimatePostsOnlyTheExactDifference() {
        val result=entry(100000,120000)
        assertNotNull("Changed estimate must create its difference journal",result)
        assertEquals(listOf(Posting(managedId,20000,Currency.EUR),Posting(equityId,-20000,Currency.EUR)),requireNotNull(result).postings)
    }

    @Test fun zeroRecognitionAndUnchangedEstimateNeedNoJournal() {
        assertNull(entry(0,0));assertNull(entry(100000,100000))
    }

    @Test fun rejectsNegativeCurrentValuesBeforeConstructingAJournal() {
        for(current in listOf(-1L,Long.MIN_VALUE)) {
            val failure=runCatching { entry(current,0) }.exceptionOrNull()
            assertTrue("Negative current value must be rejected, got $failure",failure is IllegalArgumentException)
        }
    }

    @Test fun rejectsNegativeNewValuesBeforeConstructingAJournal() {
        for(value in listOf(-1L,Long.MIN_VALUE)) {
            val failure=runCatching { entry(0,value) }.exceptionOrNull()
            assertTrue("Negative new value must be rejected, got $failure",failure is IllegalArgumentException)
        }
    }

    @Test fun rejectsNegativeUnchangedValuesBeforeTheNoJournalReturn() {
        val failure=runCatching { entry(-1,-1) }.exceptionOrNull()
        assertTrue("An unchanged negative balance is still invalid, got $failure",failure is IllegalArgumentException)
    }

    @Test fun downwardEstimateRetainsBalancedSignedLegs() {
        val result=entry(100000,90000)
        assertNotNull("A lower estimate must create its exact negative difference",result)
        assertEquals(listOf(Posting(managedId,-10000,Currency.EUR),Posting(equityId,10000,Currency.EUR)),requireNotNull(result).postings)
    }

    @Test fun estimateCanReduceTheHoldingToZero() {
        val result=entry(100000,0)
        assertNotNull("Reducing a positive carrying value to zero is not metadata-only",result)
        assertEquals(listOf(Posting(managedId,-100000,Currency.EUR),Posting(equityId,100000,Currency.EUR)),requireNotNull(result).postings)
    }

    @Test fun integerBoundariesKeepExactOppositeLegs() {
        val cases=listOf(Triple(0L,Long.MAX_VALUE,Long.MAX_VALUE),Triple(Long.MAX_VALUE,0L,-Long.MAX_VALUE),Triple(Long.MAX_VALUE-1,Long.MAX_VALUE,1L),Triple(Long.MAX_VALUE,Long.MAX_VALUE-1,-1L))
        val accounts=listOf(Account(managedId,header.name,Currency.EUR,AccountType.ASSET),Account(equityId,"Valuation",Currency.EUR,AccountType.EQUITY)).associateBy { it.id }
        for((current,value,expected) in cases) {
            val result=entry(current,value)
            assertNotNull("Changed boundary value must create a journal: $current to $value",result)
            val journal=requireNotNull(result)
            assertEquals(listOf(Posting(managedId,expected,Currency.EUR),Posting(equityId,-expected,Currency.EUR)),journal.postings)
            journal.validate(accounts)
        }
    }

    @Test fun maximumUnchangedValueNeedsNoJournal() {
        assertNull(entry(Long.MAX_VALUE,Long.MAX_VALUE))
    }

    @Test fun nullEvidenceAndNativeJournalMetadataArePreserved() {
        for(currency in Currency.entries) {
            val result=ManualAssets.valuationEntry(header.copy(currency=currency),0,1,"journal-null-evidence","operation-null-evidence",at,null)
            assertNotNull("Positive recognition with optional evidence absent must succeed",result)
            val journal=requireNotNull(result)
            assertEquals(EntryKind.ADJUSTMENT,journal.kind);assertEquals(header.name,journal.note)
            assertEquals("journal-null-evidence",journal.id);assertEquals("operation-null-evidence",journal.idempotencyKey)
            assertEquals(at,journal.occurredAt)
            assertEquals(listOf(Posting(managedId,1,currency),Posting("system:valuation:$currency",-1,currency)),journal.postings)
            assertNull(journal.evidenceId);assertNull(journal.fxSnapshotId);assertNull(journal.reversesId)
            assertTrue(journal.postings.all { it.categoryId==null })
        }
    }

}
