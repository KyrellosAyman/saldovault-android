package com.saldovault.app.integration

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.saldovault.app.*
import com.saldovault.app.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

object VaultJobs {
    fun install(context:Context) {
        val work=WorkManager.getInstance(context)
        work.enqueueUniquePeriodicWork("fx-refresh",ExistingPeriodicWorkPolicy.KEEP,PeriodicWorkRequestBuilder<FxWorker>(12,TimeUnit.HOURS).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.MINUTES).build())
        work.enqueueUniquePeriodicWork("financial-due-check",ExistingPeriodicWorkPolicy.KEEP,PeriodicWorkRequestBuilder<DueWorker>(1,TimeUnit.HOURS).build())
        work.enqueueUniqueWork("fx-startup",ExistingWorkPolicy.KEEP,OneTimeWorkRequestBuilder<FxWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.MINUTES).build())
    }
    fun refreshNow(context:Context) { WorkManager.getInstance(context).enqueueUniqueWork("fx-foreground",ExistingWorkPolicy.KEEP,OneTimeWorkRequestBuilder<FxWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.MINUTES).build()) }
    suspend fun notice(context:Context,key:String,title:String,message:String) {
        if(Build.VERSION.SDK_INT>=33&&context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return
        val ar=(context.applicationContext as VaultApp).repository.metadata(listOf("setting")).setting("language","en")=="ar"
        updateNotificationChannelNames(context,ar)
        val manager=context.getSystemService(NotificationManager::class.java)
        val intent=PendingIntent.getActivity(context,0,Intent(context,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(key.hashCode(),NotificationCompat.Builder(context,"finance").setSmallIcon(com.saldovault.app.R.drawable.ic_vault).setContentTitle(financialNotificationText(title,ar)).setContentText(financialNotificationText(message,ar)).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(intent).setAutoCancel(true).build())
    }
}
class FxWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
    override suspend fun doWork():Result=withContext(Dispatchers.IO) {
        try {
            refreshFx((applicationContext as VaultApp).repository)
            Result.success()
        }catch(e:Exception){if(e is CancellationException)throw e;if(runAttemptCount<5)Result.retry()else Result.failure()}
    }
}
class DueWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
    override suspend fun doWork():Result=withContext(Dispatchers.IO) {
        try {
            val repo=(applicationContext as VaultApp).repository;val now=Instant.now();PlanningService(repo).sync(now);val s=repo.snapshot()
            com.saldovault.app.speech.DiaryAudio.prune(applicationContext,repo,s.setting("audioRetentionDays","0").toInt())
            val items=s.docs("occurrence").sortedBy { JSONObject(it.payload).getLong("dueAt") }
            for(row in items) {
                val j=JSONObject(row.payload);val occurrence=PlanCodec.installment(row.id,j);if(occurrence.remaining()==0L)continue
                val rule=s.documents.firstOrNull { it.id==j.getString("rule") }?.let { JSONObject(it.payload) }?:continue
                if(!occurrence.warningDue(now,ZoneId.of(rule.getString("zone")),rule.getInt("lead").toLong()))continue
                val account=j.getString("account");val prior=items.filter { it.id!=row.id }.filter { val a=JSONObject(it.payload);a.getString("account")==account&&a.getLong("dueAt")<j.getLong("dueAt") }.sumOf { PlanCodec.installment(it.id,JSONObject(it.payload)).remaining() }
                val short=occurrence.shortfall(s.balance(account),prior)
                val stage=if(now>occurrence.dueAt)"overdue" else "warning"
                if(short>0||stage=="overdue") {
                    val key="notice:${row.id}:$stage";if(repo.dao.document(key)!=null)continue
                    val ar=s.setting("language","en")=="ar"
                    VaultJobs.notice(applicationContext,key,if(ar)"مراجعة قسط مستحق"else"Installment needs attention",if(ar)"افتح سالدوفولت لمراجعة الرصيد والسداد"else"Open SaldoVault to review funding and actual payment")
                    // Retain in-app visibility even when notification permission is denied.
                    repo.dao.document(DocumentRow(key,"notice",JSONObject().put("occurrence",row.id).put("stage",stage).put("shortfallMinor",short).toString()))
                }
            }
            Result.success()
        } catch(e:Exception) { if(runAttemptCount<5)Result.retry()else Result.failure() }
    }
}
