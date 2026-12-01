package com.saldovault.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.PortableBackup
import com.saldovault.app.integration.BackupUnlockFailure
import com.saldovault.app.speech.DiaryAudio
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeout
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.math.BigDecimal
import java.time.Instant
import java.security.MessageDigest
import java.util.UUID

/** Explicit export phase only. Contains synthetic data/password/audio, never a real wallet. */
@RunWith(AndroidJUnit4::class)
class SecondDeviceRecoveryPhase {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val app get()=context.applicationContext as VaultApp
    private val fixture get()=File(context.filesDir,"qa-second-device")
    private fun keyDigest()=MessageDigest.getInstance("SHA-256")
        .digest(File(context.noBackupFilesDir,"database-key.v1").readBytes()).joinToString(""){"%02x".format(it)}
    private fun sourceKey()=requireNotNull(InstrumentationRegistry.getArguments().getString("sourceKeyHash"))
        .also { require(it.matches(Regex("[0-9a-f]{64}"))) }

    @Test fun exportSyntheticArchiveForCleanReleaseInstallation():Unit=runBlocking {
        app.repository.seed()
        val identity=UUID.randomUUID().toString();val name="second-device-$identity.db";val session=UUID.randomUUID().toString()
        System.loadLibrary("sqlcipher")
        val db=Room.databaseBuilder(context,VaultDatabase::class.java,name).openHelperFactory(SupportOpenHelperFactory(ByteArray(32){83})).build()
        val repo=VaultRepository(db);var archive:File?=null
        try {
            repo.seed();repo.setting("language","en");repo.setting("theme","dark");repo.setting("currency","EGP");repo.setting("appLock","false");repo.setting("privacyScreen","false")
            repo.createAccount("Recovery Euro",Currency.EUR,AccountType.ASSET,0,PaymentMethod.DEBIT,null,"second-device-euro")
            repo.saveCategory(Category("recovery-books","Recovery books","كتب الاستعادة","📚","#4E7699",listOf("كتاب")))
            val now=Instant.now();repo.saveFx(FxSnapshot("second-device-rate","QA synthetic",now,now,null,mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal.ONE,Currency.EGP to BigDecimal("50"))))
            repo.postPayment("second-device-euro","salary",100000,EntryKind.INCOME,"Recovery euro salary",now,"second-device-salary")
            repo.postPayment("second-device-euro","recovery-books",2500,EntryKind.EXPENSE,"Recovery book purchase",now,"second-device-books",tags=listOf("VIP","رحلة"))
            repo.dao.document(DocumentRow(session,"voice",JSONObject().put("status","ready").put("startedAt",now.toEpochMilli()).put("transcript","دفعت25 euro for books").toString()))
            val pcm=ByteArray(64000){(it%251).toByte()};val audio=File(context.noBackupFilesDir,"voice/$session/00000000.pcm.aes");audio.parentFile!!.mkdirs();audio.writeBytes(DeviceSecrets(context).seal(pcm));pcm.fill(0)
            repo.dao.document(DocumentRow("chunk:$session:0","voicechunk",JSONObject().put("session",session).put("sequence",0).put("path",audio.absolutePath).put("status","done").put("transcript","دفعت25 euro for books").put("startSample",0L).put("overlapSamples",0).put("newSamples",32000).toString()))
            archive=PortableBackup(context,repo).create("Synthetic recovery 2026".toCharArray(),true)
            val destination=File(fixture,"second-device.svbackup");destination.parentFile!!.mkdirs();archive.copyTo(destination,overwrite=true)
            File(fixture,"source-key.sha256").writeText(keyDigest())
            File(fixture,"source-key-check.aes").writeBytes(DeviceSecrets(context).seal(byteArrayOf(6,2,6)))
            assertTrue(destination.length()>52);assertEquals(97500L,repo.snapshot().balance("second-device-euro"))
        }finally { archive?.delete();db.close();context.deleteDatabase(name);File(context.noBackupFilesDir,"voice/$session").deleteRecursively() }
    }

    @Test fun recoverOnFreshInstallWithIndependentKey():Unit=runBlocking {
        val repo=app.repository
        withTimeout(20_000) { app.scope.coroutineContext[Job]!!.children.toList().forEach { it.join() } }
        repo.seed()
        assertNotEquals("The destination must have a new wallet key",sourceKey(),keyDigest())
        val sealedBySource=File(fixture,"source-key-check.aes").readBytes()
        assertTrue("The new install must not decrypt data with the previous device key",
            runCatching { DeviceSecrets(context).unseal(sealedBySource) }.exceptionOrNull() is javax.crypto.AEADBadTagException)
        assertFalse(repo.snapshot().accounts.any { it.id=="second-device-euro" })
        val archive=File(fixture,"second-device.svbackup")
        repo.createAccount("Existing test wallet",Currency.EGP,AccountType.ASSET,3000,null,null,"restore-existing")
        val wrong="wrong synthetic recovery password".toCharArray()
        val refusal=runCatching { PortableBackup(context,repo).restore(archive,wrong) }.exceptionOrNull()
        assertTrue(refusal is BackupUnlockFailure)
        assertEquals(3000L,repo.snapshot().balance("restore-existing"))
        assertTrue(wrong.all { it=='\u0000' })
        PortableBackup(context,repo).restore(archive,"Synthetic recovery 2026".toCharArray())
        verifyRecovered(repo)
    }

    @Test fun verifyRecoveryAfterProcessRestart():Unit=runBlocking {
        verifyRecovered(app.repository)
    }

    private suspend fun verifyRecovered(repo:VaultRepository) {
        val snapshot=repo.snapshot()
        assertNotEquals("Restore must retain the destination key",sourceKey(),keyDigest())
        assertEquals(97500L,snapshot.balance("second-device-euro"))
        assertFalse(snapshot.accounts.any { it.id=="restore-existing" })
        assertEquals(setOf("second-device-salary","second-device-books"),snapshot.entries.map { it.idempotencyKey }.toSet())
        val purchase=snapshot.entries.single { it.idempotencyKey=="second-device-books" }
        assertEquals(setOf("VIP","رحلة"),snapshot.tags(purchase.id).toSet())
        assertTrue(snapshot.categoryRows().any { it.id=="recovery-books"&&it.arabic=="كتب الاستعادة" })
        assertEquals("false",snapshot.setting("driveConnected","missing"))
        assertEquals("false",snapshot.setting("backupEnabled","missing"))
        assertEquals("false",snapshot.setting("appLock","missing"))
        val expectedAudio=ByteArray(64000){(it%251).toByte()}
        assertArrayEquals(expectedAudio,DiaryAudio.read(context,snapshot.docs("voicechunk").single()))
    }
}
