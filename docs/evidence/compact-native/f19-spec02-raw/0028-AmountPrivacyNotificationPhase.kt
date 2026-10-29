package com.saldovault.app

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.service.notification.StatusBarNotification
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.*
import com.saldovault.app.data.*
import com.saldovault.app.integration.DueWorker
import com.saldovault.app.integration.PlanningService
import com.saldovault.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

/** Real DueWorker notifications, with no installment settlement or ledger writes. */
class AmountPrivacyNotificationPhase {
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val manager get()=context.getSystemService(NotificationManager::class.java)
    private val amount=123456789L

    private fun document(row:DocumentRow)=JSONObject().put("id",row.id).put("kind",row.kind)
        .put("payload",row.payload).put("updatedAt",row.updatedAt)

    /** Includes raw posting identities and every document, even nonportable device/audio rows. */
    private suspend fun rawWallet():JSONObject=repo.db.withTransaction {
        JSONObject().put("fingerprint",repo.fingerprint())
            .put("accounts",JSONArray(repo.dao.accounts().sortedBy { it.id }.map { a->JSONObject()
                .put("id",a.id).put("name",a.name).put("currency",a.currency).put("type",a.type).put("archived",a.archived) }))
            .put("entries",JSONArray(repo.dao.entries().sortedBy { it.entry.id }.map { e->JSONObject()
                .put("journal",JsonCodec.entry(e.domain()))
                .put("rawPostings",JSONArray(e.postings.sortedBy { it.id }.map { p->JSONObject()
                    .put("id",p.id).put("entryId",p.entryId).put("accountId",p.accountId)
                    .put("signedMinor",p.signedMinor).put("currency",p.currency).put("categoryId",p.categoryId?:JSONObject.NULL) })) }))
            .put("documents",JSONArray(repo.dao.documents().sortedBy { it.id }.map(::document)))
    }

    /** A killed test must leave authentic, fsynced preimages rather than just a finally promise. */
    private fun persist(file:File,value:JSONObject) {
        check(!file.exists()) { "Never overwrite evidence: ${file.name}" }
        val text=value.toString(2)
        FileOutputStream(file).use { stream->stream.write(text.toByteArray(Charsets.UTF_8));stream.fd.sync() }
        check(file.readText(Charsets.UTF_8)==text)
    }

    private fun notification(row:StatusBarNotification)=JSONObject().put("key",row.key).put("id",row.id)
        .put("tag",row.tag?:JSONObject.NULL).put("postTime",row.postTime).put("package",row.packageName)
        .put("channel",row.notification.channelId).put("visibility",row.notification.visibility)
        .put("title",row.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?:JSONObject.NULL)
        .put("body",row.notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?:JSONObject.NULL)
        .put("extras",row.notification.extras.toString()).put("ticker",row.notification.tickerText?.toString()?:JSONObject.NULL)
        .put("publicVersionExtras",row.notification.publicVersion?.extras?.toString()?:JSONObject.NULL)

    private fun notifications(excluding:Int?=null)=JSONArray(manager.activeNotifications
        .filter { excluding==null||it.id!=excluding||it.tag!=null }.sortedBy { it.key }.map { row->
            // Bundle.toString may contain parcel-object identities; compare stable public fields.
            notification(row).apply { remove("extras");remove("publicVersionExtras") }
        }).toString()

    @android.annotation.SuppressLint("RestrictedApi")
    private suspend fun work():ListenableWorker.Result {
        val work=WorkManager.getInstance(context) as androidx.work.impl.WorkManagerImpl
        val params=WorkerParameters(UUID.randomUUID(),Data.EMPTY,emptyList(),WorkerParameters.RuntimeExtras(),0,0,
            work.configuration.executor,Dispatchers.Default,work.workTaskExecutor,work.configuration.workerFactory,
            ProgressUpdater { _,_,_->error("Unexpected progress") },ForegroundUpdater { _,_,_->error("Unexpected foreground") })
        return DueWorker(context.applicationContext,params).doWork()
    }

    @Test fun actualDueNotificationsNeverExposePrivateAmounts():Unit=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE!=0)
        if(Build.VERSION.SDK_INT>=33)assertEquals("Root must grant notifications before this test",PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS))
        assertTrue(manager.areNotificationsEnabled())
        manager.getNotificationChannel("finance")?.let { assertNotEquals(NotificationManager.IMPORTANCE_NONE,it.importance) }
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        require(Regex("[a-z0-9-]{1,24}").matches(label))
        val folder=File(context.filesDir,"qa-amount-privacy-notifications/$label")
        check(!folder.exists()&&folder.mkdirs()) { "Use a new label; retain failed and partial runs" }

        val original=repo.db.withTransaction { rawWallet() }
        val before=original.getString("fingerprint")
        val state=repo.snapshot();val bank=state.userAccounts().single()
        assertEquals("Compact bank",bank.name);assertEquals("EGP",bank.currency);assertEquals("ASSET",bank.type)
        assertEquals(2,state.entries.size);assertEquals(8750L,state.balance(bank.id))
        val opening=state.entries.single { it.kind==EntryKind.OPENING }
        val expense=state.entries.single { it.kind==EntryKind.EXPENSE }
        assertEquals(listOf(Posting(bank.id,10000,Currency.EGP),Posting("equity:EGP",-10000,Currency.EGP)).sortedBy { it.accountId },opening.postings.sortedBy { it.accountId })
        assertEquals(listOf(Posting(bank.id,-1250,Currency.EGP),Posting("food:EGP",1250,Currency.EGP,"food:EGP")).sortedBy { it.accountId },expense.postings.sortedBy { it.accountId })
        assertTrue(state.accounts.any { it.id=="food:EGP"&&it.type=="EXPENSE" })
        for(kind in listOf("recurring","occurrence","cursor","notice","voice","voicechunk"))assertTrue("Requires empty $kind fixture",state.docs(kind).isEmpty())
        val voice=File(context.noBackupFilesDir,"voice")
        assertTrue("Original audio must be absent",!voice.exists()||voice.walkTopDown().none { it.isFile })
        val appearance=listOf("setting:language","setting:hideAmounts").associateWith { id->state.documents.singleOrNull { it.id==id } }
        val uuid=UUID.randomUUID().toString();check(UUID.fromString(uuid).toString()==uuid)
        val yesterday=LocalDate.now(state.homeZone()).minusDays(1);val time=LocalTime.of(9,0)
        val occurrence="$uuid:$yesterday:$time";val cursor="cursor:$uuid";val notice="notice:$occurrence:overdue"
        val owned=setOf(uuid,cursor,occurrence,notice);val notificationId=notice.hashCode()
        assertTrue(state.documents.none { it.id in owned })
        assertTrue(manager.activeNotifications.none { it.id==notificationId&&it.tag==null })
        val originalNotifications=notifications()
        val privateName="Private installment 123456789 $uuid"
        original.put("ownedRule",uuid).put("ownedOccurrence",occurrence).put("ownedNotice",notice)
            .put("ownedNotificationId",notificationId).put("privateName",privateName)
            .put("notificationPreimage",JSONArray(originalNotifications))
            .put("financeChannelExisted",manager.getNotificationChannel("finance")!=null)
            .put("permissionPregranted",true).put("audioFilesAbsent",true)
        persist(File(folder,"preimage.json"),original)
        // Recheck after the durable preimage and before the first application mutation.
        assertEquals(before,repo.fingerprint())
        val observations=JSONArray();var failure:Throwable?=null
        try {
            PlanningService(repo).create(privateName,bank.id,"food",amount,
                Recurrence(uuid,yesterday,time,state.homeZone(),unit=RepeatUnit.DAYS,end=yesterday),lead=0,auto=false)
            val planned=repo.snapshot()
            assertEquals(1,planned.docs("occurrence").size)
            validateOwned(requireNotNull(repo.dao.document(uuid)),uuid,occurrence,bank.id,privateName)
            validateOwned(requireNotNull(repo.dao.document(occurrence)),uuid,occurrence,bank.id,privateName)
            assertEquals(state.entries,planned.entries);assertEquals(8750L,planned.balance(bank.id))
            for(language in listOf("en","ar"))for(hidden in listOf(false,true)) {
                val mode="$language-$hidden"
                repo.setting("language",language);repo.setting("hideAmounts",hidden.toString())
                assertNull(repo.dao.document(notice))
                val result=work()
                assertEquals(ListenableWorker.Result.success(),result)
                val row=requireNotNull(repo.dao.document(notice))
                validateOwned(row,uuid,occurrence,bank.id,privateName)
                assertEquals(Math.subtractExact(amount,8750L),JSONObject(row.payload).getLong("shortfallMinor"))
                val active=withTimeout(5000) {
                    while(manager.activeNotifications.none { it.id==notificationId&&it.tag==null })delay(50)
                    manager.activeNotifications.single { it.id==notificationId&&it.tag==null }
                }
                // Save the real payload before assertions, so a red run retains the leak itself.
                val actual=notification(active).put("language",language).put("hideAmounts",hidden)
                    .put("workerResult",result.toString()).put("notice",document(row))
                persist(File(folder,"$mode-payload.json"),actual)
                assertEquals(context.packageName,active.packageName)
                assertEquals("finance",active.notification.channelId)
                assertEquals(Notification.VISIBILITY_PRIVATE,active.notification.visibility)
                val expectedTitle=if(language=="ar")"مراجعة قسط مستحق"else"Installment needs attention"
                val expectedBody=if(language=="ar")"افتح سالدوفولت لمراجعة الرصيد والسداد"else"Open SaldoVault to review funding and actual payment"
                assertEquals(expectedTitle,active.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
                assertEquals(expectedBody,active.notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
                val exposed=Digits.normalize(active.notification.extras.toString()+active.notification.tickerText?.toString().orEmpty()+active.notification.publicVersion?.extras.toString())
                for(secret in listOf("123456789","1234567.89","1,234,567.89",privateName,bank.name,uuid,"transcript"))assertFalse("Private notification payload: $secret",exposed.contains(secret,ignoreCase=true))
                assertEquals(originalNotifications,notifications(notificationId))
                val afterWork=repo.snapshot()
                assertEquals(state.accounts,afterWork.accounts);assertEquals(state.entries,afterWork.entries)
                assertEquals(state.documents.filter { it.id !in appearance.keys }.sortedBy { it.id },afterWork.documents.filter { it.id !in appearance.keys&&it.id !in owned }.sortedBy { it.id })
                assertEquals(8750L,afterWork.balance(bank.id))
                captureDrawer(folder,mode,actual)
                observations.put(actual)
                repo.db.withTransaction {
                    validateOwned(requireNotNull(repo.dao.document(notice)),uuid,occurrence,bank.id,privateName)
                    repo.dao.deleteDocument(notice)
                }
                manager.cancel(notificationId)
                withTimeout(5000) { while(manager.activeNotifications.any { it.id==notificationId&&it.tag==null })delay(50) }
            }
        }catch(t:Throwable) { failure=t;throw t }
        finally {
            try {
                try {
                    persist(File(folder,"observations.json"),JSONObject().put("completedModes",observations.length()).put("modes",observations)
                        .put("status",if(failure==null)"assertions-passed-cleanup-pending"else"failed")
                        .put("failure",failure?.stackTraceToString()?:JSONObject.NULL))
                }catch(evidence:Throwable) {
                    // An evidence I/O error must not bypass restoration.
                    if(failure!=null)failure.addSuppressed(evidence)else failure=evidence
                }
                // Collision guards were checked before creation; only these UUID-owned rows qualify.
                val invalidOwned=mutableListOf<Throwable>()
                repo.db.withTransaction {
                    owned.mapNotNull { repo.dao.document(it) }.forEach { row->
                        try { validateOwned(row,uuid,occurrence,bank.id,privateName);repo.dao.deleteDocument(row.id) }
                        catch(invalid:Throwable) { invalidOwned.add(invalid) }
                    }
                    appearance.forEach { (id,row)->if(row==null)repo.dao.deleteDocument(id)else repo.dao.document(row) }
                }
                manager.cancel(notificationId)
                withTimeout(5000) { while(manager.activeNotifications.any { it.id==notificationId&&it.tag==null })delay(50) }
                val final=rawWallet();val after=final.getString("fingerprint")
                val rawUnchanged=listOf("accounts","entries","documents").all { original.getJSONArray(it).toString()==final.getJSONArray(it).toString() }
                val notificationsUnchanged=originalNotifications==notifications()
                val audioStillAbsent=!voice.exists()||voice.walkTopDown().none { it.isFile }
                persist(File(folder,"after.json"),final)
                persist(File(folder,"guard.json"),JSONObject().put("before",before).put("after",after)
                    .put("walletUnchanged",before==after&&rawUnchanged).put("rawRowsUnchanged",rawUnchanged).put("completedModes",observations.length())
                    .put("unrelatedNotificationsUnchanged",notificationsUnchanged)
                    .put("audioFilesStillAbsent",audioStillAbsent)
                    .put("financeChannelExistedBefore",original.getBoolean("financeChannelExisted"))
                    .put("financeChannelExistsAfter",manager.getNotificationChannel("finance")!=null)
                    .put("status",if(failure==null&&invalidOwned.isEmpty()&&observations.length()==4&&before==after&&rawUnchanged&&notificationsUnchanged&&audioStillAbsent)"passed"else"failed"))
                assertTrue("Unowned or altered rows retained for inspection: $invalidOwned",invalidOwned.isEmpty())
                assertEquals(original.getJSONArray("accounts").toString(),final.getJSONArray("accounts").toString())
                assertEquals(original.getJSONArray("entries").toString(),final.getJSONArray("entries").toString())
                assertEquals(original.getJSONArray("documents").toString(),final.getJSONArray("documents").toString())
                assertEquals(before,after);assertEquals(originalNotifications,notifications())
                assertTrue("No audio files may appear during this notification-only test",audioStillAbsent)
            }catch(cleanup:Throwable) {
                runCatching { persist(File(folder,"cleanup-failure.json"),JSONObject().put("failure",cleanup.stackTraceToString()).put("originalFailure",failure?.stackTraceToString()?:JSONObject.NULL)) }
                    .exceptionOrNull()?.let(cleanup::addSuppressed)
                if(failure!=null)failure?.addSuppressed(cleanup)else throw cleanup
            }
            failure?.let { throw it }
        }
    }

    private fun validateOwned(row:DocumentRow,rule:String,occurrence:String,account:String,name:String) {
        check(UUID.fromString(rule).toString()==rule)
        when(row.id) {
            rule-> { check(row.kind=="recurring");val j=JSONObject(row.payload)
                check(j.getString("name")==name&&j.getString("account")==account&&j.getLong("minor")==amount&&!j.getBoolean("auto")) }
            "cursor:$rule"-> { check(row.kind=="cursor");LocalDate.parse(row.payload) }
            occurrence-> { check(row.kind=="occurrence");val j=JSONObject(row.payload)
                check(j.getString("rule")==rule&&j.getString("name")==name&&j.getString("account")==account&&j.getLong("expectedMinor")==amount&&j.getJSONArray("allocations").length()==0) }
            "notice:$occurrence:overdue"-> { check(row.kind=="notice");val j=JSONObject(row.payload)
                check(j.getString("occurrence")==occurrence&&j.getString("stage")=="overdue"&&j.getLong("shortfallMinor")==amount-8750L) }
            else->error("Refuse to delete an unowned row: ${row.id}")
        }
    }

    private fun captureDrawer(folder:File,mode:String,receipt:JSONObject) {
        var opened=false
        try {
            opened=instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            receipt.put("drawerOpened",opened)
            if(opened) {
                instrumentation.uiAutomation.waitForIdle(500,5000)
                val image=instrumentation.uiAutomation.takeScreenshot()
                receipt.put("drawerScreenshotAvailable",image!=null)
                if(image!=null)try { FileOutputStream(File(folder,"$mode-drawer.png")).use { stream->
                    check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,stream));stream.fd.sync()
                } }finally { image.recycle() }
            }
        }finally {
            if(opened)check(instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
        }
    }
}
