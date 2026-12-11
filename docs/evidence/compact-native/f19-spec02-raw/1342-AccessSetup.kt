package com.saldovault.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal object AccessPlan {
    const val preferences="access-setup"
    const val version=1
    fun groups(api:Int,selected:Set<String>?=null)=(listOf(listOf(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS),listOf(Manifest.permission.RECORD_AUDIO))+if(api>=33)listOf(listOf(Manifest.permission.POST_NOTIFICATIONS))else emptyList()).filter { selected==null||it.first() in selected }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun FirstRunSetup(activity:MainActivity,language:String,onLanguage:(String)->Unit) {
    var sms by rememberSaveable { mutableStateOf(true) }
    var microphone by rememberSaveable { mutableStateOf(true) }
    var notifications by rememberSaveable { mutableStateOf(true) }
    if(activity.needsAccessSetup)ModalBottomSheet(sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),onDismissRequest={if(!activity.accessSetupBusy)activity.finishAccessSetup()},dragHandle=null) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(tr("Make entry effortless","إدخال أسهل"),style=MaterialTheme.typography.headlineSmall,modifier=Modifier.semantics { heading() })
            Choice("Language / اللغة",language,listOf("en" to "English","ar" to "العربية"),onLanguage)
            Caption(tr("Access is optional. You can add entries manually and change access later in Settings.","الأذونات اختيارية. يمكنك إضافة المعاملات يدوياً وتغيير الأذونات لاحقاً من الإعدادات."))
            SettingToggle(tr("Bank SMS","رسائل البنك"),tr("Read-only transaction capture from banks you enable.","قراءة معاملات البنوك التي تفعّلها فقط."),sms){sms=it}
            SettingToggle(tr("Microphone","الميكروفون"),tr("Record Arabic and English voice entries.","سجّل معاملات بالعربية والإنجليزية."),microphone){microphone=it}
            if(Build.VERSION.SDK_INT>=33)SettingToggle(tr("Notifications","التنبيهات"),tr("Bills, backup status and recording progress.","مواعيد الفواتير وحالة النسخ والتسجيل."),notifications){notifications=it}
            Button(colors=readableButtonColors(),enabled=!activity.accessSetupBusy,onClick={activity.beginAccessSetup(buildSet {
                if(sms)add(Manifest.permission.READ_SMS)
                if(microphone)add(Manifest.permission.RECORD_AUDIO)
                if(notifications)add(Manifest.permission.POST_NOTIFICATIONS)
            })},modifier=Modifier.fillMaxWidth().testTag("setup-allow")){Text(tr("Allow & continue","السماح والمتابعة"))}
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
    if(!granted(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS))Caption(tr("Tap to retry SMS access. Manual entries still work.","اضغط لمحاولة السماح بالرسائل مجدداً. تبقى الإضافة اليدوية متاحة."))
    MenuRow(tr("Microphone","الميكروفون"),value=if(granted(Manifest.permission.RECORD_AUDIO))allowed else missing){activity.requestMicrophone()}
    if(!granted(Manifest.permission.RECORD_AUDIO))Caption(tr("Tap to retry microphone access. You can type entries instead.","اضغط لمحاولة السماح بالميكروفون مجدداً. يمكنك كتابة المعاملات بدلاً من التسجيل."))
    MenuRow(tr("Notifications","التنبيهات"),value=if(activity.getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()&&(Build.VERSION.SDK_INT<33||granted(Manifest.permission.POST_NOTIFICATIONS)))allowed else missing){activity.requestNotifications()}
    if(!activity.getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled())Caption(tr("Tap to enable reminders. If Android no longer asks, use Android settings in the access message.","اضغط لتفعيل التذكيرات. إذا لم يظهر طلب أندرويد، افتح إعداداته من رسالة الأذونات."))
}
