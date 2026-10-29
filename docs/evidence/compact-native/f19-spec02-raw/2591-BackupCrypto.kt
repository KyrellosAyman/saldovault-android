package com.saldovault.core

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Portable authenticated format; independent of device Keystore so a new phone can restore it. */
object BackupCrypto {
    private val magic="SVBK0001".toByteArray(Charsets.US_ASCII)
    private const val rounds=210_000
    private const val maxBytes=128*1024*1024
    private fun key(password: CharArray, salt: ByteArray): ByteArray {
        require(password.size>=12) { "Use at least 12 characters for the recovery secret" }
        val spec=PBEKeySpec(password,salt,rounds,256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
    }
    fun encrypt(plain: ByteArray,password: CharArray): ByteArray {
        require(plain.size<=maxBytes)
        val salt=ByteArray(16).also(SecureRandom()::nextBytes);val iv=ByteArray(12).also(SecureRandom()::nextBytes)
        val header=magic+salt+iv;val derived=key(password,salt)
        return try { val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,SecretKeySpec(derived,"AES"),GCMParameterSpec(128,iv));c.updateAAD(header);header+c.doFinal(plain) } finally { derived.fill(0) }
    }
    fun decrypt(bytes: ByteArray,password: CharArray): ByteArray {
        require(bytes.size in 52..maxBytes+52 && bytes.copyOfRange(0,8).contentEquals(magic)) { "Invalid backup envelope" }
        val derived=key(password,bytes.copyOfRange(8,24));val c=Cipher.getInstance("AES/GCM/NoPadding")
        return try { c.init(Cipher.DECRYPT_MODE,SecretKeySpec(derived,"AES"),GCMParameterSpec(128,bytes.copyOfRange(24,36)));c.updateAAD(bytes.copyOfRange(0,36));c.doFinal(bytes,36,bytes.size-36) } finally { derived.fill(0) }
    }
}
