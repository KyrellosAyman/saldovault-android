package com.saldovault.app

import android.app.Application
import androidx.room.withTransaction
import com.saldovault.app.data.*
import com.saldovault.app.integration.VaultJobs
import com.saldovault.app.integration.BackupSchedule
import com.saldovault.app.integration.PortableBackup
import kotlinx.coroutines.*

class VaultApp:Application() {
    val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    val database by lazy { VaultDatabase.open(this) }
    val repository by lazy { VaultRepository(database) {
        runCatching { VaultJobs.recheckDue(this) }.onFailure { android.util.Log.w("SaldoVault","Funding recheck deferred") }
    } }
    override fun onCreate() { super.onCreate()
        // Native speech runs in a private secondary process; do not open the wallet,
        // migrate data, run recovery, or install jobs in that process.
        if (Application.getProcessName() != packageName) return
        runCatching { com.saldovault.app.update.GithubUpdates.schedule(this) }.onFailure { android.util.Log.w("SaldoVault","Update check deferred") }
        // Capture before activities; delayed recovery must preserve newly created exports.
        val cache=runCatching { cacheDir.listFiles()?.mapNotNull { file->runCatching { file to android.system.Os.lstat(file.path) }.getOrNull() }?.toMap().orEmpty() }.getOrDefault(emptyMap())
        scope.launch {
        try {
            repository.seed()
        } catch(e:CancellationException) {
            throw e
        } catch(_:Exception) {
            android.util.Log.w("SaldoVault","Wallet initialization unavailable")
            return@launch
        }
        runCatching { PortableBackup(this@VaultApp,repository).recoverStaging(cache) }.onFailure {
            if(it is CancellationException)throw it
            android.util.Log.w("SaldoVault","Backup staging recovery deferred")
        }
        try { database.withTransaction {
            repository.dao.documentsOfKinds(listOf("voice")).forEach { row->
                val j=org.json.JSONObject(row.payload);val status=j.optString("status")
                if(status in listOf("recording","processing") && row.id != com.saldovault.app.speech.DiaryService.activeSessionId) {
                    if(status=="processing")j.put("processingError","Processing paused. Saved audio can be resumed.")
                    else {
                        if(!j.has("error"))j.put("error","Capture was interrupted. Saved audio can be resumed.")
                        val chunks = repository.dao.documentsByPrefix("voicechunk", "chunk:${row.id}:%")
                        val samples = chunks.sumOf { org.json.JSONObject(it.payload).optInt("newSamples",0).toLong() }
                        j.put("reviewAudio",j.optString("transcript").isBlank() && j.optInt("processedSamples")==0)
                            .put("durationSamples",samples.coerceIn(0L,com.saldovault.core.VoiceNoteLimit.maxSamples.toLong()))
                    }
                    repository.dao.document(row.copy(payload=j.put("status","interrupted").toString()))
                }
            }
        } } catch (e: CancellationException) { throw e }
          catch (_: Exception) { android.util.Log.w("SaldoVault","Voice recovery deferred") }
        runCatching { BackupSchedule.reconcile(this@VaultApp,repository) }.onFailure {
            if(it is CancellationException)throw it
            android.util.Log.w("SaldoVault","Backup schedule recovery deferred")
        }
        runCatching { VaultJobs.install(this@VaultApp) }.onFailure {
            if(it is CancellationException)throw it
            android.util.Log.w("SaldoVault","Job setup deferred")
        }
    } }
}
