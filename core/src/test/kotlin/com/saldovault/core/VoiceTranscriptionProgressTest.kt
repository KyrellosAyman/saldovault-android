package com.saldovault.core

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceTranscriptionProgressTest {
    @Test fun percentTracksCommittedUniqueSamples() {
        assertEquals(0,VoiceTranscriptionProgress.percent(0,160000))
        assertEquals(25,VoiceTranscriptionProgress.percent(40000,160000))
        assertEquals(50,VoiceTranscriptionProgress.percent(80000,160000))
        assertEquals(99,VoiceTranscriptionProgress.percent(160000,160000))
        assertEquals(100,VoiceTranscriptionProgress.percent(160000,160000,true))
    }
    @Test fun emptyAndInvalidTotalsAreSafe() {
        assertEquals(0,VoiceTranscriptionProgress.percent(1,0))
        assertEquals(0,VoiceTranscriptionProgress.percent(-10,100))
        assertEquals(99,VoiceTranscriptionProgress.percent(Int.MAX_VALUE,100))
    }
    @Test fun twoMinuteNoteAndResumeUseSameDenominator() {
        val total=VoiceNoteLimit.maxSamples
        assertEquals(50,VoiceTranscriptionProgress.percent(total/2,total))
        assertEquals(75,VoiceTranscriptionProgress.percent(total*3/4,total))
        assertEquals(99,VoiceTranscriptionProgress.percent(total,total))
    }
}
