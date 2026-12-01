package com.saldovault.core

import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Printable 256-bit recovery key. The prefix distinguishes it from a legacy passphrase. */
object BackupRecoveryKey {
    private const val PREFIX = "SVK1-"
    private const val DIGITS = "0123456789ABCDEF"
    private val random = SecureRandom()

    fun generate(): String {
        val bytes = ByteArray(32).also(random::nextBytes)
        return try {
            buildString {
                append(PREFIX)
                bytes.forEachIndexed { index, byte ->
                    if (index > 0 && index % 4 == 0) append('-')
                    val value = byte.toInt() and 255
                    append(DIGITS[value shr 4])
                    append(DIGITS[value and 15])
                }
            }
        } finally {
            bytes.fill(0)
        }
    }

    fun isValid(text: String): Boolean {
        val formatted = text.toCharArray()
        return try {
            val bytes = decode(formatted) ?: return false
            bytes.fill(0)
            true
        } finally {
            formatted.fill('\u0000')
        }
    }

    fun matches(generated: String, entered: String): Boolean {
        val expected = generated.toCharArray()
        val actual = entered.toCharArray()
        val expectedBytes = decode(expected)
        val actualBytes = decode(actual)
        return try {
            expectedBytes != null && actualBytes != null &&
                java.security.MessageDigest.isEqual(expectedBytes, actualBytes)
        } finally {
            expected.fill('\u0000')
            actual.fill('\u0000')
            expectedBytes?.fill(0)
            actualBytes?.fill(0)
        }
    }

    internal fun decode(text: CharArray): ByteArray? {
        val start = text.indexOfFirst { !it.isWhitespace() }
        if (start < 0 || start > text.size - PREFIX.length ||
            PREFIX.indices.any { text[start + it].uppercaseChar() != PREFIX[it] }) return null

        val bytes = ByteArray(32)
        var digits = 0
        for (index in start + PREFIX.length until text.size) {
            val char = text[index]
            if (char == '-' || char.isWhitespace()) continue
            val digit = DIGITS.indexOf(char.uppercaseChar())
            if (digit < 0 || digits >= 64) break
            val previous = bytes[digits / 2].toInt()
            bytes[digits / 2] = if (digits % 2 == 0) (digit shl 4).toByte()
                else (previous or digit).toByte()
            digits++
            if (digits == 64) {
                if ((index + 1 until text.size).all { text[it].isWhitespace() }) return bytes
                break
            }
        }
        bytes.fill(0)
        return null
    }

    /** RFC 5869 extract, then the first and only SHA-256 expansion block. */
    internal fun wrappingKey(secret: ByteArray, salt: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = mac.doFinal(secret)
        return try {
            mac.init(SecretKeySpec(prk, "HmacSHA256"))
            mac.update("SaldoVault backup v3 key wrap".toByteArray(Charsets.US_ASCII))
            mac.doFinal(byteArrayOf(1))
        } finally {
            prk.fill(0)
        }
    }
}
