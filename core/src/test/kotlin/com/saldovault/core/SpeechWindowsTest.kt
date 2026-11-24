package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

class SpeechWindowsTest {
    private val frame=ShortArray(512){it.toShort()}
    @Test fun continuousSpeechKeepsHardBoundAndExactOneSecondOverlap() {
        val buffer=SpeechWindows();val slices=mutableListOf<AudioSlice>()
        repeat(300){buffer.accept(frame,true)?.let(slices::add)};buffer.finish()?.let(slices::add)
        assertEquals(2,slices.size);assertEquals(128000,slices[0].samples.size);assertEquals(16000,slices[1].overlapSamples)
        assertEquals(300*512,slices.sumOf { it.newSamples });assertEquals(112000L,slices[1].startSample)
        assertTrue(slices.all { it.samples.size<=144000 })
    }
    @Test fun pauseCutsAfterFourSecondsAnd480MsOfSilence() {
        val buffer=SpeechWindows();repeat(120){assertNull(buffer.accept(frame,true))};repeat(14){assertNull(buffer.accept(frame,false))}
        assertEquals(135*512,buffer.accept(frame,false)!!.newSamples)
    }
    @Test fun quietAudioIsRetainedAndNeverSkipped() {
        val buffer=SpeechWindows();var result:AudioSlice?=null
        repeat(250){buffer.accept(frame,false)?.let { result=it }}
        assertEquals(128000,result!!.newSamples);assertNull(buffer.finish())
    }
    @Test fun reconstructedSamplesMatchOriginalAcrossCutsAndFinalPartialFrame() {
        val buffer=SpeechWindows();val original=mutableListOf<Short>();val slices=mutableListOf<AudioSlice>()
        repeat(510){index->val input=ShortArray(512){(index*512+it).toShort()};original+=input.toList();buffer.accept(input,index%150<130)?.let(slices::add)}
        val tail=shortArrayOf(91,92,93);original+=tail.toList();buffer.finish(tail)?.let(slices::add)
        assertEquals(original,slices.flatMap { it.samples.drop(it.overlapSamples) })
        assertNull(buffer.finish())
    }
    @Test fun veryShortRecordingAndEmptyStopAreSafe() {
        val buffer=SpeechWindows();assertArrayEquals(shortArrayOf(1,2),buffer.finish(shortArrayOf(1,2))!!.samples)
        assertNull(SpeechWindows().finish())
        assertTrue(runCatching { buffer.accept(frame,true) }.isFailure)
    }
    /** Cut positions for a flag pattern: (speechFrames, quietFrames) runs, fed frame by frame. */
    private fun cuts(w:SpeechWindows,runs:List<Pair<Int,Int>>):List<Int> {
        val out=mutableListOf<Int>()
        for((speech,quiet) in runs){repeat(speech){w.accept(frame,true)?.let{out+=it.newSamples}};repeat(quiet){w.accept(frame,false)?.let{out+=it.newSamples}}}
        w.finish()?.let{out+=it.newSamples};return out
    }
    @Test fun defaultParametersAreExactlyTheShippedRule() {
        val pattern=listOf(86 to 21,53 to 2,200 to 40,70 to 16,5 to 1)
        assertEquals(cuts(SpeechWindows(),pattern),cuts(SpeechWindows(64000,15),pattern))
    }
    @Test fun diagnosticFloorSplitsShortTwoEntryRecordingThatShippedRuleKeepsInOneWindow() {
        // ME1 shape: about 2.8 s speech, 0.7 s pause, about 2.1 s speech (86 + 22 + 66 frames).
        val me1=listOf(86 to 22,66 to 0)
        assertEquals(1,cuts(SpeechWindows(),me1).size)
        val split=cuts(SpeechWindows(32000,22),me1)
        assertEquals(2,split.size);assertEquals((86+22)*512,split[0]);assertEquals(66*512,split[1])
        assertEquals(me1.sumOf{(a,b)->(a+b)*512},split.sum())
    }
    @Test fun diagnosticFloorStillRefusesAShortHesitationPauseAndNeverLosesSamples() {
        // 1.5 s speech then a 0.5 s hesitation then speech: below the 2 s floor, so no cut; longer pause with the 0.7 s rule does not cut a 0.5 s pause.
        val pattern=listOf(48 to 15,80 to 15,40 to 0)
        val c=cuts(SpeechWindows(32000,22),pattern)
        assertEquals(1,c.size);assertEquals(pattern.sumOf{(a,b)->(a+b)*512},c.sum())
    }
    @Test fun invalidParametersAreRejected() {
        assertTrue(runCatching{SpeechWindows(0,15)}.isFailure);assertTrue(runCatching{SpeechWindows(64000,0)}.isFailure)
    }
}
