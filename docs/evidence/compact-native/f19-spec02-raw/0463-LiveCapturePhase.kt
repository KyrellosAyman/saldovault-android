package com.saldovault.app

import android.Manifest
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.speech.DiaryAudio
import com.saldovault.app.speech.DiaryService
import androidx.room.withTransaction
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.security.MessageDigest

/** Explicit emulator-only microphone phase; virtual silence is not speech accuracy evidence. */
class LiveCapturePhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private fun waitFor(check:suspend ()->Boolean)=ui.waitUntil(120000){runBlocking { check() }}
    @Suppress("DEPRECATION") private fun serviceRunning()=context.getSystemService(ActivityManager::class.java).getRunningServices(Int.MAX_VALUE).any { it.service.className==DiaryService::class.java.name }

    @Test fun englishRecordingStopsAndReleasesService()=capture(false,true)
    @Test fun arabicRecordingHasLocalizedNotificationAndStops()=capture(true,true)
    @Test fun rapidStartStopDoesNotLeaveRecordingOrIdleService()=capture(false,false)

    private fun permissionCheckpoint():File {
        check(Build.VERSION.SDK_INT>=33&&Build.HARDWARE in listOf("ranchu","goldfish"))
        check(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(context.packageManager.getPackageInfo(context.packageName,0).longVersionCode==25L)
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("lifecycleLabel"))
        require(Regex("[a-z0-9-]{1,32}").matches(label))
        return File(context.filesDir,"qa-perm03-$label-before.json")
    }
    private fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
    private suspend fun ledgerDigest():String=repo.db.withTransaction {
        val s=repo.snapshot()
        val entries=s.entries.sortedBy { it.id }.map { it.copy(postings=it.postings.sortedWith(compareBy({ p->p.accountId },{ p->p.currency.name },{ p->p.signedMinor },{ p->p.categoryId?:"" }))) }
        digest((s.accounts.sortedBy { it.id }.toString()+"\n"+entries.toString()).toByteArray(Charsets.UTF_8))
    }
    /** Ordered baseline, external Maestro/fault, readback. Never run these as an unordered class. */
    @Test fun preparePermissionRevocation():Unit=runBlocking {
        val output=permissionCheckpoint();check(!output.exists()) { "Use a new lifecycle label" }
        repo.seed();assertFalse(serviceRunning())
        val s=repo.snapshot()
        assertFalse(s.docs("voice").any { JSONObject(it.payload).optString("status") in listOf("recording","processing") })
        val voices=JSONArray(s.docs("voice").map { JSONObject().put("id",it.id).put("sha256",digest(it.toString().toByteArray(Charsets.UTF_8))) })
        val audio=JSONArray(s.docs("voicechunk").map {
            val j=JSONObject(it.payload);val file=DiaryAudio.path(context,j.getString("session"),j.getString("path"))
            check(s.docs("voice").any { voice->voice.id==j.getString("session") })
            JSONObject().put("id",it.id).put("rowSha256",digest(it.toString().toByteArray(Charsets.UTF_8))).put("path",file.path).put("sha256",digest(file.readBytes()))
        })
        output.writeText(JSONObject().put("ledger",ledgerDigest()).put("entryCount",s.entries.size).put("voices",voices).put("audio",audio).toString())
    }
    @Test fun verifyPermissionRevocation():Unit=runBlocking {
        val checkpoint=permissionCheckpoint();val before=JSONObject(checkpoint.readText())
        val expected=requireNotNull(InstrumentationRegistry.getArguments().getString("expectedVoiceStatus"))
        require(expected in listOf("interrupted","partial","ready"))
        val output=File(context.filesDir,checkpoint.name.removeSuffix("-before.json")+"-$expected-verified.json")
        check(!output.exists()) { "Do not replay a completed verification" }
        assertFalse("No service during readback; external stop proof is separate",serviceRunning())
        assertEquals(before.getString("ledger"),ledgerDigest())
        val s=repo.snapshot();assertEquals(before.getInt("entryCount"),s.entries.size)
        val old=before.getJSONArray("voices");val ids=(0 until old.length()).map { old.getJSONObject(it).getString("id") }.toSet()
        for(i in 0 until old.length()) {
            val item=old.getJSONObject(i);assertEquals(item.getString("sha256"),digest(requireNotNull(repo.dao.document(item.getString("id"))).toString().toByteArray(Charsets.UTF_8)))
        }
        val audio=before.getJSONArray("audio")
        val oldChunks=(0 until audio.length()).map { audio.getJSONObject(it).getString("id") }.toSet()
        assertEquals(oldChunks,s.docs("voicechunk").filter { JSONObject(it.payload).getString("session") in ids }.map { it.id }.toSet())
        for(i in 0 until audio.length()) {
            val item=audio.getJSONObject(i)
            assertEquals(item.getString("rowSha256"),digest(requireNotNull(repo.dao.document(item.getString("id"))).toString().toByteArray(Charsets.UTF_8)))
            assertEquals(item.getString("sha256"),digest(File(item.getString("path")).readBytes()))
        }
        val voice=s.docs("voice").filter { it.id !in ids }.single()
        assertTrue(s.docs("voicechunk").all { JSONObject(it.payload).getString("session") in ids+voice.id })
        assertEquals(expected,JSONObject(voice.payload).getString("status"))
        val chunks=s.docs("voicechunk").filter { JSONObject(it.payload).getString("session")==voice.id }
        assertTrue("Retain at least one real encrypted capture window",chunks.isNotEmpty())
        var pcmBytes=0L
        for(chunk in chunks){val bytes=DiaryAudio.read(context,chunk);try{pcmBytes+=bytes.size}finally{bytes.fill(0)}}
        assertTrue(pcmBytes>0)
        output.writeText(JSONObject().put("verified",true).put("entriesUnchanged",s.entries.size).put("newSessions",1).put("status",expected).put("encryptedChunks",chunks.size).put("decryptedPcmBytes",pcmBytes).put("priorVoicesAndAudioPreserved",true).put("virtualMicrophoneOnly",true).toString(2))
    }

    private fun capture(ar:Boolean,waitForChunk:Boolean) {
        assertTrue("Dedicated emulator only",Build.HARDWARE in listOf("ranchu","goldfish"))
        for(permission in listOf(Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS))assertEquals("Grant explicit phase prerequisite: $permission",PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(permission))
        val previous=runBlocking { repo.snapshot().docs("voice").map { it.id }.toSet() }
        val before=runBlocking { repo.snapshot().entries.size }
        assertFalse("Another recording must not be interrupted",serviceRunning())
        runBlocking { repo.seed();repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",if(ar)"light"else"dark");repo.setting("appLock","false");repo.setting("privacyScreen","false") }
        fun text(en:String,arabic:String)=if(ar)arabic else en
        var id:String?=null
        ActivityScenario.launch(MainActivity::class.java).use { scenario->
            try {
                ui.waitUntil(120000){ui.onAllNodesWithTag("nav-more").fetchSemanticsNodes().isNotEmpty()}
                ui.onNodeWithTag("nav-more").performClick()
                ui.onNodeWithText(text("Voice diary","اليومية الصوتية")).performScrollTo().performClick()
                ui.onNodeWithText(text("Start recording","بدء التسجيل")).performScrollTo().performClick()
                waitFor { repo.snapshot().docs("voice").any { it.id !in previous } }
                id=runBlocking { repo.snapshot().docs("voice").single { it.id !in previous }.id }
                val notifications=context.getSystemService(NotificationManager::class.java)
                ui.waitUntil(30000){notifications.activeNotifications.any { it.id==500 }}
                val notification=notifications.activeNotifications.single { it.id==500 }.notification
                assertEquals(text("Voice diary","اليومية الصوتية"),notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
                assertEquals(text("Recording on this phone","جارٍ التسجيل على هذا الهاتف"),notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
                assertEquals(text("Stop","إيقاف"),notification.actions.single().title.toString())
                if(waitForChunk)waitFor { repo.dao.documentsByPrefix("voicechunk","chunk:$id:%").isNotEmpty() }
                ui.onNodeWithText(text("Stop recording","إيقاف التسجيل")).performScrollTo().performClick()
                ui.waitUntil(5000){runBlocking { JSONObject(requireNotNull(repo.dao.document(id!!)).payload).optString("status")!="recording" } }
                waitFor { JSONObject(requireNotNull(repo.dao.document(id!!)).payload).optString("status") in setOf("ready","partial","interrupted") }
                ui.waitUntil(30000){!serviceRunning()&&notifications.activeNotifications.none { it.id==500 }}
                val row=runBlocking { JSONObject(requireNotNull(repo.dao.document(id!!)).payload) }
                assertEquals("Capture/inference must finish successfully", "ready",row.optString("status"))
                assertEquals("Voice must never auto-post money",before,runBlocking { repo.snapshot().entries.size })
                ui.onNodeWithText(text("Start recording","بدء التسجيل")).assertIsEnabled()
                File(context.filesDir,"qa-dev16-capture-${if(ar)"ar"else"en"}-${if(waitForChunk)"chunk"else"rapid"}.json").writeText(JSONObject().put("session",id).put("status",row.optString("status")).put("notificationTitle",notification.extras.getCharSequence(Notification.EXTRA_TITLE)).put("notificationAction",notification.actions.single().title).put("serviceStopped",!serviceRunning()).put("virtualMicrophoneOnly",true).toString(2))
            }finally {
                scenario.onActivity { it.stopService(Intent(it,DiaryService::class.java)) }
                ui.waitUntil(30000){!serviceRunning()}
                id?.let { session->runBlocking {
                    if(JSONObject(requireNotNull(repo.dao.document(session)).payload).optString("status") in setOf("ready","partial")) {
                        DiaryAudio.remove(context,repo,session);repo.dao.deleteDocument(session)
                    }
                } }
            }
        }
    }
}
