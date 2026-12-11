package com.saldovault.app

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

/** Real SQLCipher wallets in an isolated root; failed fixtures remain for diagnosis. */
@RunWith(AndroidJUnit4::class)
class DatabaseReopenTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var root:File
    private lateinit var scoped:Context
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private lateinit var original:String
    private lateinit var expected:String
    private var complete=false
    private val key get()=File(root,"database-key.v1")
    private val backup get()=File(key.path+".bak")
    private fun open() {
        val path=scoped.getDatabasePath("saldovault.db").canonicalFile
        check(path.parentFile==root&&path!=context.getDatabasePath("saldovault.db").canonicalFile)
        db=VaultDatabase.open(scoped)
        assertEquals("Refuse writes outside the isolated wallet",path,File(db.openHelper.writableDatabase.path).canonicalFile)
        repo=VaultRepository(db)
    }
    private suspend fun verifyWallet() {
        assertEquals(expected,repo.fingerprint())
        assertEquals(87500L,repo.snapshot().balance("bank"))
        assertEquals(2,repo.snapshot().entries.size)
    }
    private fun files()=root.walkTopDown().filter { it.isFile }.associate { it.relativeTo(root).path to MessageDigest.getInstance("SHA-256").digest(it.readBytes()).toList() }
    @Before fun prepare()=runBlocking {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        original=(context.applicationContext as VaultApp).repository.fingerprint()
        root=File(context.noBackupFilesDir.canonicalFile,"qa-sec02-reopen-${UUID.randomUUID()}")
        check(root.parentFile==context.noBackupFilesDir.canonicalFile&&root.mkdir())
        scoped=object:ContextWrapper(context) {
            override fun getApplicationContext():Context=this
            override fun getNoBackupFilesDir():File=root
            override fun getDatabasePath(name:String):File { require(name=="saldovault.db");return File(root,name) }
        }
        open();repo.seed()
        repo.createAccount("Synthetic bank",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.DEBIT,"4821","bank")
        repo.postPayment("bank","food",12500,EntryKind.EXPENSE,"Synthetic coffee",Instant.parse("2026-10-24T06:00:00Z"),"reopen:expense")
        expected=repo.fingerprint();verifyWallet();db.close()
        assertFalse("Fixture must be encrypted SQLCipher",scoped.getDatabasePath("saldovault.db").inputStream().use { String(it.readNBytes(16),Charsets.US_ASCII)=="SQLite format 3\u0000" })
    }
    @After fun close()=runBlocking {
        if(::db.isInitialized)db.close()
        if(::original.isInitialized)assertEquals(original,(context.applicationContext as VaultApp).repository.fingerprint())
        if(complete) {
            check(root.parentFile==context.noBackupFilesDir.canonicalFile&&root.name.startsWith("qa-sec02-reopen-"))
            // ContextWrapper.deleteDatabase delegates to the real context, so remove only this root.
            check(root.deleteRecursively())
        }
    }
    @Test fun normalAndRecoveredKeysReopenTheExactEncryptedLedger()=runBlocking {
        val ciphertext=key.readBytes()
        open();verifyWallet();db.close()
        for(damaged in listOf(false,true)) {
            check(key.renameTo(backup))
            if(damaged)key.writeBytes(ByteArray(28))
            open();verifyWallet();db.close()
            assertArrayEquals(ciphertext,key.readBytes());assertFalse(backup.exists())
        }
        complete=true
    }
    @Test fun corruptBackupRefusesWithoutChangingEncryptedDatabaseOrKeys()=runBlocking {
        backup.writeBytes(key.readBytes().also { it[it.lastIndex]=(it.last().toInt() xor 1).toByte() })
        val before=files();var refused=false
        try { open() }catch(_:javax.crypto.AEADBadTagException) { refused=true }
        assertTrue("Corrupt rollback must refuse before opening the wallet",refused)
        assertEquals(before,files())
        check(backup.delete());open();verifyWallet();db.close()
        complete=true
    }
    @Test fun missingKeyRefusesReplacementOverRealEncryptedDatabase()=runBlocking {
        val held=File(root,"fixture-held-key.v1");check(key.renameTo(held))
        val before=files();var refused=false
        try { open() }catch(_:IllegalArgumentException) { refused=true }
        assertTrue("Missing key must not replace an existing encrypted wallet",refused)
        assertEquals(before,files());assertFalse(key.exists());assertFalse(backup.exists())
        check(held.renameTo(key));open();verifyWallet();db.close()
        complete=true
    }
}
