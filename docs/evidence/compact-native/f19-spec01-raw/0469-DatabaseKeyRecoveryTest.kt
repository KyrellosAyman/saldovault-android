package com.saldovault.app

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.DeviceSecrets
import com.saldovault.app.data.fingerprint
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Synthetic key files and database marker; never replaces the application's key. */
@RunWith(AndroidJUnit4::class)
class DatabaseKeyRecoveryTest {
    private suspend fun isolated(block:(DeviceSecrets,File,File)->Unit) {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val root=File(context.noBackupFilesDir,"qa-sec02-key-${UUID.randomUUID()}");check(root.mkdir())
        val scoped=object:ContextWrapper(context) {
            override fun getNoBackupFilesDir():File=root
            override fun getDatabasePath(name:String):File=File(root,name)
        }
        val repo=(context.applicationContext as VaultApp).repository;val before=repo.fingerprint()
        try { block(DeviceSecrets(scoped),File(root,"database-key.v1"),scoped.getDatabasePath("saldovault.db"));assertEquals(before,repo.fingerprint()) }
        finally { check(root.parentFile==context.noBackupFilesDir&&root.deleteRecursively()) }
    }
    private suspend fun rejectedBackup(wrongLength:Boolean)=isolated { secrets,base,_->
        val expected=secrets.databaseKey()
        try {
            assertEquals(32,expected.size)
            val committed=base.readBytes()
            val damaged=if(wrongLength)secrets.seal(ByteArray(31){7}) else committed.copyOf().also { it[it.lastIndex]=(it.last().toInt() xor 1).toByte() }
            val backup=File(base.path+".bak").apply { writeBytes(damaged) }
            var rejected=false
            try { secrets.databaseKey().fill(0) }
            catch(_:javax.crypto.AEADBadTagException) { if(!wrongLength)rejected=true else throw AssertionError("Expected authenticated wrong-length refusal") }
            catch(_:IllegalArgumentException) { if(wrongLength)rejected=true else throw AssertionError("Expected ciphertext authentication refusal") }
            assertTrue("Invalid key backup must refuse recovery",rejected)
            assertArrayEquals("Refusal discarded the existing key ciphertext",committed,base.readBytes())
            assertTrue("Refusal consumed the invalid key backup",backup.isFile)
            assertArrayEquals(damaged,backup.readBytes())
        }finally { expected.fill(0) }
    }
    @Test fun corruptBackupRefusalPreservesBothKeyFiles()=runBlocking { rejectedBackup(false) }
    @Test fun authenticatedWrongLengthBackupCannotReplaceKey()=runBlocking { rejectedBackup(true) }

    @Test fun authenticatedWrongLengthBaseRefusesWithoutMutation()=runBlocking {
        isolated { secrets,base,_->
            val wrongLength=ByteArray(31){7}
            try {
                val sealed=secrets.seal(wrongLength);base.writeBytes(sealed)
                var rejected=false
                try { secrets.databaseKey().fill(0) }catch(_:IllegalArgumentException){rejected=true}
                assertTrue("Authenticated non-key bytes must not be returned as a database key",rejected)
                assertArrayEquals(sealed,base.readBytes());assertFalse(File(base.path+".bak").exists())
            }finally { wrongLength.fill(0) }
        }
    }

    @Test fun validBackupRecoversTheExactKeyOverMissingAndDamagedBases()=runBlocking {
        isolated { secrets,base,_->
            val expected=secrets.databaseKey()
            try {
                assertEquals(32,expected.size)
                val committed=base.readBytes()
                for(damagedBase in listOf(false,true)) {
                    val backup=File(base.path+".bak");check(base.renameTo(backup))
                    if(damagedBase)base.writeBytes(ByteArray(28))
                    val actual=secrets.databaseKey()
                    try { assertArrayEquals("Recovered key differs",expected,actual) }finally { actual.fill(0) }
                    assertArrayEquals(committed,base.readBytes());assertFalse(backup.exists())
                }
            }finally { expected.fill(0) }
        }
    }
    @Test fun missingAndCorruptKeysNeverGenerateReplacementOverWallet()=runBlocking {
        isolated { secrets,base,database->
            val marker=byteArrayOf(3,1,4,1,5);database.writeBytes(marker)
            var missingRejected=false
            try { secrets.databaseKey().fill(0) }catch(_:IllegalArgumentException){missingRejected=true}
            assertTrue("Existing database must prevent replacement-key generation",missingRejected)
            assertFalse(base.exists());assertFalse(File(base.path+".bak").exists());assertArrayEquals(marker,database.readBytes())
            val expected=ByteArray(32){(it+1).toByte()}
            try {
                base.writeBytes(secrets.seal(expected))
                val actual=secrets.databaseKey()
                try { assertArrayEquals(expected,actual) }finally { actual.fill(0) }
                val damaged=base.readBytes().also { it[it.lastIndex]=(it.last().toInt() xor 1).toByte() };base.writeBytes(damaged)
                var corruptRejected=false
                try { secrets.databaseKey().fill(0) }catch(_:javax.crypto.AEADBadTagException){corruptRejected=true}
                assertTrue("Corrupt base must refuse replacement",corruptRejected)
                assertArrayEquals(damaged,base.readBytes());assertArrayEquals(marker,database.readBytes())
            }finally { expected.fill(0) }
        }
    }
}
