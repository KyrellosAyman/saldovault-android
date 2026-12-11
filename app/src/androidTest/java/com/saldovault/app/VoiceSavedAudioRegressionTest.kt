package com.saldovault.app

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.DeviceSecrets
import com.saldovault.app.data.DocumentRow
import com.saldovault.app.speech.DiaryAudio
import com.saldovault.app.speech.DiaryService
import com.saldovault.app.speech.VoiceLanguage
import com.saldovault.core.VoiceDecodePolicy
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/** Native speech through the same private decoder, encrypted queue and foreground
 * service used for the owner's saved notes. Silence/tone tests cannot pass this gate. */
@RunWith(AndroidJUnit4::class)
class VoiceSavedAudioRegressionTest {
    @Test fun englishVoiceProgressAndFinalTranscript() = exercise("english", VoiceLanguage.ENGLISH, false, true)
    @Test fun arabicVoiceProgressAndFinalTranscript() = exercise("arabic", VoiceLanguage.ARABIC, true, false)
    @Test fun mixedVoiceProgressAndFinalTranscript() = exercise("mixed", VoiceLanguage.AUTOMATIC, true, true)

    @Test fun additionalArabicOne() = exercise("arabic1", VoiceLanguage.AUTOMATIC, false, false)
    @Test fun additionalArabicTwo() = exercise("arabic2", VoiceLanguage.AUTOMATIC, false, false)
    @Test fun additionalMixedOne() = exercise("mixed1", VoiceLanguage.AUTOMATIC, false, false)
    @Test fun additionalMixedTwo() = exercise("mixed2", VoiceLanguage.AUTOMATIC, false, false)

    private fun exercise(name: String, language: VoiceLanguage, arabic: Boolean, latin: Boolean): Unit = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        // Explicit opt-in permits the owner's disposable physical Firebase Test Lab
        // device, never a production wallet. The target must always be debuggable.
        val disposablePhysical = InstrumentationRegistry.getArguments().getString("physicalVoiceRegression") == "true"
        check((Build.HARDWARE in listOf("ranchu", "goldfish") || disposablePhysical) &&
            context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
        val app = context.applicationContext as VaultApp
        val repo = app.repository
        withTimeout(20_000) { app.scope.coroutineContext[Job]!!.children.toList().forEach { it.join() } }
        val before = repo.snapshot()
        // Test-Lab runs only against a fresh, synthetic debug installation.
        if (disposablePhysical) assertTrue("Use a dedicated empty test installation", before.entries.isEmpty())
        val fixtureDir = File(context.filesDir, "voice-regression")
        fun readFixture(file: String): ByteArray {
            val staged = File(fixtureDir, file)
            return if (staged.isFile) staged.readBytes()
            else instrumentation.context.assets.open("voice-regression/$file").use { it.readBytes() }
        }
        val fixture = JSONObject(String(readFixture("manifest.json"), Charsets.UTF_8)).getJSONObject(name)
        val pcm = readFixture("$name.pcm")
        assertEquals(fixture.getString("pcmSha256"), MessageDigest.getInstance("SHA-256").digest(pcm).joinToString("") { "%02x".format(it) })
        assertTrue(pcm.size in 32000..3_840_000 && pcm.size % 2 == 0)
        val id = UUID.randomUUID().toString()
        val dir = File(context.noBackupFilesDir, "voice/$id").apply { check(mkdirs()) }
        val chunks = mutableListOf<String>()
        try {
            repo.dao.document(DocumentRow(id, "voice", JSONObject().put("status", "interrupted")
                .put("startedAt", System.currentTimeMillis()).put("transcript", "").put("reviewAudio", true)
                .put("durationSamples", pcm.size / 2).put("processedSamples", 0).toString()))
            val windows=com.saldovault.core.SpeechWindows()
            val samples=java.nio.ByteBuffer.wrap(pcm).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val frame=ShortArray(512)
            var sequence=0
            suspend fun store(slice:com.saldovault.core.AudioSlice) {
                val bytes=java.nio.ByteBuffer.allocate(slice.samples.size*2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                slice.samples.forEach(bytes::putShort)
                val raw=bytes.array()
                check(VoiceDecodePolicy.validPcmByteCount(raw.size))
                val file=File(dir,"$sequence.pcm.aes")
                try { file.writeBytes(DeviceSecrets(context).seal(raw)) } finally { raw.fill(0);slice.samples.fill(0) }
                val chunkId = "chunk:$id:$sequence"
                chunks += chunkId
                repo.dao.document(DocumentRow(chunkId, "voicechunk", JSONObject().put("session", id)
                    .put("sequence", sequence).put("path", file.absolutePath).put("status", "queued")
                    .put("startSample",slice.startSample).put("newSamples",slice.newSamples)
                    .put("overlapSamples",slice.overlapSamples).put("startsAfterPause",slice.startsAfterPause).toString()))
                sequence++
            }
            while(samples.remaining()>=512) {
                samples.get(frame)
                windows.accept(frame,com.saldovault.core.VoiceNoteLimit.rms(frame,512)>=0.006f)?.let { store(it) }
            }
            val tail=ShortArray(samples.remaining())
            samples.get(tail)
            windows.finish(tail)?.let { store(it) }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { it.startForegroundService(Intent(it, DiaryService::class.java).setAction("resume")
                    .putExtra("session", id).putExtra(VoiceLanguage.extra, language.id)) }
                // Foreground service must keep working after the Activity is destroyed.
                scenario.moveToState(Lifecycle.State.DESTROYED)
                withTimeout(15_000) {
                    while (JSONObject(requireNotNull(repo.dao.document(id)).payload).optString("status") == "interrupted" && DiaryService.activeSessionId != id) delay(50)
                }
                val complete = withTimeout(240_000) {
                    var row = JSONObject(requireNotNull(repo.dao.document(id)).payload)
                    var latest = 0
                    while (row.optString("status") in setOf("processing", "interrupted") &&
                        (row.optString("status") != "interrupted" || DiaryService.activeSessionId == id)) {
                        val progress = row.optInt("processedSamples")
                        assertTrue("Progress regressed", progress >= latest)
                        latest = progress
                        delay(150)
                        row = JSONObject(requireNotNull(repo.dao.document(id)).payload)
                    }
                    row
                }
                assertEquals("Native decoding did not finish: ${complete.optString("processingError")}", "ready", complete.getString("status"))
                assertEquals(pcm.size / 2, complete.getInt("processedSamples"))
                assertEquals(pcm.size / 2, complete.getInt("durationSamples"))
                val transcript = complete.getString("transcript")
                // Diagnostic only. Seven smoke clips cannot certify a language.
                fun words(value:String)=java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFKC)
                    .lowercase(java.util.Locale.ROOT).replace(Regex("""[\p{M}ـ]"""),"")
                    .split(Regex("""[\p{P}\p{S}\s]+""")).filter { it.isNotEmpty() }
                val expected=words(fixture.getString("reference"))
                val heard=words(transcript)
                var distance=IntArray(heard.size+1){it}
                for((i,word) in expected.withIndex()) {
                    val next=IntArray(heard.size+1)
                    next[0]=i+1
                    for(j in heard.indices)next[j+1]=minOf(next[j]+1,distance[j+1]+1,distance[j]+if(word==heard[j])0 else 1)
                    distance=next
                }
                instrumentation.sendStatus(0,android.os.Bundle().apply {
                    putString("voice_word_errors","$name edits=${distance.last()} referenceWords=${expected.size}")
                })
                assertTrue("Real speech produced no transcript", transcript.isNotBlank())
                if (arabic) assertTrue("Arabic script missing from real speech", transcript.any { it in '\u0600'..'\u06ff' && it.isLetter() })
                if (latin) assertTrue("English script missing from real speech", transcript.any { it in 'A'..'Z' || it in 'a'..'z' })
                if (name == "english") assertTrue("English speech did not retain expected words", transcript.contains("fellow", true) && transcript.contains("country", true))
                assertTrue(chunks.all { JSONObject(requireNotNull(repo.dao.document(it)).payload).optString("status") == "done" })
                assertEquals(before.entries, repo.snapshot().entries)
                assertFalse(complete.has("processingError"))
            }
        } finally {
            pcm.fill(0)
            // Retain test evidence even on failure. Only remove original audio on
            // a successful terminal status so a live service cannot race cleanup.
            val row=repo.dao.document(id)
            if (row != null && JSONObject(row.payload).optString("status") == "ready") DiaryAudio.remove(context, repo, id)
        }
    }
}
