package com.saldovault.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.core.BackupRecoveryKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.URL
import java.util.UUID

/** Synthetic transport only: no Google account or live Drive acceptance. */
@RunWith(AndroidJUnit4::class)
class DriveUploadRecoveryTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository

    @Test fun failedCheckpointCreationRemovesOnlyItsNewPayload()=runBlocking { DriveFiles.uploads.withLock {
        val before=repo.fingerprint();val store=DriveUploadCheckpoint(context)
        val root=File(context.noBackupFilesDir,"drive-upload")
        val originalNames=root.listFiles()!!.map { it.name }.toSet()
        val account=DriveUploadCheckpoint.account("clean01j-"+UUID.randomUUID())
        val scratch=File(context.cacheDir,"clean01j-"+UUID.randomUUID()).apply { check(mkdir()) }
        val unknown=File(root,"clean01j-"+UUID.randomUUID()).apply { writeBytes(ByteArray(128){71}) }
        var pending:UploadCheckpoint?=null
        try {
            val source=File(scratch,"good.svbackup").apply { writeBytes(ByteArray(128){19}) }
            pending=store.create(source,account,false,UUID.randomUUID().toString(),"qa09_folder",java.time.Instant.now().toString())
            fun inventory()=root.listFiles()!!.associate { it.name to DriveUploadCheckpoint.hash(it) }
            val preserved=inventory()
            listOf("folder","epoch","date").forEach { invalid->
                val copy=File(scratch,"$invalid.svbackup").apply { writeBytes(ByteArray(128){37}) }
                val other=DriveUploadCheckpoint.account("clean01j-"+UUID.randomUUID())
                try {
                    store.create(copy,other,false,if(invalid=="epoch")"invalid" else UUID.randomUUID().toString(),if(invalid=="folder")"bad/folder" else "qa09_folder",if(invalid=="date")"invalid" else java.time.Instant.now().toString())
                    fail("Invalid $invalid returned a checkpoint")
                }catch(expected:IllegalArgumentException){}
                catch(expected:java.time.format.DateTimeParseException){ assertEquals("date",invalid) }
                assertFalse("Source ownership must finish on failure",copy.exists())
                assertNull(store.load(other))
                assertEquals("Failed $invalid creation left a payload or changed existing files",preserved,inventory())
                assertEquals(pending,store.load(account));assertEquals(before,repo.fingerprint())
            }
        }finally {
            pending?.let(store::clear)
            // The upload lock excludes other producers; remove only this fixture's new names.
            root.listFiles()!!.filter { it.name !in originalNames }.forEach { check(it.delete()) }
            check(scratch.deleteRecursively());assertEquals(before,repo.fingerprint())
        }
    } }

    @Test fun alreadyCancelledUploadWipesSecretWithoutStartingAnyRequest()=runBlocking {
        val password="Synthetic recovery 2026".toCharArray();var requests=0
        val json=DriveJsonTransport { _,_,_,_->requests++;error("Cancelled upload made a request") }
        val job=launch(start=kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            kotlinx.coroutines.currentCoroutineContext()[Job]!!.cancel()
            try { DriveFiles(context,repo,jsonTransport=json).upload("synthetic-token",password);fail("Cancelled upload returned success") }catch(expected:CancellationException){}
        }
        job.join();assertEquals(0,requests);assertTrue("Cancelled upload retained its recovery-secret buffer",password.all { it=='\u0000' })
    }

    private class Server(val root:File):DriveStreamTransport {
        var interrupt=true
        var starts=File(root,"starts").takeIf { it.exists() }?.readText()?.toInt()?:0
        val permissionId="qa09_synthetic_"+root.name
        var verified=false
        var failDownload=false
        var expire=false
        var allowedStarts=1
        var puts=0
        var afterComplete:(()->Unit)?=null
        var afterMark:(()->Unit)?=null
        var afterDownload:(()->Unit)?=null
        val bytes=File(root,"remote.part")
        val session="https://www.googleapis.com/upload/drive/v3/files?upload_id=qa09_test"
        val json=DriveJsonTransport { url,method,_,_->
            check(method=="GET")
            if(URL(url).path.endsWith("/about"))JSONObject().put("user",JSONObject().put("permissionId",permissionId)).toString().toByteArray()
            else """{"files":[{"id":"qa09_folder"}]}""".toByteArray()
        }
        override fun request(url:String,method:String,token:String?,headers:Map<String,String>,length:Long,write:((OutputStream)->Unit)?,read:((InputStream)->Unit)?):SafeHttp.Response {
            assertEquals("synthetic-token",token)
            fun response(status:Int,body:String="",range:Boolean=false)=SafeHttp.Response(status,if(range&&bytes.length()>0)mapOf("Range" to listOf("bytes=0-${bytes.length()-1}"))else emptyMap(),body.toByteArray())
            if(method=="POST") {
                starts++;File(root,"starts").writeText(starts.toString())
                assertTrue("Retry must resume the first session, preserving its exact ciphertext",starts<=allowedStarts)
                if(starts>1)bytes.delete()
                return SafeHttp.Response(200,mapOf("Location" to listOf(session)),ByteArray(0))
            }
            if(method=="PUT") {
                puts++
                val range=headers.getValue("Content-Range")
                if(range.startsWith("bytes */")) {
                    if(expire){expire=false;throw RemoteFailure(404)}
                    val total=File(root,"total").takeIf { it.exists() }?.readText()?.toLong()
                    return if(total!=null&&bytes.length()==total)response(200,"""{"id":"qa09_uploaded"}""")else response(308,range=true)
                }
                val match=Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matchEntire(range)!!
                val start=match.groupValues[1].toLong();val end=match.groupValues[2].toLong();val total=match.groupValues[3].toLong()
                assertEquals(bytes.length(),start)
                if(start>0&&interrupt)throw CancellationException("Synthetic interruption after the first acknowledged chunk")
                val chunk=ByteArrayOutputStream().also { write!!(it) }.toByteArray()
                assertEquals(length,chunk.size.toLong());assertEquals(end-start+1,length)
                bytes.appendBytes(chunk);File(root,"total").writeText(total.toString())
                if(bytes.length()==total)afterComplete?.invoke()
                return if(bytes.length()==total)response(200,"""{"id":"qa09_uploaded"}""")else response(308,range=true)
            }
            if(method=="GET") {
                if(failDownload)throw RemoteFailure(503)
                assertTrue(url.endsWith("qa09_uploaded?alt=media"));bytes.inputStream().use { read!!(it) };afterDownload?.invoke();return response(200)
            }
            assertEquals("PATCH",method)
            val mark=JSONObject(ByteArrayOutputStream().also { write!!(it) }.toString("UTF-8"))
            assertEquals("true",mark.getJSONObject("appProperties").getString("verified"));verified=true;afterMark?.invoke()
            return response(200)
        }
    }
    @Test fun startupCacheRecoveryWaitsForAnActiveUploadVerification()=runBlocking {
        repo.seed();val prior=repo.metadata(listOf("setting"));val binding=repo.dao.document("device:driveAccount");val before=entriesHash()
        val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root).apply { interrupt=false }
        val cache=File(context.cacheDir,"clean01-upload-"+UUID.randomUUID()).apply { check(mkdir()) }
        val isolated=object:android.content.ContextWrapper(context) { override fun getCacheDir()=cache }
        val store=DriveUploadCheckpoint(context);val account=DriveUploadCheckpoint.account(server.permissionId)
        val entered=kotlinx.coroutines.CompletableDeferred<Unit>();val release=java.util.concurrent.CountDownLatch(1);val jobs=mutableListOf<Job>()
        try {
            repo.setting("backupAudio","false");repo.dao.document(DocumentRow("device:driveAccount","device",JSONObject().put("account",account).put("revision",UUID.randomUUID().toString()).toString()))
            server.afterDownload={entered.complete(Unit);check(release.await(10,java.util.concurrent.TimeUnit.SECONDS))}
            val upload=async(Dispatchers.IO) { DriveFiles(isolated,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray()) }.also { jobs+=it }
            kotlinx.coroutines.withTimeout(10000){entered.await()}
            val active=cache.listFiles()!!.single();assertTrue(active.name.startsWith("drive-"));val hash=DriveUploadCheckpoint.hash(active)
            val snapshot=cache.listFiles()!!.associateWith { android.system.Os.lstat(it.path) }
            val recovery=async(Dispatchers.IO) { PortableBackup(isolated,repo).recoverStaging(snapshot) }.also { jobs+=it }
            assertNull("Cache recovery must wait for the active upload",kotlinx.coroutines.withTimeoutOrNull(250){recovery.await();true})
            assertEquals(hash,DriveUploadCheckpoint.hash(active))
            release.countDown();assertEquals("qa09_uploaded",upload.await());recovery.await()
            assertTrue(server.verified);assertEquals(0,cache.listFiles()!!.size);assertNull(store.load(account));assertEquals(before,entriesHash())
        }finally {
            withContext(NonCancellable) {
                release.countDown();jobs.forEach { it.cancel() };jobs.forEach { it.join() }
                store.load(account)?.let(store::clear);if(binding==null)repo.dao.deleteDocument("device:driveAccount")else repo.dao.document(binding)
                repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""))
                check(root.parentFile==context.noBackupFilesDir&&root.name.startsWith("qa09-fake-"));root.deleteRecursively()
                check(cache.parentFile==context.cacheDir&&cache.name.startsWith("clean01-upload-"));cache.deleteRecursively()
            }
        }
    }
    @Test fun retryAfterInterruptionKeepsTheExactEncryptedSnapshot()=runBlocking {
        repo.seed();val id="qa09-source-"+UUID.randomUUID();val prior=repo.metadata(listOf("setting"));val originalEntries=repo.snapshot().entries
        val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root)
        try {
            val noise=ByteArray(2*1024*1024).also { java.util.Random(1909).nextBytes(it) }
            repo.dao.document(DocumentRow(id,"source",JSONObject().put("raw",android.util.Base64.encodeToString(noise,android.util.Base64.NO_WRAP)).toString()));noise.fill(0)
            repo.setting("backupAudio","false")
            try { DriveFiles(context,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray());fail("Expected interruption") }catch(expected:CancellationException){}
            assertEquals(1024*1024L,server.bytes.length());val acknowledged=server.bytes.readBytes()
            assertEquals(prior.setting("backupLastSuccess",""),repo.metadata(listOf("setting")).setting("backupLastSuccess",""));assertFalse(server.verified)
            server.interrupt=false
            assertEquals("qa09_uploaded",DriveFiles(context,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray(),resumePending=true))
            assertEquals(1,server.starts);assertTrue(server.verified)
            assertArrayEquals(acknowledged,server.bytes.inputStream().use { it.readNBytes(acknowledged.size) })
            assertEquals(originalEntries,repo.snapshot().entries)
        }finally {
            repo.dao.deleteDocument(id);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""))
            check(root.parentFile==context.noBackupFilesDir&&root.name.startsWith("qa09-fake-"));root.deleteRecursively()
        }
    }
    @Test fun pendingReviewAndConfirmedDiscardPreserveLedgerAndRemoteBytes()=runBlocking {
        repo.seed();val id="qa09-source-"+UUID.randomUUID();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root)
        val prior=repo.metadata(listOf("setting"));val before=entriesHash();val store=DriveUploadCheckpoint(context);val account=DriveUploadCheckpoint.account(server.permissionId)
        var owned:File?=null
        try {
            source(id);repo.setting("backupAudio","false");interrupt(server)
            val row=requireNotNull(store.load(account));owned=store.payload(row);val remoteHash=DriveUploadCheckpoint.hash(server.bytes)
            val files=DriveFiles(context,repo,server,server.json);val found=files.pending("synthetic-token")
            assertNotNull("An interrupted snapshot must be exposed for review",found);val pending=requireNotNull(found)
            assertEquals(row.snapshotAt,pending.snapshotAt);assertEquals(false,pending.audio);assertFalse(pending.damaged)
            assertEquals(pending,files.pending("synthetic-token"))
            files.discard("synthetic-token",pending)
            assertNull(store.load(account));assertFalse(owned.exists());assertEquals(remoteHash,DriveUploadCheckpoint.hash(server.bytes));assertEquals(1,server.starts);assertFalse(server.verified);assertEquals(before,entriesHash())
        }finally {
            store.load(account)?.let(store::clear);owned?.delete();repo.dao.deleteDocument(id);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.deleteRecursively())
        }
    }
    @Test fun staleReviewAndAccountSwitchCannotResumeOrDiscardAnotherCopy()=runBlocking {
        repo.seed();val id="qa09-source-"+UUID.randomUUID();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root)
        val prior=repo.metadata(listOf("setting"));val store=DriveUploadCheckpoint(context);val account=DriveUploadCheckpoint.account(server.permissionId)
        try {
            source(id);repo.setting("backupAudio","false");interrupt(server)
            val files=DriveFiles(context,repo,server,server.json);val old=requireNotNull(files.pending("synthetic-token"));val row=requireNotNull(store.load(account))
            store.save(row.copy(snapshotAt=java.time.Instant.parse(row.snapshotAt).plusSeconds(1).toString()))
            val fresh=requireNotNull(files.pending("synthetic-token"));assertNotEquals(old,fresh)
            val password="Synthetic recovery 2026".toCharArray()
            try { files.upload("synthetic-token",password,resumePending=true,expectedPending=old);fail("Stale review resumed a newer copy") }catch(expected:PendingDriveBackupChanged){}
            assertTrue(password.all { it=='\u0000' })
            try { files.discard("synthetic-token",old);fail("Stale confirmation discarded a newer copy") }catch(expected:PendingDriveBackupChanged){}
            val other=DriveJsonTransport { _,_,_,_->"""{"user":{"permissionId":"qa09_other_account"}}""".toByteArray() }
            assertNull(DriveFiles(context,repo,server,other).pending("synthetic-token"))
            try { DriveFiles(context,repo,server,other).discard("synthetic-token",fresh);fail("Another account discarded this copy") }catch(expected:PendingDriveBackupChanged){}
            assertEquals(fresh,files.pending("synthetic-token"));assertEquals(1,server.starts);assertEquals(2,server.puts)
        }finally { store.load(account)?.let(store::clear);repo.dao.deleteDocument(id);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.deleteRecursively()) }
    }
    @Test fun damagedPendingCopiesRequireReplacementAndPreserveUnknownPayloads()=runBlocking {
        repo.seed();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root);val store=DriveUploadCheckpoint(context);val account=DriveUploadCheckpoint.account(server.permissionId)
        val before=entriesHash();val source=File(root,"copy.svbackup").apply { writeBytes(ByteArray(128){it.toByte()}) }
        val row=store.create(source,account,false,repo.restoreEpoch(),"qa09_folder",java.time.Instant.now().toString());val payload=store.payload(row)
        val journal=File(context.noBackupFilesDir,"drive-upload/$account.journal")
        try {
            val files=DriveFiles(context,repo,server,server.json)
            assertFalse(requireNotNull(files.pending("synthetic-token")).damaged)
            java.io.RandomAccessFile(payload,"rw").use { it.seek(42);it.write(255) }
            assertTrue(requireNotNull(files.pending("synthetic-token")).damaged)
            journal.writeBytes(ByteArray(50){7})
            val broken=requireNotNull(files.pending("synthetic-token"));assertTrue(broken.damaged);assertNull(broken.snapshotAt);assertNull(broken.audio)
            files.discard("synthetic-token",broken)
            assertNull(files.pending("synthetic-token"));assertTrue("Unknown orphan must remain for guarded cleanup",payload.isFile);assertEquals(before,entriesHash());assertEquals(0,server.starts)
        }finally { journal.delete();File(journal.path+".bak").delete();payload.delete();check(root.deleteRecursively()) }
    }
    @Test fun cancelledDiscardKeepsTheReviewedJournalAndCiphertext()=runBlocking {
        repo.seed();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val store=DriveUploadCheckpoint(context);val account=DriveUploadCheckpoint.account(root.name)
        val source=File(root,"copy.svbackup").apply { writeBytes(ByteArray(128){it.toByte()}) }
        val row=store.create(source,account,false,repo.restoreEpoch(),"qa09_folder",java.time.Instant.now().toString());val payload=store.payload(row);val pending=requireNotNull(store.pending(account))
        try {
            launch(start=kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { kotlinx.coroutines.currentCoroutineContext()[Job]!!.cancel();store.discard(pending) }.join()
            assertEquals("Cancellation must preserve the reviewed journal",row,store.load(account));assertTrue(payload.isFile)
        }finally { store.load(account)?.let(store::clear);payload.delete();check(root.deleteRecursively()) }
    }
    private suspend fun source(id:String) {
        val noise=ByteArray(2*1024*1024).also { java.util.Random(1909).nextBytes(it) }
        repo.dao.document(DocumentRow(id,"source",JSONObject().put("raw",android.util.Base64.encodeToString(noise,android.util.Base64.NO_WRAP)).toString()));noise.fill(0)
    }
    @Test fun accountSelectionChangeAfterUploadCompletionStopsVerification()=runBlocking {
        repo.seed();val prior=repo.metadata(listOf("setting"));val binding=repo.dao.document("device:driveAccount");val before=entriesHash();val store=DriveUploadCheckpoint(context)
        val id="qa09-source-"+UUID.randomUUID();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root).apply { interrupt=false };val account=DriveUploadCheckpoint.account(server.permissionId)
        try {
            source(id);repo.setting("backupAudio","false");repo.dao.document(DocumentRow("device:driveAccount","device",JSONObject().put("account",account).put("revision",UUID.randomUUID().toString()).toString()))
            server.afterComplete={runBlocking { repo.dao.document(DocumentRow("device:driveAccount","device",JSONObject().put("account","b".repeat(64)).put("revision",UUID.randomUUID().toString()).toString())) }}
            try { DriveFiles(context,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray());fail("Old account finalized after selection changed") }catch(expected:IllegalArgumentException){}
            assertFalse(server.verified);val row=requireNotNull(store.load(account));assertEquals("qa09_uploaded",row.remoteId);assertTrue(store.payload(row).isFile);assertEquals(before,entriesHash());assertEquals(prior.setting("backupLastSuccess",""),repo.metadata(listOf("setting")).setting("backupLastSuccess",""))
        }finally { store.load(account)?.let(store::clear);repo.dao.deleteDocument(id);if(binding==null)repo.dao.deleteDocument("device:driveAccount")else repo.dao.document(binding);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.deleteRecursively()) }
    }
    @Test fun accountSelectionDuringFolderLookupCannotCreateOrUploadIntoOldAccount()=runBlocking {
        repo.seed();val binding=repo.dao.document("device:driveAccount");val before=entriesHash()
        val permissionId="qa09-folder-"+UUID.randomUUID();val account=DriveUploadCheckpoint.account(permissionId);val store=DriveUploadCheckpoint(context)
        var folderCreates=0;var streamRequests=0;val password="Synthetic recovery 2026".toCharArray()
        val json=DriveJsonTransport { url,method,_,_->
            when {
                URL(url).path.endsWith("/about")->JSONObject().put("user",JSONObject().put("permissionId",permissionId)).toString().toByteArray()
                method=="GET"->{runBlocking { repo.dao.document(DocumentRow("device:driveAccount","device",JSONObject().put("account","b".repeat(64)).put("revision",UUID.randomUUID().toString()).toString())) };"""{"files":[]}""".toByteArray()}
                else->{assertEquals("POST",method);folderCreates++;"""{"id":"qa09_stale_folder"}""".toByteArray()}
            }
        }
        val stream=object:DriveStreamTransport {
            override fun request(url:String,method:String,token:String?,headers:Map<String,String>,length:Long,write:((OutputStream)->Unit)?,read:((InputStream)->Unit)?):SafeHttp.Response { streamRequests++;error("Stale account started a backup stream") }
        }
        try {
            repo.dao.document(DocumentRow("device:driveAccount","device",JSONObject().put("account",account).put("revision",UUID.randomUUID().toString()).toString()))
            try { DriveFiles(context,repo,stream,json).upload("synthetic-token",password);fail("Old account continued after folder lookup") }catch(expected:DriveAccountChanged){}
            assertEquals("Account switch during lookup must stop folder creation",0,folderCreates);assertEquals(0,streamRequests);assertNull(store.load(account));assertEquals(before,entriesHash());assertTrue(password.all { it=='\u0000' })
        }finally { password.fill('\u0000');store.load(account)?.let(store::clear);if(binding==null)repo.dao.deleteDocument("device:driveAccount")else repo.dao.document(binding) }
    }
    @Test fun authenticatedTokenForAnotherAccountCannotStartUpload()=runBlocking {
        repo.seed();val prior=repo.metadata(listOf("setting"));val binding=repo.dao.document("device:driveAccount");val store=DriveUploadCheckpoint(context)
        val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root).apply { interrupt=false };val account=DriveUploadCheckpoint.account(server.permissionId)
        try {
            repo.setting("backupAudio","false");repo.dao.document(DocumentRow("device:driveAccount","device",JSONObject().put("account","a".repeat(64)).put("revision",UUID.randomUUID().toString()).toString()))
            try { DriveFiles(context,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray());fail("An unselected account received a backup") }catch(expected:IllegalArgumentException){}
            assertEquals(0,server.starts);assertFalse(server.verified);assertNull(store.load(account));assertEquals(prior.setting("backupLastSuccess",""),repo.metadata(listOf("setting")).setting("backupLastSuccess",""))
        }finally { store.load(account)?.let(store::clear);if(binding==null)repo.dao.deleteDocument("device:driveAccount")else repo.dao.document(binding);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.deleteRecursively()) }
    }
    @Test fun accountSelectionDuringVerificationAndMarkNeverFinalizesLocally()=runBlocking {
        repo.seed();val prior=repo.metadata(listOf("setting"));val binding=repo.dao.document("device:driveAccount");val before=entriesHash();val store=DriveUploadCheckpoint(context)
        for(stage in listOf("GET","PATCH")) {
            val id="qa09-source-"+UUID.randomUUID();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root).apply { interrupt=false };val account=DriveUploadCheckpoint.account(server.permissionId)
            val transport=object:DriveStreamTransport {
                override fun request(url:String,method:String,token:String?,headers:Map<String,String>,length:Long,write:((OutputStream)->Unit)?,read:((InputStream)->Unit)?):SafeHttp.Response {
                    val response=server.request(url,method,token,headers,length,write,read)
                    if(method==stage)runBlocking { repo.dao.document(DocumentRow("device:driveAccount","device",JSONObject().put("account","b".repeat(64)).put("revision",UUID.randomUUID().toString()).toString())) }
                    return response
                }
            }
            try {
                source(id);repo.setting("backupAudio","false");repo.dao.document(DocumentRow("device:driveAccount","device",JSONObject().put("account",account).put("revision",UUID.randomUUID().toString()).toString()))
                try { DriveFiles(context,repo,transport,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray());fail("Old account finalized during $stage") }catch(expected:DriveAccountChanged){}
                assertEquals(stage=="PATCH",server.verified);val row=requireNotNull(store.load(account));assertEquals("qa09_uploaded",row.remoteId);assertTrue(store.payload(row).isFile);assertEquals(before,entriesHash());assertEquals(prior.setting("backupLastSuccess",""),repo.metadata(listOf("setting")).setting("backupLastSuccess",""))
            }finally { store.load(account)?.let(store::clear);repo.dao.deleteDocument(id);if(binding==null)repo.dao.deleteDocument("device:driveAccount")else repo.dao.document(binding);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.deleteRecursively()) }
        }
    }
    @Test fun anotherSelectedAccountCannotReviewOrDiscardAnOldAccountsCheckpoint()=runBlocking {
        repo.seed();val prior=repo.metadata(listOf("setting"));val binding=repo.dao.document("device:driveAccount");val id="qa09-source-"+UUID.randomUUID();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root);val store=DriveUploadCheckpoint(context);val account=DriveUploadCheckpoint.account(server.permissionId)
        try {
            source(id);repo.setting("backupAudio","false");repo.dao.document(DocumentRow("device:driveAccount","device",JSONObject().put("account",account).put("revision",UUID.randomUUID().toString()).toString()));interrupt(server)
            val files=DriveFiles(context,repo,server,server.json);val reviewed=requireNotNull(files.pending("synthetic-token"));val row=requireNotNull(store.load(account));val hash=DriveUploadCheckpoint.hash(store.payload(row))
            repo.dao.document(DocumentRow("device:driveAccount","device",JSONObject().put("account","b".repeat(64)).put("revision",UUID.randomUUID().toString()).toString()))
            try { files.pending("synthetic-token");fail("Reviewed another account's unfinished copy") }catch(expected:DriveAccountChanged){}
            try { files.discard("synthetic-token",reviewed);fail("Discarded another account's unfinished copy") }catch(expected:DriveAccountChanged){}
            assertEquals(row,store.load(account));assertEquals(hash,DriveUploadCheckpoint.hash(store.payload(row)));assertFalse(server.verified)
        }finally { store.load(account)?.let(store::clear);repo.dao.deleteDocument(id);if(binding==null)repo.dao.deleteDocument("device:driveAccount")else repo.dao.document(binding);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.deleteRecursively()) }
    }
    @Test fun stalePrivacyBeforeUploadMakesNoRequestAndWipesTheSecret()=runBlocking {
        repo.seed();repo.restoreEpoch();val epoch=requireNotNull(repo.dao.document("device:restoreEpoch"));val prior=repo.metadata(listOf("setting"));var requests=0
        try {
            for(audio in listOf(false,true)) {
                repo.dao.document(epoch);repo.setting("backupAudio","false");val privacy=repo.backupPrivacy()
                if(audio)repo.setting("backupAudio","true")else repo.dao.document(epoch.copy(payload=UUID.randomUUID().toString()))
                val secret="Synthetic recovery 2026".toCharArray();val json=DriveJsonTransport { _,_,_,_->requests++;error("Stale upload contacted Drive") }
                try { DriveFiles(context,repo,jsonTransport=json).upload("synthetic-token",secret,privacy=privacy);fail("Stale choices started upload") }catch(expected:BackupPrivacyChanged){}
                assertEquals(0,requests);assertTrue(secret.all { it=='\u0000' })
            }
        }finally { repo.dao.document(epoch);repo.setting("backupAudio",prior.setting("backupAudio","false")) }
    }
    @Test fun walletOrAudioChangesDuringVerificationAndMarkNeverFinalizeLocally()=runBlocking {
        repo.seed();repo.restoreEpoch();val epoch=requireNotNull(repo.dao.document("device:restoreEpoch"));val prior=repo.metadata(listOf("setting"));val before=entriesHash();val store=DriveUploadCheckpoint(context)
        for(audio in listOf(false,true))for(stage in listOf("GET","PATCH")) {
            val id="qa09-source-"+UUID.randomUUID();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root).apply { interrupt=false };val account=DriveUploadCheckpoint.account(server.permissionId)
            val transport=object:DriveStreamTransport {
                override fun request(url:String,method:String,token:String?,headers:Map<String,String>,length:Long,write:((OutputStream)->Unit)?,read:((InputStream)->Unit)?):SafeHttp.Response {
                    val response=server.request(url,method,token,headers,length,write,read)
                    if(method==stage)runBlocking { if(audio)repo.setting("backupAudio","true")else repo.dao.document(epoch.copy(payload=UUID.randomUUID().toString())) }
                    return response
                }
            }
            try {
                repo.dao.document(epoch);repo.setting("backupAudio","false");source(id)
                try { DriveFiles(context,repo,transport,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray());fail("Privacy change finalized old backup") }catch(expected:BackupPrivacyChanged){}
                val row=requireNotNull(store.load(account));assertEquals("qa09_uploaded",row.remoteId);assertTrue(store.payload(row).isFile)
                assertEquals(stage=="PATCH",server.verified);assertEquals(prior.setting("backupLastSuccess",""),repo.metadata(listOf("setting")).setting("backupLastSuccess",""));assertEquals(before,entriesHash())
            }finally { store.load(account)?.let(store::clear);repo.dao.deleteDocument(id);repo.dao.document(epoch);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.deleteRecursively()) }
        }
    }
    @Test fun privacyChangeDuringDiscardAccountLookupPreservesTheReviewedCopy()=runBlocking {
        repo.seed();repo.restoreEpoch();val epoch=requireNotNull(repo.dao.document("device:restoreEpoch"));val prior=repo.metadata(listOf("setting"));val id="qa09-source-"+UUID.randomUUID();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root);val store=DriveUploadCheckpoint(context);val account=DriveUploadCheckpoint.account(server.permissionId)
        try {
            source(id);repo.setting("backupAudio","false");interrupt(server);val row=requireNotNull(store.load(account));val reviewed=requireNotNull(store.pending(account));val hash=DriveUploadCheckpoint.hash(store.payload(row))
            for(audio in listOf(false,true)) {
                repo.dao.document(epoch);repo.setting("backupAudio","false")
                val json=DriveJsonTransport { url,method,token,body->
                    val bytes=server.json.request(url,method,token,body)
                    if(URL(url).path.endsWith("/about"))runBlocking { if(audio)repo.setting("backupAudio","true")else repo.dao.document(epoch.copy(payload=UUID.randomUUID().toString())) }
                    bytes
                }
                try { DriveFiles(context,repo,server,json).discard("synthetic-token",reviewed);fail("Privacy changed while checking account") }catch(expected:BackupPrivacyChanged){}
                assertEquals(row,store.load(account));assertEquals(hash,DriveUploadCheckpoint.hash(store.payload(row)));assertFalse(server.verified)
            }
        }finally { store.load(account)?.let(store::clear);repo.dao.deleteDocument(id);repo.dao.document(epoch);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.deleteRecursively()) }
    }
    @Test fun supersededScheduleCannotStartAnyUploadRequest()=runBlocking {
        repo.seed();val prior=repo.metadata(listOf("setting"));var requests=0;val password="Synthetic recovery 2026".toCharArray();var refused=false
        try {
            repo.setting("backupEnabled","true");repo.setting("backupGeneration",UUID.randomUUID().toString())
            val json=DriveJsonTransport { _,_,_,_->requests++;error("Synthetic unexpected request") }
            try { DriveFiles(context,repo,jsonTransport=json).upload("synthetic-token",password,generation="superseded") }
            catch(expected:CancellationException){refused=true}catch(expected:IllegalStateException){}
            assertEquals("A superseded schedule must stop before authentication or upload",0,requests);assertTrue(refused);assertTrue(password.all { it=='\u0000' })
        }finally { repo.setting("backupEnabled",prior.setting("backupEnabled","false"));repo.setting("backupGeneration",prior.setting("backupGeneration","")) }
    }
    @Test fun disabledOrReplacedScheduleCannotVerifyItsCompletedUpload()=runBlocking {
        repo.seed();val prior=repo.metadata(listOf("setting"));val before=entriesHash();val store=DriveUploadCheckpoint(context)
        for(change in listOf("disabled","replaced","marked")) {
            val id="qa09-source-"+UUID.randomUUID();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root).apply { interrupt=false };val account=DriveUploadCheckpoint.account(server.permissionId);val generation=UUID.randomUUID().toString()
            try {
                source(id);repo.setting("backupAudio","false");repo.setting("backupEnabled","true");repo.setting("backupGeneration",generation)
                val supersede:()->Unit={ runBlocking { if(change=="disabled")repo.setting("backupEnabled","false")else repo.setting("backupGeneration",UUID.randomUUID().toString()) } }
                if(change=="marked")server.afterMark=supersede else server.afterComplete=supersede
                var refused=false
                try { DriveFiles(context,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray(),generation=generation) }catch(expected:CancellationException){refused=true}
                assertTrue("A superseded scheduled upload must stop before local success",refused);assertEquals(change=="marked",server.verified)
                assertEquals("qa09_uploaded",requireNotNull(store.load(account)).remoteId)
                assertEquals(prior.setting("backupLastSuccess",""),repo.metadata(listOf("setting")).setting("backupLastSuccess",""));assertEquals(before,entriesHash())
            }finally { store.load(account)?.let(store::clear);repo.dao.deleteDocument(id);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupEnabled",prior.setting("backupEnabled","false"));repo.setting("backupGeneration",prior.setting("backupGeneration",""));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.deleteRecursively()) }
        }
    }
    private suspend fun interrupt(server:Server,secret:String="Synthetic recovery 2026") {
        try { DriveFiles(context,repo,server,server.json).upload("synthetic-token",secret.toCharArray());fail("Expected interruption") }catch(expected:CancellationException){}
        assertEquals(1024*1024L,server.bytes.length());assertFalse(server.verified)
    }
    private suspend fun entriesHash():String {
        val bytes=repo.snapshot().entries.sortedBy { it.id }.joinToString("\n") { JsonCodec.entry(it).toString() }.toByteArray()
        return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
    }
    private fun phaseRoot():File {
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("qa09Run")) { "Run this restart phase deliberately with qa09Run" }
        require(Regex("[a-z0-9-]{1,48}").matches(label))
        return File(context.noBackupFilesDir,"qa09-process-$label")
    }
    @Test fun prepareInterruptedUploadForProcessRestart()=runBlocking {
        repo.seed();val root=phaseRoot();check(!root.exists()&&root.mkdir()) { "Preserve and inspect the previous restart fixture" }
        val prior=repo.metadata(listOf("setting"));val id="qa09-source-"+UUID.randomUUID();val server=Server(root)
        val state=JSONObject().put("source",id).put("audio",prior.setting("backupAudio","false")).put("lastSuccess",prior.setting("backupLastSuccess","")).put("pid",android.os.Process.myPid()).put("entries",entriesHash())
        val syntheticKey=BackupRecoveryKey.generate()
        File(root,"fixture.json").writeText(state.put("testOnlyKey",syntheticKey).toString(),Charsets.UTF_8)
        source(id);repo.setting("backupAudio","false");interrupt(server,syntheticKey)
        val store=DriveUploadCheckpoint(context);val row=requireNotNull(store.load(DriveUploadCheckpoint.account(server.permissionId)))
        assertEquals(1,server.starts);assertEquals(row.sha256,DriveUploadCheckpoint.hash(store.payload(row)))
        val prefix=ByteArray(8)
        java.io.DataInputStream(store.payload(row).inputStream()).use { it.readFully(prefix) }
        assertEquals("SVBK0003",String(prefix,Charsets.US_ASCII))
        state.put("sha256",row.sha256).put("snapshotAt",row.snapshotAt);File(root,"fixture.json").writeText(state.toString(),Charsets.UTF_8)
    }
    @Test fun resumeInterruptedUploadInANewProcess()=runBlocking {
        val root=phaseRoot();val state=JSONObject(File(root,"fixture.json").readText(Charsets.UTF_8));val oldPid=state.getInt("pid");val pid=android.os.Process.myPid()
        assertNotEquals("The restart acceptance must use a different native process",oldPid,pid)
        val server=Server(root).apply { interrupt=false }
        assertEquals(1,server.starts);assertEquals(1024*1024L,server.bytes.length())
        val drive=DriveFiles(context,repo,server,server.json)
        try {
            drive.upload("synthetic-token","Synthetic wrong passphrase".toCharArray(),resumePending=true)
            fail("The old passphrase unlocked a generated-key backup")
        } catch(expected:BackupUnlockFailure) { }
        assertEquals(1024*1024L,server.bytes.length())
        assertEquals("qa09_uploaded",drive.upload("synthetic-token",state.getString("testOnlyKey").toCharArray(),resumePending=true))
        assertEquals(1,server.starts);assertTrue(server.verified);assertEquals(state.getString("sha256"),DriveUploadCheckpoint.hash(server.bytes));assertEquals(state.getString("entries"),entriesHash())
        assertEquals(state.getString("snapshotAt"),repo.metadata(listOf("setting")).setting("backupLastSuccess",""))
        assertNull(DriveUploadCheckpoint(context).load(DriveUploadCheckpoint.account(server.permissionId)))
        repo.dao.deleteDocument(state.getString("source"));repo.setting("backupAudio",state.getString("audio"));repo.setting("backupLastSuccess",state.getString("lastSuccess"))
        File(context.filesDir,root.name+".json").writeText(JSONObject().put("beforePid",oldPid).put("afterPid",pid).put("sameCiphertextSha256",state.getString("sha256")).put("sameSessionStarts",server.starts).put("entriesUnchanged",true).put("snapshotAt",state.getString("snapshotAt")).toString(),Charsets.UTF_8)
        check(root.parentFile==context.noBackupFilesDir&&root.name.startsWith("qa09-process-"));check(root.deleteRecursively())
    }
    @Test fun wrongSecretAndChangedAudioNeverResumeOrMarkSuccess()=runBlocking {
        repo.seed();val id="qa09-source-"+UUID.randomUUID();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root)
        val prior=repo.metadata(listOf("setting"));val store=DriveUploadCheckpoint(context);val account=DriveUploadCheckpoint.account(server.permissionId)
        try {
            source(id);repo.setting("backupAudio","false");interrupt(server)
            val row=requireNotNull(store.load(account));val hash=row.sha256
            try { DriveFiles(context,repo,server,server.json).upload("synthetic-token","Incorrect secret 2026".toCharArray(),resumePending=true);fail("Wrong secret accepted") }catch(expected:BackupUnlockFailure){}
            try { DriveFiles(context,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray());fail("Pending snapshot resumed without review") }catch(expected:IllegalArgumentException){}
            val otherAccount=DriveJsonTransport { url,method,token,body->if(URL(url).path.endsWith("/about"))"""{"user":{"permissionId":"qa09_other_account"}}""".toByteArray()else server.json.request(url,method,token,body) }
            try { DriveFiles(context,repo,server,otherAccount).upload("synthetic-token","Synthetic recovery 2026".toCharArray(),resumePending=true);fail("A different account resumed this checkpoint") }catch(expected:IllegalArgumentException){}
            repo.setting("backupAudio","true")
            try { DriveFiles(context,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray(),resumePending=true);fail("Changed audio preference accepted") }catch(expected:IllegalArgumentException){}
            assertEquals(1,server.starts);assertEquals(1024*1024L,server.bytes.length());assertFalse(server.verified);assertEquals(hash,DriveUploadCheckpoint.hash(store.payload(row)))
            assertEquals(prior.setting("backupLastSuccess",""),repo.metadata(listOf("setting")).setting("backupLastSuccess",""))
        }finally {
            store.load(account)?.let(store::clear);repo.dao.deleteDocument(id);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.parentFile==context.noBackupFilesDir&&root.name.startsWith("qa09-fake-"));root.deleteRecursively()
        }
    }
    @Test fun restoreRotatesDeviceBindingAndRejectsImportedDeviceDocuments()=runBlocking {
        repo.seed();val before=entriesHash();val old=repo.restoreEpoch();val archive=repo.exportJson()
        val exported=JSONObject(String(archive,Charsets.UTF_8));val docs=exported.getJSONArray("documents")
        for(i in 0 until docs.length()) { assertNotEquals("device",docs.getJSONObject(i).getString("kind"));assertFalse(docs.getJSONObject(i).getString("id").startsWith("device:")) }
        for((id,kind) in listOf("device:restoreEpoch" to "source","qa09-injected" to "device")) {
            val poisoned=JSONObject(exported.toString());poisoned.getJSONArray("documents").put(JSONObject().put("id",id).put("kind",kind).put("payload",old).put("updatedAt",0))
            val fingerprint=repo.fingerprint()
            try { repo.restoreJson(poisoned.toString().toByteArray());fail("Device binding imported") }catch(expected:IllegalArgumentException){}
            assertEquals(fingerprint,repo.fingerprint());assertEquals(old,repo.restoreEpoch())
        }
        repo.restoreJson(archive);archive.fill(0);assertNotEquals(old,repo.restoreEpoch());assertEquals(before,entriesHash())
    }

    @Test fun completedRemoteIdSurvivesVerificationFailureWithoutAnotherUpload()=runBlocking {
        repo.seed();val id="qa09-source-"+UUID.randomUUID();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root).apply { interrupt=false;failDownload=true }
        val prior=repo.metadata(listOf("setting"));val store=DriveUploadCheckpoint(context);val account=DriveUploadCheckpoint.account(server.permissionId)
        try {
            source(id);repo.setting("backupAudio","false")
            try { DriveFiles(context,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray());fail("Verification failure accepted") }catch(expected:RemoteFailure){assertEquals(503,expected.status)}
            assertEquals("qa09_uploaded",requireNotNull(store.load(account)).remoteId);assertFalse(server.verified);assertEquals(prior.setting("backupLastSuccess",""),repo.metadata(listOf("setting")).setting("backupLastSuccess",""))
            val puts=server.puts;server.failDownload=false
            assertEquals("qa09_uploaded",DriveFiles(context,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray(),resumePending=true));assertEquals(puts,server.puts);assertEquals(1,server.starts);assertTrue(server.verified);assertNull(store.load(account))
        }finally {
            store.load(account)?.let(store::clear);repo.dao.deleteDocument(id);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.parentFile==context.noBackupFilesDir&&root.name.startsWith("qa09-fake-"));root.deleteRecursively()
        }
    }
    @Test fun expiredSessionRestartsWithTheSameEncryptedBytes()=runBlocking {
        repo.seed();val id="qa09-source-"+UUID.randomUUID();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root)
        val prior=repo.metadata(listOf("setting"));val store=DriveUploadCheckpoint(context);val account=DriveUploadCheckpoint.account(server.permissionId)
        try {
            source(id);repo.setting("backupAudio","false");interrupt(server);val row=requireNotNull(store.load(account))
            server.expire=true;server.allowedStarts=2;server.interrupt=false
            assertEquals("qa09_uploaded",DriveFiles(context,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray(),resumePending=true))
            assertEquals(2,server.starts);assertTrue(server.verified);assertEquals(row.sha256,DriveUploadCheckpoint.hash(server.bytes));assertEquals(row.snapshotAt,repo.metadata(listOf("setting")).setting("backupLastSuccess",""))
        }finally {
            store.load(account)?.let(store::clear);repo.dao.deleteDocument(id);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.parentFile==context.noBackupFilesDir&&root.name.startsWith("qa09-fake-"));root.deleteRecursively()
        }
    }
    @Test fun corruptCheckpointOrPayloadCannotSendMoreBytes()=runBlocking {
        repo.seed();val id="qa09-source-"+UUID.randomUUID();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root)
        val prior=repo.metadata(listOf("setting"));val store=DriveUploadCheckpoint(context);val account=DriveUploadCheckpoint.account(server.permissionId)
        try {
            source(id);repo.setting("backupAudio","false");interrupt(server);val row=requireNotNull(store.load(account));val puts=server.puts
            val journal=File(context.noBackupFilesDir,"drive-upload/$account.journal");val sealed=journal.readBytes()
            assertFalse(String(sealed,Charsets.ISO_8859_1).contains("Synthetic recovery 2026"));assertFalse(String(sealed,Charsets.ISO_8859_1).contains("synthetic-token"));assertFalse(String(sealed,Charsets.ISO_8859_1).contains(row.sha256))
            try {
                journal.writeBytes(sealed.copyOf().also { it[it.lastIndex]=(it.last().toInt() xor 1).toByte() })
                try { DriveFiles(context,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray(),resumePending=true);fail("Damaged sealed metadata accepted") }catch(expected:javax.crypto.BadPaddingException){}
            }finally { journal.writeBytes(sealed);sealed.fill(0) }
            val payload=store.payload(row);val original=java.io.RandomAccessFile(payload,"rw").use { f->val b=f.read();f.seek(0);f.write(b xor 1);b }
            try {
                try { DriveFiles(context,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray(),resumePending=true);fail("Damaged ciphertext accepted") }catch(expected:IllegalArgumentException){}
            }finally { java.io.RandomAccessFile(payload,"rw").use { f->f.write(original) } }
            for(endpoint in listOf("https://invalid.example/upload/drive/v3/files","http://www.googleapis.com/upload/drive/v3/files","https://user@www.googleapis.com/upload/drive/v3/files","https://www.googleapis.com:444/upload/drive/v3/files","https://www.googleapis.com/upload/drive/v3/files#fragment")) {
                try { store.save(row.copy(session=endpoint));fail("Untrusted endpoint accepted") }catch(expected:IllegalArgumentException){}
            }
            assertEquals(row,store.load(account));assertEquals(puts,server.puts);assertEquals(1,server.starts);assertFalse(server.verified);assertEquals(prior.setting("backupLastSuccess",""),repo.metadata(listOf("setting")).setting("backupLastSuccess",""))
        }finally {
            store.load(account)?.let(store::clear);repo.dao.deleteDocument(id);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.parentFile==context.noBackupFilesDir&&root.name.startsWith("qa09-fake-"));root.deleteRecursively()
        }
    }

    @Test fun cancellationAfterFinalResponseKeepsTheReceivedRemoteId()=runBlocking {
        repo.seed();val id="qa09-source-"+UUID.randomUUID();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root).apply { interrupt=false }
        val prior=repo.metadata(listOf("setting"));val store=DriveUploadCheckpoint(context);val account=DriveUploadCheckpoint.account(server.permissionId);val job=Job()
        try {
            source(id);repo.setting("backupAudio","false");server.afterComplete={job.cancel()}
            val upload=CoroutineScope(Dispatchers.IO+job).async { DriveFiles(context,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray()) }
            try { upload.await();fail("Expected cancellation") }catch(expected:CancellationException){}
            val row=requireNotNull(store.load(account));assertEquals("Received completion must survive cancellation before verification","qa09_uploaded",row.remoteId)
            assertFalse(server.verified);assertEquals(prior.setting("backupLastSuccess",""),repo.metadata(listOf("setting")).setting("backupLastSuccess",""))
            val puts=server.puts;server.afterComplete=null
            assertEquals("qa09_uploaded",DriveFiles(context,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray(),resumePending=true));assertEquals(1,server.starts);assertEquals(puts,server.puts);assertTrue(server.verified)
        }finally {
            job.cancel();store.load(account)?.let(store::clear);repo.dao.deleteDocument(id);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.parentFile==context.noBackupFilesDir&&root.name.startsWith("qa09-fake-"));root.deleteRecursively()
        }
    }

    @Test fun oversizedCheckpointIsRejectedBeforeReplacingTheReadableJournal()=runBlocking {
        repo.seed();val id="qa09-source-"+UUID.randomUUID();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root)
        val prior=repo.metadata(listOf("setting"));val store=DriveUploadCheckpoint(context);val account=DriveUploadCheckpoint.account(server.permissionId)
        var saved:ByteArray?=null;val journal=File(context.noBackupFilesDir,"drive-upload/$account.journal")
        try {
            source(id);repo.setting("backupAudio","false");interrupt(server);val row=requireNotNull(store.load(account))
            val base="https://www.googleapis.com/upload/drive/v3/files?upload_id="
            val boundary=row.copy(session=base+"a".repeat(4096-base.length));store.save(boundary);assertEquals(boundary,store.load(account));saved=journal.readBytes()
            val tooLarge=row.copy(session=base+"a".repeat(8192-base.length))
            try { store.save(tooLarge);fail("Oversized serialized checkpoint accepted") }catch(expected:IllegalArgumentException){}
            assertArrayEquals(saved,journal.readBytes());assertEquals(boundary,store.load(account))
        }finally {
            saved?.let { journal.writeBytes(it);it.fill(0) };store.load(account)?.let(store::clear);repo.dao.deleteDocument(id);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.parentFile==context.noBackupFilesDir&&root.name.startsWith("qa09-fake-"));root.deleteRecursively()
        }
    }

    @Test fun explicitResumeWithoutCheckpointNeverCreatesANewSnapshot()=runBlocking {
        repo.seed();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root).apply { interrupt=false };val prior=repo.metadata(listOf("setting"));val store=DriveUploadCheckpoint(context);val account=DriveUploadCheckpoint.account(server.permissionId)
        try {
            repo.setting("backupAudio","false")
            try { DriveFiles(context,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray(),resumePending=true) }catch(expected:IllegalArgumentException){}
            assertEquals("Resume without its checkpoint must not start a fresh backup",0,server.starts);assertFalse(server.verified)
        }finally { store.load(account)?.let(store::clear);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.parentFile==context.noBackupFilesDir&&root.name.startsWith("qa09-fake-"));root.deleteRecursively() }
    }
    @Test fun concurrentResumeCallsCannotCreateASecondBackup()=runBlocking {
        repo.seed();val id="qa09-source-"+UUID.randomUUID();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root)
        val prior=repo.metadata(listOf("setting"));val store=DriveUploadCheckpoint(context);val account=DriveUploadCheckpoint.account(server.permissionId)
        val entered=java.util.concurrent.CountDownLatch(1);val release=java.util.concurrent.CountDownLatch(1);val once=java.util.concurrent.atomic.AtomicBoolean(true)
        val jobs=mutableListOf<Job>()
        val transport=object:DriveStreamTransport {
            override fun request(url:String,method:String,token:String?,headers:Map<String,String>,length:Long,write:((OutputStream)->Unit)?,read:((InputStream)->Unit)?):SafeHttp.Response {
                if(method=="PUT"&&headers["Content-Range"]?.startsWith("bytes */")==true&&once.compareAndSet(true,false)) { entered.countDown();check(release.await(10,java.util.concurrent.TimeUnit.SECONDS)) }
                return server.request(url,method,token,headers,length,write,read)
            }
        }
        try {
            source(id);repo.setting("backupAudio","false");interrupt(server);server.interrupt=false
            val first=async(Dispatchers.IO) { DriveFiles(context,repo,transport,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray(),resumePending=true) }.also { jobs+=it }
            assertTrue(entered.await(10,java.util.concurrent.TimeUnit.SECONDS))
            val started=kotlinx.coroutines.CompletableDeferred<Unit>()
            val second=async(Dispatchers.IO) { started.complete(Unit);runCatching { DriveFiles(context,repo,transport,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray(),resumePending=true) } }.also { jobs+=it }
            started.await();assertFalse(second.isCompleted);release.countDown();assertEquals("qa09_uploaded",first.await())
            val duplicate=second.await();assertTrue("The second Resume must refuse a now-completed checkpoint",duplicate.exceptionOrNull() is IllegalArgumentException);assertEquals(1,server.starts);assertTrue(server.verified)
        }finally { withContext(NonCancellable) {
            release.countDown();jobs.forEach { it.cancel() };jobs.forEach { it.join() }
            store.load(account)?.let(store::clear);repo.dao.deleteDocument(id);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.parentFile==context.noBackupFilesDir&&root.name.startsWith("qa09-fake-"));root.deleteRecursively()
        } }
    }

    @Test fun lostFinalResponseUsesServerStatusWithoutAnotherSession()=runBlocking {
        repo.seed();val id="qa09-source-"+UUID.randomUUID();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root).apply { interrupt=false }
        val prior=repo.metadata(listOf("setting"));val store=DriveUploadCheckpoint(context);val account=DriveUploadCheckpoint.account(server.permissionId)
        try {
            source(id);repo.setting("backupAudio","false");server.afterComplete={server.afterComplete=null;throw java.io.IOException("Synthetic lost final response")}
            assertEquals("qa09_uploaded",DriveFiles(context,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray()))
            assertEquals(1,server.starts);assertTrue(server.verified);assertNull(store.load(account))
        }finally { store.load(account)?.let(store::clear);repo.dao.deleteDocument(id);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.parentFile==context.noBackupFilesDir&&root.name.startsWith("qa09-fake-"));root.deleteRecursively() }
    }
    @Test fun restoredWalletCannotResumeItsPreRestoreSnapshot()=runBlocking {
        repo.seed();val id="qa09-source-"+UUID.randomUUID();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root)
        val prior=repo.metadata(listOf("setting"));val store=DriveUploadCheckpoint(context);val account=DriveUploadCheckpoint.account(server.permissionId)
        try {
            source(id);repo.setting("backupAudio","false");interrupt(server);val row=requireNotNull(store.load(account));val puts=server.puts;val entries=entriesHash()
            val archive=repo.exportJson();try { repo.restoreJson(archive) }finally { archive.fill(0) }
            assertNotEquals(row.epoch,repo.restoreEpoch())
            try { DriveFiles(context,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray(),resumePending=true);fail("Restored wallet resumed an old snapshot") }catch(expected:IllegalArgumentException){}
            assertEquals(puts,server.puts);assertEquals(1,server.starts);assertFalse(server.verified);assertEquals(row,store.load(account));assertEquals(entries,entriesHash())
        }finally { store.load(account)?.let(store::clear);repo.dao.deleteDocument(id);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.parentFile==context.noBackupFilesDir&&root.name.startsWith("qa09-fake-"));root.deleteRecursively() }
    }

    @Test fun missingPayloadAndInvalidServerOffsetsNeverUploadOrVerify()=runBlocking {
        repo.seed();val id="qa09-source-"+UUID.randomUUID();val root=File(context.noBackupFilesDir,"qa09-fake-"+UUID.randomUUID()).apply { check(mkdir()) };val server=Server(root)
        val prior=repo.metadata(listOf("setting"));val store=DriveUploadCheckpoint(context);val account=DriveUploadCheckpoint.account(server.permissionId)
        try {
            source(id);repo.setting("backupAudio","false");interrupt(server);val row=requireNotNull(store.load(account));val puts=server.puts
            val payload=store.payload(row);val held=File(root,"held.svbackup")
            check(payload.parentFile==File(context.noBackupFilesDir,"drive-upload")&&!held.exists()&&payload.renameTo(held))
            try { try { DriveFiles(context,repo,server,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray(),resumePending=true);fail("Missing payload accepted") }catch(expected:IllegalArgumentException){} }finally { check(held.renameTo(payload)) }
            val badRanges=listOf("bytes=1-20","invalid","bytes=0-${row.size}","bytes=0-${row.size-1}","bytes=0-9223372036854775808")
            val replies=badRanges.map { SafeHttp.Response(308,mapOf("Range" to listOf(it)),ByteArray(0)) }+SafeHttp.Response(202,emptyMap(),ByteArray(0))
            for(reply in replies) {
                val transport=object:DriveStreamTransport {
                    override fun request(url:String,method:String,token:String?,headers:Map<String,String>,length:Long,write:((OutputStream)->Unit)?,read:((InputStream)->Unit)?):SafeHttp.Response {
                        assertEquals("PUT",method);assertTrue(headers.getValue("Content-Range").startsWith("bytes */"));return reply
                    }
                }
                try { DriveFiles(context,repo,transport,server.json).upload("synthetic-token","Synthetic recovery 2026".toCharArray(),resumePending=true);fail("Invalid/incomplete server acknowledgement accepted") }catch(expected:IllegalArgumentException){}
                assertEquals(row,store.load(account))
            }
            assertEquals(puts,server.puts);assertEquals(1,server.starts);assertFalse(server.verified);assertEquals(row.sha256,DriveUploadCheckpoint.hash(payload));assertEquals(prior.setting("backupLastSuccess",""),repo.metadata(listOf("setting")).setting("backupLastSuccess",""))
        }finally { store.load(account)?.let(store::clear);repo.dao.deleteDocument(id);repo.setting("backupAudio",prior.setting("backupAudio","false"));repo.setting("backupLastSuccess",prior.setting("backupLastSuccess",""));check(root.parentFile==context.noBackupFilesDir&&root.name.startsWith("qa09-fake-"));root.deleteRecursively() }
    }

}
