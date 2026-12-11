package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

class SpeechWindowsTest {
    private val frame=ShortArray(512){it.toShort()}
    @Test fun continuousSpeechKeepsHardBoundAndExactOneSecondOverlap() {
        val buffer=SpeechWindows();val slices=mutableListOf<AudioSlice>()
        repeat(300){buffer.accept(frame,true)?.let(slices::add)};buffer.finish()?.let(slices::add)
        assertFalse(slices[1].startsAfterPause);assertEquals(2,slices.size);assertEquals(128000,slices[0].samples.size);assertEquals(16000,slices[1].overlapSamples)
        assertEquals(300*512,slices.sumOf { it.newSamples });assertEquals(112000L,slices[1].startSample)
        assertTrue(slices.all { it.samples.size<=144000 })
    }
    @Test fun pauseCutKeepsLongerContextAndDoesNotReplayLastAmount() {
        val buffer=SpeechWindows();repeat(120){assertNull(buffer.accept(frame,true))}
        repeat(15){assertNull(buffer.accept(frame,false))}
        repeat(45){assertNull(buffer.accept(frame,true))}
        repeat(14){assertNull(buffer.accept(frame,false))}
        assertEquals(195*512,buffer.accept(frame,false)!!.newSamples)
        buffer.accept(frame,true)
        val next=buffer.finish()!!
        assertEquals(16000,next.overlapSamples)
        assertTrue(next.startsAfterPause)
        assertEquals(512,next.samples.size-next.overlapSamples)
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
}
