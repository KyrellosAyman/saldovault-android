package com.saldovault.core

import java.io.*
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.*

/** Bounded-memory authenticated stream. Index, size and terminal frame prevent reorder/truncation. */
object FramedBackup {
    private val magic="SVBK0002".toByteArray(Charsets.US_ASCII)
    private const val BLOCK=65536
    const val MAX_BYTES=4L*1024*1024*1024
    private fun key(password:CharArray,salt:ByteArray):ByteArray {
        require(password.size>=12) { "Use at least 12 characters for the recovery secret" }
        val spec=PBEKeySpec(password,salt,210000,256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }finally{spec.clearPassword()}
    }
    fun isFormat(bytes:ByteArray)=bytes.size>=8&&bytes.copyOfRange(0,8).contentEquals(magic)
    fun encrypt(output:OutputStream,password:CharArray):OutputStream {
        val salt=ByteArray(16).also(SecureRandom()::nextBytes);val nonce=ByteArray(8).also(SecureRandom()::nextBytes)
        val header=magic+salt+nonce;val derived=key(password,salt);output.write(header)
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
        val source=DataInputStream(input);val header=ByteArray(32);source.readFully(header);require(isFormat(header)) { "Invalid streaming backup" }
        val derived=key(password,header.copyOfRange(8,24));val nonce=header.copyOfRange(24,32)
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
