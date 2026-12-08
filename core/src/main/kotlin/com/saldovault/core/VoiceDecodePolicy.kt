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

    fun canAttemptFull(totalBytes: Long, availableBytes: Long, lowMemory: Boolean): Boolean =
        !lowMemory && totalBytes >= minimumTotalBytes &&
            availableBytes >= minimumAvailableBytes && availableBytes <= totalBytes

    fun reportSamples(captured: Int): Boolean =
        captured >= 0 && captured % 2048 == 0

    fun progress(samples: Int): Float =
        samples.coerceIn(0, VoiceNoteLimit.maxSamples).toFloat() / VoiceNoteLimit.maxSamples
}

