package com.saldovault.app

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.speech.BoundaryModel
import com.saldovault.app.speech.DiaryRecognizer
import com.saldovault.app.speech.WhisperNative
import com.saldovault.core.AudioSlice
import com.saldovault.core.SpeechWindows
import com.saldovault.core.TranscriptJoiner
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.util.concurrent.atomic.AtomicReference

/**
 * LAB-ONLY. Three reproducible multi-entry cases (MultiEntrySpec) built from EXISTING sha-verified synthetic fixtures plus
 * generated digital silence. The concatenation is NOT passed to the recognizer as one clip. It goes through the production
 * pipeline pieces in the production order, as DiaryService does:
 *
 *   512-sample frames -> production silero VAD (WhisperNative.vadOpen / speechProbability >= 0.5) -> core SpeechWindows
 *   (pause-aware cuts, 1 s overlap) -> DiaryRecognizer.transcribe per window (production routing + engine) ->
 *   TranscriptJoiner.append -> FinancialParser.parse (the candidate parser CaptureService.ingest calls).
 *
 * STAGE COVERAGE. Exercised: frame loop shape, VAD, SpeechWindows, DiaryRecognizer (route + engine), TranscriptJoiner,
 * FinancialParser. NOT exercised (stated, not claimed): AudioRecord capture, AES chunk sealing and AtomicFile storage, the
 * Room chunk queue, CaptureService.ingest (dedup, date hints, ledger duplicate match, candidate persistence), draft/confirm UI.
 * Not real voice, not real room noise, no real speaker.
 *
 * ASSERTIONS. (1) The case exercised the cut mechanics it was designed for (window count, first-window size). (2) Every entry
 * appears as ONE parser candidate with the exact kind, amount and currency, in order, with no extra amount. Missing context is
 * never filled in: the parser has two currencies configured and no instruments, so a currency can only come from words heard.
 * Recognition failures are expected to fail (2); the log lines WINDOW / ENTRY_* are the evidence either way.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class MultiEntryProductionPathTest {
    companion object {
        val recognizer = AtomicReference<DiaryRecognizer?>()
        val started = System.nanoTime()
    }
    private fun spent() = (System.nanoTime() - started) / 1e9

    @Test fun c00_evaluatorControls() {
        val bad = MultiEntrySpec.controls()
        bad.forEach { Log.e(DualHarness.TAG, "CONTROL FAILURE $it") }
        assertTrue("evaluator controls failed: $bad", bad.isEmpty())
    }

    @Test fun c01_construct() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        recognizer.set(DualHarness.timed("multi-construct", DualHarness.CONSTRUCT_TIMEOUT_S) { DiaryRecognizer(ctx) })
    }

    @Test fun c02_ME1() = runCase(0)
    @Test fun c03_ME2() = runCase(1)
    @Test fun c04_ME3() = runCase(2)

    @Test fun c99_cleanup() {
        val r = recognizer.get() ?: throw AssertionError("c01 did not complete")
        DualHarness.timed("multi-cleanup", DualHarness.CLEANUP_TIMEOUT_S) { r.close(); true }
    }

    private fun runCase(index: Int) {
        val case = MultiEntrySpec.CASES[index]
        val r = recognizer.get() ?: throw AssertionError("c01 construct did not complete; ${case.id} unobserved")
        assertTrue("time budget spent before ${case.id}", spent() <= DualHarness.CLASS_BUDGET_S)
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val pcm = MultiEntrySpec.concat(case, case.pieces.map { it.fixture }.distinct().associateWith { DualHarness.fixtureShorts(it) })
        assertEquals("pinned concatenated PCM sha256 for ${case.id}", case.pcmSha256, DualHarness.pcmSha(pcm))
        Log.i(DualHarness.TAG, "CASE ${case.id} samples=${pcm.size} seconds=${pcm.size / 16000.0} pcmSha=${case.pcmSha256} intent=${case.intent}")
        Log.i(DualHarness.TAG, "STAGE_COVERAGE exercised=[frames,silero-vad,SpeechWindows,DiaryRecognizer(route+engine),TranscriptJoiner,FinancialParser] notExercised=[AudioRecord,AES-chunk-storage,Room-queue,CaptureService.ingest,confirm-UI]")

        // Production frame loop (DiaryService.record): 512-sample frames, speech = probability >= 0.5, tail via finish().
        val vad = WhisperNative.vadOpen(BoundaryModel.ensure(ctx).absolutePath)
        assertTrue("silero VAD must open (production falls back to fixed windows otherwise, which would not test pause cuts)", vad != 0L)
        val slices = ArrayList<AudioSlice>()
        var usedFallback = false
        try {
            val windows = SpeechWindows(); val frame = ShortArray(512); val floats = FloatArray(512)
            var pos = 0; var useVad = true
            while (pos + 512 <= pcm.size) {
                pcm.copyInto(frame, 0, pos, pos + 512)
                var speech = true
                if (useVad) {
                    for (i in frame.indices) floats[i] = frame[i] / 32768f
                    val p = WhisperNative.speechProbability(vad, floats)
                    if (p.isFinite() && p in 0f..1f) speech = p >= 0.5f else { useVad = false; usedFallback = true }
                }
                windows.accept(frame, speech)?.let { slices += it }
                pos += 512
            }
            windows.finish(pcm.copyOfRange(pos, pcm.size))?.let { slices += it }
        } finally { WhisperNative.vadClose(vad) }

        var transcript = ""
        val th = DualHarness.threads()
        for ((i, s) in slices.withIndex()) {
            assertTrue("time budget spent inside ${case.id} window $i", spent() <= DualHarness.CLASS_BUDGET_S)
            val window = DualHarness.toFloats(s.samples)
            val out = DualHarness.timed("${case.id} window $i", onTimeout = { r.cancel() }) {
                val bytes = r.transcribe(window, th)
                Pair(bytes?.let { String(it, Charsets.UTF_8).trim() }, r.lastRoute)
            }
            val route = out.second
            Log.i(DualHarness.TAG, "WINDOW ${case.id} idx=$i startSample=${s.startSample} newSamples=${s.newSamples} overlapSamples=${s.overlapSamples} " +
                "branch=${route?.branch} ar=${route?.arProb} en=${route?.enProb} margin=${route?.margin} ambiguous=${route?.ambiguous} reason=${route?.reason} text=${out.first}")
            assertNotNull("${case.id} window $i produced no transcript (route=${route?.reason})", out.first)
            transcript = TranscriptJoiner.append(transcript, out.first!!)
        }
        Log.i(DualHarness.TAG, "TRANSCRIPT ${case.id} text=$transcript")
        val candidates = MultiEntrySpec.parse(transcript)
        candidates.forEachIndexed { i, c -> Log.i(DualHarness.TAG, "CANDIDATE ${case.id} #$i kind=${c.kind} amount=${c.amount?.minor} currency=${c.amount?.currency} raw=${c.rawAmount} issues=${c.issues.sorted()}") }
        val res = MultiEntrySpec.evaluate(case.entries, candidates)
        res.matched.forEach { Log.i(DualHarness.TAG, "ENTRY_MATCH ${case.id} $it") }
        res.missing.forEach { Log.i(DualHarness.TAG, "ENTRY_MISSING ${case.id} $it") }
        res.extra.forEach { Log.i(DualHarness.TAG, "ENTRY_EXTRA ${case.id} $it") }
        res.withoutAmount.forEach { Log.i(DualHarness.TAG, "ENTRY_NO_AMOUNT ${case.id} $it") }

        val failures = ArrayList<String>()
        if (usedFallback) failures += "VAD fell back to fixed windows"
        if (slices.size != case.expectedWindows) failures += "windows=${slices.size}, designed for ${case.expectedWindows}"
        case.expectedFirstWindowNewSamples?.let { if (slices.firstOrNull()?.newSamples != it) failures += "first window newSamples=${slices.firstOrNull()?.newSamples}, designed for $it" }
        if (!res.pass) failures += "entries missing=${res.missing} extra=${res.extra}"
        Log.i(DualHarness.TAG, "CASE_RESULT ${case.id} windows=${slices.size} entriesMatched=${res.matched.size}/${case.entries.size} extra=${res.extra.size} failures=$failures")
        assertTrue("${case.id}: $failures", failures.isEmpty())
    }
}
