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

class DeviceSecrets(private val context:Context) {
    companion object { private val keyLock=Any() }
    private val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun wrappingKey():SecretKey = synchronized(keyLock) {
        val alias="saldovault.device.v1"
        (store.getKey(alias,null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build());generateKey()
        }
    }
    fun seal(bytes:ByteArray):ByteArray=Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE,wrappingKey());iv+doFinal(bytes) }
    fun unseal(bytes:ByteArray):ByteArray { require(bytes.size>=28);return Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE,wrappingKey(),GCMParameterSpec(128,bytes.copyOfRange(0,12)));doFinal(bytes,12,bytes.size-12) } }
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
        require(!context.getDatabasePath("saldovault.db").exists()) { "Database key is missing. Restore an encrypted backup; never replace the key over an existing database." }
        val raw=ByteArray(32).also(SecureRandom()::nextBytes);val out=file.startWrite()
        try { out.write(seal(raw));file.finishWrite(out) } catch(e:Exception) { file.failWrite(out);throw e }
        raw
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
