package com.saldovault.app

import android.content.ContextWrapper
import android.util.AtomicFile
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.DeviceSecrets
import com.saldovault.app.data.fingerprint
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/** Separate synthetic secret files; the application's recovery secret is never replaced. */
@RunWith(AndroidJUnit4::class)
class DeviceSecretRecoveryTest {
    private suspend fun isolated(block:suspend (DeviceSecrets,AtomicFile)->Unit) {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val root=File(context.noBackupFilesDir,"qa-job01-secret-${UUID.randomUUID()}")
        check(root.mkdir())
        val scoped=object:ContextWrapper(context) { override fun getNoBackupFilesDir():File=root }
        val repo=(context.applicationContext as VaultApp).repository
        val before=repo.fingerprint()
        try { block(DeviceSecrets(scoped),AtomicFile(File(root,"backup-secret.v1")));assertEquals(before,repo.fingerprint()) }
        finally { check(root.parentFile==context.noBackupFilesDir&&root.deleteRecursively()) }
    }
    private suspend fun recover(damagedBase:Boolean)=isolated { secrets,file->
        val expected="Synthetic schedule recovery 2026".toCharArray()
        var actual:CharArray?=null
        try {
            secrets.rememberRecoverySecret(expected)
            val sealed=file.baseFile.readBytes();val backup=File(file.baseFile.path+".bak")
            check(file.baseFile.renameTo(backup))
            if(damagedBase)file.baseFile.writeBytes(ByteArray(28))
            actual=secrets.recoverySecret()
            assertNotNull("Recoverable sealed secret was lost",actual)
            assertTrue("Recovered secret differs",expected.contentEquals(actual!!))
            assertArrayEquals("Last committed ciphertext must be recovered",sealed,file.baseFile.readBytes())
            assertFalse("Consumed backup should be recovered through AtomicFile",backup.exists())
        }finally { expected.fill('\u0000');actual?.fill('\u0000') }
    }
    @Test fun missingBaseRecoversItsExistingSealedBackup()=runBlocking { recover(false) }
    @Test fun damagedBaseRecoversItsExistingSealedBackup()=runBlocking { recover(true) }

    @Test fun absentNormalAndCorruptSecretReadsKeepTheirExistingMeaning()=runBlocking {
        isolated { secrets,file->
            assertNull(secrets.recoverySecret());assertFalse(file.baseFile.exists())
            val expected="Synthetic unchanged secret 2026".toCharArray()
            try {
                secrets.rememberRecoverySecret(expected)
                val actual=requireNotNull(secrets.recoverySecret())
                try { assertTrue("Normal secret changed",expected.contentEquals(actual)) }finally { actual.fill('\u0000') }
                val damaged=file.baseFile.readBytes().also { it[it.lastIndex]=(it.last().toInt() xor 1).toByte() }
                file.baseFile.writeBytes(damaged)
                var rejected=false
                try { secrets.recoverySecret()?.fill('\u0000') }catch(_:javax.crypto.AEADBadTagException){rejected=true}
                assertTrue("Corrupt secret must not be accepted or replaced",rejected)
                assertArrayEquals(damaged,file.baseFile.readBytes())
            }finally { expected.fill('\u0000') }
        }
    }

    @Test fun corruptBackupRefusalPreservesBothExistingCiphertexts()=runBlocking {
        isolated { secrets,file->
            val expected="Synthetic preserved secret 2026".toCharArray()
            try {
                secrets.rememberRecoverySecret(expected)
                val committed=file.baseFile.readBytes()
                val damaged=committed.copyOf().also { it[it.lastIndex]=(it.last().toInt() xor 1).toByte() }
                val backup=File(file.baseFile.path+".bak");backup.writeBytes(damaged)
                var rejected=false
                try { secrets.recoverySecret()?.fill('\u0000') }catch(_:javax.crypto.AEADBadTagException){rejected=true}
                assertTrue("Unauthenticated backup must refuse recovery",rejected)
                assertArrayEquals("Refusal discarded the existing base ciphertext",committed,file.baseFile.readBytes())
                assertTrue("Refusal consumed the damaged backup",backup.isFile)
                assertArrayEquals(damaged,backup.readBytes())
            }finally { expected.fill('\u0000') }
        }
    }

    @Test fun concurrentSecretHelpersKeepCompleteReadableWrites()=runBlocking {
        isolated { secrets,_->
            val first="Synthetic concurrent secret A 2026".toCharArray()
            val second="Synthetic concurrent secret B 2026".toCharArray()
            try {
                secrets.rememberRecoverySecret(first)
                val writing=AtomicBoolean(true);val start=CompletableDeferred<Unit>()
                coroutineScope {
                    val writer=async(Dispatchers.IO) {
                        start.await()
                        try { repeat(32){secrets.rememberRecoverySecret(if(it%2==0)first else second);yield()} }
                        finally { writing.set(false) }
                    }
                    val reader=async(Dispatchers.IO) {
                        start.await();var overlapping=0
                        repeat(64) {
                            if(writing.get())overlapping++
                            val actual=requireNotNull(secrets.recoverySecret())
                            try { assertTrue("Concurrent read returned partial or unexpected secret",actual.contentEquals(first)||actual.contentEquals(second)) }
                            finally { actual.fill('\u0000') }
                            yield()
                        }
                        assertTrue("Requires reader calls while writer is active",overlapping>0)
                    }
                    start.complete(Unit);writer.await();reader.await()
                }
                val actual=requireNotNull(secrets.recoverySecret())
                try { assertTrue("Final committed write was lost",actual.contentEquals(second)) }finally { actual.fill('\u0000') }
            }finally { first.fill('\u0000');second.fill('\u0000') }
        }
    }
}
