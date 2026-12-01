package com.saldovault.app

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.DeviceSecrets
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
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
        val alias="saldovault.test.${UUID.randomUUID()}"
        val repo=(context.applicationContext as VaultApp).repository
        repo.seed()
        val before=repo.snapshot()
        val realKey=File(context.noBackupFilesDir,"database-key.v1")
        fun keyDigest()=MessageDigest.getInstance("SHA-256").digest(realKey.readBytes())
        val originalKey=keyDigest()
        try {
            block(DeviceSecrets(scoped,alias),File(root,"database-key.v1"),scoped.getDatabasePath("saldovault.db"))
            val after=repo.snapshot()
            assertTrue("Key tests must preserve the original ledger",before.accounts.toSet()==after.accounts.toSet()&&
                before.entries.toSet()==after.entries.toSet())
            assertTrue("Key tests must preserve the original wrapped key",MessageDigest.isEqual(originalKey,keyDigest()))
        } finally {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null);deleteEntry(alias) }
            check(root.parentFile==context.noBackupFilesDir&&root.deleteRecursively())
        }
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

    @Test fun freshInstallationCreatesAndReopensAnAuthenticatedDatabaseKey():Unit=runBlocking {
        isolated { secrets,base,database->
            assertFalse(base.exists())
            assertFalse(database.exists())
            val newKey=secrets.databaseKey()
            try {
                assertEquals(32,newKey.size)
                val committed=base.readBytes()
                assertEquals(60,committed.size)
                val reopened=secrets.databaseKey()
                try { assertArrayEquals(newKey,reopened) }finally { reopened.fill(0) }
                assertArrayEquals(committed,base.readBytes())
                assertFalse(File(base.path+".bak").exists())
            }finally { newKey.fill(0) }
        }
    }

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
    @Test fun lostDeviceAliasNeverCreatesAReplacementOverAnExistingWallet()=runBlocking {
        isolated { _,base,database->
            val context=InstrumentationRegistry.getInstrumentation().targetContext
            val scoped=object:ContextWrapper(context) {
                override fun getNoBackupFilesDir():File=base.parentFile!!
                override fun getDatabasePath(name:String):File=File(base.parentFile,name)
            }
            val alias="saldovault.test.${UUID.randomUUID()}"
            val store=java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val secrets=DeviceSecrets(scoped,alias)
            try {
                secrets.databaseKey().fill(0)
                val keyCiphertext=base.readBytes()
                val wallet=byteArrayOf(3,1,4,1,5)
                database.writeBytes(wallet)
                store.deleteEntry(alias)
                assertThrows(IllegalArgumentException::class.java) { secrets.databaseKey().fill(0) }
                assertThrows(IllegalArgumentException::class.java) { secrets.seal(byteArrayOf(42)) }
                store.load(null)
                assertFalse(store.containsAlias(alias))
                assertArrayEquals(keyCiphertext,base.readBytes())
                assertArrayEquals(wallet,database.readBytes())
            } finally { store.deleteEntry(alias) }
        }
    }

    @Test fun orphanedDatabaseJournalPreventsNewKeyCreation()=runBlocking {
        isolated { secrets,base,database->
            val journal=File(database.path+"-wal").apply { writeBytes(byteArrayOf(3,2,1)) }
            assertThrows(IllegalArgumentException::class.java) { secrets.databaseKey().fill(0) }
            assertFalse(base.exists())
            assertArrayEquals(byteArrayOf(3,2,1),journal.readBytes())
        }
    }

    @Test fun missingAndCorruptKeysNeverGenerateReplacementOverWallet()=runBlocking {
        isolated { secrets,base,database->
            val expected=ByteArray(32){(it+1).toByte()}
            val fixture=secrets.seal(expected)
            val marker=byteArrayOf(3,1,4,1,5);database.writeBytes(marker)
            var missingRejected=false
            try { secrets.databaseKey().fill(0) }catch(_:IllegalArgumentException){missingRejected=true}
            assertTrue("Existing database must prevent replacement-key generation",missingRejected)
            assertFalse(base.exists());assertFalse(File(base.path+".bak").exists());assertArrayEquals(marker,database.readBytes())
            try {
                base.writeBytes(fixture)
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
