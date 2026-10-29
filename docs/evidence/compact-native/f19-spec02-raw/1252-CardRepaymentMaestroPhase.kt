package com.saldovault.app

import androidx.room.withTransaction
import androidx.work.*
import com.saldovault.app.integration.DueWorker
import kotlinx.coroutines.Dispatchers
import java.util.UUID
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.CaptureService
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Ordered synthetic prepare/manual payment/evidence/link/readback phases; never run as a class. */
class CardRepaymentMaestroPhase {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val debit="Paid EGP 1 cash for Cedar"
    private val credit="Received USD 0.02 credit card for Cedar"
    private fun file(name:String)=File(context.filesDir,"qa-card03-$name.json")
    private fun guard() {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(context.packageManager.getPackageInfo(context.packageName,0).longVersionCode==25L)
        check(File(context.filesDir,"qa-card02-maestro-verified.json").isFile)
    }
    private suspend fun snapshot():JSONObject {
        val bytes=repo.exportJson();val j=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
        return j.put("allDocuments",JSONArray(repo.dao.documents().map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt) }))
    }
    private val pendingReceipt="Pending Paid EGP 0.03 cash via Cypress for coffee ref 6301"
    private val finalReceipt="Paid EGP 0.03 cash via Cypress for coffee ref 6301"
    @Test fun preparePendingReceiptReview():Unit=runBlocking {
        guard();check(File(context.filesDir,"qa-link02-evidence-verified.json").isFile);val marker=File(context.filesDir,"qa-link03-before.json");check(!marker.exists())
        val s=repo.snapshot();assertEquals(21,s.entries.size);assertTrue(s.docs("candidate").isEmpty());assertEquals("en",s.setting("language","en"));assertEquals("dark",s.setting("theme","dark"));val cash=s.userAccounts().single { it.name=="ACC01 Cash" }.id;assertEquals(14047L,s.balance(cash))
        check(repo.dao.document("instrument:qa-link03-cypress")==null&&repo.dao.document("qa-link03-sender")==null);assertTrue(repo.possiblePayments(cash,Money(3,Currency.EGP),EntryKind.EXPENSE,java.time.Instant.now()).isEmpty())
        val before=snapshot().put("cash",cash);marker.writeText(before.toString())
        repo.db.withTransaction {
            repo.saveInstrument("instrument:qa-link03-cypress",Instrument(cash,PaymentMethod.CASH,aliases=listOf("Cypress")))
            repo.dao.document(DocumentRow("qa-link03-sender","sender",JSONObject().put("sender","CYPRESSBANK").put("enabled",true).toString()))
            val capture=CaptureService(repo);capture.approveTemplate("CYPRESSBANK",finalReceipt,cash,Currency.EGP,EntryKind.EXPENSE,"food");assertEquals(1,capture.ingest(pendingReceipt,"qa-link03-pending","CYPRESSBANK"))
            val current=repo.snapshot();assertEquals(s.entries.sortedBy { it.id },current.entries.sortedBy { it.id });val draft=current.docs("candidate").single();val p=JSONObject(draft.payload);assertTrue(p.isNull("kind"));assertEquals(3L,p.getLong("minor"));assertEquals(cash,p.getString("account"));assertEquals(pendingReceipt,p.getString("text"))
            before.put("pendingCandidate",draft.id).put("pendingEvidence",p.getString("evidence")).put("preparedFingerprint",repo.fingerprint())
        }
        marker.writeText(before.toString())
    }
    @Test fun deliverFinalReceiptWithoutPostingPending():Unit=runBlocking {
        guard();val base=JSONObject(File(context.filesDir,"qa-link03-before.json").readText());val checkpoint=File(context.filesDir,"qa-link03-settled.json");check(!checkpoint.exists());assertEquals(base.getString("preparedFingerprint"),repo.fingerprint())
        val pending=repo.dao.document(base.getString("pendingCandidate"))!!;assertEquals(1,CaptureService(repo).ingest(finalReceipt,"qa-link03-final","CYPRESSBANK"))
        val s=repo.snapshot();val originals=base.getJSONArray("entries").objects().map(JsonCodec::readEntry);val added=s.entries.filter { e->originals.none { it.id==e.id } };assertEquals(1,added.size);val payment=added.single();assertEquals(EntryKind.EXPENSE,payment.kind);assertEquals(finalReceipt,payment.note);assertEquals(14044L,s.balance(base.getString("cash")));assertEquals(pending,repo.dao.document(pending.id));assertEquals(22,s.entries.size)
        checkpoint.writeText(JSONObject().put("payment",payment.id).put("entry",JsonCodec.entry(payment)).toString())
        File(context.filesDir,"qa-link03-settled-summary.json").writeText(JSONObject().put("verified",true).put("entries",22).put("newActualExpenses",1).put("pendingStillInReview",true).put("pendingAmountMinor",3).toString())
    }
    @Test fun verifyPendingFinalLinkPreservesOriginalWallet():Unit=runBlocking {
        guard();val base=JSONObject(File(context.filesDir,"qa-link03-before.json").readText());val checkpoint=JSONObject(File(context.filesDir,"qa-link03-settled.json").readText());val result=File(context.filesDir,"qa-link03-verified.json");check(!result.exists())
        repo.db.withTransaction {
            val s=repo.snapshot();assertEquals("en",s.setting("language","en"));assertEquals("dark",s.setting("theme","dark"));assertTrue(s.docs("candidate").isEmpty());assertEquals(22,s.entries.size)
            val originals=base.getJSONArray("entries").objects().map(JsonCodec::readEntry);val payment=s.entries.single { it.id==checkpoint.getString("payment") };assertEquals(JsonCodec.readEntry(checkpoint.getJSONObject("entry")),payment);assertEquals(originals.sortedBy { it.id },s.entries.filter { it.id!=payment.id }.sortedBy { it.id });assertEquals(base.getJSONArray("accounts").toString(),snapshot().getJSONArray("accounts").toString())
            val cash=base.getString("cash");val postings=listOf(Posting(cash,-3,Currency.EGP),Posting("food:EGP",3,Currency.EGP,"food:EGP"));val order=compareBy<Posting> { it.accountId }.thenBy { it.signedMinor };assertEquals(postings.sortedWith(order),payment.postings.sortedWith(order));for(a in s.accounts)assertEquals(Math.addExact(Ledger.balance(a.id,originals),postings.filter { it.accountId==a.id }.sumOf { it.signedMinor }),s.balance(a.id))
            val oldDocs=base.getJSONArray("allDocuments").objects();val oldIds=oldDocs.map { it.getString("id") }.toSet();val added=s.documents.filter { it.id !in oldIds };assertEquals(mapOf("instrument" to 1,"sender" to 1,"smsTemplate" to 1,"source" to 2,"sourceIndex" to 2,"captureResult" to 1,"captureLink" to 1,"captureLearning" to 1),added.groupingBy { it.kind }.eachCount())
            val link=JSONObject(added.single { it.kind=="captureLink" }.payload);assertEquals(payment.id,link.getString("entry"));assertEquals(base.getString("pendingEvidence"),link.getString("evidence"));assertEquals(base.getString("pendingCandidate"),link.getString("candidate"));assertFalse(link.optBoolean("voided"))
            val review=link.getJSONObject("review");assertEquals(cash,review.getString("account"));assertEquals("food",review.getString("category"));assertEquals(3L,review.getLong("minor"));assertEquals("EGP",review.getString("currency"));assertEquals("EXPENSE",review.getString("kind"));assertEquals(payment.occurredAt.atZone(java.time.ZoneId.of("Africa/Cairo")).toLocalDate(),java.time.Instant.ofEpochMilli(review.getLong("occurredAt")).atZone(java.time.ZoneId.of("Africa/Cairo")).toLocalDate())
            val learning=added.single { it.kind=="captureLearning" };val learned=JSONObject(learning.payload);assertEquals("capture-learning:"+base.getString("pendingCandidate"),learning.id);assertEquals(payment.id,learned.getString("entry"));assertEquals(base.getString("pendingEvidence"),learned.getString("evidence"));assertEquals(CategoryResolver.normalize(pendingReceipt),learned.getString("phrase"));assertEquals("food",learned.getString("category"));assertFalse(learned.optBoolean("voided"));assertTrue(learning.updatedAt>=added.single { it.kind=="captureLink" }.updatedAt&&learning.updatedAt<=System.currentTimeMillis())
            for((id,text) in listOf(base.getString("pendingEvidence") to pendingReceipt,requireNotNull(payment.evidenceId) to finalReceipt)) { val p=JSONObject(repo.dao.document(id)!!.payload);assertEquals(text,p.getString("text"));assertEquals("CYPRESSBANK",p.getString("sender")) }
            for(id in listOf("setting:language","setting:theme")) { val old=oldDocs.singleOrNull { it.getString("id")==id };if(old==null)repo.dao.deleteDocument(id)else repo.dao.document(DocumentRow(id,old.getString("kind"),old.getString("payload"),old.getLong("updatedAt"))) }
            assertEquals(oldDocs.map { it.toString() }.sorted(),repo.dao.documents().filter { it.id in oldIds }.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt).toString() }.sorted())
            val fingerprint=repo.fingerprint();val capture=CaptureService(repo);repeat(8){assertEquals(0,capture.ingest(pendingReceipt,"qa-link03-pending","CYPRESSBANK"));assertEquals(0,capture.ingest(finalReceipt,"qa-link03-final","CYPRESSBANK"))};assertEquals(fingerprint,repo.fingerprint())
        }
        result.writeText(JSONObject().put("verified",true).put("originalEntries",21).put("entries",22).put("newActualExpenses",1).put("actualAmountMinor",3).put("newMoneyFromLinking",0).put("cashMinor",14044).put("allOriginalAccountsJournalsDocumentsPreserved",true).put("bothSourcesRetained",true).toString())
    }
    @Test fun prepareEvidenceUnlink():Unit=runBlocking {
        guard();check(File(context.filesDir,"qa-link01-replay-verified.json").isFile)
        val marker=File(context.filesDir,"qa-link02-evidence.json");check(!marker.exists())
        val s=repo.snapshot();assertEquals(21,s.entries.size);assertTrue(s.docs("candidate").isEmpty());assertEquals("en",s.setting("language","en"));assertEquals("dark",s.setting("theme","dark"))
        val source=s.docs("source").single { JSONObject(it.payload).optString("sourceId")=="qa-card03-debit" }
        val link=s.docs("captureLink").single { JSONObject(it.payload).getString("evidence")==source.id };val p=JSONObject(link.payload);assertFalse(p.has("review")||p.optBoolean("voided"))
        marker.writeText(snapshot().put("link",link.id).put("evidence",source.id).put("learning","capture-learning:"+p.getString("candidate")).put("payment",p.getString("entry")).toString())
    }
    private suspend fun verifyUnlinkMoney(base:JSONObject) {
        val s=repo.snapshot();assertEquals(21,s.entries.size);assertEquals(base.getJSONArray("entries").objects().map(JsonCodec::readEntry).sortedBy { it.id },s.entries.sortedBy { it.id });assertEquals(base.getJSONArray("accounts").toString(),snapshot().getJSONArray("accounts").toString())
        val changed=setOf(base.getString("link"),base.getString("learning"),"setting:language","setting:theme")
        base.getJSONArray("allDocuments").objects().filter { it.getString("id") !in changed }.forEach { old->assertEquals(DocumentRow(old.getString("id"),old.getString("kind"),old.getString("payload"),old.getLong("updatedAt")),repo.dao.document(old.getString("id"))) }
        for(id in listOf(base.getString("link"),base.getString("learning"))) {
            val old=base.getJSONArray("allDocuments").objects().single { it.getString("id")==id };val current=repo.dao.document(id)!!;val p=JSONObject(current.payload)
            assertTrue(p.getBoolean("voided"));val time=p.getLong("voidedAt");assertTrue(time>=old.getLong("updatedAt"));p.remove("voided");p.remove("voidedAt");assertEquals(old.getString("payload"),p.toString());assertEquals(old.getString("kind"),current.kind)
            assertEquals(if(id==base.getString("link"))time else old.getLong("updatedAt"),current.updatedAt)
        }
    }
    @Test fun verifyEvidenceReturnedToReview():Unit=runBlocking {
        guard();val base=JSONObject(File(context.filesDir,"qa-link02-evidence.json").readText());val result=File(context.filesDir,"qa-link02-returned.json");check(!result.exists());verifyUnlinkMoney(base)
        val s=repo.snapshot();val candidate=s.docs("candidate").single();val p=JSONObject(candidate.payload);assertEquals(base.getString("evidence"),p.getString("evidence"));assertEquals(debit,p.getString("text"));assertTrue(p.isNull("minor")&&p.isNull("kind")&&p.isNull("account"));assertFalse(p.optBoolean("provisional"))
        val old=base.getJSONArray("allDocuments").objects().map { it.getString("id") }.toSet();assertEquals(listOf(candidate.id),s.documents.filter { it.id !in old }.map { it.id })
        val before=repo.fingerprint();repeat(3){CaptureService(repo).unlink(base.getString("link"))};assertEquals(before,repo.fingerprint())
        result.writeText(JSONObject().put("verified",true).put("entries",21).put("pending",1).put("originalSourcesAndMoneyUnchanged",true).toString())
    }
    @Test fun verifyEvidenceRelinkPreservesWallet():Unit=runBlocking {
        guard();check(File(context.filesDir,"qa-link02-returned.json").isFile);val base=JSONObject(File(context.filesDir,"qa-link02-evidence.json").readText());val result=File(context.filesDir,"qa-link02-evidence-verified.json");check(!result.exists())
        repo.db.withTransaction {
            verifyUnlinkMoney(base);val s=repo.snapshot();assertEquals("en",s.setting("language","en"));assertEquals("dark",s.setting("theme","dark"));assertTrue(s.docs("candidate").isEmpty())
            val original=base.getJSONArray("allDocuments").objects();val oldIds=original.map { it.getString("id") }.toSet();val added=s.documents.filter { it.id !in oldIds };assertEquals(2,added.size)
            val link=JSONObject(added.single { it.kind=="captureLink" }.payload);assertFalse(link.optBoolean("voided"));assertEquals(base.getString("payment"),link.getString("entry"));assertEquals(base.getString("evidence"),link.getString("evidence"))
            val review=link.getJSONObject("review");assertEquals(100L,review.getLong("minor"));assertEquals("EGP",review.getString("currency"));assertEquals("EXPENSE",review.getString("kind"));assertEquals("food",review.getString("category"));assertEquals(s.userAccounts().single { it.name=="ACC01 Cash" }.id,review.getString("account"));assertFalse(review.has("text"))
            val learning=JSONObject(added.single { it.kind=="captureLearning" }.payload);assertEquals(base.getString("payment"),learning.getString("entry"));assertEquals(base.getString("evidence"),learning.getString("evidence"));assertEquals("food",learning.getString("category"));assertEquals(CategoryResolver.normalize(debit),learning.getString("phrase"))
            for(id in listOf("setting:language","setting:theme")) { val old=original.singleOrNull { it.getString("id")==id };if(old==null)repo.dao.deleteDocument(id)else repo.dao.document(DocumentRow(id,old.getString("kind"),old.getString("payload"),old.getLong("updatedAt"))) }
            val before=repo.fingerprint();val capture=CaptureService(repo);repeat(8){capture.unlink(base.getString("link"));assertEquals(0,capture.ingest(debit,"qa-card03-debit","CEDARBANK"));assertEquals(0,capture.ingest(credit,"qa-card03-credit","CEDARBANK"))};assertEquals(before,repo.fingerprint())
        }
        result.writeText(JSONObject().put("verified",true).put("entries",21).put("newJournals",0).put("newLinks",1).put("undoneLinks",1).put("originalSourcesAndMoneyUnchanged",true).put("allOtherDocumentsUnchanged",true).toString())
    }
    @android.annotation.SuppressLint("RestrictedApi")
    @Test fun prepareCompletedSourceReplay():Unit=runBlocking {
        guard();check(file("verified").isFile);val marker=File(context.filesDir,"qa-link01-replay.json");check(!marker.exists());val s=repo.snapshot();assertEquals(21,s.entries.size);assertTrue(s.docs("candidate").isEmpty());assertEquals("en",s.setting("language","en"));assertEquals("dark",s.setting("theme","dark"))
        assertTrue(s.docs("recurring").isEmpty()&&s.docs("occurrence").isEmpty());assertEquals("0",s.setting("audioRetentionDays","0"))
        val before=repo.fingerprint();val manager=WorkManager.getInstance(context) as androidx.work.impl.WorkManagerImpl
        repeat(4) {
            val parameters=WorkerParameters(UUID.randomUUID(),Data.EMPTY,emptyList(),WorkerParameters.RuntimeExtras(),0,0,manager.configuration.executor,Dispatchers.Default,manager.workTaskExecutor,manager.configuration.workerFactory,ProgressUpdater { _,_,_->error("Unexpected progress") },ForegroundUpdater { _,_,_->error("Unexpected foreground") })
            assertEquals(ListenableWorker.Result.success(),DueWorker(context.applicationContext,parameters).doWork());assertEquals(before,repo.fingerprint())
        }
        val capture=CaptureService(repo)
        repeat(8) { for((name,text) in listOf("debit" to debit,"credit" to credit))assertEquals(0,capture.ingest(text,"qa-card03-$name","CEDARBANK")) }
        assertEquals(before,repo.fingerprint());assertEquals(2,s.docs("captureLink").size)
        marker.writeText(JSONObject().put("fingerprint",before).put("appearance",JSONArray(s.documents.filter { it.id in listOf("setting:language","setting:theme") }.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt) })).toString())
    }
    @Test fun verifyCompletedSourceReplay():Unit=runBlocking {
        guard();val marker=JSONObject(File(context.filesDir,"qa-link01-replay.json").readText());val result=File(context.filesDir,"qa-link01-replay-verified.json");check(!result.exists())
        repo.db.withTransaction {
            val s=repo.snapshot();assertEquals("en",s.setting("language","en"));assertEquals("dark",s.setting("theme","dark"));assertEquals(21,s.entries.size);assertTrue(s.docs("candidate").isEmpty())
            for(id in listOf("setting:language","setting:theme")) {
                check(repo.dao.document(id)==s.documents.singleOrNull { it.id==id });val old=marker.getJSONArray("appearance").objects().singleOrNull { it.getString("id")==id }
                if(old==null)repo.dao.deleteDocument(id)else repo.dao.document(DocumentRow(id,old.getString("kind"),old.getString("payload"),old.getLong("updatedAt")))
            }
            assertEquals(marker.getString("fingerprint"),repo.fingerprint());val capture=CaptureService(repo)
            repeat(8) { for((name,text) in listOf("debit" to debit,"credit" to credit))assertEquals(0,capture.ingest(text,"qa-card03-$name","CEDARBANK")) }
            assertEquals(marker.getString("fingerprint"),repo.fingerprint())
        }
        result.writeText(JSONObject().put("verified",true).put("entries",21).put("replayCalls",32).put("directDueWorkerExecutions",4).put("newCandidates",0).put("newJournals",0).put("fullWalletFingerprintUnchanged",true).toString())
    }
    @Test fun prepareManualRepayment():Unit=runBlocking {
        guard();check(!file("before").exists());val s=repo.snapshot()
        assertEquals(20,s.entries.size);assertEquals("en",s.setting("language","en"));assertEquals("dark",s.setting("theme","dark"));assertTrue(s.docs("candidate").isEmpty());assertTrue(s.docs("captureLink").isEmpty())
        assertEquals(14147L,s.balance(s.userAccounts().single { it.name=="ACC01 Cash" }.id));assertEquals(-2500L,s.balance(s.userAccounts().single { it.name=="ACC01 Card" }.id))
        file("before").writeText(snapshot().toString())
    }
    @Test fun verifyManualAndPrepareDebitEvidence():Unit=runBlocking {
        guard();check(!file("payment").exists());val before=JSONObject(file("before").readText());val s=repo.snapshot()
        val originals=before.getJSONArray("entries").objects().map(JsonCodec::readEntry);val added=s.entries.filter { e->originals.none { it.id==e.id } };assertEquals(1,added.size);val payment=added.single()
        assertEquals(originals.sortedBy { it.id },s.entries.filter { it.id!=payment.id }.sortedBy { it.id });assertEquals(EntryKind.TRANSFER,payment.kind);assertEquals("Transfer · ACC01 Cash → ACC01 Card",payment.note);assertNull(payment.evidenceId);assertNull(payment.reversesId)
        val cash=s.userAccounts().single { it.name=="ACC01 Cash" }.id;val card=s.userAccounts().single { it.name=="ACC01 Card" }.id
        val expected=listOf(Posting(cash,-100,Currency.EGP),Posting(card,2,Currency.USD),Posting(Ledger.clearingId(Currency.EGP),100,Currency.EGP),Posting(Ledger.clearingId(Currency.USD),-2,Currency.USD))
        val order=compareBy<Posting> { it.accountId }.thenBy { it.signedMinor };assertEquals(expected.sortedWith(order),payment.postings.sortedWith(order))
        for(a in s.accounts)assertEquals(Math.addExact(Ledger.balance(a.id,originals),expected.filter { it.accountId==a.id }.sumOf { it.signedMinor }),s.balance(a.id))
        val current=snapshot();assertEquals(before.getJSONArray("accounts").toString(),current.getJSONArray("accounts").toString());assertEquals(before.getJSONArray("allDocuments").toString(),current.getJSONArray("allDocuments").toString())
        file("payment").writeText(current.put("payment",payment.id).put("cash",cash).put("card",card).toString())
        repo.dao.document(DocumentRow("qa-card03-sender","sender",JSONObject().put("sender","CEDARBANK").put("enabled",true).toString()))
        assertEquals(1,CaptureService(repo).ingest(debit,"qa-card03-debit","CEDARBANK",occurredAt=payment.occurredAt));assertEquals(1,repo.snapshot().docs("candidate").size)
    }
    @Test fun verifyDebitAndPrepareCreditEvidence():Unit=runBlocking {
        guard();check(!file("debit-verified").exists());val base=JSONObject(file("payment").readText());verifyMoney(base)
        val s=repo.snapshot();assertTrue(s.docs("candidate").isEmpty());assertEquals(1,s.docs("captureLink").size);assertEquals(base.getString("payment"),JSONObject(s.docs("captureLink").single().payload).getString("entry"))
        file("debit-verified").writeText(JSONObject().put("verified",true).put("entries",21).put("noSecondDebit",true).toString())
        val at=s.entries.single { it.id==base.getString("payment") }.occurredAt
        assertEquals(1,CaptureService(repo).ingest(credit,"qa-card03-credit","CEDARBANK",occurredAt=at));assertEquals(1,repo.snapshot().docs("candidate").size)
    }
    private suspend fun verifyMoney(base:JSONObject) {
        val s=repo.snapshot();assertEquals(base.getJSONArray("entries").objects().map(JsonCodec::readEntry).sortedBy { it.id },s.entries.sortedBy { it.id });assertEquals(21,s.entries.size)
        assertEquals(base.getJSONArray("accounts").toString(),snapshot().getJSONArray("accounts").toString());assertEquals(14047L,s.balance(base.getString("cash")));assertEquals(-2498L,s.balance(base.getString("card")))
    }
    @Test fun verifyBothLinksPreserveWallet():Unit=runBlocking {
        guard();check(file("debit-verified").isFile&&!file("verified").exists());val base=JSONObject(file("payment").readText())
        repo.db.withTransaction {
            verifyMoney(base);val s=repo.snapshot();assertEquals("en",s.setting("language","en"));assertEquals("dark",s.setting("theme","dark"));assertTrue(s.docs("candidate").isEmpty())
            val original=base.getJSONArray("allDocuments").objects();val originalIds=original.map { it.getString("id") }.toSet();val added=s.documents.filter { it.id !in originalIds&&it.id !in listOf("setting:language","setting:theme") }
            assertEquals(8,added.size);assertEquals(1,added.count { it.kind=="sender" });assertEquals(2,added.count { it.kind=="source" });assertEquals(2,added.count { it.kind=="sourceIndex" });assertEquals(2,added.count { it.kind=="captureLink" });assertEquals(1,added.count { it.kind=="captureLearning" })
            for((name,text) in listOf("debit" to debit,"credit" to credit)) {
                val evidence="source:"+FinancialParser.fingerprint("qa-card03-$name:$text");val candidate="candidate:$evidence:0"
                val source=JSONObject(s.documents.single { it.id==evidence&&it.kind=="source" }.payload);assertEquals(text,source.getString("text"));assertEquals("CEDARBANK",source.getString("sender"));assertEquals("qa-card03-$name",source.getString("sourceId"))
                val link=JSONObject(s.documents.single { it.id=="capture-link:$candidate"&&it.kind=="captureLink" }.payload);assertEquals(evidence,link.getString("evidence"));assertEquals(candidate,link.getString("candidate"));assertEquals(base.getString("payment"),link.getString("entry"))
                val index=JSONObject(s.documents.single { it.id=="source-index:"+FinancialParser.fingerprint("CEDARBANK:$text")&&it.kind=="sourceIndex" }.payload);assertEquals(evidence,index.getString("evidence"))
            }
            val debitEvidence="source:"+FinancialParser.fingerprint("qa-card03-debit:$debit");val learned=added.single { it.kind=="captureLearning" };assertEquals("capture-learning:candidate:$debitEvidence:0",learned.id);assertTrue(learned.updatedAt>=0&&learned.updatedAt<Long.MAX_VALUE-1);val learning=JSONObject(learned.payload);assertEquals(debitEvidence,learning.getString("evidence"));assertEquals(base.getString("payment"),learning.getString("entry"));assertEquals(CategoryResolver.normalize(debit),learning.getString("phrase"));assertEquals("food",learning.getString("category"))
            for(id in listOf("setting:language","setting:theme")) {
                check(repo.dao.document(id)==s.documents.singleOrNull { it.id==id });val old=original.singleOrNull { it.getString("id")==id }
                if(old==null)repo.dao.deleteDocument(id)else repo.dao.document(DocumentRow(id,old.getString("kind"),old.getString("payload"),old.getLong("updatedAt")))
            }
            assertEquals(original.map { it.toString() }.sorted(),repo.dao.documents().filter { it.id in originalIds }.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt).toString() }.sorted())
        }
        file("verified").writeText(JSONObject().put("verified",true).put("originalEntries",20).put("manualRepaymentsAdded",1).put("linkedBankEvidence",2).put("entries",21).put("cashMinor",14047).put("cardMinor",-2498).put("allOtherAccountsJournalsAndDocumentsUnchanged",true).toString())
    }
}
