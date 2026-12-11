package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.io.*

class FramedBackupTest {
    private val password="a long recovery secret".toCharArray()
    private fun seal(bytes:ByteArray)=ByteArrayOutputStream().also { out->FramedBackup.encrypt(out,password).use { it.write(bytes) } }.toByteArray()
    private fun open(bytes:ByteArray)=FramedBackup.decrypt(bytes.inputStream(),password).use { it.readBytes() }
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
}
