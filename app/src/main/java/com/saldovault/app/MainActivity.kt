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
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.biometric.BiometricPrompt
import androidx.biometric.BiometricManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.auth.api.identity.Identity
import com.saldovault.app.integration.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity:FragmentActivity() {
    private var onToken:((String)->Unit)?=null
    private var locked by mutableStateOf(true)
    private var opening by mutableStateOf(true)
    private val lockPreference=LockPreferenceState()
    private var lockError by mutableStateOf<String?>(null)
    private var error by mutableStateOf<String?>(null)
    private var darkAppearance by mutableStateOf(true)
    private val authorize=registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val action=onToken;onToken=null
        runCatching { requireNotNull(Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(result.data).accessToken) }
            .onSuccess { action?.invoke(it) }.onFailure { error="Google Drive authorization was cancelled or failed. Your existing copies are unchanged." }
    }
    private val credential=registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { if(it.resultCode==RESULT_OK){locked=false;lockError=null}else lockError="Unlock cancelled. Try again." }
    private val permissions=registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants -> if(grants.values.any { !it })error="Permission was not granted. You can continue entering records manually." }
    private var outputBytes:ByteArray?=null
    private var inputHandler:((ByteArray)->Unit)?=null
    private var inputLimit=128*1024*1024+52
    private var outputFile:java.io.File?=null
    private var fileHandler:((java.io.File)->Unit)?=null
    private val createArchive=registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri->
        val file=outputFile;outputFile=null
        if(file!=null)lifecycleScope.launch(Dispatchers.IO) {
            try { if(uri!=null)requireNotNull(contentResolver.openOutputStream(uri)).use { out->file.inputStream().use { it.copyTo(out) } } }
            catch(e:Exception){withContext(Dispatchers.Main){error="Backup file could not be saved"}}
            finally { file.delete() }
        }
    }
    private val openArchive=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri->
        val action=fileHandler;fileHandler=null
        if(uri!=null&&action==null)error="Import interrupted. Choose the backup again. / توقّف الاستيراد. اختر النسخة من جديد."
        if(uri!=null&&action!=null)lifecycleScope.launch(Dispatchers.IO) {
            val file=java.io.File.createTempFile("incoming-",".svbackup",cacheDir)
            try {
                requireNotNull(contentResolver.openInputStream(uri)).use { input->file.outputStream().use { out->
                    val buffer=ByteArray(65536);var total=0L
                    while(true) {
                        val n=input.read(buffer)
                        if(n<0) { break }
                        total+=n
                        require(total<=com.saldovault.core.FramedBackup.MAX_BYTES+4*1024*1024)
                        out.write(buffer,0,n)
                    }
                } }
                withContext(Dispatchers.Main){action.invoke(file)}
            }catch(e:Exception){file.delete();withContext(Dispatchers.Main){error="Backup could not be opened"}}
        }
    }
    private val createBackup=registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val data=outputBytes;outputBytes=null
        if(uri!=null&&data!=null)lifecycleScope.launch {
            runCatching { withContext(Dispatchers.IO){requireNotNull(contentResolver.openOutputStream(uri)).use { it.write(data) }} }
                .onFailure { error="File could not be saved. Try another location." }
            data.fill(0)
        } else data?.fill(0)
    }
    private val openBackup=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val action=inputHandler;inputHandler=null
        if(uri!=null&&action==null)error="Import interrupted. Choose the file again. / توقّف الاستيراد. اختر الملف من جديد."
        if(uri!=null&&action!=null)lifecycleScope.launch {
            runCatching { withContext(Dispatchers.IO){requireNotNull(contentResolver.openInputStream(uri)).use { stream -> val out=java.io.ByteArrayOutputStream();val b=ByteArray(8192);while(true){val n=stream.read(b);if(n<0)break;require(out.size()+n<=inputLimit){"File exceeds supported size"};out.write(b,0,n)};out.toByteArray() }} }
                .onSuccess { action.invoke(it) }.onFailure { error="File could not be opened. The local ledger is unchanged." }
        }
    }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        // Hide financial content in screenshots, screen sharing and task-switcher previews by default.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent { MaterialTheme(colorScheme=vaultColorScheme(darkAppearance)) {
            if(opening)Surface(Modifier.fillMaxSize()){Column(Modifier.padding(32.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){CircularProgressIndicator();Spacer(Modifier.height(24.dp));Text("Opening your ledger · جارٍ فتح السجل")}}
            else if(locked)Surface(Modifier.fillMaxSize()){Column(Modifier.padding(32.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){Text("SaldoVault",style=MaterialTheme.typography.headlineLarge);Text("Your private ledger · سجلك المالي الخاص");Spacer(Modifier.height(24.dp));Button(onClick=::unlock){Text("Unlock / فتح")};lockError?.let { Text(it) }}}
            else VaultUi(this)
            error?.let { message->AlertDialog(onDismissRequest={error=null},title={Text("SaldoVault")},text={Text(message)},confirmButton={TextButton(onClick={error=null}){Text("OK / حسناً")}}) }
        } }
    }
    override fun onStart() {
        super.onStart()
        VaultJobs.refreshNow(this)
        val revision=lockPreference.revision
        lifecycleScope.launch {
            val s=withContext(Dispatchers.IO){(application as VaultApp).repository.snapshot()}
            darkAppearance=s.setting("theme","dark").let { it=="dark"||it=="system"&&(resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES }
            // A delayed settings read must not undo a preference just changed in the UI.
            if(lockPreference.applySnapshot(revision,s.setting("appLock","false")=="true"))locked=lockPreference.enabled
            if(s.setting("privacyScreen","true")=="true")window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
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
                .authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Unlock SaldoVault / فتح").setAllowedAuthenticators(strong or device).build())
        }else {
            @Suppress("DEPRECATION") val intent=getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent("SaldoVault","Unlock your private ledger / فتح السجل الخاص")
            if(intent!=null)credential.launch(intent)else lockError="Set a device PIN or biometric lock in Android settings first."
        }
    }
    fun requestSms(){permissions.launch(arrayOf(Manifest.permission.RECEIVE_SMS,Manifest.permission.READ_SMS))}
    fun requestNotifications(){if(android.os.Build.VERSION.SDK_INT>=33)permissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))}
    fun requestMicrophone(){permissions.launch(arrayOf(Manifest.permission.RECORD_AUDIO))}
    fun drive(action:(String)->Unit) {
        onToken=action
        Identity.getAuthorizationClient(this).authorize(DriveAccess.request()).addOnSuccessListener { result ->
            if(result.hasResolution())authorize.launch(IntentSenderRequest.Builder(result.pendingIntent!!.intentSender).build())
            else { val token=result.accessToken;onToken=null;if(token!=null)action(token)else error="Google Drive did not grant an access token." }
        }.addOnFailureListener { onToken=null;error="Google Drive could not connect. Check the app OAuth registration, connection and Google account." }
    }
    fun exportFile(bytes:ByteArray,name:String){lifecycleScope.launch { outputBytes=bytes;createBackup.launch(name) }}
    fun exportBackup(bytes:ByteArray)=exportFile(bytes,"SaldoVault-${java.time.LocalDate.now()}.svbackup")
    fun importBackup(action:(ByteArray)->Unit){inputLimit=128*1024*1024+52;inputHandler=action;openBackup.launch(arrayOf("application/octet-stream","*/*"))}
    fun importCsv(action:(String)->Unit){inputLimit=8*1024*1024;inputHandler={bytes->try { action(java.nio.charset.StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()) }catch(e:java.nio.charset.CharacterCodingException){error="This CSV must use UTF-8 text. Export it as UTF-8 and try again. / يجب حفظ ملف CSV بترميز UTF-8 ثم المحاولة مجددًا."}finally{bytes.fill(0)}};openBackup.launch(arrayOf("text/csv","text/comma-separated-values","text/plain","application/csv","*/*"))}
    fun exportArchive(file:java.io.File){lifecycleScope.launch { outputFile?.delete();outputFile=file;createArchive.launch("SaldoVault-${java.time.LocalDate.now(java.time.ZoneId.of("Africa/Cairo"))}.svbackup") }}
    fun importArchive(action:(java.io.File)->Unit){fileHandler=action;openArchive.launch(arrayOf("application/octet-stream","*/*"))}
}
