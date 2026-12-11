package com.saldovault.app

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Process
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.PortableBackup
import com.saldovault.app.integration.DriveUploadCheckpoint
import com.saldovault.app.speech.DiaryAudio
import com.saldovault.core.*
import kotlinx.coroutines.*
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Explicit synthetic prepare/force-stop/verify phases; never run as a normal suite. */
@RunWith(AndroidJUnit4::class)
class RestoreStagingPhase {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val label:String get() {
        check(Build.HARDWARE in listOf("ranchu","goldfish"))
        return requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel")).also { require(Regex("[a-z0-9-]{1,32}").matches(it)) }
    }
    private val stage get()=requireNotNull(InstrumentationRegistry.getArguments().getString("commitStage")).also { require(it in listOf("before","after")) }
    private val root get()=File(context.noBackupFilesDir.canonicalFile,"qa-clean01-$label")
    private val report get()=File(context.filesDir,"qa-clean01-$label.json")
    private val ready get()=File(context.filesDir,"qa-clean01-$label-ready.json")
    private val name get()="clean01-$label.db"
    private fun isolated():Context=object:ContextWrapper(context) {
        override fun getNoBackupFilesDir()=root
        override fun getCacheDir()=File(root,"cache").apply { check(mkdirs()||isDirectory) }
    }
    private fun open(armed:AtomicBoolean=AtomicBoolean()):VaultDatabase {
        System.loadLibrary("sqlcipher")
        val factory=SupportOpenHelperFactory(ByteArray(32){79})
        return Room.databaseBuilder(context,VaultDatabase::class.java,name).openHelperFactory { config->
            val helper=factory.create(config)
            fun wrapped(database:SupportSQLiteDatabase)=object:SupportSQLiteDatabase by database {
                override fun endTransaction() {
                    database.endTransaction()
                    if(!database.inTransaction()&&armed.getAndSet(false)) {
                        signalReady()
                        check(CountDownLatch(1).await(120,TimeUnit.SECONDS)) { "Host did not stop the explicit after-commit phase" }
                    }
                }
            }
            object:SupportSQLiteOpenHelper by helper {
                override val writableDatabase get()=wrapped(helper.writableDatabase)
                override val readableDatabase get()=wrapped(helper.readableDatabase)
            }
        }.build()
    }
    private fun signalReady() {
        val folders=root.walkTopDown().filter { it.isDirectory&&(it.name.startsWith("restore-")||it.name.startsWith("restored-restore-")) }.map { it.relativeTo(root).path }.toList()
        check(folders.isNotEmpty())
        ready.writeText(JSONObject().put("pid",Process.myPid()).put("stage",stage).put("folders",JSONArray(folders)).toString())
    }
    @Test fun prepareRestoreAtCommitBoundary():Unit=runBlocking {
        assertFalse("Use a fresh phase label",report.exists());assertFalse(root.exists());assertFalse(context.getDatabasePath(name).exists())
        check(root.mkdir());val isolated=isolated();val armed=AtomicBoolean();val db=open(armed);val repo=VaultRepository(db)
        try {
            repo.seed();repo.createAccount("Synthetic staging euro",Currency.EUR,AccountType.ASSET,100000,PaymentMethod.DEBIT,null,"clean01-euro")
            val session=UUID.randomUUID().toString();val pcm=ByteArray(64000){(it%251).toByte()}
            val original=File(root,"voice/$session/00000000.pcm.aes").apply { check(parentFile!!.mkdirs());writeBytes(DeviceSecrets(context).seal(pcm)) };pcm.fill(0)
            repo.dao.document(DocumentRow(session,"voice",JSONObject().put("status","ready").put("transcript","Synthetic staging audio").toString()))
            repo.dao.document(DocumentRow("chunk:$session:0","voicechunk",JSONObject().put("session",session).put("sequence",0).put("path",original.path).put("status","done").toString()))
            val archive=PortableBackup(isolated,repo).create("Synthetic staging recovery 2026".toCharArray(),true)
            report.writeText(JSONObject().put("preparePid",Process.myPid()).put("stage",stage).put("session",session).put("original",original.path).put("fingerprint",repo.fingerprint()).toString())
            withTimeout(120000) { PortableBackup(isolated,repo,beforeCommit={
                if(stage=="before") { signalReady();awaitCancellation() }else armed.set(true)
            }).restore(archive,"Synthetic staging recovery 2026".toCharArray()) }
            fail("This phase requires an external force-stop at its ready marker")
        }finally { db.close() }
    }
    @Test fun verifyRecoveryInNewProcess():Unit=runBlocking {
        val before=JSONObject(report.readText());val boundary=JSONObject(ready.readText())
        assertEquals(stage,before.getString("stage"));assertEquals(stage,boundary.getString("stage"))
        assertNotEquals("A real process restart is required",before.getInt("preparePid"),Process.myPid())
        assertEquals(before.getInt("preparePid"),boundary.getInt("pid"))
        val isolated=isolated();val db=open();val repo=VaultRepository(db);var verified=false
        try {
            val chunk=repo.dao.document("chunk:${before.getString("session")}:0")!!
            val path=JSONObject(chunk.payload).getString("path")
            if(stage=="before") { assertEquals(before.getString("fingerprint"),repo.fingerprint());assertEquals(before.getString("original"),path) }
            else assertNotEquals("Requires a real committed restored path",before.getString("original"),path)
            val fingerprint=repo.fingerprint()
            PortableBackup(isolated,repo).recoverStaging()
            assertEquals(fingerprint,repo.fingerprint());assertEquals(100000L,repo.snapshot().balance("clean01-euro"))
            assertArrayEquals(ByteArray(64000){(it%251).toByte()},DiaryAudio.read(isolated,chunk))
            boundary.getJSONArray("folders").objectsOfStrings().forEach { relative->
                val folder=File(root,relative).canonicalFile;check(folder.path.startsWith(root.canonicalPath+File.separator))
                if(stage=="after"&&File(path).parentFile!!.canonicalFile==folder)assertTrue(folder.isDirectory)
                else assertFalse("Abandoned directory survived process recovery: $relative",folder.exists())
            }
            before.put("verifyPid",Process.myPid()).put("verified",true).put("committedAudioPreserved",true).put("ledgerUnchangedByCleanup",true)
            report.writeText(before.toString())
            verified=true
        }finally {
            db.close()
            if(verified) {
                context.deleteDatabase(name)
                check(root.canonicalFile.parentFile==context.noBackupFilesDir.canonicalFile);root.deleteRecursively()
            }
        }
    }
    @Test fun prepareCacheForStartup():Unit=runBlocking {
        assertFalse("Use a fresh phase label",report.exists());assertFalse(root.exists());assertFalse(context.getDatabasePath(name).exists())
        check(root.mkdir());val db=open();val repo=VaultRepository(db)
        try {
            repo.seed();repo.createAccount("Synthetic cache euro",Currency.EUR,AccountType.ASSET,100000,PaymentMethod.DEBIT,null,"clean01-euro")
            val source=PortableBackup(context,repo).create("Synthetic staging recovery 2026".toCharArray(),false)
            val copy=File.createTempFile("incoming-",".svbackup",context.cacheDir);source.copyTo(copy,overwrite=true)
            val unknown=File.createTempFile("drive-",".svbackup",context.cacheDir).apply { writeBytes("SVBK0009".toByteArray()+ByteArray(120){7}) }
            val prepared=JSONObject().put("kind","cache-startup").put("preparePid",Process.myPid()).put("known",JSONArray(listOf(source.path,copy.path)))
                .put("unknown",unknown.path).put("unknownHash",DriveUploadCheckpoint.hash(unknown)).put("fingerprint",repo.fingerprint())
            report.writeText(prepared.toString())
            ready.writeText(JSONObject().put("kind","cache-startup").put("pid",Process.myPid()).toString())
            withTimeout(120000){awaitCancellation()}
        }finally { db.close() }
    }
    @Test fun verifyAutomaticCacheRecoveryInNewProcess():Unit=runBlocking {
        val before=JSONObject(report.readText());val boundary=JSONObject(ready.readText())
        assertEquals("cache-startup",before.getString("kind"));assertEquals("cache-startup",boundary.getString("kind"))
        assertEquals(before.getInt("preparePid"),boundary.getInt("pid"));assertNotEquals(before.getInt("preparePid"),Process.myPid())
        fun cacheFile(path:String)=File(path).also {
            check(it.absoluteFile.parentFile?.canonicalFile==context.cacheDir.canonicalFile)
            check(Regex("(?:portable|incoming|drive)-[0-9]{1,20}\\.svbackup").matches(it.name))
            check(!java.nio.file.Files.isSymbolicLink(it.toPath()))
        }
        val known=before.getJSONArray("known").objectsOfStrings().map(::cacheFile);assertEquals(2,known.distinct().size)
        val unknown=cacheFile(before.getString("unknown"));check(unknown !in known)
        val db=open();val repo=VaultRepository(db);var verified=false
        try {
            // Only VaultApp startup invokes recovery; this verifier never calls the helper.
            withTimeout(30000){while(known.any { it.exists() })delay(50)}
            assertEquals(before.getString("unknownHash"),DriveUploadCheckpoint.hash(unknown))
            assertEquals(before.getString("fingerprint"),repo.fingerprint());assertEquals(100000L,repo.snapshot().balance("clean01-euro"))
            verified=true
        }finally {
            db.close()
            if(verified) {
                check(unknown.delete());check(context.deleteDatabase(name))
                check(root.canonicalFile.parentFile==context.noBackupFilesDir.canonicalFile);check(root.delete())
            }
        }
        report.writeText(before.put("verifyPid",Process.myPid()).put("verified",true).put("automaticStartup",true).put("ledgerUnchanged",true).toString())
    }
    private fun JSONArray.objectsOfStrings()=(0 until length()).map { getString(it) }
}
