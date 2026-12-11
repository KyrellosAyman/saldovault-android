package com.saldovault.app

import android.net.ConnectivityManager
import android.os.Build
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.saldovault.app.data.*
import com.saldovault.app.integration.VaultJobs
import com.saldovault.core.Currency
import com.saldovault.core.FxSnapshot
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.math.BigDecimal
import java.time.Instant
import java.util.concurrent.TimeUnit

/** Explicit two-stage, empty-wallet synthetic emulator test. Never run on an owner wallet. */
@android.annotation.SuppressLint("RestrictedApi")
class FxConnectivityPhase {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val app get()=context.applicationContext as VaultApp
    private val repo get()=app.repository
    private val work get()=WorkManager.getInstance(context)
    private val checkpoint get()=File(context.filesDir,"qa-fx-connectivity-private.json")
    private suspend fun guard() {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        withTimeout(30000){app.scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        val s=repo.snapshot();check(s.entries.isEmpty()&&s.userAccounts().isEmpty())
    }
    private fun cancelFxWork() { for(name in listOf("fx-startup","fx-foreground","fx-refresh"))work.cancelUniqueWork(name).result.get(20,TimeUnit.SECONDS) }
    @Test fun prepareExpiredOfflineAndUniqueStartupResumeWork()=runBlocking {
        guard();assertNull(context.getSystemService(ConnectivityManager::class.java).activeNetwork)
        check(!checkpoint.exists());cancelFxWork()
        val before=repo.fingerprint();val original=repo.metadata(listOf("fx","setting")).documents.filter { it.kind=="fx"||it.id in setOf("setting:fxRetryAfter","setting:fxPrimaryRetryAfter") }
        checkpoint.writeText(JSONObject().put("fingerprint",before).put("original",JSONArray().also { a->original.forEach { a.put(JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt)) } }).toString())
        repo.db.withTransaction { original.forEach { repo.dao.deleteDocument(it.id) } }
        val at=Instant.now().minusSeconds(2*86400).truncatedTo(java.time.temporal.ChronoUnit.DAYS)
        repo.saveFx(FxSnapshot("fx:connectivity-qa","Synthetic expired",at,at,null,mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal.ONE,Currency.EGP to BigDecimal("50"))))
        repeat(4){VaultJobs.install(context);VaultJobs.refreshNow(context)}
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).use { scenario->
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        }
        val identities=JSONObject()
        for(name in listOf("fx-refresh","fx-startup","fx-foreground")) {
            val jobs=work.getWorkInfosForUniqueWork(name).get(20,TimeUnit.SECONDS).filter { !it.state.isFinished }
            assertEquals("Unique $name",1,jobs.size);assertEquals(WorkInfo.State.ENQUEUED,jobs.single().state)
            val spec=(work as androidx.work.impl.WorkManagerImpl).workDatabase.workSpecDao().getWorkSpec(jobs.single().id.toString())!!
            assertEquals(androidx.work.NetworkType.CONNECTED,spec.constraints.requiredNetworkType)
            assertEquals(androidx.work.BackoffPolicy.EXPONENTIAL,spec.backoffPolicy)
            assertEquals(30*60000L,spec.backoffDelayDuration)
            if(name=="fx-refresh")assertEquals(12*3600000L,spec.intervalDuration)
            identities.put(name,jobs.single().id.toString())
        }
        checkpoint.writeText(JSONObject(checkpoint.readText()).put("jobs",identities).toString())
        assertEquals("fx:connectivity-qa",repo.metadata(listOf("fx")).latestFx()!!.id)
        println("Offline CONNECTED constraints retained one unfinished job per unique name; expired snapshot unchanged")
    }
    @Test fun crossControlledUtcAndHomeMidnightOfflineWithoutLosingNativeState()=runBlocking {
        guard();check(checkpoint.exists());assertNull(context.getSystemService(ConnectivityManager::class.java).activeNetwork)
        val q=repo.metadata(listOf("fx")).latestFx()!!;assertEquals("fx:connectivity-qa",q.id)
        val boundary=q.effectiveAt.plusSeconds(86400)
        val homeMidnight=boundary.atZone(java.time.ZoneId.of("Africa/Cairo")).toLocalDate().atStartOfDay(java.time.ZoneId.of("Africa/Cairo")).toInstant()
        val original=repo.snapshot();val noFetch=com.saldovault.app.integration.FxClient({ error("A fresh UTC cache must not fetch") })
        com.saldovault.app.integration.refreshFx(repo,noFetch,homeMidnight)
        com.saldovault.app.integration.refreshFx(repo,noFetch,boundary.minusMillis(1))
        assertEquals(original,repo.snapshot())
        assertTrue(runCatching { com.saldovault.app.integration.refreshFx(repo,now=boundary) }.isFailure)
        val after=repo.snapshot();assertEquals(original.accounts,after.accounts);assertEquals(original.entries,after.entries)
        assertEquals(q,after.latestFx());assertNull(context.getSystemService(ConnectivityManager::class.java).activeNetwork)
        println("Controlled UTC/home-day rollover on offline emulator: home midnight cached, UTC deadline attempts fail, native amounts and complete cached snapshot unchanged")
    }
    @Test fun liveApprovedFreeFallbackIsCompleteWithoutPublishingItsFeed()=runBlocking {
        guard();assertNotNull(context.getSystemService(ConnectivityManager::class.java).activeNetwork)
        val q=com.saldovault.app.integration.FxClient({ url->if(url.contains("open.er-api.com"))throw com.saldovault.app.integration.RemoteFailure(503)else com.saldovault.app.integration.SafeHttp.request(url) }).latest()
        assertEquals("Fawaz exchange-api",q.provider);assertEquals(Currency.entries.toSet(),q.perUsd.keys)
        assertFalse(q.staleAt(Instant.now()));assertTrue(q.effectiveAt<=Instant.now().plusSeconds(300))
        println("Live approved free fallback=${q.provider}; effectiveAt=${q.effectiveAt}; fetchedAt=${q.fetchedAt}; complete=true; no raw feed exported")
    }
    @Test fun verifyReconnectPublishesOneCompleteLiveSnapshotAndRestore()=runBlocking {
        guard();assertNotNull(context.getSystemService(ConnectivityManager::class.java).activeNetwork)
        val original=JSONObject(checkpoint.readText())
        withTimeout(150000) {
            while(true) {
                val complete=repo.metadata(listOf("fx")).latestFx()?.provider in listOf("ExchangeRate-API","Fawaz exchange-api")
                val ids=original.getJSONObject("jobs")
                val immediate=listOf("fx-startup","fx-foreground").all { name->work.getWorkInfoById(java.util.UUID.fromString(ids.getString(name))).get(20,TimeUnit.SECONDS)?.state==WorkInfo.State.SUCCEEDED }
                val periodic=work.getWorkInfoById(java.util.UUID.fromString(ids.getString("fx-refresh"))).get(20,TimeUnit.SECONDS)!!
                val spec=(work as androidx.work.impl.WorkManagerImpl).workDatabase.workSpecDao().getWorkSpec(periodic.id.toString())
                if(complete&&immediate&&spec!=null&&spec.periodCount>0)break
                delay(500)
            }
        }
        cancelFxWork()
        val snapshots=repo.metadata(listOf("fx")).fxSnapshots();val live=snapshots.filter { it.id!="fx:connectivity-qa" }
        assertEquals("Concurrent startup/resume must not duplicate a complete provider snapshot",1,live.size)
        val q=live.single();assertTrue(q.perUsd.keys.containsAll(Currency.entries));assertFalse(q.staleAt(Instant.now()))
        assertTrue(q.effectiveAt>snapshots.single { it.id=="fx:connectivity-qa" }.effectiveAt)
        assertTrue(q.fetchedAt<=Instant.now().plusSeconds(300))
        println("Live reconnect provider=${q.provider}; complete snapshot; effectiveAt=${q.effectiveAt}; fetchedAt=${q.fetchedAt}")
        repo.db.withTransaction {
            repo.metadata(listOf("fx","setting")).documents.filter { it.kind=="fx"||it.id in setOf("setting:fxRetryAfter","setting:fxPrimaryRetryAfter") }.forEach { repo.dao.deleteDocument(it.id) }
            val a=original.getJSONArray("original")
            for(i in 0 until a.length()) { val row=a.getJSONObject(i);repo.dao.document(DocumentRow(row.getString("id"),row.getString("kind"),row.getString("payload"),row.getLong("updatedAt"))) }
            assertEquals("Full empty-wallet fingerprint restored",original.getString("fingerprint"),repo.fingerprint())
        }
        check(checkpoint.delete())
    }
}
