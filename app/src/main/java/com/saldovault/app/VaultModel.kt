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
import java.util.concurrent.atomic.AtomicInteger

class VaultModel(application:Application):AndroidViewModel(application) {
    val diaryEdits=androidx.compose.runtime.mutableStateMapOf<String,String>()
    val repo=(application as VaultApp).repository
    val state=repo.state.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),null)
    private val _message=MutableStateFlow<String?>(null);val message=_message.asStateFlow()
    private val _busy=MutableStateFlow(false);val busy=_busy.asStateFlow()
    private val active=AtomicInteger()
    fun report(message:String){_message.value=message}
    fun execute(onSuccess:(()->Unit)?=null,onFailure:((Exception)->Unit)?=null,failureMessage:((Exception)->String)?=null,task:suspend ()->Unit) { viewModelScope.launch(Dispatchers.IO) {
        active.incrementAndGet();_busy.value=true
        try { task();if(onSuccess!=null)withContext(Dispatchers.Main){onSuccess()} } catch(e:CancellationException){throw e} catch(e:Exception) { _message.value=failureMessage?.invoke(e)?:if(e is BackupUnlockFailure)backupUnlockMessage(state.value?.setting("language","en")=="ar")else operationFailureMessage(e.message,state.value?.setting("language","en")=="ar");if(onFailure!=null)withContext(Dispatchers.Main){onFailure(e)} } finally { _busy.value=active.decrementAndGet()>0 }
    } }
    fun clearMessage(){_message.value=null}
    fun setting(id:String,value:String)=execute { repo.setting(id,value) }
}
