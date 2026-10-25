package com.saldovault.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.Instant
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class LedgerUndoTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="undo-${UUID.randomUUID()}.db"
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private fun open() { db=Room.databaseBuilder(context,VaultDatabase::class.java,name).openHelperFactory(SupportOpenHelperFactory(ByteArray(32){43})).build();repo=VaultRepository(db) }
    @Before fun setup()=runBlocking { System.loadLibrary("sqlcipher");open();repo.seed();repo.createAccount("Undo cash",Currency.EGP,AccountType.ASSET,100000,null,null,"bank") }
    @After fun cleanup() { db.close();context.deleteDatabase(name) }
    private val text="Paid EGP 5 for amber"
    private suspend fun review(source:String,category:String):JournalEntry {
        val capture=CaptureService(repo);capture.ingest(text,source)
        val candidate=repo.snapshot().docs("candidate").single()
        capture.confirm(candidate.id,"bank",category,Money(500,Currency.EGP),EntryKind.EXPENSE,Instant.now(),separatePayment=true)
        return repo.snapshot().entries.single { it.idempotencyKey==candidate.id }
    }
    private suspend fun inferred(source:String):String? {
        CaptureService(repo).ingest(text,source)
        val candidate=repo.snapshot().docs("candidate").single()
        val category=JSONObject(candidate.payload).optional("category")
        repo.dao.deleteDocument(candidate.id)
        return category
    }
    @Test fun delayedPaymentRetryCannotOverwriteLaterTagEdits()=runBlocking {
        val at=Instant.now();repo.postPayment("bank","food",555,EntryKind.EXPENSE,"First save",at,"one-save",tags=listOf("Original"))
        val original=repo.snapshot().entries.single { it.idempotencyKey=="one-save" }
        repo.setEntryTags(original.id,listOf("Reviewed"));val before=repo.fingerprint()
        repeat(3) { repo.postPayment("bank","food",555,EntryKind.EXPENSE,"First save",at,"one-save",tags=listOf("Original")) }
        assertEquals(listOf("Reviewed"),repo.snapshot().tags(original.id));assertEquals(before,repo.fingerprint())
        db.close();open();repo.postPayment("bank","food",555,EntryKind.EXPENSE,"First save",at,"one-save",tags=listOf("Original"))
        assertEquals(before,repo.fingerprint());assertEquals(99445L,repo.snapshot().balance("bank"));assertEquals(original,repo.snapshot().entries.single { it.idempotencyKey=="one-save" })
    }
    @Test fun reversalRestoresPriorLearningWithoutChangingOriginalEvidence()=runBlocking {
        val legacy=DocumentRow("learned:"+FinancialParser.fingerprint(text),"learned",JSONObject().put("phrase",CategoryResolver.normalize(text)).put("category","health").toString(),17)
        repo.dao.document(legacy);val original=review("amber-original","food");assertEquals("food",inferred("amber-before-undo"))
        val source=repo.dao.document(original.evidenceId!!)!!;repo.reverse(original.id,"Wrong review")
        assertEquals("health",inferred("amber-after-undo"));assertEquals(legacy,repo.dao.document(legacy.id));assertEquals(source,repo.dao.document(source.id));assertEquals(original,repo.dao.entryWithPostingsByKey(original.idempotencyKey)!!.domain())
        val s=repo.snapshot();assertEquals(100000L,s.balance("bank"));val reverse=s.entries.single { it.reversesId==original.id };assertEquals(original.postings.map { it.copy(signedMinor=Math.negateExact(it.signedMinor)) }.sortedBy { it.accountId },reverse.postings.sortedBy { it.accountId })
        val before=repo.fingerprint();assertTrue(runCatching { repo.reverse(original.id,"Again") }.isFailure);assertEquals(before,repo.fingerprint())
        db.close();open();assertEquals("health",inferred("amber-after-reopen"));assertEquals(100000L,repo.snapshot().balance("bank"))
    }
    @Test fun outOfOrderReversalsNeverResurrectAnUndoneCategoryChoice()=runBlocking {
        val first=review("amber-first","health");val second=review("amber-second","food");val third=review("amber-third","transport")
        repo.reverse(first.id,"Old review");assertEquals("transport",inferred("amber-latest"))
        repo.reverse(third.id,"Latest review");assertEquals("food",inferred("amber-middle"))
        repo.reverse(second.id,"Last active review");assertNull(inferred("amber-none"));assertEquals(100000L,repo.snapshot().balance("bank"))
        assertEquals(3,repo.snapshot().entries.count { it.kind==EntryKind.EXPENSE });assertEquals(3,repo.snapshot().entries.count { it.kind==EntryKind.REVERSAL })
    }
    @Test fun postedDiaryEditsKeepMoneySourcesAndReviewChoicesImmutable()=runBlocking {
        val capture=CaptureService(repo);repo.dao.document(DocumentRow("diary","voice",JSONObject().put("status","ready").put("transcript",text).put("startedAt",System.currentTimeMillis()).toString()))
        val original=review("voice:diary","food");val source=repo.dao.document(original.evidenceId!!)!!;val entries=repo.snapshot().entries
        capture.editDiary(repo,"diary","Paid EGP 50 for taxi","Receipt wording","first")
        capture.editDiary(repo,"diary","Paid EGP 500 for taxi","Delayed retry","first")
        capture.editDiary(repo,"diary","دفعت ٥ جنيه for amber","Bilingual wording","second")
        val voice=JSONObject(repo.dao.document("diary")!!.payload);assertEquals(text,voice.getString("originalTranscript"));assertEquals("دفعت ٥ جنيه for amber",voice.getString("transcript"));assertTrue(voice.getBoolean("postedEvidence"));assertEquals(2,voice.getInt("revision"))
        val revisions=repo.snapshot().docs("transcriptRevision").associate { it.id to JSONObject(it.payload) };assertEquals(2,revisions.size);assertEquals(text,revisions.getValue("transcriptRevision:diary:first").getString("before"));assertEquals("Paid EGP 50 for taxi",revisions.getValue("transcriptRevision:diary:first").getString("after"));assertEquals("Paid EGP 50 for taxi",revisions.getValue("transcriptRevision:diary:second").getString("before"))
        assertEquals(entries,repo.snapshot().entries);assertEquals(source,repo.dao.document(source.id));assertTrue(repo.snapshot().docs("candidate").isEmpty());assertEquals(99500L,repo.snapshot().balance("bank"));assertEquals("food",inferred("amber-after-edits"))
        db.close();open();val before=repo.fingerprint();CaptureService(repo).editDiary(repo,"diary","Changed after restart","Delayed retry","first");assertEquals(before,repo.fingerprint())
    }
    @Test fun linkingReviewLearnsItsChoiceWithoutRepostingAndUndoRetiresIt()=runBlocking {
        val at=Instant.now();repo.postPayment("bank","food",500,EntryKind.EXPENSE,"Original receipt",at,"manual")
        val original=repo.snapshot().entries.single { it.idempotencyKey=="manual" };val entries=repo.snapshot().entries
        val capture=CaptureService(repo);capture.ingest(text,"amber-link",occurredAt=at);val candidate=repo.snapshot().docs("candidate").single()
        repeat(3) { capture.confirm(candidate.id,"bank","health",Money(500,Currency.EGP),EntryKind.EXPENSE,at,existingEntryId=original.id) }
        assertEquals(entries,repo.snapshot().entries);assertEquals(1,repo.snapshot().docs("captureLink").size);assertEquals("health",inferred("amber-linked-inference"));assertEquals(1,repo.snapshot().docs("captureLearning").size)
        repo.reverse(original.id,"Wrong linked receipt");assertNull(inferred("amber-linked-undone"));assertEquals(100000L,repo.snapshot().balance("bank"));assertEquals(1,repo.snapshot().docs("captureLink").size)
    }
    @Test fun learningHistoryRestoresAcrossKeysAndInvalidReferencesAreAtomic()=runBlocking {
        val first=review("amber-portable-first","health");val second=review("amber-portable-second","food");repo.reverse(first.id,"Old choice")
        val events=repo.snapshot().docs("captureLearning").sortedBy { it.updatedAt };assertEquals(2,events.size);assertTrue(events[0].updatedAt<events[1].updatedAt)
        assertTrue(repo.state.first().docs("captureLearning").isEmpty());val backup=repo.exportJson()
        val restoredName="undo-restore-${UUID.randomUUID()}.db";val restoredDb=Room.databaseBuilder(context,VaultDatabase::class.java,restoredName).openHelperFactory(SupportOpenHelperFactory(ByteArray(32){44})).build()
        try {
            val restored=VaultRepository(restoredDb);restored.seed();restored.restoreJson(backup)
            assertEquals(events,restored.snapshot().docs("captureLearning").sortedBy { it.updatedAt });assertEquals(repo.snapshot().entries.sortedBy { it.id },restored.snapshot().entries.sortedBy { it.id })
            CaptureService(restored).ingest(text,"amber-restored");var candidate=restored.snapshot().docs("candidate").single();assertEquals("food",JSONObject(candidate.payload).getString("category"));restored.dao.deleteDocument(candidate.id)
            restored.reverse(second.id,"Last restored choice");CaptureService(restored).ingest(text,"amber-restored-undone");candidate=restored.snapshot().docs("candidate").single();assertFalse(JSONObject(candidate.payload).has("category"));assertEquals(100000L,restored.snapshot().balance("bank"));restored.dao.deleteDocument(candidate.id)
            val before=restored.fingerprint()
            for(fault in listOf("entry","category","evidence","phrase","updatedAt")) {
                val j=JSONObject(String(backup,Charsets.UTF_8));val row=j.getJSONArray("documents").objects().first { it.getString("kind")=="captureLearning" };val payload=JSONObject(row.getString("payload"))
                if(fault=="updatedAt")row.put("updatedAt",Long.MAX_VALUE)else payload.put(fault,if(fault=="phrase")"NOT normalized!"else"missing")
                row.put("payload",payload.toString());assertTrue("Malformed $fault",runCatching { restored.restoreJson(j.toString().toByteArray()) }.isFailure);assertEquals(before,restored.fingerprint())
            }
        } finally { restoredDb.close();context.deleteDatabase(restoredName) }
    }
    @Test fun reviewedSourceReplayRetainsCorrectionsAcrossReopenAndFreshKeyRestore()=runBlocking {
        val at=Instant.now();val source="voice:stable-replay";val capture=CaptureService(repo)
        assertEquals(1,capture.ingest(text,source,replaceDraft=true,provisional=true,occurredAt=at));val provisional=repo.snapshot().docs("candidate").single()
        assertEquals(1,capture.ingest(text,source,replaceDraft=true,provisional=false,occurredAt=at));val candidate=repo.snapshot().docs("candidate").single();assertEquals(provisional.id,candidate.id)
        capture.confirm(candidate.id,"bank","health",Money(555,Currency.EGP),EntryKind.EXPENSE,at);val entry=repo.snapshot().entries.single { it.idempotencyKey==candidate.id };repo.setEntryTags(entry.id,listOf("Reviewed"))
        val original=repo.snapshot();val evidence=original.documents.single { it.id==entry.evidenceId }
        suspend fun replay(target:VaultRepository) {
            val before=target.fingerprint();val c=CaptureService(target)
            val repeated=coroutineScope { (0 until 8).map { async(Dispatchers.IO) { c.ingest(text,source,replaceDraft=true,occurredAt=at) } }.awaitAll().sum() }
            assertEquals(0,repeated)
            assertEquals(0,c.ingest("Paid EGP 99 for taxi",source,replaceDraft=true,provisional=true,occurredAt=at.plusSeconds(10)))
            assertEquals(before,target.fingerprint());target.dao.document(candidate);c.confirm(candidate.id,"bank","transport",Money(999,Currency.EGP),EntryKind.EXPENSE,at)
            assertEquals(before,target.fingerprint());val after=target.snapshot();assertEquals(original.entries.sortedBy { it.id },after.entries.sortedBy { it.id });assertEquals(original.accounts,after.accounts);assertEquals(evidence,target.dao.document(evidence.id));assertEquals(99445L,after.balance("bank"));assertEquals(listOf("Reviewed"),after.tags(entry.id));assertTrue(after.docs("candidate").isEmpty());assertEquals("health",JSONObject(after.docs("captureLearning").single().payload).getString("category"))
        }
        replay(repo);db.close();open();replay(repo);val archive=repo.exportJson();val restoredName="replay-corrected-${UUID.randomUUID()}.db";val restoredDb=Room.databaseBuilder(context,VaultDatabase::class.java,restoredName).openHelperFactory(SupportOpenHelperFactory(ByteArray(32){69})).build()
        try { val restored=VaultRepository(restoredDb);restored.restoreJson(archive);replay(restored) }finally { archive.fill(0);restoredDb.close();context.deleteDatabase(restoredName) }
    }
    @Test fun trustedAndPendingSmsReplayKeepsIdentityAcrossReopenAndFreshKeyRestore()=runBlocking {
        repo.createAccount("Replay bank",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.DEBIT,"3827","replay-bank");repo.dao.document(DocumentRow("replay-sender","sender",JSONObject().put("sender","REPLAYBANK").put("enabled",true).toString()))
        val at=Instant.now();val message="Paid EGP 125 with debit card ending 3827 for coffee";val capture=CaptureService(repo);capture.approveTemplate("REPLAYBANK",message,"replay-bank",Currency.EGP,EntryKind.EXPENSE,"food")
        val processed=coroutineScope { (0 until 8).map { async(Dispatchers.IO) { capture.ingest(message,"sms:replay-one","REPLAYBANK",occurredAt=at) } }.awaitAll().sum() }
        assertEquals(1,processed);assertTrue(repo.snapshot().docs("candidate").isEmpty());assertEquals(1,repo.snapshot().entries.count { it.kind==EntryKind.EXPENSE })
        assertEquals(1,capture.ingest(message,"sms:replay-two","REPLAYBANK",occurredAt=at.plusSeconds(10)));val candidate=repo.snapshot().docs("candidate").single();assertTrue(JSONObject(candidate.payload).getJSONArray("issues").toString().contains("possible_duplicate"));val original=repo.snapshot()
        suspend fun replay(target:VaultRepository) {
            val before=target.fingerprint();val c=CaptureService(target)
            repeat(3) { assertEquals(0,c.ingest(message,"sms:replay-one","REPLAYBANK",occurredAt=at));assertEquals(0,c.ingest(message,"sms:replay-two","REPLAYBANK",occurredAt=at.plusSeconds(10))) }
            assertEquals(candidate,target.dao.document(candidate.id));assertEquals(before,target.fingerprint());assertTrue(runCatching { c.confirm(candidate.id,"replay-bank","health",Money(12500,Currency.EGP),EntryKind.EXPENSE,at) }.isFailure);assertEquals(before,target.fingerprint());assertEquals(original.entries.sortedBy { it.id },target.snapshot().entries.sortedBy { it.id });assertEquals(87500L,target.snapshot().balance("replay-bank"));assertTrue(target.snapshot().docs("captureLink").isEmpty())
        }
        replay(repo);db.close();open();replay(repo);val archive=repo.exportJson();val restoredName="replay-sms-${UUID.randomUUID()}.db";val restoredDb=Room.databaseBuilder(context,VaultDatabase::class.java,restoredName).openHelperFactory(SupportOpenHelperFactory(ByteArray(32){71})).build()
        try { val restored=VaultRepository(restoredDb);restored.restoreJson(archive);replay(restored) }finally { archive.fill(0);restoredDb.close();context.deleteDatabase(restoredName) }
    }
    @Test fun completedSourceReplayCannotReplaceOriginalEvidence()=runBlocking {
        val capture=CaptureService(repo);capture.ingest(text,"voice:replay",replaceDraft=true);val candidate=repo.snapshot().docs("candidate").single()
        capture.confirm(candidate.id,"bank","food",Money(500,Currency.EGP),EntryKind.EXPENSE,Instant.now());val before=repo.fingerprint();val original=repo.dao.document(JSONObject(candidate.payload).getString("evidence"))!!
        capture.ingest("Paid EGP 99 for taxi","voice:replay",replaceDraft=true)
        assertEquals(original,repo.dao.document(original.id));assertEquals(before,repo.fingerprint());assertTrue(repo.snapshot().docs("candidate").isEmpty())
        val entry=repo.snapshot().entries.single { it.idempotencyKey==candidate.id };repo.reverse(entry.id,"Wrong source")
        val reversed=repo.fingerprint();assertEquals(0,capture.ingest(text,"voice:replay",replaceDraft=true));assertEquals(reversed,repo.fingerprint())
    }
    @Test fun replayedLinkedSourceCannotRewriteResolvedLearning()=runBlocking {
        val at=Instant.now();repo.postPayment("bank","food",500,EntryKind.EXPENSE,"Original receipt",at,"manual-linked")
        val entry=repo.snapshot().entries.single { it.idempotencyKey=="manual-linked" };val capture=CaptureService(repo);capture.ingest(text,"voice:linked-replay",replaceDraft=true,occurredAt=at)
        val candidate=repo.snapshot().docs("candidate").single();capture.confirm(candidate.id,"bank","health",Money(500,Currency.EGP),EntryKind.EXPENSE,at,existingEntryId=entry.id)
        val before=repo.fingerprint();capture.ingest(text,"voice:linked-replay",replaceDraft=true,occurredAt=at)
        repo.dao.document(candidate.id)?.let { capture.confirm(it.id,"bank","transport",Money(500,Currency.EGP),EntryKind.EXPENSE,at,existingEntryId=entry.id) }
        assertEquals(before,repo.fingerprint())
        repo.dao.document(candidate);capture.confirm(candidate.id,"bank","transport",Money(500,Currency.EGP),EntryKind.EXPENSE,at,existingEntryId=entry.id);assertEquals(before,repo.fingerprint())
        assertEquals("health",inferred("amber-replayed-link"));assertEquals(1,repo.snapshot().docs("captureLearning").size);assertEquals(entry,repo.dao.entryWithPostingsByKey("manual-linked")!!.domain())
        assertEquals(99500L,repo.snapshot().balance("bank"))
    }
    @Test fun learningOrderingBoundsRefuseImportAndWritesAtomically()=runBlocking {
        review("amber-order","food");val backup=repo.exportJson();val before=repo.fingerprint()
        for(time in listOf(Long.MAX_VALUE,Long.MAX_VALUE-1)) {
            val j=JSONObject(String(backup,Charsets.UTF_8));j.getJSONArray("documents").objects().single { it.getString("kind")=="captureLearning" }.put("updatedAt",time)
            assertTrue("Unsupported ordering time $time",runCatching { repo.restoreJson(j.toString().toByteArray()) }.isFailure);assertEquals(before,repo.fingerprint())
        }
        val event=repo.snapshot().docs("captureLearning").single();repo.dao.document(event.copy(updatedAt=Long.MAX_VALUE-2))
        val capture=CaptureService(repo);capture.ingest(text,"amber-order-next");val candidate=repo.snapshot().docs("candidate").single();val full=repo.fingerprint()
        assertTrue(runCatching { capture.confirm(candidate.id,"bank","health",Money(500,Currency.EGP),EntryKind.EXPENSE,Instant.now(),separatePayment=true) }.isFailure);assertEquals(full,repo.fingerprint())
    }
    @Test fun invalidLinkedReviewCategoryCannotCreateUnrestorableLearning()=runBlocking {
        val at=Instant.now();repo.postPayment("bank","food",500,EntryKind.EXPENSE,"Original receipt",at,"manual-invalid")
        val entry=repo.snapshot().entries.single { it.idempotencyKey=="manual-invalid" };val capture=CaptureService(repo);capture.ingest(text,"amber-invalid",occurredAt=at);val candidate=repo.snapshot().docs("candidate").single()
        repo.archiveCategory("health",true)
        for(category in listOf("missing","health")) {
            val before=repo.fingerprint();assertTrue("Invalid reviewed category $category",runCatching { capture.confirm(candidate.id,"bank",category,Money(500,Currency.EGP),EntryKind.EXPENSE,at,existingEntryId=entry.id) }.isFailure);assertEquals(before,repo.fingerprint())
        }
    }
}
