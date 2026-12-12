package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

class VoiceDecodePolicyTest {
    @Test fun ipcIsBoundedToOneEncryptedAudioWindow() {
        assertFalse(VoiceDecodePolicy.validPcmByteCount(0))
        assertFalse(VoiceDecodePolicy.validPcmByteCount(1))
        assertTrue(VoiceDecodePolicy.validPcmByteCount(2))
        assertTrue(VoiceDecodePolicy.validPcmByteCount(288000))
        assertFalse(VoiceDecodePolicy.validPcmByteCount(288001))
        assertFalse(VoiceDecodePolicy.validPcmByteCount(288002))
        assertFalse(VoiceDecodePolicy.validPcmByteCount(VoiceNoteLimit.maxSamples*2))
    }

    @Test fun nativeStallIsBoundedAndReconnectWaitsForRetirement() {
        assertEquals(25_000L, VoiceDecodePolicy.requestTimeoutMillis(true, true))
        assertEquals(45_000L, VoiceDecodePolicy.requestTimeoutMillis(true, false))
        assertEquals(60_000L, VoiceDecodePolicy.requestTimeoutMillis(false, false))
        assertTrue(VoiceDecodePolicy.reconnectDelayMillis > VoiceDecodePolicy.cancelGraceMillis)
        assertTrue(VoiceDecodePolicy.bindTimeoutMillis < VoiceDecodePolicy.compactTimeoutMillis)
    }

    @Test fun protectRecordingWhileKeepingBilingualForStoppedNotesAndCaughtUpQueues() {
        val window=8*VoiceNoteLimit.sampleRate
        assertTrue(VoiceDecodePolicy.compactForCapture(true,2,window))
        assertFalse(VoiceDecodePolicy.compactForCapture(false,2,window))
        assertFalse(VoiceDecodePolicy.compactForCapture(true,8,window))
        assertTrue(VoiceDecodePolicy.compactForCapture(true,8,2*window))
        assertTrue(VoiceDecodePolicy.compactForCapture(false,8,3*window))
        assertFalse(VoiceDecodePolicy.compactForCapture(false,8,window))
        assertEquals(25_000L,VoiceDecodePolicy.requestTimeoutMillis(false,true))
    }

    @Test fun fullModelRequiresConservativeMemoryHeadroom() {
        assertTrue(VoiceDecodePolicy.canAttemptFull(12_000_000_000L, 5_000_000_000L, false))
        assertFalse(VoiceDecodePolicy.canAttemptFull(12_000_000_000L, 3_999_999_999L, false))
        assertFalse(VoiceDecodePolicy.canAttemptFull(12_000_000_000L, 5_000_000_000L, true))
        assertFalse(VoiceDecodePolicy.canAttemptFull(5_999_999_999L, 4_000_000_000L, false))
        assertFalse(VoiceDecodePolicy.canAttemptFull(6_000_000_000L, 6_000_000_001L, false))
        assertFalse(VoiceDecodePolicy.canAttemptFull(0, -1, false))
    }

    @Test fun waveformUpdatesAreThrottledAndProgressIsClamped() {
        assertTrue(VoiceDecodePolicy.reportSamples(2048))
        assertFalse(VoiceDecodePolicy.reportSamples(512))
        assertTrue(VoiceDecodePolicy.reportSamples(4096))
        assertFalse(VoiceDecodePolicy.reportSamples(-2048))
        assertEquals(0f, VoiceDecodePolicy.progress(-100), 0f)
        assertEquals(1f, VoiceDecodePolicy.progress(Int.MAX_VALUE), 0f)
        assertEquals(0.5f, VoiceDecodePolicy.progress(VoiceNoteLimit.maxSamples/2), 0.00001f)
    }

    @Test fun onlyShortQuietTailsAfterAPauseSkipInference() {
        val tail = ByteArray(16000)
        assertTrue(VoiceDecodePolicy.quietTail(tail,true))
        assertFalse(VoiceDecodePolicy.quietTail(tail,false))
        assertFalse(VoiceDecodePolicy.quietTail(tail.copyOf(16002),true))
        assertFalse(VoiceDecodePolicy.quietTail(tail.copyOf(57),true))
        tail[1] = -1
        assertFalse(VoiceDecodePolicy.quietTail(tail,true))
        tail[0] = -1
        assertTrue(VoiceDecodePolicy.quietTail(tail,true))
        tail[15998] = 0x45
        tail[15999] = 1
        assertFalse(VoiceDecodePolicy.quietTail(tail,true))
    }
}
