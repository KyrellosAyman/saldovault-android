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
import java.time.Instant
import java.util.concurrent.TimeUnit

object VaultJobs {
    fun install(context:Context) {
        val work=WorkManager.getInstance(context)
        work.enqueueUniquePeriodicWork("fx-refresh",ExistingPeriodicWorkPolicy.KEEP,PeriodicWorkRequestBuilder<FxWorker>(12,TimeUnit.HOURS).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.MINUTES).build())
        work.enqueueUniquePeriodicWork("gold-refresh",ExistingPeriodicWorkPolicy.KEEP,PeriodicWorkRequestBuilder<GoldWorker>(1,TimeUnit.HOURS).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
        work.enqueueUniquePeriodicWork("financial-due-check",ExistingPeriodicWorkPolicy.KEEP,PeriodicWorkRequestBuilder<DueWorker>(1,TimeUnit.HOURS).build())
        work.enqueueUniqueWork("fx-startup",ExistingWorkPolicy.KEEP,OneTimeWorkRequestBuilder<FxWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.MINUTES).build())
    }
    fun refreshNow(context:Context) { WorkManager.getInstance(context).enqueueUniqueWork("gold-foreground",ExistingWorkPolicy.KEEP,OneTimeWorkRequestBuilder<GoldWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()); WorkManager.getInstance(context).enqueueUniqueWork("fx-foreground",ExistingWorkPolicy.KEEP,OneTimeWorkRequestBuilder<FxWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.MINUTES).build()) }
    fun recheckDue(context:Context) { WorkManager.getInstance(context).enqueueUniqueWork("financial-due-refresh",ExistingWorkPolicy.REPLACE,OneTimeWorkRequestBuilder<DueWorker>().build()) }
    suspend fun notice(context:Context,key:String,title:String,message:String,silentMigration:Boolean=false):Boolean {
        if(Build.VERSION.SDK_INT>=33&&context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return false
        val ar=(context.applicationContext as VaultApp).repository.metadata(listOf("setting")).setting("language","en")=="ar"
        updateNotificationChannelNames(context,ar)
        val manager=context.getSystemService(NotificationManager::class.java)
        if(!manager.areNotificationsEnabled()||manager.getNotificationChannel("finance")?.importance==NotificationManager.IMPORTANCE_NONE)return false
        val intent=PendingIntent.getActivity(context,0,Intent(context,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(key,0,NotificationCompat.Builder(context,"finance").setSmallIcon(com.saldovault.app.R.drawable.ic_vault).setContentTitle(financialNotificationText(title,ar)).setContentText(financialNotificationText(message,ar)).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(intent).setAutoCancel(true).setOnlyAlertOnce(true).setSilent(silentMigration).build())
        if(manager.activeNotifications.any { it.tag==null&&it.id==key.hashCode()&&it.notification.channelId=="finance" })manager.cancel(key.hashCode())
        return true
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
            val repo=(applicationContext as VaultApp).repository
            val now=Instant.now()
            val planning=PlanningService(repo)
            planning.sync(now)
            val retention=repo.dao.document("setting:audioRetentionDays")?.payload ?: "0"
            com.saldovault.app.speech.DiaryAudio.prune(applicationContext,repo,retention.toInt())
            planning.checkFunding(applicationContext,now)
            Result.success()
        } catch(e:CancellationException) { throw e }
        catch(e:Exception) { if(runAttemptCount<5)Result.retry()else Result.failure() }
    }
}


class GoldWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
    override suspend fun doWork():Result=try {
        refreshGold((applicationContext as VaultApp).repository);Result.success()
    }catch(e:Exception){if(e is CancellationException)throw e;if(runAttemptCount<3)Result.retry()else Result.failure()}
}
