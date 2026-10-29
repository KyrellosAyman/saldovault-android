package com.saldovault.app

import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.withTransaction
import com.saldovault.app.data.*
import com.saldovault.app.integration.CardStatements
import com.saldovault.core.*
import kotlinx.coroutines.*
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.LocalDate

/** Explicit prepare/readback phases for this feature's dedicated synthetic emulator. */
class LocalizationWalletPhase {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private fun guard() {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(context.getSharedPreferences(AccessPlan.preferences,0).getInt("completed",0)==AccessPlan.version)
    }
    private fun financialRows():String=JSONArray().apply {
        for(table in listOf("accounts","entries","postings"))repo.db.openHelper.readableDatabase.query("SELECT * FROM $table ORDER BY id").use { cursor->
            put(JSONObject().put("table",table).put("columns",JSONArray(cursor.columnNames.toList())).put("rows",JSONArray().apply {
                while(cursor.moveToNext())put(JSONArray().apply { for(column in 0 until cursor.columnCount)put(if(cursor.isNull(column))JSONObject.NULL else cursor.getString(column)) })
            }))
        }
    }.toString()
    @Test fun inspectInterruptedFixture()=runBlocking {
        guard();withTimeout(20000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        val file=File(context.filesDir,"qa-f02-interrupted07.json");check(!file.exists())
        val work=androidx.work.WorkManager.getInstance(context).getWorkInfosForUniqueWork("drive-backup").get()
        val json=JSONObject().put("fingerprint",repo.fingerprint()).put("financialRows",financialRows())
            .put("documents",JSONArray(repo.dao.documents().sortedBy { it.id }.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt) }))
            .put("driveJobs",JSONArray(work.map { JSONObject().put("id",it.id.toString()).put("state",it.state.name) }))
            .put("secretFiles",JSONArray(listOf("backup-secret.v1","backup-secret.v1.bak","backup-secret.v1.new").map { name->JSONObject().put("name",name).put("exists",File(context.noBackupFilesDir,name).exists()) }))
        file.writeText(json.toString(2))
    }
    @Test fun recoverInterruptedSyntheticFixture()=runBlocking {
        guard();val baseline=File(context.filesDir,"qa-f02-recovered07.json");check(!baseline.exists())
        val before=JSONObject(File(context.filesDir,"qa-f02-interrupted07.json").readText())
        assertEquals(before.getString("financialRows"),financialRows())
        val work=androidx.work.WorkManager.getInstance(context).getWorkInfosForUniqueWork("drive-backup").get()
        assertTrue("No Drive schedule was created by preparation",work.none { !it.state.isFinished })
        for(name in listOf("backup-secret.v1","backup-secret.v1.bak","backup-secret.v1.new"))assertFalse(File(context.noBackupFilesDir,name).exists())
        val owned=setOf("setting:backupEnabled","setting:backupGeneration","setting:backupLastError","setting:driveConnected","device:driveAccount")
        val unchanged=repo.dao.documents().filter { it.id !in owned }.sortedBy { it.id }
        // Only the interrupted synthetic worker introduced these rows; original timestamps remain unrecoverable.
        repo.db.withTransaction { owned.forEach { repo.dao.deleteDocument(it) } }
        assertEquals(unchanged,repo.dao.documents().filter { it.id !in owned }.sortedBy { it.id })
        assertEquals(before.getString("financialRows"),financialRows())
        for((key,value) in mapOf("language" to "en","theme" to "dark","appLock" to "false","privacyScreen" to "false"))assertEquals(value,repo.dao.document("setting:$key")?.payload)
        baseline.writeText(JSONObject().put("fingerprint",repo.fingerprint()).put("financialRows",financialRows()).put("qualification","Original four preference timestamps were overwritten by legacy setup; original oracle retained unchanged. Financial rows compared exactly before/after recovery.").toString(2))
        verifyRecoveredWalletUnchanged()
    }
    @Test fun verifyRecoveredWalletUnchanged()=runBlocking {
        guard();val expected=JSONObject(File(context.filesDir,"qa-f02-recovered07.json").readText());val s=repo.snapshot()
        assertEquals(setOf("f02-egp","f02-eur","f02-usd","f02-card"),s.userAccounts().map { it.id }.toSet());assertEquals(8,s.entries.size)
        assertEquals(99000L,s.balance("f02-egp"));assertEquals(10020L,s.balance("f02-eur"));assertEquals(7345L,s.balance("f02-usd"));assertEquals(-2500L,s.balance("f02-card"))
        assertEquals(expected.getString("financialRows"),financialRows());assertEquals(expected.getString("fingerprint"),repo.fingerprint())
    }
    @Test fun captureCurrentWalletReadOnly()=runBlocking {
        guard();withTimeout(20000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,24}").matches(label))
        val file=File(context.filesDir,"qa-f02-$label-wallet.json");check(!file.exists())
        val json=JSONObject().put("fingerprint",repo.fingerprint()).put("financialRows",financialRows())
            .put("documents",JSONArray(repo.dao.documents().sortedBy { it.id }.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt) }))
        file.writeText(json.toString(2))
    }
    @Test fun restoreCategoryFixtureMetadata()=runBlocking {
        guard();val expected=JSONObject(File(context.filesDir,"qa-f02-recovered07.json").readText())
        assertEquals(expected.getString("financialRows"),financialRows())
        val initial=JSONObject(File(context.filesDir,"qa-f02-interrupted07.json").readText()).getJSONArray("documents").objects().single { it.getString("id")=="transport" }
        val row=DocumentRow("transport",initial.getString("kind"),initial.getString("payload"),initial.getLong("updatedAt"))
        val current=requireNotNull(repo.dao.document("transport"));val revision=requireNotNull(repo.dao.document("categoryRevision:transport:1"))
        assertEquals(JSONObject(row.payload).put("revision",2).toString(),current.payload);assertEquals(row.payload,revision.payload);assertEquals("categoryRevision",revision.kind)
        val other=repo.dao.documents().filter { it.id !in setOf("transport","categoryRevision:transport:1") }.sortedBy { it.id }
        repo.db.withTransaction { repo.dao.document(row);repo.dao.deleteDocument(revision.id) }
        assertEquals(other,repo.dao.documents().filter { it.id !in setOf("transport","categoryRevision:transport:1") }.sortedBy { it.id })
        verifyRecoveredWalletUnchanged()
    }
    @Test fun prepareSyntheticWalletOnce()=runBlocking {
        guard();withTimeout(20000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        repo.seed();val oracle=File(context.filesDir,"qa-f02-wallet.json")
        check(!oracle.exists()&&repo.snapshot().userAccounts().isEmpty())
        repo.setting("appLock","false");repo.setting("privacyScreen","false");repo.setting("language","en");repo.setting("theme","dark")
        repo.createAccount("Cash القاهرة",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.CASH,null,"f02-egp")
        repo.createAccount("Euro سوق",Currency.EUR,AccountType.ASSET,10000,PaymentMethod.DEBIT,"1234","f02-eur")
        repo.createAccount("Dollar دولار",Currency.USD,AccountType.ASSET,5000,PaymentMethod.CASH,null,"f02-usd")
        repo.createAccount("Card بطاقة",Currency.EGP,AccountType.LIABILITY,-2500,PaymentMethod.CREDIT,"5678","f02-card")
        val at=Instant.parse("2026-10-20T12:00:00Z")
        repo.postPayment("f02-egp","food",1250,EntryKind.EXPENSE,"Cafe القاهرة 123 / A-7",at,"f02-lunch")
        val lunch=repo.snapshot().entries.single { it.idempotencyKey=="f02-lunch" }
        repo.reverse(lunch.id,"Wrong date تاريخ")
        val s=repo.snapshot();val from=s.accounts.single { it.id=="f02-egp" }.domain();val to=s.accounts.single { it.id=="f02-eur" }.domain()
        repo.post(Ledger.transfer("f02-transfer","f02-transfer",from,to,Money(1000,Currency.EGP),Money(20,Currency.EUR),at,"Transfer · ${from.name} → ${to.name}"))
        repo.postPayment("f02-usd","food",2345,EntryKind.INCOME,"Salary راتب",at,"f02-income")
        CardStatements(repo).configure("f02-card",CardCycle(25,15,100000))
        CardStatements(repo).save("f02-statement","f02-card",LocalDate.parse("2026-10-20"),LocalDate.parse("2026-11-15"),2500,100)
        val result=JSONObject().put("fingerprint",repo.fingerprint()).put("entries",repo.snapshot().entries.size)
        oracle.writeText(result.toString(2))
        verifySyntheticWalletUnchanged()
    }
    @Test fun verifySyntheticWalletUnchanged()=runBlocking {
        guard();val oracle=JSONObject(File(context.filesDir,"qa-f02-wallet.json").readText());val s=repo.snapshot()
        assertEquals(setOf("f02-egp","f02-eur","f02-usd","f02-card"),s.userAccounts().map { it.id }.toSet())
        assertEquals(8,s.entries.size)
        assertEquals(99000L,s.balance("f02-egp"));assertEquals(10020L,s.balance("f02-eur"))
        assertEquals(7345L,s.balance("f02-usd"));assertEquals(-2500L,s.balance("f02-card"))
        assertEquals("All original notes, IDs, currencies, amounts and settings must survive",oracle.getString("fingerprint"),repo.fingerprint())
    }
}
