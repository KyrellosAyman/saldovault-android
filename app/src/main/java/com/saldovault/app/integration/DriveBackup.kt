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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.*
import java.util.UUID
import java.util.concurrent.TimeUnit

object DriveAccess {
    const val scope="https://www.googleapis.com/auth/drive.file"
    fun request(account:android.accounts.Account?=null)=AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(scope))).apply { if(account!=null)setAccount(account) }.build()
    fun savedAccount(context:Context):android.accounts.Account?=context.getSharedPreferences("drive-connection",Context.MODE_PRIVATE).getString("account",null)?.let { android.accounts.Account(it,"com.google") }
    fun rememberAccount(context:Context,account:android.accounts.Account) { context.getSharedPreferences("drive-connection",Context.MODE_PRIVATE).edit().putString("account",account.name).apply() }
}
internal suspend fun VaultRepository.guardBackupSchedule(generation:String?) {
    kotlinx.coroutines.currentCoroutineContext().ensureActive()
    if(generation!=null) {
        val settings=metadata(listOf("setting"))
        if(settings.setting("backupEnabled","false")!="true"||settings.setting("backupGeneration","")!=generation)throw kotlinx.coroutines.CancellationException("Backup schedule was disabled or replaced")
    }
}
data class BackupPrivacy(val epoch:String,val audio:Boolean,val driveAccount:String?=null)
class BackupPrivacyChanged:IllegalArgumentException("Backup choices or local records changed")
class DriveAccountChanged:IllegalArgumentException("Google account changed. Reconnect Google Drive.")
class DriveConnectionRequired:IllegalStateException("Connect Google Drive first")
private class BackupSecretUnavailable:IllegalStateException("Recovery secret is unavailable")
internal const val BACKUP_SECRET_UNAVAILABLE="backup-secret-unavailable"
internal const val BACKUP_SCHEDULE_INTERRUPTED="backup-schedule-interrupted"
internal fun driveConnectionMessage(arabic:Boolean)=if(arabic)"اربط Google Drive أولاً لاستخدام النسخ السحابية."else"Connect Google Drive before using cloud backups."
internal fun driveAccountChangedMessage(arabic:Boolean)=if(arabic)"تغير حساب جوجل. اضغط ربط لمراجعة نسخ هذا الحساب."else"Google account changed. Tap Connect to review this account's backups."
internal fun restoreCompleteMessage(arabic:Boolean)=if(arabic)"تمت الاستعادة. أعد ربط Drive وفعّل النسخ المجدول وقفل التطبيق على هذا الهاتف."else"Restore complete. Reconnect Drive and re-enable scheduled backup and app lock on this phone."
internal fun driveBindingAccount(payload:String?):String? {
    if(payload==null)return null
    try {
        require(payload.length<=256);val j=JSONObject(payload);val account=j.getString("account");val revision=j.getString("revision")
        require(Regex("[a-f0-9]{64}").matches(account)&&UUID.fromString(revision).toString()==revision);return account
    }catch(e:Exception){throw DriveAccountChanged()}
}
internal fun BackupPrivacy.requireDriveConnection() { if(driveBindingAccount(driveAccount)==null)throw DriveConnectionRequired() }
internal fun BackupPrivacy.guardDriveAccount(account:String) {
    // shortcut: C3b must enforce explicit Connect for legacy operations without a binding.
    if(driveAccount!=null&&driveBindingAccount(driveAccount)!=account)throw DriveAccountChanged()
}
suspend fun VaultRepository.backupPrivacy():BackupPrivacy=db.withTransaction {
    BackupPrivacy(restoreEpoch(),metadata(listOf("setting")).setting("backupAudio","false")=="true",dao.document("device:driveAccount")?.payload)
}
internal suspend fun VaultRepository.guardBackupPrivacy(expected:BackupPrivacy) {
    kotlinx.coroutines.currentCoroutineContext().ensureActive()
    val current=backupPrivacy()
    if(current.driveAccount!=expected.driveAccount)throw DriveAccountChanged()
    if(current!=expected)throw BackupPrivacyChanged()
}
data class DriveCopy(val id:String,val name:String,val createdAt:String,val verified:Boolean=false,val snapshotAt:String?=null,val accountProtected:Boolean=false)
data class ReviewedDriveCopy(val backup:DriveCopy,val privacy:BackupPrivacy)
class DriveBackup(private val repo:VaultRepository,private val transport:DriveJsonTransport=nativeDriveTransport) {
    suspend fun encrypted(password:CharArray)=withContext(Dispatchers.IO) { var plain:ByteArray?=null;try { plain=repo.exportJson();BackupCrypto.encrypt(plain,password) }finally{plain?.fill(0);password.fill('\u0000')} }
    suspend fun restore(bytes:ByteArray,password:CharArray,expectedFingerprint:String?=null,privacy:BackupPrivacy?=null) {
        var decoded:ByteArray?=null
        try { withContext(Dispatchers.IO) {
            val expected=expectedFingerprint?:repo.fingerprint()
            val payload=BackupCrypto.decrypt(bytes,password).also { decoded=it }
            repo.db.withTransaction {
            if(privacy!=null)repo.guardBackupPrivacy(privacy)
            repo.restoreJson(payload,expected)
            // A new phone must explicitly reconnect Drive and establish its own local lock.
            repo.setting("backupEnabled","false");repo.setting("driveConnected","false");repo.setting("appLock","false")
            repo.setting("backupLastError",restoreCompleteMessage(repo.metadata(listOf("setting")).setting("language","en")=="ar"))
            }
        } }finally { decoded?.fill(0);password.fill('\u0000') }
    }
    suspend fun upload(token:String,password:CharArray):String=withContext(Dispatchers.IO) {
        val bytes=encrypted(password);val boundary="saldovault-"+UUID.randomUUID().toString()
        val folder=DriveFolder().ensure(token)
        val metadata=JSONObject().put("parents",org.json.JSONArray().put(folder)).put("name","SaldoVault-${Instant.now()}.svbackup").put("mimeType","application/octet-stream").put("appProperties",JSONObject().put("app","saldovault").put("format","1"))
        val head=("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadata\r\n--$boundary\r\nContent-Type: application/octet-stream\r\n\r\n").toByteArray()
        val body=head+bytes+"\r\n--$boundary--\r\n".toByteArray()
        val id=JSONObject(String(SafeHttp.request("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id","POST",token,"multipart/related; boundary=$boundary",body))).getString("id")
        // Verify bytes returned by Drive before recording the upload as a verified backup.
        val remote=SafeHttp.request("https://www.googleapis.com/drive/v3/files/$id?alt=media",token=token,maxBytes=128*1024*1024+52)
        require(java.security.MessageDigest.isEqual(java.security.MessageDigest.getInstance("SHA-256").digest(bytes),java.security.MessageDigest.getInstance("SHA-256").digest(remote))) { "Uploaded backup verification failed" }
        val mark=JSONObject().put("appProperties",JSONObject().put("app","saldovault").put("format","1").put("verified","true")).toString().toByteArray()
        SafeHttp.request("https://www.googleapis.com/drive/v3/files/$id","PATCH",token,"application/json",mark)
        repo.setting("backupLastSuccess",Instant.now().toString());id
    }
    suspend fun list(token:String,folderOnly:Boolean=false,privacy:BackupPrivacy?=null):List<DriveCopy> = withContext(Dispatchers.IO) {
        val expected=privacy?:repo.backupPrivacy()
        suspend fun guard() { repo.guardBackupPrivacy(expected) }
        guard()
        val folder=if(folderOnly)DriveFolder(transport).find(token,::guard)?:return@withContext emptyList()else null
        val parent=folder?.let { " and '$it' in parents" }.orEmpty()
        val q=java.net.URLEncoder.encode("trashed = false and mimeType != '${DriveFolder.mime}' and appProperties has { key='app' and value='saldovault' }"+parent,"UTF-8")
        val result=mutableListOf<DriveCopy>();var page:String?=null
        do {
            val suffix=page?.let { "&pageToken="+java.net.URLEncoder.encode(it,"UTF-8") }.orEmpty()
            guard()
            val response=JSONObject(String(transport.request("https://www.googleapis.com/drive/v3/files?q=$q&fields=nextPageToken,files(id,name,mimeType,createdTime,appProperties)&orderBy=createdTime%20desc&pageSize=100$suffix","GET",token,null)))
            guard()
            result+=response.getJSONArray("files").objects().map {
                val props=it.optJSONObject("appProperties")
                DriveCopy(it.getString("id"),it.getString("name"),it.getString("createdTime"),it.optString("mimeType")=="application/octet-stream"&&it.getString("name").endsWith(".svbackup")&&props?.let { p->p.optString("verified")=="true"&&p.optString("format") in setOf("1","2","3") }==true,props?.let { p->if(p.has("snapshotAt"))p.optString("snapshotAt")else null },props?.optString("format")=="3")
            }
            require(result.size<=10000) { "Too many Drive copies to list safely" };page=response.optional("nextPageToken")
        }while(page!=null)
        guard();result
    }
    suspend fun retain(token:String,newId:String,generation:String?=null,privacy:BackupPrivacy?=null) {
        val expected=privacy?:repo.backupPrivacy()
        suspend fun guard() { repo.guardBackupSchedule(generation);repo.guardBackupPrivacy(expected) }
        guard()
        val copies=list(token,folderOnly=true,privacy=expected)
        guard()
        // Resumed uploads keep their original snapshot age; malformed supplied dates abort all pruning.
        val remove=com.saldovault.core.LatestBackupRetention.deletions(copies.map { com.saldovault.core.RetentionCopy(it.id,Instant.parse(it.snapshotAt?:it.createdAt),it.verified) },newId)
        // Validate the entire deletion plan before making the first remote mutation.
        require(remove.all { Regex("[A-Za-z0-9_-]+").matches(it) }){"Invalid backup ID; existing copies preserved"}
        remove.forEach { id->guard();transport.request("https://www.googleapis.com/drive/v3/files/$id","DELETE",token,null) }
        guard()
    }

    suspend fun download(token:String,id:String)=withContext(Dispatchers.IO) { require(Regex("[A-Za-z0-9_-]+").matches(id));SafeHttp.request("https://www.googleapis.com/drive/v3/files/$id?alt=media",token=token,maxBytes=128*1024*1024+52) }
}
object BackupSchedule {
    // shortcut: in-process ordering only; add durable reconciliation for JOB-01.
    private val changes=Mutex()
    suspend fun selectDriveAccount(context:Context,repo:VaultRepository,account:String,expected:BackupPrivacy):BackupPrivacy=changes.withLock {
        require(Regex("[a-f0-9]{64}").matches(account))
        val (privacy,changed)=repo.db.withTransaction {
            repo.guardBackupPrivacy(expected)
            val changed=runCatching { driveBindingAccount(expected.driveAccount) }.getOrNull()!=account
            if(changed) {
                val payload=JSONObject().put("account",account).put("revision",UUID.randomUUID().toString()).toString()
                repo.dao.document(DocumentRow("device:driveAccount","device",payload))
                repo.setting("backupGeneration",UUID.randomUUID().toString());repo.setting("backupEnabled","false");repo.setting("driveConnected","false")
            }
            repo.backupPrivacy() to changed
        }
        if(changed)WorkManager.getInstance(context).cancelUniqueWork("drive-backup").await()
        repo.guardBackupPrivacy(privacy);privacy
    }
    suspend fun reconcile(context:Context,repo:VaultRepository)=changes.withLock {
        val privacy=repo.backupPrivacy();val settings=repo.metadata(listOf("setting"))
        val generation=settings.setting("backupGeneration","");val enabled=settings.setting("backupEnabled","false")=="true"
        val work=WorkManager.getInstance(context)
        val active=work.getWorkInfosForUniqueWorkFlow("drive-backup").first().filter { !it.state.isFinished }
        if(enabled&&generation.isNotBlank()&&active.any { info->info.tags.any { it=="drive-start:$generation"||it.startsWith("drive-following:$generation:") } })return@withLock
        if(!enabled&&active.isEmpty())return@withLock
        val owns=repo.db.withTransaction {
            repo.guardBackupPrivacy(privacy)
            val current=repo.metadata(listOf("setting"))
            if(current.setting("backupGeneration","")!=generation||current.setting("backupEnabled","false")!=settings.setting("backupEnabled","false"))false
            else {
                if(enabled) {
                    repo.setting("backupGeneration",UUID.randomUUID().toString());repo.setting("backupEnabled","false")
                    repo.setting("backupLastError",BACKUP_SCHEDULE_INTERRUPTED)
                }
                true
            }
        }
        if(owns)work.cancelUniqueWork("drive-backup").await()
    }
    suspend fun disable(context:Context,repo:VaultRepository) {
        changes.withLock {
            repo.db.withTransaction { repo.setting("backupGeneration",UUID.randomUUID().toString());repo.setting("backupEnabled","false") }
            WorkManager.getInstance(context).cancelUniqueWork("drive-backup").await()
        }
    }
    suspend fun enable(context:Context,repo:VaultRepository,time:String,unit:String,every:Int,weekday:Int,day:Int,wifi:Boolean,password:CharArray,privacy:BackupPrivacy?=null) {
        try {
            require(password.isEmpty()||password.size>=12)
            changes.withLock {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val generation=UUID.randomUUID().toString()
                try {
                    // Room may commit before a cancelled caller resumes.
                    val next=repo.db.withTransaction {
                        if(privacy!=null) { privacy.requireDriveConnection();repo.guardBackupPrivacy(privacy) }
                        val settings=repo.metadata(listOf("setting"))
                        val zone=if(settings.setting("backupEnabled","false")=="true")ZoneId.of(settings.setting("backupZone","Africa/Cairo"))else settings.homeZone()
                        val next=try { BackupCadence.initial(Instant.now(),zone,LocalTime.parse(time),unit,every,DayOfWeek.of(weekday),day) }
                        catch(e:DateTimeException){throw IllegalArgumentException("Invalid backup schedule",e)}
                        repo.setting("backupAccountOnly",password.isEmpty().toString());repo.setting("backupGeneration",generation);repo.setting("backupZone",zone.id);repo.setting("backupUnit",unit);repo.setting("backupEvery",every.toString());repo.setting("backupDay",day.toString());repo.setting("backupWeekday",weekday.toString());repo.setting("backupTime",time);repo.setting("backupWifi",wifi.toString());repo.setting("backupEnabled","true")
                        next
                    }
                    if(password.isNotEmpty())DeviceSecrets(context.applicationContext).rememberRecoverySecret(password)
                    enqueue(context,next,wifi,replace=true,generation=generation,tag="drive-start:$generation")
                }catch(e:Exception) {
                    withContext(NonCancellable) {
                        val ownsAttempt=try { repo.db.withTransaction {
                            if(repo.metadata(listOf("setting")).setting("backupGeneration","")==generation){repo.setting("backupEnabled","false");true}else false
                        } }catch(cleanup:Exception){e.addSuppressed(cleanup);false}
                        if(ownsAttempt)try { WorkManager.getInstance(context).cancelUniqueWork("drive-backup").await() }catch(cleanup:Exception){e.addSuppressed(cleanup)}
                    }
                    throw e
                }
            }
        }finally { password.fill('\u0000') }
    }
    suspend fun following(context:Context,repo:VaultRepository,generation:String,scheduled:Instant)=changes.withLock {
        repo.guardBackupSchedule(generation)
        val s=repo.metadata(listOf("setting"))
        val next=BackupCadence.following(scheduled,Instant.now(),ZoneId.of(s.setting("backupZone","Africa/Cairo")), LocalTime.parse(s.setting("backupTime","02:00")),s.setting("backupUnit","daily"),s.setting("backupEvery","1").toInt(),s.setting("backupDay","1").toInt())
        enqueue(context,next,s.setting("backupWifi","true")=="true",replace=false,generation=generation,tag="drive-following:$generation:${scheduled.toEpochMilli()}")
    }
    private suspend fun enqueue(context:Context,next:Instant,wifi:Boolean,replace:Boolean,generation:String,tag:String) {
        val work=WorkManager.getInstance(context)
        // shortcut: retained WorkManager rows are the receipt, reconcile pruned work in JOB-01B.
        if(!replace&&work.getWorkInfosByTagFlow(tag).first().isNotEmpty())return
        work.enqueueUniqueWork("drive-backup",if(replace)ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE,OneTimeWorkRequestBuilder<BackupWorker>().addTag(tag).setInputData(workDataOf("scheduledAt" to next.toEpochMilli(),"generation" to generation)).setInitialDelay(maxOf(0,Duration.between(Instant.now(),next).toMillis()),TimeUnit.MILLISECONDS).setConstraints(Constraints.Builder().setRequiredNetworkType(if(wifi)NetworkType.UNMETERED else NetworkType.CONNECTED).build()).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.MINUTES).build()).await()
    }
}
open class BackupWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
    protected open suspend fun accessToken():String? {
        val auth=Identity.getAuthorizationClient(applicationContext).authorize(DriveAccess.request(DriveAccess.savedAccount(applicationContext))).await()
        return auth.accessToken.takeUnless { auth.hasResolution() }
    }
    override suspend fun doWork():Result=withContext(Dispatchers.IO) {
        val repo=(applicationContext as VaultApp).repository;val s=repo.metadata(listOf("setting"));val generation=inputData.getString("generation").orEmpty()
        if(s.setting("backupEnabled","false")!="true"||generation!=s.setting("backupGeneration",""))return@withContext Result.success()
        suspend fun scheduleNext() {
            val scheduled=Instant.ofEpochMilli(inputData.getLong("scheduledAt",System.currentTimeMillis()))
            BackupSchedule.following(applicationContext,repo,generation,scheduled)
        }
        val privacy=repo.backupPrivacy();var password:CharArray?=null
        suspend fun guard() { repo.guardBackupSchedule(generation);repo.guardBackupPrivacy(privacy) }
        try { try {
            privacy.requireDriveConnection()
            val accountOnly=s.setting("backupAccountOnly","false")=="true"
            val backupSecret=try { if(accountOnly)CharArray(0)else requireNotNull(DeviceSecrets(applicationContext).recoverySecret()) }
            catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(_:Exception){throw BackupSecretUnavailable()}
            password=backupSecret
            guard()
            val token=accessToken()
            guard()
            if(token==null){
                repo.db.withTransaction { guard();repo.setting("backupLastError","Reconnect Google Drive in Backup & restore") }
                guard()
                VaultJobs.notice(applicationContext,"backup-auth","Backup needs attention","Open SaldoVault to reconnect Google Drive")
                scheduleNext();return@withContext Result.success()
            }
            val id=if(accountOnly)DriveFiles(applicationContext,repo).uploadAccount(token,generation=generation,privacy=privacy)else DriveFiles(applicationContext,repo).upload(token,backupSecret,generation=generation,privacy=privacy)
            try { if(!accountOnly)DriveBackup(repo).retain(token,id,generation=generation,privacy=privacy);repo.db.withTransaction { guard();repo.setting("backupRetentionError","") } }
            catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:BackupPrivacyChanged){throw e}
            catch(e:Exception){repo.db.withTransaction { guard();repo.setting("backupRetentionError",e.message?:"Older copies were preserved") } }
            repo.db.withTransaction { guard();repo.setting("backupLastError","") };scheduleNext();Result.success()
        }catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(e:BackupPrivacyChanged){throw e}
        catch(e:Exception) {
            if(e is DriveConnectionRequired||e is DriveAccountChanged)throw e
            if(e is BackupSecretUnavailable) {
                repo.db.withTransaction {
                    guard()
                    repo.setting("backupGeneration",UUID.randomUUID().toString());repo.setting("backupEnabled","false")
                    repo.setting("backupLastError",BACKUP_SECRET_UNAVAILABLE)
                }
                return@withContext Result.success()
            }
            repo.db.withTransaction { guard();repo.setting("backupLastError",e.message?:"The latest copy was not verified") }
            if(runAttemptCount<5)Result.retry()else {
                guard()
                VaultJobs.notice(applicationContext,"backup-failed","Backup needs attention","The latest copy was not verified. Open SaldoVault to retry.")
                scheduleNext();Result.success()
            }
        } }catch(e:Exception) {
            when(e) {
                is BackupPrivacyChanged->{repo.guardBackupSchedule(generation);if(repo.restoreEpoch()==privacy.epoch)scheduleNext()}
                is DriveConnectionRequired,is DriveAccountChanged->repo.db.withTransaction {
                    guard()
                    repo.setting("backupGeneration",UUID.randomUUID().toString());repo.setting("backupEnabled","false");repo.setting("driveConnected","false")
                    val ar=s.setting("language","en")=="ar"
                    repo.setting("backupLastError",if(e is DriveConnectionRequired)driveConnectionMessage(ar)else driveAccountChangedMessage(ar))
                }
                else->throw e
            }
            Result.success()
        }finally { password?.fill('\u0000') }
    }
}
