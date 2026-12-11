package com.saldovault.app

import androidx.room.withTransaction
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

/** Explicit prepare, two Maestro journeys, then exact readback on the retained synthetic wallet. */
class LedgerUndoMaestroPhase {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val original="Paid EGP 1.25 for amber"
    private fun marker():File {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(context.packageManager.getPackageInfo(context.packageName,0).longVersionCode==25L)
        return File(context.filesDir,"qa-led03-maestro.json")
    }
    @Test fun prepareUndoJourney():Unit=runBlocking {
        val file=marker();check(!file.exists());check(File(context.filesDir,"qa-led02-maestro-verified.json").isFile)
        val s=repo.snapshot();assertEquals(17,s.entries.size);assertEquals("en",s.setting("language","en"));assertEquals("dark",s.setting("theme","dark"));assertEquals("EGP",s.setting("currency","EGP"))
        assertTrue(s.docs("voice").isEmpty()&&s.docs("candidate").isEmpty()&&s.docs("captureLearning").isEmpty())
        val cash=s.userAccounts().single { it.name=="ACC01 Cash" }.id;assertEquals(11377L,s.balance(cash))
        val bytes=repo.exportJson();val before=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
        before.put("allDocuments",JSONArray(s.documents.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt) })).put("cash",cash)
        repo.db.withTransaction {
            repo.dao.document(DocumentRow("qa-led03-diary","voice",JSONObject().put("status","ready").put("transcript",original).put("startedAt",System.currentTimeMillis()).toString()))
            assertEquals(1,CaptureService(repo).ingest(original,"voice:qa-led03-diary",replaceDraft=true))
        }
        before.put("preparedFingerprint",repo.fingerprint());file.writeText(before.toString())
    }
    @Test fun verifyUndoJourney():Unit=runBlocking {
        val before=JSONObject(marker().readText());val result=File(context.filesDir,"qa-led03-maestro-verified.json");check(!result.exists())
        val initialEntries=before.getJSONArray("entries").objects();val initialDocs=before.getJSONArray("allDocuments").objects();val cash=before.getString("cash")
        repo.db.withTransaction {
            val s=repo.snapshot();assertEquals("en",s.setting("language","en"));assertEquals("dark",s.setting("theme","dark"));assertEquals("EGP",s.setting("currency","EGP"))
            val added=s.entries.filter { it.id !in initialEntries.map { row->row.getString("id") } };assertEquals(2,added.size)
            val payment=added.single { it.kind==EntryKind.EXPENSE };val reversal=added.single { it.kind==EntryKind.REVERSAL }
            val order=compareBy<Posting> { it.accountId }.thenBy { it.signedMinor }
            assertEquals(original,payment.note);assertEquals(listOf(Posting(cash,-125,Currency.EGP),Posting("food:EGP",125,Currency.EGP,"food:EGP")).sortedWith(order),payment.postings.sortedWith(order))
            assertEquals(payment.id,reversal.reversesId);assertEquals(payment.postings.map { it.copy(signedMinor=Math.negateExact(it.signedMinor)) }.sortedWith(order),reversal.postings.sortedWith(order));assertEquals("Reversed: LED03 undo receipt",reversal.note)
            assertFalse(payment.id in repo.dao.activeEntryIds());assertEquals(11377L,s.balance(cash))
            for(account in s.accounts)assertEquals(Ledger.balance(account.id,initialEntries.map(JsonCodec::readEntry)),s.balance(account.id))
            val voice=JSONObject(s.docs("voice").single().payload);assertEquals(original,voice.getString("originalTranscript"));assertEquals("LED03 revised diary",voice.getString("transcript"));assertTrue(voice.getBoolean("postedEvidence"));assertEquals(2,voice.getInt("revision"))
            val source=repo.dao.document(payment.evidenceId!!)!!;assertEquals(original,JSONObject(source.payload).getString("text"));assertEquals("voice:qa-led03-diary",JSONObject(source.payload).getString("sourceId"))
            val event=s.docs("captureLearning").single();val learning=JSONObject(event.payload);assertEquals(payment.id,learning.getString("entry"));assertEquals(source.id,learning.getString("evidence"));assertEquals("food",learning.getString("category"))
            val revisions=s.docs("transcriptRevision").map { JSONObject(it.payload) };assertEquals(2,revisions.size);assertTrue(revisions.all { it.getBoolean("postedEvidence") });assertEquals(setOf(original,"LED03 reviewed diary"),revisions.map { it.getString("before") }.toSet());assertEquals(setOf("LED03 reviewed diary","LED03 revised diary"),revisions.map { it.getString("after") }.toSet())
            assertTrue(s.docs("candidate").isEmpty());val newDocs=s.documents.filter { it.id !in initialDocs.map { row->row.getString("id") } };assertEquals(5,newDocs.size);assertEquals(mapOf("voice" to 1,"source" to 1,"captureLearning" to 1,"transcriptRevision" to 2),newDocs.groupingBy { it.kind }.eachCount())
            val income=FinancialReports.total(s.accounts.map { it.domain() },s.entries,s.fxSnapshots(),AccountType.INCOME,Currency.EGP);val expense=FinancialReports.total(s.accounts.map { it.domain() },s.entries,s.fxSnapshots(),AccountType.EXPENSE,Currency.EGP);assertTrue(income.complete&&expense.complete);assertEquals(2537L,income.amount.minor);assertEquals(550L,expense.amount.minor)
            for(id in listOf("setting:language","setting:theme")) {
                check(repo.dao.document(id)==s.documents.singleOrNull { it.id==id });val old=initialDocs.singleOrNull { it.getString("id")==id }
                if(old==null)repo.dao.deleteDocument(id)else repo.dao.document(DocumentRow(id,old.getString("kind"),old.getString("payload"),old.getLong("updatedAt")))
            }
            val bytes=repo.exportJson();val current=try { JSONObject(String(bytes,Charsets.UTF_8)) }finally { bytes.fill(0) }
            assertEquals(before.getJSONArray("accounts").toString(),current.getJSONArray("accounts").toString())
            assertEquals(initialEntries.map { it.toString() }.sorted(),current.getJSONArray("entries").objects().filter { it.getString("id") !in added.map { e->e.id } }.map { it.toString() }.sorted())
            assertEquals(initialDocs.map { it.toString() }.sorted(),repo.dao.documents().filter { it.id !in newDocs.map { row->row.id } }.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt).toString() }.sorted())
        }
        result.writeText(JSONObject().put("verified",true).put("newEntries",2).put("newDocuments",5).put("originalPostedMinor",125).put("cashMinor",11377).put("incomeMinor",2537).put("expenseMinor",550).put("priorAccountsEntriesAndDocumentsUnchanged",true).toString())
    }
}
