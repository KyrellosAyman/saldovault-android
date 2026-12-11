package com.saldovault.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.PortableBackup
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

/** Explicit export phase only. Contains synthetic data/password/audio, never a real wallet. */
@RunWith(AndroidJUnit4::class)
class SecondDeviceRecoveryPhase {
    @Test fun exportSyntheticArchiveForCleanReleaseInstallation()=runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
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
            val destination=File(context.filesDir,"qa-second-device/second-device.svbackup");destination.parentFile!!.mkdirs();archive.copyTo(destination,overwrite=true)
            assertTrue(destination.length()>52);assertEquals(97500L,repo.snapshot().balance("second-device-euro"))
        }finally { archive?.delete();db.close();context.deleteDatabase(name);File(context.noBackupFilesDir,"voice/$session").deleteRecursively() }
    }
}
