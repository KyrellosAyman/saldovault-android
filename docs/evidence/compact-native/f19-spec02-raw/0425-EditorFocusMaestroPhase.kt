package com.saldovault.app

import android.content.pm.ApplicationInfo
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Ordered prepare/GUI/verify on the existing synthetic setup wallet; no financial writes. */
class EditorFocusMaestroPhase {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private fun label():String {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(context.packageManager.getPackageInfo(context.packageName,0).longVersionCode==25L)
        return requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel")).also { require(Regex("[a-z0-9-]{1,24}").matches(it)) }
    }
    @Test fun prepareEditorJourney():Unit=runBlocking {
        val file=File(context.filesDir,"qa-ux01-focus-maestro-${label()}.json");check(!file.exists())
        val s=repo.snapshot();assertEquals("ar",s.setting("language","en"));assertEquals("dark",s.setting("theme","dark"))
        assertEquals("true",s.setting("privacyScreen","true"));assertEquals("false",s.setting("appLock","false"))
        assertEquals(1,s.entries.size);assertEquals(1234L,s.balance(s.userAccounts().single { it.name=="PERM04 Euro cash" }.id))
        val before=repo.db.withTransaction {
            val row=repo.dao.document("setting:privacyScreen")
            JSONObject().put("fingerprint",repo.fingerprint()).put("privacy",if(row==null)JSONObject.NULL else JSONObject().put("payload",row.payload).put("updatedAt",row.updatedAt))
        }
        file.writeText(before.toString())
    }
    @Test fun verifyEditorJourney():Unit=runBlocking {
        val id=label();val result=File(context.filesDir,"qa-ux01-focus-maestro-$id-verified.json");check(!result.exists())
        val before=JSONObject(File(context.filesDir,"qa-ux01-focus-maestro-$id.json").readText())
        repo.db.withTransaction {
            assertEquals("true",repo.snapshot().setting("privacyScreen","true"))
            // Restore only the owned screenshot preference timestamp; any other write rolls back.
            if(before.isNull("privacy"))repo.dao.deleteDocument("setting:privacyScreen")
            else { val row=before.getJSONObject("privacy");repo.dao.document(DocumentRow("setting:privacyScreen","setting",row.getString("payload"),row.getLong("updatedAt"))) }
            assertEquals("Editor journey changed wallet data",before.getString("fingerprint"),repo.fingerprint())
        }
        result.writeText(JSONObject().put("verified",true).put("fullWalletFingerprintUnchanged",true).put("financialWrites",0).put("privacyProtectionRestored",true).toString())
    }
}
