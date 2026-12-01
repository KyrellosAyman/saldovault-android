package com.saldovault.app

import android.Manifest
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.speech.DiaryAudio
import com.saldovault.app.speech.DiaryService
import com.saldovault.core.VoiceNoteLimit
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VoiceNoteCaptureTest {
    @Test fun recordingStopsAtTwoMinutesAndNeedsExplicitApprovalForTranscription()=runBlocking {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val app=context.applicationContext as VaultApp
        val repo=app.repository
        withTimeout(20000) { app.scope.coroutineContext[Job]!!.children.toList().forEach { it.join() } }
        val before=repo.snapshot()
        val known=before.docs("voice").map { it.id }.toSet()
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName,Manifest.permission.RECORD_AUDIO)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.startForegroundService(Intent(it,DiaryService::class.java).setAction("start")) }
            withTimeout(20000) { while((DiaryService.liveNote.value?.samples ?: 0)==0) delay(40) }
            withTimeout(145000) { while(DiaryService.liveNote.value!=null) delay(100) }
            val note=repo.metadata(listOf("voice")).docs("voice").single { it.id !in known }
            val payload=JSONObject(note.payload)
            assertEquals("interrupted",payload.getString("status"))
            assertTrue(payload.getBoolean("reviewAudio"))
            assertEquals("",payload.getString("transcript"))
            val duration=payload.getInt("durationSamples")
            assertTrue(duration in (115*VoiceNoteLimit.sampleRate)..VoiceNoteLimit.maxSamples)
            val frames=repo.dao.documentsByPrefix("voicechunk","chunk:${note.id}:%")
            assertEquals(duration,frames.sumOf { JSONObject(it.payload).getInt("newSamples") })
            assertTrue(frames.all { JSONObject(it.payload).getString("status")=="queued" })
            assertEquals(before.entries,repo.snapshot().entries)
            DiaryAudio.discardVoiceNote(context,repo,note.id)
            assertNull(repo.dao.document(note.id))
            assertTrue(repo.dao.documentsByPrefix("voicechunk","chunk:${note.id}:%").isEmpty())
            assertEquals(before.entries,repo.snapshot().entries)
        }
    }
}
