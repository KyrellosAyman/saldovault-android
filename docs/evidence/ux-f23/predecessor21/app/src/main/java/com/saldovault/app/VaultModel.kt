package com.saldovault.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import java.util.concurrent.atomic.AtomicInteger

enum class BackupRun { IDLE, RUNNING, STOPPING }

class VaultModel(application:Application):AndroidViewModel(application) {
    val diaryEdits=androidx.compose.runtime.mutableStateMapOf<String,String>()
    val repo=(application as VaultApp).repository
    val state=repo.state.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),null)
    private val _message=MutableStateFlow<String?>(null);val message=_message.asStateFlow()
    private val _busy=MutableStateFlow(false);val busy=_busy.asStateFlow()
    private val active=AtomicInteger()
    private var backupJob:Job?=null
    private val _backupRun=MutableStateFlow(BackupRun.IDLE);val backupRun=_backupRun.asStateFlow()
    private val _backupStopped=MutableStateFlow(false);val backupStopped=_backupStopped.asStateFlow()
    private val _pendingBackup=MutableStateFlow<PendingDriveBackup?>(null);val pendingBackup=_pendingBackup.asStateFlow()
    fun reviewBackup(pending:PendingDriveBackup?) { viewModelScope.launch(Dispatchers.Main.immediate) { _pendingBackup.value=pending } }
    fun report(message:String){viewModelScope.launch(Dispatchers.Main.immediate) { _message.value=message } }
    fun report(english:String,arabic:String)=report(if(state.value?.setting("language","en")=="ar")arabic else english)
    fun execute(onSuccess:(()->Unit)?=null,onFailure:((Exception)->Unit)?=null,failureMessage:((Exception,Boolean)->String)?=null,reportFailure:()->Boolean={true},task:suspend ()->Unit):Job = viewModelScope.launch {
        active.incrementAndGet();_busy.value=true
        try { withContext(Dispatchers.IO){task()};onSuccess?.invoke() } catch(e:CancellationException){throw e} catch(e:Exception) { val ar=state.value?.setting("language","en")=="ar";if(reportFailure())_message.value=failureMessage?.invoke(e,ar)?:when(e){is BackupUnlockFailure->backupUnlockMessage(ar);is DriveConnectionRequired->driveConnectionMessage(ar);is DriveAccountChanged->driveAccountChangedMessage(ar);is BackupPrivacyChanged->if(ar)"تغيرت البيانات أو خيارات النسخ. راجع النسخة قبل المحاولة مجدداً."else"Records or backup choices changed. Review the backup before trying again.";is PendingDriveBackupChanged->if(ar)"تغيرت النسخة غير المكتملة أو حساب جوجل. اضغط نسخ الآن لمراجعتها مجدداً."else"The unfinished copy or Google account changed. Tap Back up now to review it again.";else->operationFailureMessage(e.message,ar)};onFailure?.invoke(e) } finally { _busy.value=active.decrementAndGet()>0 }
    }
    @androidx.annotation.MainThread fun startBackup(task:suspend ()->Unit) {
        if(backupJob?.isCompleted==false)return
        clearMessage()
        _backupStopped.value=false
        _backupRun.value=BackupRun.RUNNING
        val job=execute(task=task);backupJob=job
        job.invokeOnCompletion { cause->viewModelScope.launch(Dispatchers.Main.immediate) { if(backupJob===job) {
            if(cause is CancellationException&&_backupRun.value==BackupRun.STOPPING)_backupStopped.value=true
            _backupRun.value=BackupRun.IDLE
        } } }
    }
    @androidx.annotation.MainThread fun cancelBackup() {
        val job=backupJob?:return
        if(!job.isCompleted){_backupRun.value=BackupRun.STOPPING;job.cancel()}
    }
    fun clearMessage(){_message.value=null}
    fun setting(id:String,value:String) { execute { repo.setting(id,value) } }
}
