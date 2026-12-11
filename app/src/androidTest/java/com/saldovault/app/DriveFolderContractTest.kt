package com.saldovault.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.integration.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.net.URLDecoder

/** Fake HTTP contract checks. These deliberately do not claim live Google authorization. */
@RunWith(AndroidJUnit4::class)
class DriveFolderContractTest {
    @Test fun existingAppFolderIsReusedWithoutCreation()=runBlocking {
        var count=0
        val service=DriveFolder(DriveJsonTransport { url,method,token,body->
            count++;assertEquals("GET",method);assertEquals("synthetic-token",token);assertNull(body)
            assertTrue(URLDecoder.decode(url,"UTF-8").contains("backup-folder"))
            """{"files":[{"id":"folder_test"}]}""".toByteArray()
        })
        assertEquals("folder_test",service.ensure("synthetic-token"));assertEquals(1,count)
    }
    @Test fun existingPrivateNamedFolderReusedAndSharedFolderRejected()=runBlocking {
        val existing=DriveFolder(DriveJsonTransport { url,method,_,_->
            assertEquals("GET",method);assertTrue(URLDecoder.decode(url,"UTF-8").contains("name = 'SaldoVault'"))
            """{"files":[{"id":"shared","ownedByMe":true,"shared":true},{"id":"private","ownedByMe":true,"shared":false}]}""".toByteArray()
        })
        assertEquals("private",existing.ensure("token"))
        val shared=DriveFolder(DriveJsonTransport { _,_,_,_->"""{"files":[{"id":"shared","ownedByMe":false,"shared":true}]}""".toByteArray() })
        assertTrue(runCatching { shared.ensure("token") }.isFailure)
    }
    @Test fun missingFolderCreatesMarkedRootFolderWithExpectedName()=runBlocking {
        var count=0
        val service=DriveFolder(DriveJsonTransport { _,method,_,body->
            count++
            if(method=="GET")"""{"files":[]}""".toByteArray()else {
                assertEquals("POST",method);val j=JSONObject(String(body!!))
                assertEquals("SaldoVault",j.getString("name"));assertEquals(DriveFolder.mime,j.getString("mimeType"))
                assertEquals("root",j.getJSONArray("parents").getString(0));assertEquals("backup-folder",j.getJSONObject("appProperties").getString("role"))
                """{"id":"folder_new"}""".toByteArray()
            }
        })
        assertEquals("folder_new",service.ensure("synthetic-token"));assertEquals(2,count)
    }
    private val repo get()=(InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as VaultApp).repository
    @Test fun folderLookupUsesCurrentAccountAndNeverCachesAnotherAccountsId()=runBlocking {
        val tokens=mutableListOf<String>()
        val service=DriveFolder(DriveJsonTransport { _,method,token,_->
            assertEquals("GET",method);tokens+=token
            """{"files":[{"id":"folder_$token"}]}""".toByteArray()
        })
        assertEquals("folder_first",service.ensure("first"))
        assertEquals("folder_second",service.ensure("second"))
        assertEquals(listOf("first","second"),tokens)
    }
    @Test fun retentionUsesFolderChildrenAndDeletesOnlyOlderVerifiedCopies()=runBlocking {
        val deleted=mutableListOf<String>()
        val transport=DriveJsonTransport { url,method,_,_->
            when {
                method=="DELETE"->{deleted+=url.substringAfterLast('/');ByteArray(0)}
                URLDecoder.decode(url,"UTF-8").contains("backup-folder")->"""{"files":[{"id":"folder_test"}]}""".toByteArray()
                else->{
                    val decoded=URLDecoder.decode(url,"UTF-8");assertTrue(decoded.contains("'folder_test' in parents"));assertTrue(decoded.contains("mimeType !="))
                    val files=JSONArray();for(day in 1..5)files.put(JSONObject().put("id","backup$day").put("name","test.svbackup").put("createdTime","2026-10-0${day}T12:00:00Z").put("mimeType","application/octet-stream").put("appProperties",JSONObject().put("verified","true").put("format","2")))
                    files.put(JSONObject().put("id","future").put("name","future.svbackup").put("mimeType","application/octet-stream").put("createdTime","2026-10-01T12:00:00Z").put("appProperties",JSONObject().put("verified","true").put("format","99")))
                    files.put(JSONObject().put("id","unknown").put("name","unknown").put("createdTime","2026-10-01T12:00:00Z"))
                    JSONObject().put("files",files).toString().toByteArray()
                }
            }
        }
        DriveBackup(repo,transport).retain("synthetic-token","backup5")
        assertEquals(setOf("backup1","backup2"),deleted.toSet())
    }
    @Test fun cancellationStopsBeforeSecondRetentionDelete()=runBlocking {
        val deleted=mutableListOf<String>()
        lateinit var job:kotlinx.coroutines.Job
        val transport=DriveJsonTransport { url,method,_,_->
            if(method=="DELETE") { deleted+=url.substringAfterLast('/');job.cancel();ByteArray(0) }
            else if(URLDecoder.decode(url,"UTF-8").contains("backup-folder"))"""{"files":[{"id":"folder_test"}]}""".toByteArray()
            else {
                val files=JSONArray()
                for(day in 1..5)files.put(JSONObject().put("id","backup$day").put("name","test.svbackup").put("createdTime","2026-10-0${day}T12:00:00Z").put("mimeType","application/octet-stream").put("appProperties",JSONObject().put("verified","true").put("format","2")))
                JSONObject().put("files",files).toString().toByteArray()
            }
        }
        job=launch(kotlinx.coroutines.Dispatchers.IO,start=kotlinx.coroutines.CoroutineStart.LAZY) { DriveBackup(repo,transport).retain("synthetic-token","backup5") }
        job.start();job.join()
        assertTrue(job.isCancelled);assertEquals("Cancellation must prevent the next remote deletion",1,deleted.size)
    }
    @Test fun changedScheduleStopsBeforeSecondRetentionDelete()=runBlocking {
        repo.seed();val prior=repo.metadata(listOf("setting"));val generation=java.util.UUID.randomUUID().toString();val deleted=mutableListOf<String>()
        val transport=DriveJsonTransport { url,method,_,_->
            if(method=="DELETE") { deleted+=url.substringAfterLast('/');runBlocking { repo.setting("backupGeneration",java.util.UUID.randomUUID().toString()) };ByteArray(0) }
            else if(URLDecoder.decode(url,"UTF-8").contains("backup-folder"))"""{"files":[{"id":"folder_test"}]}""".toByteArray()
            else {
                val files=JSONArray();for(day in 1..5)files.put(JSONObject().put("id","backup$day").put("name","test.svbackup").put("createdTime","2026-10-0${day}T12:00:00Z").put("mimeType","application/octet-stream").put("appProperties",JSONObject().put("verified","true").put("format","2")))
                JSONObject().put("files",files).toString().toByteArray()
            }
        }
        try {
            repo.setting("backupEnabled","true");repo.setting("backupGeneration",generation);var refused=false
            try { DriveBackup(repo,transport).retain("synthetic-token","backup5",generation=generation) }catch(expected:kotlinx.coroutines.CancellationException){refused=true}
            assertEquals("A changed schedule must prevent the next deletion",1,deleted.size);assertTrue(refused)
        }finally { repo.setting("backupEnabled",prior.setting("backupEnabled","false"));repo.setting("backupGeneration",prior.setting("backupGeneration","")) }
    }
    @Test fun invalidServerTimestampAbortsBeforeAnyRemoteDelete()=runBlocking {
        var deleted=false
        val transport=DriveJsonTransport { url,method,_,_->
            if(method=="DELETE"){deleted=true;ByteArray(0)}
            else if(URLDecoder.decode(url,"UTF-8").contains("backup-folder"))"""{"files":[{"id":"folder_test"}]}""".toByteArray()
            else """{"files":[{"id":"new","name":"test.svbackup","mimeType":"application/octet-stream","createdTime":"invalid","appProperties":{"verified":"true","format":"2"}}]}""".toByteArray()
        }
        try { DriveBackup(repo,transport).retain("synthetic-token","new");fail("Must reject malformed order") }catch(expected:java.time.format.DateTimeParseException){}
        assertFalse(deleted)
    }
    private fun retentionCopy(id:String,created:String,snapshot:Any?=null)=JSONObject().put("id",id).put("name","$id.svbackup").put("mimeType","application/octet-stream").put("createdTime",created).put("appProperties",JSONObject().put("verified","true").put("format","2").also { if(snapshot!=null)it.put("snapshotAt",snapshot) })
    private fun retentionTransport(copies:JSONArray,deleted:MutableList<String>)=DriveJsonTransport { url,method,_,_->
        when {
            method=="DELETE"->{deleted+=url.substringAfterLast('/');ByteArray(0)}
            URLDecoder.decode(url,"UTF-8").contains("backup-folder")->"""{"files":[{"id":"folder_test"}]}""".toByteArray()
            else->JSONObject().put("files",copies).toString().toByteArray()
        }
    }
    @Test fun freshBackupRetentionRanksResumedCopyByOriginalSnapshot()=runBlocking {
        val copies=JSONArray();val deleted=mutableListOf<String>()
        for(day in 1..3)copies.put(retentionCopy("backup$day","2026-10-0${day}T12:00:00Z"))
        copies.put(retentionCopy("resumed","2026-10-05T12:00:00Z","2026-09-30T12:00:00Z"))
        copies.put(retentionCopy("fresh","2026-10-06T12:00:00Z","2026-10-04T12:00:00Z"))
        DriveBackup(repo,retentionTransport(copies,deleted)).retain("synthetic-token","fresh")
        assertEquals(setOf("backup1","resumed"),deleted.toSet())
    }
    @Test fun oldResumedSnapshotCannotTriggerPruningOfNewerSnapshots()=runBlocking {
        val copies=JSONArray();val deleted=mutableListOf<String>()
        for(day in 1..3)copies.put(retentionCopy("backup$day","2026-10-0${day}T12:00:00Z"))
        copies.put(retentionCopy("resumed","2026-10-05T12:00:00Z","2026-09-30T12:00:00Z"))
        try { DriveBackup(repo,retentionTransport(copies,deleted)).retain("synthetic-token","resumed");fail("Old snapshot must not authorize retention") }catch(expected:IllegalArgumentException){}
        assertTrue(deleted.isEmpty())
    }
    @Test fun malformedSnapshotMetadataPreservesEveryRemoteCopy()=runBlocking {
        for(snapshot in listOf("invalid","",JSONObject.NULL)) {
            val copies=JSONArray();val deleted=mutableListOf<String>()
            for(day in 1..4)copies.put(retentionCopy("backup$day","2026-10-0${day}T12:00:00Z"))
            copies.put(retentionCopy("malformed","2026-10-01T12:00:00Z",snapshot))
            try { DriveBackup(repo,retentionTransport(copies,deleted)).retain("synthetic-token","backup4");fail("Supplied malformed snapshot must not fall back to upload time") }catch(expected:java.time.format.DateTimeParseException){}
            assertTrue(deleted.isEmpty())
        }
    }
    private suspend fun retentionPrivacyChange(change:String) {
        repo.seed();repo.restoreEpoch();val epoch=requireNotNull(repo.dao.document("device:restoreEpoch"));val prior=repo.metadata(listOf("setting"));val before=repo.snapshot().entries;val account=repo.dao.document("device:driveAccount")
        try {
            for(stage in listOf("list","delete")) {
                repo.dao.document(epoch);repo.setting("backupAudio","false")
                if(change=="account")repo.dao.document(com.saldovault.app.data.DocumentRow("device:driveAccount","device",JSONObject().put("account","a".repeat(64)).put("revision",java.util.UUID.randomUUID().toString()).toString()))
                val copies=JSONArray();for(day in 1..5)copies.put(retentionCopy("backup$day","2026-10-0${day}T12:00:00Z"))
                val deleted=mutableListOf<String>();val delegate=retentionTransport(copies,deleted)
                val transport=DriveJsonTransport { url,method,token,body->
                    val bytes=delegate.request(url,method,token,body)
                    if((stage=="list"&&method=="GET"&&!URLDecoder.decode(url,"UTF-8").contains("backup-folder"))||(stage=="delete"&&method=="DELETE"&&deleted.size==1))runBlocking {
                        when(change) {
                            "audio"->repo.setting("backupAudio","true")
                            "account"->repo.dao.document(com.saldovault.app.data.DocumentRow("device:driveAccount","device",JSONObject().put("account","b".repeat(64)).put("revision",java.util.UUID.randomUUID().toString()).toString()))
                            else->repo.dao.document(epoch.copy(payload=java.util.UUID.randomUUID().toString()))
                        }
                    }
                    bytes
                }
                try { DriveBackup(repo,transport).retain("synthetic-token","backup5");fail("Changed wallet/audio choice must stop retention after $stage") }catch(expected:IllegalArgumentException){}
                assertEquals("No subsequent DELETE after privacy changes",if(stage=="list")0 else 1,deleted.size)
                assertEquals(before,repo.snapshot().entries)
            }
        }finally { repo.dao.document(epoch);repo.setting("backupAudio",prior.setting("backupAudio","false"));if(account==null)repo.dao.deleteDocument("device:driveAccount")else repo.dao.document(account) }
    }
    @Test fun changedWalletBindingStopsRetentionAfterBlockingRequests()=runBlocking { retentionPrivacyChange("wallet") }
    @Test fun changedAudioChoiceStopsRetentionAfterBlockingRequests()=runBlocking { retentionPrivacyChange("audio") }
    @Test fun changedAccountSelectionStopsRetentionAfterBlockingRequests()=runBlocking { retentionPrivacyChange("account") }
    private suspend fun accountChangeDuringListing(stage:String) {
        repo.seed();val binding=repo.dao.document("device:driveAccount");val before=repo.snapshot().entries;var requests=0
        val transport=DriveJsonTransport { url,method,_,_->
            assertEquals("GET",method);requests++
            runBlocking { repo.dao.document(com.saldovault.app.data.DocumentRow("device:driveAccount","device",JSONObject().put("account","b".repeat(64)).put("revision",java.util.UUID.randomUUID().toString()).toString())) }
            if(URLDecoder.decode(url,"UTF-8").contains("backup-folder"))"""{"files":[{"id":"qa09_folder"}]}""".toByteArray()
            else JSONObject().put("files",JSONArray().put(retentionCopy("old_copy","2026-10-01T12:00:00Z"))).apply { if(stage=="page"&&requests==1)put("nextPageToken","qa09_next") }.toString().toByteArray()
        }
        try {
            repo.dao.document(com.saldovault.app.data.DocumentRow("device:driveAccount","device",JSONObject().put("account","a".repeat(64)).put("revision",java.util.UUID.randomUUID().toString()).toString()))
            try { DriveBackup(repo,transport).list("synthetic-token",folderOnly=stage=="folder");fail("Old account's copies reached review after $stage") }catch(expected:DriveAccountChanged){}
            assertEquals("No next request after selection changes",1,requests);assertEquals(before,repo.snapshot().entries)
        }finally { if(binding==null)repo.dao.deleteDocument("device:driveAccount")else repo.dao.document(binding) }
    }
    @Test fun accountChangeDuringFolderLookupStopsCopyListing()=runBlocking { accountChangeDuringListing("folder") }
    @Test fun accountChangeDuringPageStopsCopyPagination()=runBlocking { accountChangeDuringListing("page") }
    @Test fun accountChangeDuringLastPageCannotPublishOldCopies()=runBlocking { accountChangeDuringListing("last") }
    private suspend fun returnedAccountCheck(stage:String) {
        repo.seed();val binding=repo.dao.document("device:driveAccount");val before=repo.snapshot().entries;var lookups=0;var folders=0
        val permission="qa09-returned-"+java.util.UUID.randomUUID();val account=DriveUploadCheckpoint.account(permission)
        val transport=DriveJsonTransport { url,method,_,_->
            assertEquals("GET",method)
            if(java.net.URL(url).path.endsWith("/about")) {
                lookups++
                if(stage=="changed")runBlocking { repo.dao.document(com.saldovault.app.data.DocumentRow("device:driveAccount","device",JSONObject().put("account","b".repeat(64)).put("revision",java.util.UUID.randomUUID().toString()).toString())) }
                JSONObject().put("user",JSONObject().put("permissionId",if(stage=="wrong")permission+"-other"else permission)).toString().toByteArray()
            }else { folders++;"""{"files":[{"id":"qa09_folder"}]}""".toByteArray() }
        }
        try {
            if(stage=="missing")repo.dao.deleteDocument("device:driveAccount")else repo.dao.document(com.saldovault.app.data.DocumentRow("device:driveAccount","device",JSONObject().put("account",account).put("revision",java.util.UUID.randomUUID().toString()).toString()))
            val privacy=repo.backupPrivacy();val files=DriveFiles(InstrumentationRegistry.getInstrumentation().targetContext,repo,jsonTransport=transport)
            if(stage=="stale")repo.dao.document(com.saldovault.app.data.DocumentRow("device:driveAccount","device",JSONObject().put("account","b".repeat(64)).put("revision",java.util.UUID.randomUUID().toString()).toString()))
            val error=runCatching { files.verifyAccount("synthetic-token",privacy);DriveFolder(transport).ensure("synthetic-token") }.exceptionOrNull()
            if(stage=="same")assertNull(error)else assertTrue("Returned account must stop cloud action: $error",if(stage=="missing")error is DriveConnectionRequired else error is DriveAccountChanged)
            assertEquals(if(stage=="same")1 else 0,folders);assertEquals(if(stage in setOf("missing","stale"))0 else 1,lookups);assertEquals(before,repo.snapshot().entries)
        }finally { if(binding==null)repo.dao.deleteDocument("device:driveAccount")else repo.dao.document(binding) }
    }
    @Test fun returnedTokenForAnotherAccountCannotReachFolderLookup()=runBlocking { returnedAccountCheck("wrong") }
    @Test fun selectedAccountChangeDuringIdentityCheckCannotReachFolderLookup()=runBlocking { returnedAccountCheck("changed") }
    @Test fun missingSelectionCannotAuthorizeCloudAction()=runBlocking { returnedAccountCheck("missing") }
    @Test fun matchingReturnedAccountCanReachFolderLookup()=runBlocking { returnedAccountCheck("same") }
    @Test fun staleSelectionCannotMakeAnIdentityRequest()=runBlocking { returnedAccountCheck("stale") }
    @Test fun callbackFolderLookupCannotCreateAfterItsReviewedAccountChanges()=runBlocking {
        repo.seed();val binding=repo.dao.document("device:driveAccount");val before=repo.snapshot().entries;var creates=0
        val transport=DriveJsonTransport { _,method,_,_->
            if(method=="GET") { runBlocking { repo.dao.document(com.saldovault.app.data.DocumentRow("device:driveAccount","device",JSONObject().put("account","b".repeat(64)).put("revision",java.util.UUID.randomUUID().toString()).toString())) };"""{"files":[]}""".toByteArray() }
            else { assertEquals("POST",method);creates++;"""{"id":"qa09_stale_callback"}""".toByteArray() }
        }
        try {
            repo.dao.document(com.saldovault.app.data.DocumentRow("device:driveAccount","device",JSONObject().put("account","a".repeat(64)).put("revision",java.util.UUID.randomUUID().toString()).toString()))
            val privacy=repo.backupPrivacy();val error=runCatching { DriveFiles(InstrumentationRegistry.getInstrumentation().targetContext,repo,jsonTransport=transport).folder("synthetic-token",privacy) }.exceptionOrNull()
            assertTrue("Callback must retain its original account: $error",error is DriveAccountChanged);assertEquals(0,creates);assertEquals(before,repo.snapshot().entries)
        }finally { if(binding==null)repo.dao.deleteDocument("device:driveAccount")else repo.dao.document(binding) }
    }
    @Test fun staleUploadPrivacyCannotAuthorizeRetentionOrTouchTheServer()=runBlocking {
        val prior=repo.metadata(listOf("setting"));var requests=0
        try {
            repo.setting("backupAudio","false");val privacy=repo.backupPrivacy();repo.setting("backupAudio","true")
            val transport=DriveJsonTransport { _,_,_,_->requests++;error("Stale retention contacted Drive") }
            try { DriveBackup(repo,transport).retain("synthetic-token","new",privacy=privacy);fail("Old upload choices authorized pruning") }catch(expected:BackupPrivacyChanged){}
            assertEquals(0,requests)
        }finally { repo.setting("backupAudio",prior.setting("backupAudio","false")) }
    }
}
