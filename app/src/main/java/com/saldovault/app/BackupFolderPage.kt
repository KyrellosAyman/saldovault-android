package com.saldovault.app

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.saldovault.app.data.VaultState
import com.saldovault.app.data.fingerprint
import com.saldovault.app.integration.AndroidBackupFolder
import com.saldovault.app.integration.PortableBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable internal fun BackupFolderFallback(s:VaultState,model:VaultModel,activity:MainActivity) {
    HelpDetails(tr("Alternative: Android Drive picker","بديل: محدد Drive في أندرويد")) {
        val folder=remember(activity,model) { AndroidBackupFolder(activity.applicationContext,model.repo) }
        var linked by remember { mutableStateOf(folder.selected()!=null) }
        var copies by remember { mutableStateOf<List<AndroidBackupFolder.Copy>>(emptyList()) }
        var selected by remember { mutableStateOf<AndroidBackupFolder.Copy?>(null) }
        var restorePicker by remember { mutableStateOf(false) }
        Caption(tr("Choose My Drive or the existing SaldoVault folder if Google Drive appears in Android's picker. Only the location you select is accessible. If Drive does not support folder access, use the file picker below. Keep these backups private.","اختر ملفاتي أو مجلد SaldoVault إذا ظهر Drive في محدد أندرويد. يستطيع التطبيق الوصول فقط إلى الموقع الذي تختاره. إذا لم يدعم Drive المجلدات استخدم محدد الملفات أدناه. احتفظ بالنسخ خاصة."))
        OutlinedButton(onClick={activity.chooseBackupFolder { uri->model.execute {
            folder.connect(uri);val found=folder.list();withContext(Dispatchers.Main){linked=true;copies=found}
        } }},enabled=!LocalBusy.current,modifier=Modifier.fillMaxWidth()){Text(if(linked)tr("Change backup folder","تغيير مجلد النسخ")else tr("Link backup folder","ربط مجلد النسخ"))}
        if(linked) {
            Button(enabled=!LocalBusy.current,onClick={model.startBackup {
                folder.upload();val found=folder.list();withContext(Dispatchers.Main){copies=found};model.report("Backup verified in selected folder.","تم التحقق من النسخة في المجلد المحدد.")
            }},modifier=Modifier.fillMaxWidth()){Text(tr("Back up to linked folder","النسخ في المجلد المرتبط"))}
            TextButton(enabled=!LocalBusy.current,onClick={model.execute { val found=folder.list();withContext(Dispatchers.Main){copies=found} }}){Text(tr("Find folder backups","عرض نسخ المجلد"))}
            copies.forEach { copy->MenuRow(copy.name){selected=copy} }
        }
        selected?.let { copy->AlertDialog(onDismissRequest={selected=null},title={Text(tr("Replace local records?","استبدال البيانات المحلية؟"))},
            text={Text(tr("Only restore a trusted backup. Current records will be replaced.","استعد نسخة موثوقة فقط. ستُستبدل البيانات الحالية."))},
            confirmButton={TextButton(onClick={selected=null;model.execute { folder.restore(copy,model.repo.fingerprint()) }}){Text(tr("Restore","استعادة"))}},
            dismissButton={TextButton(onClick={selected=null}){Text(tr("Cancel","إلغاء"))}}) }
        OutlinedButton(enabled=!LocalBusy.current,onClick={model.execute {
            val file=PortableBackup(activity.applicationContext,model.repo).create(CharArray(0),s.setting("backupAudio","false")=="true",accountProtected=true)
            activity.exportArchive(file,s.homeZone(),onSaved={model.report("Backup file saved.","تم حفظ النسخة.")})
        }},modifier=Modifier.fillMaxWidth()){Text(tr("Save backup with file picker","حفظ نسخة عبر محدد الملفات"))}
        OutlinedButton(enabled=!LocalBusy.current,onClick={restorePicker=true},modifier=Modifier.fillMaxWidth()){Text(tr("Restore with file picker","استعادة عبر محدد الملفات"))}
        if(restorePicker)AlertDialog(onDismissRequest={restorePicker=false},title={Text(tr("Replace local records?","استبدال البيانات المحلية؟"))},text={Text(tr("Select a trusted keyless backup. Existing records will be replaced.","اختر نسخة موثوقة دون مفتاح. ستُستبدل البيانات الحالية."))},
            confirmButton={TextButton(onClick={restorePicker=false;model.execute {
                val fingerprint=model.repo.fingerprint()
                withContext(Dispatchers.Main){activity.importArchive { file->model.execute { try { PortableBackup(activity.applicationContext,model.repo).restore(file,CharArray(0),fingerprint,accountProtected=true) }finally { file.delete() } } } }
            }}){Text(tr("Choose backup","اختر نسخة"))}},
            dismissButton={TextButton(onClick={restorePicker=false}){Text(tr("Cancel","إلغاء"))}})
    }
}
