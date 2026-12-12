package com.saldovault.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.AccountRow
import com.saldovault.app.data.DocumentRow
import com.saldovault.app.data.EntryRow
import com.saldovault.app.data.EntryWithPostings
import com.saldovault.app.data.ManualAssets as AppManualAssets
import com.saldovault.app.data.PostingRow
import com.saldovault.app.data.VaultDatabase
import com.saldovault.app.data.VaultRepository
import com.saldovault.app.data.VaultState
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

/** Synthetic SQLCipher storage, rollback and portable recovery for managed holdings. */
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

    private data class Rows(val state:VaultState,val accounts:List<AccountRow>,val entries:List<EntryWithPostings>,val documents:List<DocumentRow>,val fingerprint:String)
    private suspend fun rows(r:VaultRepository=repo)=Rows(r.snapshot().let { s->s.copy(accounts=s.accounts.sortedBy { it.id },entries=s.entries.sortedBy { it.id },documents=s.documents.sortedBy { it.id }) },r.dao.accounts().sortedBy { it.id },
        r.dao.entries().map { it.copy(postings=it.postings.sortedBy { p->p.id }) }.sortedBy { it.entry.id },
        r.dao.documents().sortedBy { it.id },r.fingerprint())
    private suspend fun refusal(block:suspend ()->Unit):Exception {
        val before=rows()
        val failure=runCatching { block() }.exceptionOrNull()
        assertTrue("Refusal changed full state, raw rows or timestamps",before==rows())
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
        assertTrue("Negative fixture did not change the export",JSONObject(base).toString()!=changed)
        val bytes=changed.toByteArray(Charsets.UTF_8)
        // Rollback equality alone cannot prove validation happened before DELETE.
        val sql=db.openHelper.writableDatabase
        val tables=listOf("postings","entries","accounts","documents")
        tables.forEach { sql.execSQL("CREATE TEMP TRIGGER wealth_no_clear_$it BEFORE DELETE ON $it BEGIN SELECT RAISE(ABORT,'wealth-restore-clear-reached'); END") }
        try {
            val trip=refusal { repo.dao.clearPostings() }
            assertTrue("Restore DELETE oracle was not armed",messages(trip).contains("wealth-restore-clear-reached"))
            val failure=refusal { repo.restoreJson(bytes) }
            assertFalse("Restore attempted a destructive clear",messages(failure).contains("wealth-restore-clear-reached"))
        } finally { tables.forEach { sql.execSQL("DROP TRIGGER wealth_no_clear_$it") } }
    }
    private fun messages(failure:Throwable)=generateSequence(failure){it.cause}.joinToString(" "){it.message.orEmpty()}
    private suspend fun refuses(h:ManualAssetHeader,r:ManualAssetRequest)=refusal { repo.applyManualAsset(h,r) }
    private fun explicitNull(j:JSONObject,key:String)=assertTrue("Expected explicit JSON null for $key",j.has(key)&&j.isNull(key))

    @Test fun deletingHoldingTransactionsRecalculatesBankAndSurvivesReopen():Unit=runBlocking {
        val h=header();create(h)
        repo.applyManualAsset(h,request(ManualAssetAction.Estimate(150000),1))
        repo.applyManualAsset(h,request(ManualAssetAction.Dispose(180000,bank),2))
        repo.deleteHoldingEvent(h.id,2,3)
        assertEquals(188750L,repo.snapshot().balance(bank))
        repo.deleteHoldingEvent(h.id,2,2)
        assertEquals(8750L,repo.snapshot().balance(bank))
        assertEquals(100000L,repo.snapshot().balance(managed(h)))
        db.close();reopen()
        assertEquals(100000L,repo.snapshot().balance(managed(h)))
        repo.deleteHoldingEvent(h.id,1,1)
        assertTrue(repo.snapshot().docs("manualAsset").isEmpty())
        assertEquals(8750L,repo.snapshot().balance(bank))
        val archive=repo.exportJson();repo.restoreJson(archive);archive.fill(0)
        assertEquals(8750L,repo.snapshot().balance(bank))
    }

    @Test fun goldTotalPaidRemainsHistoricalAcrossPriceChangesAndRestore():Unit=runBlocking {
        val h=CoreManualAssets.normalize(ManualAssetHeader(uuid(),"Synthetic gold",ManualAssetKind.GOLD,Currency.EGP,5_000_000L,"10","g 21K"))
        val t=at.plusSeconds(1)
        repo.setting("goldQuote",JSONObject().put("usd","3100").put("quotedAt",t.toString()).put("fetchedAt",t.toString()).toString())
        assertNull(repo.snapshot().goldValue(h))
        suspend fun quote(bid:String) {
            val prices=mapOf(14 to "3933.25",18 to "5057.25",21 to bid,22 to "6181",24 to "6742.75")
            repo.setting("goldQuote",com.saldovault.app.data.encodeGoldQuote(GoldQuote(prices.mapValues { it.value.toBigDecimal() },t,t)))
        }
        quote("5900")
        val firstEstimate=requireNotNull(repo.snapshot().goldValue(h))
        create(h,GoldPurchase.initialRecognitionMinor(h,firstEstimate))
        var s=repo.snapshot()
        assertEquals(5_000_000L,s.balance(managed(h)))
        assertEquals(firstEstimate,s.wealthBalance(managed(h)))
        assertNotEquals(5_000_000L,firstEstimate)
        assertEquals(5_900_000L,firstEstimate)
        assertEquals("10 g · 21K",s.goldAccountName(managed(h)))
        quote("6000")
        s=repo.snapshot()
        val nextEstimate=requireNotNull(s.goldValue(h))
        assertNotEquals(firstEstimate,nextEstimate)
        assertEquals(nextEstimate,s.wealthBalance(managed(h)))
        assertEquals(5_000_000L,s.balance(managed(h)))
        assertEquals(5_000_000L,AppManualAssets.header(s.docs("manualAsset").single()).costBasisMinor)
        val archive=repo.exportJson()
        repo.restoreJson(archive);archive.fill(0)
        db.close();reopen()
        s=repo.snapshot()
        val restored=AppManualAssets.header(s.docs("manualAsset").single())
        assertEquals(h,restored)
        assertEquals(6_000_000L,s.wealthBalance(managed(h)))
        assertEquals(5_000_000L,s.balance(managed(h)))
        val sale=repo.applyManualAsset(restored,request(ManualAssetAction.Dispose(6_000_000L,bank),1))
        assertEquals(6_000_000L,sale.state.disposal!!.proceedsMinor)
        assertEquals(1_000_000L,sale.state.disposal!!.gainMinor)
        assertEquals(0L,repo.snapshot().wealthBalance(managed(h)))
    }

    @Test fun g01ExactLifecycleAndKnownUnknownBasis():Unit=runBlocking {
        val h=header();val initial=create(h)
        assertEquals(EntryKind.ADJUSTMENT,initial.journal!!.kind)
        assertEquals(listOf(managed(h),"system:valuation:EGP"),initial.journal!!.postings.map { it.accountId })
        assertEquals(listOf(100000L,-100000L),initial.journal!!.postings.map { it.signedMinor })
        assertEquals(100000L,repo.snapshot().balance(managed(h)))
        val ownedHeader=repo.snapshot().docs("manualAsset").single()
        val ownedEvent=repo.snapshot().docs("manualAssetEvent").single()
        assertEquals("manualAsset:${h.id}",ownedHeader.id)
        assertEquals(initial.event.request.recordedAt.toEpochMilli(),ownedHeader.updatedAt)
        assertEquals("manualAssetEvent:${initial.event.request.eventId}",ownedEvent.id)
        assertEquals(initial.event.request.recordedAt.toEpochMilli(),ownedEvent.updatedAt)
        assertTrue("Header decoder changed immutable facts",h==AppManualAssets.header(ownedHeader))
        assertTrue("Event decoder changed immutable facts",initial.event==AppManualAssets.event(ownedEvent))
        assertTrue("Header writer differs from stored row",ownedHeader==AppManualAssets.headerRow(h,initial.event.request.recordedAt))
        assertTrue("Event writer differs from stored row",ownedEvent==AppManualAssets.eventRow(initial.event))
        val hp=JSONObject(ownedHeader.payload);val ep=JSONObject(ownedEvent.payload)
        assertEquals(setOf("version","id","account","name","kind","currency","costBasisMinor","units","unitLabel"),hp.keys().asSequence().toSet())
        assertEquals(setOf("version","asset","revision","request","journal"),ep.keys().asSequence().toSet())
        val rp=ep.getJSONObject("request")
        assertEquals(setOf("eventId","journalId","operationKey","expectedRevision","effectiveAt","recordedAt","evidenceId","action"),rp.keys().asSequence().toSet())
        assertEquals(setOf("type","valueMinor"),rp.getJSONObject("action").keys().asSequence().toSet())
        explicitNull(rp,"evidenceId")
        assertEquals(1,hp.getInt("version"));assertEquals(h.id,hp.getString("id"));assertEquals(managed(h),hp.getString("account"))
        assertEquals(100000L,hp.getLong("costBasisMinor"));assertEquals("2.5",hp.getString("units"))
        assertEquals(1,ep.getInt("version"));assertEquals(h.id,ep.getString("asset"));assertEquals(1,ep.getInt("revision"))
        val estimate=repo.applyManualAsset(h,request(ManualAssetAction.Estimate(120000),1))
        assertEquals(listOf(20000L,-20000L),estimate.journal!!.postings.map { it.signedMinor })
        val sale=repo.applyManualAsset(h,request(ManualAssetAction.Dispose(125000,bank),2))
        assertEquals(EntryKind.TRANSFER,sale.journal!!.kind)
        assertEquals(listOf(bank,managed(h),"system:valuation:EGP"),sale.journal!!.postings.map { it.accountId })
        assertEquals(listOf(125000L,-120000L,-5000L),sale.journal!!.postings.map { it.signedMinor })
        assertEquals(25000L,sale.state.disposal!!.gainMinor)
        val undo=repo.applyManualAsset(h,request(ManualAssetAction.Void(3,"Correct synthetic sale"),3,sale.event.request.effectiveAt))
        assertEquals(sale.journal!!.occurredAt,undo.journal!!.occurredAt)
        assertEquals(sale.journal!!.postings.map { -it.signedMinor },undo.journal!!.postings.map { it.signedMinor })
        assertEquals(120000L,undo.state.valueMinor);assertFalse(undo.state.disposed)
        val unknown=header(null).copy(units=null,unitLabel=null);create(unknown,100)
        val unknownRow=repo.snapshot().docs("manualAsset").single { it.id=="manualAsset:${unknown.id}" }
        val unknownPayload=JSONObject(unknownRow.payload)
        for(field in listOf("costBasisMinor","units","unitLabel"))explicitNull(unknownPayload,field)
        assertTrue("Nullable header decoder changed immutable facts",unknown==AppManualAssets.header(unknownRow))
        val unknownSale=repo.applyManualAsset(unknown,request(ManualAssetAction.Dispose(99,bank),1,at.plusSeconds(172800)))
        assertNull(unknownSale.state.disposal!!.costBasisMinor);assertNull(unknownSale.state.disposal!!.gainMinor)
        assertTrue(repo.snapshot().entries.none { it.kind==EntryKind.INCOME })
        AppManualAssets.validate(repo.snapshot())
    }

    @Test fun g02ExactRetryBeforeStaleRevisionDoesNotWrite():Unit=runBlocking {
        val h=header();val first=request(ManualAssetAction.Create(100000),0)
        repo.applyManualAsset(h,first)
        repo.applyManualAsset(h,request(ManualAssetAction.Estimate(120000),1))
        val before=rows();val retry=repo.applyManualAsset(h,first)
        assertTrue(retry.replayed);assertEquals(2,retry.state.revision);assertEquals(120000L,retry.state.valueMinor)
        assertTrue("Replay changed full state, raw rows or timestamps",before==rows())
    }

    @Test fun g03ImmutableHeaderComparedEvenOnExactMetadataRetry():Unit=runBlocking {
        val h=header();val r=request(ManualAssetAction.Create(0),0);repo.applyManualAsset(h,r)
        for(changed in listOf(h.copy(name="Changed"),h.copy(kind=ManualAssetKind.GOLD),h.copy(currency=Currency.EUR),
            h.copy(costBasisMinor=null),h.copy(units="3"),h.copy(unitLabel="other units")))refuses(changed,r)
    }

    @Test fun g04ChangedRequestAndStaleNewRequestRefuseExactly():Unit=runBlocking {
        val h=header();val r=request(ManualAssetAction.Create(100000),0);repo.applyManualAsset(h,r)
        refuses(h,r.copy(action=ManualAssetAction.Create(99999)))
        refuses(h,request(ManualAssetAction.Estimate(120000),0))
    }

    @Test fun g05MetadataOnlyEventsAndFinalValidation():Unit=runBlocking {
        val h=header();val entryCount=repo.snapshot().entries.size
        create(h,0)
        repo.applyManualAsset(h,request(ManualAssetAction.Estimate(0),1))
        val sale=repo.applyManualAsset(h,request(ManualAssetAction.Dispose(0,bank),2))
        repo.applyManualAsset(h,request(ManualAssetAction.Void(3,"Correct zero sale"),3,sale.event.request.effectiveAt))
        assertEquals(entryCount,repo.snapshot().entries.size)
        assertEquals(4,repo.snapshot().docs("manualAssetEvent").size)
        val zeroRow=repo.snapshot().docs("manualAssetEvent").single { it.id=="manualAssetEvent:${sale.event.request.eventId}" }
        val zeroPayload=JSONObject(zeroRow.payload)
        explicitNull(zeroPayload,"journal")
        explicitNull(zeroPayload.getJSONObject("request"),"evidenceId")
        val disposal=zeroPayload.getJSONObject("request").getJSONObject("action")
        assertEquals(setOf("type","proceedsMinor","destinationAccountId","receiptConsent"),disposal.keys().asSequence().toSet())
        explicitNull(disposal,"receiptConsent")
        assertTrue("Event-only decoder changed immutable facts",sale.event==AppManualAssets.event(zeroRow))
        val zeroBase=backup().toString()
        repo.restoreJson(zeroBase.toByteArray(Charsets.UTF_8));AppManualAssets.validate(repo.snapshot())
        restoreRefuses(zeroBase) { j->val row=eventDoc(j,sale.event);row.put("payload",JSONObject(row.getString("payload")).also { it.remove("journal") }.toString()) }
        restoreRefuses(zeroBase) { j->val row=eventDoc(j,sale.event);val p=JSONObject(row.getString("payload"));p.getJSONObject("request").getJSONObject("action").remove("receiptConsent");row.put("payload",p.toString()) }
        db.openHelper.writableDatabase.execSQL("CREATE TEMP TRIGGER wealth_metadata_fault AFTER INSERT ON documents WHEN NEW.kind='manualAssetEvent' BEGIN UPDATE documents SET payload='{}' WHERE kind='manualAsset'; END")
        val next=header();val zero=request(ManualAssetAction.Create(0),0)
        try { refuses(next,zero) }
        finally { db.openHelper.writableDatabase.execSQL("DROP TRIGGER wealth_metadata_fault") }
    }

    @Test fun g06ExistingJournalAndOperationCollisionsLeaveNoDocuments():Unit=runBlocking {
        val h=header();val r=request(ManualAssetAction.Create(100000),0)
        val e=JournalEntry(r.journalId,"ordinary-${uuid()}",EntryKind.ADJUSTMENT,at,"Synthetic collision",
            listOf(Posting(bank,1,Currency.EGP),Posting("equity:EGP",-1,Currency.EGP)))
        repo.post(e)
        refuses(h,r)
        val keyCollision=request(ManualAssetAction.Create(0),0)
        insertRaw(e.copy(id=uuid(),idempotencyKey=keyCollision.operationKey))
        refuses(header(),keyCollision)
        assertTrue(repo.snapshot().docs("manualAsset").isEmpty())
    }

    @Test fun g07PublicPostingAndReservedAccountBypassesRefuse():Unit=runBlocking {
        val h=header();val original=create(h).journal!!
        val forged=original.copy(id=uuid(),idempotencyKey="ordinary-${uuid()}")
        val publicAttempts=listOf(forged,
            forged.copy(idempotencyKey="manual-asset:${uuid()}",postings=listOf(Posting(bank,1,Currency.EGP),Posting("equity:EGP",-1,Currency.EGP))),
            original.reversal("ordinary-${uuid()}",original.occurredAt).copy(id=uuid()),
            original.copy(note="Different reserved retry payload"),
            forged.copy(postings=forged.postings.take(1)),
            forged.copy(postings=forged.postings.map { it.copy(currency=Currency.EUR) }),
            forged.copy(postings=listOf(Posting(bank,1,Currency.EGP),Posting("system:valuation:EGP",-1,Currency.EGP))),
            forged.copy(postings=forged.postings+listOf(Posting(bank,1,Currency.EGP),Posting("equity:EGP",-1,Currency.EGP))))
        for(entry in publicAttempts)refusal { repo.post(entry) }
        for(id in listOf("managed:wealth:${uuid()}","managed:other:${uuid()}","system:valuation:USD"))
            refusal { repo.createAccount("Unowned",Currency.USD,AccountType.ASSET,0,null,null,id) }
    }

    @Test fun g08RealSqliteFailureProvesDocumentsPrecedeJournalAndRollback():Unit=runBlocking {
        val h=header();val r=request(ManualAssetAction.Create(100000),0)
        db.openHelper.writableDatabase.execSQL("CREATE TEMP TRIGGER wealth_doc_fault BEFORE INSERT ON entries WHEN NEW.id='${r.journalId}' BEGIN SELECT CASE WHEN EXISTS(SELECT 1 FROM documents WHERE id='manualAsset:${h.id}' AND kind='manualAsset') AND EXISTS(SELECT 1 FROM documents WHERE id='manualAssetEvent:${r.eventId}' AND kind='manualAssetEvent') THEN RAISE(ABORT,'owned-doc-seen') ELSE RAISE(ABORT,'docs-missing-before-journal') END; END")
        try {
            val failure=refuses(h,r)
            assertTrue("Writer did not witness both exact owned documents",messages(failure).contains("owned-doc-seen"))
        } finally { db.openHelper.writableDatabase.execSQL("DROP TRIGGER wealth_doc_fault") }
    }

    @Test fun g09PerAccountOverflowRollsBackWithoutAggregateWealthAdmission():Unit=runBlocking {
        val maximum=header();create(maximum,Long.MAX_VALUE)
        assertEquals(Long.MAX_VALUE,repo.snapshot().balance(managed(maximum)))
        assertEquals(8750L,repo.snapshot().balance(bank))
        repo.reconcile(bank,1,"Synthetic overflow precondition")
        assertEquals(1L,repo.snapshot().balance(bank))
        refuses(maximum,request(ManualAssetAction.Dispose(Long.MAX_VALUE,bank),1))
    }

    @Test fun g10MultipleHoldingsValidateAsOneGlobalState():Unit=runBlocking {
        val a=header();val b=header();val first=create(a,100);create(b,200)
        assertEquals(1,repo.snapshot().accounts.count { it.id=="system:valuation:EGP" })
        assertEquals(-300L,repo.snapshot().balance("system:valuation:EGP"))
        AppManualAssets.validate(repo.snapshot())
        val row=repo.snapshot().docs("manualAssetEvent").single { AppManualAssets.event(it).assetId==b.id }
        repo.dao.document(row.copy(payload=JSONObject(row.payload).put("revision",9).toString()))
        refuses(a,request(ManualAssetAction.Estimate(101),1))
        refuses(a,first.event.request)
    }

    @Test fun g11ArchivedCashRejectsNewSaleButAllowsExactRetryAndVoid():Unit=runBlocking {
        val h=header();create(h)
        repo.archiveAccount(bank,true)
        val r=request(ManualAssetAction.Dispose(125000,bank),1)
        refuses(h,r)
        repo.archiveAccount(bank,false);val sale=repo.applyManualAsset(h,r)
        repo.archiveAccount(bank,true)
        val before=rows();assertTrue(repo.applyManualAsset(h,r).replayed);assertTrue("Archived replay changed state or rows",before==rows())
        repo.applyManualAsset(h,request(ManualAssetAction.Void(2,"Correct archived receipt"),2,sale.event.request.effectiveAt))
        assertEquals(100000L,repo.snapshot().balance(managed(h)))
        assertEquals(8750L,repo.snapshot().balance(bank))
        assertTrue(repo.snapshot().accounts.single { it.id==bank }.archived)
        repo.restoreJson(repo.exportJson())
        assertTrue(repo.snapshot().accounts.single { it.id==bank }.archived)
        AppManualAssets.validate(repo.snapshot())
    }

    @Test fun g12PriorReceiptRequiresExactCurrentCandidatesAndReason():Unit=runBlocking {
        repo.postPayment(bank,"income",125000,EntryKind.INCOME,"Synthetic earlier receipt",at,"receipt-one")
        val h=header();create(h)
        val original=repo.snapshot().entries.single { it.idempotencyKey=="receipt-one" }
        val r=request(ManualAssetAction.Dispose(125000,bank),1)
        refuses(h,r)
        refuses(h,r.copy(action=ManualAssetAction.Dispose(125000,bank,ManualReceiptConsent(listOf(original)," "))))
        refuses(h,r.copy(action=ManualAssetAction.Dispose(125000,bank,ManualReceiptConsent(listOf(original.copy(note="Stale")),"Separate receipt"))))
        repo.postPayment(bank,"income",126000,EntryKind.INCOME,"Unrelated receipt",at,"receipt-extra")
        val extra=repo.snapshot().entries.single { it.idempotencyKey=="receipt-extra" }
        refuses(h,r.copy(action=ManualAssetAction.Dispose(125000,bank,ManualReceiptConsent(listOf(original,extra),"Extraneous reviewed receipt"))))
        val reviewed=r.copy(action=ManualAssetAction.Dispose(125000,bank,ManualReceiptConsent(listOf(original),"Separate synthetic receipt")))
        repo.postPayment(bank,"income",125000,EntryKind.INCOME,"Another synthetic receipt",at,"receipt-two")
        refuses(h,reviewed)
        val candidates=repo.possiblePayments(bank,Money(125000,Currency.EGP),EntryKind.INCOME,r.effectiveAt)
        val second=repo.snapshot().entries.single { it.idempotencyKey=="receipt-two" }
        assertEquals(setOf(original.id,second.id),candidates.map { it.id }.toSet())
        val result=repo.applyManualAsset(h,r.copy(action=ManualAssetAction.Dispose(125000,bank,ManualReceiptConsent(candidates,"Reviewed both separate receipts"))))
        assertTrue(result.state.disposed)
        val consent=(result.event.request.action as ManualAssetAction.Dispose).receiptConsent!!
        assertEquals(listOf(original.id,second.id).sorted(),consent.entries.map { it.id })
        assertEquals("Reviewed both separate receipts",consent.reason)
        val consentRow=repo.snapshot().docs("manualAssetEvent").single { it.id=="manualAssetEvent:${result.event.request.eventId}" }
        val consentPayload=JSONObject(consentRow.payload).getJSONObject("request").getJSONObject("action").getJSONObject("receiptConsent")
        assertEquals(setOf("entries","reason"),consentPayload.keys().asSequence().toSet())
        assertTrue("Consent decoder changed reviewed facts",result.event==AppManualAssets.event(consentRow))
        val consentBase=backup().toString()
        repo.restoreJson(consentBase.toByteArray(Charsets.UTF_8));AppManualAssets.validate(repo.snapshot())
        val consentMutations=listOf<(JSONObject)->Unit>(
            { it.put("extra",true) },{ it.remove("entries") },{ it.remove("reason") },
            { it.put("entries",true) },{ it.put("reason",true) })
        for(mutate in consentMutations)restoreRefuses(consentBase) { j->
            val row=eventDoc(j,result.event);val p=JSONObject(row.getString("payload"))
            mutate(p.getJSONObject("request").getJSONObject("action").getJSONObject("receiptConsent"))
            row.put("payload",p.toString())
        }
    }

    @Test fun g13HistoricalConsentRetainsFactsAfterOriginalReceiptReversal():Unit=runBlocking {
        repo.postPayment(bank,"income",125000,EntryKind.INCOME,"Synthetic receipt",at,"historical-receipt")
        val old=repo.snapshot().entries.single { it.idempotencyKey=="historical-receipt" }
        val h=header();create(h)
        val r=request(ManualAssetAction.Dispose(125000,bank,ManualReceiptConsent(listOf(old),"Genuinely separate receipt")),1)
        repo.applyManualAsset(h,r)
        repo.reverse(old.id,"Correct original receipt")
        AppManualAssets.validate(repo.snapshot())
        val before=rows();assertTrue(repo.applyManualAsset(h,r).replayed);assertTrue("Historical replay changed state or rows",before==rows())
        repo.restoreJson(repo.exportJson());AppManualAssets.validate(repo.snapshot())
    }

    @Test fun g14OnlyExistingSourceEvidenceCanBeReferenced():Unit=runBlocking {
        CaptureService(repo).ingest(captureText,"wealth-evidence-positive",occurredAt=at)
        val source=repo.snapshot().docs("source").single()
        val h=header();repo.applyManualAsset(h,request(ManualAssetAction.Create(100),0).copy(evidenceId=source.id))
        repo.dao.document(DocumentRow("wrong-evidence-kind","setting","synthetic",at.toEpochMilli()))
        for(id in listOf("missing-source","wrong-evidence-kind"))refuses(header(),request(ManualAssetAction.Create(0),0).copy(evidenceId=id))
        val base=backup().toString()
        repo.restoreJson(base.toByteArray(Charsets.UTF_8));AppManualAssets.validate(repo.snapshot())
        restoreRefuses(base) { j->j.put("documents",JSONArray(j.getJSONArray("documents").objects().filter { it.getString("id")!=source.id })) }
    }

    @Test fun g15MalformedOwnedRestoreRefusesBeforeDestructiveClears():Unit=runBlocking {
        val h=header(null).copy(units=null,unitLabel=null);val first=create(h)
        val estimate=repo.applyManualAsset(h,request(ManualAssetAction.Estimate(120000),1))
        val undo=repo.applyManualAsset(h,request(ManualAssetAction.Void(2,"Synthetic correction"),2,estimate.event.request.effectiveAt))
        val base=backup().toString()
        repo.restoreJson(base.toByteArray(Charsets.UTF_8));AppManualAssets.validate(repo.snapshot())
        val headerMutations=listOf<(JSONObject)->Unit>(
            { it.put("version",2) },{ it.put("version",1.5) },{ it.put("version",4294967297L) },
            { it.put("version","1") },{ it.put("name",true) },{ it.put("account",bank) },
            { it.put("extra",true) },{ it.put("name"," Synthetic holding") },{ it.put("kind","UNKNOWN") },{ it.put("currency","GBP") },
            { it.put("costBasisMinor","1") },{ it.put("costBasisMinor",-1) },{ it.put("units","0").put("unitLabel","units") },{ it.put("units","1e2").put("unitLabel","units") },
            { it.put("units","1".repeat(31)).put("unitLabel","units") },{ it.put("units","0."+"0".repeat(20)+"1").put("unitLabel","units") },{ it.put("name","x".repeat(81)) },
            { it.put("id","00000000-0000-4000-8000-00000000000A") })
        for(mutate in headerMutations)restoreRefuses(base) { j->val row=headerDoc(j,h);row.put("payload",JSONObject(row.getString("payload")).also(mutate).toString()) }
        for(field in listOf("version","id","account","name","kind","currency","costBasisMinor","units","unitLabel"))restoreRefuses(base) { j->
            val row=headerDoc(j,h);row.put("payload",JSONObject(row.getString("payload")).also { it.remove(field) }.toString())
        }
        restoreRefuses(base) { j->val row=headerDoc(j,h);val p=JSONObject(row.getString("payload"));p.remove("units");p.remove("unitLabel");row.put("payload",p.toString()) }
        for(field in listOf("version","asset","revision","request","journal"))restoreRefuses(base) { j->
            val row=eventDoc(j,estimate.event);row.put("payload",JSONObject(row.getString("payload")).also { it.remove(field) }.toString())
        }
        for(field in listOf("eventId","journalId","operationKey","expectedRevision","effectiveAt","recordedAt","evidenceId","action"))restoreRefuses(base) { j->
            val row=eventDoc(j,estimate.event);val p=JSONObject(row.getString("payload"));p.getJSONObject("request").remove(field);row.put("payload",p.toString())
        }
        for(field in listOf("type","valueMinor"))restoreRefuses(base) { j->
            val row=eventDoc(j,estimate.event);val p=JSONObject(row.getString("payload"));p.getJSONObject("request").getJSONObject("action").remove(field);row.put("payload",p.toString())
        }
        for((field,value) in listOf("version" to 4294967297L,"revision" to 4294967298L,"version" to "1","revision" to "2","revision" to 2.5,"extra" to true))restoreRefuses(base) { j->
            val row=eventDoc(j,estimate.event);row.put("payload",JSONObject(row.getString("payload")).put(field,value).toString())
        }
        for((field,value) in listOf("expectedRevision" to 4294967297L,"expectedRevision" to "1","effectiveAt" to estimate.event.request.effectiveAt.toEpochMilli().toString(),
            "recordedAt" to estimate.event.request.recordedAt.toEpochMilli().toString(),"extra" to true))restoreRefuses(base) { j->
            val row=eventDoc(j,estimate.event);val p=JSONObject(row.getString("payload"));p.getJSONObject("request").put(field,value);row.put("payload",p.toString())
        }
        for((field,value) in listOf("valueMinor" to "120000","valueMinor" to JSONObject.NULL,"type" to true,"extra" to true))restoreRefuses(base) { j->
            val row=eventDoc(j,estimate.event);val p=JSONObject(row.getString("payload"));p.getJSONObject("request").getJSONObject("action").put(field,value);row.put("payload",p.toString())
        }
        for(value in listOf(4294967298L,"2",2.5))restoreRefuses(base) { j->
            val row=eventDoc(j,undo.event);val p=JSONObject(row.getString("payload"));p.getJSONObject("request").getJSONObject("action").put("targetRevision",value);row.put("payload",p.toString())
        }
        restoreRefuses(base) { headerDoc(it,h).put("kind","unknown-owned-kind") }
        restoreRefuses(base) { headerDoc(it,h).put("updatedAt",1.5) }
        restoreRefuses(base) { headerDoc(it,h).put("updatedAt",first.event.request.recordedAt.toEpochMilli()+1) }
        restoreRefuses(base) { eventDoc(it,estimate.event).put("updatedAt",estimate.event.request.recordedAt.toEpochMilli()+1) }
        restoreRefuses(base) { j->val row=eventDoc(j,estimate.event);row.put("payload",JSONObject(row.getString("payload")).put("revision",1).toString()) }
        restoreRefuses(base) { j->val row=eventDoc(j,estimate.event);row.put("payload",JSONObject(row.getString("payload")).put("revision",9).toString()) }
        restoreRefuses(base) { j->val row=eventDoc(j,estimate.event);val p=JSONObject(row.getString("payload"));p.getJSONObject("request").put("operationKey",first.event.request.operationKey);row.put("payload",p.toString()) }
        restoreRefuses(base) { j->val row=eventDoc(j,estimate.event);val p=JSONObject(row.getString("payload"));p.getJSONObject("request").put("journalId",first.event.request.journalId);row.put("payload",p.toString()) }
        restoreRefuses(base) { j->val row=eventDoc(j,estimate.event);val p=JSONObject(row.getString("payload"));p.getJSONObject("request").put("effectiveAt",1.5);row.put("payload",p.toString()) }
        restoreRefuses(base) { j->val row=eventDoc(j,estimate.event);val p=JSONObject(row.getString("payload"));p.getJSONObject("request").put("recordedAt","1");row.put("payload",p.toString()) }
        restoreRefuses(base) { j->val row=eventDoc(j,estimate.event);val p=JSONObject(row.getString("payload"));p.getJSONObject("request").getJSONObject("action").put("valueMinor",120000.5);row.put("payload",p.toString()) }
        restoreRefuses(base) { j->val row=eventDoc(j,estimate.event);val p=JSONObject(row.getString("payload"));p.getJSONObject("request").getJSONObject("action").put("valueMinor",-1);row.put("payload",p.toString()) }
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
        restoreRefuses(base) { j->val legs=journal(j,first.journal!!.id).getJSONArray("postings");legs.getJSONObject(0).put("minor",99999);legs.getJSONObject(1).put("minor",-99999) }
        restoreRefuses(base) { j->journal(j,first.journal!!.id).put("postings",JSONArray().put(JSONObject().put("account",bank).put("minor",100000).put("currency","EGP")).put(JSONObject().put("account","equity:EGP").put("minor",-100000).put("currency","EGP"))) }
        restoreRefuses(base) { j->journal(j,first.journal!!.id).getJSONArray("postings").put(JSONObject().put("account",bank).put("minor",1).put("currency","EGP")).put(JSONObject().put("account","equity:EGP").put("minor",-1).put("currency","EGP")) }
        restoreRefuses(base) { j->j.put("entries",JSONArray(j.getJSONArray("entries").objects().filter { it.getString("id")!=estimate.journal!!.id })) }
        restoreRefuses(base) { j->j.put("documents",JSONArray(j.getJSONArray("documents").objects().filter { it.getString("id")!="manualAsset:${h.id}" })) }
        restoreRefuses(base) { j->j.put("documents",JSONArray(j.getJSONArray("documents").objects().filter { it.getString("id")!="manualAssetEvent:${estimate.event.request.eventId}" })) }
        restoreRefuses(base) { j->j.getJSONArray("documents").put(JSONObject(eventDoc(j,estimate.event).toString()).put("id","manualAssetEvent:${uuid()}")) }
        restoreRefuses(base) { j->j.getJSONArray("accounts").put(JSONObject().put("id","managed:wealth:${uuid()}").put("name","Orphan").put("currency","EGP").put("type","ASSET").put("archived",false)) }
    }

    @Test fun g16RestoreRejectsEveryActualManagedFundingReferenceButAllowsBudgetScope():Unit=runBlocking {
        val h=header();create(h,1000)
        repo.createAccount("Synthetic loan",Currency.EGP,AccountType.LIABILITY,0,PaymentMethod.CREDIT,null,"manual-loan")
        PlanningService(repo).create("Synthetic plan",bank,"housing",100,Recurrence("wealth-rule",LocalDate.of(2026,8,15),maxCount=1),loanAccount="manual-loan")
        SavingsPlans(repo).goal("wealth-goal","Synthetic goal",Money(100,Currency.EGP),0,bank)
        SavingsPlans(repo).budget("wealth-budget","Synthetic budget",Money(100,Currency.EGP),bank,"food")
        SavingsPlans(repo).budget("wealth-budget","Updated synthetic budget",Money(101,Currency.EGP),bank,"food")
        val capture=CaptureService(repo)
        capture.approveTemplate("MYBANK",captureText,bank,Currency.EGP,EntryKind.EXPENSE,"food")
        repo.postPayment(bank,"food",12500,EntryKind.EXPENSE,"Synthetic receipt to link",at,"funding-link")
        capture.ingest(captureText,"wealth-link",occurredAt=at)
        val draft=repo.snapshot().docs("candidate").single()
        val old=repo.snapshot().entries.single { it.idempotencyKey=="funding-link" }
        capture.confirm(draft.id,bank,"food",Money(12500,Currency.EGP),EntryKind.EXPENSE,at,old.id)
        capture.ingest(captureText,"wealth-unlinked-draft",occurredAt=at)
        AppManualAssets.validate(repo.snapshot())
        assertEquals(1,repo.snapshot().docs("occurrence").size)
        assertEquals(1,repo.snapshot().docs("candidate").size)
        assertEquals(1,repo.snapshot().docs("captureLink").size)
        val base=backup().toString()
        repo.restoreJson(base.toByteArray(Charsets.UTF_8));AppManualAssets.validate(repo.snapshot())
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
        val budgets=scoped.getJSONArray("documents").objects().filter { it.getString("kind") in listOf("budgets","budgetRevision") }
        assertEquals(2,budgets.size)
        budgets.forEach { it.put("payload",JSONObject(it.getString("payload")).put("account",managed(h)).toString()) }
        repo.restoreJson(scoped.toString().toByteArray(Charsets.UTF_8));AppManualAssets.validate(repo.snapshot())
    }

    @Test fun g17SqlcipherReopenAndEncryptedPortableRestorePreserveDomain():Unit=runBlocking {
        val h=header();create(h)
        repo.applyManualAsset(h,request(ManualAssetAction.Estimate(120000),1))
        val before=rows();db.close();reopen();assertTrue("Reopen changed full state, raw rows or timestamps",before==rows())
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
            try {
                assertTrue("Authenticated backup changed exported bytes",plain.contentEquals(decoded))
                target.restoreJson(decoded)
            } finally { decoded.fill(0) }
            AppManualAssets.validate(target.snapshot())
            val after=rows(target)
            assertTrue("Portable restore changed account rows",before.accounts==after.accounts)
            assertTrue("Portable restore changed raw entries or posting IDs",before.entries==after.entries)
            assertTrue("Portable restore changed document bytes or timestamps",before.documents==after.documents.filter { it.id!="device:restoreEpoch" })
            assertEquals(1,after.documents.count { it.id=="device:restoreEpoch"&&it.kind=="device" })
            assertEquals(120000L,target.snapshot().balance(managed(h)))
            val prefix=ByteArray(16)
            context.getDatabasePath(name).inputStream().use { assertEquals(16,it.read(prefix)) }
            assertFalse(String(prefix,Charsets.US_ASCII).startsWith("SQLite format 3"))
        } finally {
            targetDb?.close();context.deleteDatabase(targetName);targetKey.fill(0);plain.fill(0);password.fill('\u0000')
            for(suffix in listOf("","-wal","-shm","-journal"))assertFalse(context.getDatabasePath(targetName+suffix).exists())
        }
    }

    @Test fun g18LaterSmsAndCsvReceiptEnterReviewWithoutNewIncome():Unit=runBlocking {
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
        assertTrue("SMS duplicate added or changed a journal",beforeEntries==rows().entries)
        val csv=TransactionCsv.template()+"2026-08-15,INCOME,125,EGP,$bank,,Synthetic proceeds\r\n"
        assertTrue(CsvImport(repo).preview(csv).issues.isEmpty())
        val importer=CsvImport(repo)
        refusal { importer.commit(csv,false) }
        assertTrue("CSV duplicate added or changed a journal",beforeEntries==rows().entries)
        assertTrue(repo.snapshot().entries.none { it.kind==EntryKind.INCOME })
        capture.ingest(text.replace("125","126"),"wealth-other-receipt","MYBANK",occurredAt=at.plusSeconds(10))
        assertEquals(1,repo.snapshot().entries.count { it.kind==EntryKind.INCOME })
        assertEquals(12600L,repo.snapshot().entries.single { it.kind==EntryKind.INCOME }.postings.single { it.accountId==bank }.signedMinor)
    }
}
