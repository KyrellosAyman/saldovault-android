package com.saldovault.app

import android.os.Build
import android.os.Process
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import com.saldovault.app.data.*
import com.saldovault.app.integration.BACKUP_SCHEDULE_INTERRUPTED
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Explicit synthetic prepare/force-stop/verify phases; never select the whole class. */
@RunWith(AndroidJUnit4::class)
class BackupStartupPhase {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val app get()=context.applicationContext as VaultApp
    private val repo get()=app.repository
    private val keys=listOf("backupGeneration","backupEnabled","backupLastError")
    private fun file(suffix:String):File {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        require(Regex("[a-z0-9-]{1,32}").matches(label))
        return File(context.filesDir,"qa-job01-c2-$label-$suffix.json")
    }
    private suspend fun startup() { withTimeout(20000){app.scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }} }
    private fun noWork()=assertTrue("Requires no active Drive schedule",WorkManager.getInstance(context).getWorkInfosForUniqueWork("drive-backup").get(10,TimeUnit.SECONDS).none { !it.state.isFinished })
    private fun sealedHash():String {
        val base=File(context.noBackupFilesDir,"backup-secret.v1")
        assertFalse(File(base.path+".bak").exists());assertFalse(File(base.path+".new").exists())
        return if(!base.exists())"absent"else MessageDigest.getInstance("SHA-256").digest(base.readBytes()).joinToString(""){"%02x".format(it)}
    }
    @Test fun prepareEnabledScheduleWithoutQueuedWork():Unit=runBlocking {
        val oracle=file("private");val ready=file("ready");assertFalse(oracle.exists());assertFalse(ready.exists());assertFalse(file("result").exists())
        startup();noWork()
        val s=repo.metadata(listOf("setting"))
        assertEquals("en",s.setting("language","en"));assertEquals("dark",s.setting("theme","dark"));assertEquals("false",s.setting("backupEnabled","false"))
        assertFalse(repo.metadata(listOf("voice")).docs("voice").any { JSONObject(it.payload).optString("status") in listOf("recording","processing") })
        val before=repo.fingerprint()
        val generation=UUID.randomUUID().toString();val report=JSONObject().put("preparePid",Process.myPid()).put("generation",generation).put("sealedHash",sealedHash())
        repo.db.withTransaction {
            assertEquals("Records changed before fixture preparation",before,repo.fingerprint())
            assertEquals("Schedule changed before fixture preparation",keys.map { key->s.documents.firstOrNull { it.id=="setting:$key" } },keys.map { repo.dao.document("setting:$it") })
            report.put("fingerprint",before).put("rows",JSONArray(keys.map { key->repo.dao.document("setting:$key")?.let { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt) } }))
            oracle.writeText(report.toString())
            repo.setting("backupGeneration",generation);repo.setting("backupEnabled","true");repo.setting("backupLastError","")
        }
        noWork();assertEquals("true",repo.metadata(listOf("setting")).setting("backupEnabled","false"))
        val marker=JSONObject().put("pid",Process.myPid()).put("ready",true).put("scope","Injected orphan schedule, awaiting actual host force-stop")
        val atomic=android.util.AtomicFile(ready);val output=atomic.startWrite()
        try { output.write(marker.toString().toByteArray(Charsets.UTF_8));atomic.finishWrite(output) }catch(e:Exception){atomic.failWrite(output);throw e}
        withTimeout(120000){awaitCancellation()}
    }
    @Test fun verifyAutomaticStartupAndRestoreOwnedSettings():Unit=runBlocking {
        val report=JSONObject(file("private").readText());assertFalse(file("result").exists());startup()
        assertNotEquals("Host must stop the prepared process",report.getInt("preparePid"),Process.myPid());noWork()
        val s=repo.metadata(listOf("setting"))
        assertEquals("false",s.setting("backupEnabled","true"));assertNotEquals(report.getString("generation"),s.setting("backupGeneration",""));assertEquals(BACKUP_SCHEDULE_INTERRUPTED,s.setting("backupLastError",""))
        val repaired=keys.associateWith { key->s.documents.firstOrNull { it.id=="setting:$key" } }
        assertEquals(report.getString("sealedHash"),sealedHash())
        repo.db.withTransaction {
            assertEquals("Schedule changed before fixture cleanup",repaired,keys.associateWith { repo.dao.document("setting:$it") })
            val rows=report.getJSONArray("rows")
            for(i in keys.indices)if(rows.isNull(i))repo.dao.deleteDocument("setting:${keys[i]}")else {
                val row=rows.getJSONObject(i);repo.dao.document(DocumentRow(row.getString("id"),row.getString("kind"),row.getString("payload"),row.getLong("updatedAt")))
            }
            assertEquals("Foreign writes roll back fixture cleanup",report.getString("fingerprint"),repo.fingerprint())
        }
        file("result").writeText(JSONObject().put("preparePid",report.getInt("preparePid")).put("verifyPid",Process.myPid()).put("scheduleOff",true).put("generationRotated",true).put("sealedSecretPreserved",true).put("fullFingerprintRestored",true).put("scope","Injected orphan plus actual app process stop/start; not power loss or every enable crash boundary").toString(2))
    }
}
