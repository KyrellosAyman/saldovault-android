package com.saldovault.app

import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.app.speech.DiaryAudio
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PortableFeaturesTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="portable-${UUID.randomUUID()}.db"
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private val sessions=mutableListOf<String>()
    private val files=mutableListOf<File>()
    private val password="Synthetic recovery 1234"
    @Before fun setup()=runBlocking {
        System.loadLibrary("sqlcipher")
        db=Room.databaseBuilder(context,VaultDatabase::class.java,name).openHelperFactory(SupportOpenHelperFactory(ByteArray(32){42})).build();repo=VaultRepository(db);repo.seed()
        repo.createAccount("Euro bank",Currency.EUR,AccountType.ASSET,100000,PaymentMethod.DEBIT,null,"euro")
    }
    @After fun cleanup(){db.close();context.deleteDatabase(name);files.forEach { it.delete() };sessions.forEach { File(context.noBackupFilesDir,"voice/$it").deleteRecursively() }}
    private suspend fun audio():Pair<String,ByteArray> {
        val id=UUID.randomUUID().toString();sessions+=id
        repo.dao.document(DocumentRow(id,"voice",JSONObject().put("status","ready").put("startedAt",System.currentTimeMillis()).put("transcript","دفعت 25 euro for coffee").toString()))
        val bytes=ByteArray(64000){(it%251).toByte()};val file=File(context.noBackupFilesDir,"voice/$id/00000000.pcm.aes");file.parentFile!!.mkdirs();file.writeBytes(DeviceSecrets(context).seal(bytes))
        repo.dao.document(DocumentRow("chunk:$id:0","voicechunk",JSONObject().put("session",id).put("sequence",0).put("path",file.absolutePath).put("status","done").put("transcript","دفعت 25 euro for coffee").toString()))
        return id to bytes
    }
    @Test fun personalImageAndOriginalAudioSurvivePortableRestore()=runBlocking {
        val bitmap=Bitmap.createBitmap(40,80,Bitmap.Config.ARGB_8888);bitmap.eraseColor(android.graphics.Color.BLUE)
        val input=ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }.toByteArray();bitmap.recycle()
        val asset=CategoryAssets.prepare(input);CategoryAssets.validate(asset);repo.dao.document(asset)
        repo.saveCategory(Category("personal","Personal","شخصي",asset.id,"#D9B76A",emptyList(),"food","Keep my icon"))
        val (session,original)=audio();val archive=PortableBackup(context,repo).create(password.toCharArray(),true).also { files+=it }
        repo.postPayment("euro","food",500,EntryKind.EXPENSE,"After backup",java.time.Instant.now())
        val secret=password.toCharArray();PortableBackup(context,repo).restore(archive,secret)
        assertTrue(secret.all { it=='\u0000' });assertEquals(100000L,repo.snapshot().balance("euro"))
        val category=repo.snapshot().categoryRows().first { it.id=="personal" };assertEquals(asset.id,category.icon);assertEquals("food",category.parentId);assertEquals("Keep my icon",category.notes)
        val chunk=repo.snapshot().docs("voicechunk").single();assertArrayEquals(original,DiaryAudio.read(context,chunk));assertEquals(0L,JSONObject(chunk.payload).getLong("startSample"));assertEquals(32000,JSONObject(chunk.payload).getInt("newSamples"));assertEquals("restored",JSONObject(repo.dao.document(session)!!.payload).getString("status"))
        CategoryAssets.validate(repo.dao.document(asset.id)!!)
    }
    @Test fun damagedArchiveLeavesLedgerAndAudioUntouched()=runBlocking {
        val (session,original)=audio();val archive=PortableBackup(context,repo).create(password.toCharArray(),true).also { files+=it }
        java.io.RandomAccessFile(archive,"rw").use { it.setLength(it.length()-1) }
        assertTrue(runCatching { PortableBackup(context,repo).restore(archive,password.toCharArray()) }.isFailure)
        assertEquals(100000L,repo.snapshot().balance("euro"));assertArrayEquals(original,DiaryAudio.read(context,repo.snapshot().docs("voicechunk").single()));assertNotNull(repo.dao.document(session))
    }
    @Test fun wrongSecretHasSafeFailureAndPreservesLedgerOriginalsAndSecretWiping()=runBlocking {
        val (session,original)=audio();val archive=PortableBackup(context,repo).create(password.toCharArray(),true).also { files+=it }
        val wrong="Synthetic incorrect phrase 2026".toCharArray()
        val failure=runCatching { PortableBackup(context,repo).restore(archive,wrong) }.exceptionOrNull()
        assertTrue("Expected a safe backup authentication failure, got $failure",failure is BackupUnlockFailure)
        assertTrue(wrong.all { it=='\u0000' })
        assertEquals(100000L,repo.snapshot().balance("euro"))
        assertArrayEquals(original,DiaryAudio.read(context,repo.snapshot().docs("voicechunk").single()))
        assertNotNull(repo.dao.document(session))
    }
    @Test fun transcriptOnlyArchiveDoesNotClaimOriginalAudio()=runBlocking {
        val (session,_)=audio();val archive=PortableBackup(context,repo).create(password.toCharArray(),false).also { files+=it }
        PortableBackup(context,repo).restore(archive,password.toCharArray())
        assertTrue(repo.snapshot().docs("voicechunk").isEmpty());assertFalse(JSONObject(repo.dao.document(session)!!.payload).getBoolean("audioIncluded"));assertEquals("دفعت 25 euro for coffee",JSONObject(repo.dao.document(session)!!.payload).getString("transcript"))
    }
    @Test fun csvCommitIsAtomicIdempotentAndRequiresSeparatePaymentAcknowledgement()=runBlocking {
        val text=TransactionCsv.template()+"2026-10-20,EXPENSE,25,EUR,euro,food,Coffee\n"
        val service=CsvImport(repo);assertEquals(1,service.commit(text,false));assertEquals(0,service.commit(text,false));assertEquals(97500L,repo.snapshot().balance("euro"))
        val changed=text.replace("Coffee","Another coffee")
        assertTrue(runCatching { service.commit(changed,false) }.isFailure);assertEquals(97500L,repo.snapshot().balance("euro"))
        assertEquals(1,service.commit(changed,true));assertEquals(95000L,repo.snapshot().balance("euro"))
        val invalid=text+"2026-10-20,EXPENSE,10,USD,euro,food,Bad currency\n"
        assertTrue(runCatching { service.commit(invalid,true) }.isFailure);assertEquals(95000L,repo.snapshot().balance("euro"))
    }
    @Test fun newerLedgerWriteDuringValidatedRestoreIsNeverLost()=runBlocking {
        val archive=PortableBackup(context,repo).create(password.toCharArray(),false).also { files+=it }
        repo.postPayment("euro","food",500,EntryKind.EXPENSE,"Before restore",java.time.Instant.now(),"before-restore")
        val restore=PortableBackup(context,repo) { repo.postPayment("euro","transport",700,EntryKind.EXPENSE,"Arrived during restore",java.time.Instant.now(),"during-restore") }
        val result=runCatching { restore.restore(archive,password.toCharArray()) }
        assertTrue(result.isFailure);assertTrue(result.exceptionOrNull()!!.message.orEmpty().contains("records changed"))
        val s=repo.snapshot();assertEquals(98800L,s.balance("euro"));assertTrue(s.entries.any { it.idempotencyKey=="before-restore" });assertTrue(s.entries.any { it.idempotencyKey=="during-restore" })
    }

}
