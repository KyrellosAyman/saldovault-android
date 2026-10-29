package com.saldovault.app

import android.Manifest
import android.app.ActivityManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.speech.*
import com.saldovault.core.FinancialParser
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.UUID

/** Prerequisites: dedicated synthetic emulator, microphone denied, pinned public JFK fixture. */
@RunWith(AndroidJUnit4::class)
class HybridDiaryServicePhase {
    @Test fun pausedEncryptedBacklogResumesWithoutPostingMoney()=exercise(false)
    @Test fun resumedBacklogPreservesExistingCaptureFailure()=exercise(true)
    private fun exercise(captureFailure:Boolean):Unit=runBlocking {
        assertTrue(Build.HARDWARE in listOf("ranchu","goldfish"))
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        assertNotEquals(PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,40}").matches(label))
        val output=File(context.filesDir,"qa-$label-${if(captureFailure)"capture-warning"else"service"}.json");assertFalse(output.exists())
        val repo=(context.applicationContext as VaultApp).repository;val before=repo.snapshot()
        assertFalse("Do not interrupt a pre-existing diary",before.docs("voice").any { JSONObject(it.payload).optString("status") in listOf("recording","processing") })
        val oldLock=before.setting("appLock","false");val oldAttention=before.setting("speechAttention","")
        val wav=File(context.filesDir,"jfk.wav").readBytes()
        assertEquals("e970188761c259e25ecbdaff084ceed899aad022e021fd33b8e228982c73aeb5",MessageDigest.getInstance("SHA-256").digest(wav).joinToString(""){"%02x".format(it)})
        val buffer=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);var offset=12;var raw:ByteArray?=null
        while(offset+8<=wav.size) {
            val n=buffer.getInt(offset+4);require(n>=0&&offset+8L+n<=wav.size)
            if(String(wav,offset,4)=="data"){raw=wav.copyOfRange(offset+8,offset+8+n);break}
            offset+=8+n+n%2
        }
        val pcm=requireNotNull(raw);assertEquals(352000,pcm.size)
        val id=UUID.randomUUID().toString();val source="source:"+FinancialParser.fingerprint("voice:$id")
        val dir=File(context.noBackupFilesDir,"voice/$id");assertTrue(dir.mkdirs())
        val files=mutableListOf<File>();val report=JSONObject().put("scope","Encrypted prerecorded queue/pause/resume; not live capture or long-session acceptance").put("session",id)
        var unchanged=false
        suspend fun status()=JSONObject(requireNotNull(repo.dao.document(id)).payload).optString("status")
        suspend fun done()=repo.dao.documentsByPrefix("voicechunk","chunk:$id:%").count { JSONObject(it.payload).optString("status")=="done" }
        try {
            repo.setting("appLock","false")
            val voice=JSONObject().put("status","interrupted").put("startedAt",System.currentTimeMillis()).put("transcript","")
            if(captureFailure)voice.put("error","Final audio could not be saved")
            repo.dao.document(DocumentRow(id,"voice",voice.toString()))
            val secrets=DeviceSecrets(context)
            repeat(12) { index->
                val file=File(dir,"$index.pcm.aes");file.writeBytes(secrets.seal(pcm));files+=file
                repo.dao.document(DocumentRow("chunk:$id:$index","voicechunk",JSONObject().put("session",id).put("sequence",index).put("path",file.absolutePath).put("status","queued").put("startSample",index*pcm.size/2).put("newSamples",pcm.size/2).put("overlapSamples",0).toString()))
            }
            ActivityScenario.launch(MainActivity::class.java).use { scenario->
                scenario.onActivity { it.startForegroundService(Intent(it,DiaryService::class.java).setAction("resume").putExtra("session",id)) }
                withTimeout(60000){while(done()==0&&status()!="ready")delay(10)}
                val beforePause=done();report.put("doneBeforePause",beforePause);assertTrue(beforePause in 1..11)
                scenario.onActivity { it.startService(Intent(it,DiaryService::class.java).setAction("stop")) }
                withTimeout(20000){while(status()!="interrupted")delay(25)}
                val manager=context.getSystemService(ActivityManager::class.java)
                withTimeout(20000){while(manager.getRunningServices(20).any { it.service.className==DiaryService::class.java.name })delay(25)}
                val paused=done();report.put("doneAtPause",paused);assertTrue(paused in beforePause..11)
                val stoppedText=JSONObject(requireNotNull(repo.dao.document(id)).payload).getString("transcript")
                assertTrue(stoppedText.isNotBlank());assertTrue(files.all { it.isFile&&it.length()>pcm.size })
                report.put("encryptedEvidenceRetainedAtPause",true);output.writeText(report.toString(2))
                scenario.onActivity { it.startForegroundService(Intent(it,DiaryService::class.java).setAction("resume").putExtra("session",id)) }
                withTimeout(20000){while(status()=="interrupted")delay(10)}
                withTimeout(120000){while(status() !in listOf("ready","partial")) { assertNotEquals("interrupted",status());delay(50) } }
                assertEquals(if(captureFailure)"partial"else"ready",status())
                assertEquals(12,done())
                val completed=JSONObject(requireNotNull(repo.dao.document(id)).payload);assertTrue(completed.getString("transcript").contains("ask",ignoreCase=true))
                assertFalse(completed.has("processingError"))
                if(captureFailure)assertEquals("Final audio could not be saved",completed.getString("error"))else assertFalse(completed.has("error"))
                report.put("captureWarningPreserved",captureFailure)
                val evidence=JSONObject(requireNotNull(repo.dao.document(source)).payload);assertEquals(completed.getString("transcript"),evidence.getString("text"))
                val candidates=repo.dao.documentsByPrefix("candidate","candidate:$source:%")
                assertTrue(candidates.all { !JSONObject(it.payload).optBoolean("provisional") })
                val after=repo.snapshot();assertEquals(before.entries,after.entries)
                assertEquals(before.accounts.associate { it.id to before.balance(it.id) },after.accounts.associate { it.id to after.balance(it.id) })
                unchanged=true;report.put("allTwelveDone",true).put("ledgerAndBalancesUnchanged",true).put("candidateCount",candidates.size)
            }
        }catch(e:Throwable){report.put("failure",e.javaClass.name+": "+e.message);throw e}
        finally {
            context.stopService(Intent(context,DiaryService::class.java));pcm.fill(0);wav.fill(0)
            val manager=context.getSystemService(ActivityManager::class.java)
            val stopped=withTimeoutOrNull(20000){while(manager.getRunningServices(20).any { it.service.className==DiaryService::class.java.name })delay(25);true}==true
            report.put("serviceStopped",stopped)
            if(unchanged&&stopped&&!report.has("failure")) {
                repo.dao.documentsByPrefix("candidate","candidate:$source:%").forEach { repo.dao.deleteDocument(it.id) }
                repo.dao.documentsByPrefix("voicechunk","chunk:$id:%").forEach { repo.dao.deleteDocument(it.id) }
                repo.dao.deleteDocument(source);repo.dao.deleteDocument(id)
                files.forEach { check(it.delete()) };check(dir.delete())
                report.put("ownedFixtureRemoved",true)
            }else report.put("failedOrActiveFixturePreserved",true)
            repo.setting("appLock",oldLock);repo.setting("speechAttention",oldAttention);output.writeText(report.toString(2))
            if(unchanged)assertTrue("Service must stop before fixture cleanup",stopped)
        }
    }
}
