package com.saldovault.app

import android.Manifest
import android.app.NotificationManager
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.database.Cursor
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.core.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.time.*
import java.util.concurrent.TimeUnit

/** Ordered external OS-input phases on the dedicated empty AVD; never run the entire class. */
class RecurringJourneyPhase {
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val args get()=InstrumentationRegistry.getArguments()
    private val label get()=requireNotNull(args.getString("evaluationLabel")).also { require(Regex("[a-z0-9-]{1,60}").matches(it)) }
    private val folder get()=File(context.filesDir,"qa-f16-journey/$label")
    private val preimage get()=File(folder,"preimage.json")
    private val stateFile get()=File(folder,"state.json")
    private val bank get()="journey-bank:$label"
    private val loan get()="journey-loan:$label"
    private val title get()="F16 $label"
    private val changedTitle get()="F16 edited $label"
    private val settings=setOf("setting:language","setting:theme","setting:homeTimezone","setting:appLock","setting:privacyScreen")
    private val tables=linkedMapOf("accounts" to listOf("id","name","currency","type","archived"),
        "entries" to listOf("id","idempotencyKey","kind","occurredAt","note","fxId","evidenceId","reversesId"),
        "postings" to listOf("id","entryId","accountId","signedMinor","currency","categoryId"),
        "documents" to listOf("id","kind","payload","updatedAt"))

    private fun guard() {
        check(args.getString("f16Journey")=="true")
        check(Build.HARDWARE in setOf("ranchu","goldfish")&&context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val avd=ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("getprop ro.boot.qemu.avd_name"))
            .bufferedReader().use { it.readText().trim() }
        check(avd=="SaldoVault_Recurring_API36")
        for((key,value)in listOf("airplane_mode_on" to "1","wifi_on" to "0"))check(
            ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("settings get global $key"))
                .bufferedReader().use { it.readText().trim() }==value) { "Journey requires a settled offline scope" }
        listOf(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS)
            .forEach { check(context.checkSelfPermission(it)==PackageManager.PERMISSION_DENIED) }
    }
    private suspend fun quiet() {
        withTimeout(30000) {
            (context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }
            while(WorkManager.getInstance(context).getWorkInfosForUniqueWork("financial-due-refresh").get(5,TimeUnit.SECONDS)
                    .any { it.state in setOf(WorkInfo.State.ENQUEUED,WorkInfo.State.RUNNING) })delay(100)
        }
    }
    private fun durable(file:File,j:JSONObject) {
        check(file.parentFile!!.isDirectory)
        val temp=File(file.parentFile,file.name+".tmp");check(!temp.exists())
        FileOutputStream(temp).use { it.write(j.toString().toByteArray(Charsets.UTF_8));it.fd.sync() }
        Os.rename(temp.path,file.path)
        val directory=Os.open(file.parentFile!!.path,OsConstants.O_RDONLY,0)
        try { Os.fsync(directory) }finally { Os.close(directory) }
    }
    private fun raw():JSONObject {
        val result=JSONObject()
        for((table,columns)in tables) {
            val rows=JSONArray()
            repo.db.openHelper.readableDatabase.query("SELECT ${columns.joinToString(",")} FROM $table ORDER BY id").use { cursor->
                while(cursor.moveToNext()) {
                    val row=JSONObject()
                    columns.forEachIndexed { index,column->row.put(column,when(cursor.getType(index)) {
                        Cursor.FIELD_TYPE_NULL->JSONObject.NULL
                        Cursor.FIELD_TYPE_INTEGER->cursor.getLong(index)
                        Cursor.FIELD_TYPE_STRING->cursor.getString(index)
                        else->error("Unexpected raw Room value")
                    }) }
                    rows.put(row)
                }
            }
            result.put(table,rows)
        }
        return result
    }
    private fun digest(j:JSONObject)=MessageDigest.getInstance("SHA-256").digest(j.toString().toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
    private fun load()=JSONObject(preimage.readText()).also {
        check(it.getString("label")==label&&it.getString("fingerprint")==args.getString("expectedFingerprint")&&digest(it.getJSONObject("raw"))==it.getString("rawSha256"))
        check(it.getJSONObject("raw").getJSONArray("entries").length()==0&&it.getJSONObject("raw").getJSONArray("postings").length()==0)
    }
    private suspend fun saveStage(stage:String,extra:JSONObject=JSONObject()) {
        val old=if(stateFile.exists())JSONObject(stateFile.readText())else JSONObject()
        extra.keys().forEach { key->old.put(key,extra.get(key)) }
        val rows=repo.db.withTransaction { raw() }
        durable(stateFile,old.put("stage",stage).put("raw",rows).put("rawSha256",digest(rows)).put("fingerprint",repo.fingerprint()).put("pid",android.os.Process.myPid()))
        durable(File(folder,"$stage.json"),JSONObject().put("stage",stage).put("fingerprint",repo.fingerprint()).put("rawSha256",digest(rows)).put("pid",android.os.Process.myPid()))
    }
    private suspend fun audit(stage:String,block:suspend (JSONObject)->JSONObject) {
        guard();quiet();load()
        try { saveStage(stage,block(JSONObject(stateFile.readText()))) }
        catch(failure:Throwable) {
            val cleanup=runCatching { restoreOwned() }
            cleanup.exceptionOrNull()?.let(failure::addSuppressed)
            // Cleanup is committed before failure evidence or a final assertion is emitted.
            runCatching { durable(File(folder,"$stage-failure.json"),JSONObject().put("failure",failure.stackTraceToString()).put("restored",cleanup.isSuccess)) }
            throw failure
        }
    }
    private suspend fun rule()=repo.snapshot().docs("recurring").single().also { check(JSONObject(it.payload).getString("account")==bank) }
    private suspend fun occurrences()=repo.snapshot().docs("occurrence").sortedBy { JSONObject(it.payload).getLong("dueAt") }

    @Test fun prepare():Unit=runBlocking {
        guard();quiet();check(!preimage.exists());check(folder.mkdirs())
        val language=requireNotNull(args.getString("journeyLanguage"));check(language in setOf("en","ar"))
        val theme=requireNotNull(args.getString("journeyTheme"));check(theme in setOf("dark","light"))
        val expected=requireNotNull(args.getString("expectedFingerprint"));check(Regex("[a-f0-9]{64}").matches(expected))
        val before=repo.snapshot();check(before.userAccounts().isEmpty()&&before.entries.isEmpty())
        check(before.docs("recurring").isEmpty()&&before.docs("occurrence").isEmpty()&&repo.fingerprint()==expected)
        val rows=repo.db.withTransaction { raw() };check(rows.getJSONArray("postings").length()==0)
        durable(preimage,JSONObject().put("label",label).put("fingerprint",expected).put("raw",rows).put("rawSha256",digest(rows)))
        try {
            repo.db.withTransaction {
                repo.setting("language",language);repo.setting("theme",theme);repo.setting("homeTimezone","America/New_York")
                repo.setting("appLock","false");repo.setting("privacyScreen","false")
                repo.createAccount("F16 bank $label",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.DEBIT,"4821",bank)
                repo.createAccount("F16 loan $label",Currency.EGP,AccountType.LIABILITY,-500000,null,null,loan)
            }
            val capture=args.getString("captureOnly")=="true"
            val anchor=LocalDate.now(ZoneId.of("America/New_York")).let { if(capture)it.plusDays(3)else it.minusDays(1) }
            if(capture)PlanningService(repo).create(title,bank,"housing",10000,
                Recurrence("journey-preview:$label",anchor,LocalTime.of(0,1),ZoneId.of("America/New_York"),unit=RepeatUnit.DAYS,maxCount=3),auto=false,loanAccount=loan)
            quiet()
            saveStage("prepared",JSONObject().put("anchor",anchor.toString()).put("captureOnly",capture).put("bank",bank).put("loan",loan)
                .put("name",title).put("editedName",changedTitle).put("bankName","F16 bank $label").put("loanName","F16 loan $label"))
        }catch(failure:Throwable) { runCatching { restoreOwned() }.exceptionOrNull()?.let(failure::addSuppressed);throw failure }
    }
    @Test fun created():Unit=runBlocking { audit("created") { saved->
        val r=rule();val j=JSONObject(r.payload);val rows=occurrences()
        check(j.getString("name")==title&&j.getString("zone")=="America/New_York"&&j.getString("anchor")==saved.getString("anchor"))
        check(j.getString("unit")=="DAYS"&&j.getString("time")=="00:01"&&j.getInt("every")==1&&j.getInt("lead")==7&&j.getInt("maxCount")==3)
        check(j.getLong("minor")==10000L&&j.getString("loanAccount")==loan&&j.getBoolean("auto")&&j.get("autoConsent")==true)
        check(rows.size==3&&rows.all { JSONObject(it.payload).getJSONArray("allocations").length()==0 })
        check(repo.snapshot().entries.size==2&&repo.snapshot().balance(bank)==100000L)
        repo.setting("homeTimezone","Asia/Tokyo")
        JSONObject().put("ruleId",r.id).put("createdRows",JSONArray(rows.map { JSONObject().put("id",it.id).put("payload",it.payload).put("updatedAt",it.updatedAt) }))
    } }
    @Test fun edited():Unit=runBlocking { audit("edited") { saved->
        val r=rule();val j=JSONObject(r.payload);check(r.id==saved.getString("ruleId"))
        check(j.getString("name")==changedTitle&&j.getString("zone")=="America/New_York"&&repo.snapshot().homeZone().id=="Asia/Tokyo")
        check(!j.getBoolean("auto")&&j.get("autoConsent")==false&&j.getLong("minor")==12000L&&j.getBoolean("active"))
        val old=saved.getJSONArray("createdRows").objects();val rows=occurrences();check(rows.size==3)
        for(row in rows) {
            val prior=old.single { it.getString("id")==row.id };val previous=JSONObject(prior.getString("payload"))
            if(previous.has("preparedAt")||previous.getLong("dueAt")<=j.getLong("effectiveFrom"))
                check(row.payload==prior.getString("payload")&&row.updatedAt==prior.getLong("updatedAt"))
            else check(JSONObject(row.payload).getLong("expectedMinor")==12000L&&!JSONObject(row.payload).getBoolean("autoConsent"))
        }
        check(repo.snapshot().entries.size==2);JSONObject()
    } }
    @Test fun paused():Unit=runBlocking { audit("paused") { saved->
        check(rule().id==saved.getString("ruleId"));val j=JSONObject(rule().payload)
        check(!j.getBoolean("active")&&!j.getBoolean("auto")&&j.getString("zone")=="America/New_York")
        check(repo.snapshot().entries.size==2);JSONObject()
    } }
    @Test fun paid():Unit=runBlocking { audit("paid") { _->
        val s=repo.snapshot();val first=occurrences().first();val j=JSONObject(first.payload);val allocations=j.getJSONArray("allocations").objects()
        val a=allocations.single();check(a.getLong("principal")==2500L&&a.getLong("interest")==200L&&a.getLong("fees")==50L&&!a.optBoolean("voided"))
        check(PlanCodec.installment(first.id,j).remaining()==7500L&&s.balance(bank)==97250L&&s.balance(loan)==-497500L&&s.balance("interest:EGP")==250L)
        val entry=s.entries.single { it.kind==EntryKind.INSTALLMENT };check(s.entries.size==3)
        check(entry.postings.sortedBy { it.accountId }==listOf(Posting(bank,-2750,Currency.EGP),Posting(loan,2500,Currency.EGP),Posting("interest:EGP",250,Currency.EGP,"interest:EGP")).sortedBy { it.accountId })
        JSONObject().put("payment",JsonCodec.entry(entry)).put("paidRawEntries",raw().getJSONArray("entries")).put("paidRawPostings",raw().getJSONArray("postings"))
    } }
    @Test fun corrected():Unit=runBlocking { audit("corrected") { saved->
        val s=repo.snapshot();val first=occurrences().first();val j=JSONObject(first.payload);val a=j.getJSONArray("allocations").getJSONObject(0)
        check(a.getBoolean("voided")&&a.getString("voidReason")=="F16 correction"&&a.getLong("principal")==2500L&&a.getLong("interest")==200L&&a.getLong("fees")==50L)
        check(PlanCodec.installment(first.id,j).remaining()==10000L&&s.balance(bank)==100000L&&s.balance(loan)==-500000L&&s.balance("interest:EGP")==0L)
        val original=JsonCodec.readEntry(saved.getJSONObject("payment"));check(s.entries.single { it.id==original.id }==original)
        val reversal=s.entries.single { it.reversesId==original.id };check(reversal.kind==EntryKind.REVERSAL&&s.entries.size==4)
        check(reversal.postings.sortedBy { it.accountId }==original.postings.map { it.copy(signedMinor=-it.signedMinor) }.sortedBy { it.accountId })
        val current=raw();for(table in listOf("entries","postings"))for(row in saved.getJSONArray(if(table=="entries")"paidRawEntries"else"paidRawPostings").objects())
            check(current.getJSONArray(table).objects().single { it.getString("id")==row.getString("id") }.toString()==row.toString())
        JSONObject()
    } }
    @Test fun coldReadback():Unit=runBlocking { audit("cold-readback") { saved->
        check(saved.getString("stage")=="corrected"&&digest(raw())==saved.getString("rawSha256")&&repo.fingerprint()==saved.getString("fingerprint"))
        JSONObject().put("coldFinancialReadback",true)
    } }
    @Test fun readOnlyReadback():Unit=runBlocking { audit("readonly-readback") { saved->
        check(saved.getBoolean("captureOnly")&&digest(raw())==saved.getString("rawSha256")&&repo.fingerprint()==saved.getString("fingerprint"))
        JSONObject().put("readOnlyWalletUnchanged",true)
    } }
    private suspend fun restoreOwned()=withContext(NonCancellable) {
        val before=load();quiet()
        val noticeIds=mutableListOf<String>()
        repo.db.withTransaction {
            val original=before.getJSONObject("raw");val s=repo.snapshot();val oldAccountIds=original.getJSONArray("accounts").objects().map { it.getString("id") }.toSet()
            check(s.accounts.filter { it.id !in oldAccountIds }.all { it.id in setOf(bank,loan)&&it.currency=="EGP"&&it.type in setOf("ASSET","LIABILITY") })
            val rules=s.docs("recurring").filter { JSONObject(it.payload).getString("account")==bank }
            check(rules.size<=1&&rules.all { JSONObject(it.payload).getString("name") in setOf(title,changedTitle)&&JSONObject(it.payload).getString("loanAccount")==loan })
            val ruleIds=rules.map { it.id }.toSet()
            val occurrences=s.docs("occurrence").filter { JSONObject(it.payload).getString("rule") in ruleIds }
            check(s.docs("occurrence").filter { JSONObject(it.payload).getString("account")==bank }.all { it in occurrences })
            val occurrenceIds=occurrences.map { it.id }.toSet()
            val keys=occurrences.flatMap { row->JSONObject(row.payload).getJSONArray("allocations").objects().map { "${row.id}:${it.getString("id")}:settlement" } }.toSet()
            val installments=s.entries.filter { it.kind==EntryKind.INSTALLMENT&&it.idempotencyKey in keys }
            val allowed=installments.map { it.id }.toSet()
            check(s.entries.all { it.idempotencyKey in setOf("opening:$bank","opening:$loan")||it.id in allowed||it.kind==EntryKind.REVERSAL&&it.reversesId in allowed&&it.idempotencyKey=="void-allocation:${it.reversesId}" })
            val extraDocs=s.documents.filter { row->row.id !in original.getJSONArray("documents").objects().map { it.getString("id") } }
            val ownedDocs=extraDocs.filter { row->row.id in ruleIds||row.id in occurrenceIds||row.id in ruleIds.map { "cursor:$it" }||
                row.id=="instrument:$bank"&&row.kind=="instrument"&&JSONObject(row.payload).getString("account")==bank||
                row.kind=="notice"&&JSONObject(row.payload).optString("occurrence") in occurrenceIds }
            ownedDocs.filter { it.kind=="notice" }.forEach { noticeIds+=it.id }
            val sql=repo.db.openHelper.writableDatabase
            for(entry in s.entries) { sql.execSQL("DELETE FROM postings WHERE entryId = ?",arrayOf(entry.id));sql.execSQL("DELETE FROM entries WHERE id = ?",arrayOf(entry.id)) }
            for(row in s.accounts.filter { it.id in setOf(bank,loan) })sql.execSQL("DELETE FROM accounts WHERE id = ?",arrayOf(row.id))
            for(row in ownedDocs)repo.dao.deleteDocument(row.id)
            // Restore only the setting rows this fixture owns, preserving raw original timestamps.
            for(id in settings) {
                repo.dao.deleteDocument(id)
                original.getJSONArray("documents").objects().singleOrNull { it.getString("id")==id }?.let { row->
                    repo.dao.document(DocumentRow(id,row.getString("kind"),row.getString("payload"),row.getLong("updatedAt")))
                }
            }
        }
        noticeIds.forEach { context.getSystemService(NotificationManager::class.java).cancel(it,0) }
        val actual=repo.db.withTransaction { raw() };val matches=digest(actual)==before.getString("rawSha256")&&repo.fingerprint()==before.getString("fingerprint")
        durable(File(folder,"restoration.json"),JSONObject().put("before",before.getString("fingerprint")).put("after",repo.fingerprint())
            .put("rawBefore",before.getString("rawSha256")).put("rawAfter",digest(actual)).put("exactRawRoomRestored",matches).put("scopedDeletionOnly",true))
        check(matches) { "Owned rows restored, but the original raw wallet guard differs; retain the preimage" }
    }
    @Test fun restore():Unit=runBlocking { guard();restoreOwned() }
    @Test fun verifyRestored():Unit=runBlocking {
        guard();quiet();val before=load();check(repo.fingerprint()==before.getString("fingerprint")&&digest(raw())==before.getString("rawSha256"))
        durable(File(folder,"cold-restored.json"),JSONObject().put("exactOriginalWallet",true).put("fingerprint",repo.fingerprint()).put("rawSha256",digest(raw())))
    }
}
