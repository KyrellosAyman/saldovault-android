package com.saldovault.core

import java.io.*
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.*

/** Bounded-memory authenticated stream. Index, size and terminal frame prevent reorder/truncation. */
object FramedBackup {
    private val legacyMagic = "SVBK0002".toByteArray(Charsets.US_ASCII)
    private val recoveryMagic = "SVBK0003".toByteArray(Charsets.US_ASCII)
    private val random = SecureRandom()
    private const val LEGACY_HEADER = 32
    private const val RECOVERY_PREFIX = 60
    private const val WRAPPED_KEY = 48
    private const val BLOCK=65536
    const val MAX_BYTES=4L*1024*1024*1024
    class InvalidRecoveryKey : IllegalArgumentException("Enter the recovery key used to create this backup")

    private class Header(val bytes: ByteArray, val nonce: ByteArray, val key: ByteArray)

    private fun key(password:CharArray,salt:ByteArray):ByteArray {
        require(password.size>=12) { "Use at least 12 characters for the recovery secret" }
        val spec=PBEKeySpec(password,salt,210000,256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }finally{spec.clearPassword()}
    }
    private fun version(bytes: ByteArray): Int = when {
        bytes.size < 8 -> 0
        legacyMagic.indices.all { bytes[it] == legacyMagic[it] } -> 2
        recoveryMagic.indices.all { bytes[it] == recoveryMagic[it] } -> 3
        else -> 0
    }
    fun isFormat(bytes: ByteArray) = version(bytes) != 0

    /** Header plus the shortest authenticated terminal frame, for staging-file identification. */
    fun minimumEnvelopeBytes(bytes: ByteArray): Long? = when (version(bytes)) {
        2 -> LEGACY_HEADER + 25L
        3 -> RECOVERY_PREFIX + WRAPPED_KEY + 25L
        else -> null
    }

    private fun randomBytes(size: Int) = ByteArray(size).also(random::nextBytes)

    private fun wrapCipher(mode: Int, recoveryKey: ByteArray, prefix: ByteArray): Cipher {
        val wrappingKey = BackupRecoveryKey.wrappingKey(recoveryKey, prefix.copyOfRange(8, 40))
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(wrappingKey, "AES"), GCMParameterSpec(128, prefix.copyOfRange(40, 52)))
                updateAAD(prefix)
            }
        } finally {
            wrappingKey.fill(0)
        }
    }

    private fun newHeader(password: CharArray): Header {
        val nonce = randomBytes(8)
        val recoveryKey = BackupRecoveryKey.decode(password)
        if (recoveryKey == null) {
            val salt = randomBytes(16)
            return Header(legacyMagic + salt + nonce, nonce, key(password, salt))
        }

        val dataKey = randomBytes(32)
        try {
            val prefix = recoveryMagic + randomBytes(32) + randomBytes(12) + nonce
            val wrapped = wrapCipher(Cipher.ENCRYPT_MODE, recoveryKey, prefix).doFinal(dataKey)
            return Header(prefix + wrapped, nonce, dataKey)
        } catch (failure: Exception) {
            dataKey.fill(0)
            throw failure
        } finally {
            recoveryKey.fill(0)
        }
    }

    private fun readHeader(source: DataInputStream, password: CharArray): Header {
        val magic = ByteArray(8).also(source::readFully)
        return when (version(magic)) {
            2 -> {
                val header = magic + ByteArray(LEGACY_HEADER - magic.size).also(source::readFully)
                Header(header, header.copyOfRange(24, 32), key(password, header.copyOfRange(8, 24)))
            }
            3 -> {
                val prefix = magic + ByteArray(RECOVERY_PREFIX - magic.size).also(source::readFully)
                val wrapped = ByteArray(WRAPPED_KEY).also(source::readFully)
                val recoveryKey = BackupRecoveryKey.decode(password) ?: throw InvalidRecoveryKey()
                try {
                    val dataKey = wrapCipher(Cipher.DECRYPT_MODE, recoveryKey, prefix).doFinal(wrapped)
                    Header(prefix + wrapped, prefix.copyOfRange(52, 60), dataKey)
                } finally {
                    recoveryKey.fill(0)
                }
            }
            else -> throw IllegalArgumentException("Invalid streaming backup")
        }
    }

    fun encrypt(output:OutputStream,password:CharArray):OutputStream {
        val material = newHeader(password)
        val header = material.bytes
        val nonce = material.nonce
        val derived = material.key
        try { output.write(header) } catch (failure: Exception) { derived.fill(0); throw failure }
        return object:OutputStream() {
            val buffer=ByteArray(BLOCK);var size=0;var index=0;var total=0L;var closed=false
            private fun frame(final:Boolean) {
                val metadata=ByteBuffer.allocate(9).putInt(index).putInt(size).put(if(final)1.toByte()else 0.toByte()).array()
                val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,SecretKeySpec(derived,"AES"),GCMParameterSpec(128,nonce+ByteBuffer.allocate(4).putInt(index).array()));cipher.updateAAD(header+metadata)
                output.write(metadata);output.write(cipher.doFinal(buffer,0,size));buffer.fill(0);size=0;index++
            }
            override fun write(b:Int){write(byteArrayOf(b.toByte()),0,1)}
            override fun write(b:ByteArray,off:Int,len:Int) {
                check(!closed);require(off>=0&&len>=0&&off<=b.size-len);require(total+len<=MAX_BYTES){"Backup exceeds 4 GB"};total+=len
                var at=off;var left=len
                while(left>0){val n=minOf(BLOCK-size,left);b.copyInto(buffer,size,at,at+n);size+=n;at+=n;left-=n;if(size==BLOCK)frame(false)}
            }
            override fun flush(){output.flush()}
            override fun close(){if(closed)return;try { if(size>0)frame(false);frame(true);output.flush() }finally{closed=true;buffer.fill(0);derived.fill(0)}}
        }
    }
    fun decrypt(input:InputStream,password:CharArray):InputStream {
        val source = DataInputStream(input)
        val material = readHeader(source, password)
        val header = material.bytes
        val nonce = material.nonce
        val derived = material.key
        return object:InputStream() {
            var buffer=ByteArray(0);var at=0;var index=0;var total=0L;var ended=false;var closed=false
            private fun frame():Boolean {
                if(ended)return false
                val metadata=ByteArray(9);source.readFully(metadata);val info=ByteBuffer.wrap(metadata);val sequence=info.int;val size=info.int;val terminal=info.get().toInt()
                require(sequence==index&&size in 0..BLOCK&&terminal in 0..1&&((terminal==1&&size==0)||(terminal==0&&size>0))) { "Invalid backup frame" }
                require(total+size<=MAX_BYTES){"Backup exceeds 4 GB"}
                val sealed=ByteArray(size+16);source.readFully(sealed)
                val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,SecretKeySpec(derived,"AES"),GCMParameterSpec(128,nonce+ByteBuffer.allocate(4).putInt(index).array()));cipher.updateAAD(header+metadata)
                buffer.fill(0);buffer=cipher.doFinal(sealed);at=0;index++;total+=size
                if(terminal==1){require(source.read()==-1){"Trailing backup data"};ended=true;derived.fill(0);return false}
                return true
            }
            override fun read():Int { val b=ByteArray(1);return if(read(b,0,1)<0)-1 else b[0].toInt() and 255 }
            override fun read(b:ByteArray,off:Int,len:Int):Int {
                check(!closed);require(off>=0&&len>=0&&off<=b.size-len);if(len==0)return 0
                if(at==buffer.size&&!frame())return -1
                val n=minOf(len,buffer.size-at);buffer.copyInto(b,off,at,at+n);at+=n;return n
            }
            override fun close(){if(closed)return;closed=true;buffer.fill(0);derived.fill(0);source.close()}
        }
    }
}
