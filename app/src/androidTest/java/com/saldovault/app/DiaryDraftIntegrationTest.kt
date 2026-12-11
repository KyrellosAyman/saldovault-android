package com.saldovault.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.CaptureService
import com.saldovault.app.integration.clearCompletedTranscripts
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.Instant
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class DiaryDraftIntegrationTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName="diary-review-"+UUID.randomUUID()+".db"
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private lateinit var capture:CaptureService

    @Before fun prepare()=runBlocking {
        System.loadLibrary("sqlcipher")
        db=Room.databaseBuilder(context,VaultDatabase::class.java,databaseName)
            .openHelperFactory(SupportOpenHelperFactory(ByteArray(32){52})).build()
        repo=VaultRepository(db)
        capture=CaptureService(repo)
        repo.seed()
    }

    @After fun dispose() {
        db.close()
        context.deleteDatabase(databaseName)
    }

    @Test fun missingEntitiesAreCreatedOnceAndTheExactPaymentRemainsAReviewableDraft()=runBlocking {
        val spoken="I paid 25 USD for piano lessons from my Travel Wallet"
        assertEquals(1,capture.ingest(spoken,"voice:test-missing",replaceDraft=true))
        val row=repo.snapshot().docs("candidate").single()
        val payload=JSONObject(row.payload)
        assertEquals("Travel Wallet",payload.getString("suggestedAccount"))
        assertEquals("piano lessons",payload.getString("suggestedCategory"))
        assertEquals(2500L,payload.getLong("minor"))
        assertEquals("USD",payload.getString("currency"))
        assertTrue(repo.snapshot().entries.isEmpty())
        val account=capture.createDraftAccount(row.id,"travel","Travel Wallet",Currency.USD,PaymentMethod.DEBIT,0,row.payload)
        val category=capture.createDraftCategory(row.id,"piano","piano lessons",row.payload)
        assertEquals(account,capture.createDraftAccount(row.id,"another-id","Travel Wallet",Currency.USD,PaymentMethod.DEBIT,0,row.payload))
        assertEquals(category,capture.createDraftCategory(row.id,"another-category","PIANO LESSONS",row.payload))
        assertEquals(row,repo.dao.document(row.id))
        assertTrue(repo.snapshot().entries.isEmpty())
        val amount=Money(2500,Currency.USD)
        capture.confirm(row.id,account,category,amount,EntryKind.EXPENSE,Instant.now(),expectedPayload=row.payload)
        capture.confirm(row.id,account,category,amount,EntryKind.EXPENSE,Instant.now(),expectedPayload=row.payload)
        val state=repo.snapshot()
        val entry=state.entries.single()
        assertEquals(EntryKind.EXPENSE,entry.kind)
        assertEquals(setOf(Posting(account,-2500,Currency.USD),Posting(category+":USD",2500,Currency.USD,category+":USD")),entry.postings.toSet())
        assertEquals(-2500L,state.balance(account))
        assertEquals(spoken,JSONObject(requireNotNull(repo.dao.document(entry.evidenceId!!)).payload).getString("text"))
        assertTrue(state.docs("candidate").isEmpty())
        assertEquals(1,capture.ingest("I paid 30 USD for piano lessons from my Travel Wallet","voice:test-repeat",replaceDraft=true))
        val future=JSONObject(repo.snapshot().docs("candidate").single().payload)
        assertEquals(account,future.getString("account"))
        assertEquals(category,future.getString("category"))
        assertFalse(future.has("suggestedCategory"))
    }

    @Test fun mismatchedCurrencyAndStaleOrProvisionalDraftsCannotChangeLedger()=runBlocking {
        repo.createAccount("Bank",Currency.EGP,AccountType.ASSET,10000,PaymentMethod.DEBIT,null,"bank")
        val phrase="I paid 25 USD for coffee from my Bank"
        capture.ingest(phrase,"voice:stale",replaceDraft=true,provisional=true)
        val live=repo.snapshot().docs("candidate").single()
        assertTrue(runCatching { capture.createDraftCategory(live.id,"new-cat","Coffee shops",live.payload) }.isFailure)
        assertTrue(runCatching { capture.createDraftAccount(live.id,"new-bank","Bank USD",Currency.USD,PaymentMethod.DEBIT,0,live.payload) }.isFailure)
        capture.ingest(phrase,"voice:stale",replaceDraft=true)
        val first=repo.snapshot().docs("candidate").single()
        assertTrue(runCatching { capture.confirm(first.id,"bank","food",Money(2500,Currency.EGP),EntryKind.EXPENSE,Instant.now(),expectedPayload=first.payload) }.isFailure)
        assertEquals(first,repo.dao.document(first.id))
        capture.ingest("I paid 26 USD for coffee from my Bank","voice:stale",replaceDraft=true)
        val current=repo.snapshot().docs("candidate").single()
        assertTrue(runCatching { capture.createDraftCategory(current.id,"new-cat","Coffee shops",first.payload) }.isFailure)
        assertTrue(runCatching { capture.confirm(current.id,"bank","food",Money(2500,Currency.EGP),EntryKind.EXPENSE,Instant.now(),currencyCorrected=true,expectedPayload=first.payload) }.isFailure)
        assertEquals(10000L,repo.snapshot().balance("bank"))
        assertTrue(repo.snapshot().entries.none { it.kind==EntryKind.EXPENSE })
        assertEquals(current,repo.dao.document(current.id))
    }

    @Test fun legacyTransferCompatibilityDoesNotRelaxCurrentReviewSourceChecks()=runBlocking {
        repo.createAccount("Bank",Currency.EGP,AccountType.ASSET,10000,PaymentMethod.DEBIT,null,"bank")
        repo.createAccount("Wallet",Currency.EGP,AccountType.ASSET,0,PaymentMethod.CASH,null,"wallet")
        val id="candidate:legacy-transfer"
        val payload=JSONObject().put("text","Moved 25 EGP").put("provisional",false).toString()
        repo.dao.document(DocumentRow(id,"candidate",payload))
        val amount=Money(2500,Currency.EGP)
        val at=Instant.now()
        assertTrue(runCatching { capture.confirmTransfer(id,"bank","wallet",amount,null,at,expectedPayload=payload) }.isFailure)
        assertEquals(10000L,repo.snapshot().balance("bank"))
        assertNotNull(repo.dao.document(id))
        assertTrue(capture.confirmTransfer(id,"bank","wallet",amount,null,at))
        assertEquals(7500L,repo.snapshot().balance("bank"))
        assertEquals(2500L,repo.snapshot().balance("wallet"))
        assertNull(repo.dao.document(id))
    }

    @Test fun explicitTransferPostsBalancedNativeCurrencyAmounts()=runBlocking {
        repo.createAccount("USD Cash",Currency.USD,AccountType.ASSET,15000,PaymentMethod.CASH,null,"usd")
        repo.createAccount("CIB",Currency.EGP,AccountType.ASSET,0,PaymentMethod.DEBIT,null,"egp")
        val text="I transferred 100 USD from USD Cash to CIB and received 5000 EGP"
        assertEquals(1,capture.ingest(text,"voice:transfer",replaceDraft=true))
        val row=repo.snapshot().docs("candidate").single()
        val json=JSONObject(row.payload)
        assertEquals("usd",json.getString("account"))
        assertEquals("egp",json.getString("destinationAccount"))
        assertEquals(10000L,json.getLong("minor"))
        assertEquals(500000L,json.getLong("receivedMinor"))
        assertTrue(capture.confirmTransfer(row.id,"usd","egp",Money(10000,Currency.USD),Money(500000,Currency.EGP),Instant.now(),expectedPayload=row.payload))
        assertFalse(capture.confirmTransfer(row.id,"usd","egp",Money(10000,Currency.USD),Money(500000,Currency.EGP),Instant.now(),expectedPayload=row.payload))
        val after=repo.snapshot()
        assertEquals(5000L,after.balance("usd"))
        assertEquals(500000L,after.balance("egp"))
        assertEquals(1,after.entries.count { it.kind==EntryKind.TRANSFER })
    }

    @Test fun onlyFinalDecisionClearsTranscriptAndPreservesAudioAndMoney() = runBlocking {
        val id=UUID.randomUUID().toString()
        val text="I paid 25 EGP for coffee. I paid 40 EGP for bread."
        val note=JSONObject().put("status","ready").put("transcript",text)
        repo.dao.document(DocumentRow(id,"voice",note.toString()))
        val chunk="chunk:$id:0"
        repo.dao.document(DocumentRow(chunk,"voicechunk",JSONObject().put("status","done").put("path","sample").put("transcript",text).toString()))
        repo.createAccount("Cash desk",Currency.EGP,AccountType.ASSET,10000,PaymentMethod.CASH,null,"desk")
        assertEquals(2,capture.ingest(text,"voice:$id",replaceDraft=true))
        val rows=repo.snapshot().docs("candidate").sortedBy { it.id }
        assertFalse(JSONObject(rows[0].payload).getString("text").contains("bread"))
        assertFalse(JSONObject(rows[1].payload).getString("text").contains("coffee"))
        capture.confirm(rows[0].id,"desk","food",Money(2500,Currency.EGP),EntryKind.EXPENSE,Instant.now(),expectedPayload=rows[0].payload)
        repo.clearCompletedTranscripts()
        assertEquals(text,JSONObject(repo.dao.document(id)!!.payload).getString("transcript"))
        assertTrue(runCatching { capture.ignore(rows[1].id,"stale") }.isFailure)
        assertNotNull(repo.dao.document(rows[1].id))
        capture.ignore(rows[1].id,rows[1].payload)
        assertTrue(JSONObject(repo.dao.document(id)!!.payload).getBoolean("transcriptCleared"))
        assertEquals("",JSONObject(repo.dao.document(id)!!.payload).getString("transcript"))
        assertFalse(JSONObject(repo.dao.document(chunk)!!.payload).has("transcript"))
        assertEquals("sample",JSONObject(repo.dao.document(chunk)!!.payload).getString("path"))
        assertEquals(7500L,repo.snapshot().balance("desk"))
    }

    @Test fun ignoreAllAndUnrecognizedAndInterruptedAreDistinct() = runBlocking {
        for(status in listOf("ready","interrupted","partial")) {
            val id=UUID.randomUUID().toString()
            val text="I paid 12 EGP for coffee"
            repo.dao.document(DocumentRow(id,"voice",JSONObject().put("status",status).put("transcript",text).toString()))
            capture.ingest(text,"voice:$id",replaceDraft=true)
            val draft=repo.snapshot().docs("candidate").single()
            capture.ignore(draft.id,draft.payload)
            assertEquals(status=="ready",JSONObject(repo.dao.document(id)!!.payload).optBoolean("transcriptCleared"))
        }
        val id=UUID.randomUUID().toString()
        val text="Good afternoon"
        repo.dao.document(DocumentRow(id,"voice",JSONObject().put("status","ready").put("transcript",text).toString()))
        assertEquals(0,capture.ingest(text,"voice:$id",replaceDraft=true))
        repo.clearCompletedTranscripts()
        assertEquals(text,JSONObject(repo.dao.document(id)!!.payload).getString("transcript"))
        assertTrue(repo.snapshot().entries.isEmpty())
    }
}
