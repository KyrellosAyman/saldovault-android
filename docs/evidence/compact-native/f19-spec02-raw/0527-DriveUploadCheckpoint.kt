package com.saldovault.app.integration

import android.content.Context
import android.util.AtomicFile
import com.saldovault.app.data.DeviceSecrets
import com.saldovault.core.FramedBackup
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

internal data class UploadCheckpoint(val account:String,val payload:String,val size:Long,val sha256:String,val snapshotAt:String,val audio:Boolean,val epoch:String,val folder:String,val session:String?=null,val remoteId:String?=null)

@ConsistentCopyVisibility
data class PendingDriveBackup internal constructor(val snapshotAt:String?,val audio:Boolean?,val damaged:Boolean,internal val account:String,internal val revision:String)
class PendingDriveBackupChanged:IllegalArgumentException("Unfinished backup changed. Review it again.")

/** Device-bound sealed metadata; recovery-encrypted payloads never enter exported ledger documents. */
internal class DriveUploadCheckpoint(private val context:Context) {
    private val root=File(context.noBackupFilesDir,"drive-upload").apply { check(isDirectory||mkdir()) }
    private val secrets=DeviceSecrets(context)
    private fun journal(account:String):AtomicFile {
        require(Regex("[a-f0-9]{64}").matches(account))
        return AtomicFile(File(root,"$account.journal"))
    }
    fun payload(row:UploadCheckpoint):File {
        require(UUID.fromString(row.payload.removeSuffix(".svbackup")).toString()+".svbackup"==row.payload)
        return File(root,row.payload).also { require(it.canonicalFile.parentFile==root.canonicalFile&&!java.nio.file.Files.isSymbolicLink(it.toPath())) }
    }
    fun load(account:String):UploadCheckpoint? {
        val file=journal(account)
        if(!file.baseFile.exists()&&!File(file.baseFile.path+".bak").exists())return null
        listOf(file.baseFile,File(file.baseFile.path+".bak")).filter { it.exists() }.forEach { require(it.length() in 28..16384) }
        val plain=secrets.unseal(file.readFully())
        try {
            require(plain.size<=8192);val j=JSONObject(String(plain,Charsets.UTF_8));require(j.getInt("schema")==1)
            return UploadCheckpoint(j.getString("account"),j.getString("payload"),j.getLong("size"),j.getString("sha256"),j.getString("snapshotAt"),j.getBoolean("audio"),j.getString("epoch"),j.getString("folder"),j.optString("session").takeIf { it.isNotEmpty() },j.optString("remoteId").takeIf { it.isNotEmpty() }).also {
                require(it.account==account);validate(it)
            }
        }finally { plain.fill(0) }
    }
    fun save(row:UploadCheckpoint) {
        validate(row)
        val plain=JSONObject().put("schema",1).put("account",row.account).put("payload",row.payload).put("size",row.size).put("sha256",row.sha256).put("snapshotAt",row.snapshotAt).put("audio",row.audio).put("epoch",row.epoch).put("folder",row.folder).put("session",row.session.orEmpty()).put("remoteId",row.remoteId.orEmpty()).toString().toByteArray(Charsets.UTF_8)
        try {
            require(plain.size<=8192) { "Upload checkpoint exceeds its supported metadata size" }
            val file=journal(row.account);val out=file.startWrite()
            try { out.write(secrets.seal(plain));file.finishWrite(out) }catch(e:Exception){file.failWrite(out);throw e}
        }finally { plain.fill(0) }
    }
    private fun validate(row:UploadCheckpoint) {
        journal(row.account);payload(row)
        require(row.size in 57..FramedBackup.MAX_BYTES+4*1024*1024&&Regex("[a-f0-9]{64}").matches(row.sha256))
        Instant.parse(row.snapshotAt);require(UUID.fromString(row.epoch).toString()==row.epoch)
        require(Regex("[A-Za-z0-9_-]+").matches(row.folder))
        row.session?.let(::checkSession);row.remoteId?.let { require(Regex("[A-Za-z0-9_-]+").matches(it)) }
    }
    fun create(source:File,account:String,audio:Boolean,epoch:String,folder:String,snapshotAt:String):UploadCheckpoint {
        val name=UUID.randomUUID().toString()+".svbackup";val target=File(root,name)
        try {
            source.inputStream().use { input->FileOutputStream(target).use { output->input.copyTo(output,65536);output.fd.sync() } }
            return UploadCheckpoint(account,name,target.length(),hash(target),snapshotAt,audio,epoch,folder).also(::save)
        }catch(e:Exception) {
            if(!target.delete()&&target.exists())e.addSuppressed(java.io.IOException("Unfinished backup staging could not be cleared"))
            throw e
        }finally { source.delete() }
    }
    fun verify(row:UploadCheckpoint,password:CharArray) {
        val file=payload(row);require(file.isFile&&file.length()==row.size&&hash(file)==row.sha256) { "Unfinished backup data is missing or damaged" }
        try { file.inputStream().buffered().use { raw->FramedBackup.decrypt(raw,password).use { require(it.read()>=0) } } }
        catch(e:Exception){if(backupAuthenticationFailed(e))throw BackupUnlockFailure(e);throw e}
    }
    fun clear(row:UploadCheckpoint) {
        require(load(row.account)==row) { "Unfinished backup changed" }
        journal(row.account).delete();payload(row).delete()
    }
    fun pending(account:String):PendingDriveBackup? {
        val file=journal(account)
        if(!file.baseFile.exists()&&!File(file.baseFile.path+".bak").exists())return null
        val row=try { load(account) }catch(e:Exception){null}
        val damaged=row==null||!payload(row).isFile||payload(row).length()!=row.size||hash(payload(row))!=row.sha256
        return PendingDriveBackup(row?.snapshotAt,row?.audio,damaged,account,revision(account))
    }
    private fun revision(account:String):String {
        val file=journal(account).baseFile
        val parts=listOf(file,File(file.path+".bak")).map { if(it.exists())hash(it)else "absent" }
        return DriveUploadCheckpoint.account(parts.joinToString(":"))
    }
    suspend fun discard(expected:PendingDriveBackup) {
        val row=try { load(expected.account) }catch(e:Exception){null}
        if(revision(expected.account)!=expected.revision)throw PendingDriveBackupChanged()
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        val file=journal(expected.account);file.delete()
        check(!file.baseFile.exists()&&!File(file.baseFile.path+".bak").exists()) { "Unfinished backup could not be cleared" }
        // Damaged metadata cannot safely identify an orphan payload; cleanup is a separate ticket.
        row?.let { val payload=payload(it);check(!payload.exists()||payload.delete()) { "Unfinished backup could not be cleared" } }
    }
    companion object {
        fun hash(file:File):String=MessageDigest.getInstance("SHA-256").run { file.inputStream().use { input->val buffer=ByteArray(65536);while(true){val n=input.read(buffer);if(n<0)break;update(buffer,0,n)} };digest().joinToString(""){"%02x".format(it)} }
        fun account(permissionId:String):String {
            require(permissionId.isNotBlank()&&permissionId.length<=256&&permissionId.none { it.isISOControl() })
            return MessageDigest.getInstance("SHA-256").digest(permissionId.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
        }
        fun checkSession(value:String) {
            require(value.length<=8192);val url=URL(value)
            require(url.protocol=="https"&&url.host=="www.googleapis.com"&&url.path=="/upload/drive/v3/files"&&url.port in listOf(-1,443)&&url.userInfo==null&&url.ref==null) { "Unexpected Drive upload endpoint" }
        }
    }
}
