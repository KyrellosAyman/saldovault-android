package com.saldovault.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.AccountRow
import com.saldovault.app.data.DocumentRow
import com.saldovault.app.data.EntryRow
import com.saldovault.app.data.EntryWithPostings
import com.saldovault.app.data.JsonCodec
import com.saldovault.app.data.ManualAssets as AppManualAssets
import com.saldovault.app.data.PostingRow
import com.saldovault.app.data.VaultDatabase
import com.saldovault.app.data.VaultRepository
import com.saldovault.app.data.applyManualAsset
import com.saldovault.app.data.fingerprint
import com.saldovault.app.data.objects
import com.saldovault.app.integration.CaptureService
import com.saldovault.app.integration.CsvImport
import com.saldovault.app.integration.PlanningService
import com.saldovault.app.integration.SavingsPlans
import com.saldovault.core.*
import com.saldovault.core.ManualAssets as CoreManualAssets
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** PRIVATE UNCOMPILED TEST CANDIDATE. AppManualAssets/applyManualAsset are proposed APIs. */
@RunWith(AndroidJUnit4::class)
class ManualAssetsPersistenceTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="wealth-manual-${UUID.randomUUID()}.db"
    private val key=ByteArray(32).also(SecureRandom()::nextBytes)
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private val at=Instant.parse("2026-08-15T09:00:00Z")
    private val bank="manual-bank"
    private val captureText="Paid EGP 125 with debit card ending 4821 at Merchant"

    @Before fun setup()=runBlocking {
        System.loadLibrary("sqlcipher")
        reopen()
        repo.seed()
        repo.createAccount("Synthetic bank",Currency.EGP,AccountType.ASSET,8750,PaymentMethod.DEBIT,"4821",bank)
    }

    private fun reopen() {
        db=Room.databaseBuilder(context,VaultDatabase::class.java,name)
            .openHelperFactory(SupportOpenHelperFactory(key.copyOf())).build()
        repo=VaultRepository(db)
    }

    @After fun cleanup() {
        try { if(::db.isInitialized)db.close() }
        finally {
            context.deleteDatabase(name)
            key.fill(0)
            for(suffix in listOf("","-wal","-shm","-journal"))assertFalse(context.getDatabasePath(name+suffix).exists())
        }
    }

    private fun uuid()=UUID.randomUUID().toString()
    private fun header(basis:Long?=100000)=CoreManualAssets.normalize(ManualAssetHeader(uuid(),"Synthetic holding",ManualAssetKind.PROPERTY,Currency.EGP,basis,"2.5","units"))
    private fun request(action:ManualAssetAction,revision:Int,time:Instant=at.plusSeconds(revision.toLong()))=
        ManualAssetRequest(uuid(),uuid(),"manual-asset:${uuid()}",revision,time,maxOf(time.plusSeconds(1),at.plusSeconds(10000+revision.toLong())),action)
    private suspend fun create(h:ManualAssetHeader,value:Long=100000):ManualAssetChange=
        repo.applyManualAsset(h,request(ManualAssetAction.Create(value),0))
    private fun managed(h:ManualAssetHeader)="managed:wealth:${h.id}"

    private data class Rows(val accounts:List<AccountRow>,val entries:List<EntryWithPostings>,val documents:List<DocumentRow>,val fingerprint:String)
    private suspend fun rows(r:VaultRepository=repo)=Rows(r.dao.accounts().sortedBy { it.id },
        r.dao.entries().map { it.copy(postings=it.postings.sortedBy { p->p.id }) }.sortedBy { it.entry.id },
        r.dao.documents().sortedBy { it.id },r.fingerprint())
    private suspend fun refusal(block:suspend ()->Unit):Exception {
        val before=rows()
        val failure=runCatching { block() }.exceptionOrNull()
        assertEquals("Refused operation changed raw rows, posting identities or timestamps",before,rows())
        assertTrue("Expected a reached runtime refusal, not success or an assertion",failure is Exception)
        return failure as Exception
    }
    private suspend fun insertRaw(e:JournalEntry) {
        repo.dao.entry(EntryRow(e.id,e.idempotencyKey,e.kind.name,e.occurredAt.toEpochMilli(),e.note,e.fxSnapshotId,e.evidenceId,e.reversesId))
        repo.dao.postings(e.postings.mapIndexed { i,p->PostingRow("${e.id}:$i",e.id,p.accountId,p.signedMinor,p.currency.name,p.categoryId) })
    }
    private fun headerDoc(j:JSONObject,h:ManualAssetHeader)=j.getJSONArray("documents").objects().single { it.getString("id")=="manualAsset:${h.id}" }
    private fun eventDoc(j:JSONObject,e:ManualAssetEvent)=j.getJSONArray("documents").objects().single { it.getString("id")=="manualAssetEvent:${e.request.eventId}" }
    private fun journal(j:JSONObject,id:String)=j.getJSONArray("entries").objects().single { it.getString("id")==id }
    private suspend fun backup()=JSONObject(String(repo.exportJson(),Charsets.UTF_8))
    private suspend fun restoreRefuses(base:String,mutate:(JSONObject)->Unit) {
        val j=JSONObject(base)
        mutate(j)
        val changed=j.toString()
        assertNotEquals("Negative fixture did not change the export",JSONObject(base).toString(),changed)
        refusal { repo.restoreJson(changed.toByteArray(Charsets.UTF_8)) }
    }

    @Test fun g01ExactLifecycleAndKnownUnknownBasis()=runBlocking {
        val h=header();create(h)
        val estimate=repo.applyManualAsset(h,request(ManualAssetAction.Estimate(120000),1))
        assertEquals(listOf(20000L,-20000L),estimate.journal!!.postings.map { it.signedMinor })
        val sale=repo.applyManualAsset(h,request(ManualAssetAction.Dispose(125000,bank),2))
        assertEquals(listOf(125000L,-120000L,-5000L),sale.journal!!.postings.map { it.signedMinor })
        assertEquals(25000L,sale.state.disposal!!.gainMinor)
        val undo=repo.applyManualAsset(h,request(ManualAssetAction.Void(3,"Correct synthetic sale"),3,sale.event.request.effectiveAt))
        assertEquals(sale.journal!!.occurredAt,undo.journal!!.occurredAt)
        assertEquals(sale.journal!!.postings.map { -it.signedMinor },undo.journal!!.postings.map { it.signedMinor })
        assertEquals(120000L,undo.state.valueMinor);assertFalse(undo.state.disposed)
        val unknown=header(null);create(unknown,100)
        val unknownSale=repo.applyManualAsset(unknown,request(ManualAssetAction.Dispose(99,bank),1,at.plusSeconds(172800)))
        assertNull(unknownSale.state.disposal!!.costBasisMinor);assertNull(unknownSale.state.disposal!!.gainMinor)
        assertTrue(repo.snapshot().entries.none { it.kind==EntryKind.INCOME })
        AppManualAssets.validate(repo.snapshot())
    }

    @Test fun g02ExactRetryBeforeStaleRevisionDoesNotWrite()=runBlocking {
        val h=header();val first=request(ManualAssetAction.Create(100000),0)
        repo.applyManualAsset(h,first)
        repo.applyManualAsset(h,request(ManualAssetAction.Estimate(120000),1))
        val before=rows();val retry=repo.applyManualAsset(h,first)
        assertTrue(retry.replayed);assertEquals(2,retry.state.revision);assertEquals(before,rows())
    }

    @Test fun g03ImmutableHeaderComparedEvenOnExactMetadataRetry()=runBlocking {
        val h=header();val r=request(ManualAssetAction.Create(0),0);repo.applyManualAsset(h,r)
        for(changed in listOf(h.copy(name="Changed"),h.copy(kind=ManualAssetKind.GOLD),h.copy(currency=Currency.EUR),
            h.copy(costBasisMinor=null),h.copy(units="3"),h.copy(unitLabel="other units")))refusal { repo.applyManualAsset(changed,r) }
    }

    @Test fun g04ChangedRequestAndStaleNewRequestRefuseExactly()=runBlocking {
        val h=header();val r=request(ManualAssetAction.Create(100000),0);repo.applyManualAsset(h,r)
        refusal { repo.applyManualAsset(h,r.copy(action=ManualAssetAction.Create(99999))) }
        refusal { repo.applyManualAsset(h,request(ManualAssetAction.Estimate(120000),0)) }
    }

    @Test fun g05MetadataOnlyEventsAndFinalValidation()=runBlocking {
        val h=header();val entryCount=repo.snapshot().entries.size
        create(h,0)
        repo.applyManualAsset(h,request(ManualAssetAction.Estimate(0),1))
        val sale=repo.applyManualAsset(h,request(ManualAssetAction.Dispose(0,bank),2))
        repo.applyManualAsset(h,request(ManualAssetAction.Void(3,"Correct zero sale"),3,sale.event.request.effectiveAt))
        assertEquals(entryCount,repo.snapshot().entries.size)
        assertEquals(4,repo.snapshot().docs("manualAssetEvent").size)
        db.openHelper.writableDatabase.execSQL("CREATE TEMP TRIGGER wealth_metadata_fault AFTER INSERT ON documents WHEN NEW.kind='manualAssetEvent' BEGIN UPDATE documents SET payload='{}' WHERE kind='manualAsset'; END")
        try { refusal { create(header(),0) } }
        finally { db.openHelper.writableDatabase.execSQL("DROP TRIGGER wealth_metadata_fault") }
    }

    @Test fun g06ExistingJournalAndOperationCollisionsLeaveNoDocuments()=runBlocking {
        val h=header();val r=request(ManualAssetAction.Create(100000),0)
        val e=JournalEntry(r.journalId,"ordinary-${uuid()}",EntryKind.ADJUSTMENT,at,"Synthetic collision",
            listOf(Posting(bank,1,Currency.EGP),Posting("equity:EGP",-1,Currency.EGP)))
        repo.post(e)
        refusal { repo.applyManualAsset(h,r) }
        val keyCollision=request(ManualAssetAction.Create(0),0)
        insertRaw(e.copy(id=uuid(),idempotencyKey=keyCollision.operationKey))
        refusal { repo.applyManualAsset(header(),keyCollision) }
        assertTrue(repo.snapshot().docs("manualAsset").isEmpty())
    }

    @Test fun g07PublicPostingAndReservedAccountBypassesRefuse()=runBlocking {
        val h=header();val original=create(h).journal!!
        val forged=original.copy(id=uuid(),idempotencyKey="ordinary-${uuid()}")
        refusal { repo.post(forged) }
        refusal { repo.post(forged.copy(idempotencyKey="manual-asset:${uuid()}",postings=listOf(Posting(bank,1,Currency.EGP),Posting("equity:EGP",-1,Currency.EGP)))) }
        refusal { repo.post(original.reversal("ordinary-${uuid()}",original.occurredAt).copy(id=uuid())) }
        refusal { repo.post(original.copy(note="Different reserved retry payload")) }
        for(id in listOf("managed:wealth:${uuid()}","managed:other:${uuid()}","system:valuation:USD"))
            refusal { repo.createAccount("Unowned",Currency.USD,AccountType.ASSET,0,null,null,id) }
    }

    @Test fun g08RealSqliteFailureProvesDocumentsPrecedeJournalAndRollback()=runBlocking {
        db.openHelper.writableDatabase.execSQL("CREATE TEMP TRIGGER wealth_doc_fault BEFORE INSERT ON entries BEGIN SELECT CASE WHEN (SELECT COUNT(*) FROM documents WHERE kind='manualAsset')=1 AND (SELECT COUNT(*) FROM documents WHERE kind='manualAssetEvent')=1 THEN RAISE(ABORT,'owned-doc-seen') ELSE RAISE(ABORT,'docs-missing-before-journal') END; END")
        try {
            val failure=refusal { create(header()) }
            val messages=generateSequence<Throwable>(failure){it.cause}.joinToString(" "){it.message.orEmpty()}
            assertTrue("Trigger did not witness both owned documents: $messages",messages.contains("owned-doc-seen"))
        } finally { db.openHelper.writableDatabase.execSQL("DROP TRIGGER wealth_doc_fault") }
    }

    @Test fun g09PerAccountOverflowRollsBackWithoutAggregateWealthAdmission()=runBlocking {
        val maximum=header();create(maximum,Long.MAX_VALUE)
        assertEquals(Long.MAX_VALUE,repo.snapshot().balance(managed(maximum)))
        assertEquals(8750L,repo.snapshot().balance(bank))
        repo.reconcile(bank,1,"Synthetic overflow precondition")
        assertEquals(1L,repo.snapshot().balance(bank))
        refusal { repo.applyManualAsset(maximum,request(ManualAssetAction.Dispose(Long.MAX_VALUE,bank),1)) }
    }

    @Test fun g10MultipleHoldingsValidateAsOneGlobalState()=runBlocking {
        val a=header();val b=header();create(a,100);create(b,200)
        assertEquals(1,repo.snapshot().accounts.count { it.id=="system:valuation:EGP" })
        assertEquals(-300L,repo.snapshot().balance("system:valuation:EGP"))
        AppManualAssets.validate(repo.snapshot())
        val row=repo.snapshot().docs("manualAssetEvent").single { AppManualAssets.event(it).assetId==b.id }
        repo.dao.document(row.copy(payload=JSONObject(row.payload).put("revision",9).toString()))
        refusal { repo.applyManualAsset(a,request(ManualAssetAction.Estimate(101),1)) }
    }

    @Test fun g11ArchivedCashRejectsNewSaleButAllowsExactRetryAndVoid()=runBlocking {
        val h=header();create(h)
        repo.archiveAccount(bank,true)
        val r=request(ManualAssetAction.Dispose(125000,bank),1)
        refusal { repo.applyManualAsset(h,r) }
        repo.archiveAccount(bank,false);val sale=repo.applyManualAsset(h,r)
        repo.archiveAccount(bank,true)
        val before=rows();assertTrue(repo.applyManualAsset(h,r).replayed);assertEquals(before,rows())
        repo.applyManualAsset(h,request(ManualAssetAction.Void(2,"Correct archived receipt"),2,sale.event.request.effectiveAt))
        assertTrue(repo.snapshot().accounts.single { it.id==bank }.archived)
        repo.restoreJson(repo.exportJson())
        assertTrue(repo.snapshot().accounts.single { it.id==bank }.archived)
        AppManualAssets.validate(repo.snapshot())
    }

    @Test fun g12PriorReceiptRequiresExactCurrentCandidatesAndReason()=runBlocking {
        repo.postPayment(bank,"income",125000,EntryKind.INCOME,"Synthetic earlier receipt",at,"receipt-one")
        val h=header();create(h)
        val original=repo.snapshot().entries.single { it.idempotencyKey=="receipt-one" }
        val r=request(ManualAssetAction.Dispose(125000,bank),1)
        refusal { repo.applyManualAsset(h,r) }
        refusal { repo.applyManualAsset(h,r.copy(action=ManualAssetAction.Dispose(125000,bank,ManualReceiptConsent(listOf(original)," ")))) }
        refusal { repo.applyManualAsset(h,r.copy(action=ManualAssetAction.Dispose(125000,bank,ManualReceiptConsent(listOf(original.copy(note="Stale")),"Separate receipt")))) }
        repo.postPayment(bank,"income",126000,EntryKind.INCOME,"Unrelated receipt",at,"receipt-extra")
        val extra=repo.snapshot().entries.single { it.idempotencyKey=="receipt-extra" }
        refusal { repo.applyManualAsset(h,r.copy(action=ManualAssetAction.Dispose(125000,bank,ManualReceiptConsent(listOf(original,extra),"Extraneous reviewed receipt")))) }
        val reviewed=r.copy(action=ManualAssetAction.Dispose(125000,bank,ManualReceiptConsent(listOf(original),"Separate synthetic receipt")))
        repo.postPayment(bank,"income",125000,EntryKind.INCOME,"Another synthetic receipt",at,"receipt-two")
        refusal { repo.applyManualAsset(h,reviewed) }
        val candidates=repo.possiblePayments(bank,Money(125000,Currency.EGP),EntryKind.INCOME,r.effectiveAt)
        val result=repo.applyManualAsset(h,r.copy(action=ManualAssetAction.Dispose(125000,bank,ManualReceiptConsent(candidates,"Reviewed both separate receipts"))))
        assertTrue(result.state.disposed)
    }

    @Test fun g13HistoricalConsentRetainsFactsAfterOriginalReceiptReversal()=runBlocking {
        repo.postPayment(bank,"income",125000,EntryKind.INCOME,"Synthetic receipt",at,"historical-receipt")
        val old=repo.snapshot().entries.single { it.idempotencyKey=="historical-receipt" }
        val h=header();create(h)
        val r=request(ManualAssetAction.Dispose(125000,bank,ManualReceiptConsent(listOf(old),"Genuinely separate receipt")),1)
        repo.applyManualAsset(h,r)
        repo.reverse(old.id,"Correct original receipt")
        AppManualAssets.validate(repo.snapshot())
        val before=rows();assertTrue(repo.applyManualAsset(h,r).replayed);assertEquals(before,rows())
        repo.restoreJson(repo.exportJson());AppManualAssets.validate(repo.snapshot())
    }

    @Test fun g14OnlyExistingSourceEvidenceCanBeReferenced()=runBlocking {
        CaptureService(repo).ingest(captureText,"wealth-evidence-positive",occurredAt=at)
        val source=repo.snapshot().docs("source").single()
        val h=header();repo.applyManualAsset(h,request(ManualAssetAction.Create(100),0).copy(evidenceId=source.id))
        repo.dao.document(DocumentRow("wrong-evidence-kind","setting","synthetic",at.toEpochMilli()))
        for(id in listOf("missing-source","wrong-evidence-kind"))refusal {
            repo.applyManualAsset(header(),request(ManualAssetAction.Create(0),0).copy(evidenceId=id))
        }
        val base=backup().toString()
        restoreRefuses(base) { j->j.put("documents",JSONArray(j.getJSONArray("documents").objects().filter { it.getString("id")!=source.id })) }
    }

    @Test fun g15MalformedOwnedRestoreRefusesBeforeDestructiveClears()=runBlocking {
        val h=header();val first=create(h)
        val estimate=repo.applyManualAsset(h,request(ManualAssetAction.Estimate(120000),1))
        val undo=repo.applyManualAsset(h,request(ManualAssetAction.Void(2,"Synthetic correction"),2,estimate.event.request.effectiveAt))
        val base=backup().toString()
        val headerMutations=listOf<(JSONObject)->Unit>(
            { it.put("version",2) },{ it.put("version",1.5) },{ it.put("name",true) },{ it.put("account",bank) },
            { it.put("costBasisMinor","1") },{ it.put("costBasisMinor",-1) },{ it.put("units","0") },{ it.put("units","1e2") },
            { it.put("units","1".repeat(31)) },{ it.put("units","0."+"0".repeat(20)+"1") },{ it.put("name","x".repeat(81)) },
            { it.put("id","00000000-0000-4000-8000-00000000000A") })
        for(mutate in headerMutations)restoreRefuses(base) { j->val row=headerDoc(j,h);row.put("payload",JSONObject(row.getString("payload")).also(mutate).toString()) }
        restoreRefuses(base) { headerDoc(it,h).put("kind","unknown-owned-kind") }
        restoreRefuses(base) { headerDoc(it,h).put("updatedAt",1.5) }
        restoreRefuses(base) { j->val row=eventDoc(j,estimate.event);row.put("payload",JSONObject(row.getString("payload")).put("revision",1).toString()) }
        restoreRefuses(base) { j->val row=eventDoc(j,estimate.event);row.put("payload",JSONObject(row.getString("payload")).put("revision",9).toString()) }
        restoreRefuses(base) { j->val row=eventDoc(j,estimate.event);val p=JSONObject(row.getString("payload"));p.getJSONObject("request").put("operationKey",first.event.request.operationKey);row.put("payload",p.toString()) }
        restoreRefuses(base) { j->val row=eventDoc(j,estimate.event);val p=JSONObject(row.getString("payload"));p.getJSONObject("request").put("journalId",first.event.request.journalId);row.put("payload",p.toString()) }
        restoreRefuses(base) { j->val row=eventDoc(j,estimate.event);val p=JSONObject(row.getString("payload"));p.getJSONObject("request").put("effectiveAt",1.5);row.put("payload",p.toString()) }
        restoreRefuses(base) { j->val row=eventDoc(j,estimate.event);val p=JSONObject(row.getString("payload"));p.getJSONObject("request").getJSONObject("action").put("type","UNKNOWN");row.put("payload",p.toString()) }
        restoreRefuses(base) { j->val row=eventDoc(j,estimate.event);row.put("payload",JSONObject(row.getString("payload")).put("journal",uuid()).toString()) }
        restoreRefuses(base) { j->val row=eventDoc(j,estimate.event);row.put("payload",JSONObject(row.getString("payload")).put("journal",JSONObject.NULL).toString()) }
        restoreRefuses(base) { j->val row=eventDoc(j,undo.event);val p=JSONObject(row.getString("payload"));p.getJSONObject("request").getJSONObject("action").put("targetRevision",1);row.put("payload",p.toString()) }
        restoreRefuses(base) { j->journal(j,first.journal!!.id).put("note","Forged journal") }
        restoreRefuses(base) { j->journal(j,first.journal!!.id).put("kind","TRANSFER") }
        restoreRefuses(base) { j->journal(j,first.journal!!.id).put("at",at.plusSeconds(1).toEpochMilli()) }
        restoreRefuses(base) { j->journal(j,first.journal!!.id).put("key","manual-asset:${uuid()}") }
        restoreRefuses(base) { j->journal(j,first.journal!!.id).put("evidence","missing-source") }
        restoreRefuses(base) { j->journal(j,first.journal!!.id).getJSONArray("postings").getJSONObject(0).put("currency","EUR") }
        restoreRefuses(base) { j->journal(j,first.journal!!.id).getJSONArray("postings").put(JSONObject().put("account",bank).put("minor",1).put("currency","EGP")).put(JSONObject().put("account","equity:EGP").put("minor",-1).put("currency","EGP")) }
        restoreRefuses(base) { j->j.put("entries",JSONArray(j.getJSONArray("entries").objects().filter { it.getString("id")!=estimate.journal!!.id })) }
        restoreRefuses(base) { j->j.put("documents",JSONArray(j.getJSONArray("documents").objects().filter { it.getString("id")!="manualAsset:${h.id}" })) }
        restoreRefuses(base) { j->j.getJSONArray("accounts").put(JSONObject().put("id","managed:wealth:${uuid()}").put("name","Orphan").put("currency","EGP").put("type","ASSET").put("archived",false)) }
    }

    @Test fun g16RestoreRejectsEveryActualManagedFundingReferenceButAllowsBudgetScope()=runBlocking {
        val h=header();create(h,1000)
        repo.createAccount("Synthetic loan",Currency.EGP,AccountType.LIABILITY,0,PaymentMethod.CREDIT,null,"manual-loan")
        PlanningService(repo).create("Synthetic plan",bank,"housing",100,Recurrence("wealth-rule",LocalDate.of(2026,8,15),maxCount=1),loanAccount="manual-loan")
        SavingsPlans(repo).goal("wealth-goal","Synthetic goal",Money(100,Currency.EGP),0,bank)
        SavingsPlans(repo).budget("wealth-budget","Synthetic budget",Money(100,Currency.EGP),bank,"food")
        val capture=CaptureService(repo)
        capture.approveTemplate("MYBANK",captureText,bank,Currency.EGP,EntryKind.EXPENSE,"food")
        repo.postPayment(bank,"food",12500,EntryKind.EXPENSE,"Synthetic receipt to link",at,"funding-link")
        capture.ingest(captureText,"wealth-link",occurredAt=at)
        val draft=repo.snapshot().docs("candidate").single()
        val old=repo.snapshot().entries.single { it.idempotencyKey=="funding-link" }
        capture.confirm(draft.id,bank,"food",Money(12500,Currency.EGP),EntryKind.EXPENSE,at,old.id)
        capture.ingest(captureText,"wealth-unlinked-draft",occurredAt=at)
        val base=backup().toString()
        for((kind,field) in listOf("instrument" to "account","recurring" to "account","recurring" to "loanAccount",
            "occurrence" to "account","occurrence" to "loanAccount","goals" to "account","smsTemplate" to "account","candidate" to "account","captureLink" to "review.account")) {
            restoreRefuses(base) { j->
                val row=j.getJSONArray("documents").objects().single { it.getString("kind")==kind&&(kind!="instrument"||it.getString("id")=="instrument:$bank") }
                val p=JSONObject(row.getString("payload"))
                if(field=="review.account")p.getJSONObject("review").put("account",managed(h))else p.put(field,managed(h))
                row.put("payload",p.toString())
            }
        }
        val scoped=JSONObject(base)
        val budget=scoped.getJSONArray("documents").objects().single { it.getString("kind")=="budgets" }
        budget.put("payload",JSONObject(budget.getString("payload")).put("account",managed(h)).toString())
        repo.restoreJson(scoped.toString().toByteArray(Charsets.UTF_8));AppManualAssets.validate(repo.snapshot())
    }

    @Test fun g17SqlcipherReopenAndEncryptedPortableRestorePreserveDomain()=runBlocking {
        val h=header();create(h)
        repo.applyManualAsset(h,request(ManualAssetAction.Estimate(120000),1))
        val before=rows();db.close();reopen();assertEquals(before,rows())
        val plain=repo.exportJson();val password="Synthetic recovery 2026".toCharArray()
        val encrypted=BackupCrypto.encrypt(plain,password)
        assertFalse(plain.contentEquals(encrypted))
        val targetName="wealth-manual-${uuid()}.db"
        val targetKey=ByteArray(32).also(SecureRandom()::nextBytes)
        var targetDb:VaultDatabase?=null
        try {
            val opened=Room.databaseBuilder(context,VaultDatabase::class.java,targetName).openHelperFactory(SupportOpenHelperFactory(targetKey.copyOf())).build()
            targetDb=opened;val target=VaultRepository(opened)
            val decoded=BackupCrypto.decrypt(encrypted,password)
            try { target.restoreJson(decoded) }finally { decoded.fill(0) }
            AppManualAssets.validate(target.snapshot())
            val after=rows(target)
            assertEquals(before.accounts,after.accounts);assertEquals(before.entries,after.entries)
            assertEquals(before.documents.filter { it.kind!="device" },after.documents.filter { it.kind!="device" })
            assertEquals(120000L,target.snapshot().balance(managed(h)))
            val prefix=ByteArray(16)
            context.getDatabasePath(name).inputStream().use { assertEquals(16,it.read(prefix)) }
            assertFalse(String(prefix,Charsets.US_ASCII).startsWith("SQLite format 3"))
        } finally {
            targetDb?.close();context.deleteDatabase(targetName);targetKey.fill(0);plain.fill(0);password.fill('\u0000')
            for(suffix in listOf("","-wal","-shm","-journal"))assertFalse(context.getDatabasePath(targetName+suffix).exists())
        }
    }

    @Test fun g18LaterSmsAndCsvReceiptEnterReviewWithoutNewIncome()=runBlocking {
        val h=header();create(h)
        repo.applyManualAsset(h,request(ManualAssetAction.Dispose(12500,bank),1,at))
        val text="Received EGP 125 with debit card ending 4821 at Merchant"
        val s=repo.snapshot()
        val parsed=FinancialParser.parse(text,s.accounts.map { it.domain() },listOf(Instrument(bank,PaymentMethod.DEBIT,"4821")),s.categoryRows()).single()
        assertEquals(bank,parsed.accountId);assertEquals(EntryKind.INCOME,parsed.kind);assertEquals(12500L,parsed.amount!!.minor);assertTrue(parsed.issues.isEmpty())
        val capture=CaptureService(repo)
        repo.dao.document(DocumentRow("wealth-sender","sender",JSONObject().put("sender","MYBANK").put("enabled",true).toString()))
        capture.approveTemplate("MYBANK",text,bank,Currency.EGP,EntryKind.INCOME,"income")
        val beforeEntries=rows().entries
        assertEquals(1,capture.ingest(text,"wealth-later-sms","MYBANK",occurredAt=at.plusSeconds(10)))
        val pending=repo.snapshot().docs("candidate").single()
        assertTrue(JSONObject(pending.payload).getJSONArray("issues").toString().contains("possible_duplicate"))
        assertEquals(beforeEntries,rows().entries)
        val csv=TransactionCsv.template()+"2026-08-15,INCOME,125,EGP,$bank,,Synthetic proceeds\r\n"
        assertTrue(CsvImport(repo).preview(csv).issues.isEmpty())
        refusal { CsvImport(repo).commit(csv,false) }
        assertEquals(beforeEntries,rows().entries)
        assertTrue(repo.snapshot().entries.none { it.kind==EntryKind.INCOME })
        capture.ingest(text.replace("125","126"),"wealth-other-receipt","MYBANK",occurredAt=at.plusSeconds(10))
        assertEquals(1,repo.snapshot().entries.count { it.kind==EntryKind.INCOME })
        assertEquals(12600L,repo.snapshot().entries.single { it.kind==EntryKind.INCOME }.postings.single { it.accountId==bank }.signedMinor)
    }
}
