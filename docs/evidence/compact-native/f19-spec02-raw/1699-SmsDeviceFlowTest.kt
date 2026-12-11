package com.saldovault.app

import android.Manifest
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.CaptureService
import com.saldovault.core.*
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Explicit host-driven phases. Inject synthetic SMS using emulator console, never a real recipient. */
@RunWith(AndroidJUnit4::class)
class SmsDeviceFlowTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val sender="+15551234567"
    private val body="Paid EGP 250 with debit card ending 4821 at LocalCafe QA"
    @Test fun deniedHistoryDoesNotReadOrPost()=runBlocking {
        assertNotEquals(PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(Manifest.permission.READ_SMS))
        val before=repo.snapshot().entries.size
        assertTrue(runCatching { CaptureService(repo).importEnabledMessages(context) }.isFailure)
        assertEquals(before,repo.snapshot().entries.size)
    }
    @Test fun prepareReceiverFixture()=runBlocking {
        repo.seed();repo.createAccount("QA SMS bank",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.DEBIT,"4821","qa-sms-bank")
        repo.dao.document(DocumentRow("sender:qa-device","sender",JSONObject().put("sender",sender).put("enabled",true).toString()))
        CaptureService(repo).approveTemplate(sender,body,"qa-sms-bank",Currency.EGP,EntryKind.EXPENSE,"food")
        val permissions=context.packageManager.getPackageInfo(context.packageName,PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toSet()
        assertTrue(Manifest.permission.READ_SMS in permissions&&Manifest.permission.RECEIVE_SMS in permissions)
        assertFalse(Manifest.permission.SEND_SMS in permissions);assertFalse("android.permission.WRITE_SMS" in permissions)
        assertEquals(100000L,repo.snapshot().balance("qa-sms-bank"))
    }
    @Test fun verifyFirstPlatformMessageWasCaptured()=runBlocking {
        withTimeout(90000){while(repo.snapshot().balance("qa-sms-bank")!=75000L)delay(500)}
        val s=repo.snapshot();assertEquals(1,s.entries.count { it.note==body&&it.kind==EntryKind.EXPENSE });assertTrue(s.docs("source").any { JSONObject(it.payload).optString("sender")==sender })
    }
    @Test fun verifyDuplicateAndReadOnlyProviderImport()=runBlocking {
        fun originals():List<String> {
            val result=mutableListOf<String>()
            context.contentResolver.query(Telephony.Sms.Inbox.CONTENT_URI,arrayOf("body"),"address = ?",arrayOf(sender),"date ASC")!!.use { c->while(c.moveToNext())result+=c.getString(0) }
            return result
        }
        withTimeout(90000){while(originals().size<2)delay(100)}
        val before=originals();assertTrue(before.size>=2)
        // Instrumentation can interrupt a broadcast; import must recover its retained original.
        CaptureService(repo).importEnabledMessages(context)
        assertTrue(repo.snapshot().docs("candidate").any { JSONObject(it.payload).getString("text")==body })
        assertEquals(before,originals());assertEquals(75000L,repo.snapshot().balance("qa-sms-bank"));assertEquals(1,repo.snapshot().entries.count { it.note==body&&it.kind==EntryKind.EXPENSE })
    }
}
