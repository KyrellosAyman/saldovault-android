package com.saldovault.app

import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.speech.DiaryRecognizer
import com.saldovault.app.speech.VoiceLanguage
import com.saldovault.core.FinancialParser
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

/** Speech benchmark of the Android recognizer using public audio on a disposable offline emulator. */
@RunWith(AndroidJUnit4::class)
class VoiceAccuracyPhase {
    private fun financialFields(text: String): JSONObject {
        val candidate = FinancialParser.parse(text, emptyList(), emptyList(), emptyList()).singleOrNull()
            ?: return JSONObject()
        return JSONObject().put("amount", candidate.amount?.minor).put("currency", candidate.amount?.currency?.name)
            .put("kind", candidate.kind?.name).put("method", candidate.method?.name)
    }

    @Test fun evaluatePublicSpeech() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(Build.HARDWARE in listOf("ranchu", "goldfish"))
        check(context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
        val fixture = File(context.filesDir, "voice-accuracy")
        val clips = JSONArray(File(fixture, "manifest.json").readText())
        val expected = InstrumentationRegistry.getArguments().getString("publicFixtureCount")?.toInt() ?: 25
        check(expected in listOf(25, 76) && clips.length() == expected)
        val runs = JSONArray()
        val report = JSONObject().put("sdk", Build.VERSION.SDK_INT)
            .put("abi", Build.SUPPORTED_ABIS.first()).put("scope", "Public speech diagnostics")
            .put("runs", runs)
        val output = File(context.filesDir, "voice-accuracy-result.json")
        check(!output.exists())
        try {
            DiaryRecognizer(context).use { recognizer ->
                for (index in 0 until clips.length()) {
                    val clip = clips.getJSONObject(index)
                    val name = clip.getString("file")
                    check(Regex("[a-z0-9-]+\\.pcm").matches(name))
                    val bytes = File(fixture, name).readBytes()
                    check(bytes.isNotEmpty() && bytes.size <= 3_840_000 && bytes.size % 2 == 0)
                    val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                    check(digest == clip.getString("sha256"))
                    val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                    val samples = FloatArray(bytes.size / 2) { buffer.short / 32768f }
                    bytes.fill(0)
                    try {
                        val preferred = VoiceLanguage.fromId(clip.getString("preferredLanguage"))
                        val modes = if (preferred == VoiceLanguage.AUTOMATIC) listOf("automatic" to preferred)
                            else listOf("automatic" to VoiceLanguage.AUTOMATIC, "selected" to preferred)
                        for ((label, mode) in modes) {
                            val started = SystemClock.elapsedRealtimeNanos()
                            val text = recognizer.transcribe(samples, 2, mode)
                            val elapsed = (SystemClock.elapsedRealtimeNanos() - started) / 1e6
                            try {
                                val transcript = text?.toString(Charsets.UTF_8).orEmpty().trim()
                                val row = JSONObject(clip.toString())
                                    .put("model", label).put("mode", mode.id)
                                    .put("transcript", transcript)
                                    .put("complete", transcript.isNotBlank() && transcript != "[BLANK_AUDIO]")
                                    .put("elapsedMs", elapsed)
                                if (clip.has("expectedFields")) {
                                    row.put("financialFields", financialFields(transcript))
                                    row.put("fieldsFromReference", financialFields(clip.getString("reference")))
                                }
                                runs.put(row)
                            } finally {
                                text?.fill(0)
                            }
                        }
                    } finally { samples.fill(0f) }
                    output.writeText(report.toString())
                }
                for (mode in VoiceLanguage.entries) {
                    check(recognizer.transcribe(FloatArray(16_000), 2, mode)?.isEmpty() == true)
                    check(recognizer.transcribe(floatArrayOf(Float.NaN), 2, mode) == null)
                }
                recognizer.cancel()
                check(recognizer.transcribe(floatArrayOf(0.1f, 0.2f), 2, VoiceLanguage.AUTOMATIC) == null)
            }
        } finally {
            output.writeText(report.toString())
        }
    }
}
