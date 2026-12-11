package com.saldovault.app.integration

import android.content.Context
import androidx.room.withTransaction
import com.saldovault.app.data.VaultRepository
import com.saldovault.app.data.fingerprint
import com.saldovault.core.FramedBackup
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

interface DriveStreamTransport {
    fun request(url:String,method:String,token:String?,headers:Map<String,String> = emptyMap(),length:Long=0,write:((java.io.OutputStream)->Unit)?=null,read:((java.io.InputStream)->Unit)?=null):SafeHttp.Response
}
internal val nativeDriveStream=object:DriveStreamTransport {
    override fun request(url:String,method:String,token:String?,headers:Map<String,String>,length:Long,write:((java.io.OutputStream)->Unit)?,read:((java.io.InputStream)->Unit)?)=SafeHttp.stream(url,method,token,headers,length,write,read)
}

/** Resumable 1 MB requests, server-confirmed offsets, download/hash verification before success. */
class DriveFiles(private val context:Context,private val repo:VaultRepository,private val transport:DriveStreamTransport=nativeDriveStream,private val jsonTransport:DriveJsonTransport=nativeDriveTransport) {
    companion object { internal val uploads=Mutex() }
    private fun account(token:String)=DriveUploadCheckpoint.account(JSONObject(String(jsonTransport.request("https://www.googleapis.com/drive/v3/about?fields=user(permissionId)","GET",token,null),Charsets.UTF_8)).getJSONObject("user").getString("permissionId"))
    suspend fun connect(token:String,prepareFolder:Boolean=false):BackupPrivacy=withContext(Dispatchers.IO) {
        val expected=repo.backupPrivacy();val account=account(token)
        if(prepareFolder) DriveFolder(jsonTransport).ensure(token) { repo.guardBackupPrivacy(expected) }
        BackupSchedule.selectDriveAccount(context,repo,account,expected)
    }
    suspend fun verifyAccount(token:String,privacy:BackupPrivacy)=withContext(Dispatchers.IO) {
        privacy.requireDriveConnection()
        repo.guardBackupPrivacy(privacy)
        val account=account(token)
        repo.guardBackupPrivacy(privacy);privacy.guardDriveAccount(account)
    }
    suspend fun folder(token:String,privacy:BackupPrivacy):String {
        privacy.requireDriveConnection()
        return DriveFolder(jsonTransport).ensure(token) { repo.guardBackupPrivacy(privacy) }
    }
    suspend fun pending(token:String):PendingDriveBackup?=withContext(Dispatchers.IO) { uploads.withLock {
        val privacy=repo.backupPrivacy();val account=account(token);privacy.guardDriveAccount(account);repo.guardBackupPrivacy(privacy)
        DriveUploadCheckpoint(context).pending(account).also { repo.guardBackupPrivacy(privacy) }
    } }
    suspend fun discard(token:String,expected:PendingDriveBackup,privacy:BackupPrivacy?=null)=withContext(Dispatchers.IO) { uploads.withLock {
        val choices=privacy?:repo.backupPrivacy();repo.guardBackupPrivacy(choices)
        val account=account(token);choices.guardDriveAccount(account)
        if(account!=expected.account)throw PendingDriveBackupChanged()
        repo.guardBackupPrivacy(choices);DriveUploadCheckpoint(context).discard(expected)
    } }
    suspend fun upload(token:String,password:CharArray,resumePending:Boolean=false,expectedPending:PendingDriveBackup?=null,generation:String?=null,privacy:BackupPrivacy?=null):String {
        try { return withContext(Dispatchers.IO) { uploads.withLock {
            val choices=privacy?:repo.backupPrivacy();val audio=choices.audio;val epoch=choices.epoch
            suspend fun guard() { repo.guardBackupSchedule(generation);repo.guardBackupPrivacy(choices) }
            guard()
            val store=DriveUploadCheckpoint(context)
            val account=account(token)
            guard()
            choices.guardDriveAccount(account)
            if(expectedPending!=null&&(!resumePending||expectedPending.account!=account||store.pending(account)!=expectedPending))throw PendingDriveBackupChanged()
            var row=store.load(account)
            require(!resumePending||row!=null) { "No unfinished backup remains. Start a new backup explicitly." }
            if(row!=null) {
                require(resumePending) { "An unfinished backup needs review before it can resume" }
                require(row.audio==audio&&row.epoch==epoch) { "Unfinished backup no longer matches this wallet or audio choice" }
                store.verify(row,password);guard()
            }else {
                val folder=DriveFolder(jsonTransport).ensure(token,::guard);guard();val snapshotAt=Instant.now().toString()
                val file=PortableBackup(context,repo).create(password.copyOf(),audio)
                try { guard();row=store.create(file,account,audio,epoch,folder,snapshotAt) }finally { file.delete() }
            }
            var checkpoint=requireNotNull(row);val file=store.payload(checkpoint)
            fun save(next:UploadCheckpoint) { store.save(next);checkpoint=next }
            fun completed(result:SafeHttp.Response) {
                require(result.status==200||result.status==201)
                val id=JSONObject(String(result.bytes,Charsets.UTF_8)).getString("id");require(Regex("[A-Za-z0-9_-]+").matches(id))
                save(checkpoint.copy(remoteId=id))
            }
            fun offset(result:SafeHttp.Response):Long {
                require(result.status==308) { "Unexpected upload status" }
                val range=result.header("Range")?:return 0
                val end=requireNotNull(Regex("bytes=0-([0-9]+)").matchEntire(range)).groupValues[1].toLong()
                require(end>=0&&end<checkpoint.size);return end+1
            }
            var at=0L
            if(checkpoint.remoteId==null&&checkpoint.session!=null) {
                guard()
                try {
                    val status=transport.request(checkpoint.session!!,"PUT",token,mapOf("Content-Range" to "bytes */${checkpoint.size}"),0,{})
                    if(status.status in listOf(200,201))completed(status)else at=offset(status);guard()
                }catch(e:RemoteFailure) { if(e.status!=404)throw e;guard();save(checkpoint.copy(session=null)) }
            }
            if(checkpoint.remoteId==null&&checkpoint.session==null) {
                guard()
                val metadata=JSONObject().put("parents",org.json.JSONArray().put(checkpoint.folder)).put("name","SaldoVault-${checkpoint.snapshotAt}.svbackup").put("mimeType","application/octet-stream").put("appProperties",JSONObject().put("app","saldovault").put("format","2").put("verified","false").put("snapshotAt",checkpoint.snapshotAt))
                val body=metadata.toString().toByteArray(Charsets.UTF_8)
                val start=transport.request("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id","POST",token,mapOf("Content-Type" to "application/json; charset=UTF-8","X-Upload-Content-Type" to "application/octet-stream","X-Upload-Content-Length" to checkpoint.size.toString()),body.size.toLong(),{it.write(body)})
                guard();require(start.status in 200..299);val session=requireNotNull(start.header("Location"));DriveUploadCheckpoint.checkSession(session);save(checkpoint.copy(session=session));at=0
            }
            var attempts=0
            RandomAccessFile(file,"r").use { input->while(checkpoint.remoteId==null&&at<checkpoint.size) {
                guard();val size=minOf(1024*1024L,checkpoint.size-at).toInt();val chunk=ByteArray(size);input.seek(at);input.readFully(chunk)
                val result=try { transport.request(checkpoint.session!!,"PUT",token,mapOf("Content-Type" to "application/octet-stream","Content-Range" to "bytes $at-${at+size-1}/${checkpoint.size}"),size.toLong(),{it.write(chunk)}) }
                catch(e:Exception) {
                    if(e is kotlinx.coroutines.CancellationException)throw e
                    require(++attempts<=5) { "Drive upload interrupted. Retry when connected." };guard()
                    transport.request(checkpoint.session!!,"PUT",token,mapOf("Content-Range" to "bytes */${checkpoint.size}"),0,{})
                }finally { chunk.fill(0) }
                if(result.status in listOf(200,201)){completed(result);guard()}else {
                    guard()
                    val next=offset(result);require(next in at..minOf(at+size,checkpoint.size)) { "Invalid upload acknowledgement" }
                    if(next==at)require(++attempts<=5) { "Drive upload made no progress" }else attempts=0
                    at=next
                }
            } }
            val id=requireNotNull(checkpoint.remoteId);guard();val remote=download(token,id)
            try {
                guard();require(DriveUploadCheckpoint.hash(remote)==checkpoint.sha256) { "Uploaded backup verification failed" }
                guard()
                val mark=JSONObject().put("appProperties",JSONObject().put("app","saldovault").put("format","2").put("verified","true").put("snapshotAt",checkpoint.snapshotAt)).toString().toByteArray(Charsets.UTF_8)
                transport.request("https://www.googleapis.com/drive/v3/files/$id","PATCH",token,mapOf("Content-Type" to "application/json"),mark.size.toLong(),{it.write(mark)})
                repo.db.withTransaction { guard();repo.setting("backupLastSuccess",checkpoint.snapshotAt) };store.clear(checkpoint)
                // Recovered snapshots must not prune newer backups; caller retention is gated in QA-09C.
                id
            }finally { remote.delete() }
        } } }finally { password.fill('\u0000') }
    }
    suspend fun uploadAccount(token:String,generation:String?=null,privacy:BackupPrivacy?=null):String=withContext(Dispatchers.IO) { uploads.withLock {
        val expected=privacy?:repo.backupPrivacy()
        suspend fun guard() { repo.guardBackupSchedule(generation);repo.guardBackupPrivacy(expected) }
        verifyAccount(token,expected);guard()
        val folder=folder(token,expected)
        val snapshotAt=Instant.now().toString()
        val archive=PortableBackup(context,repo).create(CharArray(0),expected.audio,accountProtected=true)
        try {
            guard()
            val metadata=JSONObject().put("parents",org.json.JSONArray().put(folder)).put("name","SaldoVault-$snapshotAt.svbackup").put("mimeType","application/octet-stream").put("appProperties",JSONObject().put("app","saldovault").put("format","3").put("verified","false").put("snapshotAt",snapshotAt))
            val body=metadata.toString().toByteArray(Charsets.UTF_8)
            val start=transport.request("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id","POST",token,mapOf("Content-Type" to "application/json; charset=UTF-8","X-Upload-Content-Type" to "application/octet-stream","X-Upload-Content-Length" to archive.length().toString()),body.size.toLong(),{it.write(body)})
            val session=requireNotNull(start.header("Location"));DriveUploadCheckpoint.checkSession(session)
            var at=0L;var id:String?=null
            java.io.RandomAccessFile(archive,"r").use { input->
                while(at<archive.length()&&id==null) {
                    guard();val count=minOf(1024*1024L,archive.length()-at).toInt();val chunk=ByteArray(count)
                    input.seek(at);input.readFully(chunk)
                    val reply=try { transport.request(session,"PUT",token,mapOf("Content-Type" to "application/octet-stream","Content-Range" to "bytes $at-${at+count-1}/${archive.length()}"),count.toLong(),{it.write(chunk)}) }finally { chunk.fill(0) }
                    if(reply.status in 200..201) {
                        require(at+count==archive.length())
                        id=JSONObject(String(reply.bytes,Charsets.UTF_8)).getString("id")
                    }else {
                        require(reply.status==308)
                        val next=requireNotNull(Regex("bytes=0-([0-9]+)").matchEntire(reply.header("Range").orEmpty())).groupValues[1].toLong()+1
                        require(next in (at+1)..(at+count));at=next
                    }
                }
            }
            val remoteId=requireNotNull(id);guard()
            val remote=download(token,remoteId)
            try { require(DriveUploadCheckpoint.hash(remote)==DriveUploadCheckpoint.hash(archive)) { "Uploaded backup verification failed" } }finally { remote.delete() }
            guard()
            val mark=JSONObject().put("appProperties",JSONObject().put("app","saldovault").put("format","3").put("verified","true").put("snapshotAt",snapshotAt)).toString().toByteArray(Charsets.UTF_8)
            transport.request("https://www.googleapis.com/drive/v3/files/$remoteId","PATCH",token,mapOf("Content-Type" to "application/json"),mark.size.toLong(),{it.write(mark)})
            repo.db.withTransaction { guard();repo.setting("backupLastSuccess",snapshotAt);repo.setting("backupLastError","") }
            remoteId
        } finally { archive.delete() }
    } }
    suspend fun restore(token:String,reviewed:ReviewedDriveCopy,password:CharArray,expectedFingerprint:String?=null) {
        try {
            val privacy=reviewed.privacy;privacy.requireDriveConnection();repo.guardBackupPrivacy(privacy)
            val expected=expectedFingerprint?:repo.fingerprint()
            if(expectedFingerprint!=null)require(repo.fingerprint()==expected) { "Your records changed while the backup was being checked. Nothing was replaced. Retry restore." }
            verifyAccount(token,privacy)
            val file=download(token,reviewed.backup.id)
            try { repo.guardBackupPrivacy(privacy);PortableBackup(context,repo).restore(file,password,expected,privacy,accountProtected=reviewed.backup.accountProtected) }finally { file.delete() }
        }finally { password.fill('\u0000') }
    }
    private suspend fun download(token:String,id:String):File {
        var owned:File?=null
        // Cancellation can be delivered as IO returns, before the caller owns the file.
        try { return withContext(Dispatchers.IO) {
            require(Regex("[A-Za-z0-9_-]+").matches(id));val file=File.createTempFile("drive-",".svbackup",context.cacheDir).also { owned=it }
            val execution=currentCoroutineContext()
            transport.request("https://www.googleapis.com/drive/v3/files/$id?alt=media","GET",token,read={input->file.outputStream().use { out->
                val buffer=ByteArray(65536);var size=0L;while(true){execution.ensureActive();val n=input.read(buffer);if(n<0)break;size+=n;require(size<=FramedBackup.MAX_BYTES+4*1024*1024){"Backup exceeds limit"};out.write(buffer,0,n)}
            } });file
        } }catch(e:Exception){owned?.delete();throw e}
    }
}
