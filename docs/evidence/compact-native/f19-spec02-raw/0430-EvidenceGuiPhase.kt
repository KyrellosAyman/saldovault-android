package com.saldovault.app

import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Ordered native guards around the external Maestro journey. */
class EvidenceGuiPhase {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private fun file():File {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(runBlocking { repo.snapshot().userAccounts().all { it.id.startsWith("f08-") } })
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        require(Regex("[a-z0-9-]{1,24}").matches(label))
        return File(context.filesDir,"qa-evidence/gui-$label.json")
    }
    @Test fun prepare()=runBlocking {
        val target=file();check(!target.exists())
        repo.setting("language","en");repo.setting("theme","dark")
        if(repo.snapshot().docs("candidate").isEmpty()) {
            check(repo.dao.document("capture-link:f08-review")==null)
            val original=JSONObject(repo.dao.document("source:f08-review")!!.payload)
            repo.dao.document(DocumentRow("f08-review","candidate",JSONObject().put("text",original.getString("text")).put("evidence","source:f08-review").put("account","f08-bank").put("category","food").put("kind","EXPENSE").put("minor",1250).put("currency","EGP").put("occurredAt",java.time.Instant.now().minusSeconds(3600).toEpochMilli()).put("issues",org.json.JSONArray().put("possible_duplicate")).toString()))
        }
        check(repo.snapshot().docs("candidate").size==1)
        val settings=JSONObject()
        for(key in listOf("language","theme"))repo.dao.document("setting:$key")!!.let { row->settings.put(key,JSONObject().put("payload",row.payload).put("updatedAt",row.updatedAt)) }
        target.writeText(JSONObject().put("settings",settings).put("fingerprint",repo.fingerprint()).toString())
    }
    @Test fun verify()=runBlocking {
        val target=file();val before=JSONObject(target.readText())
        repo.db.withTransaction {
            for(key in listOf("language","theme"))before.getJSONObject("settings").getJSONObject(key).let { row->repo.dao.document(DocumentRow("setting:$key","setting",row.getString("payload"),row.getLong("updatedAt"))) }
            assertEquals("Maestro changed money or original sources",before.getString("fingerprint"),repo.fingerprint())
        }
        File(target.parentFile,target.nameWithoutExtension+"-verified.json").writeText(JSONObject().put("fullWalletUnchanged",true).put("fingerprint",repo.fingerprint()).toString())
    }
    @Test fun protectAfterQa()=runBlocking {
        val target=file();check(!target.exists())
        val before=repo.snapshot();repo.setting("privacyScreen","true")
        val scenario=androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java)
        try {
            var secure=false;val end=android.os.SystemClock.uptimeMillis()+30000
            while(!secure&&android.os.SystemClock.uptimeMillis()<end) {
                scenario.onActivity { secure=it.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE!=0 }
                android.os.SystemClock.sleep(100)
            }
            assertTrue("Privacy screen was not restored",secure)
            assertEquals(before.entries,repo.snapshot().entries)
            assertEquals(before.docs("source"),repo.snapshot().docs("source"))
            target.writeText(JSONObject().put("secure",true).put("entriesUnchanged",true).put("originalsUnchanged",true).put("fingerprint",repo.fingerprint()).toString())
        }finally { scenario.close() }
    }
}
