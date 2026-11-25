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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference

/**
 * LAB-ONLY Stage 2 diagnostic for segmentation candidate B (32000 samples / 22 quiet frames) against the shipped rule PROD (64000 / 15).
 * Production still constructs SpeechWindows() unchanged; this class only constructs SpeechWindows(min, quiet) for the two settings.
 *
 * FIXED SUBSET (21 clips, 2 settings): 16 generated clips in assets/voice/stage2 (Stage2Spec, sha256-pinned, built by gen_stage2_fixtures.py)
 * plus S6 anchors ME1/ME2/ME3 (MultiEntrySpec cases) and the single fixtures ctrl-en-pure and eg-ar-en-1.
 *   S1 gap: me1 crisp 650/700/1000 ms, me1 fixture-shape 1000 ms.
 *   S2 hesitation (silence spliced inside entry 1 at a pinned envelope-minimum sample, NOT forced alignment): me1 early 800, me1 late 700/800, me2 late 600/700.
 *   S3 pink noise seed 7, SNR vs speech-frame RMS, uniform over 3 s lead-in + both entries + gap: me1 20 dB, me1 5 dB, me2 5 dB. No hesitation in S3.
 *   S4 edges: all quiet 5 s, noise only 5 s, short speech (28672 samples, under the 32000 floor).
 *   S5 forced hard cut: six VAD-trimmed fixtures joined with zero gap (host trace: longest interior quiet run 2 frames).
 *
 * EVIDENCE CLASS: bundled-fixture voice pipeline on the unminified sibling, synthetic TTS plus digital silence and stationary synthetic noise.
 * Not real microphone, not user accuracy. Strict matcher (MultiEntrySpec.evaluate) is unchanged; STRICT_DIAG labels apply.
 *
 * c02 CONSTRUCTION CHECK (no recognition): device VAD flags and cuts per clip vs the host prediction pinned in Stage2Spec. A deviation is logged as
 * CONSTRUCTION_DEVIATION (device vs host differences are data, not infrastructure failure). S5 is VOID unless the first window under BOTH settings is
 * new=128000 with overlap 0 and the second window starts at 112000; a void S5 is added to failures.
 * c03 RECOGNITION: every window of every clip under both settings (cache for identical windows), per-window route and text, strict entry evaluation,
 * then STAGE2_GATE lines. A failed quantitative gate (A0..A6) is recorded as QUALITY_GATE_FAIL and fails the harness in c99 together with
 * infrastructure failures and a void S5, so a green run means every predeclared gate passed. Entry comparison (A1) is by multiplicity of matched labels.
 *
 * PREDECLARED GATES (B vs PROD; nothing is retuned after the run, no retry):
 *  A1 no clip where PROD matches an entry B loses (S2 and S3 included).  A2 extras(B)=0 and extras(B)<=extras(PROD) per clip.
 *  A3 S5 hard cut observed with conserved slices (window k+1 starts 16000 before window k ends).  A4 S4: no candidate with an amount, no crash.
 *  A5 low-mass windows (ar+en<0.10) under B <= PROD + 1 over the whole set.  A6 S5 validity as above.
 * A4 also counts recognition FAILURES (exception, timeout, budget) on S4 windows; a null transcript with no failure is permitted there.
 * Reported not gating: S1 cut/no-cut per gap with device quiet-run frames, S2 split cases, S3 degradation. S2 hesitation survival is gated through A1/A2 (an entry B loses that PROD keeps).
 * NOT covered: hesitation under noise, real voice or microphone, non-stationary noise, other thresholds (21 or others), per-entry recognition quality.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class Stage2WindowDiagnosticTest {
    data class Setting(val name: String, val minSamples: Int, val quiet: Int)
    data class Rec(val text: String?, val route: com.saldovault.core.LanguageRouter.Route?, val failure: String?)
    /** One clip prepared for both settings. */
    class Prep(val id: String, val pcm: ShortArray, val flags: BooleanArray, val entries: List<MultiEntrySpec.Entry>, val host: Stage2Spec.Clip?)
    data class Out(val matched: Map<String, Int>, val extra: List<String>, val missing: List<String>, val candidatesWithAmount: Int, val windows: Int)

    companion object {
        const val WHO = "Stage2WindowDiagnosticTest"
        val SETTINGS = listOf(Setting("PROD", 64000, 15), Setting("B_2s_22f", 32000, 22))
        val recognizer = AtomicReference<DiaryRecognizer?>()
        val failures = ArrayList<String>()
        /** QUALITY_GATE_FAIL entries: quantitative gate failures. They fail the harness (c99) under their own prefix, separate from infrastructure failures. */
        val quality = ArrayList<String>()
        /** A4: real recognition failures (exception, timeout, budget) on S4 edge windows. A null transcript with no failure is permitted; a failure is not. */
        val s4Failures = ArrayList<String>()
        val deviations = ArrayList<String>()
        val cache = HashMap<String, Rec>()
        val prepared = LinkedHashMap<String, Prep>()
        var lowMass = HashMap<String, Int>()
        var windowsRec = HashMap<String, Int>()
        val results = HashMap<String, Out>() // key clip|setting
        var s5Void = true
    }

    @Test fun c01_construct() {
        assertTrue("global work budget already spent (elapsed ${DualHarness.elapsedS()} s)", DualHarness.canStartWork())
        assertEquals("Stage2Spec self-check", emptyList<String>(), Stage2Spec.controls())
        assertEquals("MultiEntrySpec self-check", emptyList<String>(), MultiEntrySpec.controls())
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        DualHarness.claim(WHO)
        try { recognizer.set(DualHarness.timed("stage2-construct", DualHarness.CONSTRUCT_TIMEOUT_S) { DiaryRecognizer(ctx) }) }
        catch (t: Throwable) { DualHarness.release(WHO); throw t }
    }

    private fun readWav(bytes: ByteArray, name: String): ShortArray {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var off = 12; var rate = -1; var ch = -1; var bits = -1; var fmt = -1; var start = -1; var size = 0
        while (off + 8 <= bytes.size) {
            val tag = String(bytes, off, 4); val len = buf.getInt(off + 4)
            if (tag == "fmt ") { fmt = buf.getShort(off + 8).toInt() and 0xffff; ch = buf.getShort(off + 10).toInt() and 0xffff; rate = buf.getInt(off + 12); bits = buf.getShort(off + 22).toInt() and 0xffff }
            if (tag == "data") { start = off + 8; size = len }
            off += 8 + len + (len % 2)
        }
        check(fmt == 1 && ch == 1 && rate == 16000 && bits == 16 && start >= 0 && size > 0) { "PCM mono 16k 16-bit: $name" }
        buf.position(start)
        return ShortArray(size / 2) { buf.short }
    }

    /** Integrity failure = invalid setup and aborts (same rule as the other lab fixtures). */
    private fun stage2Pcm(c: Stage2Spec.Clip): ShortArray {
        val wav = InstrumentationRegistry.getInstrumentation().context.assets.open("voice/stage2/${c.id}.wav").use { it.readBytes() }
        check(DualHarness.sha256(wav) == c.sha256) { "Stage 2 fixture integrity: ${c.id}" }
        val pcm = readWav(wav, c.id)
        check(pcm.size == c.samples) { "Stage 2 fixture length: ${c.id} ${pcm.size} != ${c.samples}" }
        return pcm
    }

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

    /** Returns all slices and how many came from accept() (cuts); the last slice may be the finish() tail. */
    private fun cut(pcm: ShortArray, flags: BooleanArray, s: Setting): Pair<List<AudioSlice>, Int> {
        val w = SpeechWindows(s.minSamples, s.quiet)
        val out = ArrayList<AudioSlice>(); val frame = ShortArray(512)
        var pos = 0; var i = 0
        while (pos + 512 <= pcm.size) { pcm.copyInto(frame, 0, pos, pos + 512); w.accept(frame, flags[i])?.let { out += it }; pos += 512; i++ }
        val cuts = out.size
        w.finish(pcm.copyOfRange(pos, pcm.size))?.let { out += it }
        return Pair(out, cuts)
    }

    private fun describe(w: List<AudioSlice>) = w.joinToString(",") { "${it.startSample}+${it.newSamples}/ov${it.overlapSamples}" }

    /** Longest run of quiet frames after the first speech flag and before the last one (interior), plus the longest at any position after first speech. */
    private fun interiorQuiet(flags: BooleanArray): List<Pair<Int, Int>> {
        val first = flags.indexOfFirst { it }; val last = flags.indexOfLast { it }
        val runs = ArrayList<Pair<Int, Int>>()
        if (first < 0) return runs
        var k = first
        while (k <= last) { if (!flags[k]) { var j = k; while (j <= last && !flags[j]) j++; if (j - k >= 9) runs += Pair(k, j - k); k = j } else k++ }
        return runs
    }

    private fun prep(id: String, pcm: ShortArray, entries: List<MultiEntrySpec.Entry>, host: Stage2Spec.Clip?) {
        val (flags, fallback) = flagsFor(pcm)
        if (fallback) failures += "$id: VAD fell back"
        prepared[id] = Prep(id, pcm, flags, entries, host)
    }

    @Test fun c02_constructionCheck() {
        for (c in Stage2Spec.CLIPS) { if (!DualHarness.canStartWork()) { failures += "${c.id} not prepared: budget"; continue }; prep(c.id, stage2Pcm(c), c.entries, c) }
        val fixtures = (Stage2Spec.S6_FIXTURES + MultiEntrySpec.CASES.flatMap { it.pieces.map { p -> p.fixture } }).distinct().associateWith { DualHarness.fixtureShorts(it) }
        for (case in MultiEntrySpec.CASES) {
            if (case.id !in Stage2Spec.S6_CASES) continue
            val pcm = MultiEntrySpec.concat(case, fixtures)
            assertEquals("pinned concatenated PCM sha256 for ${case.id}", case.pcmSha256, DualHarness.pcmSha(pcm))
            prep("s6_${case.id}", pcm, case.entries, null)
        }
        for (f in Stage2Spec.S6_FIXTURES) {
            val exp = CodeSwitchExpectations.ALL.first { it.id == f }
            val ent = when (f) { "ctrl-en-pure" -> listOf(MultiEntrySpec.Entry("I spent fifty dollars today", 5000, com.saldovault.core.Currency.USD))
                else -> listOf(MultiEntrySpec.Entry(exp.id, 5000, com.saldovault.core.Currency.EGP)) }
            prep("s6_fixture_$f", fixtures.getValue(f), ent, null)
        }
        for (p in prepared.values) {
            val q = interiorQuiet(p.flags)
            val per = SETTINGS.associate { it.name to cut(p.pcm, p.flags, it) }
            val dev = per.entries.joinToString(" ") { (n, v) -> "$n=n${v.first.size}cuts${v.second}[${describe(v.first)}]" }
            Log.i(DualHarness.TAG, "STAGE2_CONSTRUCT ${p.id} samples=${p.pcm.size} speechFrames=${p.flags.count { it }}/${p.flags.size} interiorQuietRuns(startFrame,frames>=9)=$q $dev")
            val h = p.host ?: continue
            if (h.hostSpeechFrames != p.flags.count { it }) deviations += "${p.id}: speechFrames device=${p.flags.count { it }} host=${h.hostSpeechFrames}"
            for ((s, host) in listOf(SETTINGS[0] to h.hostProd, SETTINGS[1] to h.hostB)) {
                val (sl, nCuts) = per.getValue(s.name)
                val got = sl.take(nCuts).map { Stage2Spec.Win(((it.startSample + it.overlapSamples).toInt()), it.newSamples, if (it.newSamples == 128000) "hard" else "pause") }
                if (got != host) deviations += "${p.id} ${s.name}: cuts device=$got host=$host"
            }
        }
        deviations.forEach { Log.i(DualHarness.TAG, "CONSTRUCTION_DEVIATION $it") }
        Log.i(DualHarness.TAG, "STAGE2_CONSTRUCT_SUMMARY clips=${prepared.size} deviations=${deviations.size} elapsedS=${DualHarness.elapsedS()}")
        // S5 validity (A6): first window new=128000 overlap 0 under BOTH settings, second window starts 112000.
        val s5 = prepared["s5_6clips0gap"]
        if (s5 != null) {
            s5Void = SETTINGS.any { s ->
                val sl = cut(s5.pcm, s5.flags, s).first
                !(sl.size >= 2 && sl[0].newSamples == 128000 && sl[0].overlapSamples == 0 && sl[0].startSample == 0L && sl[1].startSample == 112000L)
            }
            Log.i(DualHarness.TAG, "STAGE2_S5_VALIDITY void=$s5Void")
            if (s5Void) failures += "S5 void: hard cut at 128000 not reproduced on device flags"
        } else failures += "S5 clip not prepared"
    }

    private fun rec(clipId: String, s: AudioSlice, exemptNull: Boolean): Rec {
        val key = "$clipId:${s.startSample}:${s.newSamples}:${s.overlapSamples}"
        cache[key]?.let { return it }
        val r = recognizer.get() ?: throw AssertionError("c01 did not complete")
        if (!DualHarness.canStartWork()) { failures += "$key not run: budget"; if (exemptNull) s4Failures += "$key: not run: budget"; return Rec(null, null, "budget") }
        val th = DualHarness.threads(); val window = DualHarness.toFloats(s.samples)
        val out = DualHarness.attempt("stage2 $key", onTimeout = { r.cancel() }) {
            val bytes = r.transcribe(window, th)
            Rec(bytes?.let { String(it, Charsets.UTF_8).trim() }, r.lastRoute, null)
        }
        val res = out.first ?: Rec(null, null, out.second ?: "attempt failed")
        if (res.text == null && !exemptNull) failures += "$key: ${res.failure ?: "no transcript (route=${res.route?.branch}/${res.route?.reason})"}"
        if (exemptNull && res.failure != null) s4Failures += "$key: ${res.failure}"
        cache[key] = res
        return res
    }

    private fun logWindowRec(clip: String, setting: String, idx: Int, s: AudioSlice, r: Rec) {
        val rt = r.route
        val mass = if (rt != null) rt.arProb + rt.enProb else Float.NaN
        if (rt != null) { windowsRec.merge(setting, 1, Int::plus); if (mass < 0.10f) lowMass.merge(setting, 1, Int::plus) }
        Log.i(DualHarness.TAG, "STAGE2_REC $clip $setting idx=$idx start=${s.startSample} new=${s.newSamples} ov=${s.overlapSamples} branch=${rt?.branch} ar=${rt?.arProb} en=${rt?.enProb} mass=$mass margin=${rt?.margin} ambiguous=${rt?.ambiguous} reason=${rt?.reason} failure=${r.failure} text=${DualHarness.esc(r.text)}")
    }

    @Test fun c03_recognition() {
        assertTrue("c02 prepared nothing", prepared.isNotEmpty())
        for (p in prepared.values) {
            val exempt = p.id.startsWith("s4_")
            for (s in SETTINGS) {
                if (!DualHarness.canStartWork()) { failures += "${p.id} ${s.name} not run: budget"; continue }
                val ws = cut(p.pcm, p.flags, s).first
                var transcript = ""
                for ((k, w) in ws.withIndex()) { val r = rec(p.id, w, exempt); logWindowRec(p.id, s.name, k, w, r); if (r.text != null) transcript = TranscriptJoiner.append(transcript, r.text) }
                val cands = try { MultiEntrySpec.parse(transcript) } catch (x: Exception) { failures += "${p.id} ${s.name} parser threw ${x.javaClass.simpleName}"; emptyList() }
                val res = MultiEntrySpec.evaluate(p.entries, cands)
                val withAmount = cands.count { it.amount != null }
                results["${p.id}|${s.name}"] = Out(res.matched.map { it.substringBefore(" -> ") }.groupingBy { it }.eachCount(), res.extra, res.missing, withAmount, ws.size)
                Log.i(DualHarness.TAG, "STAGE2_CASE ${p.id} ${s.name} windows=${ws.size}[${describe(ws)}] entriesMatched=${res.matched.size}/${p.entries.size} missing=${res.missing} extra=${res.extra} candidatesWithAmount=$withAmount transcript=${DualHarness.esc(transcript)}")
                res.matched.forEach { Log.i(DualHarness.TAG, "STAGE2_MATCH ${p.id} ${s.name} $it") }
            }
        }
        gates()
        Log.i(DualHarness.TAG, "STAGE2_SUMMARY lowMassWindows(ar+en<0.10)=$lowMass recognizedWindows=$windowsRec deviations=${deviations.size} s5Void=$s5Void failures=$failures elapsedS=${DualHarness.elapsedS()}")
    }

    /** Multiset difference: labels (with multiplicity) that PROD matched more often than B. Repeated entries cannot hide a loss. */
    private fun lostEntries(prodM: Map<String, Int>, bM: Map<String, Int>): Map<String, Int> =
        prodM.mapNotNull { (k, n) -> val d = n - (bM[k] ?: 0); if (d > 0) k to d else null }.toMap()

    /** Logs the predeclared clauses AND records every failed quantitative clause in [quality] so c99 fails the harness (QUALITY_GATE_FAIL prefix). */
    private fun gates() {
        val prod = SETTINGS[0].name; val b = SETTINGS[1].name
        val lost = ArrayList<String>(); val extraBad = ArrayList<String>(); val unmeasured = ArrayList<String>()
        for (p in prepared.values) {
            val a = results["${p.id}|$prod"]; val c = results["${p.id}|$b"]
            if (a == null || c == null) { unmeasured += p.id; continue }
            val l = lostEntries(a.matched, c.matched)
            if (l.isNotEmpty()) lost += "${p.id}: PROD matched more than B for $l"
            if (c.extra.isNotEmpty() || c.extra.size > a.extra.size) extraBad += "${p.id}: extras B=${c.extra.size} PROD=${a.extra.size}"
        }
        fun gate(name: String, bad: List<String>, note: String = "") {
            Log.i(DualHarness.TAG, "STAGE2_GATE $name ${if (bad.isEmpty()) "PASS" else "FAIL"} $note $bad")
            if (bad.isNotEmpty()) quality += "QUALITY_GATE_FAIL $name: $bad"
        }
        gate("A0_measured", unmeasured, "every clip measured under both settings")
        gate("A1", lost, "no entry (with multiplicity) that PROD matched is lost by B")
        gate("A2", extraBad, "B extras = 0 and <= PROD per clip")
        val s5 = prepared["s5_6clips0gap"]
        val a3bad = ArrayList<String>()
        if (s5 == null) a3bad += "S5 clip missing" else for (s in SETTINGS) {
            val sl = cut(s5.pcm, s5.flags, s).first
            if (!(sl.size >= 2 && sl[0].newSamples == 128000 && sl[1].startSample == sl[0].startSample + sl[0].newSamples + sl[0].overlapSamples - 16000L && sl.sumOf { it.newSamples } == s5.pcm.size)) a3bad += "${s.name}: ${describe(sl)}"
        }
        gate("A3", a3bad, "hard cut at 128000, next window starts 16000 before the previous end, new samples sum to input")
        val a4 = ArrayList<String>(s4Failures)
        for (p in prepared.values.filter { it.id.startsWith("s4_") }) for (s in SETTINGS) results["${p.id}|${s.name}"]?.let { if (it.candidatesWithAmount > 0) a4 += "${p.id} ${s.name}: ${it.candidatesWithAmount} candidates with amount" }
        gate("A4", a4, "S4: no candidate with an amount and no recognition failure (null transcript without failure is permitted)")
        val lmP = lowMass[prod] ?: 0; val lmB = lowMass[b] ?: 0
        gate("A5", if (lmB <= lmP + 1) emptyList() else listOf("lowMass PROD=$lmP B=$lmB"), "low-mass windows under B <= PROD + 1")
        gate("A6", if (!s5Void) emptyList() else listOf("S5 void"), "S5 validity")
        Log.i(DualHarness.TAG, "STAGE2_NOTE any failed gate fails the harness in c99 with QUALITY_GATE_FAIL; synthetic only; STRICT_DIAG labels apply; hesitation under noise not tested")
    }

    @Test fun c99_cleanup() {
        val r = recognizer.get() ?: throw AssertionError("c01 did not complete")
        try { DualHarness.timed("stage2-cleanup", DualHarness.CLEANUP_TIMEOUT_S) { r.close(); true } } finally { DualHarness.release(WHO) }
        assertTrue("INFRASTRUCTURE failures (incl. void S5): $failures | " + (if (quality.isEmpty()) "no quality gate failed" else quality.joinToString(" ; ")), failures.isEmpty() && quality.isEmpty())
    }
}
