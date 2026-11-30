package com.saldovault.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.security.SecureRandom
import java.time.*
import java.util.UUID

/** Own-account transfer confirm from a reviewed capture candidate: atomic, idempotent, never guesses direction. */
@RunWith(AndroidJUnit4::class)
class ConfirmTransferTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="confirm-transfer-${UUID.randomUUID()}.db"
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private lateinit var capture:CaptureService
    private val at=Instant.now()
    @Before fun setup()=runBlocking {
        System.loadLibrary("sqlcipher")
        db=Room.databaseBuilder(context,VaultDatabase::class.java,name).openHelperFactory(SupportOpenHelperFactory(ByteArray(32).also(SecureRandom()::nextBytes))).build()
        repo=VaultRepository(db);repo.seed()
        repo.createAccount("Bank",Currency.EGP,AccountType.ASSET,100000,null,null,"bank")
        repo.createAccount("Wallet",Currency.EGP,AccountType.ASSET,0,null,null,"wallet")
        repo.createAccount("Dollars",Currency.USD,AccountType.ASSET,0,null,null,"usd")
        capture=CaptureService(repo)
    }
    @After fun cleanup(){db.close();context.deleteDatabase(name)}
    private var seq=0
    /** Each call uses a new source id (same id would replace the draft or be skipped once its evidence is posted). */
    private suspend fun newCandidate(text:String="I moved 300 from bank to wallet"):String {
        val before=repo.snapshot().docs("candidate").map { it.id }.toSet()
        assertEquals("exactly one candidate is ingested",1,capture.ingest(text,"voice:${seq++}",provisional=false,occurredAt=at))
        return repo.snapshot().docs("candidate").map { it.id }.single { it !in before }
    }
    private fun egp(m:Long)=Money(m,Currency.EGP)
    @Test fun postsOneBalancedTransferAndRemovesTheCandidateTogether()=runBlocking {
        val id=newCandidate()
        assertTrue(capture.confirmTransfer(id,"bank","wallet",egp(30000),null,at))
        val s=repo.snapshot()
        assertEquals(70000L,s.balance("bank"));assertEquals(30000L,s.balance("wallet"))
        assertNull(repo.dao.document(id));assertEquals(1,s.entries.count { it.kind==EntryKind.TRANSFER })
    }
    @Test fun doubleConfirmPostsOnce()=runBlocking {
        val id=newCandidate()
        assertTrue(capture.confirmTransfer(id,"bank","wallet",egp(30000),null,at))
        assertFalse("second call finds the candidate gone",capture.confirmTransfer(id,"bank","wallet",egp(30000),null,at))
        assertEquals(70000L,repo.snapshot().balance("bank"));assertEquals(1,repo.snapshot().entries.count { it.kind==EntryKind.TRANSFER })
    }
    @Test fun failureAfterPostingRollsBackTransferAndCandidateDelete()=runBlocking {
        val id=newCandidate()
        assertTrue(runCatching { repo.ledgerTransaction { capture.confirmTransfer(id,"bank","wallet",egp(30000),null,at);error("forced failure after confirm") } }.isFailure)
        val s=repo.snapshot()
        assertEquals(100000L,s.balance("bank"));assertEquals(0L,s.balance("wallet"));assertEquals(0,s.entries.count { it.kind==EntryKind.TRANSFER })
        assertNotNull("candidate stays reviewable",repo.dao.document(id))
        assertTrue("retry succeeds",capture.confirmTransfer(id,"bank","wallet",egp(30000),null,at))
        assertEquals(70000L,repo.snapshot().balance("bank"))
    }
    @Test fun similarExistingTransferIsRefusedUnlessUserSaysSeparate()=runBlocking {
        val first=newCandidate();assertTrue(capture.confirmTransfer(first,"bank","wallet",egp(30000),null,at))
        val second=newCandidate("moved 300 to the wallet")
        assertTrue(runCatching { capture.confirmTransfer(second,"bank","wallet",egp(30000),null,at) }.isFailure)
        assertNotNull(repo.dao.document(second));assertEquals(1,repo.snapshot().entries.count { it.kind==EntryKind.TRANSFER })
        assertTrue(capture.confirmTransfer(second,"bank","wallet",egp(30000),null,at,separateTransfer=true))
        assertEquals(2,repo.snapshot().entries.count { it.kind==EntryKind.TRANSFER })
    }
    @Test fun crossCurrencyNeedsAnExplicitReceivedAmountAndSameAccountIsRefused()=runBlocking {
        val id=newCandidate()
        assertTrue(runCatching { capture.confirmTransfer(id,"bank","usd",egp(30000),null,at) }.isFailure)
        assertTrue(runCatching { capture.confirmTransfer(id,"bank","bank",egp(30000),null,at) }.isFailure)
        assertEquals(100000L,repo.snapshot().balance("bank"));assertNotNull(repo.dao.document(id))
    }
    @Test fun futureDateIsRefusedLikeOtherConfirms()=runBlocking {
        val id=newCandidate()
        assertTrue(runCatching { capture.confirmTransfer(id,"bank","wallet",egp(30000),null,at.plusSeconds(3600)) }.isFailure)
        assertNotNull(repo.dao.document(id))
    }
    @Test fun candidateWithoutEvidenceKeyStillConfirms()=runBlocking {
        val id="candidate:no-evidence:0"
        repo.dao.document(DocumentRow(id,"candidate",JSONObject().put("provisional",false).put("text","moved 300").toString()))
        assertTrue(capture.confirmTransfer(id,"bank","wallet",egp(30000),null,at))
        assertNull(repo.snapshot().entries.single { it.kind==EntryKind.TRANSFER }.evidenceId)
    }
    @Test fun missingCandidateReturnsFalseWithoutPosting()=runBlocking {
        assertFalse(capture.confirmTransfer("candidate:missing",fromAccount="bank",toAccount="wallet",debit=egp(1),received=null,at=at))
        assertEquals(0,repo.snapshot().entries.count { it.kind==EntryKind.TRANSFER })
    }

    @Test fun eachDiaryEntryKeepsItsOwnDateAndArabicFutureDatesRequireReview()=runBlocking {
        val reference=Instant.parse("2026-10-20T22:30:00Z")
        val zone=ZoneId.of("Africa/Cairo")
        capture.ingest("I paid 25 EGP yesterday; I paid 30 EGP today","qa-two-dates",occurredAt=reference)
        capture.ingest("دفعت 40 جنيه مقابل الغداء","qa-lunch-date",occurredAt=reference)
        capture.ingest("سأدفع 50 جنيه غداً","qa-future-date",occurredAt=reference)
        val state=repo.snapshot()
        val drafts=state.docs("candidate").map { JSONObject(it.payload) }.associateBy { it.getLong("minor") }
        fun date(minor:Long)=Instant.ofEpochMilli(drafts.getValue(minor).getLong("occurredAt")).atZone(zone).toLocalDate()
        assertEquals(LocalDate.of(2026,10,20),date(2500))
        assertEquals(LocalDate.of(2026,10,21),date(3000))
        assertFalse(drafts.getValue(4000).getJSONArray("issues").toString().contains("future_payment_date"))
        assertTrue(drafts.getValue(5000).getJSONArray("issues").toString().contains("future_payment_date"))
        assertTrue(state.entries.none { it.kind in setOf(EntryKind.EXPENSE,EntryKind.INCOME) })
    }
}
