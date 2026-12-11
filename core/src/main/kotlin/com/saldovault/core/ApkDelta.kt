package com.saldovault.core

import java.io.*
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/** Exact signed APK byte reconstruction, never ZIP reserialization. */
object ApkDelta {
    const val MAX_APK_BYTES = 2_000_000_000L
    private val magic = "SVDELTA1".toByteArray(Charsets.US_ASCII)
    fun sha256(file: File, checkCancelled: () -> Unit = {}): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val b = ByteArray(131072)
            while (true) {
                checkCancelled()
                val n = input.read(b)
                if (n < 0) break
                digest.update(b, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun reconstruct(base: File, patch: File, output: File, expectedBytes: Long,
                    progress: (Long) -> Unit = {}, checkCancelled: () -> Unit = {}) {
        require(expectedBytes in 1..MAX_APK_BYTES)
        require(base.isFile && patch.isFile && !output.exists())
        require(output.canonicalFile != base.canonicalFile && output.canonicalFile != patch.canonicalFile)
        try {
            RandomAccessFile(base, "r").use { source ->
                DataInputStream(GZIPInputStream(patch.inputStream().buffered(), 131072)).use { input ->
                    val header = ByteArray(magic.size).also(input::readFully)
                    require(header.contentEquals(magic) && input.readLong() == expectedBytes) { "Invalid delta header" }
                    output.outputStream().buffered().use { target ->
                        val buf = ByteArray(131072)
                        var written = 0L
                        var operations = 0
                        while (true) {
                            checkCancelled()
                            val op = input.readUnsignedByte()
                            if (op == 'E'.code) break
                            require(++operations <= 500_000) { "Too many delta operations" }
                            val offset = if (op == 'C'.code) input.readLong() else 0L
                            val length = input.readLong()
                            require(length > 0 && length <= expectedBytes - written) { "Invalid delta length" }
                            if (op == 'C'.code) {
                                require(offset >= 0 && offset <= source.length() && length <= source.length() - offset)
                                source.seek(offset)
                            } else require(op == 'L'.code) { "Invalid delta operation" }
                            var remaining = length
                            while (remaining > 0) {
                                checkCancelled()
                                val count = minOf(remaining, buf.size.toLong()).toInt()
                                if (op == 'C'.code) source.readFully(buf, 0, count) else input.readFully(buf, 0, count)
                                target.write(buf, 0, count)
                                remaining -= count
                                written += count
                                progress(written)
                            }
                        }
                        require(written == expectedBytes && input.read() == -1) { "Incomplete or trailing delta data" }
                    }
                }
            }
        } catch (e: Throwable) {
            output.delete()
            throw e
        }
    }
}
