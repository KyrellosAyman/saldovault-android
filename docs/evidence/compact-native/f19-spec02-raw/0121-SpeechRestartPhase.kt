package com.saldovault.app

import android.Manifest
import android.app.ActivityManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.speech.DiaryService
import com.saldovault.core.FinancialParser
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.UUID

/** Run prepare, host force-stop, then verify in a new process on the synthetic debug AVD. */
@RunWith(AndroidJUnit4::class)
class SpeechRestartPhase {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private fun reportFile():File {
        assertTrue(Build.HARDWARE in listOf("ranchu","goldfish"))
        assertNotEquals(PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        require(Regex("[a-z0-9-]{1,40}").matches(label))
        return File(context.filesDir,"qa-$label-restart.json")
    }
    private fun hash(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
    private suspend fun ledger():String=repo.db.withTransaction {
        val s=repo.snapshot()
        val entries=s.entries.sortedBy { it.id }.map { it.copy(postings=it.postings.sortedWith(compareBy({ p->p.accountId },{ p->p.currency.name },{ p->p.signedMinor },{ p->p.categoryId?:"" }))) }
        hash((s.accounts.sortedBy { it.id }.toString()+entries.toString()).toByteArray(Charsets.UTF_8))
    }
    @Test fun prepareInterruptedQueues():Unit=runBlocking {
        val output=reportFile();assertFalse("Use a fresh fixture label",output.exists())
        withTimeout(20000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        repo.seed()
        assertFalse(repo.snapshot().docs("voice").any { JSONObject(it.payload).optString("status") in listOf("recording","processing") })
        val wav=File(context.filesDir,"jfk.wav").readBytes()
        assertEquals("e970188761c259e25ecbdaff084ceed899aad022e021fd33b8e228982c73aeb5",hash(wav))
        val buffer=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);var offset=12;var raw:ByteArray?=null
        while(offset+8<=wav.size) {
            val n=buffer.getInt(offset+4);require(n>=0&&offset+8L+n<=wav.size)
            if(String(wav,offset,4)=="data"){raw=wav.copyOfRange(offset+8,offset+8+n);break}
            offset+=8+n+n%2
        }
        val pcm=requireNotNull(raw);assertEquals(352000,pcm.size)
        val report=JSONObject().put("preparePid",Process.myPid()).put("ledger",ledger()).put("sessions",JSONArray())
        val secrets=DeviceSecrets(context)
        try {
            for(status in listOf("processing","recording"))for(warning in listOf(false,true)) {
                val id=UUID.randomUUID().toString();val dir=File(context.noBackupFilesDir,"voice/$id");assertTrue(dir.mkdirs())
                val voice=JSONObject().put("status",status).put("startedAt",System.currentTimeMillis()).put("transcript","")
                if(warning)voice.put("error","Final audio could not be saved")
                val item=JSONObject().put("id",id).put("originalStatus",status).put("captureWarning",warning).put("files",JSONArray())
                val prefix=if(status=="processing"&&!warning)"And so my fellow Americans"else""
                voice.put("transcript",prefix);item.put("originalTranscript",prefix)
                for(index in 0..1) {
                    val start=index*256000;val bytes=pcm.copyOfRange(start,minOf(start+256000,pcm.size))
                    val file=File(dir,"$index.pcm.aes");file.writeBytes(secrets.seal(bytes));bytes.fill(0)
                    item.getJSONArray("files").put(JSONObject().put("path",file.absolutePath).put("sha256",hash(file.readBytes())))
                    val chunk=JSONObject().put("session",id).put("sequence",index).put("path",file.absolutePath).put("status",if(index==0&&prefix.isNotBlank())"done"else"queued").put("startSample",start/2).put("newSamples",minOf(256000,pcm.size-start)/2).put("overlapSamples",0)
                    if(index==0&&prefix.isNotBlank()){chunk.put("transcript",prefix);item.put("completedChunk",chunk.toString())}
                    repo.dao.document(DocumentRow("chunk:$id:$index","voicechunk",chunk.toString()))
                }
                repo.dao.document(DocumentRow(id,"voice",voice.toString()));report.getJSONArray("sessions").put(item)
                output.writeText(report.toString(2))
            }
        }finally{pcm.fill(0);wav.fill(0)}
        val sessions=report.getJSONArray("sessions")
        for(i in 0 until sessions.length()){val item=sessions.getJSONObject(i);assertEquals(item.getString("originalStatus"),JSONObject(requireNotNull(repo.dao.document(item.getString("id"))).payload).getString("status"))}
        assertEquals(report.getString("ledger"),ledger())
    }
    @Test fun verifyRestartAndResumeSavedQueues():Unit=runBlocking {
        val output=reportFile();val report=JSONObject(output.readText());report.put("verifyPid",Process.myPid())
        assertNotEquals("Host must stop the prepared process",report.getInt("preparePid"),Process.myPid())
        val sessions=report.getJSONArray("sessions");assertEquals(4,sessions.length())
        val oldLock=repo.snapshot().setting("appLock","false")
        val manager=context.getSystemService(ActivityManager::class.java);var ownedService=false
        assertFalse(manager.getRunningServices(20).any { it.service.className==DiaryService::class.java.name })
        fun retained(item:JSONObject) { val files=item.getJSONArray("files");for(i in 0 until files.length()){val f=files.getJSONObject(i);assertEquals(f.getString("sha256"),hash(File(f.getString("path")).readBytes()))} }
        suspend fun completedChunkRetained(item:JSONObject) { if(item.has("completedChunk"))assertEquals(item.getString("completedChunk"),requireNotNull(repo.dao.document("chunk:${item.getString("id")}:0")).payload) }
        try {
            withTimeout(20000){while((0 until sessions.length()).any { JSONObject(requireNotNull(repo.dao.document(sessions.getJSONObject(it).getString("id"))).payload).optString("status")!="interrupted" })delay(25)}
            for(i in 0 until sessions.length()) {
                val item=sessions.getJSONObject(i);val j=JSONObject(requireNotNull(repo.dao.document(item.getString("id"))).payload)
                item.put("afterStartup",j);retained(item);completedChunkRetained(item)
                assertEquals(item.getString("originalTranscript"),j.getString("transcript"))
            }
            output.writeText(report.toString(2))
            for(i in 0 until sessions.length()) {
                val item=sessions.getJSONObject(i);val j=item.getJSONObject("afterStartup")
                if(item.getBoolean("captureWarning"))assertEquals("Final audio could not be saved",j.optString("error"))
                else if(item.getString("originalStatus")=="processing")assertFalse("Processing interruption must not invent a capture failure",j.has("error"))
                else assertEquals("Capture was interrupted. Saved audio can be resumed.",j.getString("error"))
                if(item.getString("originalStatus")=="processing") {
                    assertEquals("Processing paused. Saved audio can be resumed.",j.getString("processingError"))
                    assertEquals("توقف التفريغ مؤقتاً. يمكنك استكمال الصوت المحفوظ.",voiceFailureMessage(j.getString("processingError"),true))
                }
            }
            assertEquals(report.getString("ledger"),ledger());repo.setting("appLock","false")
            ActivityScenario.launch(MainActivity::class.java).use { scenario->
                for(i in 0 until sessions.length()) {
                    val item=sessions.getJSONObject(i);val id=item.getString("id")
                    ownedService=true
                    scenario.onActivity { it.startForegroundService(Intent(it,DiaryService::class.java).setAction("resume").putExtra("session",id)) }
                    var completed:JSONObject
                    withTimeout(120000) { do { delay(25);completed=JSONObject(requireNotNull(repo.dao.document(id)).payload) }while(completed.optString("status") !in listOf("ready","partial")) }
                    completed=JSONObject(requireNotNull(repo.dao.document(id)).payload)
                    assertEquals(if(item.getString("originalStatus")=="recording"||item.getBoolean("captureWarning"))"partial"else"ready",completed.getString("status"))
                    assertFalse(completed.has("processingError"));assertTrue(completed.getString("transcript").isNotBlank())
                    assertTrue(completed.getString("transcript").startsWith(item.getString("originalTranscript")));completedChunkRetained(item)
                    val chunks=repo.dao.documentsByPrefix("voicechunk","chunk:$id:%");assertEquals(2,chunks.size);assertTrue(chunks.all { JSONObject(it.payload).getString("status")=="done" })
                    val source="source:"+FinancialParser.fingerprint("voice:$id")
                    assertEquals(completed.getString("transcript"),JSONObject(requireNotNull(repo.dao.document(source)).payload).getString("text"))
                    assertTrue(repo.dao.documentsByPrefix("candidate","candidate:$source:%").all { !JSONObject(it.payload).optBoolean("provisional") })
                    retained(item);assertEquals(report.getString("ledger"),ledger());item.put("afterResume",completed).put("evidenceAndLedgerRetained",true)
                    withTimeout(20000){while(manager.getRunningServices(20).any { it.service.className==DiaryService::class.java.name })delay(25)}
                    ownedService=false
                    output.writeText(report.toString(2))
                }
            }
            report.put("allPassed",true)
        }catch(e:Throwable){report.put("failure",e.javaClass.name+": "+e.message);throw e}
        finally{
            if(ownedService) {
                context.stopService(Intent(context,DiaryService::class.java))
                report.put("ownedServiceStopped",withTimeoutOrNull(20000){while(manager.getRunningServices(20).any { it.service.className==DiaryService::class.java.name })delay(25);true}==true)
            }
            repo.setting("appLock",oldLock);output.writeText(report.toString(2))
        }
    }
}
