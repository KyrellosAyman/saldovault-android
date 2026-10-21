package com.saldovault.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.room.withTransaction
import com.saldovault.app.data.VaultState
import com.saldovault.core.RetentionPolicy

@Composable internal fun RetentionControls(s:VaultState,model:VaultModel) {
    var enabled by rememberSaveable { mutableStateOf(s.setting("backupRetention","false")=="true") }
    var daily by rememberSaveable { mutableStateOf(s.setting("backupDaily","7")) };var weekly by rememberSaveable { mutableStateOf(s.setting("backupWeekly","4")) };var monthly by rememberSaveable { mutableStateOf(s.setting("backupMonthly","12")) };var age by rememberSaveable { mutableStateOf(s.setting("backupMaxAge","0")) }
    SurfaceCard {
        Row { Checkbox(checked=enabled,onCheckedChange={enabled=it});Text(tr("Manage older Drive copies","إدارة نسخ Drive القديمة"),modifier=Modifier.weight(1f)) }
        if(enabled) {
            Field(tr("Daily copies to keep","عدد النسخ اليومية"),daily,{daily=it},numeric=true);Field(tr("Weekly copies to keep","عدد النسخ الأسبوعية"),weekly,{weekly=it},numeric=true);Field(tr("Monthly copies to keep","عدد النسخ الشهرية"),monthly,{monthly=it},numeric=true);Field(tr("Maximum age · days · 0 means no age limit","الحد الأقصى للعمر · أيام · صفر دون حد"),age,{age=it},numeric=true)
        }
        Caption(tr("Removes older app-created verified backups only after a new upload is verified. Keeps the newest verified copy. One copy may satisfy several calendar tiers. Unknown copies stay untouched.","تُحذف نسخ التطبيق القديمة التي تم التحقق منها فقط بعد التحقق من رفع نسخة جديدة. تُحفظ أحدث نسخة موثقة. قد تحقق نسخة واحدة عدة فترات تقويمية. النسخ غير المعروفة تبقى محفوظة."))
        OutlinedButton(onClick={model.execute { RetentionPolicy(daily.toInt(),weekly.toInt(),monthly.toInt(),age.toInt());model.repo.db.withTransaction { model.repo.setting("backupDaily",daily);model.repo.setting("backupWeekly",weekly);model.repo.setting("backupMonthly",monthly);model.repo.setting("backupMaxAge",age);model.repo.setting("backupRetention",enabled.toString()) } }}){Text(tr("Save retention policy","حفظ سياسة الاحتفاظ"))}
    }
}
