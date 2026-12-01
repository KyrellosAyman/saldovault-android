package com.saldovault.app

import android.content.pm.ApplicationInfo
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.DeviceSecrets
import com.saldovault.app.data.DocumentRow
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class VoiceLanguageModeTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun selectedLanguageIsSavedEvenWhenUiIsEnglishAndSilenceCreatesNoEntry() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(Build.HARDWARE in listOf("ranchu", "goldfish"))
        check(context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
        val app = context.applicationContext as VaultApp
        val repo = app.repository
        val id = UUID.randomUUID().toString()
        val audio = File(context.noBackupFilesDir, "voice/$id/00000000.pcm.aes")
        val original = ByteArray(32_000)
        val sealed = DeviceSecrets(context).seal(original)
        val before = runBlocking {
            withTimeout(20_000) { app.scope.coroutineContext[Job]!!.children.toList().forEach { it.join() } }
            repo.seed()
            repo.setting("language", "en")
            repo.setting("hideAmounts", "false")
            val state = repo.snapshot()
            check(audio.parentFile!!.mkdirs())
            audio.writeBytes(sealed)
            repo.dao.document(DocumentRow(id, "voice", JSONObject().put("status", "interrupted")
                .put("startedAt", System.currentTimeMillis()).put("transcript", "").put("reviewAudio", true)
                .put("durationSamples", 16_000).toString()))
            repo.dao.document(DocumentRow("chunk:$id:0", "voicechunk", JSONObject().put("session", id)
                .put("sequence", 0).put("path", audio.absolutePath).put("status", "queued")
                .put("startSample", 0).put("newSamples", 16_000).put("overlapSamples", 0).toString()))
            state
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                ui.waitUntil(120_000) { ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty() }
                ui.onNodeWithTag("nav-more").performClick()
                ui.onNodeWithText("Voice diary").performScrollTo().performClick()
                ui.onNodeWithTag("voice-language").performScrollTo().assertIsDisplayed().performClick()
                ui.onNodeWithTag("voice-language-mixed").assertDoesNotExist()
                ui.onNodeWithTag("voice-language-auto").assertIsDisplayed()
                ui.onNodeWithTag("voice-language-ar").performClick()
                ui.onNodeWithText("Spoken language · Arabic").assertIsDisplayed()
                ui.onNodeWithTag("voice-note-transcribe").performScrollTo().performClick()
                ui.waitUntil(90_000) {
                    runBlocking { repo.dao.document(id)?.let { JSONObject(it.payload).optString("status") == "ready" } == true }
                }
                runBlocking {
                    val result = JSONObject(requireNotNull(repo.dao.document(id)).payload)
                    assertEquals("ar", result.getString("voiceLanguage"))
                    assertEquals("", result.getString("transcript"))
                    assertEquals(before.entries, repo.snapshot().entries)
                    assertEquals(before.docs("candidate"), repo.snapshot().docs("candidate"))
                    assertEquals(before.docs("source"), repo.snapshot().docs("source"))
                }
                org.junit.Assert.assertArrayEquals(sealed, audio.readBytes())
            }
        } finally {
            sealed.fill(0)
            runBlocking {
                repo.dao.deleteDocument("chunk:$id:0")
                repo.dao.deleteDocument(id)
            }
            audio.delete()
            audio.parentFile?.delete()
        }
    }
}
