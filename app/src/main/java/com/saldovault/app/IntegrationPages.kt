package com.saldovault.app

import android.content.Intent
import androidx.room.withTransaction
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.app.speech.DiaryService
import com.saldovault.app.speech.ModelInstaller
import com.saldovault.app.speech.SpeechModel
import org.json.JSONObject
import java.time.*

@Composable fun RulesPage(s:VaultState,model:VaultModel,activity:MainActivity) {
    var sender by remember { mutableStateOf("") }
    Notice(tr("Only financial messages from senders you enable are read. Nothing sends or changes an SMS. Generic parsing starts in review mode.","تُقرأ الرسائل المالية من المصادر التي تفعّلها فقط. لا تُرسل أو تُغيّر أي رسالة. يبدأ التحليل في وضع المراجعة."))
    Button(onClick=activity::requestSms){Text(tr("Allow read-only SMS capture","السماح بقراءة الرسائل"))}
    Field(tr("Bank sender ID · exact name","مصدر البنك · الاسم كما يظهر"),sender,{sender=it})
    Button(onClick={model.execute { require(sender.isNotBlank());model.repo.dao.document(DocumentRow("sender:"+com.saldovault.core.FinancialParser.fingerprint(sender),"sender",JSONObject().put("sender",sender.trim()).put("enabled",true).toString())) };sender=""}){Text(tr("Enable sender","تفعيل المصدر"))}
    s.docs("sender").forEach { row -> val j=JSONObject(row.payload);SurfaceCard { Text(j.getString("sender"));TextButton(onClick={model.execute { model.repo.dao.deleteDocument(row.id) }}){Text(tr("Disable sender","إيقاف المصدر"))} } }
    Button(onClick={model.execute { val count=CaptureService(model.repo).importEnabledMessages(activity);model.report("$count message candidates processed from enabled senders in the last 30 days.") }}){Text(tr("Import last 30 days · enabled senders","استيراد آخر ٣٠ يوماً · المصادر المفعلة"))}
    s.docs("smsTemplate").forEach { row->val j=JSONObject(row.payload);SurfaceCard { Text(j.getString("sender"));Caption((s.accounts.firstOrNull { it.id==j.getString("account") }?.name?:tr("Account unavailable","الحساب غير متاح"))+" · "+j.getString("currency"));Row { Switch(checked=j.optBoolean("enabled"),onCheckedChange={ enabled->model.execute { model.repo.dao.document(row.copy(payload=j.put("enabled",enabled).toString())) } });Text(tr("Automatic recognition","التعرف التلقائي")) } } }
    s.documents.firstOrNull { it.id=="setting:captureAttention" }?.let { Notice(it.payload) }
    Caption(tr("Card suffixes and currencies are mapped when creating accounts. Unclear cards, amounts or categories stay in Review.","تُربط أرقام البطاقة والعملات عند إنشاء الحساب. البطاقات أو المبالغ أو الفئات غير الواضحة تظل للمراجعة."))
}
@Composable fun BackupPage(s:VaultState,model:VaultModel,activity:MainActivity) {
    var password by remember { mutableStateOf("") };var confirmation by remember { mutableStateOf(false) };var copies by remember { mutableStateOf<List<DriveCopy>>(emptyList()) };var selected by remember { mutableStateOf<DriveCopy?>(null) };var localConfirmation by remember { mutableStateOf(false) }
    Field(tr("Recovery secret · 12+ characters","سر الاستعادة · ١٢ حرفاً أو أكثر"),password,{password=it},password=true)
    Caption(tr("Keep this secret safely. A new phone cannot restore your backup without it. The encrypted file is independent of this device's key.","احتفظ بالسر بأمان. لا يمكن لهاتف جديد استعادة النسخة دونه. الملف المشفر مستقل عن مفتاح الجهاز."))
    SurfaceCard {
        Text("Google Drive",fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
        Caption(tr("Only app-created backup files are authorized.","صلاحية لملفات النسخ التي أنشأها التطبيق فقط."))
        Button(onClick={activity.drive { token->model.execute { require(password.length>=12);val id=DriveFiles(activity,model.repo).upload(token,password.toCharArray());try { DriveBackup(model.repo).retain(token,id);model.repo.setting("backupRetentionError","") }catch(e:Exception){model.repo.setting("backupRetentionError",e.message?:"Older copies were preserved")} } }}){Text(tr("Connect & back up now","ربط ونسخ الآن"))}
        OutlinedButton(onClick={activity.drive { token->model.execute { copies=DriveBackup(model.repo).list(token) } }}){Text(tr("Find Drive copies","عرض نسخ Drive"))}
        if(s.setting("backupLastError","").isNotBlank())Notice(s.setting("backupLastError",""));if(s.setting("backupRetentionError","").isNotBlank())Notice(tr("Backup verified; older copies need attention: ","تم التحقق من النسخة؛ النسخ القديمة تحتاج مراجعة: ")+s.setting("backupRetentionError",""));Caption(tr("Last verified upload: ","آخر رفع تم التحقق منه: ")+s.setting("backupLastSuccess",tr("None","لا يوجد")))
    }
    copies.forEach { copy->OutlinedButton(onClick={selected=copy;confirmation=true}){Text(copy.name)} }
    Button(onClick={model.execute { require(password.length>=12);activity.exportArchive(PortableBackup(activity,model.repo).create(password.toCharArray(),s.setting("backupAudio","false")=="true")) }}){Text(tr("Export encrypted local backup","تصدير نسخة محلية مشفرة"))}
    OutlinedButton(onClick={localConfirmation=true}){Text(tr("Restore local copy · replaces records","استعادة نسخة محلية · تستبدل البيانات"))}
    if(localConfirmation)AlertDialog(onDismissRequest={localConfirmation=false},title={Text(tr("Replace local records?","استبدال البيانات المحلية؟"))},text={Text(tr("Save a backup first. The file must decrypt and validate before it replaces your ledger.","احفظ نسخة أولاً. يجب أن ينجح فك التشفير والتحقق قبل استبدال السجل."))},confirmButton={Button(onClick={localConfirmation=false;activity.importArchive { file->model.execute { try { require(password.length>=12);PortableBackup(activity,model.repo).restore(file,password.toCharArray()) }finally{file.delete()} } }}){Text(tr("Choose backup","اختيار النسخة"))}},dismissButton={TextButton(onClick={localConfirmation=false}){Text(tr("Cancel","إلغاء"))}})
    Row { Checkbox(checked=s.setting("backupAudio","false")=="true",onCheckedChange={model.setting("backupAudio",it.toString())});Text(tr("Include original audio in encrypted backups","تضمين الصوت الأصلي في النسخ المشفرة"),modifier=Modifier.weight(1f)) }
    Caption(tr("Records, personal icons, transcripts and settings are included. Original audio is optional and can make backups larger. Stop capture and processing before backing up audio.","تشمل النسخ المعاملات والأيقونات الشخصية والنصوص والإعدادات. الصوت الأصلي اختياري وقد يزيد حجم النسخة. أوقف التسجيل والمعالجة قبل نسخ الصوت."))
    RetentionControls(s,model)
    OutlinedButton(onClick={model.execute { val snapshot=model.repo.snapshot();activity.exportFile(com.saldovault.core.LedgerCsv.export(snapshot.entries,snapshot.accounts.map { it.domain() }.associateBy { it.id }).toByteArray(),"SaldoVault-ledger.csv") }}){Text(tr("Export ledger CSV","تصدير السجل بصيغة CSV"))}
    ImportControls(model,activity)
    var frequency by remember(s.setting("backupUnit","daily")) { mutableStateOf(s.setting("backupUnit","daily")) };var time by remember { mutableStateOf(s.setting("backupTime","02:00")) };var every by remember { mutableStateOf(s.setting("backupEvery","1")) };var day by remember { mutableStateOf(s.setting("backupDay","1")) };var weekday by remember { mutableStateOf(s.setting("backupWeekday","1")) };var wifi by remember { mutableStateOf(s.setting("backupWifi","true")=="true") }
    Choice(tr("Backup frequency","تكرار النسخ"),frequency,listOf("daily" to tr("Daily / every N days","يومي / كل عدة أيام"),"weekly" to tr("Weekly","أسبوعي"),"monthly" to tr("Monthly","شهري"))){frequency=it};Field(tr("Preferred local time · HH:mm","الوقت المحلي المفضل · ساعة:دقيقة"),time,{time=it});Field(tr("Every N periods","كل عدد من الفترات"),every,{every=it},numeric=true);if(frequency=="monthly")Field(tr("Day of month","اليوم من الشهر"),day,{day=it},numeric=true);if(frequency=="weekly")Choice(tr("Weekday · Monday=1","اليوم · الاثنين=١"),weekday,(1..7).map { it.toString() to DayOfWeek.of(it).name }){weekday=it};Row{Checkbox(checked=wifi,onCheckedChange={wifi=it});Text(tr("Wi-Fi only","واي فاي فقط"))}
    Button(onClick={model.execute { require(password.length>=12);val n=every.toInt();val next=BackupSchedule.next(Instant.now(),ZoneId.of("Africa/Cairo"),LocalTime.parse(time),frequency,n,DayOfWeek.of(weekday.toInt()),day.toInt());DeviceSecrets(activity).rememberRecoverySecret(password.toCharArray());val generation=java.util.UUID.randomUUID().toString();model.repo.db.withTransaction { model.repo.setting("backupGeneration",generation);model.repo.setting("backupUnit",frequency);model.repo.setting("backupEvery",every);model.repo.setting("backupDay",day);model.repo.setting("backupWeekday",weekday);model.repo.setting("backupTime",time);model.repo.setting("backupWifi",wifi.toString());model.repo.setting("backupEnabled","true") };BackupSchedule.enqueue(activity,next,wifi,generation=generation) }}){Text(tr("Enable scheduled backup","تفعيل النسخ المجدول"))}
    TextButton(onClick={model.setting("backupEnabled","false")}){Text(tr("Disable scheduled backup","إيقاف النسخ المجدول"))}
    Caption(tr("Android may delay background work. Connection, authorization and storage failures keep the previous successful copy.","قد يؤخر أندرويد العمل بالخلفية. أخطاء الاتصال أو التفويض أو التخزين لا تستبدل النسخة الناجحة السابقة."))
    if(confirmation&&selected!=null)AlertDialog(onDismissRequest={confirmation=false},title={Text(tr("Replace local records?","استبدال البيانات المحلية؟"))},text={Text(tr("Keep a local backup first. This restore replaces the current ledger only after decryption and validation succeed.","احتفظ بنسخة محلية أولاً. تُستبدل البيانات الحالية بعد نجاح فك التشفير والتحقق فقط."))},confirmButton={Button(onClick={val copy=selected!!;confirmation=false;activity.drive { token->model.execute { val file=DriveFiles(activity,model.repo).download(token,copy.id);try { PortableBackup(activity,model.repo).restore(file,password.toCharArray()) }finally{file.delete()} } }}){Text(tr("Restore","استعادة"))}},dismissButton={TextButton(onClick={confirmation=false}){Text(tr("Cancel","إلغاء"))}})
}
@Composable fun VoicePage(s:VaultState,model:VaultModel,activity:MainActivity) {
    s.setting("speechAttention","").takeIf { it.isNotBlank() }?.let { Notice(it) }
    val profile=SpeechModel.valueOf(s.setting("speechModel","ACCURATE"))
    var ready by remember(profile) { mutableStateOf(java.io.File(activity.noBackupFilesDir,"models/${profile.fileName}").exists()) }
    val active=s.docs("voice").any { org.json.JSONObject(it.payload).optString("status") in listOf("recording","processing") }
    if(!active&&!LocalBusy.current)Choice(tr("Private speech quality","جودة التفريغ الخاص"),profile.name,listOf("ACCURATE" to tr("Accurate · 574 MB · best Arabic quality","دقيق · ٥٧٤ ميجابايت · أفضل للعربية"),"BALANCED" to tr("Balanced · 488 MB · lighter processing","متوازن · ٤٨٨ ميجابايت · معالجة أخف"))){model.setting("speechModel",it)}
    Caption(tr("Accuracy and speed depend on your phone. Original audio stays available for corrections. Processing can be accelerated locally on supported phones.","تعتمد الدقة والسرعة على الهاتف. يبقى الصوت الأصلي متاحاً للتصحيح. يمكن تسريع المعالجة محلياً على الهواتف المدعومة."))
    Notice(tr("Arabic and English are transcribed locally with a multilingual model. Install the model before recording. Audio and text are not sent to a speech provider.","يُفرّغ العربي والإنجليزي محلياً بنموذج متعدد اللغات. ثبّت النموذج قبل التسجيل. لا يُرسل الصوت أو النص لخدمة تفريغ."))
    if(!ready)Button(enabled=!LocalBusy.current,onClick={model.execute(onSuccess={ready=true}) { ModelInstaller(activity,profile).install() }}){Text(tr("Install selected speech model","تثبيت نموذج الصوت المختار"))}
    Button(onClick=activity::requestMicrophone){Text(tr("Allow microphone","السماح بالميكروفون"))}
    Button(onClick={if(activity.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)activity.startForegroundService(Intent(activity,DiaryService::class.java).setAction("start"))else activity.requestMicrophone()},enabled=ready&&!active){Text(tr("Start recording","بدء التسجيل"))}
    OutlinedButton(onClick={activity.startService(Intent(activity,DiaryService::class.java).setAction("stop"))}){Text(tr("Stop recording","إيقاف التسجيل"))}
    VoiceSessions(s,model,activity,ready)
}
