package com.saldovault.app

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.speech.BoundaryModel
import com.saldovault.app.speech.WhisperNative
import com.saldovault.core.SpeechWindows
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * LAB-ONLY, VAD-only (no recognizer, no model load beyond silero), cheap. Separate from any production fix.
 * QUESTION: what per-frame silero probabilities does the DEVICE produce for ME1 and eg-ar-en-1, and are they repeatable across fresh VAD sessions?
 * Host replica (x86) shows: ME1 should cut under B/C; eg-ar-en-1 should have ~59/72 speech frames; device logged ME1 no cut and eg-ar-en-1 0/72.
 * For each clip: REPEATS fresh vadOpen sessions (production frame loop, p>=0.5), log every frame probability (3 decimals), speech count,
 * longest quiet run, quiet run after the last speech frame, and PROD/B/C SpeechWindows layouts. Pure logging: assertions cover infrastructure
 * only (VAD opens, finite probabilities). Device causality of any difference is NOT asserted here.
 * Run it on a build WITH and (if wanted) WITHOUT the vadOpen reset patch to separate the defect from other causes.
 */
@RunWith(AndroidJUnit4::class)
class VadFlagTraceDiagnosticTest {
    private val REPEATS = 3
    private val settings = listOf(Triple("PROD", 64000, 15), Triple("B_2s_22f", 32000, 22), Triple("C_2s_15f", 32000, 15))

    private fun trace(label: String, pcm: ShortArray) {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val model = BoundaryModel.ensure(ctx).absolutePath
        for (rep in 0 until REPEATS) {
            val vad = WhisperNative.vadOpen(model)
            assertTrue("silero VAD must open", vad != 0L)
            val n = pcm.size / 512
            val probs = FloatArray(n); val frame = ShortArray(512); val floats = FloatArray(512)
            try {
                for (i in 0 until n) {
                    pcm.copyInto(frame, 0, i * 512, i * 512 + 512)
                    for (k in frame.indices) floats[k] = frame[k] / 32768f
                    probs[i] = WhisperNative.speechProbability(vad, floats)
                }
            } finally { WhisperNative.vadClose(vad) }
            assertTrue("$label rep$rep non-finite or out-of-range probability", probs.all { it.isFinite() && it in 0f..1f })
            val flags = BooleanArray(n) { probs[it] >= 0.5f }
            var longest = 0; var run = 0; var lastSpeech = -1
            for (i in 0 until n) { if (flags[i]) { lastSpeech = i; run = 0 } else { run++; if (run > longest) longest = run } }
            val layouts = settings.joinToString(" ") { (name, minS, q) ->
                val w = SpeechWindows(minS, q); val out = ArrayList<String>(); val f = ShortArray(512); var pos = 0; var i = 0
                while (pos + 512 <= pcm.size) { pcm.copyInto(f, 0, pos, pos + 512); w.accept(f, flags[i])?.let { out += "${it.startSample}+${it.newSamples}" }; pos += 512; i++ }
                w.finish(pcm.copyOfRange(pos, pcm.size))?.let { out += "${it.startSample}+${it.newSamples}" }
                "$name=n${out.size}[${out.joinToString(",")}]"
            }
            Log.i(DualHarness.TAG, "VADTRACE $label rep=$rep frames=$n speech=${flags.count { it }} longestQuietRun=$longest quietAfterLastSpeech=${n - 1 - lastSpeech} firstSpeechFrame=${flags.indexOfFirst { it }} $layouts")
            Log.i(DualHarness.TAG, "VADPROBS $label rep=$rep " + probs.joinToString(" ") { "%.3f".format(it) })
        }
    }

    @Test fun t01_traces() {
        val me1 = MultiEntrySpec.CASES.first { it.id.startsWith("ME1") }
        val pcm = MultiEntrySpec.concat(me1, me1.pieces.map { it.fixture }.distinct().associateWith { DualHarness.fixtureShorts(it) })
        assertEquals("pinned ME1 PCM", me1.pcmSha256, DualHarness.pcmSha(pcm))
        trace("eg-ar-en-1", DualHarness.fixtureShorts("eg-ar-en-1"))   // first, as in the run14 order
        trace("ME1", pcm)
        trace("ctrl-en-pure", DualHarness.fixtureShorts("ctrl-en-pure"))
        trace("eg-ar-en-1-again", DualHarness.fixtureShorts("eg-ar-en-1"))
    }
}
