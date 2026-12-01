package com.saldovault.core

import kotlin.math.sqrt

object VoiceNoteLimit {
    const val sampleRate = 16_000
    const val maxSeconds = 120
    const val maxSamples = sampleRate * maxSeconds
    const val deadlineMillis = maxSeconds * 1_000L

    fun readableSamples(captured: Int, requested: Int): Int {
        require(captured in 0..maxSamples && requested >= 0)
        return minOf(requested, maxSamples - captured)
    }

    fun rms(frame: ShortArray, size: Int): Float {
        require(size in 0..frame.size)
        if (size == 0) return 0f
        var squared = 0.0
        for (index in 0 until size) {
            val amplitude = frame[index] / 32768.0
            squared += amplitude * amplitude
        }
        return sqrt(squared / size).toFloat()
    }
}
