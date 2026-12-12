package com.saldovault.core

/** The private decode IPC carries one bounded PCM window, never the whole note. */
object VoiceDecodePolicy {
    const val maxWindowSamples = 144_000
    const val maxPcmBytes = maxWindowSamples * 2
    const val previewThreads = 2
    const val reviewThreads = 4
    const val bindTimeoutMillis = 5_000L
    const val previewTimeoutMillis = 25_000L
    // Bound a stalled native call, especially the first heavy-model window.
    const val reviewTimeoutMillis = 60_000L
    const val compactTimeoutMillis = 45_000L
    const val cancelGraceMillis = 2_000L
    const val reconnectDelayMillis = cancelGraceMillis + 1_000L

    fun requestTimeoutMillis(compact: Boolean, preview: Boolean): Long = when {
        preview -> previewTimeoutMillis
        compact -> compactTimeoutMillis
        else -> reviewTimeoutMillis
    }
    // The installed high-quality model alone is ~2.55 GB. Leave room for its
    // inference buffers, the compact model, Android, and the encrypted wallet.
    const val minimumAvailableBytes = 4_000_000_000L
    const val minimumTotalBytes = 6_000_000_000L

    fun validPcmByteCount(bytes: Int): Boolean =
        bytes in 2..maxPcmBytes && bytes % 2 == 0

    // Leave room for the Android UI, encrypted ledger and CPU inference buffers.
    fun canAttemptBilingual(totalBytes:Long, availableBytes:Long, lowMemory:Boolean) =
        !lowMemory && totalBytes >= 3_000_000_000L && availableBytes in 1_400_000_000L..totalBytes

    // Leave CPU for AudioRecord and encryption. Catch up if a live decode
    // falls more than one full window behind. A short stopped note or a
    // saved-audio review can still use the bilingual decoder.
    fun compactForCapture(capturing:Boolean, processors:Int, pendingSamples:Int):Boolean =
        (capturing && processors <= previewThreads) ||
            pendingSamples >= 2 * 8 * VoiceNoteLimit.sampleRate

    fun canAttemptFull(totalBytes: Long, availableBytes: Long, lowMemory: Boolean): Boolean =
        !lowMemory && totalBytes >= minimumTotalBytes &&
            availableBytes >= minimumAvailableBytes && availableBytes <= totalBytes

    // Never skip speech based on average loudness. This test only applies
    // to a short residual tail following an observed pause. The unmodified
    // recording is retained, and progress still includes these samples.
    fun quietTail(pcm: ByteArray, afterPause: Boolean): Boolean {
        if (!afterPause || !validPcmByteCount(pcm.size) || pcm.size > VoiceNoteLimit.sampleRate) return false
        for (index in pcm.indices step 2) {
            val sample = (pcm[index].toInt() and 255) or (pcm[index + 1].toInt() shl 8)
            if (kotlin.math.abs(sample) >= 197) return false
        }
        return true
    }

    fun reportSamples(captured: Int): Boolean =
        captured >= 0 && captured % 2048 == 0

    fun progress(samples: Int): Float =
        samples.coerceIn(0, VoiceNoteLimit.maxSamples).toFloat() / VoiceNoteLimit.maxSamples
}

