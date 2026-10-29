package com.saldovault.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.saldovault.app.integration.*

internal fun fxRefreshFailureMessage(error:Exception,arabic:Boolean,zone:java.time.ZoneId):String {
    val deadline=(error as? com.saldovault.app.integration.RemoteFailure)?.retryAt
    return if(deadline!=null)trDeviceMessage(arabic,"Rates are temporarily limited. Try after ${displayDateTime(deadline,zone,false)}. Your native balances and saved rates are unchanged.","تحديث الأسعار محدود مؤقتاً. حاول بعد ${displayDateTime(deadline,zone,true)}. أرصدتك الأصلية والأسعار المحفوظة لم تتغير.")
    else trDeviceMessage(arabic,"Could not refresh rates. Check your connection. Your native balances and saved rates are unchanged.","تعذر تحديث الأسعار. راجع الاتصال. أرصدتك الأصلية والأسعار المحفوظة لم تتغير.")
}

/** Saved diagnostics are not user notes: translate known statuses and hide provider details. */
internal fun backupStatusMessage(raw:String,arabic:Boolean,retention:Boolean=false):String {
    if(retention)return trDeviceMessage(arabic,"Backup cleanup could not finish. Review your saved copies before trying again.","تعذر إكمال تنظيف النسخ الاحتياطية. راجع النسخ المحفوظة قبل المحاولة مجدداً.")
    return when(raw) {
        BACKUP_SECRET_UNAVAILABLE->trDeviceMessage(arabic,"Scheduled backup is off. Enter your recovery secret and enable it again.","النسخ المجدول متوقف. اكتب سر الاستعادة وفعّله من جديد.")
        BACKUP_SCHEDULE_INTERRUPTED->trDeviceMessage(arabic,"Scheduled backup was interrupted. Review the schedule and enable it again.","توقف النسخ المجدول. راجع الجدول وفعّله من جديد.")
        restoreCompleteMessage(false),restoreCompleteMessage(true)->restoreCompleteMessage(arabic)
        "Reconnect Google Drive in Backup & restore"->trDeviceMessage(arabic,"Reconnect Google Drive in Backup & restore.","أعد ربط Google Drive من النسخ والاستعادة.")
        driveConnectionMessage(false),driveConnectionMessage(true)->driveConnectionMessage(arabic)
        driveAccountChangedMessage(false),driveAccountChangedMessage(true)->driveAccountChangedMessage(arabic)
        else->trDeviceMessage(arabic,"The latest backup could not be verified. Check your connection and try backing up again.","تعذر التحقق من أحدث نسخة. راجع الاتصال وحاول النسخ مجدداً.")
    }
}

internal fun financialNotificationText(raw:String,arabic:Boolean):String {
    val messages=listOf(
        "Backup needs attention" to "تحتاج النسخة الاحتياطية إلى مراجعة",
        "Open SaldoVault to reconnect Google Drive" to "افتح SaldoVault لإعادة ربط Google Drive",
        "The latest copy was not verified. Open SaldoVault to retry." to "لم يُتحقق من أحدث نسخة. افتح SaldoVault للمحاولة مجدداً.",
        "Installment needs attention" to "مراجعة قسط مستحق",
        "Open SaldoVault to review funding and actual payment" to "افتح سالدوفولت لمراجعة الرصيد والسداد"
    )
    return messages.firstOrNull { raw==it.first||raw==it.second }?.let { if(arabic)it.second else it.first }
        ?:trDeviceMessage(arabic,"Open SaldoVault to review this reminder.","افتح SaldoVault لمراجعة هذا التذكير.")
}

internal fun updateNotificationChannelNames(context:Context,arabic:Boolean) {
    val manager=context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel("finance",trDeviceMessage(arabic,"Financial reminders","التذكيرات المالية"),NotificationManager.IMPORTANCE_DEFAULT))
    manager.getNotificationChannel("voice")?.let { channel->
        channel.name=trDeviceMessage(arabic,"Voice diary","اليومية الصوتية")
        manager.createNotificationChannel(channel)
    }
}
