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
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.io.File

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
