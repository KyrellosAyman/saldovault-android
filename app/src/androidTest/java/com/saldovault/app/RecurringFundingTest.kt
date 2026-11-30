package com.saldovault.app

import android.Manifest
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.core.app.ActivityScenario
import androidx.work.*
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.core.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TestName
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.time.*
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.LinkedBlockingQueue
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.security.SecureRandom

/** The host owns the empty synthetic AVD and restores its notification permission after this class. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class RecurringFundingTest {
    @get:Rule val testName=TestName()
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val context=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val manager get()=context.getSystemService(NotificationManager::class.java)
    private lateinit var original:VaultState
    private lateinit var fingerprint:String
    private var fixtureOwned=false
    private val ownedNoticeIds=mutableSetOf<String>()
    private val checkpoint get()=File(context.filesDir,"qa-rec03-preimage.json")
    private val today=LocalDate.now(ZoneId.of("Africa/Cairo"))

    @Before fun setup()=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        withTimeout(20000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        val work=WorkManager.getInstance(context)
        for(key in listOf("financial-due-check","financial-due-refresh"))work.cancelUniqueWork(key).result.get(10,TimeUnit.SECONDS)
        original=repo.snapshot()
        check(original.entries.isEmpty()&&original.accounts.none { it.type in setOf("ASSET","LIABILITY") }&&original.docs("occurrence").isEmpty()) { "Requires the dedicated empty synthetic wallet" }
        check(!checkpoint.exists()) { "Recover the preceding test's durable preimage before retrying" }
        fingerprint=repo.fingerprint()
        checkpoint.writeText(JSONObject().put("fingerprint",fingerprint).put("wallet",JSONObject(String(repo.exportJson(),Charsets.UTF_8)))
            .put("devices",JSONArray(original.documents.filter { it.kind=="device" }.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt) })).toString())
        fixtureOwned=true
        repo.createAccount("Funding bank",Currency.EGP,AccountType.ASSET,10000,PaymentMethod.DEBIT,"4821","funding-bank")
        repo.createAccount("Other bank",Currency.EGP,AccountType.ASSET,1000000,PaymentMethod.DEBIT,null,"funding-other")
        repo.createAccount("Euro bank",Currency.EUR,AccountType.ASSET,1000000,PaymentMethod.DEBIT,null,"funding-euro")
        repo.createAccount("Funding loan",Currency.EGP,AccountType.LIABILITY,-500000,PaymentMethod.CREDIT,null,"funding-loan")
    }
    @After fun restore()=runBlocking {
        if(!fixtureOwned)return@runBlocking
        val noticeIds=repo.snapshot().docs("notice").map { it.id }
        val work=WorkManager.getInstance(context)
        for(key in listOf("financial-due-check","financial-due-refresh"))work.cancelUniqueWork(key).result.get(10,TimeUnit.SECONDS)
        repo.db.withTransaction {
            repo.dao.clearPostings();repo.dao.clearEntries();repo.dao.clearAccounts();repo.dao.clearDocuments()
            original.accounts.forEach { repo.dao.account(it) }
            original.documents.forEach { repo.dao.document(it) }
        }
        (noticeIds+ownedNoticeIds).forEach { manager.cancel(it,0);manager.cancel(it.hashCode()) }
        assertEquals("The complete original wallet was not restored",fingerprint,repo.fingerprint())
        File(context.filesDir,"qa-rec03-${testName.methodName}-wallet.json").writeText(JSONObject().put("before",fingerprint).put("after",repo.fingerprint()).put("exactWalletRestored",true).toString())
        assertTrue(checkpoint.delete())
        VaultJobs.install(context)
    }
    private suspend fun bill(id:String,amount:Long,account:String="funding-bank",days:Long=3):DocumentRow {
        PlanningService(repo).create(id,account,"housing",amount,Recurrence(id,today.plusDays(days),LocalTime.NOON,maxCount=1),auto=false,loanAccount=if(account=="funding-bank")"funding-loan"else null)
        return repo.snapshot().docs("occurrence").single { JSONObject(it.payload).getString("rule")==id }.also {
            ownedNoticeIds+="notice:${it.id}:warning";ownedNoticeIds+="notice:${it.id}:overdue"
        }
    }
    @android.annotation.SuppressLint("RestrictedApi")
    private suspend fun worker() {
        val work=WorkManager.getInstance(context) as androidx.work.impl.WorkManagerImpl
        val params=WorkerParameters(UUID.randomUUID(),Data.EMPTY,emptyList(),WorkerParameters.RuntimeExtras(),0,0,work.configuration.executor,Dispatchers.Default,work.workTaskExecutor,work.configuration.workerFactory,ProgressUpdater { _,_,_->error("Unexpected progress") },ForegroundUpdater { _,_,_->error("Unexpected foreground") })
        assertEquals(ListenableWorker.Result.success(),DueWorker(context.applicationContext,params).doWork())
    }
    private suspend fun notice(row:DocumentRow)=repo.dao.document("notice:${row.id}:warning")?.let { JSONObject(it.payload) }

    @Test fun aSameInstantObligationsDeductByIdentityAndDoNotBorrowOtherBalances()=runBlocking {
        assertEquals(PackageManager.PERMISSION_DENIED,context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS))
        val first=bill("funding-a",7000);val second=bill("funding-b",7000)
        bill("funding-other-rule",900000,"funding-other");bill("funding-euro-rule",900000,"funding-euro")
        val entries=repo.snapshot().entries
        repeat(2){worker()}
        assertNull(notice(first))
        val warning=notice(second);assertNotNull("Equal-time prior commitments were ignored",warning)
        assertEquals(4000L,warning!!.getLong("shortfallMinor"))
        assertEquals(entries,repo.snapshot().entries)
        assertEquals(10000L,repo.snapshot().balance("funding-bank"))
    }

    @Test fun futurePostingsDoNotFundAWarningBeforeTheirTimestamp()=runBlocking {
        val row=bill("funding-as-of",20000)
        val now=Instant.now()
        val future=now.plusSeconds(3600)
        repo.postPayment("funding-bank","income",15000,EntryKind.INCOME,"Synthetic future deposit",future,"future-funding-test")
        val planning=PlanningService(repo)
        planning.checkFunding(context,now)
        assertEquals(10000L,notice(row)!!.getLong("shortfallMinor"))
        planning.checkFunding(context,future)
        assertTrue(notice(row)!!.getBoolean("resolved"))
        assertEquals(25000L,repo.snapshot().balance("funding-bank"))
    }

    @Test fun bWarningRefreshesAfterBalancePartialPaymentAndReconciliation()=runBlocking {
        assertEquals(PackageManager.PERMISSION_DENIED,context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS))
        val row=bill("funding-refresh",20000)
        worker();assertEquals(10000L,notice(row)!!.getLong("shortfallMinor"))
        repo.postPayment("funding-bank","food",1000,EntryKind.EXPENSE,"Synthetic meal",Instant.now(),"funding-meal")
        worker();assertEquals("Warning retained the old balance",11000L,notice(row)!!.getLong("shortfallMinor"))
        PlanningService(repo).settle(row.id,"funding-partial",2000,500,0,Instant.now())
        worker();assertEquals(11500L,notice(row)!!.getLong("shortfallMinor"))
        assertEquals(18000L,PlanCodec.installment(row.id,JSONObject(repo.dao.document(row.id)!!.payload)).remaining())
        repo.reconcile("funding-bank",30000,"Synthetic funded balance")
        worker();assertTrue("Funded warning remained unresolved",notice(row)!!.getBoolean("resolved"))
        assertEquals(0L,notice(row)!!.getLong("shortfallMinor"))
        assertEquals(0,manager.activeNotifications.count { it.tag=="notice:${row.id}:warning"&&it.id==0 })
    }

    @Test fun cPermissionGrantDeliversOnceAndResolvedWarningsDoNotRepeat()=runBlocking {
        assertEquals(PackageManager.PERMISSION_DENIED,context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS))
        val row=bill("funding-notify",20000);val key="notice:${row.id}:warning"
        worker();assertFalse(notice(row)!!.optBoolean("notified",false))
        assertEquals(0,manager.activeNotifications.count { it.tag==key&&it.id==0 })
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName,Manifest.permission.POST_NOTIFICATIONS)
        worker()
        assertEquals("Permission refusal permanently consumed the warning",1,manager.activeNotifications.count { it.tag==key&&it.id==0 })
        assertTrue(notice(row)!!.getBoolean("notified"))
        val posted=manager.activeNotifications.single { it.tag==key&&it.id==0 }.postTime
        repeat(2){worker()}
        assertEquals(posted,manager.activeNotifications.single { it.tag==key&&it.id==0 }.postTime)
        repo.reconcile("funding-bank",30000,"Synthetic funded balance");worker()
        assertEquals(0,manager.activeNotifications.count { it.tag==key&&it.id==0 })
        assertTrue(notice(row)!!.getBoolean("resolved"))
        repo.reconcile("funding-bank",10000,"Synthetic shortfall returns");worker()
        assertEquals("A previously delivered stage was sent again",0,manager.activeNotifications.count { it.tag==key&&it.id==0 })
        assertFalse(notice(row)!!.getBoolean("resolved"))
    }
    @Test fun dCaptureAndReconciliationAutomaticallyRefreshWarningsAfterCommit()=runBlocking {
        val row=bill("funding-automatic",20000)
        suspend fun await(message:String,predicate:(JSONObject?)->Boolean) {
            withTimeout(15000){while(!predicate(notice(row)))delay(50)}
            assertTrue(message,predicate(notice(row)))
        }
        await("Schedule save did not trigger a warning"){it?.optLong("shortfallMinor")==10000L}
        val capture=CaptureService(repo)
        val text="Paid EGP 10 with debit card ending 4821 at Merchant"
        repo.dao.document(DocumentRow("sender:funding-test","sender",JSONObject().put("sender","FUNDINGBANK").put("enabled",true).toString()))
        capture.approveTemplate("FUNDINGBANK",text,"funding-bank",Currency.EGP,EntryKind.EXPENSE,"food")
        capture.ingest(text,"rec03-automatic-sms","FUNDINGBANK",occurredAt=Instant.now())
        assertEquals(9000L,repo.snapshot().balance("funding-bank"))
        await("Automatic capture did not refresh the funding warning"){it?.optLong("shortfallMinor")==11000L}
        val entries=repo.snapshot().entries
        capture.ingest(text,"rec03-automatic-sms","FUNDINGBANK",occurredAt=Instant.now())
        assertEquals(entries,repo.snapshot().entries)
        repo.reconcile("funding-bank",30000,"Synthetic automatic funding")
        await("Reconciliation did not automatically resolve the warning"){it?.optBoolean("resolved")==true}
        assertEquals(0L,notice(row)!!.getLong("shortfallMinor"))
        assertEquals(0,manager.activeNotifications.count { it.tag=="notice:${row.id}:warning"&&it.id==0 })
    }
    @Test fun eNotifiedFutureSlotRemovedByEditIsCancelledWithResolvedAudit()=runBlocking {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName,Manifest.permission.POST_NOTIFICATIONS)
        val row=bill("funding-edited",20000);val key="notice:${row.id}:warning"
        worker();assertEquals(1,manager.activeNotifications.count { it.tag==key&&it.id==0 })
        val entries=repo.snapshot().entries
        PlanningService(repo).create("funding-edited","funding-bank","housing",20000,
            Recurrence("funding-edited",today.plusDays(4),LocalTime.NOON,maxCount=1),auto=false,loanAccount="funding-loan")
        worker()
        assertNull(repo.dao.document(row.id))
        assertEquals("Removed future slot left an orphaned Android warning",0,manager.activeNotifications.count { it.tag==key&&it.id==0 })
        assertTrue("Resolved warning audit was discarded",notice(row)!!.getBoolean("resolved"))
        assertEquals(0L,notice(row)!!.getLong("shortfallMinor"))
        assertEquals(entries,repo.snapshot().entries)
    }
    @Test fun fHashCollidingOccurrenceKeysKeepIndependentWarnings()=runBlocking {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName,Manifest.permission.POST_NOTIFICATIONS)
        val first=bill("Aa",20000);val second=bill("BB",20000)
        val firstKey="notice:${first.id}:warning";val secondKey="notice:${second.id}:warning";val keys=setOf(firstKey,secondKey)
        assertEquals(firstKey.hashCode(),secondKey.hashCode())
        worker()
        val active=manager.activeNotifications.filter { it.tag in keys||it.id==firstKey.hashCode() }
        assertEquals("Distinct occurrence warnings overwrote one another",2,active.size)
        assertEquals(keys,active.map { it.tag }.toSet())
        val times=active.associate { it.tag to it.postTime };repeat(2){worker()}
        assertEquals(times,manager.activeNotifications.filter { it.tag in keys }.associate { it.tag to it.postTime })
        repo.reconcile("funding-bank",25000,"Synthetic collision funding");worker()
        val remaining=manager.activeNotifications.filter { it.tag in keys||it.id==firstKey.hashCode() }
        assertEquals(1,remaining.size);assertEquals(secondKey,remaining.single().tag)
        assertTrue(notice(first)!!.getBoolean("resolved"));assertFalse(notice(second)!!.getBoolean("resolved"))
        assertEquals(15000L,notice(second)!!.getLong("shortfallMinor"))
    }
    @Test fun gLegacyHashCollisionMigratesBothWarningsSilentlyWithoutRepeatingDelivery()=runBlocking {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName,Manifest.permission.POST_NOTIFICATIONS)
        val first=bill("Aa",20000);val second=bill("BB",20000)
        val firstKey="notice:${first.id}:warning";val secondKey="notice:${second.id}:warning";val keys=setOf(firstKey,secondKey)
        assertEquals(firstKey.hashCode(),secondKey.hashCode());worker()
        assertTrue(notice(first)!!.getBoolean("notified"));assertTrue(notice(second)!!.getBoolean("notified"))
        keys.forEach { manager.cancel(it,0) };manager.cancel(firstKey.hashCode())
        manager.notify(firstKey.hashCode(),androidx.core.app.NotificationCompat.Builder(context,"finance").setSmallIcon(R.drawable.ic_vault).setContentTitle("Legacy synthetic warning").setContentText("Synthetic legacy collision").build())
        worker()
        val migrated=manager.activeNotifications.filter { it.tag in keys }
        assertEquals("Legacy collision did not migrate every delivered warning",2,migrated.size)
        assertFalse(manager.activeNotifications.any { it.tag==null&&it.id==firstKey.hashCode() })
        assertTrue(migrated.joinToString { "id=${it.id},group=${it.notification.group},flags=${it.notification.flags},alert=${it.notification.groupAlertBehavior},sound=${it.notification.sound},vibrate=${it.notification.vibrate?.contentToString()},defaults=${it.notification.defaults}" },migrated.all { it.id==0&&it.notification.sound==null&&it.notification.vibrate==null&&it.notification.defaults and (android.app.Notification.DEFAULT_SOUND or android.app.Notification.DEFAULT_VIBRATE)==0&&it.notification.groupAlertBehavior==android.app.Notification.GROUP_ALERT_SUMMARY&&it.notification.flags and android.app.Notification.FLAG_ONLY_ALERT_ONCE!=0 })
        assertTrue(notice(first)!!.getBoolean("notified"));assertTrue(notice(second)!!.getBoolean("notified"))
        val times=migrated.associate { it.tag to it.postTime };repeat(2){worker()}
        assertEquals(times,manager.activeNotifications.filter { it.tag in keys }.associate { it.tag to it.postTime })
    }
}

@RunWith(AndroidJUnit4::class)
class RecurringFundingCalculationTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName="funding-${UUID.randomUUID()}.db"
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private val today=LocalDate.now(ZoneId.of("Africa/Cairo"))
    @Before fun setup()=runBlocking {
        System.loadLibrary("sqlcipher")
        db=Room.databaseBuilder(context,VaultDatabase::class.java,databaseName)
            .openHelperFactory(SupportOpenHelperFactory(ByteArray(32).also(SecureRandom()::nextBytes))).build()
        repo=VaultRepository(db);repo.seed()
        repo.createAccount("Funding bank",Currency.EGP,AccountType.ASSET,10000,PaymentMethod.DEBIT,null,"bank")
        repo.createAccount("Other bank",Currency.EGP,AccountType.ASSET,1000000,PaymentMethod.DEBIT,null,"other")
        repo.createAccount("Euro bank",Currency.EUR,AccountType.ASSET,1000000,PaymentMethod.DEBIT,null,"euro")
        repo.createAccount("Mortgage",Currency.EGP,AccountType.LIABILITY,-500000,PaymentMethod.CREDIT,null,"loan")
    }
    @After fun cleanup(){db.close();assertTrue(context.deleteDatabase(databaseName))}
    private suspend fun bill(id:String,minor:Long,days:Long=3):DocumentRow {
        PlanningService(repo).create(id,"bank","housing",minor,Recurrence(id,today.plusDays(days),LocalTime.NOON,maxCount=1),auto=false,loanAccount="loan")
        return repo.snapshot().docs("occurrence").single { JSONObject(it.payload).getString("rule")==id }
    }
    @Test fun sharedFundingKeepsExactDueOrderAndPaidPrincipalOutOfCommitments()=runBlocking {
        val first=bill("a",7000);val second=bill("b",7000)
        var rows=PlanCodec.funding(repo.snapshot(),Instant.now())
        assertEquals(listOf(first.id,second.id),rows.map { it.row.id })
        assertEquals(listOf(0L,4000L),rows.map { it.shortfallMinor })
        PlanningService(repo).settle(first.id,"partial",3000,500,0,Instant.now())
        rows=PlanCodec.funding(repo.snapshot(),Instant.now())
        assertEquals(4000L,rows.first().installment.remaining());assertEquals(4500L,rows.last().shortfallMinor)
        PlanningService(repo).settle(first.id,"finish",4000,0,0,Instant.now())
        rows=PlanCodec.funding(repo.snapshot(),Instant.now())
        assertEquals(0L,rows.first().installment.remaining());assertEquals(0L,rows.first().shortfallMinor)
        assertEquals(4500L,rows.last().shortfallMinor)
        assertEquals(1000000L,repo.snapshot().balance("other"));assertEquals(1000000L,repo.snapshot().balance("euro"))
    }
    @Test fun sevenDayCalendarBoundaryAndOverdueRemainderAreExplicit()=runBlocking {
        val row=bill("boundary",20000,7)
        val installment=PlanCodec.installment(row.id,JSONObject(row.payload))
        val boundary=installment.dueAt.atZone(ZoneId.of("Africa/Cairo")).minusDays(7).toInstant()
        assertFalse(PlanCodec.funding(repo.snapshot(),boundary.minusMillis(1)).single().warningDue)
        assertTrue(PlanCodec.funding(repo.snapshot(),boundary).single().warningDue)
        PlanningService(repo).settle(row.id,"partial",1000,0,0,Instant.now())
        val entries=repo.snapshot().entries
        val current=PlanCodec.funding(repo.snapshot(),installment.dueAt.plusSeconds(1)).single()
        assertTrue(current.warningDue);assertEquals(19000L,current.installment.remaining())
        assertEquals(InstallmentStatus.PARTIAL,current.installment.status(installment.dueAt.plusSeconds(1)))
        assertEquals(entries,repo.snapshot().entries)
    }
    @Test fun overflowAndForeignAccountCurrencyFailWithoutChangingMoney()=runBlocking {
        val first=bill("overflow-a",Long.MAX_VALUE);bill("overflow-b",Long.MAX_VALUE)
        val before=repo.fingerprint()
        assertTrue(runCatching { PlanCodec.funding(repo.snapshot(),Instant.now()) }.exceptionOrNull() is ArithmeticException)
        assertEquals(before,repo.fingerprint())
        val invalid=first.copy(payload=JSONObject(first.payload).put("currency","EUR").toString())
        val s=repo.snapshot().copy(documents=listOf(invalid)+repo.snapshot().docs("recurring"))
        assertTrue(runCatching { PlanCodec.funding(s,Instant.now()) }.isFailure)
        assertEquals(before,repo.fingerprint())
    }
    @Test fun financialInvalidationsArriveAfterCommitAndNeverForRolledBackWrites()=runBlocking {
        val events=LinkedBlockingQueue<Boolean>()
        val hooked=VaultRepository(db){events.offer(true)}
        while(events.poll(200,TimeUnit.MILLISECONDS)!=null)Unit
        db.withTransaction {
            hooked.postPayment("bank","food",100,EntryKind.EXPENSE,"Committed fixture",Instant.now(),"committed")
            delay(200)
            assertNull("Financial callback observed an uncommitted operation",events.poll())
        }
        assertNotNull("Committed money did not trigger funding recheck",events.poll(10,TimeUnit.SECONDS))
        while(events.poll(200,TimeUnit.MILLISECONDS)!=null)Unit
        val before=repo.fingerprint()
        assertTrue(runCatching { db.withTransaction {
            hooked.postPayment("bank","food",100,EntryKind.EXPENSE,"Rolled back fixture",Instant.now(),"rolled-back")
            throw IllegalArgumentException("Synthetic rollback")
        } }.isFailure)
        assertNull("Rolled-back money triggered funding recheck",events.poll(500,TimeUnit.MILLISECONDS))
        assertEquals(before,repo.fingerprint())
        PlanningService(hooked).create("Trigger fixture","bank","housing",100,Recurrence("trigger",today.plusDays(3),maxCount=1),auto=false)
        assertNotNull("A saved schedule did not trigger funding recheck",events.poll(1,TimeUnit.SECONDS))
        val count=repo.snapshot().entries.size
        assertTrue(runCatching { PlanningService(hooked).create("Bad trigger","bank","missing",100,Recurrence("bad-trigger",today),auto=false) }.isFailure)
        assertNull(events.poll(200,TimeUnit.MILLISECONDS));assertEquals(count,repo.snapshot().entries.size)
        val now=Instant.now()
        val quote=FxSnapshot("funding-fx","fixture",now,now,null,mapOf(Currency.USD to java.math.BigDecimal.ONE,Currency.EUR to java.math.BigDecimal.ONE,Currency.EGP to java.math.BigDecimal("50")))
        hooked.saveFx(quote)
        assertNotNull("A saved FX snapshot did not trigger funding recheck",events.poll(1,TimeUnit.SECONDS))
        assertTrue(runCatching { hooked.saveFx(quote.copy(id="old-funding-fx",effectiveAt=now.minusSeconds(86400))) }.isFailure)
        assertNull("A rejected FX snapshot triggered funding recheck",events.poll(200,TimeUnit.MILLISECONDS))
    }
}

/** Real BillsPage with in-memory money; only its empty actual repository is synchronized. */
class RecurringFundingPresentationTest {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val context=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<ComponentActivity>
    private lateinit var original:String
    private lateinit var folder:File
    private var ar by mutableStateOf(false)
    private var dark by mutableStateOf(true)
    private var priorAutomationFlags:Int?=null
    @Before fun setup():Unit=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        withTimeout(20000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        check(repo.snapshot().docs("recurring").isEmpty()) { "Requires the owned empty application wallet" }
        original=repo.fingerprint()
        val label=InstrumentationRegistry.getArguments().getString("evaluationLabel")?:"funding-ui"
        require(Regex("[a-z0-9-]{1,32}").matches(label))
        folder=File(context.filesDir,"qa-rec03-ui/$label");check(!folder.exists());check(folder.mkdirs())
        priorAutomationFlags=instrumentation.uiAutomation.serviceInfo.flags
        instrumentation.uiAutomation.serviceInfo=instrumentation.uiAutomation.serviceInfo.apply {
            flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        val state=sample()
        scenario=ActivityScenario.launch(ComponentActivity::class.java)
        scenario.onActivity { activity->
            val model=ViewModelProvider(activity)[VaultModel::class.java]
            activity.setContent {
                CompositionLocalProvider(LocalArabic provides ar,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    MaterialTheme(colorScheme=vaultColorScheme(dark),typography=compactTypography(ar)) {
                        Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                                BillsPage(state,model,{}, {})
                            }
                        }
                    }
                }
            }
        }
    }
    @After fun close()=runBlocking {
        if(::scenario.isInitialized)scenario.close()
        priorAutomationFlags?.let { old->instrumentation.uiAutomation.serviceInfo=instrumentation.uiAutomation.serviceInfo.apply { flags=old } }
        if(::original.isInitialized) {
            val after=repo.fingerprint()
            if(::folder.isInitialized)File(folder,"wallet.json").writeText(JSONObject().put("before",original).put("after",after).put("exactWalletUnchanged",original==after).toString())
            assertEquals("Rendering funding changed the application wallet",original,after)
        }
    }
    private fun sample():VaultState {
        val accounts=listOf(AccountRow("bank","Bank","EGP","ASSET"),AccountRow("other","Other bank","EGP","ASSET"),AccountRow("euro","Euro bank","EUR","ASSET"),AccountRow("equity-egp","Equity EGP","EGP","EQUITY"),AccountRow("equity-eur","Equity EUR","EUR","EQUITY"))
        val at=Instant.now();val due=LocalDate.now(ZoneId.of("Africa/Cairo")).plusDays(3)
        val entries=listOf(JournalEntry("opening-egp","opening-egp",EntryKind.OPENING,at,"Synthetic EGP opening",listOf(Posting("bank",10000,Currency.EGP),Posting("other",1000000,Currency.EGP),Posting("equity-egp",-1010000,Currency.EGP))),JournalEntry("opening-eur","opening-eur",EntryKind.OPENING,at,"Synthetic EUR opening",listOf(Posting("euro",1000000,Currency.EUR),Posting("equity-eur",-1000000,Currency.EUR))))
        entries.forEach { it.validate(accounts.associate { row->row.id to row.domain() }) }
        val documents=listOf("a" to "Bill A","b" to "Bill B").flatMap { (id,name)->
            listOf(DocumentRow(id,"recurring",JSONObject().put("name",name).put("active",true).put("zone","Africa/Cairo").put("lead",7).toString()),
                DocumentRow("$id:$due:12:00","occurrence",JSONObject().put("rule",id).put("name",name).put("account","bank").put("currency","EGP").put("expectedMinor",7000).put("dueAt",due.atTime(12,0).atZone(ZoneId.of("Africa/Cairo")).toInstant().toEpochMilli()).put("localDate",due.toString()).put("allocations",JSONArray()).toString()))
        }
        return VaultState(accounts,entries,documents)
    }
    @Test fun exactSameTimeShortfallRendersInBothLanguagesAndThemes() {
        val result=JSONArray()
        for(language in listOf(false,true))for(theme in listOf(true,false)) {
            ui.runOnUiThread { ar=language;dark=theme };ui.waitForIdle()
            ui.onAllNodesWithText(if(language)"تسجيل السداد الفعلي"else"Record actual payment").onLast().performScrollTo()
            val expected=(if(language)"العجز بعد الالتزامات السابقة: "else"Funding shortfall after earlier commitments: ")+"\u206640 EGP\u2069"
            val present=ui.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty()
            ui.waitUntil(10000){instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString()==context.packageName}
            val foreground=instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString()
            assertEquals("An OS window obscures the funding component",context.packageName,foreground)
            val bitmap=requireNotNull(instrumentation.uiAutomation.takeScreenshot())
            try { File(folder,"${if(language)"ar"else"en"}-${if(theme)"dark"else"light"}.png").outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally{bitmap.recycle()}
            assertEquals(context.packageName,instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString())
            result.put(JSONObject().put("language",if(language)"ar"else"en").put("theme",if(theme)"dark"else"light").put("fontScale",context.resources.configuration.fontScale).put("shortfallMinor",4000).put("expectedLabel",expected).put("labelPresent",present).put("nativeForegroundPackage",foreground))
            File(folder,"modes.json").writeText(result.toString(2))
            ui.onNodeWithText(expected).performScrollTo().assertIsDisplayed()
        }
        assertEquals(4,result.length())
    }
}
