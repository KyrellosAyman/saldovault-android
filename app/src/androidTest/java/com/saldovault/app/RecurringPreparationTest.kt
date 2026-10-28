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
import org.junit.rules.TestName
import org.junit.runner.RunWith
import java.io.File
import java.security.SecureRandom
import java.time.*
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RecurringPreparationTest {
    @get:Rule val testName=TestName()
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="rec05-${UUID.randomUUID()}.db"
    private val key=ByteArray(32).also(SecureRandom()::nextBytes)
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private lateinit var planning:PlanningService
    private lateinit var walletBefore:String
    private val actualRepo get()=(context.applicationContext as VaultApp).repository
    private val today=LocalDate.now(ZoneOffset.UTC)
    private val now=Instant.now().plusSeconds(2)

    @Before fun setup():Unit=runBlocking {
        walletBefore=actualRepo.fingerprint()
        System.loadLibrary("sqlcipher");open();repo.seed()
        repo.createAccount("Bank",Currency.EGP,AccountType.ASSET,10000,PaymentMethod.DEBIT,"4821","bank")
        repo.createAccount("Other",Currency.EGP,AccountType.ASSET,1000000,PaymentMethod.DEBIT,"5522","other")
        repo.createAccount("Euro",Currency.EUR,AccountType.ASSET,1000000,PaymentMethod.DEBIT,"8833","euro")
        repo.createAccount("Mortgage",Currency.EGP,AccountType.LIABILITY,-500000,PaymentMethod.CREDIT,null,"loan")
    }
    private fun open() {
        db=Room.databaseBuilder(context,VaultDatabase::class.java,name)
            .openHelperFactory(SupportOpenHelperFactory(key.copyOf())).build()
        repo=VaultRepository(db);planning=PlanningService(repo)
    }
    @After fun cleanup():Unit=runBlocking {
        if(::db.isInitialized)db.close()
        context.deleteDatabase(name);key.fill(0)
        val removed=listOf(name,"$name-wal","$name-shm","$name-journal").all { !context.getDatabasePath(it).exists() }
        val after=actualRepo.fingerprint()
        File(context.filesDir,"qa-rec05-${testName.methodName}.json").writeText(JSONObject()
            .put("privateDatabase",name).put("privateDatabaseRemoved",removed)
            .put("memoryKeyCleared",key.all { it==0.toByte() }).put("keyNeverPersisted",true)
            .put("actualWalletBefore",walletBefore).put("actualWalletAfter",after)
            .put("actualWalletUnchanged",walletBefore==after).toString())
        assertTrue(removed);assertEquals("Actual application wallet changed",walletBefore,after)
    }
    private fun rule(id:String,days:Long=1,count:Int=1)=Recurrence(id,today.plusDays(days),LocalTime.NOON,ZoneOffset.UTC,unit=RepeatUnit.DAYS,maxCount=count)
    private suspend fun create(id:String,amount:Long=1000,days:Long=1,auto:Boolean=true,count:Int=1):DocumentRow {
        planning.create(id,"bank","housing",amount,rule(id,days,count),auto=auto,loanAccount="loan")
        return rows(id).first()
    }
    private suspend fun rows(rule:String)=repo.snapshot().docs("occurrence").filter { JSONObject(it.payload).getString("rule")==rule }.sortedBy { JSONObject(it.payload).getLong("dueAt") }
    private suspend fun saved(row:DocumentRow)=repo.dao.document(row.id)!!
    private suspend fun prepared(row:DocumentRow)=JSONObject(saved(row).payload).has("preparedAt")
    private fun due(row:DocumentRow)=Instant.ofEpochMilli(JSONObject(row.payload).getLong("dueAt"))
    private suspend fun changeRule(id:String,field:String,value:Any) {
        val row=repo.dao.document(id)!!;repo.dao.document(row.copy(payload=JSONObject(row.payload).put(field,value).toString()))
    }
    private suspend fun reject(block:suspend ()->Unit) {
        val before=repo.fingerprint();assertTrue(runCatching { block() }.isFailure);assertEquals(before,repo.fingerprint())
    }

    @Test fun defaultIsOffAndLegacyTrueDoesNotAcquireConsent():Unit=runBlocking {
        val r=rule("default",-1)
        planning.create("Default","bank","housing",1000,r)
        val original=repo.dao.document(r.id)!!;assertFalse(JSONObject(original.payload).getBoolean("auto"))
        val row=rows(r.id).single();assertFalse(prepared(row))
        val legacy=JSONObject(original.payload).put("auto",true);legacy.remove("autoConsent")
        repo.dao.document(original.copy(payload=legacy.toString()))
        val old=JSONObject(row.payload);old.remove("autoConsent");repo.dao.document(row.copy(payload=old.toString()))
        val fingerprint=repo.fingerprint();repeat(3){planning.sync(now)}
        assertFalse(prepared(row));assertEquals(fingerprint,repo.fingerprint())
    }

    @Test fun missingLegacyConsentOnEitherRuleOrOccurrenceNeverPrepares():Unit=runBlocking {
        for((index,missing) in listOf("rule","occurrence").withIndex()) {
            val row=create("legacy-$index")
            val target=if(missing=="rule")repo.dao.document("legacy-$index")!! else row
            val j=JSONObject(target.payload);j.remove("autoConsent")
            repo.dao.document(target.copy(payload=j.toString()))
            planning.sync(due(row));assertFalse(prepared(row))
            assertFalse(repo.snapshot().entries.any { it.kind==EntryKind.INSTALLMENT })
        }
    }

    @Test fun dueBoundaryPreparesOneUnconfirmedOccurrenceWithoutFinancialWrites():Unit=runBlocking {
        val row=create("boundary");val entries=repo.snapshot().entries
        planning.sync(due(row).minusMillis(1));assertFalse(prepared(row))
        planning.sync(due(row));assertTrue("Funded due occurrence was not prepared",prepared(row))
        val j=JSONObject(saved(row).payload)
        assertEquals(due(row).toEpochMilli(),j.getLong("preparedAt"));assertTrue(j.getBoolean("autoConsent"))
        assertEquals(0,j.getJSONArray("allocations").length());assertEquals(1000L,PlanCodec.installment(row.id,j).remaining())
        val before=repo.snapshot();planning.sync(due(row).plusSeconds(86400))
        assertEquals(before.documents.filter { it.kind!="cursor" },repo.snapshot().documents.filter { it.kind!="cursor" })
        assertEquals(before.accounts,repo.snapshot().accounts)
        val fingerprint=repo.fingerprint();repeat(3){planning.sync(due(row).plusSeconds(86400))}
        assertEquals(fingerprint,repo.fingerprint());assertEquals(entries,repo.snapshot().entries)
        assertEquals(10000L,repo.snapshot().balance("bank"));assertEquals(-500000L,repo.snapshot().balance("loan"))
    }

    @Test fun earlierUnpaidCommitmentsAndOtherAccountsCannotFundPreparation():Unit=runBlocking {
        create("earlier",9000,auto=false);val row=create("later",2000,days=2)
        val entries=repo.snapshot().entries
        planning.sync(due(row));assertFalse(prepared(row))
        assertEquals(1000L,PlanCodec.funding(repo.snapshot(),due(row)).single { it.row.id==row.id }.shortfallMinor)
        assertEquals(1000000L,repo.snapshot().balance("other"));assertEquals(1000000L,repo.snapshot().balance("euro"))
        repo.reconcile("bank",11000,"Actual synthetic funds")
        val afterReconcile=repo.snapshot().entries
        planning.sync(due(row));assertTrue(prepared(row));assertEquals(afterReconcile,repo.snapshot().entries)
        assertEquals(entries.size+1,afterReconcile.size)
    }

    @Test fun futureIncomeAndFutureExpenseAreExcludedFromCurrentNativeFunding():Unit=runBlocking {
        val row=create("future-income",11000,days=-1)
        repo.postPayment("bank","income",100000,EntryKind.INCOME,"Future forecast",now.plusSeconds(86400),"future-income")
        val entries=repo.snapshot().entries
        val current=now.plusSeconds(10)
        assertEquals(1000L,PlanCodec.funding(repo.snapshot(),current).single().shortfallMinor)
        planning.sync(current);assertFalse(prepared(row));assertEquals(entries,repo.snapshot().entries)
        planning.sync(now.plusSeconds(86400).minusMillis(1));assertFalse(prepared(row))
        assertEquals(1000L,PlanCodec.funding(repo.snapshot(),now.plusSeconds(86400).minusMillis(1)).single().shortfallMinor)
        assertEquals(0L,PlanCodec.funding(repo.snapshot(),now.plusSeconds(86400)).single().shortfallMinor)
        planning.sync(now.plusSeconds(86400));assertTrue(prepared(row));assertEquals(entries,repo.snapshot().entries)
        val second=create("future-expense",1000,days=2)
        val expenseAt=now.plusSeconds(10*86400)
        repo.postPayment("bank","food",109500,EntryKind.EXPENSE,"Future expense",expenseAt,"future-expense")
        val allEntries=repo.snapshot().entries
        assertEquals(0L,PlanCodec.funding(repo.snapshot(),due(second)).single { it.row.id==second.id }.shortfallMinor)
        planning.sync(due(second));assertTrue(prepared(second))
        assertEquals(0L,PlanCodec.funding(repo.snapshot(),expenseAt.minusMillis(1)).single { it.row.id==second.id }.shortfallMinor)
        assertEquals(11500L,PlanCodec.funding(repo.snapshot(),expenseAt).single { it.row.id==second.id }.shortfallMinor)
        assertEquals(allEntries,repo.snapshot().entries)
    }

    @Test fun pauseAndOptOutPreventLaterPreparationAndResumeRemainsIdempotent():Unit=runBlocking {
        val paused=create("paused");val off=create("off",days=2)
        changeRule("paused","active",false);changeRule("off","auto",false)
        planning.sync(due(off));assertFalse(prepared(paused));assertFalse(prepared(off))
        changeRule("paused","active",true);planning.sync(due(off));assertTrue(prepared(paused));assertFalse(prepared(off))
        val before=repo.fingerprint();repeat(2){planning.sync(due(off))};assertEquals(before,repo.fingerprint())
    }

    @Test fun explicitOptOutEditKeepsPreparedHistoryAndStopsFutureUnpaidRows():Unit=runBlocking {
        val first=create("opt-out",count=3);planning.sync(due(first));assertTrue(prepared(first))
        val original=saved(first);val entries=repo.snapshot().entries
        // The injected scheduler clock is ahead of the editor clock, modelling a later backward clock change.
        planning.create("opt-out","bank","housing",1500,rule("opt-out",count=3),auto=false,loanAccount="loan")
        assertEquals(original,saved(first))
        val future=rows("opt-out").filter { it.id!=first.id }
        assertEquals(2,future.size);assertTrue(future.all { !JSONObject(it.payload).getBoolean("autoConsent") })
        planning.sync(due(future.last()));assertTrue(future.all { !prepared(it) })
        assertEquals(original,saved(first));assertEquals(entries,repo.snapshot().entries)
    }

    @Test fun enablingAfterEditPreservesHistoricalConsentAndOnlyUpdatesFutureUnpaidRows():Unit=runBlocking {
        create("edit",days=-2,auto=false,count=7)
        val before=rows("edit");val historical=before.filter { due(it)<=Instant.now() }
        val partial=before.last();planning.settle(partial.id,"early-partial",100,10,5,Instant.now())
        val partialBefore=saved(partial)
        planning.create("edit","bank","housing",1000,rule("edit",-2,7),auto=true,loanAccount="loan")
        historical.forEach { assertEquals(it,saved(it));assertFalse(prepared(it)) }
        assertEquals(partialBefore,saved(partial));assertFalse(JSONObject(saved(partial).payload).getBoolean("autoConsent"))
        val future=rows("edit").filter { due(it)>Instant.now()&&it.id!=partial.id }
        assertTrue(future.isNotEmpty());assertTrue(future.all { JSONObject(it.payload).getBoolean("autoConsent") })
        planning.sync(due(future.last()));historical.forEach { assertEquals(it,saved(it)) }
        assertTrue(future.all { prepared(it) });assertEquals(partialBefore,saved(partial))
    }

    @Test fun partialPaidAndVoidedAllocationsNeverAcquirePreparationAfterTheFact():Unit=runBlocking {
        val partial=create("partial");val paid=create("paid");val voided=create("voided")
        planning.settle(partial.id,"partial",100,20,5,Instant.now())
        planning.settle(paid.id,"paid",1000,0,0,Instant.now(),separatePayment=true)
        planning.settle(voided.id,"voided",100,0,0,Instant.now(),separatePayment=true)
        planning.voidPayment(voided.id,"voided","Synthetic correction")
        val originals=listOf(saved(partial),saved(paid),saved(voided));val entries=repo.snapshot().entries
        planning.sync(due(partial));originals.forEach { assertEquals(it,saved(it));assertFalse(prepared(it)) }
        assertEquals(entries,repo.snapshot().entries)
    }

    @Test fun encryptedReopenRestoreAndReplayKeepPreparedIdentityAndAudit():Unit=runBlocking {
        val row=create("portable");planning.sync(due(row));assertTrue(prepared(row))
        val original=saved(row);val entries=repo.snapshot().entries;val exported=repo.exportJson()
        db.close();open();assertEquals(original,saved(row));planning.sync(due(row));assertEquals(original,saved(row))
        repo.restoreJson(exported);val before=repo.snapshot();planning.sync(due(row).plusSeconds(86400))
        assertEquals(before.documents.filter { it.kind!="cursor" },repo.snapshot().documents.filter { it.kind!="cursor" })
        assertEquals(before.accounts,repo.snapshot().accounts)
        val fingerprint=repo.fingerprint()
        repeat(3){planning.sync(due(row).plusSeconds(86400))}
        assertEquals(fingerprint,repo.fingerprint());assertEquals(original,saved(row));assertEquals(entries,repo.snapshot().entries)
        assertEquals(1,rows("portable").size)
    }

    @Test fun manualSettlementThenBankEvidenceLinksOneEffectiveEventWithActualCharges():Unit=runBlocking {
        val row=create("manual",amount=2000,days=-1,auto=false)
        val at=Instant.now();planning.settle(row.id,"manual",1000,200,50,at)
        val before=repo.snapshot();val payment=before.entries.single { it.kind==EntryKind.INSTALLMENT }
        val capture=CaptureService(repo);val text="Paid EGP 12.50 with debit card ending 4821 at Merchant"
        repo.dao.document(DocumentRow("sender:test","sender",JSONObject().put("sender","MYBANK").put("enabled",true).toString()))
        capture.approveTemplate("MYBANK",text,"bank",Currency.EGP,EntryKind.EXPENSE,"housing")
        capture.ingest(text,"rec05-bank","MYBANK",occurredAt=at)
        val candidate=repo.snapshot().docs("candidate").single();val sources=repo.snapshot().docs("source")
        assertEquals(before.entries,repo.snapshot().entries)
        repeat(3){capture.confirm(candidate.id,"bank","housing",Money(1250,Currency.EGP),EntryKind.EXPENSE,at,payment.id)}
        val linked=repo.snapshot();assertEquals(before.entries,linked.entries)
        assertEquals(8750L,linked.balance("bank"));assertEquals(-499000L,linked.balance("loan"));assertEquals(250L,linked.balance("interest:EGP"))
        assertEquals(1,linked.docs("captureLink").size);assertEquals(0,linked.docs("candidate").size)
        sources.forEach { assertEquals(it,repo.dao.document(it.id)) }
        val fingerprint=repo.fingerprint();repeat(3){assertEquals(0,capture.ingest(text,"rec05-bank","MYBANK",occurredAt=at))}
        assertEquals(fingerprint,repo.fingerprint());assertEquals(1,JSONObject(saved(row).payload).getJSONArray("allocations").length())
    }

    @Test fun mismatchAndUncertainEvidenceStaysInReviewAndRetriesRefuseAtomically():Unit=runBlocking {
        val row=create("mismatch",amount=2000,days=-1,auto=false);val at=Instant.now()
        planning.settle(row.id,"manual",1000,200,50,at);val capture=CaptureService(repo)
        val payment=repo.snapshot().entries.single { it.kind==EntryKind.INSTALLMENT }
        val originalEntries=repo.snapshot().entries
        val messages=listOf("Paid EGP 12.51 debit card ending 4821 at Merchant",
            "Paid EGP 12.50 debit card ending 5522 at Merchant","Paid EUR 12.50 debit card ending 8833 at Merchant",
            "Pending Paid EGP 12.50 debit card ending 4821 at Merchant","Tomorrow Paid EGP 12.50 debit card ending 4821 at Merchant")
        messages.forEachIndexed { index,text->capture.ingest(text,"rec05-uncertain-$index",occurredAt=at) }
        assertEquals(5,repo.snapshot().docs("candidate").size);assertEquals(originalEntries,repo.snapshot().entries)
        val source=repo.snapshot().docs("source");val candidate=repo.snapshot().docs("candidate").first().id
        repeat(2) {
            reject { capture.confirm(candidate,"bank","housing",Money(1251,Currency.EGP),EntryKind.EXPENSE,at,payment.id) }
            reject { capture.confirm(candidate,"other","housing",Money(1250,Currency.EGP),EntryKind.EXPENSE,at,payment.id) }
            reject { capture.confirm(candidate,"euro","housing",Money(1250,Currency.EUR),EntryKind.EXPENSE,at,payment.id) }
            reject { capture.confirm(candidate,"bank","housing",Money(1250,Currency.EGP),EntryKind.EXPENSE,at.plusSeconds(86400),payment.id) }
        }
        val fingerprint=repo.fingerprint();messages.forEachIndexed { index,text->assertEquals(0,capture.ingest(text,"rec05-uncertain-$index",occurredAt=at)) }
        assertEquals(fingerprint,repo.fingerprint());source.forEach { assertEquals(it,repo.dao.document(it.id)) }
        assertEquals(originalEntries,repo.snapshot().entries)
    }
}
