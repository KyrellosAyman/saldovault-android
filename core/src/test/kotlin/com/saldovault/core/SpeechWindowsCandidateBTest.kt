package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

/**
 * Stage 1 JVM validation of the segmentation rule with SYNTHETIC speech/quiet flags only (no real VAD, no recognizer, no audio).
 * Control = shipped rule SpeechWindows() = (64000 samples floor, 15 quiet 512-frames = 480 ms).
 * Candidate B = SpeechWindows(32000, 22) (floor 62.5 frames so the first eligible frame is the 63rd; 22 frames = 704 ms).
 * Expected cut positions are HAND-COMPUTED from the rule (cut when buffered frames n >= floor frames AND speech seen AND trailing quiet >= q),
 * not produced by re-running the implementation. Frames per pause: floor(ms*16/512): 0.3 s=9, 0.5 s=15, 0.7 s=21, 1.0 s=31, 1.5 s=46.
 * Nothing here is adopted or wired into production; production defaults stay SpeechWindows().
 */
class SpeechWindowsCandidateBTest {
    private val B = { SpeechWindows(32000, 22) }
    private val SHIPPED = { SpeechWindows() }

    private class Run(val slices: List<AudioSlice>, val original: List<Short>)

    /** Feed runs of (speechFrames, quietFrames) with distinct sample values; finish() after the last frame. */
    private fun feed(w: SpeechWindows, runs: List<Pair<Int, Int>>): Run {
        val slices = mutableListOf<AudioSlice>(); val original = mutableListOf<Short>(); var index = 0
        fun one(speech: Boolean) {
            val f = ShortArray(512) { ((index * 512 + it) % 30011).toShort() }; index++
            original += f.toList(); w.accept(f, speech)?.let(slices::add)
        }
        for ((s, q) in runs) { repeat(s) { one(true) }; repeat(q) { one(false) } }
        w.finish()?.let(slices::add)
        return Run(slices, original)
    }

    private fun newSizes(r: Run) = r.slices.map { it.newSamples }

    /** Conservation and overlap: new samples reproduce the input exactly; each next window starts 16000 samples before the previous end. */
    private fun assertCoverage(r: Run, label: String) {
        assertEquals("$label: new samples reproduce the input", r.original, r.slices.flatMap { it.samples.drop(it.overlapSamples) })
        assertEquals("$label: sum of newSamples equals input size", r.original.size, r.slices.sumOf { it.newSamples })
        for ((i, s) in r.slices.withIndex()) {
            assertEquals("$label: slice $i size = overlap + new", s.overlapSamples + s.newSamples, s.samples.size)
            assertTrue("$label: slice $i within hard bound", s.samples.size <= 144000)
            if (i == 0) { assertEquals("$label: first start 0", 0L, s.startSample); assertEquals("$label: first overlap 0", 0, s.overlapSamples) }
            else {
                val prev = r.slices[i - 1]
                assertEquals("$label: slice $i overlap is exactly 16000", 16000, s.overlapSamples)
                assertEquals("$label: slice $i starts 16000 samples before the previous end", prev.startSample + prev.samples.size - 16000, s.startSample)
                assertEquals("$label: overlap equals previous tail", prev.samples.takeLast(16000), s.samples.take(16000))
            }
        }
    }

    // ---- pauses of 0.3/0.5/0.7/1.0/1.5 s at three positions, 60 speech frames after the pause ----
    // B cut frame n = max(63, S+22) when that is within the pause (S+p). Hand values below.
    private fun pauseCase(speechBefore: Int, pauseFrames: Int) = feed(B(), listOf(speechBefore to pauseFrames, 60 to 0))

    @Test fun candidateBPauseAtFrame40() {
        for (p in listOf(9, 15, 21)) { val r = pauseCase(40, p); assertEquals("S=40 p=$p (<22 frames) must not cut", 1, r.slices.size); assertCoverage(r, "S40p$p") }
        for (p in listOf(31, 46)) {
            val r = pauseCase(40, p)
            assertEquals("S=40 p=$p: floor binds, cut at frame 63 = 32256", listOf(63 * 512, (40 + p + 60 - 63) * 512), newSizes(r)); assertCoverage(r, "S40p$p")
        }
    }
    @Test fun candidateBPauseAtFrame63() {
        for (p in listOf(9, 15, 21)) { val r = pauseCase(63, p); assertEquals("S=63 p=$p must not cut", 1, r.slices.size); assertCoverage(r, "S63p$p") }
        for (p in listOf(31, 46)) {
            val r = pauseCase(63, p)
            assertEquals("S=63 p=$p: 22nd quiet frame binds, cut at frame 85 = 43520", listOf(85 * 512, (63 + p + 60 - 85) * 512), newSizes(r)); assertCoverage(r, "S63p$p")
        }
    }
    @Test fun candidateBPauseAtFrame90() {
        for (p in listOf(9, 15, 21)) { val r = pauseCase(90, p); assertEquals("S=90 p=$p must not cut", 1, r.slices.size); assertCoverage(r, "S90p$p") }
        for (p in listOf(31, 46)) {
            val r = pauseCase(90, p)
            assertEquals("S=90 p=$p: cut at frame 112 = 57344", listOf(112 * 512, (90 + p + 60 - 112) * 512), newSizes(r)); assertCoverage(r, "S90p$p")
        }
    }
    @Test fun shippedControlOnTheSamePausesCutsOnlyWhenFloorAndQuietBothHold() {
        // Shipped: floor frame 125, 15 quiet. S=90 p=46: pause covers frames 91..136 so frame 125 has 35 quiet -> cut at 125*512 = 64000. Every other case has no pause across frame 125.
        for (s in listOf(40, 63, 90)) for (p in listOf(9, 15, 21, 31, 46)) {
            val r = feed(SHIPPED(), listOf(s to p, 60 to 0)); assertCoverage(r, "ctl S$s p$p")
            if (s == 90 && p == 46) assertEquals(listOf(64000, (90 + 46 + 60 - 125) * 512), newSizes(r)) else assertEquals("ctl S=$s p=$p must not cut", 1, r.slices.size)
        }
    }
    @Test fun me1ShapeTwoEntriesAtZeroPointSevenSecondsGap() {
        // run15 ME1: en 86 frames, gap, ar 67 frames (flags: 74 speech + non-speech tail 4; use 86 speech + 21 zero frames of the gap + 3 tail quiet = 24 quiet).
        val r = feed(B(), listOf(86 to 24, 66 to 0)); assertCoverage(r, "me1B")
        assertEquals("B: 24 quiet frames after 86 speech: floor met, 22nd quiet frame is frame 108 = 55296", listOf(108 * 512, (86 + 24 + 66 - 108) * 512), newSizes(r))
        val c = feed(SHIPPED(), listOf(86 to 24, 66 to 0)); assertCoverage(c, "me1Ctl")
        assertEquals("shipped: floor frame 125 not reached inside the pause, no cut", 1, c.slices.size)
    }

    // ---- edges ----
    @Test fun belowFloorEntryStillWaitsForTheFloor() {
        val r = feed(B(), listOf(20 to 60)); assertCoverage(r, "below floor")
        assertEquals("20 speech + 60 quiet: floor binds at frame 63 (quiet 43)", listOf(63 * 512, 17 * 512), newSizes(r))
        val short = feed(B(), listOf(20 to 40)); assertEquals("60 frames total is below the floor: single window", listOf(60 * 512), newSizes(short)); assertCoverage(short, "60 frames")
    }
    @Test fun quietRunCrossingTheFloor() {
        val r = feed(B(), listOf(50 to 30)); assertCoverage(r, "cross B")
        assertEquals("speech 50 then quiet: floor frame 63 has quiet 13 < 22, so cut at frame 72 = 36864", listOf(72 * 512, 8 * 512), newSizes(r))
        val c = feed(SHIPPED(), listOf(100 to 30)); assertCoverage(c, "cross ctl")
        assertEquals("shipped: floor frame 125 has quiet 25 >= 15, cut at 64000", listOf(125 * 512, 5 * 512), newSizes(c))
        val c2 = feed(SHIPPED(), listOf(120 to 20)); assertEquals("shipped: 15th quiet frame is frame 135 = 69120", listOf(135 * 512, 5 * 512), newSizes(c2))
    }
    @Test fun allQuietInputNeverPauseCutsButKeepsEverySample() {
        val r = feed(B(), listOf(0 to 300)); assertCoverage(r, "all quiet")
        assertEquals("no speech seen: only the 128000 hard bound cuts", listOf(128000, 50 * 512), newSizes(r))
    }
    @Test fun emptyInputAndFinishOnlyAreSafe() {
        assertNull(SpeechWindows(32000, 22).finish())
        val w = SpeechWindows(32000, 22); val t = shortArrayOf(1, 2, 3)
        val s = w.finish(t)!!; assertArrayEquals(t, s.samples); assertEquals(3, s.newSamples); assertNull(w.finish())
    }

    // ---- continuous speech hard bound ----
    @Test fun continuousSpeechOver128000HardCutsAt128000ForBothRules() {
        for ((name, make) in listOf("B" to B, "shipped" to SHIPPED)) {
            val r = feed(make(), listOf(400 to 0)); assertCoverage(r, "cont $name")
            assertEquals("$name: 400 continuous speech frames cut at 250 frames = 128000", listOf(128000, 150 * 512), newSizes(r))
            assertEquals("$name: second window starts 112000", 112000L, r.slices[1].startSample)
        }
    }
    @Test fun speechWithShortHesitationsNeverCutsBeforeTheHardBound() {
        // 40 speech + 9 quiet (0.3 s) repeated: trailing quiet never reaches 22 or 15, so only the 128000 hard cut applies.
        val runs = List(8) { 40 to 9 }
        for ((name, make) in listOf("B" to B, "shipped" to SHIPPED)) {
            val r = feed(make(), runs); assertCoverage(r, "hes $name")
            assertEquals("$name: first slice is the 128000 hard cut", 128000, r.slices[0].newSamples)
        }
    }
}
