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
    @Test fun recordingStopsAtTwoMinutesAndTranscribesAutomatically()=runBlocking {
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
            // Live decoding must finish at least one chunk before the microphone stops.
            withTimeout(60000) { while((DiaryService.liveNote.value?.processedSamples ?: 0)==0) delay(100) }
            // Background the Activity; the foreground service should finish capture and decode without a tap.
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.DESTROYED)
            withTimeout(145000) { while(DiaryService.liveNote.value!=null) delay(100) }
            val note=withTimeout(240000) {
                var found=repo.metadata(listOf("voice")).docs("voice").single { it.id !in known }
                while(JSONObject(found.payload).optString("status")=="processing") {
                    delay(100);found=requireNotNull(repo.dao.document(found.id))
                }
                found
            }
            val payload=JSONObject(note.payload)
            assertEquals("ready",payload.getString("status"))
            assertFalse(payload.optBoolean("reviewAudio"))
            val duration=payload.getInt("durationSamples")
            assertTrue(duration in (115*VoiceNoteLimit.sampleRate)..VoiceNoteLimit.maxSamples)
            val frames=repo.dao.documentsByPrefix("voicechunk","chunk:${note.id}:%")
            assertEquals(duration,frames.sumOf { JSONObject(it.payload).getInt("newSamples") })
            assertTrue(frames.all { JSONObject(it.payload).getString("status")=="done" })
            assertEquals(duration,payload.getInt("processedSamples"))
            assertEquals(before.entries,repo.snapshot().entries)
            DiaryAudio.remove(context,repo,note.id)
            assertNotNull(repo.dao.document(note.id))
            assertTrue(repo.dao.documentsByPrefix("voicechunk","chunk:${note.id}:%").isEmpty())
            assertEquals(before.entries,repo.snapshot().entries)
        }
    }

    @Test fun manualStopFinalizesWithoutActivityAndRetainsCompletedChunks()=runBlocking {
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
            withTimeout(60000) { while((DiaryService.liveNote.value?.processedSamples ?: 0)==0) delay(100) }
            val id=repo.metadata(listOf("voice")).docs("voice").single { it.id !in known }.id
            val done=repo.dao.documentsByPrefix("voicechunk","chunk:$id:%").filter { JSONObject(it.payload).optString("status")=="done" }
            assertTrue(done.isNotEmpty())
            // Manual stop, then immediately remove the UI. No Transcribe tap.
            scenario.onActivity { it.startService(Intent(it,DiaryService::class.java).setAction("stop")) }
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.DESTROYED)
            val completed=withTimeout(240000) {
                var j=JSONObject(requireNotNull(repo.dao.document(id)).payload)
                while(j.optString("status") in setOf("recording","processing")) {
                    delay(100);j=JSONObject(requireNotNull(repo.dao.document(id)).payload)
                }
                j
            }
            assertEquals("ready",completed.getString("status"))
            assertEquals(completed.getInt("durationSamples"),completed.getInt("processedSamples"))
            val chunks=repo.dao.documentsByPrefix("voicechunk","chunk:$id:%")
            assertTrue(chunks.all { JSONObject(it.payload).getString("status")=="done" })
            done.forEach { assertEquals(it.payload,requireNotNull(repo.dao.document(it.id)).payload) }
            assertEquals(before.entries,repo.snapshot().entries)
            DiaryAudio.remove(context,repo,id)
        }
    }
}
