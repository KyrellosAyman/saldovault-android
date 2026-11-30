package com.saldovault.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class DeviceSecrets internal constructor(private val context:Context,private val alias:String) {
    constructor(context:Context):this(context,"saldovault.device.v1")

    companion object { private val keyLock=Any() }
    private val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun existingKey()=store.getKey(alias,null) as? SecretKey
    private fun wrappingKeyForWrite():SecretKey = synchronized(keyLock) {
        existingKey()?.let { return@synchronized it }
        val file=File(context.noBackupFilesDir,"database-key.v1")
        require(!databaseExists()&&!file.exists()&&!File(file.path+".bak").exists()) {
            "The device key is missing. Recover the wallet from an encrypted backup."
        }
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build())
            generateKey()
        }
    }
    private fun databaseExists():Boolean {
        val file=context.getDatabasePath("saldovault.db")
        return listOf("", "-wal", "-shm", "-journal").any { File(file.path+it).exists() }
    }
    fun seal(bytes:ByteArray):ByteArray=Cipher.getInstance("AES/GCM/NoPadding").run {
        init(Cipher.ENCRYPT_MODE,wrappingKeyForWrite())
        iv+doFinal(bytes)
    }
    fun unseal(bytes:ByteArray):ByteArray=synchronized(keyLock) {
        require(bytes.size>=28)
        val key=requireNotNull(existingKey()) { "The device key is missing. Recover the wallet from an encrypted backup." }
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,bytes.copyOfRange(0,12)))
            doFinal(bytes,12,bytes.size-12)
        }
    }
    fun databaseKey():ByteArray = synchronized(keyLock) {
        val file=AtomicFile(File(context.noBackupFilesDir,"database-key.v1"))
        val backup=File(file.baseFile.path+".bak")
        fun readKey(sealed:ByteArray):ByteArray {
            val raw=unseal(sealed)
            if(raw.size==32)return raw
            raw.fill(0)
            throw IllegalArgumentException("Database key format is invalid")
        }
        if(file.baseFile.exists()||backup.exists()) {
            // Authenticate and validate rollback before AtomicFile can replace the base.
            if(backup.exists())readKey(backup.readBytes()).fill(0)
            val sealed=file.readFully()
            check(!backup.exists()) { "Database key recovery could not finish" }
            return@synchronized readKey(sealed)
        }
        require(!databaseExists()) { "Database key is missing. Restore an encrypted backup; never replace the key over an existing database." }
        val raw=ByteArray(32).also(SecureRandom()::nextBytes)
        try {
            // Older AtomicFile implementations open the base path in startWrite().
            // Establish the wrapping key while the empty installation still has no base file.
            val sealed=seal(raw)
            val out=file.startWrite()
            try {
                out.write(sealed)
                file.finishWrite(out)
            } catch(failure:Exception) {
                file.failWrite(out)
                throw failure
            }
            raw
        } catch(failure:Exception) {
            raw.fill(0)
            throw failure
        }
    }
    fun rememberRecoverySecret(password:CharArray)=synchronized(keyLock) {
        val file=AtomicFile(File(context.noBackupFilesDir,"backup-secret.v1"));val out=file.startWrite()
        try { out.write(seal(String(password).toByteArray()));file.finishWrite(out) } catch(e:Exception) { file.failWrite(out);throw e }
    }
    fun recoverySecret():CharArray?=synchronized(keyLock) {
        val file=AtomicFile(File(context.noBackupFilesDir,"backup-secret.v1"))
        val backup=File(file.baseFile.path+".bak")
        if(!file.baseFile.exists()&&!backup.exists())return@synchronized null
        // Authenticate rollback before AtomicFile can replace the base.
        if(backup.exists())unseal(backup.readBytes()).fill(0)
        val sealed=file.readFully()
        check(!backup.exists()) { "Recovery secret recovery could not finish" }
        String(unseal(sealed)).toCharArray()
    }
}
