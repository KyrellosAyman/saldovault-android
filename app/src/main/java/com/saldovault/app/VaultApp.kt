package com.saldovault.app

import android.app.Application
import androidx.room.withTransaction
import com.saldovault.app.data.*
import com.saldovault.app.integration.VaultJobs
import kotlinx.coroutines.*

class VaultApp:Application() {
    val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    val database by lazy { VaultDatabase.open(this) }
    val repository by lazy { VaultRepository(database) }
    override fun onCreate() { super.onCreate();scope.launch {
        repository.seed()
        database.withTransaction {
            repository.dao.documentsOfKinds(listOf("voice")).forEach { row->
                val j=org.json.JSONObject(row.payload);val status=j.optString("status")
                if(status in listOf("recording","processing")) {
                    if(status=="processing")j.put("processingError","Processing paused. Saved audio can be resumed.")
                    else if(!j.has("error"))j.put("error","Capture was interrupted. Saved audio can be resumed.")
                    repository.dao.document(row.copy(payload=j.put("status","interrupted").toString()))
                }
            }
        }
        VaultJobs.install(this@VaultApp)
    } }
}
