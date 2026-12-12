package com.saldovault.app

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.room.withTransaction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.saldovault.core.BackupCadence
import com.saldovault.core.BackupRecoveryKey
import com.saldovault.core.Digits
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.window.SecureFlagPolicy
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import org.json.JSONObject
import java.time.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable fun RulesPage(s:VaultState,model:VaultModel,activity:MainActivity) {
    var sender by remember { mutableStateOf("") }
    Caption(tr("Enabled banks only · read only · unclear entries go to Review","البنوك المفعّلة فقط · قراءة فقط · المعاملات غير الواضحة للمراجعة"))
    OutlinedButton(modifier=Modifier.fillMaxWidth(),onClick=activity::requestSms){Text(tr("Allow read-only SMS capture","السماح بقراءة الرسائل"))}
    Field(tr("Bank sender ID · exact name","مصدر البنك · الاسم كما يظهر"),sender,{sender=it})
    Button(modifier=Modifier.fillMaxWidth(),enabled=sender.isNotBlank()&&!LocalBusy.current,onClick={
        val name=sender.trim()
        model.execute(onSuccess={if(sender.trim()==name)sender=""}) {
            model.repo.dao.document(DocumentRow("sender:"+com.saldovault.core.FinancialParser.fingerprint(name),"sender",
                JSONObject().put("sender",name).put("enabled",true).toString()))
        }
    }){Text(tr("Enable sender","تفعيل المصدر"))}
    s.docs("sender").forEach { row -> val j=JSONObject(row.payload);SurfaceCard { Text(j.getString("sender"));TextButton(onClick={model.execute { model.repo.dao.deleteDocument(row.id) }}){Text(tr("Disable sender","إيقاف المصدر"))} } }
    OutlinedButton(modifier=Modifier.fillMaxWidth(),enabled=s.docs("sender").isNotEmpty()&&!LocalBusy.current,onClick={model.execute { val count=CaptureService(model.repo).importEnabledMessages(activity);model.report("Messages processed from enabled senders in the last 30 days: $count.","الرسائل التي تمت معالجتها من المصادر المفعلة خلال آخر ٣٠ يوماً: $count.") }}){Text(tr("Import last 30 days · enabled senders","استيراد آخر ٣٠ يوماً · المصادر المفعلة"))}
    s.docs("smsTemplate").forEach { row->val j=JSONObject(row.payload);SurfaceCard { Text(j.getString("sender"));Caption((s.accounts.firstOrNull { it.id==j.getString("account") }?.name?:tr("Account unavailable","الحساب غير متاح"))+" · "+j.getString("currency"));SettingToggle(tr("Automatic recognition","التعرف التلقائي"),checked=j.optBoolean("enabled"),onChange={ enabled->model.execute { model.repo.dao.document(row.copy(payload=j.put("enabled",enabled).toString())) } }) } }
    s.documents.firstOrNull { it.id=="setting:captureAttention"&&it.payload.isNotBlank() }?.let { Notice(tr("A financial message could not be processed. Check the source message before entering it manually.","تعذرت معالجة رسالة مالية. راجع الرسالة الأصلية قبل إدخالها يدوياً.")) }
    Caption(tr("Card suffixes and currencies are mapped when creating accounts. Unclear cards, amounts or categories stay in Review.","تُربط أرقام البطاقة والعملات عند إنشاء الحساب. البطاقات أو المبالغ أو الفئات غير الواضحة تظل للمراجعة."))
}
@Composable private fun LocalBackupAction(label:String,tag:String,enabled:Boolean,returnFocus:Boolean,onReturned:()->Unit,onClick:()->Unit) {
    val reveal=remember { BringIntoViewRequester() }
    val scope=rememberCoroutineScope()
    var target by remember { mutableStateOf<android.widget.Button?>(null) }
    val windowFocused=LocalWindowInfo.current.isWindowFocused
    val ripple=MaterialTheme.colorScheme.primary.copy(alpha=0.12f).toArgb()
    LaunchedEffect(returnFocus,windowFocused,enabled) {
        if(returnFocus&&windowFocused&&enabled) {
            reveal.bringIntoView();withFrameNanos { }
            target?.takeIf { it.isAttachedToWindow&&it.isShown&&it.hasWindowFocus() }?.let { button->
                button.requestFocus()
                if(button.context.getSystemService(android.view.accessibility.AccessibilityManager::class.java).isTouchExplorationEnabled)button.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,null)
                onReturned()
            }
        }
    }
    Box(Modifier.fillMaxWidth().bringIntoViewRequester(reveal).testTag(tag)) {
        OutlinedButton(colors=readableOutlinedButtonColors(),enabled=enabled,onClick=onClick,modifier=Modifier.fillMaxWidth().focusProperties { canFocus=false }.clearAndSetSemantics { }){Text(label)}
        // Keep the house button's paint; one native action supports public reader-focus return.
        AndroidView(modifier=Modifier.matchParentSize(),factory={context->android.widget.FrameLayout(context).apply {
            isFocusable=false;importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            descendantFocusability=android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
            addView(android.widget.Button(context,null,android.R.attr.borderlessButtonStyle).apply {setPadding(0,0,0,0);stateListAnimator=null},android.widget.FrameLayout.LayoutParams(-1,-1))
        }},update={container->
            val button=container.getChildAt(0) as android.widget.Button
            // Re-enabling a file action must not claim focus from the completed job.
            container.descendantFocusability=android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
            try {
                target=button;button.contentDescription=label;button.isEnabled=enabled
                button.onFocusChangeListener=android.view.View.OnFocusChangeListener { _,focused->if(focused)scope.launch { reveal.bringIntoView() } }
                button.background=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(ripple),null,android.graphics.drawable.ColorDrawable(android.graphics.Color.WHITE))
                button.setOnClickListener {button.requestFocus();onClick()}
            }finally {container.descendantFocusability=android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS}
        })
    }
}
@Composable fun BackupPage(s:VaultState,model:VaultModel,activity:MainActivity) {
    val focusManager=LocalFocusManager.current
    val backupRun by model.backupRun.collectAsState()
    val backupStopped by model.backupStopped.collectAsState()
    val runningTarget=remember { BringIntoViewRequester() }
    LaunchedEffect(backupRun) {
        if(backupRun==BackupRun.RUNNING){withFrameNanos { };runningTarget.bringIntoView()}
    }
    val pending by model.pendingBackup.collectAsState()
    var keylessAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    KeylessBackupConsent(keylessAction){keylessAction=null}
    var password by remember { mutableStateOf("") }
    var generatedKey by remember { mutableStateOf<String?>(null) }
    var exportAfterKey by remember { mutableStateOf(false) }
    var secretError by remember { mutableStateOf<String?>(null) }
    val secretTarget=remember { BringIntoViewRequester() }
    LaunchedEffect(secretError) { if(secretError!=null){withFrameNanos { };secretTarget.bringIntoView()} }
    var copies by remember { mutableStateOf<List<ReviewedDriveCopy>>(emptyList()) }
    var selected by remember { mutableStateOf<Pair<ReviewedDriveCopy,String>?>(null) }
    var localConfirmation by remember { mutableStateOf<String?>(null) }
    var returnLocalExport by remember { mutableStateOf(false) }
    var returnLocalRestore by remember { mutableStateOf(false) }
    var savedArchive by rememberSaveable { mutableStateOf<Pair<Long,Long>?>(null) }
    var restart by remember { mutableStateOf<PendingDriveBackup?>(null) }
    var returnRestartFocus by remember(pending) { mutableStateOf(false) }
    val cancelRestart={restart=null;returnRestartFocus=true}
    val arabic by rememberUpdatedState(LocalArabic.current)
    fun valid(newBackup:Boolean=false):Boolean {
        secretError=recoverySecretError(password,arabic) ?: if(newBackup&&!BackupRecoveryKey.isValid(password)) {
            if(arabic)"أنشئ مفتاح استعادة أو أدخل مفتاحاً محفوظاً لإنشاء نسخة جديدة." else
                "Generate a recovery key or enter a saved key to create a new backup."
        } else null
        return secretError==null
    }
    fun exportWithKey(key: String) {
        val context=activity.applicationContext
        val audio=s.setting("backupAudio","false")=="true"
        val zone=s.homeZone()
        focusManager.clearFocus()
        model.execute {
            val file=PortableBackup(context,model.repo).create(key.toCharArray(),audio)
            val stamp=file.lastModified() to file.length()
            activity.exportArchive(file,zone,onSaved={
                savedArchive=stamp
                model.report("Encrypted backup saved.","تم حفظ النسخة المشفرة.")
            },onReturn={returnLocalExport=true})
        }
    }
    fun connectedDrive(expected:BackupPrivacy?=null,action:(String,BackupPrivacy)->Unit) { model.execute {
        val privacy=expected?:model.repo.backupPrivacy();privacy.requireDriveConnection();model.repo.guardBackupPrivacy(privacy)
        withContext(Dispatchers.Main) { activity.drive { token->model.execute {
            DriveFiles(activity.applicationContext,model.repo).verifyAccount(token,privacy)
            withContext(Dispatchers.Main){action(token,privacy)}
        } } }
    } }
    fun upload(token:String,privacy:BackupPrivacy,reviewed:PendingDriveBackup?=null,replace:Boolean=false) {
        val secret=password
        model.startBackup {
            model.repo.guardBackupPrivacy(privacy)
            val files=DriveFiles(activity.applicationContext,model.repo)
            if(reviewed==null) {
                val unfinished=files.pending(token)
                model.reviewBackup(unfinished)
                if(unfinished!=null)return@startBackup
            }
            if(replace) { files.discard(token,requireNotNull(reviewed),privacy=privacy);model.reviewBackup(null) }
            val resumed=reviewed!=null&&!replace
            val id=files.upload(token,secret.toCharArray(),resumePending=resumed,expectedPending=reviewed.takeIf { resumed },privacy=privacy)
            model.repo.db.withTransaction { model.repo.guardBackupPrivacy(privacy);model.repo.setting("driveConnected","true") };model.reviewBackup(null)
            if(!resumed)try { DriveBackup(model.repo).retain(token,id,privacy=privacy);model.repo.db.withTransaction { model.repo.guardBackupPrivacy(privacy);model.repo.setting("backupRetentionError","") } }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:BackupPrivacyChanged){throw e}catch(e:Exception){model.repo.db.withTransaction { model.repo.guardBackupPrivacy(privacy);model.repo.setting("backupRetentionError",e.message?:"Older copies were preserved") } }
            model.repo.guardBackupPrivacy(privacy)
            model.report("Backup verified and saved to Drive.","تم التحقق من النسخة وحفظها في Drive.")
        }
    }
    SurfaceCard {
        PanelHeading(R.drawable.lc_shield_check,"Google Drive")
        val connected=s.setting("driveConnected","false")=="true"
        Caption(if(connected) tr("Google account linked","حساب جوجل مرتبط") else
            tr("Sign in to link backup to your Google account.","سجّل الدخول لربط النسخ الاحتياطي بحساب جوجل."))
        Button(colors=if(connected)ButtonDefaults.buttonColors(containerColor=MaterialTheme.colorScheme.secondaryContainer,contentColor=MaterialTheme.colorScheme.onSecondaryContainer)else readableButtonColors(),enabled=!LocalBusy.current&&!activity.authorizingDrive,onClick={
            copies=emptyList();selected=null;model.reviewBackup(null)
            activity.drive(selectAccount=true) { token -> model.execute(failureMessage=::driveConnectFailureMessage) {
                val files=DriveFiles(activity.applicationContext,model.repo)
                val privacy=files.connect(token,prepareFolder=true)
                model.repo.db.withTransaction { model.repo.guardBackupPrivacy(privacy);model.repo.setting("driveConnected","true") }
                model.reviewBackup(files.pending(token))
                val found=DriveBackup(model.repo).list(token,folderOnly=true,privacy=privacy)
                withContext(Dispatchers.Main){copies=found.map { ReviewedDriveCopy(it,privacy) }}
                model.report("Google Drive connected.","تم ربط Google Drive.")
            } }
        },modifier=Modifier.fillMaxWidth().testTag("backup-google-sign-in")) {
            Text(when {
                activity.authorizingDrive->tr("Waiting for Google…","في انتظار جوجل…")
                connected->tr("Reconnect Google Drive","إعادة ربط Google Drive")
                else->tr("Sign in to Google Drive","تسجيل الدخول إلى Google Drive")
            })
        }
        val lastBackup=s.setting("backupLastSuccess","").takeIf { it.isNotBlank() }?.let { at->runCatching { displayDateTime(Instant.parse(at),s.homeZone(),arabic) }.getOrElse { tr("Date unavailable","التاريخ غير متاح") } }?:tr("None","لا يوجد")
        Caption(tr("Last Drive backup: ","آخر نسخة على Drive: ")+lastBackup)
        s.setting("backupLastError","").takeIf { it.isNotBlank() }?.let { Caption(backupStatusMessage(it,arabic)) }
    }
    if(backupRun!=BackupRun.IDLE||backupStopped)Column(Modifier.fillMaxWidth().bringIntoViewRequester(runningTarget),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Box(Modifier.semantics(mergeDescendants=true) { liveRegion=LiveRegionMode.Polite }) {
            Caption(when(backupRun){BackupRun.IDLE->tr("Backup stopped.","توقف النسخ.");BackupRun.STOPPING->tr("Stopping backup…","جارٍ إيقاف النسخ…");else->tr("Backing up…","جارٍ النسخ…")})
        }
        if(backupRun!=BackupRun.IDLE)OutlinedButton(colors=readableOutlinedButtonColors(),enabled=backupRun==BackupRun.RUNNING,onClick=model::cancelBackup,modifier=Modifier.fillMaxWidth()){Text(tr("Cancel backup","إلغاء النسخ"))}
    }
    Caption(tr("New Drive backups use your Google account for access. They do not require a recovery key and are not independently encrypted by SaldoVault. Keep your Drive folder private.","تستخدم نسخ Drive الجديدة حساب جوجل للوصول. لا تتطلب مفتاح استعادة ولا تُشفّر بشكل مستقل بواسطة التطبيق. احتفظ بمجلد Drive خاصاً."))
    Button(colors=readableButtonColors(),enabled=!LocalBusy.current&&!activity.authorizingDrive&&s.setting("driveConnected","false")=="true",onClick={keylessAction={connectedDrive { token,privacy->model.startBackup {
        DriveFiles(activity.applicationContext,model.repo).uploadAccount(token,privacy=privacy)
        val found=DriveBackup(model.repo).list(token,folderOnly=true,privacy=privacy)
        withContext(Dispatchers.Main){copies=found.map { ReviewedDriveCopy(it,privacy) }}
        model.report("Backup verified and saved to Drive.","تم التحقق من النسخة وحفظها في Drive.")
    } }}},modifier=Modifier.fillMaxWidth().testTag("backup-account-now")){Text(tr("Back up now","نسخ الآن"))}
    BackupFolderFallback(s,model,activity)
    HelpDetails(tr("Legacy encrypted and local backups","النسخ القديمة المشفرة والمحلية")) {
    SectionLabel(tr("Protect your backups","حماية النسخ"))
    Box(Modifier.bringIntoViewRequester(secretTarget)) {
        Field(tr("Recovery secret · 12+ characters","سر الاستعادة · ١٢ حرفاً أو أكثر"),password,{password=it;if(secretError!=null)secretError=recoverySecretError(it,arabic)},password=true,error=secretError)
    }
    Caption(tr("Keep this secret. You need it to restore on another phone.","احتفظ بالسر لاستعادة النسخة على هاتف آخر."))
    OutlinedButton(
        colors=readableOutlinedButtonColors(),
        enabled=!LocalBusy.current,
        onClick={ focusManager.clearFocus(); exportAfterKey=false; generatedKey=BackupRecoveryKey.generate() }
    ) { Text(tr("Generate recovery key","إنشاء مفتاح استعادة")) }
    generatedKey?.let { generated ->
        RecoveryKeyDialog(generated, activity, onDismiss={ generatedKey=null;exportAfterKey=false }) {
            password=generated
            secretError=null
            generatedKey=null
            if(exportAfterKey) { exportAfterKey=false;exportWithKey(generated) }
            else model.report("Recovery key selected for this backup. To update scheduled backup, enable the schedule again.","تم اختيار مفتاح الاستعادة لهذه النسخة. لتحديث النسخ المجدول، فعّله مجدداً.")
        }
    }
    SectionLabel(tr("Backup and restore files","نسخ الملفات واستعادتها"))
    Caption(tr("Choose a folder on this phone or Google Drive if it appears in Android’s file picker. To restore, enter the key or original secret for that file.",
        "اختر مجلداً على الهاتف أو Google Drive إذا ظهر في محدد ملفات أندرويد. للاستعادة أدخل المفتاح أو السر الأصلي للملف."))
    Caption(tr("Records, icons, transcripts and settings. ","المعاملات والأيقونات والنصوص والإعدادات. ")+if(s.setting("backupAudio","false")=="true")tr("Original audio will be included in the next backup.","سيتضمن النسخ التالي الصوت الأصلي.")else tr("The next backup will not include original audio.","لن يتضمن النسخ التالي الصوت الأصلي."))
    savedArchive?.let { (at,bytes)->Caption(tr("Last file saved: ","آخر ملف تم حفظه: ")+displayDateTime(Instant.ofEpochMilli(at),s.homeZone(),arabic)+" · "+java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag(if(arabic)"ar"else"en")).format(bytes)+tr(" bytes"," بايت")) }
    LocalBackupAction(tr("Export encrypted local backup","تصدير نسخة محلية مشفرة"),"backup-local-export",!LocalBusy.current,returnLocalExport,{returnLocalExport=false}) {
        if(password.isBlank()) {
            focusManager.clearFocus()
            exportAfterKey=true
            generatedKey=BackupRecoveryKey.generate()
        } else if(valid(newBackup=true)) exportWithKey(password)
    }
    LocalBackupAction(tr("Restore local copy · replaces records","استعادة نسخة محلية · تستبدل البيانات"),"backup-local-restore",!LocalBusy.current,returnLocalRestore,{returnLocalRestore=false}) {
        if(valid()) {
            focusManager.clearFocus()
            model.execute {
                val fingerprint=model.repo.fingerprint()
                withContext(Dispatchers.Main) { localConfirmation=fingerprint }
            }
        }
    }
    val cancelLocalRestore={localConfirmation=null;returnLocalRestore=true}
    localConfirmation?.let { fingerprint->
        VaultDialog(onDismissRequest=cancelLocalRestore,title={DialogHeading(tr("Replace local records?","استبدال البيانات المحلية؟"))},text={Text(tr("Save a backup first. Choosing a file starts restore; it must decrypt and validate before replacing your records.","احفظ نسخة أولاً. اختيار الملف يبدأ الاستعادة؛ يجب فك تشفيره والتحقق منه قبل استبدال بياناتك."))},confirmButton={Button(colors=readableButtonColors(),onClick={
            localConfirmation=null
            if(valid()) {
                val recoverySecret=password
                val context=activity.applicationContext
                activity.importArchive(onReturn={returnLocalRestore=true}) { file -> model.execute(onSuccess={
                    password=""
                    model.report("Encrypted backup restored.","تمت استعادة النسخة المشفرة.")
                }) {
                    try { PortableBackup(context,model.repo).restore(file,recoverySecret.toCharArray(),expectedFingerprint=fingerprint) }
                    finally { file.delete() }
                } }
            }
        }){Text(tr("Choose backup","اختيار النسخة"))}},dismissButton={TextButton(colors=readableTextButtonColors(),onClick=cancelLocalRestore){Text(tr("Cancel","إلغاء"))}})
    }
    }
    SectionLabel(tr("Drive backup copies","النسخ الاحتياطية على Drive"))
    pending?.let { copy->SurfaceCard {
        Text(tr("Unfinished backup","نسخة غير مكتملة"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
        copy.snapshotAt?.let { Caption(displayDateTime(Instant.parse(it),s.homeZone(),arabic)) }
        copy.audio?.let { Caption(if(it)tr("Original audio included","يتضمن الصوت الأصلي")else tr("Without original audio","بدون الصوت الأصلي")) }
        if(copy.damaged)Caption(tr("This copy cannot resume. Start a new backup.","لا يمكن استكمال هذه النسخة. ابدأ نسخة جديدة."))
        else Caption(tr("Resume saves this earlier snapshot.","الاستكمال يحفظ هذه النسخة السابقة."))
        Button(colors=readableButtonColors(),enabled=!LocalBusy.current&&!copy.damaged,onClick={if(valid())connectedDrive { token,privacy->upload(token,privacy,copy) }},modifier=Modifier.fillMaxWidth()){Text(tr("Resume backup","استكمال النسخة"))}
    LocalBackupAction(tr("Start a new backup","بدء نسخة جديدة"),"backup-restart",!LocalBusy.current,returnRestartFocus,{returnRestartFocus=false}) {if(valid(newBackup=true)){focusManager.clearFocus();restart=copy}}
    } }
    if(restart!=null)VaultDialog(onDismissRequest=cancelRestart,title={DialogHeading(tr("Start a new backup?","بدء نسخة جديدة؟"))},text={Text(tr("Replace the unfinished copy on this phone with your current records. Your ledger stays unchanged. A verified new backup keeps the newest three Drive copies.","استبدل النسخة غير المكتملة على الهاتف ببياناتك الحالية دون تغيير سجلك. بعد التحقق من النسخة الجديدة تُحفظ أحدث ثلاث نسخ على Drive."))},confirmButton={Button(colors=readableButtonColors(),onClick={val copy=requireNotNull(restart);restart=null;if(valid(newBackup=true))connectedDrive { token,privacy->upload(token,privacy,copy,replace=true) }}){Text(tr("Start new backup","بدء نسخة جديدة الآن"))}},dismissButton={TextButton(colors=readableTextButtonColors(),onClick=cancelRestart){Text(tr("Cancel","إلغاء"))}})
    OutlinedButton(colors=readableOutlinedButtonColors(),enabled=!LocalBusy.current,onClick={connectedDrive { token,privacy->model.execute {
        val files=DriveFiles(activity.applicationContext,model.repo);files.folder(token,privacy)
        model.repo.db.withTransaction { model.repo.guardBackupPrivacy(privacy);model.repo.setting("driveConnected","true") }
        model.reviewBackup(files.pending(token));val found=DriveBackup(model.repo).list(token,folderOnly=true,privacy=privacy)
        model.repo.guardBackupPrivacy(privacy);withContext(Dispatchers.Main){copies=found.map { ReviewedDriveCopy(it,privacy) }}
    } }},modifier=Modifier.fillMaxWidth()){Text(tr("Find Drive copies","عرض نسخ Drive"))}
    copies.filter { it.backup.verified }.forEach { copy->MenuRow(copy.backup.name+if(copy.backup.accountProtected)""else" · "+tr("Legacy encrypted","مشفر قديم")){if(!model.busy.value&&(copy.backup.accountProtected||valid()))model.execute {
        model.repo.guardBackupPrivacy(copy.privacy);val fingerprint=model.repo.fingerprint()
        withContext(Dispatchers.Main){selected=copy to fingerprint}
    }} }
    if(selected!=null)AlertDialog(onDismissRequest={selected=null},title={Text(tr("Replace local records?","استبدال البيانات المحلية؟"),modifier=Modifier.semantics { heading() })},text={Text(tr("Save a local backup before restoring.","احفظ نسخة محلية قبل الاستعادة."))},confirmButton={Button(onClick={val (copy,fingerprint)=requireNotNull(selected);selected=null;if(copy.backup.accountProtected||valid())connectedDrive(expected=copy.privacy) { token,_->model.execute {
        DriveFiles(activity,model.repo).restore(token,copy,if(copy.backup.accountProtected)CharArray(0)else password.toCharArray(),expectedFingerprint=fingerprint)
        withContext(Dispatchers.Main){copies=emptyList();model.reviewBackup(null)}
    } }}){Text(tr("Restore","استعادة"))}},dismissButton={TextButton(onClick={selected=null}){Text(tr("Cancel","إلغاء"))}})
    HelpDetails(tr("Automatic backup & options","النسخ التلقائي والخيارات")) {
        val scheduled=s.setting("backupEnabled","false")=="true"
        val scheduleZone=if(scheduled)ZoneId.of(s.setting("backupZone","Africa/Cairo"))else s.homeZone()
        val notificationManager=remember(activity) { activity.getSystemService(android.app.NotificationManager::class.java) }
        var notificationsEnabled by remember(activity) { mutableStateOf(notificationManager.areNotificationsEnabled()) }
        DisposableEffect(activity) {
            val observer=LifecycleEventObserver { _,event->if(event==Lifecycle.Event.ON_RESUME)notificationsEnabled=notificationManager.areNotificationsEnabled() }
            activity.lifecycle.addObserver(observer)
            onDispose { activity.lifecycle.removeObserver(observer) }
        }
        if(scheduled) {
            val jobs by remember(activity) { WorkManager.getInstance(activity).getWorkInfosForUniqueWorkFlow("drive-backup") }.collectAsState(initial=null)
            val generation=s.setting("backupGeneration","")
            val generationJobs=jobs.orEmpty().filter { generation.isNotBlank()&&it.tags.any { tag->tag=="drive-start:$generation"||tag.startsWith("drive-following:$generation:") } }
            val current=generationJobs.filter { !it.state.isFinished }
            val next=current.filter { it.state==WorkInfo.State.ENQUEUED&&it.nextScheduleTimeMillis>0&&it.nextScheduleTimeMillis!=Long.MAX_VALUE }.minOfOrNull { it.nextScheduleTimeMillis }
            val status=when {
                jobs==null||generationJobs.isEmpty()->tr("Checking the next backup…","جارٍ التحقق من النسخ التالي…")
                current.any { it.state==WorkInfo.State.RUNNING }->tr("Scheduled backup is running.","النسخ المجدول قيد التشغيل.")
                next!=null->tr("Next eligible run: ","أقرب تشغيل متاح: ")+displayDateTime(Instant.ofEpochMilli(next),scheduleZone,arabic)+" · "+timeZoneLabel(scheduleZone,arabic)
                current.any { it.state==WorkInfo.State.BLOCKED }->tr("Waiting for an earlier backup to finish.","في انتظار انتهاء نسخة سابقة.")
                current.isNotEmpty()->tr("Waiting for Android to schedule the next backup.","في انتظار أندرويد لجدولة النسخ التالي.")
                else->tr("No backup is queued. Review the schedule and enable it again.","لا توجد نسخة مجدولة في الانتظار. راجع الجدول وفعّله من جديد.")
            }
            Box(Modifier.semantics(mergeDescendants=true) { liveRegion=LiveRegionMode.Polite }) { Caption(status) }
            Caption(tr("This is the saved schedule. Enable again to apply edited choices.","هذا هو الجدول المحفوظ. فعّله مجدداً لتطبيق الخيارات المعدّلة."))
        }
        if(!notificationsEnabled)Caption(tr("Notifications are off. Backup status stays on this page.","التنبيهات متوقفة. تظل حالة النسخ ظاهرة في هذه الصفحة."))
        SettingToggle(tr("Include original audio","تضمين الصوت الأصلي"),checked=s.setting("backupAudio","false")=="true"){model.setting("backupAudio",it.toString())}
        RetentionControls(s,model)
        var frequency by remember(s.setting("backupUnit","daily")) { mutableStateOf(s.setting("backupUnit","daily")) }
        var time by remember { mutableStateOf(s.setting("backupTime","02:00")) }
        var every by remember { mutableStateOf(s.setting("backupEvery","1")) }
        var custom by remember(s.setting("backupEvery","1")) { mutableStateOf(s.setting("backupEvery","1")!="1") }
        var day by remember { mutableStateOf(s.setting("backupDay","1")) }
        var weekday by remember { mutableStateOf(s.setting("backupWeekday","1")) }
        var wifi by remember { mutableStateOf(s.setting("backupWifi","true")=="true") }
        var scheduleError by remember { mutableStateOf(false) }
        Choice(tr("Backup frequency","تكرار النسخ"),frequency,listOf("daily" to tr("Daily","يومي"),"weekly" to tr("Weekly","أسبوعي"),"monthly" to tr("Monthly","شهري"))){frequency=it;scheduleError=false}
        Field(tr("Time · HH:mm · ","الوقت · ساعة:دقيقة · ")+timeZoneLabel(scheduleZone,arabic),time,{time=it;scheduleError=false},leftToRight=true)
        SettingToggle(tr("Custom interval","فاصل مخصص"),checked=custom){custom=it;if(!it)every="1";scheduleError=false}
        if(custom)Field(tr("Every N periods","كل عدد من الفترات"),every,{every=it;scheduleError=false},numeric=true)
        if(frequency=="monthly")Field(tr("Day of month","اليوم من الشهر"),day,{day=it;scheduleError=false},numeric=true)
        if(frequency=="weekly")Choice(tr("Weekday","اليوم"),weekday,(1..7).map { it.toString() to DayOfWeek.of(it).getDisplayName(java.time.format.TextStyle.FULL,java.util.Locale.forLanguageTag(if(arabic)"ar"else"en")) }){weekday=it;scheduleError=false}
        SettingToggle(tr("Wi-Fi only","واي فاي فقط"),checked=wifi){wifi=it}
        val scheduleFeedback=remember { BringIntoViewRequester() }
        LaunchedEffect(scheduleError) { if(scheduleError)scheduleFeedback.bringIntoView() }
        Column(Modifier.bringIntoViewRequester(scheduleFeedback),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        if(scheduleError)Text(tr("Check the backup time, interval and day.","تحقق من وقت النسخ والتكرار واليوم."),color=MaterialTheme.colorScheme.error,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
        Button(colors=readableButtonColors(),enabled=!LocalBusy.current,onClick={keylessAction={
            val normalizedTime=Digits.normalize(time);val normalizedEvery=Digits.normalize(every);val normalizedDay=Digits.normalize(day)
            val selectedUnit=frequency;val selectedWeekday=weekday;val selectedWifi=wifi;val selectedSecret=""
            val validSchedule=try { BackupCadence.initial(Instant.now(),scheduleZone,LocalTime.parse(normalizedTime),selectedUnit,normalizedEvery.toInt(),DayOfWeek.of(selectedWeekday.toInt()),normalizedDay.toInt());true }
                catch(_:IllegalArgumentException){false}catch(_:DateTimeException){false}
            scheduleError=!validSchedule
            if(validSchedule)connectedDrive { token,privacy->model.execute {
                DriveFiles(activity.applicationContext,model.repo).folder(token,privacy)
                try { BackupSchedule.enable(activity.applicationContext,model.repo,time=normalizedTime,unit=selectedUnit,every=normalizedEvery.toInt(),weekday=selectedWeekday.toInt(),day=normalizedDay.toInt(),wifi=selectedWifi,password=selectedSecret.toCharArray(),privacy=privacy) }
                catch(e:IllegalArgumentException){if(e is DriveAccountChanged||e is BackupPrivacyChanged)throw e;throw IllegalArgumentException(if(arabic)"تحقق من وقت النسخ والتكرار واليوم."else"Check the backup time, interval and day.",e)}
            } }
        }}){Text(tr("Enable scheduled backup","تفعيل النسخ المجدول"))}
        }
        TextButton(colors=readableTextButtonColors(),enabled=scheduled&&!LocalBusy.current,onClick={model.execute(failureMessage={_,currentArabic->if(currentArabic)"تعذر إيقاف النسخ المجدول. حاول مجدداً."else"Could not disable scheduled backup. Try again."}) { BackupSchedule.disable(activity.applicationContext,model.repo) }}){Text(if(scheduled)tr("Disable scheduled backup","إيقاف النسخ المجدول")else tr("Scheduled backup is off","النسخ المجدول متوقف"))}
        Caption(tr("Android may delay background work. Failed uploads preserve existing copies.","قد يؤخر أندرويد النسخ بالخلفية. لا تحذف المحاولات الفاشلة النسخ المحفوظة."))
        s.setting("backupRetentionError","").takeIf { it.isNotBlank() }?.let { Caption(backupStatusMessage(it,arabic,retention=true)) }
    }
    HelpDetails(tr("Import & export CSV","استيراد وتصدير CSV")) {
        if(LocalAmountsHidden.current) AmountPrivacyNotice({model.setting("hideAmounts","false")})
        else {
        OutlinedButton(onClick={model.execute { val snapshot=model.repo.snapshot();activity.exportFile(com.saldovault.core.LedgerCsv.export(snapshot.entries,snapshot.accounts.map { it.domain() }.associateBy { it.id }).toByteArray(),"SaldoVault-ledger.csv") }}){Text(tr("Export ledger CSV","تصدير السجل بصيغة CSV"))}
        ImportControls(s,model,activity)
        }
    }
}

@Composable
private fun RecoveryKeyDialog(key: String, activity: MainActivity, onDismiss: () -> Unit, onConfirmed: () -> Unit) {
    var verify by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    VaultDialog(
        onDismissRequest=onDismiss,
        securePolicy=SecureFlagPolicy.SecureOn,
        title={ DialogHeading(if(verify) tr("Verify your recovery key","تحقق من مفتاح الاستعادة") else tr("Save your recovery key","احفظ مفتاح الاستعادة")) },
        text={
            if(verify) {
                Text(tr("Enter the key you saved. You can paste it from a password manager.","أدخل المفتاح الذي حفظته. يمكنك لصقه من مدير كلمات المرور."))
                Field(tr("Saved recovery key","مفتاح الاستعادة المحفوظ"),entered,{ entered=it; invalid=false },password=true,
                    error=if(invalid) tr("The keys do not match. Check the saved key.","المفتاحان غير متطابقين. تحقق من المفتاح المحفوظ.") else null,leftToRight=true)
            } else {
                Text(tr("Save this key outside SaldoVault. You'll need it on a new phone. Keep the secret for any older backups too.","احفظ هذا المفتاح خارج SaldoVault. ستحتاجه على هاتف جديد. احتفظ أيضاً بسر النسخ الأقدم."))
                Text(key,style=MaterialTheme.typography.bodyLarge.copy(textDirection=TextDirection.Ltr),modifier=Modifier.testTag("generated-recovery-key"))
                OutlinedButton(colors=readableOutlinedButtonColors(),onClick={
                    val clip=ClipData.newPlainText("SaldoVault recovery key",key)
                    clip.description.extras=PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE",true) }
                    activity.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
                }) { Text(tr("Copy key","نسخ المفتاح")) }
            }
        },
        confirmButton={
            Button(colors=readableButtonColors(),onClick={
                if(!verify) verify=true
                else if(BackupRecoveryKey.matches(key,entered)) onConfirmed()
                else invalid=true
            }) { Text(if(verify) tr("Use this key","استخدم هذا المفتاح") else tr("I saved my key","حفظت المفتاح")) }
        },
        dismissButton={
            TextButton(colors=readableTextButtonColors(),onClick={ if(verify) { verify=false; entered=""; invalid=false } else onDismiss() }) {
                Text(if(verify) tr("Show key again","عرض المفتاح مجدداً") else tr("Cancel","إلغاء"))
            }
        }
    )
}
@Composable fun VoicePage(s:VaultState,model:VaultModel,activity:MainActivity,onReview:(String)->Unit={}) {
    val ar=LocalArabic.current
    s.setting("speechAttention","").takeIf { it.isNotBlank() }?.let { Notice(voiceFailureMessage(it,ar)) }
    VoiceNoteRecorder(s,model,activity)
    if(LocalAmountsHidden.current)AmountPrivacyNotice({model.setting("hideAmounts","false")})else VoiceSessions(s,model,activity,true,onReview)
}
