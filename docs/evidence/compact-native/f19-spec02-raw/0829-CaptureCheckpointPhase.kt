package com.saldovault.app

import android.Manifest
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Final read-only archive before explicitly replacing this owned synthetic app fixture. */
class CaptureCheckpointPhase {
    @Test fun archiveQualifiedCaptureWallet():Unit=runBlocking {
        val instrumentation=InstrumentationRegistry.getInstrumentation();val context=instrumentation.targetContext
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val repo=(context.applicationContext as VaultApp).repository;val state=repo.snapshot()
        val account=state.userAccounts().single();assertEquals("Compact bank",account.name);assertEquals("EGP",account.currency)
        assertEquals(8,state.entries.size);assertEquals(8750L,state.balance(account.id));assertTrue(state.docs("candidate").isEmpty())
        assertEquals("ar",state.setting("language","en"))
        for(p in listOf(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS))assertNotEquals(p,PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(p))
        val expected=requireNotNull(InstrumentationRegistry.getArguments().getString("expectedWalletFingerprint"));require(Regex("[0-9a-f]{64}").matches(expected));assertEquals(expected,repo.fingerprint())
        val folder=File(context.filesDir,"qa-capture-checkpoint/final");check(!folder.exists()&&folder.mkdirs())
        val bytes=repo.exportJson();try { File(folder,"wallet.json").writeBytes(bytes) }finally { bytes.fill(0) }
        assertEquals(expected,repo.fingerprint())
        File(folder,"readback.json").writeText(JSONObject().put("verified",true).put("entries",8).put("balanceMinor",8750).put("optionalPermissionsDenied",true).put("fingerprint",expected).put("exportDidNotMutateWallet",true).toString(2))
    }
}
