package com.saldovault.app

import android.os.Bundle
import android.os.SystemClock
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.*
import java.util.UUID

/** Explicit stress selections only: isolated encrypted databases, never the retained wallet. */
@RunWith(AndroidJUnit4::class)
class LedgerStressPhase {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="stress-${UUID.randomUUID()}.db"
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private val at=Instant.parse("2026-10-24T12:00:00Z")
    @Before fun setup()=runBlocking {
        System.loadLibrary("sqlcipher")
        db=Room.databaseBuilder(context,VaultDatabase::class.java,name).openHelperFactory(SupportOpenHelperFactory(ByteArray(32){55})).build()
        val sql=db.openHelper.writableDatabase;sql.execSQL("PRAGMA synchronous=FULL")
        db.withTransaction {
            val synchronous=sql.query("PRAGMA synchronous").use { c->check(c.moveToFirst());c.getInt(0) };assertEquals(2,synchronous)
            val journal=sql.query("PRAGMA journal_mode").use { c->check(c.moveToFirst());c.getString(0) }
            metric(JSONObject().put("case","database-mode").put("synchronous",synchronous).put("journal",journal).put("connection","transaction-writer"))
        }
        repo=VaultRepository(db);repo.seed();repo.createAccount("Stress cash",Currency.EGP,AccountType.ASSET,100000,null,null,"bank")
    }
    @After fun cleanup() { db.close();context.deleteDatabase(name) }
    private fun metric(value:JSONObject) {
        InstrumentationRegistry.getInstrumentation().sendStatus(2,Bundle().apply { putString("stream","LED04_METRIC $value\n") })
    }
    @Test fun observedJournalReadsNewRowsAndInvalidatesOnSameSizeRecovery()=runBlocking {
        val states=kotlinx.coroutines.channels.Channel<VaultState>(kotlinx.coroutines.channels.Channel.CONFLATED)
        val observer=launch { repo.state.collect { states.send(it) } }
        suspend fun awaitEntries(predicate:(List<JournalEntry>)->Boolean):List<JournalEntry> = withTimeout(20_000) {
            var observed=emptyList<JournalEntry>()
            while(!predicate(observed))observed=states.receive().entries
            observed
        }
        try {
            awaitEntries { it.size==1 }
            repo.postPayment("bank","food",20,EntryKind.EXPENSE,"First synthetic",at,"observed-first")
            awaitEntries { it.size==2 }
            repo.postPayment("bank","food",25,EntryKind.EXPENSE,"Latest synthetic",at,"observed-next")
            val new=awaitEntries { it.size==3 }
            assertEquals(repo.snapshot().entries,new)
            assertTrue(new.indexOfFirst { it.idempotencyKey=="observed-next" } < new.indexOfFirst { it.idempotencyKey=="observed-first" })

            val archive=JSONObject(String(repo.exportJson(),Charsets.UTF_8))
            archive.getJSONArray("entries").objects().single { it.getString("key")=="observed-next" }
                .put("note","Restored with the same count")
            repo.restoreJson(archive.toString().toByteArray(),repo.fingerprint())
            val restored=awaitEntries { rows->rows.any { it.note=="Restored with the same count" } }
            assertEquals(3,restored.size)
            assertEquals(repo.snapshot().entries,restored)
            assertEquals(99955L,repo.snapshot().balance("bank"))
        } finally { observer.cancelAndJoin();states.close() }
    }
    @Test fun concurrentManualCaptureAndWorkerRetriesKeepExactMoney()=runBlocking {
        val capture=CaptureService(repo);capture.ingest("Paid EGP 5 for amber","stress-capture",occurredAt=at)
        val candidate=repo.dao.documentsOfKinds(listOf("candidate")).single().id
        val today=LocalDate.now(ZoneId.of("Africa/Cairo"))
        val planning=PlanningService(repo)
        planning.create("Stress expected bill","bank","utilities",250,Recurrence("stress-rule",today,LocalTime.NOON,ZoneId.of("Africa/Cairo"),1,RepeatUnit.MONTHS),auto=false)
        val occurrence=repo.dao.documentsOfKinds(listOf("occurrence")).single { JSONObject(it.payload).getString("localDate")==today.toString() }.id
        val start=CompletableDeferred<Unit>()
        val jobs=(0 until 64).map { n->async(Dispatchers.Default) { start.await();repo.postPayment("bank","food",17,EntryKind.EXPENSE,"Concurrent manual",at,"manual:${n%16}") } }+
            (0 until 12).map { async(Dispatchers.Default) { start.await();capture.confirm(candidate,"bank","food",Money(500,Currency.EGP),EntryKind.EXPENSE,at,separatePayment=true) } }+
            (0 until 8).map { async(Dispatchers.Default) { start.await();planning.sync(Instant.now());planning.settle(occurrence,"paid-once",250,0,0,at,separatePayment=true) } }
        start.complete(Unit);jobs.awaitAll()
        val s=repo.snapshot();assertEquals(19,s.entries.size);assertEquals(98978L,s.balance("bank"))
        assertEquals(16,s.entries.count { it.idempotencyKey.startsWith("manual:") });assertEquals(1,s.entries.count { it.idempotencyKey==candidate })
        assertEquals(1,s.entries.count { it.idempotencyKey=="$occurrence:paid-once:settlement" });assertEquals(1,s.docs("captureLearning").size);assertTrue(s.docs("candidate").isEmpty())
        assertEquals(1,JSONObject(repo.dao.document(occurrence)!!.payload).getJSONArray("allocations").length())
        s.entries.forEach { it.validate(s.accounts.associate { row->row.id to row.domain() }) }
        val fingerprint=repo.fingerprint();planning.sync(Instant.now());assertEquals(fingerprint,repo.fingerprint())
        metric(JSONObject().put("case","concurrent-writes").put("attempts",84).put("entries",19).put("cashMinor",98978))
    }
    @Test fun staleRestoreCannotEraseInterleavedManualAndCaptureCommits()=runBlocking {
        val archive=repo.exportJson();val before=repo.fingerprint();val committed=CompletableDeferred<Unit>()
        val capture=CaptureService(repo)
        coroutineScope {
            val writer=async(Dispatchers.Default) { repo.postPayment("bank","food",125,EntryKind.EXPENSE,"During archive verification",at,"restore-race");committed.complete(Unit) }
            val restore=async(Dispatchers.Default) { committed.await();val result=runCatching { repo.restoreJson(archive,before) };assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("records changed")) }
            val draft=async(Dispatchers.Default) { committed.await();capture.ingest("Paid EGP 3 for amber","restore-draft",occurredAt=at) }
            awaitAll(writer,restore,draft)
        }
        val s=repo.snapshot();assertEquals(2,s.entries.size);assertEquals(99875L,s.balance("bank"));assertEquals(1,s.docs("candidate").size);assertEquals(1,s.docs("source").size)
        val after=repo.fingerprint();assertTrue(runCatching { repo.restoreJson(archive,before) }.isFailure);assertEquals(after,repo.fingerprint())
    }
    @Test fun postingThatOverflowsAnAccountCannotCommit()=runBlocking {
        val before=repo.fingerprint()
        val result=runCatching { repo.postPayment("bank","income",Long.MAX_VALUE,EntryKind.INCOME,"Overflow must refuse",at,"overflow-income") }
        assertTrue("An individually balanced entry must not commit an unrepresentable account balance",result.isFailure)
        assertEquals(before,repo.fingerprint());assertEquals(100000L,repo.snapshot().balance("bank"));assertNull(repo.dao.entryByKey("overflow-income"))
    }
    @Test fun negativeBalanceOverflowCannotCommit()=runBlocking {
        repo.createAccount("Stress liability",Currency.EGP,AccountType.LIABILITY,-Long.MAX_VALUE+1000,null,null,"loan")
        val before=repo.fingerprint()
        assertTrue(runCatching { repo.postPayment("loan","food",2000,EntryKind.EXPENSE,"Negative overflow",at,"overflow-debt") }.isFailure)
        assertEquals(before,repo.fingerprint());assertEquals(-Long.MAX_VALUE+1000,repo.snapshot().balance("loan"))
    }
    @Test fun importedAggregateOverflowCannotReplaceTheWallet()=runBlocking {
        val archive=JSONObject(String(repo.exportJson(),Charsets.UTF_8));val before=repo.fingerprint()
        val entry=Ledger.payment("overflow-import","overflow-import",Account("bank","Stress cash",Currency.EGP,AccountType.ASSET),Account("income:EGP","Income",Currency.EGP,AccountType.INCOME),Money(Long.MAX_VALUE,Currency.EGP),EntryKind.INCOME,"Imported overflow",at)
        entry.validate(repo.dao.accounts().associate { it.id to it.domain() });archive.getJSONArray("entries").put(JsonCodec.entry(entry))
        assertTrue(runCatching { repo.restoreJson(archive.toString().toByteArray(),before) }.isFailure)
        assertEquals(before,repo.fingerprint());assertEquals(100000L,repo.snapshot().balance("bank"))
    }
    @Test fun exactBoundaryBalancesAndReversalsRemainUsable()=runBlocking {
        repo.postPayment("bank","income",Long.MAX_VALUE-100000,EntryKind.INCOME,"Exact maximum",at,"maximum")
        assertEquals(Long.MAX_VALUE,repo.snapshot().balance("bank"))
        repo.createAccount("Boundary liability",Currency.EGP,AccountType.LIABILITY,0,null,null,"boundary-loan")
        repo.postPayment("boundary-loan","food",Long.MAX_VALUE,EntryKind.EXPENSE,"Large supported payment",at,"negative-maximum")
        repo.postPayment("boundary-loan","transport",1,EntryKind.EXPENSE,"Exact minimum",at,"minimum")
        assertEquals(Long.MIN_VALUE,repo.snapshot().balance("boundary-loan"))
        val before=repo.fingerprint();assertTrue(runCatching { repo.postPayment("boundary-loan","transport",1,EntryKind.EXPENSE,"Beyond minimum",at,"beyond-minimum") }.isFailure);assertEquals(before,repo.fingerprint())
        repo.reverse(requireNotNull(repo.dao.entryByKey("minimum")).id,"Undo boundary penny")
        val s=repo.snapshot();assertEquals(-Long.MAX_VALUE,s.balance("boundary-loan"));assertEquals(Long.MAX_VALUE,s.balance("bank"))
        assertEquals(s.entries,repo.dao.entries().map { it.domain() })
        for(account in s.accounts) {
            val exact=repo.dao.accountAmounts(account.id).sumOf { java.math.BigInteger.valueOf(it) }
            assertEquals(exact,repo.exactBalance(account.id))
        }
        val bytes=repo.exportJson();repo.restoreJson(bytes,repo.fingerprint());assertEquals(s.entries.sortedBy { it.id },repo.snapshot().entries.sortedBy { it.id })
    }
    @Test fun correctionAtMaximumChecksTheCombinedFinalBalance()=runBlocking {
        repo.postPayment("bank","food",1,EntryKind.EXPENSE,"Original penny",at,"before-correction")
        repo.postPayment("bank","income",Long.MAX_VALUE-99999,EntryKind.INCOME,"Reach maximum",at,"maximum")
        val original=requireNotNull(repo.dao.entryByKey("before-correction"));assertEquals(Long.MAX_VALUE,repo.snapshot().balance("bank"))
        val unchanged=repo.fingerprint();assertTrue(runCatching { repo.correctPayment(original.id,"bank","food",1,EntryKind.REFUND,"Invalid final balance",at,"Boundary refusal","invalid-boundary",emptyList()) }.isFailure);assertEquals(unchanged,repo.fingerprint())
        repo.correctPayment(original.id,"bank","food",2,EntryKind.EXPENSE,"Corrected pennies",at,"Exact receipt","boundary-correction",emptyList())
        val s=repo.snapshot();assertEquals(Long.MAX_VALUE-1,s.balance("bank"));assertEquals(2L,s.balance("food:EGP"));assertEquals(1,s.entries.count { it.reversesId==original.id })
        val before=repo.fingerprint();repo.correctPayment(original.id,"bank","food",2,EntryKind.EXPENSE,"Corrected pennies",at,"Exact receipt","boundary-correction",emptyList());assertEquals(before,repo.fingerprint())
    }
    @Test fun splitCorrectionAtMaximumChecksTheCombinedFinalBalance()=runBlocking {
        repo.split("bank",listOf("food" to 1L),"Original split",at,"before-split")
        repo.postPayment("bank","income",Long.MAX_VALUE-99999,EntryKind.INCOME,"Reach maximum",at,"maximum")
        val original=requireNotNull(repo.dao.entryByKey("before-split"));assertEquals(Long.MAX_VALUE,repo.snapshot().balance("bank"))
        repo.correctSplit(original.id,"bank",listOf("food" to 1L,"transport" to 1L),"Correct split",at,"Exact split receipt","boundary-split",emptyList())
        val s=repo.snapshot();assertEquals(Long.MAX_VALUE-1,s.balance("bank"));assertEquals(1L,s.balance("food:EGP"));assertEquals(1L,s.balance("transport:EGP"));assertEquals(1,s.entries.count { it.reversesId==original.id })
    }
    @Test fun installmentReclassificationAtMaximumChecksTheCombinedFinalBalance()=runBlocking {
        repo.createAccount("Stress mortgage",Currency.EGP,AccountType.LIABILITY,-1000,null,null,"mortgage")
        repo.postPayment("bank","food",500,EntryKind.EXPENSE,"Bank evidence",at,"before-match")
        repo.postPayment("bank","income",Long.MAX_VALUE-99500,EntryKind.INCOME,"Reach maximum",at,"maximum")
        val original=requireNotNull(repo.dao.entryByKey("before-match"));val today=LocalDate.now(ZoneId.of("Africa/Cairo"));val planning=PlanningService(repo)
        planning.create("Boundary mortgage","bank","housing",500,Recurrence("boundary-rule",today),auto=false,loanAccount="mortgage")
        val occurrence=repo.dao.documentsOfKinds(listOf("occurrence")).single { JSONObject(it.payload).getString("localDate")==today.toString() }.id
        planning.settle(occurrence,"matched-once",500,0,0,at,existingEntryId=original.id)
        val s=repo.snapshot();assertEquals(Long.MAX_VALUE,s.balance("bank"));assertEquals(-500L,s.balance("mortgage"));assertEquals(0L,s.balance("food:EGP"));assertEquals(1,s.entries.count { it.reversesId==original.id });assertEquals(1,JSONObject(repo.dao.document(occurrence)!!.payload).getJSONArray("allocations").length())
    }
    @Test fun atomicCsvAtMaximumChecksTheCombinedFinalBalance()=runBlocking {
        repo.postPayment("bank","income",Long.MAX_VALUE-100000,EntryKind.INCOME,"Reach maximum",at,"maximum")
        val csv=TransactionCsv.template()+"2026-10-24,INCOME,0.01,EGP,bank,,Incoming\n2026-10-24,EXPENSE,0.02,EGP,bank,food,Outgoing\n"
        assertEquals(2,CsvImport(repo).commit(csv,true));val s=repo.snapshot();assertEquals(Long.MAX_VALUE-1,s.balance("bank"));assertEquals(2L,s.balance("food:EGP"));assertEquals(0,CsvImport(repo).commit(csv,true))
        val before=repo.fingerprint();val invalid=TransactionCsv.template()+"2026-10-24,INCOME,0.02,EGP,bank,,Outside range\n";assertTrue(runCatching { CsvImport(repo).commit(invalid,true) }.isFailure);assertEquals(before,repo.fingerprint())
    }
    @Test fun cancelledLedgerBatchRollsBackAndDoesNotLeakItsScope()=runBlocking {
        val before=repo.fingerprint();val staged=CompletableDeferred<Unit>()
        val writer=launch(Dispatchers.Default) { repo.ledgerTransaction { repo.postPayment("bank","food",1,EntryKind.EXPENSE,"Cancelled batch",at,"cancelled");staged.complete(Unit);awaitCancellation() } }
        staged.await();writer.cancelAndJoin();assertEquals(before,repo.fingerprint());assertNull(repo.dao.entryByKey("cancelled"))
        repo.postPayment("bank","food",1,EntryKind.EXPENSE,"After cancellation",at,"after-cancellation");assertEquals(99999L,repo.snapshot().balance("bank"))
        val saved=repo.fingerprint();assertTrue(runCatching { repo.postPayment("bank","income",Long.MAX_VALUE,EntryKind.INCOME,"Still guarded",at,"after-cancel-overflow") }.isFailure);assertEquals(saved,repo.fingerprint())
    }
    @Test fun measureReversalLookupScaling()=runBlocking {
        var inserted=0
        for(size in listOf(100,1000,5000)) {
            repo.seedLedgerScale(at,inserted+1,size);inserted=size
            val samples=JSONArray()
            repeat(3) {
                val started=SystemClock.elapsedRealtimeNanos();val active=repo.dao.activeEntryIds();val elapsed=(SystemClock.elapsedRealtimeNanos()-started)/1000000.0
                assertEquals(size+1,active.size);assertEquals(active.size,active.distinct().size)
                assertFalse(active.any { it.startsWith("scale:")&&it.removePrefix("scale:").toInt()%10==0 })
                samples.put(elapsed)
            }
            val plan=JSONArray();db.openHelper.readableDatabase.query("EXPLAIN QUERY PLAN SELECT e.id FROM entries e WHERE e.id NOT IN (SELECT reversesId FROM entries WHERE reversesId IS NOT NULL)").use { c->while(c.moveToNext())plan.put(c.getString(3)) }
            metric(JSONObject().put("case","reversal-lookup").put("originals",size).put("reversals",size/10).put("milliseconds",samples).put("plan",plan))
        }
    }
    @Test fun comparePaymentMembershipQueriesOnTheSameEncryptedRows()=runBlocking {
        repo.seedLedgerScale(at,1,2000)
        fun sql(membership:String)="SELECT e.* FROM entries e WHERE e.occurredAt BETWEEN ? AND ? AND (e.kind=? OR (?='EXPENSE' AND e.kind='INSTALLMENT') OR (? IN ('EXPENSE','INCOME') AND e.kind='TRANSFER')) AND $membership AND e.id NOT IN (SELECT reversesId FROM entries WHERE reversesId IS NOT NULL) ORDER BY e.occurredAt DESC"
        val legacy=sql("EXISTS (SELECT 1 FROM postings p WHERE p.entryId=e.id AND p.accountId=?)")
        val candidate=sql("e.id IN (SELECT entryId FROM postings WHERE accountId=?)")
        val args=arrayOf<Any>(at.minusSeconds(2001).toEpochMilli(),at.toEpochMilli(),"EXPENSE","EXPENSE","EXPENSE","bank")
        val expected=(1..2000).filter { it%10!=0 }.map { "scale:$it" }.sorted()
        val results=JSONObject()
        for((name,query)in listOf("legacy" to legacy,"candidate" to candidate)) {
            val samples=JSONArray();val plan=JSONArray()
            db.openHelper.readableDatabase.query("EXPLAIN QUERY PLAN $query",args).use { c->while(c.moveToNext())plan.put(c.getString(3)) }
            repeat(3) {
                val started=SystemClock.elapsedRealtimeNanos()
                val ids=db.openHelper.readableDatabase.query(query,args).use { c->buildList { val id=c.getColumnIndexOrThrow("id");while(c.moveToNext())add(c.getString(id)) } }
                samples.put((SystemClock.elapsedRealtimeNanos()-started)/1000000.0);assertEquals(expected,ids.sorted())
            }
            results.put(name,JSONObject().put("milliseconds",samples).put("plan",plan).put("sql",query))
        }
        assertEquals(expected,repo.dao.activePayments("bank","EXPENSE",at.minusSeconds(2001).toEpochMilli(),at.toEpochMilli()).map { it.entry.id }.sorted())
        metric(results.put("case","payment-membership-comparison").put("originals",2000).put("activeExpenses",1800))
    }
    @Test fun hundredThousandOriginalsKeepExactReportsAndMeasureCommits()=runBlocking {
        val seeded=SystemClock.elapsedRealtimeNanos();repo.seedLedgerScale(at,1,100000)
        metric(JSONObject().put("case","large-seed").put("originals",100000).put("reversals",10000).put("milliseconds",(SystemClock.elapsedRealtimeNanos()-seeded)/1000000.0))
        val lookups=JSONArray()
        repeat(3) {
            val started=SystemClock.elapsedRealtimeNanos();val ids=repo.dao.activeEntryIds();val elapsed=(SystemClock.elapsedRealtimeNanos()-started)/1000000.0
            assertEquals(100001,ids.size);assertEquals(ids.size,ids.distinct().size);assertFalse(ids.any { it.startsWith("scale:")&&it.removePrefix("scale:").toInt()%10==0 });lookups.put(elapsed)
        }
        metric(JSONObject().put("case","large-active-lookups").put("milliseconds",lookups))
        metric(JSONObject().put("case","large-payment-query-start"))
        val matchedAt=SystemClock.elapsedRealtimeNanos()
        repo.dao.activePayments("bank","EXPENSE",at.minusSeconds(100001).toEpochMilli(),at.toEpochMilli()).let { payments->assertEquals(90000,payments.size);assertEquals(90000,payments.map { it.entry.id }.distinct().size);assertTrue(payments.all { it.entry.reversesId==null&&it.postings.single { p->p.accountId=="bank" }.signedMinor== -1L }) }
        val matchMs=(SystemClock.elapsedRealtimeNanos()-matchedAt)/1000000.0
        metric(JSONObject().put("case","large-payment-query-complete").put("milliseconds",matchMs))
        metric(JSONObject().put("case","large-snapshot-start"))
        val snapshotMs=run {
            val loaded=SystemClock.elapsedRealtimeNanos();val s=repo.snapshot();val elapsed=(SystemClock.elapsedRealtimeNanos()-loaded)/1000000.0
            assertEquals(110001,s.entries.size);assertEquals(10000L,s.balance("bank"))
            fun expense(entries:List<JournalEntry>,scope:ReportScope?=null)=FinancialReports.total(s.accounts.map { it.domain() },entries,emptyList(),AccountType.EXPENSE,Currency.EGP,scope,ZoneOffset.UTC).also { assertTrue(it.complete) }.amount.minor
            assertEquals(90000L,expense(s.entries));assertEquals(38880L,expense(s.entries,ReportScope(LocalDate.parse("2026-10-24"),LocalDate.parse("2026-10-24"),"bank","food")))
            val search=s.entries.filter { it.note.contains("إبرة") };assertEquals(2000,search.size);assertEquals(0L,expense(search))
            elapsed
        }
        val legacyAt=SystemClock.elapsedRealtimeNanos()
        val legacy=repo.dao.entries().map { it.domain() }
        val legacySnapshotMs=(SystemClock.elapsedRealtimeNanos()-legacyAt)/1000000.0
        assertEquals(legacy,repo.snapshot().entries)
        val rawBalance=repo.dao.accountAmounts("bank").sumOf { java.math.BigInteger.valueOf(it) }
        assertEquals(rawBalance,repo.exactBalance("bank"))
        metric(JSONObject().put("case","large-snapshot-complete").put("milliseconds",snapshotMs))
        val commits=JSONArray()
        repeat(5) { n->val started=SystemClock.elapsedRealtimeNanos();repo.postPayment("bank","food",9,EntryKind.EXPENSE,"Large-wallet commit",at,"large-commit:$n");commits.put((SystemClock.elapsedRealtimeNanos()-started)/1000000.0) }
        val after=repo.snapshot();assertEquals(110006,after.entries.size);assertEquals(9955L,after.balance("bank"))
        assertEquals(90045L,FinancialReports.total(after.accounts.map { it.domain() },after.entries,emptyList(),AccountType.EXPENSE,Currency.EGP).amount.minor)
        metric(JSONObject().put("case","large-wallet").put("entriesBefore",110001).put("entriesAfter",110006).put("activeLookupMs",lookups).put("activePaymentsMs",matchMs).put("snapshotMs",snapshotMs).put("legacyEntryReadMs",legacySnapshotMs).put("commitMs",commits).put("cashMinor",9955).put("expenseMinor",90045).put("usedHeapBytes",Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory()))
    }
}

/** Shared synthetic scale fixture, bulk insertion stays inside the existing encrypted transaction. */
internal suspend fun VaultRepository.seedLedgerScale(at:Instant,first:Int,last:Int)=db.withTransaction {
        val sql=db.openHelper.writableDatabase
        val entry=sql.compileStatement("INSERT INTO entries(id,idempotencyKey,kind,occurredAt,note,fxId,evidenceId,reversesId) VALUES(?,?,?,?,?,NULL,NULL,?)")
        val posting=sql.compileStatement("INSERT INTO postings(id,entryId,accountId,signedMinor,currency,categoryId) VALUES(?,?,?,?,'EGP',?)")
        fun insert(id:String,n:Int,reversal:Boolean) {
            entry.clearBindings();entry.bindString(1,id);entry.bindString(2,id);entry.bindString(3,if(reversal)"REVERSAL" else "EXPENSE");entry.bindLong(4,at.minusSeconds(n.toLong()).toEpochMilli());entry.bindString(5,if(n%100==0)"Scale needle إبرة" else "Scale receipt");if(reversal)entry.bindString(6,"scale:$n")else entry.bindNull(6);entry.executeInsert()
            for((account,minor)in listOf("bank" to if(reversal)1L else -1L,"food:EGP" to if(reversal)-1L else 1L)) {
                posting.clearBindings();posting.bindString(1,"$id:$account");posting.bindString(2,id);posting.bindString(3,account);posting.bindLong(4,minor);if(account=="bank")posting.bindNull(5)else posting.bindString(5,"food");posting.executeInsert()
            }
        }
        try { for(n in first..last) { insert("scale:$n",n,false);if(n%10==0)insert("undo:$n",n,true) } }finally { entry.close();posting.close() }
    }
