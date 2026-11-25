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
 * LAB-ONLY comparative SEGMENTATION diagnostic. No production behavior change: production still constructs SpeechWindows() with the
 * shipped rule (64000 samples buffered and 15 quiet 512-frames). This class only constructs extra SpeechWindows(min, quiet) instances.
 *
 * QUESTION. ME1 (run 13) lost a whole Arabic entry because one English-routed window held both entries. Would a shorter
 * pause-cut floor give each short entry its own window, WITHOUT fragmenting single entries or making routing worse?
 *
 * BOUNDED WORKLOAD (no engine comparison, no oracle):
 *  - Real silero VAD flags are computed ONCE per clip (production frame loop, one VAD session per clip as DiaryService does).
 *  - The same flags drive three settings: PROD (64000/15), B (32000/22 = 2.0 s floor, 704 ms pause), C (32000/15 = 2.0 s floor, 480 ms pause).
 *  - c02: all 20 existing fixtures are re-windowed under each setting (cheap, no recognition). A fixture whose window count under B or C
 *    is larger than under PROD is FRAGMENTED: only those fixtures are then recognized (PROD windows vs the setting's windows) and the
 *    joined transcript, parse and the UNCHANGED strict CodeSwitchScorer result are logged, labelled STRICT_DIAG (not user accuracy).
 *  - c03: the 3 multi-entry cases of MultiEntrySpec run through every setting; identical windows are recognized once (cache) and every
 *    window logs route probabilities, margin, ambiguous flag and reason (low-mass windows are counted, not hidden).
 *  - Primary criteria: real entry survival (entries matched), correct currency (matching needs kind+amount+currency from ONE
 *    candidate), false duplication (EXTRA candidates). Latin-script brand tokens in the strict scorer are secondary.
 *
 * DECISION RULE (fixed before the run). Adopt a shorter floor only if, versus PROD: ME1 recovers its missing entry, AND no single-entry
 * fixture is fragmented, AND no ME case loses an entry or gains an extra candidate, AND low-mass window count does not grow materially.
 * Otherwise keep the 4 s floor and move to an intra-window design. Synthetic TTS with digital silence only; not real voice or room noise.
 *
 * NOT covered (stated): a cut that lands INSIDE a continuous entry (forced 8 s cut / overlap re-hearing), real hesitation in real speech,
 * the multilingual Whisper-ar question.
 *
 * Failure handling matches the other lab classes: failed windows are logged and the rest continue; one aggregate assert at the end covers
 * only infrastructure failures (VAD cannot open or fell back, window call failures, budget), never recognition quality.
 * Runs in the same instrumentation process as the other lab classes only if selected; native registry rule applies (claim/release).
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class SegmentationFloorDiagnosticTest {
    data class Setting(val name: String, val minSamples: Int, val quiet: Int)
    data class Rec(val text: String?, val route: com.saldovault.core.LanguageRouter.Route?, val failure: String?)

    companion object {
        const val WHO = "SegmentationFloorDiagnosticTest"
        val SETTINGS = listOf(Setting("PROD", 64000, 15), Setting("B_2s_22f", 32000, 22), Setting("C_2s_15f", 32000, 15))
        val recognizer = AtomicReference<DiaryRecognizer?>()
        val failures = ArrayList<String>()
        val cache = HashMap<String, Rec>()
        var lowMass = HashMap<String, Int>()
        var windowsRec = HashMap<String, Int>()
    }

    @Test fun c01_construct() {
        assertTrue("global work budget already spent (elapsed ${DualHarness.elapsedS()} s)", DualHarness.canStartWork())
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        DualHarness.claim(WHO)
        try { recognizer.set(DualHarness.timed("seg-construct", DualHarness.CONSTRUCT_TIMEOUT_S) { DiaryRecognizer(ctx) }) }
        catch (t: Throwable) { DualHarness.release(WHO); throw t }
    }

    /** Production frame loop flags: 512-sample frames, speech = silero probability >= 0.5. Returns flags and whether VAD fell back. */
    private fun flagsFor(pcm: ShortArray): Pair<BooleanArray, Boolean> {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val vad = WhisperNative.vadOpen(BoundaryModel.ensure(ctx).absolutePath)
        check(vad != 0L) { "silero VAD must open" }
        val n = pcm.size / 512
        val flags = BooleanArray(n); val frame = ShortArray(512); val floats = FloatArray(512)
        var fallback = false; var useVad = true
        try {
            for (i in 0 until n) {
                pcm.copyInto(frame, 0, i * 512, i * 512 + 512)
                var speech = true
                if (useVad) {
                    for (k in frame.indices) floats[k] = frame[k] / 32768f
                    val p = WhisperNative.speechProbability(vad, floats)
                    if (p.isFinite() && p in 0f..1f) speech = p >= 0.5f else { useVad = false; fallback = true }
                }
                flags[i] = speech
            }
        } finally { WhisperNative.vadClose(vad) }
        return Pair(flags, fallback)
    }

    private fun cut(pcm: ShortArray, flags: BooleanArray, s: Setting): List<AudioSlice> {
        val w = SpeechWindows(s.minSamples, s.quiet)
        val out = ArrayList<AudioSlice>(); val frame = ShortArray(512)
        var pos = 0; var i = 0
        while (pos + 512 <= pcm.size) { pcm.copyInto(frame, 0, pos, pos + 512); w.accept(frame, flags[i])?.let { out += it }; pos += 512; i++ }
        w.finish(pcm.copyOfRange(pos, pcm.size))?.let { out += it }
        return out
    }

    private fun describe(w: List<AudioSlice>) = w.joinToString(",") { "${it.startSample}+${it.newSamples}/ov${it.overlapSamples}" }

    private fun rec(clip: String, s: AudioSlice): Rec {
        val key = "$clip:${s.startSample}:${s.newSamples}:${s.overlapSamples}"
        cache[key]?.let { return it }
        val r = recognizer.get() ?: throw AssertionError("c01 did not complete")
        if (!DualHarness.canStartWork()) { failures += "$key not run: budget"; return Rec(null, null, "budget") }
        val th = DualHarness.threads(); val window = DualHarness.toFloats(s.samples)
        val out = DualHarness.attempt("seg $key", onTimeout = { r.cancel() }) {
            val bytes = r.transcribe(window, th)
            Rec(bytes?.let { String(it, Charsets.UTF_8).trim() }, r.lastRoute, null)
        }
        val res = out.first ?: Rec(null, null, out.second ?: "attempt failed")
        if (res.text == null) failures += "$key: ${res.failure ?: "no transcript (route=${res.route?.branch}/${res.route?.reason})"}"
        cache[key] = res
        return res
    }

    private fun logWindowRec(clip: String, setting: String, idx: Int, s: AudioSlice, r: Rec) {
        val rt = r.route
        val mass = if (rt != null) rt.arProb + rt.enProb else Float.NaN
        if (rt != null) { windowsRec.merge(setting, 1, Int::plus); if (mass < 0.10f) lowMass.merge(setting, 1, Int::plus) }
        Log.i(DualHarness.TAG, "SEG_REC $clip $setting idx=$idx start=${s.startSample} new=${s.newSamples} ov=${s.overlapSamples} branch=${rt?.branch} ar=${rt?.arProb} en=${rt?.enProb} mass=$mass margin=${rt?.margin} ambiguous=${rt?.ambiguous} reason=${rt?.reason} failure=${r.failure} text=${DualHarness.esc(r.text)}")
    }

    @Test fun c02_singleEntryFragmentation() {
        val fragmented = HashMap<String, MutableList<String>>()
        var checked = 0
        for ((i, fx) in CodeSwitchAcceptanceTest.FIXTURES.withIndex()) {
            if (!DualHarness.canStartWork()) { failures += "${fx.id} not run: budget"; continue }
            val pcm = DualHarness.fixtureShorts(fx.id) // integrity failure = invalid setup, aborts
            val (flags, fallback) = flagsFor(pcm)
            if (fallback) failures += "${fx.id}: VAD fell back"
            val per = SETTINGS.associate { it.name to cut(pcm, flags, it) }
            Log.i(DualHarness.TAG, "SEG_FIX ${fx.id} samples=${pcm.size} speechFrames=${flags.count { it }}/${flags.size} " + SETTINGS.joinToString(" ") { "${it.name}=n${per[it.name]!!.size}[${describe(per[it.name]!!)}]" })
            checked++
            val base = per["PROD"]!!
            for (s in SETTINGS.drop(1)) if (per[s.name]!!.size > base.size) fragmented.getOrPut(fx.id) { ArrayList() }.add(s.name)
            val expect = CodeSwitchExpectations.ALL[i]
            for (name in fragmented[fx.id].orEmpty().let { if (it.isEmpty()) emptyList() else listOf("PROD") + it }) {
                val ws = per[name]!!
                var transcript = ""
                for ((k, w) in ws.withIndex()) { val r = rec(fx.id, w); logWindowRec(fx.id, name, k, w, r); if (r.text != null) transcript = TranscriptJoiner.append(transcript, r.text) }
                try {
                    val sc = CodeSwitchScorer.score(expect, transcript)
                    Log.i(DualHarness.TAG, "SEG_FIX_RESULT ${fx.id} $name windows=${ws.size} STRICT_DIAG_pass=${sc.pass} amountOk=${sc.amountOk} missingEnglish=${sc.missingEnglish} missingArabic=${sc.missingArabic} text=${DualHarness.esc(transcript)}")
                    Log.i(DualHarness.TAG, "SEG_FIX_PARSE ${fx.id} $name candidates=${MultiEntrySpec.parse(transcript).map { "${it.kind}/${it.amount?.minor}/${it.amount?.currency}/raw=${it.rawAmount}/issues=${it.issues.sorted()}" }}")
                } catch (x: Exception) { failures += "${fx.id} $name scoring/parse threw ${x.javaClass.simpleName}" }
            }
        }
        val summary = SETTINGS.drop(1).joinToString(" ") { s -> "${s.name}_fragmentedFixtures=${fragmented.filter { s.name in it.value }.keys}" }
        Log.i(DualHarness.TAG, "SEG_FIX_SUMMARY checked=$checked $summary elapsedS=${DualHarness.elapsedS()}")
    }

    @Test fun c03_multiEntryCases() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        for (case in MultiEntrySpec.CASES) {
            if (!DualHarness.canStartWork()) { failures += "${case.id} not run: budget"; continue }
            val pcm = MultiEntrySpec.concat(case, case.pieces.map { it.fixture }.distinct().associateWith { DualHarness.fixtureShorts(it) })
            assertEquals("pinned concatenated PCM sha256 for ${case.id}", case.pcmSha256, DualHarness.pcmSha(pcm))
            val (flags, fallback) = flagsFor(pcm)
            if (fallback) failures += "${case.id}: VAD fell back"
            for (s in SETTINGS) {
                val ws = cut(pcm, flags, s)
                var transcript = ""
                for ((k, w) in ws.withIndex()) { val r = rec(case.id, w); logWindowRec(case.id, s.name, k, w, r); if (r.text != null) transcript = TranscriptJoiner.append(transcript, r.text) }
                val cands = try { MultiEntrySpec.parse(transcript) } catch (x: Exception) { failures += "${case.id} ${s.name} parser threw ${x.javaClass.simpleName}"; emptyList() }
                val res = MultiEntrySpec.evaluate(case.entries, cands)
                Log.i(DualHarness.TAG, "SEG_CASE ${case.id} ${s.name} windows=${ws.size}[${describe(ws)}] entriesMatched=${res.matched.size}/${case.entries.size} missing=${res.missing} extra=${res.extra} transcript=${DualHarness.esc(transcript)}")
                res.matched.forEach { Log.i(DualHarness.TAG, "SEG_MATCH ${case.id} ${s.name} $it") }
            }
        }
        Log.i(DualHarness.TAG, "SEG_SUMMARY lowMassWindows(ar+en<0.10)=$lowMass recognizedWindows=$windowsRec failures=$failures elapsedS=${DualHarness.elapsedS()}")
    }

    @Test fun c99_cleanup() {
        val r = recognizer.get() ?: throw AssertionError("c01 did not complete")
        try { DualHarness.timed("seg-cleanup", DualHarness.CLEANUP_TIMEOUT_S) { r.close(); true } } finally { DualHarness.release(WHO) }
        assertTrue("infrastructure failures (recognition quality is NOT asserted): $failures", failures.isEmpty())
    }
}
