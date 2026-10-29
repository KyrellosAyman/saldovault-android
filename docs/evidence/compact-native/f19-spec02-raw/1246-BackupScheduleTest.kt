package com.saldovault.app

import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.*
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.*
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Native WorkManager on the isolated synthetic emulator; no Google access. */
@RunWith(AndroidJUnit4::class)
class BackupScheduleTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val work get()=WorkManager.getInstance(context)
    @Before fun awaitStartup():Unit=runBlocking {
        withTimeout(20000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
    }
    private fun jobs()=work.getWorkInfosForUniqueWork("drive-backup").get(10,TimeUnit.SECONDS)
    private suspend fun enabled()=repo.metadata(listOf("setting")).setting("backupEnabled","false")=="true"
    private suspend fun generation()=repo.metadata(listOf("setting")).setting("backupGeneration","")
    private suspend fun enable()=BackupSchedule.enable(context,repo,time="07:15",unit="weekly",every=2,weekday=3,day=31,wifi=true,password="Synthetic schedule ${UUID.randomUUID()}".toCharArray())
    @android.annotation.SuppressLint("RestrictedApi")
    private fun parameters(generation:String,scheduled:Instant):WorkerParameters {
        val manager=work as androidx.work.impl.WorkManagerImpl
        return WorkerParameters(UUID.randomUUID(),workDataOf("generation" to generation,"scheduledAt" to scheduled.toEpochMilli()),emptyList(),WorkerParameters.RuntimeExtras(),0,0,manager.configuration.executor,Dispatchers.Default,manager.workTaskExecutor,manager.configuration.workerFactory,ProgressUpdater { _,_,_->error("Unexpected progress update") },ForegroundUpdater { _,_,_->error("Unexpected foreground update") })
    }
    private suspend fun isolated(block:suspend ()->Unit) {
        assertTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        assertTrue("Requires an isolated emulator without an active Drive schedule",jobs().none { !it.state.isFinished })
        val keys=listOf("backupGeneration","backupEnabled","backupZone","homeTimezone","backupUnit","backupEvery","backupDay","backupWeekday","backupTime","backupWifi","driveConnected","backupLastError","backupLastSuccess","backupRetentionError")
        val prior=keys.associateWith { repo.dao.document("setting:$it") };val before=repo.snapshot().entries
        val account=repo.dao.document("device:driveAccount")
        val initial=jobs().map { it.id }.toSet()
        val secret=android.util.AtomicFile(java.io.File(context.noBackupFilesDir,"backup-secret.v1"))
        val priorSecret=if(secret.baseFile.exists())secret.openRead().use { it.readBytes() }else null
        try { block();assertEquals(before,repo.snapshot().entries) }
        finally { withContext(NonCancellable) {
            jobs().filter { it.id !in initial }.forEach { work.cancelWorkById(it.id).result.get(10,TimeUnit.SECONDS) }
            repo.db.withTransaction { prior.forEach { (key,row)->if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) };if(account==null)repo.dao.deleteDocument("device:driveAccount")else repo.dao.document(account) }
            if(priorSecret==null)secret.delete()else {
                val out=secret.startWrite();try { out.write(priorSecret);secret.finishWrite(out) }catch(e:Exception){secret.failWrite(out);throw e}
            }
            priorSecret?.fill(0)
        } }
    }

    private suspend fun startupReconciliation(mode:String) {
        repo.restoreEpoch();val original=repo.fingerprint()
        isolated {
            enable()
            if(mode=="cancelled")work.cancelUniqueWork("drive-backup").await()
            if(mode=="old")repo.setting("backupGeneration",UUID.randomUUID().toString())
            if(mode=="disabled")repo.setting("backupEnabled","false")
            val current=generation();val settings=repo.metadata(listOf("setting"));val before=repo.fingerprint()
            val active=jobs().filter { !it.state.isFinished }.map { it.id };val account=repo.dao.document("device:driveAccount")
            val file=java.io.File(context.noBackupFilesDir,"backup-secret.v1");val sealed=file.readBytes()
            try {
                BackupSchedule.reconcile(context,repo)
                if(mode=="current") {
                    assertTrue(enabled());assertEquals(current,generation());assertEquals(active,jobs().filter { !it.state.isFinished }.map { it.id });assertEquals(before,repo.fingerprint())
                }else if(mode=="disabled") {
                    assertFalse(enabled());assertEquals(current,generation());assertTrue("Disabled schedule retained active work",jobs().none { !it.state.isFinished });assertEquals(before,repo.fingerprint())
                }else {
                    assertFalse("Interrupted schedule must not still claim to be enabled",enabled());assertNotEquals(current,generation());assertTrue(jobs().none { !it.state.isFinished })
                    assertEquals("backup-schedule-interrupted",repo.metadata(listOf("setting")).setting("backupLastError",""))
                }
                assertEquals(account,repo.dao.document("device:driveAccount"));assertArrayEquals("Startup must not read or replace the sealed secret",sealed,file.readBytes())
                for(key in listOf("backupUnit","backupEvery","backupDay","backupWeekday","backupTime","backupWifi","backupLastSuccess","backupRetentionError"))assertEquals("Changed unrelated $key",settings.setting(key,""),repo.metadata(listOf("setting")).setting(key,""))
                val after=repo.fingerprint();BackupSchedule.reconcile(context,repo);assertEquals("Reconciliation must be idempotent",after,repo.fingerprint())
            }finally { sealed.fill(0) }
        }
        assertEquals("Startup reconciliation fixture changed the wallet",original,repo.fingerprint())
    }
    @Test fun startupKeepsCurrentScheduledWork()=runBlocking { startupReconciliation("current") }
    @Test fun startupStopsCancelledEnabledGeneration()=runBlocking { startupReconciliation("cancelled") }
    @Test fun startupStopsGenerationWithOnlyOldActiveWork()=runBlocking { startupReconciliation("old") }
    @Test fun startupCancelsWorkLeftAfterDisableCommit()=runBlocking { startupReconciliation("disabled") }
    @Test fun staleCloudCallbackCannotEnableANewScheduleOrReplaceItsSecret()=runBlocking {
        isolated {
            repo.dao.document(DocumentRow("device:driveAccount","device",org.json.JSONObject().put("account","a".repeat(64)).put("revision",UUID.randomUUID().toString()).toString()))
            val privacy=repo.backupPrivacy()
            repo.dao.document(DocumentRow("device:driveAccount","device",org.json.JSONObject().put("account","b".repeat(64)).put("revision",UUID.randomUUID().toString()).toString()))
            val prior=repo.metadata(listOf("setting"));val initial=jobs().map { it.id };val secretFile=java.io.File(context.noBackupFilesDir,"backup-secret.v1");val priorSecret=secretFile.takeIf { it.isFile }?.readBytes();val password="Synthetic stale schedule 2026".toCharArray()
            try {
                val error=runCatching { BackupSchedule.enable(context,repo,time="07:15",unit="weekly",every=2,weekday=3,day=31,wifi=true,password=password,privacy=privacy) }.exceptionOrNull()
                assertTrue(password.all { it=='\u0000' });assertTrue("Stale callback must reject schedule enable: $error",error is DriveAccountChanged)
                assertEquals(prior.docs("setting"),repo.metadata(listOf("setting")).docs("setting"));assertEquals(initial,jobs().map { it.id });assertEquals(priorSecret!=null,secretFile.isFile)
                if(priorSecret!=null)assertTrue("Existing sealed secret must remain unchanged",priorSecret.contentEquals(secretFile.readBytes()))
            }finally { password.fill('\u0000');priorSecret?.fill(0) }
        }
    }
    @Test fun staleScheduleCannotAppendAfterReplacementOrDisable()=runBlocking {
        isolated {
            enable();val current=jobs().single { !it.state.isFinished }.id
            for(enabled in listOf(true,false)) {
                repo.db.withTransaction { repo.setting("backupGeneration",UUID.randomUUID().toString());repo.setting("backupEnabled",enabled.toString()) }
                var rejected=false
                try { BackupSchedule.following(context,repo,"superseded",Instant.now().plusSeconds(3*86400)) }
                catch(_:CancellationException){rejected=true}
                assertTrue("An old generation must not append work after replacement or Disable",rejected)
                assertEquals(listOf(current),jobs().filter { !it.state.isFinished }.map { it.id })
            }
        }
    }
    @Test fun accountReconnectReusesItsBindingAndSwitchingDisablesOldScheduledWork()=runBlocking {
        isolated {
            var permission="synthetic_account_a"
            val transport=DriveJsonTransport { url,method,_,_->assertTrue(url.endsWith("about?fields=user(permissionId)"));assertEquals("GET",method);org.json.JSONObject().put("user",org.json.JSONObject().put("permissionId",permission)).toString().toByteArray() }
            val files=DriveFiles(context.applicationContext,repo,jsonTransport=transport)
            val first=files.connect("synthetic-token");assertEquals(DriveUploadCheckpoint.account(permission),driveBindingAccount(first.driveAccount))
            enable();val original=jobs().single { !it.state.isFinished }.id;val originalGeneration=generation()
            val again=files.connect("synthetic-token");assertEquals(first.driveAccount,again.driveAccount);assertTrue(enabled());assertEquals(originalGeneration,generation());assertEquals(listOf(original),jobs().filter { !it.state.isFinished }.map { it.id })
            permission="synthetic_account_b";val second=files.connect("synthetic-token")
            assertNotEquals(first.driveAccount,second.driveAccount);assertFalse(enabled());assertNotEquals(originalGeneration,generation());assertEquals(WorkInfo.State.CANCELLED,work.getWorkInfoById(original).get(10,TimeUnit.SECONDS)?.state)
            try { repo.guardBackupPrivacy(first);fail("Old account operation survived switching") }catch(expected:DriveAccountChanged){}
            permission="synthetic_account_a";val returned=files.connect("synthetic-token")
            assertEquals(driveBindingAccount(first.driveAccount),driveBindingAccount(returned.driveAccount));assertNotEquals(first.driveAccount,returned.driveAccount)
            try { repo.guardBackupPrivacy(first);fail("Returning to an account revived an old operation") }catch(expected:DriveAccountChanged){}
            val exported=org.json.JSONObject(String(repo.exportJson(),Charsets.UTF_8)).getJSONArray("documents")
            for(i in 0 until exported.length())assertFalse(exported.getJSONObject(i).getString("id").startsWith("device:"))
        }
    }
    @Test fun changedWalletDuringAccountLookupCannotPublishASelection()=runBlocking {
        isolated {
            repo.restoreEpoch();val epoch=requireNotNull(repo.dao.document("device:restoreEpoch"));val before=repo.dao.document("device:driveAccount")
            val transport=DriveJsonTransport { _,_,_,_->runBlocking { repo.dao.document(epoch.copy(payload=UUID.randomUUID().toString())) };"""{"user":{"permissionId":"synthetic_account_a"}}""".toByteArray() }
            try {
                enable();val current=generation();val original=jobs().single { !it.state.isFinished }.id
                try { DriveFiles(context.applicationContext,repo,jsonTransport=transport).connect("synthetic-token");fail("Changed wallet accepted an old Connect result") }catch(expected:BackupPrivacyChanged){}
                assertEquals(before,repo.dao.document("device:driveAccount"));assertTrue(enabled());assertEquals(current,generation());assertEquals(listOf(original),jobs().filter { !it.state.isFinished }.map { it.id })
            }finally { repo.dao.document(epoch) }
        }
    }
    @Test fun missingSelectedAccountNeverAuthorizesScheduledWork()=runBlocking { rejectsUnconnectedWork(null) }
    @Test fun malformedSelectedAccountNeverAuthorizesScheduledWork()=runBlocking { rejectsUnconnectedWork("{invalid synthetic binding") }
    private suspend fun rejectsUnconnectedWork(payload:String?)=isolated {
        val keys=listOf("language","backupLastError","backupLastSuccess","backupRetentionError")
        val prior=keys.associateWith { repo.dao.document("setting:$it") }
        try {
            if(payload==null)repo.dao.deleteDocument("device:driveAccount")else repo.dao.document(DocumentRow("device:driveAccount","device",payload))
            for(ar in listOf(false,true)) {
                repo.setting("language",if(ar)"ar"else"en");repo.setting("driveConnected","true")
                enable();val old=generation();val initial=jobs().map { it.id }.toSet();var authorizations=0
                val worker=object:BackupWorker(context.applicationContext,parameters(old,Instant.now().plusSeconds(3*86400))) {
                    override suspend fun accessToken():String? { authorizations++;return null }
                }
                assertEquals(ListenableWorker.Result.success(),worker.doWork())
                assertEquals("Unconnected work must stop before Google authorization",0,authorizations)
                assertFalse(enabled());assertNotEquals(old,generation())
                assertEquals("false",repo.metadata(listOf("setting")).setting("driveConnected","true"))
                assertTrue("No following work may be created before Connect",jobs().none { it.id !in initial })
                val guidance=repo.metadata(listOf("setting")).setting("backupLastError","")
                assertTrue("Missing localized Connect guidance",if(ar)guidance.contains("اربط")||guidance.contains("ربط")else guidance.contains("Connect"))
                for(key in keys.drop(2))assertEquals(prior[key],repo.dao.document("setting:$key"))
            }
        }finally { repo.db.withTransaction { prior.forEach { (key,row)->if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) } } }
    }
    @Test fun failedRequestWithChangedAudioKeepsFollowingWorkWithoutStaleStatus()=runBlocking {
        isolated {
            val keys=listOf("backupAudio","backupLastError","backupLastSuccess","backupRetentionError")
            val prior=keys.associateWith { repo.dao.document("setting:$it") }
            try {
                repo.setting("backupAudio","false")
                DriveFiles(context.applicationContext,repo,jsonTransport=DriveJsonTransport { _,_,_,_->"""{"user":{"permissionId":"synthetic_connected_schedule"}}""".toByteArray() }).connect("synthetic-token")
                enable();val current=generation();val initial=jobs().map { it.id }.toSet();val anchor=Instant.now().plusSeconds(3*86400)
                assertTrue(context.applicationContext is VaultApp)
                val worker=object:BackupWorker(context.applicationContext,parameters(current,anchor)) {
                    override suspend fun accessToken():String? { repo.setting("backupAudio","true");throw java.io.IOException("Synthetic authorization transport failure") }
                }
                val result=runCatching { worker.doWork() }
                if(result.isFailure)throw AssertionError("Failed request plus changed audio must keep following work",result.exceptionOrNull())
                assertEquals(ListenableWorker.Result.success(),result.getOrThrow())
                val following=jobs().filter { it.id !in initial };assertEquals(1,following.size);assertFalse(following.single().state.isFinished);assertTrue(following.single().initialDelayMillis>86400_000)
                assertTrue(enabled());assertEquals(current,generation())
                for(key in keys.drop(1))assertEquals("Stale status write: $key",prior[key],repo.dao.document("setting:$key"))
            }finally { repo.db.withTransaction { prior.forEach { (key,row)->if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) } } }
        }
    }

    @Test fun failedSecretReadWithChangedAudioKeepsFollowingWorkWithoutStaleStatus()=runBlocking {
        isolated {
            val keys=listOf("backupAudio","backupLastError","backupLastSuccess","backupRetentionError")
            val prior=keys.associateWith { repo.dao.document("setting:$it") }
            val root=java.io.File(context.noBackupFilesDir,"qa-job01-secret-guard-${UUID.randomUUID()}");check(root.mkdir())
            val entered=java.util.concurrent.CountDownLatch(1);val release=java.util.concurrent.CountDownLatch(1)
            val scoped=object:android.content.ContextWrapper(context) {
                override fun getNoBackupFilesDir():java.io.File {
                    entered.countDown();check(release.await(10,TimeUnit.SECONDS));return root
                }
            }
            var blocker:Deferred<Unit>?=null;var attempt:Deferred<kotlin.Result<ListenableWorker.Result>>?=null
            try {
                repo.setting("backupAudio","false")
                DriveFiles(context.applicationContext,repo,jsonTransport=DriveJsonTransport { _,_,_,_->"""{"user":{"permissionId":"synthetic_secret_guard"}}""".toByteArray() }).connect("synthetic-token")
                enable();val current=generation();val initial=jobs().map { it.id }.toSet();val anchor=Instant.now().plusSeconds(3*86400)
                val base=java.io.File(context.noBackupFilesDir,"backup-secret.v1")
                val damaged=base.readBytes().also { it[it.lastIndex]=(it.last().toInt() xor 1).toByte();base.writeBytes(it) }
                var authorizations=0
                val worker=object:BackupWorker(context.applicationContext,parameters(current,anchor)) {
                    override suspend fun accessToken():String? { authorizations++;error("Failed secret must stop before Google") }
                }
                val held=DeviceSecrets(scoped)
                // Hold the existing device-key lock without changing the worker or reading its secret.
                blocker=async(Dispatchers.IO) { held.recoverySecret()?.fill('\u0000');Unit }
                assertTrue("Secret lock barrier was not entered",entered.await(10,TimeUnit.SECONDS))
                attempt=async(Dispatchers.IO) { runCatching { worker.doWork() } }
                withTimeout(5000) {
                    while(Thread.getAllStackTraces().none { (thread,stack)->thread.state==Thread.State.BLOCKED&&stack.any { it.className==DeviceSecrets::class.java.name&&it.methodName=="recoverySecret" }&&stack.any { it.className.contains("BackupWorker") } })delay(10)
                }
                repo.setting("backupAudio","true");release.countDown();blocker.await()
                val result=attempt.await()
                if(result.isFailure)throw AssertionError("Failed secret plus changed audio escaped privacy recovery",result.exceptionOrNull())
                assertEquals(ListenableWorker.Result.success(),result.getOrThrow());assertEquals(0,authorizations)
                val following=jobs().filter { it.id !in initial };assertEquals(1,following.size);assertFalse(following.single().state.isFinished);assertTrue(following.single().initialDelayMillis>86400_000)
                assertTrue(enabled());assertEquals(current,generation());assertArrayEquals(damaged,base.readBytes())
                for(key in keys.drop(1))assertEquals("Stale failure state: $key",prior[key],repo.dao.document("setting:$key"))
            }finally { withContext(NonCancellable) {
                release.countDown();attempt?.cancelAndJoin();blocker?.cancelAndJoin()
                repo.db.withTransaction { prior.forEach { (key,row)->if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) } }
                check(root.parentFile==context.noBackupFilesDir&&root.deleteRecursively())
            } }
        }
    }

    @Test fun orderedEnableDisableAndFollowingChangesMatchAcceptedWork()=runBlocking {
        isolated {
            coroutineScope {
                val first=async(start=CoroutineStart.UNDISPATCHED){enable()}
                val last=async(start=CoroutineStart.UNDISPATCHED){BackupSchedule.disable(context,repo)}
                first.await();last.await()
            }
            assertFalse(enabled());assertTrue(jobs().none { !it.state.isFinished })
            coroutineScope {
                val first=async(start=CoroutineStart.UNDISPATCHED){BackupSchedule.disable(context,repo)}
                val last=async(start=CoroutineStart.UNDISPATCHED){enable()}
                first.await();last.await()
            }
            assertTrue(enabled());assertEquals(1,jobs().count { !it.state.isFinished })
            val old=generation();val anchor=Instant.now().plusSeconds(3*86400)
            coroutineScope {
                val first=async(start=CoroutineStart.UNDISPATCHED){BackupSchedule.following(context,repo,old,anchor)}
                val last=async(start=CoroutineStart.UNDISPATCHED){BackupSchedule.disable(context,repo)}
                first.await();last.await()
            }
            assertFalse(enabled());assertTrue(jobs().none { !it.state.isFinished })
            enable();val current=generation()
            coroutineScope {
                val first=async(start=CoroutineStart.UNDISPATCHED){BackupSchedule.disable(context,repo)}
                val last=async(start=CoroutineStart.UNDISPATCHED){runCatching { BackupSchedule.following(context,repo,current,anchor) }}
                first.await();assertTrue(last.await().exceptionOrNull() is CancellationException)
            }
            assertTrue(jobs().none { !it.state.isFinished })
        }
    }

    @Test fun repeatedFollowingKeepsOneRequestPerSourceOccurrenceAndGeneration()=runBlocking {
        isolated {
            enable();val current=generation();val anchor=Instant.now().plusSeconds(3*86400)
            BackupSchedule.following(context,repo,current,anchor)
            val accepted=jobs().filter { !it.state.isFinished }.map { it.id }.toSet()
            assertEquals(2,accepted.size)
            BackupSchedule.following(context,repo,current,anchor)
            assertEquals("Retry appended a duplicate following request",accepted,jobs().filter { !it.state.isFinished }.map { it.id }.toSet())
            BackupSchedule.following(context,repo,current,anchor.plusSeconds(7*86400))
            assertEquals("A different source occurrence must still schedule",3,jobs().count { !it.state.isFinished })
            enable();val replacement=generation();assertNotEquals(current,replacement)
            BackupSchedule.following(context,repo,replacement,anchor)
            assertEquals("Replacement generation needs its own following request",2,jobs().count { !it.state.isFinished })
            assertTrue(jobs().filter { !it.state.isFinished }.none { it.id in accepted })
        }
    }

    @Test fun concurrentFollowingRetriesCannotAppendDuplicateRequests()=runBlocking {
        isolated {
            enable();val current=generation();val original=jobs().single { !it.state.isFinished }.id
            val anchor=Instant.now().plusSeconds(3*86400)
            coroutineScope {
                val first=async(start=CoroutineStart.UNDISPATCHED){BackupSchedule.following(context,repo,current,anchor)}
                val retry=async(start=CoroutineStart.UNDISPATCHED){BackupSchedule.following(context,repo,current,anchor)}
                first.await();retry.await()
            }
            val accepted=jobs().filter { !it.state.isFinished }.map { it.id }.toSet()
            assertTrue(original in accepted)
            assertEquals("Concurrent retries appended duplicate following work",2,accepted.size)
        }
    }

    @android.annotation.SuppressLint("RestrictedApi")
    @Test fun homeZoneChangesDoNotMoveAnExistingSchedule()=runBlocking {
        isolated {
            fun queuedAt(id:UUID)=Instant.ofEpochMilli((work as androidx.work.impl.WorkManagerImpl).workDatabase.workSpecDao().getWorkSpec(id.toString())!!.input.getLong("scheduledAt",-1))
            suspend fun newSchedule(zone:ZoneId) {
                val before=Instant.now();enable();val after=Instant.now()
                val at=queuedAt(jobs().single { !it.state.isFinished }.id)
                val low=com.saldovault.core.BackupCadence.initial(before,zone,LocalTime.of(7,15),"weekly",2,DayOfWeek.WEDNESDAY,31)
                val high=com.saldovault.core.BackupCadence.initial(after,zone,LocalTime.of(7,15),"weekly",2,DayOfWeek.WEDNESDAY,31)
                assertTrue("Queued occurrence must use $zone: $at",at>=low&&at<=high)
            }
            val ny=ZoneId.of("America/New_York");repo.setting("homeTimezone",ny.id);newSchedule(ny)
            assertEquals("America/New_York",repo.metadata(listOf("setting")).setting("backupZone",""))
            repo.setting("homeTimezone","Asia/Tokyo");newSchedule(ny)
            assertEquals("Editing an enabled schedule must retain its zone","America/New_York",repo.metadata(listOf("setting")).setting("backupZone",""))
            val original=jobs().single { !it.state.isFinished }.id;val anchor=queuedAt(original);val before=Instant.now()
            BackupSchedule.following(context,repo,generation(),anchor)
            val expected=com.saldovault.core.BackupCadence.following(anchor,before,ny,LocalTime.of(7,15),"weekly",2,31)
            assertEquals(expected,queuedAt(jobs().single { !it.state.isFinished&&it.id!=original }.id))
            BackupSchedule.disable(context,repo);newSchedule(ZoneId.of("Asia/Tokyo"))
            assertEquals("A newly enabled schedule uses the current home zone","Asia/Tokyo",repo.metadata(listOf("setting")).setting("backupZone",""))
        }
    }

    @Test fun followingUsesFreshCadenceAndNetworkSettings()=runBlocking {
        isolated {
            enable();val generation=generation();val original=jobs().single { !it.state.isFinished }.id
            repo.db.withTransaction { repo.setting("backupUnit","daily");repo.setting("backupEvery","3");repo.setting("backupDay","1");repo.setting("backupTime","09:30");repo.setting("backupWifi","false") }
            val anchor=Instant.now().plusSeconds(3*86400);val before=Instant.now()
            val expected=com.saldovault.core.BackupCadence.following(anchor,before,ZoneId.of(repo.metadata(listOf("setting")).setting("backupZone","Africa/Cairo")),LocalTime.of(9,30),"daily",3,1)
            BackupSchedule.following(context,repo,generation,anchor)
            val after=Instant.now();val next=jobs().single { !it.state.isFinished&&it.id!=original }
            assertEquals(NetworkType.CONNECTED,next.constraints.requiredNetworkType)
            assertTrue(next.initialDelayMillis in (Duration.between(after,expected).toMillis()-50)..(Duration.between(before,expected).toMillis()+50))
            assertEquals(2,jobs().count { !it.state.isFinished })
        }
    }

    @Test fun failedSecretWriteDisablesAndCancelsTheAttemptWithoutChangingLedger()=runBlocking {
        isolated {
            enable();val old=generation();val original=jobs().single { !it.state.isFinished }.id
            val file=java.io.File(context.noBackupFilesDir,"backup-secret.v1");val sealed=file.readBytes()
            val blocked=java.io.File(context.noBackupFilesDir,"backup-secret.v1.new")
            assertFalse("Requires no outstanding secret write",blocked.exists());assertTrue(blocked.mkdir())
            val password="Synthetic rejected schedule".toCharArray()
            try {
                var failed=false
                try { BackupSchedule.enable(context,repo,time="08:00",unit="daily",every=1,weekday=1,day=1,wifi=false,password=password) }
                catch(_:java.io.IOException){failed=true}
                assertTrue("The native secret-write failure must reach its caller",failed)
                assertTrue(password.all { it=='\u0000' });assertFalse(enabled());assertNotEquals(old,generation())
                assertEquals(WorkInfo.State.CANCELLED,work.getWorkInfoById(original).get(10,TimeUnit.SECONDS)?.state)
                assertTrue(jobs().none { !it.state.isFinished });assertArrayEquals(sealed,file.readBytes())
            }finally { assertTrue(blocked.delete());password.fill('\u0000');sealed.fill(0) }
        }
    }

    @Test fun alreadyCancelledEnableWipesSecretWithoutChangingTheSchedule()=runBlocking {
        isolated {
            val before=repo.metadata(listOf("setting"));val password="Synthetic cancelled schedule".toCharArray()
            val job=launch(start=CoroutineStart.UNDISPATCHED) {
                currentCoroutineContext()[Job]!!.cancel()
                try { BackupSchedule.enable(context,repo,time="08:00",unit="daily",every=1,weekday=1,day=1,wifi=false,password=password);fail("Cancelled Enable returned success") }
                catch(_:CancellationException){}
            }
            job.join();assertTrue("Cancelled Enable retained its secret buffer",password.all { it=='\u0000' })
            assertEquals(before.documents,repo.metadata(listOf("setting")).documents)
            assertTrue(jobs().none { !it.state.isFinished })
        }
    }

    @Test fun invalidScheduleFieldsStayInTheLocalizedValidationClass()=runBlocking {
        isolated {
            enable();val before=repo.metadata(listOf("setting"));val original=jobs().single { !it.state.isFinished }.id
            for((time,weekday) in listOf("not-a-time" to 1,"08:00" to 8)) {
                val password="Synthetic invalid schedule".toCharArray();var rejected=false
                try { BackupSchedule.enable(context,repo,time=time,unit="daily",every=1,weekday=weekday,day=1,wifi=true,password=password) }
                catch(_:IllegalArgumentException){rejected=true}
                assertTrue("Invalid schedule fields must use the localized validation class",rejected)
                assertTrue(password.all { it=='\u0000' });assertEquals(before.documents,repo.metadata(listOf("setting")).documents)
                assertEquals(listOf(original),jobs().filter { !it.state.isFinished }.map { it.id })
            }
        }
    }

    @Test fun cancellationAcrossSettingsCommitCannotLeaveAnEnabledUnqueuedGeneration()=runBlocking {
        isolated {
            for(committed in listOf(true,false)) {
                BackupSchedule.disable(context,repo);enable()
                val before=repo.metadata(listOf("setting"));val old=generation();val original=jobs().single { !it.state.isFinished }.id
                val file=java.io.File(context.noBackupFilesDir,"backup-secret.v1");val sealed=file.readBytes()
                val queue=java.util.concurrent.LinkedBlockingQueue<Runnable>()
                val dispatcher=object:CoroutineDispatcher() {
                    override fun dispatch(context:kotlin.coroutines.CoroutineContext,block:Runnable){queue.add(block)}
                }
                val gate=CompletableDeferred<Unit>();val held=CompletableDeferred<Unit>()
                val blocker=if(committed)null else async(Dispatchers.IO) { repo.db.withTransaction { held.complete(Unit);gate.await() } }
                if(blocker!=null)held.await()
                val password="Synthetic cancelled transaction".toCharArray()
                val attempt=async(dispatcher) { BackupSchedule.enable(context,repo,time="08:00",unit="daily",every=1,weekday=1,day=1,wifi=false,password=password) }
                fun drain() {
                    val until=System.nanoTime()+TimeUnit.SECONDS.toNanos(20)
                    while(!attempt.isCompleted&&System.nanoTime()<until)queue.poll(100,TimeUnit.MILLISECONDS)?.run()
                    assertTrue("Owned Enable did not complete while draining its dispatcher",attempt.isCompleted)
                }
                val result=runCatching {
                    requireNotNull(queue.poll(10,TimeUnit.SECONDS)){"Enable did not start"}.run()
                    if(committed) {
                        val continuation=requireNotNull(queue.poll(10,TimeUnit.SECONDS)){"Room did not queue its completion"}
                        assertNotEquals("Requires the real committed generation before caller resumption",old,generation())
                        attempt.cancel();continuation.run()
                    }else { attempt.cancel();gate.complete(Unit) }
                    drain();try { attempt.await();fail("Cancelled Enable returned success") }catch(_:CancellationException){}
                    assertTrue(password.all { it=='\u0000' });assertArrayEquals(sealed,file.readBytes())
                    if(committed) { assertFalse("Committed but cancelled Enable must turn its generation off",enabled());assertTrue(jobs().none { !it.state.isFinished }) }
                    else { assertEquals(before.documents,repo.metadata(listOf("setting")).documents);assertEquals(listOf(original),jobs().filter { !it.state.isFinished }.map { it.id }) }
                }
                val cleanup=runCatching { withContext(NonCancellable) { gate.complete(Unit);blocker?.cancelAndJoin();attempt.cancel();drain();attempt.join();password.fill('\u0000');sealed.fill(0) } }
                if(result.isFailure)cleanup.exceptionOrNull()?.let { result.exceptionOrNull()!!.addSuppressed(it) }else cleanup.getOrThrow()
                result.getOrThrow()
            }
        }
    }
}
