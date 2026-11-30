package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.io.*

class FramedBackupTest {
    private val password="a long recovery secret".toCharArray()
    private fun seal(bytes:ByteArray,secret:CharArray=password)=ByteArrayOutputStream().also { out->FramedBackup.encrypt(out,secret).use { it.write(bytes) } }.toByteArray()
    private fun open(bytes:ByteArray,secret:CharArray=password)=FramedBackup.decrypt(bytes.inputStream(),secret).use { it.readBytes() }
    @Test fun multiFrameAndEmptyRoundTrips() {
        for(size in listOf(0,1,65535,65536,65537,210000)) {
            val plain=ByteArray(size){(it%251).toByte()};assertArrayEquals(plain,open(seal(plain)))
        }
    }
    @Test fun changedWrongPasswordAndTruncatedFinalFrameAreRejected() {
        val sealed=seal(ByteArray(80000){7})
        for(bytes in listOf(sealed.copyOf(sealed.size-1),sealed.copyOf(32+9+65536+16),sealed.copyOf().also { it[50]=(it[50].toInt() xor 1).toByte() },sealed+byteArrayOf(0)))assertTrue(runCatching { open(bytes) }.isFailure)
        assertTrue(runCatching { FramedBackup.decrypt(sealed.inputStream(),"different password".toCharArray()).use { it.readBytes() } }.isFailure)
    }
    @Test fun reorderedFrameIndexAndModifiedHeaderFailClosed() {
        val sealed=seal(ByteArray(70000))
        for(index in listOf(8,24,35,39))assertTrue(runCatching { open(sealed.copyOf().also { it[index]=(it[index].toInt() xor 1).toByte() }) }.isFailure)
    }

    @Test fun generatedKeyWrapsASeparateDataKeyForEverySnapshot() {
        val key=BackupRecoveryKey.generate()
        val secret=key.toCharArray()
        val plain=ByteArray(70000) { it.toByte() }
        val one=seal(plain,secret)
        val two=seal(plain,secret)
        assertEquals("SVBK0003",String(one,0,8,Charsets.US_ASCII))
        assertEquals(133L,FramedBackup.minimumEnvelopeBytes(one))
        assertArrayEquals(plain,open(one,secret))
        assertArrayEquals(plain,open(two,secret))
        // Independently unwrap both envelope keys using the documented wire format.
        fun unwrap(bytes:ByteArray):ByteArray {
            val prefix=bytes.copyOfRange(0,60)
            val wrapping=BackupRecoveryKey.wrappingKey(requireNotNull(BackupRecoveryKey.decode(secret)),prefix.copyOfRange(8,40))
            return javax.crypto.Cipher.getInstance("AES/GCM/NoPadding").run {
                init(javax.crypto.Cipher.DECRYPT_MODE,javax.crypto.spec.SecretKeySpec(wrapping,"AES"),
                    javax.crypto.spec.GCMParameterSpec(128,prefix.copyOfRange(40,52)))
                updateAAD(prefix)
                doFinal(bytes,60,48)
            }
        }
        assertFalse(unwrap(one).contentEquals(unwrap(two)))
        assertArrayEquals(plain,open(one,(" \n"+key.lowercase().replace("-"," ").replaceFirst(" ","-")+"\n").toCharArray()))
    }

    @Test fun generatedArchiveRejectsWrongKeyTamperingAndTruncatedTerminal() {
        val secret=BackupRecoveryKey.generate().toCharArray()
        val sealed=seal(ByteArray(80000){7},secret)
        assertThrows(FramedBackup.InvalidRecoveryKey::class.java) { open(sealed) }
        assertThrows(javax.crypto.BadPaddingException::class.java) { open(sealed,BackupRecoveryKey.generate().toCharArray()) }
        for(index in listOf(8,40,52,60,107,108,130,sealed.lastIndex)) {
            val changed=sealed.copyOf().also { it[index]=(it[index].toInt() xor 1).toByte() }
            assertTrue("Tampering at byte $index was accepted",runCatching { open(changed,secret) }.isFailure)
        }
        assertTrue(runCatching { open(sealed.copyOf(sealed.size-1),secret) }.isFailure)
    }

    @Test fun keyConfirmationChecksAllDigitsAndLegacyFormatStillReads() {
        val key=BackupRecoveryKey.generate()
        assertTrue(BackupRecoveryKey.isValid(key))
        assertFalse(BackupRecoveryKey.isValid("a previous passphrase"))
        assertTrue(BackupRecoveryKey.matches(key,key.lowercase()))
        assertFalse(BackupRecoveryKey.matches(key,key.dropLast(1)))
        assertFalse(BackupRecoveryKey.matches(key,key+"0"))
        assertFalse(BackupRecoveryKey.matches(key,key.dropLast(1)+(if(key.last()=='0') '1' else '0')))
        assertNotEquals(key,BackupRecoveryKey.generate())
        val old=seal(byteArrayOf(42))
        assertEquals("SVBK0002",String(old,0,8,Charsets.US_ASCII))
        assertEquals(57L,FramedBackup.minimumEnvelopeBytes(old))
        assertArrayEquals(byteArrayOf(42),open(old))
    }
}
