package com.saldovault.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal object AccessPlan {
    const val preferences="access-setup"
    const val version=1
    fun groups(api:Int)=listOf(listOf(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS),listOf(Manifest.permission.RECORD_AUDIO))+if(api>=33)listOf(listOf(Manifest.permission.POST_NOTIFICATIONS))else emptyList()
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun FirstRunSetup(activity:MainActivity) {
    if(activity.needsAccessSetup)ModalBottomSheet(sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),onDismissRequest={if(!activity.accessSetupBusy)activity.finishAccessSetup()},dragHandle=null) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(tr("Make entry effortless","إدخال أسهل"),style=MaterialTheme.typography.headlineSmall)
            Caption(tr("Choose access once. You can change it in Settings.","اختر الأذونات مرة واحدة. يمكنك تغييرها من الإعدادات."))
            Text(tr("Bank SMS","رسائل البنك"),style=MaterialTheme.typography.titleSmall)
            Caption(tr("Read-only transaction capture from banks you enable.","قراءة معاملات البنوك التي تفعّلها فقط."))
            Text(tr("Microphone","الميكروفون"),style=MaterialTheme.typography.titleSmall)
            Caption(tr("Record Arabic and English voice entries.","سجّل معاملات بالعربية والإنجليزية."))
            Text(tr("Notifications","التنبيهات"),style=MaterialTheme.typography.titleSmall)
            Caption(tr("Bills, backup status and recording progress.","مواعيد الفواتير وحالة النسخ والتسجيل."))
            Button(colors=readableButtonColors(),enabled=!activity.accessSetupBusy,onClick=activity::beginAccessSetup,modifier=Modifier.fillMaxWidth().testTag("setup-allow")){Text(tr("Allow & continue","السماح والمتابعة"))}
            TextButton(colors=readableTextButtonColors(),enabled=!activity.accessSetupBusy,onClick=activity::finishAccessSetup,modifier=Modifier.fillMaxWidth().testTag("setup-skip")){Text(tr("Not now","ليس الآن"))}
        }
    }
}
@Composable internal fun PermissionSettings(activity:MainActivity) {
    // The callback/resume revision forces a fresh platform permission check, including Settings returns.
    val revision=activity.permissionRevision
    fun granted(vararg names:String)=names.all { activity.checkSelfPermission(it)==PackageManager.PERMISSION_GRANTED }
    val allowed=tr("Allowed","مسموح");val missing=tr("Not allowed","غير مسموح")
    MenuRow(tr("Bank SMS · read only","رسائل البنك · قراءة فقط"),value=if(granted(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS))allowed else missing){activity.requestSms()}
    MenuRow(tr("Microphone","الميكروفون"),value=if(granted(Manifest.permission.RECORD_AUDIO))allowed else missing){activity.requestMicrophone()}
    MenuRow(tr("Notifications","التنبيهات"),value=if(activity.getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()&&(Build.VERSION.SDK_INT<33||granted(Manifest.permission.POST_NOTIFICATIONS)))allowed else missing){activity.requestNotifications()}
}
