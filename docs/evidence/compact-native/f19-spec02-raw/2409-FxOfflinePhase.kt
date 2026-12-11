package com.saldovault.app

import android.net.ConnectivityManager
import android.os.Build
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.*
import com.saldovault.app.data.*
import com.saldovault.app.integration.FxWorker
import com.saldovault.core.Currency
import com.saldovault.core.FxSnapshot
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/** Explicit offline synthetic worker contracts; do not run with a connected default network. */
@RunWith(AndroidJUnit4::class)
class FxOfflinePhase {
    @android.annotation.SuppressLint("RestrictedApi")
    private fun cached(mode:String):Unit=runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        assertNull("Requires an offline emulator",context.getSystemService(ConnectivityManager::class.java).activeNetwork)
        val app=context.applicationContext as VaultApp;val repo=app.repository
        withTimeout(20000){app.scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        val before=repo.fingerprint();val cooldown=repo.dao.document("setting:fxRetryAfter");val primaryCooldown=repo.dao.document("setting:fxPrimaryRetryAfter");val id="fx:offline-qa:${UUID.randomUUID()}";val now=Instant.now()
        val expired=mode in listOf("expired","exhausted")
        val next=when {mode=="fallback"->null;expired->now.plusMillis(100);else->now.plusSeconds(86400)}
        val fixture=FxSnapshot(id,"Synthetic offline cache",now,now,next,mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal.ONE,Currency.EGP to BigDecimal("50")))
        var owned:DocumentRow?=null
        try {
            repo.saveFx(fixture);owned=requireNotNull(repo.dao.document(id))
            assertEquals(id,repo.metadata(listOf("fx")).latestFx()?.id)
            if(expired)while(Instant.now()<next!!)delay(5)
            val manager=WorkManager.getInstance(context) as androidx.work.impl.WorkManagerImpl
            val parameters=WorkerParameters(UUID.randomUUID(),Data.EMPTY,emptyList(),WorkerParameters.RuntimeExtras(),if(mode=="exhausted")5 else 0,0,manager.configuration.executor,Dispatchers.Default,manager.workTaskExecutor,manager.configuration.workerFactory,ProgressUpdater { _,_,_->error("Unexpected progress") },ForegroundUpdater { _,_,_->error("Unexpected foreground") })
            val expected=when {mode=="exhausted"->ListenableWorker.Result.failure();expired->ListenableWorker.Result.retry();else->ListenableWorker.Result.success()}
            assertEquals("Fresh daily cache should not retry just because the phone is offline",expected,FxWorker(context.applicationContext,parameters).doWork())
            assertEquals(owned,repo.dao.document(id));assertNull(context.getSystemService(ConnectivityManager::class.java).activeNetwork)
        }finally { withContext(NonCancellable) { repo.db.withTransaction {
            if(owned!=null){assertEquals("Owned FX fixture changed",owned,repo.dao.document(id));repo.dao.deleteDocument(id)}
            if(cooldown==null)repo.dao.deleteDocument("setting:fxRetryAfter")else repo.dao.document(cooldown)
            if(primaryCooldown==null)repo.dao.deleteDocument("setting:fxPrimaryRetryAfter")else repo.dao.document(primaryCooldown)
            assertEquals("Foreign writes roll back fixture cleanup",before,repo.fingerprint())
        } } }
    }
    @Test fun freshFallbackWithoutNextUpdateUsesItsDailyCache()=cached("fallback")
    @Test fun freshDeclaredNextUpdateKeepsCachedRatesOffline()=cached("declared")
    @Test fun expiredDeclaredNextUpdateStillRetriesOffline()=cached("expired")
    @Test fun expiredCacheStopsAfterTheBoundedWorkerAttempts()=cached("exhausted")
}
