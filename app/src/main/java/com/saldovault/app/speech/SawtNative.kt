package com.saldovault.app.speech

import android.content.Context

internal object SawtNative {
    val available by lazy {
        try {
            System.loadLibrary("vaultsawt")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    @JvmStatic external fun open(path: String, threads: Int): Long
    @JvmStatic external fun decode(handle: Long, samples: FloatArray, offset: Int, count: Int, arabic: Boolean): ByteArray?
    @JvmStatic external fun cancel(handle: Long)
    @JvmStatic external fun close(handle: Long)
}

/** The diary worker owns decoding and closing. A second thread may request cancellation. */
internal class SawtRecognizer(context: Context) : AutoCloseable {
    private val pack = SawtPack.installed(context)
    private val lifecycle = Any()
    private var handle = 0L
    private var unavailable = false
    private var cancelled = false

    private fun handle(threads: Int): Long {
        val file = pack ?: return 0L
        synchronized(lifecycle) {
            if (unavailable || cancelled) return 0L
            if (handle != 0L) return handle
        }
        if (!SawtNative.available) return 0L
        val opened = SawtNative.open(file.absolutePath, threads)
        synchronized(lifecycle) {
            if (cancelled) {
                if (opened != 0L) SawtNative.close(opened)
                return 0L
            }
            handle = opened
            unavailable = opened == 0L
            return handle
        }
    }

    fun transcribe(samples: FloatArray, threads: Int, arabic: Boolean): ByteArray? {
        val active = handle(threads)
        if (active == 0L) return null
        return SawtNative.decode(active, samples, 0, samples.size, arabic)
    }

    fun cancel() = synchronized(lifecycle) {
        cancelled = true
        if (handle != 0L) SawtNative.cancel(handle)
    }

    override fun close() = synchronized(lifecycle) {
        cancelled = true
        if (handle != 0L) {
            SawtNative.close(handle)
            handle = 0L
        }
    }
}
