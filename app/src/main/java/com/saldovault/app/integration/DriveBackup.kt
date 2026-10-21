package com.saldovault.app.integration

import android.content.Context
import androidx.work.*
import androidx.room.withTransaction
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.saldovault.app.VaultApp
import com.saldovault.app.data.*
import com.saldovault.core.BackupCrypto
import com.saldovault.core.BackupCadence
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.*
import java.util.UUID
import java.util.concurrent.TimeUnit

object DriveAccess {
    const val scope="https://www.googleapis.com/auth/drive.file"
    fun request()=AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(scope))).build()
}
data class DriveCopy(val id:String,val name:String,val createdAt:String,val verified:Boolean=false)
class DriveBackup(private val repo:VaultRepository) {
    suspend fun encrypted(password:CharArray)=withContext(Dispatchers.IO) { var plain:ByteArray?=null;try { plain=repo.exportJson();BackupCrypto.encrypt(plain,password) }finally{plain?.fill(0);password.fill('\u0000')} }
    suspend fun restore(bytes:ByteArray,password:CharArray,expectedFingerprint:String?=null)=withContext(Dispatchers.IO) {
        var decoded:ByteArray?=null
        try { val expected=expectedFingerprint?:repo.fingerprint();decoded=BackupCrypto.decrypt(bytes,password);repo.db.withTransaction {
            repo.restoreJson(decoded!!,expected)
            // A new phone must explicitly reconnect Drive and establish its own local lock.
            repo.setting("backupEnabled","false");repo.setting("appLock","false")
            repo.setting("backupLastError","Restore complete. Reconnect Drive and re-enable scheduled backup and app lock on this phone.")
        } } finally { decoded?.fill(0);password.fill('\u0000') }
    }
    suspend fun upload(token:String,password:CharArray):String=withContext(Dispatchers.IO) {
        val bytes=encrypted(password);val boundary="saldovault-"+UUID.randomUUID().toString()
        val metadata=JSONObject().put("name","SaldoVault-${Instant.now()}.svbackup").put("mimeType","application/octet-stream").put("appProperties",JSONObject().put("app","saldovault").put("format","1"))
        val head=("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadata\r\n--$boundary\r\nContent-Type: application/octet-stream\r\n\r\n").toByteArray()
        val body=head+bytes+"\r\n--$boundary--\r\n".toByteArray()
        val id=JSONObject(String(SafeHttp.request("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id","POST",token,"multipart/related; boundary=$boundary",body))).getString("id")
        // Verify bytes returned by Drive before recording the upload as a verified backup.
        val remote=SafeHttp.request("https://www.googleapis.com/drive/v3/files/$id?alt=media",token=token,maxBytes=128*1024*1024+52)
        require(java.security.MessageDigest.isEqual(java.security.MessageDigest.getInstance("SHA-256").digest(bytes),java.security.MessageDigest.getInstance("SHA-256").digest(remote))) { "Uploaded backup verification failed" }
        repo.setting("backupLastSuccess",Instant.now().toString());id
    }
    suspend fun list(token:String):List<DriveCopy> = withContext(Dispatchers.IO) {
        val q=java.net.URLEncoder.encode("trashed = false and appProperties has { key='app' and value='saldovault' }","UTF-8")
        val result=mutableListOf<DriveCopy>();var page:String?=null
        do {
            val suffix=page?.let { "&pageToken="+java.net.URLEncoder.encode(it,"UTF-8") }.orEmpty()
            val response=JSONObject(String(SafeHttp.request("https://www.googleapis.com/drive/v3/files?q=$q&fields=nextPageToken,files(id,name,createdTime,appProperties)&orderBy=createdTime%20desc&pageSize=100$suffix",token=token)))
            result+=response.getJSONArray("files").objects().map { DriveCopy(it.getString("id"),it.getString("name"),it.getString("createdTime"),it.optJSONObject("appProperties")?.optString("verified")=="true") }
            require(result.size<=10000) { "Too many Drive copies to list safely" };page=response.optional("nextPageToken")
        }while(page!=null)
        result
    }
    suspend fun retain(token:String,newId:String) {
        val settings=repo.metadata(listOf("setting"));if(settings.setting("backupRetention","false")!="true")return
        val copies=list(token);require(copies.any { it.id==newId&&it.verified }) { "New verified copy is missing; older copies preserved" }
        val policy=com.saldovault.core.RetentionPolicy(settings.setting("backupDaily","7").toInt(),settings.setting("backupWeekly","4").toInt(),settings.setting("backupMonthly","12").toInt(),settings.setting("backupMaxAge","0").toInt())
        val remove=com.saldovault.core.BackupRetention.deletions(copies.map { com.saldovault.core.RetentionCopy(it.id,Instant.parse(it.createdAt),it.verified) },policy,Instant.now())-newId
        remove.forEach { id->require(Regex("[A-Za-z0-9_-]+").matches(id));SafeHttp.request("https://www.googleapis.com/drive/v3/files/$id","DELETE",token) }
    }

    suspend fun download(token:String,id:String)=withContext(Dispatchers.IO) { require(Regex("[A-Za-z0-9_-]+").matches(id));SafeHttp.request("https://www.googleapis.com/drive/v3/files/$id?alt=media",token=token,maxBytes=128*1024*1024+52) }
}
object BackupSchedule {
    fun next(after:Instant,zone:ZoneId,time:LocalTime,unit:String,every:Int,weekday:DayOfWeek=DayOfWeek.MONDAY,day:Int=1):Instant {
        return BackupCadence.initial(after,zone,time,unit,every,weekday,day)
    }

    fun enqueue(context:Context,next:Instant,wifi:Boolean,replace:Boolean=true,generation:String="") {
        WorkManager.getInstance(context).enqueueUniqueWork("drive-backup",if(replace)ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE,OneTimeWorkRequestBuilder<BackupWorker>().setInputData(workDataOf("scheduledAt" to next.toEpochMilli(),"generation" to generation)).setInitialDelay(maxOf(0,Duration.between(Instant.now(),next).toMillis()),TimeUnit.MILLISECONDS).setConstraints(Constraints.Builder().setRequiredNetworkType(if(wifi)NetworkType.UNMETERED else NetworkType.CONNECTED).build()).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.MINUTES).build())
    }
}
class BackupWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
    override suspend fun doWork():Result=withContext(Dispatchers.IO) {
        val repo=(applicationContext as VaultApp).repository;val s=repo.snapshot()
        if(s.setting("backupEnabled","false")!="true"||inputData.getString("generation").orEmpty()!=s.setting("backupGeneration",""))return@withContext Result.success()
        fun scheduleNext() {
            val scheduled=Instant.ofEpochMilli(inputData.getLong("scheduledAt",System.currentTimeMillis()))
            val next=BackupCadence.following(scheduled,Instant.now(),ZoneId.of("Africa/Cairo"),LocalTime.parse(s.setting("backupTime","02:00")),s.setting("backupUnit","daily"),s.setting("backupEvery","1").toInt(),s.setting("backupDay","1").toInt())
            BackupSchedule.enqueue(applicationContext,next,s.setting("backupWifi","true")=="true",replace=false,generation=s.setting("backupGeneration",""))
        }
        val password=DeviceSecrets(applicationContext).recoverySecret()
        try {
            requireNotNull(password){"Recovery secret is missing"}
            val auth=Identity.getAuthorizationClient(applicationContext).authorize(DriveAccess.request()).await()
            if(auth.hasResolution()||auth.accessToken==null){
                repo.setting("backupLastError","Reconnect Google Drive in Backup & restore")
                VaultJobs.notice(applicationContext,"backup-auth","Backup needs attention","Open SaldoVault to reconnect Google Drive")
                scheduleNext();return@withContext Result.success()
            }
            val id=DriveFiles(applicationContext,repo).upload(auth.accessToken!!,password)
            try { DriveBackup(repo).retain(auth.accessToken!!,id);repo.setting("backupRetentionError","") }
            catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:Exception){repo.setting("backupRetentionError",e.message?:"Older copies were preserved") }
            repo.setting("backupLastError","");scheduleNext();Result.success()
        }catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(e:Exception) {
            repo.setting("backupLastError",e.message?:"The latest copy was not verified")
            if(runAttemptCount<5)Result.retry()else {
                VaultJobs.notice(applicationContext,"backup-failed","Backup needs attention","The latest copy was not verified. Open SaldoVault to retry.")
                scheduleNext();Result.success()
            }
        }finally { password?.fill('\u0000') }
    }
}
