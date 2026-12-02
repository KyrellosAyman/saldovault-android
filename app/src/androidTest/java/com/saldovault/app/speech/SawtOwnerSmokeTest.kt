package com.saldovault.app.speech

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(AndroidJUnit4::class)
class SawtOwnerSmokeTest {
    @Test
    fun ownerModelTranscribesBothLanguagesOnAndroid() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        assumeTrue(InstrumentationRegistry.getArguments().getString("runSawtOwnerSmoke") == "true")
        val context = instrumentation.targetContext
        assertTrue(SawtPack.supported)
        assertNotNull(SawtPack.installed(context))
        val fixtures = File(context.noBackupFilesDir, "sawt-qa")
        val manifest = JSONArray(File(fixtures, "manifest.json").readText())
        assertEquals(6, manifest.length())
        val groups = mutableSetOf<String>()
        SawtRecognizer(context).use { decoder ->
            for (i in 0 until manifest.length()) {
                val row = manifest.getJSONObject(i)
                val group = row.getString("group")
                assertTrue(groups.add(group))
                val raw = File(fixtures, row.getString("pcm")).readBytes()
                assertTrue(raw.isNotEmpty() && raw.size % 2 == 0)
                val input = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
                val samples = FloatArray(raw.size / 2) { input.short / 32768f }
                val result = requireNotNull(decoder.transcribe(samples, 3, row.getBoolean("arabic")))
                    .toString(Charsets.UTF_8)
                assertTrue("Expected speech for $group", result.isNotBlank())
                val arabicResult = result.any { it in '\u0600'..'\u06ff' }
                assertEquals("Expected the requested script for $group", row.getBoolean("arabic"), arabicResult)
            }
            decoder.cancel()
            assertEquals(null, decoder.transcribe(FloatArray(16000), 1, true))
        }
    }
}
