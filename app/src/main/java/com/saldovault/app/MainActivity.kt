package com.saldovault.app

import android.Manifest
import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.biometric.BiometricPrompt
import androidx.biometric.BiometricManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import android.content.pm.PackageManager
import com.saldovault.app.integration.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val EXPORT_INTERRUPTED="export-interrupted"
private const val IMPORT_INTERRUPTED="import-interrupted"
private const val FILE_IMPORT_INTERRUPTED="file-import-interrupted"
private const val PERMISSION_DENIED="permission-denied"

class MainActivity:FragmentActivity() {
    private var onToken:((String)->Unit)?
        get() = picker.authorization
        set(value) { picker.authorization=value }
    internal val authorizingDrive: Boolean get() = onToken!=null
    private var locked by mutableStateOf(true)
    private var opening by mutableStateOf(true)
    private var openFailed by mutableStateOf(false)
    private val lockPreference=LockPreferenceState()
    private var lockError by mutableStateOf<String?>(null)
    private var error by mutableStateOf<String?>(null)
    private var darkAppearance by mutableStateOf(true)
    private var arabicAppearance by mutableStateOf(false)
    internal var needsAccessSetup by mutableStateOf(false);private set
    internal var accessSetupBusy by mutableStateOf(false);private set
    internal var permissionRevision by mutableIntStateOf(0);private set
    private var accessStep=-1
    private var onMicrophoneGranted: (() -> Unit)? = null
    internal fun updateUiAppearance(dark:Boolean,arabic:Boolean){darkAppearance=dark;arabicAppearance=arabic;updateNotificationChannelNames(this,arabic)}
    private fun authFailure(e:Exception?=null,cancelled:Boolean=false) { onToken=null;error=googleAuthorizationMessage((e as? ApiException)?.statusCode,cancelled,arabicAppearance) }
    private val authorize=registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val action=onToken;onToken=null
        if(result.resultCode!=RESULT_OK) {
            val failure=result.data?.let { runCatching { Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(it) }.exceptionOrNull() } as? ApiException
            authFailure(failure,cancelled=failure==null)
        }
        else if(action==null)error=trDeviceMessage(arabicAppearance,"Connection was interrupted. Tap Connect again.","توقف الاتصال. اضغط ربط مجدداً.")
        else runCatching { requireNotNull(Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(result.data).accessToken) }
            .onSuccess { action.invoke(it) }.onFailure { authFailure(it as? Exception) }
    }
    private val chooseDriveAccount=registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result->
        val action=onToken
        val name=result.data?.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME)
        if(result.resultCode!=RESULT_OK||name.isNullOrBlank()||action==null)authFailure(cancelled=true)
        else {
            val account=android.accounts.Account(name,"com.google")
            onToken={ token->DriveAccess.rememberAccount(this,account);action(token) }
            authorizeDrive(account,requireNotNull(onToken))
        }
    }
    private val credential=registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { if(it.resultCode==RESULT_OK){locked=false;lockError=null}else lockError=trDeviceMessage(arabicAppearance,"Unlock cancelled. Try again.","أُلغي فتح القفل. حاول مجدداً.") }
    private val permissions=registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        permissionRevision++
        val microphone = onMicrophoneGranted
        onMicrophoneGranted = null
        if(accessStep>=0){accessStep++;launchNextAccess()}
        else if(grants.values.any { !it })error=PERMISSION_DENIED
        else if (grants[Manifest.permission.RECORD_AUDIO] == true) microphone?.invoke()
    }
    internal fun finishAccessSetup(){getSharedPreferences(AccessPlan.preferences,MODE_PRIVATE).edit().putInt("completed",AccessPlan.version).apply();needsAccessSetup=false;accessSetupBusy=false;accessStep=-1}
    internal fun beginAccessSetup(selected:Set<String>){if(accessSetupBusy)return;getSharedPreferences(AccessPlan.preferences,MODE_PRIVATE).edit().putStringSet("selected",selected).apply();accessSetupBusy=true;accessStep=0;launchNextAccess()}
    private fun launchNextAccess() {
        val groups=AccessPlan.groups(android.os.Build.VERSION.SDK_INT,getSharedPreferences(AccessPlan.preferences,MODE_PRIVATE).getStringSet("selected",null))
        while(accessStep<groups.size&&groups[accessStep].all { checkSelfPermission(it)==PackageManager.PERMISSION_GRANTED })accessStep++
        if(accessStep>=groups.size){finishAccessSetup();return}
        rememberRequested(groups[accessStep])
        permissions.launch(groups[accessStep].toTypedArray())
    }
    private var outputBytes:ByteArray?=null
    private var inputHandler:((ByteArray)->Unit)?=null
    private var inputLimit=128*1024*1024+52
    private val picker by lazy { ViewModelProvider(this)[BackupPickerState::class.java] }
    private var folderAction:((android.net.Uri)->Unit)?=null
    private val chooseBackupTree=registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri->
        val action=folderAction;folderAction=null
        if(uri!=null)action?.invoke(uri)
    }
    fun chooseBackupFolder(action:(android.net.Uri)->Unit) {
        if(folderAction!=null)return
        folderAction=action
        try { chooseBackupTree.launch(null) }catch(_:Exception){folderAction=null;error=trDeviceMessage(arabicAppearance,"Android folder picker is unavailable.","محدد مجلدات أندرويد غير متاح.")}
    }
    private val createArchive=registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val operation=picker.export.also { picker.export=null }
        operation?.returned?.invoke()
        if(uri==null)operation?.file?.delete()
        else if(operation==null)error=EXPORT_INTERRUPTED
        else lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    requireNotNull(contentResolver.openOutputStream(uri,"w")).use { out ->
                        operation.file.inputStream().use { input -> input.copyTo(out) }
                    }
                    val digest=java.security.MessageDigest.getInstance("SHA-256")
                    requireNotNull(contentResolver.openInputStream(uri)).use { input->val buf=ByteArray(65536);var total=0L;while(true){val n=input.read(buf);if(n<0)break;total+=n;require(total<=operation.file.length());digest.update(buf,0,n)};require(total==operation.file.length()) }
                    require(digest.digest().joinToString(""){"%02x".format(it)}==DriveUploadCheckpoint.hash(operation.file))
                }
                operation.saved()
            } catch(e:CancellationException) {
                throw e
            } catch(_:Exception) {
                error=trDeviceMessage(arabicAppearance,"Backup file could not be saved. Choose another location and try again.","تعذر حفظ ملف النسخة. اختر مكاناً آخر وحاول مجدداً.")
            } finally { operation.file.delete() }
        }
    }
    private val openArchive=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val operation=picker.restore.also { picker.restore=null }
        operation?.returned?.invoke()
        if(uri!=null&&operation==null)error=IMPORT_INTERRUPTED
        if(uri!=null&&operation!=null)lifecycleScope.launch {
            var incoming:java.io.File?=null
            try {
                val file=withContext(Dispatchers.IO) {
                    java.io.File.createTempFile("incoming-",".svbackup",cacheDir).also { local ->
                        incoming=local
                        requireNotNull(contentResolver.openInputStream(uri)).use { input -> local.outputStream().use { out ->
                            val buffer=ByteArray(65536)
                            var total=0L
                            while(true) {
                                val count=input.read(buffer)
                                if(count<0)break
                                total+=count
                                require(total<=com.saldovault.core.FramedBackup.MAX_BYTES+4*1024*1024)
                                out.write(buffer,0,count)
                            }
                        } }
                    }
                }
                operation.opened(file)
                incoming=null
            } catch(e:CancellationException) {
                throw e
            } catch(_:Exception) {
                error=trDeviceMessage(arabicAppearance,"Backup could not be opened. Try downloading it to this phone first.","تعذر فتح النسخة. جرب تنزيلها على هذا الهاتف أولاً.")
            } finally { incoming?.delete() }
        }
    }
    private val createBackup=registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val data=outputBytes;outputBytes=null
        if(uri!=null&&data==null)error=EXPORT_INTERRUPTED
        if(uri!=null&&data!=null)lifecycleScope.launch {
            runCatching { withContext(Dispatchers.IO){requireNotNull(contentResolver.openOutputStream(uri)).use { it.write(data) }} }
                .onFailure { error=trDeviceMessage(arabicAppearance,"File could not be saved. Try another location.","تعذر حفظ الملف. جرّب مكاناً آخر.") }
            data.fill(0)
        } else data?.fill(0)
    }
    private val openBackup=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val action=inputHandler;inputHandler=null
        if(uri!=null&&action==null)error=FILE_IMPORT_INTERRUPTED
        if(uri!=null&&action!=null)lifecycleScope.launch {
            runCatching { withContext(Dispatchers.IO){requireNotNull(contentResolver.openInputStream(uri)).use { stream -> val out=java.io.ByteArrayOutputStream();val b=ByteArray(8192);while(true){val n=stream.read(b);if(n<0)break;require(out.size()+n<=inputLimit){"File exceeds supported size"};out.write(b,0,n)};out.toByteArray() }} }
                .onSuccess { action.invoke(it) }.onFailure { error=trDeviceMessage(arabicAppearance,"File could not be opened. The local ledger is unchanged.","تعذر فتح الملف. لم يتغير السجل المحلي.") }
        }
    }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        darkAppearance=(resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES
        when(val saved=savedInstanceState?.getString("interruptedAction")) {
            EXPORT_INTERRUPTED,IMPORT_INTERRUPTED,FILE_IMPORT_INTERRUPTED->error=saved
            else->if(savedInstanceState?.getBoolean("exportInterrupted")==true)error=EXPORT_INTERRUPTED
        }
        needsAccessSetup=getSharedPreferences(AccessPlan.preferences,MODE_PRIVATE).getInt("completed",0)<AccessPlan.version
        accessStep=savedInstanceState?.getInt("accessStep",-1)?:-1;accessSetupBusy=accessStep>=0
        // Hide financial content in screenshots, screen sharing and task-switcher previews by default.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent { MaterialTheme(colorScheme=vaultColorScheme(darkAppearance),typography=compactTypography(arabicAppearance)) {
            if(opening)Surface(Modifier.fillMaxSize()){Column(Modifier.padding(32.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){CircularProgressIndicator();Spacer(Modifier.height(24.dp));Text(trDeviceMessage(arabicAppearance,"Opening your ledger","جارٍ فتح السجل"))}}
            else if(openFailed)Surface(Modifier.fillMaxSize()) {
                Column(Modifier.padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp,Alignment.CenterVertically)) {
                    Text(trDeviceMessage(arabicAppearance,"Wallet unavailable","المحفظة غير متاحة"),
                        style=MaterialTheme.typography.headlineSmall,modifier=Modifier.testTag("wallet-unavailable").semantics { heading() })
                    Text(trDeviceMessage(arabicAppearance,
                        "Keep this installation and any encrypted backup. To recover, restore a verified backup on a separate device with its recovery secret.",
                        "احتفظ بالتطبيق الحالي وأي نسخة مشفرة. للاستعادة، افتح نسخة متحققة على جهاز آخر باستخدام عبارة الاستعادة."))
                    Button(onClick={openWallet(retry=true)}) { Text(trDeviceMessage(arabicAppearance,"Try again","حاول مجددًا")) }
                }
            }
            else if(locked)Surface(Modifier.fillMaxSize()){Column(Modifier.padding(32.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){Text("SaldoVault",style=MaterialTheme.typography.headlineLarge,modifier=Modifier.semantics { heading() });Text(trDeviceMessage(arabicAppearance,"Your private ledger","سجلك المالي الخاص"));Spacer(Modifier.height(24.dp));Button(onClick=::unlock){Text(trDeviceMessage(arabicAppearance,"Unlock","فتح"))};lockError?.let { Text(it) }}}
            else VaultUi(this,initialDark=darkAppearance)
            error?.let { message->AlertDialog(onDismissRequest={error=null},title={Text("SaldoVault",modifier=Modifier.semantics { heading() })},text={Text(when(message) {
                EXPORT_INTERRUPTED->trDeviceMessage(arabicAppearance,"Export interrupted. Export again.","توقّف التصدير. صدّر الملف من جديد.")
                IMPORT_INTERRUPTED->trDeviceMessage(arabicAppearance,"Import interrupted. Choose the backup again.","توقّف الاستيراد. اختر النسخة من جديد.")
                FILE_IMPORT_INTERRUPTED->trDeviceMessage(arabicAppearance,"Import interrupted. Choose the file again.","توقّف الاستيراد. اختر الملف من جديد.")
                PERMISSION_DENIED->trDeviceMessage(arabicAppearance,"Access was not granted. You can change it in Android app settings.","لم يُسمح بالوصول. يمكنك تغييره من إعدادات التطبيق في أندرويد.")
                else->message
            })},dismissButton={if(message==PERMISSION_DENIED)TextButton(onClick={error=null;appPermissionSettings()}){Text(trDeviceMessage(arabicAppearance,"Android settings","إعدادات أندرويد"))}},confirmButton={TextButton(onClick={error=null}){Text(if(arabicAppearance)"حسناً"else"OK")}}) }
        } }
    }
    override fun onSaveInstanceState(outState:Bundle){outState.putInt("accessStep",accessStep);outState.putString("interruptedAction",error?.takeIf { it==EXPORT_INTERRUPTED||it==IMPORT_INTERRUPTED||it==FILE_IMPORT_INTERRUPTED });super.onSaveInstanceState(outState)}
    override fun onResume(){super.onResume();permissionRevision++;runCatching { VaultJobs.refreshNow(this) };runCatching { com.saldovault.app.update.GithubUpdates.schedule(this) }}
    override fun onStart() {
        super.onStart()
        openWallet()
    }
    private fun openWallet(retry:Boolean=false) {
        if(retry)opening=true
        val revision=lockPreference.revision
        lifecycleScope.launch {
            val s=try {
                withContext(Dispatchers.IO) { (application as VaultApp).repository.metadata(listOf("setting")) }
            } catch(e:CancellationException) {
                throw e
            } catch(_:Exception) {
                openFailed=true
                opening=false
                return@launch
            }
            openFailed=false
            VaultJobs.refreshNow(this@MainActivity)
            arabicAppearance=s.setting("language","en")=="ar"
            darkAppearance=com.saldovault.core.AppearanceMode.fromStored(s.setting("theme","system")).isDark((resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES)
            // A delayed settings read must not undo a preference just changed in the UI.
            if(lockPreference.applySnapshot(revision,s.setting("appLock","false")=="true"))locked=lockPreference.enabled
            // WalletScreen applies protection from current observed state; this async snapshot can be stale.
            opening=false
        }
    }
    override fun onStop() {
        // Removing VaultUi also disposes unsaved picker/form state. Keep it when lock is off.
        if(lockPreference.enabled)locked=true
        super.onStop()
    }
    internal fun beginAppLockPreference(enabled:Boolean)=lockPreference.begin(enabled)
    internal fun finishAppLockPreference(token:Long,success:Boolean) {
        val applied=if(success)lockPreference.confirm(token)else lockPreference.reject(token)
        if(applied&&!lockPreference.enabled)locked=false
    }
    fun deviceHasLock()=getSystemService(KeyguardManager::class.java).isDeviceSecure
    private fun unlock() {
        val strong=BiometricManager.Authenticators.BIOMETRIC_STRONG
        val device=BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if(android.os.Build.VERSION.SDK_INT>=30&&BiometricManager.from(this).canAuthenticate(strong or device)==BiometricManager.BIOMETRIC_SUCCESS) {
            BiometricPrompt(this,ContextCompat.getMainExecutor(this),object:BiometricPrompt.AuthenticationCallback(){override fun onAuthenticationSucceeded(result:BiometricPrompt.AuthenticationResult){locked=false;lockError=null};override fun onAuthenticationError(code:Int,message:CharSequence){lockError=message.toString()}})
                .authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(trDeviceMessage(arabicAppearance,"Unlock SaldoVault","فتح SaldoVault")).setAllowedAuthenticators(strong or device).build())
        }else {
            @Suppress("DEPRECATION") val intent=getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent("SaldoVault",trDeviceMessage(arabicAppearance,"Unlock your private ledger","فتح السجل الخاص"))
            if(intent!=null)credential.launch(intent)else lockError=trDeviceMessage(arabicAppearance,"Set a device PIN or biometric lock in Android settings first.","فعّل رمز قفل الهاتف أو البصمة في إعدادات أندرويد أولاً.")
        }
    }
    private fun rememberRequested(names:List<String>){val editor=getSharedPreferences(AccessPlan.preferences,MODE_PRIVATE).edit();names.forEach {editor.putBoolean("requested:$it",true)};editor.apply()}
    private fun appPermissionSettings(){startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:$packageName")))}
    private fun requestFeaturePermissions(names:List<String>) {
        if(accessSetupBusy)return
        val missing=names.filter {checkSelfPermission(it)!=PackageManager.PERMISSION_GRANTED}
        if(missing.isEmpty())return
        // A past denial cannot identify today's one-time or Settings permission choice.
        rememberRequested(missing);permissions.launch(missing.toTypedArray())
    }
    fun requestSms()=requestFeaturePermissions(listOf(Manifest.permission.RECEIVE_SMS,Manifest.permission.READ_SMS))
    fun requestNotifications(){
        if(!getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()&&(android.os.Build.VERSION.SDK_INT<33||checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED))appPermissionSettings()
        else if(android.os.Build.VERSION.SDK_INT>=33)requestFeaturePermissions(listOf(Manifest.permission.POST_NOTIFICATIONS))
    }
    fun requestMicrophone()=requestFeaturePermissions(listOf(Manifest.permission.RECORD_AUDIO))
    internal fun startVoiceNote(language:String="auto",onFailure: (String) -> Unit) {
        if (accessSetupBusy) return
        val start = {
            try {
                startForegroundService(Intent(this, com.saldovault.app.speech.DiaryService::class.java)
                    .setAction("start").putExtra("arabic", arabicAppearance)
                    .putExtra(com.saldovault.app.speech.VoiceLanguage.extra,language))
            } catch (_: Exception) {
                onFailure("Microphone capture interrupted")
            }
            Unit
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start()
        else if (onMicrophoneGranted == null) {
            onMicrophoneGranted = start
            requestMicrophone()
        }
    }
    fun drive(selectAccount:Boolean=false,action:(String)->Unit) {
        if(onToken!=null)return
        onToken=action
        if(selectAccount) {
            try { chooseDriveAccount.launch(android.accounts.AccountManager.newChooseAccountIntent(null,null,arrayOf("com.google"),null,null,null,null)) }
            catch(e:Exception){authFailure(e)}
        }else authorizeDrive(DriveAccess.savedAccount(this),action)
    }
    private fun authorizeDrive(account:android.accounts.Account?,action:(String)->Unit) {
        try {
            Identity.getAuthorizationClient(this).authorize(DriveAccess.request(account)).addOnSuccessListener { result ->
                if(onToken!==action)return@addOnSuccessListener
                if(isDestroyed){onToken=null;return@addOnSuccessListener}
                try {
                    if(result.hasResolution()) {
                        val pending=result.pendingIntent
                        if(pending==null)authFailure()else authorize.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                    }else {
                        val token=result.accessToken;val continuation=onToken;onToken=null
                        if(token.isNullOrBlank())authFailure()else continuation?.invoke(token)
                    }
                }catch(e:Exception){authFailure(e)}
            }.addOnFailureListener { if(onToken===action)authFailure(it) }
        }catch(e:Exception){authFailure(e)}
    }
    fun exportFile(bytes:ByteArray,name:String){lifecycleScope.launch { outputBytes=bytes;createBackup.launch(name) }}
    fun exportBackup(bytes:ByteArray)=exportFile(bytes,"SaldoVault-${java.time.LocalDate.now()}.svbackup")
    fun importBackup(action:(ByteArray)->Unit){inputLimit=128*1024*1024+52;inputHandler=action;openBackup.launch(arrayOf("application/octet-stream","*/*"))}
    fun importCsv(action:(String)->Unit){inputLimit=8*1024*1024;inputHandler={bytes->try { action(java.nio.charset.StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()) }catch(e:java.nio.charset.CharacterCodingException){error=trDeviceMessage(arabicAppearance,"This CSV must use UTF-8 text. Export it as UTF-8 and try again.","يجب حفظ ملف CSV بترميز UTF-8 ثم المحاولة مجدداً.")}finally{bytes.fill(0)}};openBackup.launch(arrayOf("text/csv","text/comma-separated-values","text/plain","application/csv","*/*"))}
    fun exportArchive(file:java.io.File,zone:java.time.ZoneId,onSaved:()->Unit={},onReturn:()->Unit={})=lifecycleScope.launch {
        if(picker.export!=null) { file.delete(); return@launch }
        picker.export=BackupPickerState.Export(file,onReturn,onSaved)
        try { createArchive.launch("SaldoVault-${java.time.Instant.now().toString().replace(':','-')}.svbackup") }
        catch(_:Exception) {
            picker.export=null;file.delete();onReturn()
            error=trDeviceMessage(arabicAppearance,"Android's file picker is unavailable. Reopen the app and try again.","محدد ملفات أندرويد غير متاح. أعد فتح التطبيق وحاول مجدداً.")
        }
    }
    fun importArchive(onReturn:()->Unit={},action:(java.io.File)->Unit) {
        if(picker.restore!=null)return
        picker.restore=BackupPickerState.Restore(action,onReturn)
        try { openArchive.launch(arrayOf("*/*")) }
        catch(_:Exception) {
            picker.restore=null;onReturn()
            error=trDeviceMessage(arabicAppearance,"Android's file picker is unavailable. Reopen the app and try again.","محدد ملفات أندرويد غير متاح. أعد فتح التطبيق وحاول مجدداً.")
        }
    }
}
