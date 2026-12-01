package com.saldovault.core

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceNoteLimitTest {
    @Test fun recordingCanReadExactlyTwoMinutesAtTheNativeSampleRate() {
        var count = 0
        while (true) {
            val read = VoiceNoteLimit.readableSamples(count, 513)
            if (read == 0) break
            count += read
        }
        assertEquals(1_920_000, count)
        assertEquals(0, VoiceNoteLimit.readableSamples(count, 512))
        assertEquals(120_000L, VoiceNoteLimit.deadlineMillis)
    }

    @Test fun meterUsesOnlyValidSamplesAndNeverChangesTheRecording() {
        val pcm = shortArrayOf(16384, -16384, Short.MIN_VALUE)
        assertEquals(0.5f, VoiceNoteLimit.rms(pcm, 2), 0.0001f)
        assertEquals(0f, VoiceNoteLimit.rms(pcm, 0), 0f)
        assertEquals(Short.MIN_VALUE, pcm.last())
    }
}
