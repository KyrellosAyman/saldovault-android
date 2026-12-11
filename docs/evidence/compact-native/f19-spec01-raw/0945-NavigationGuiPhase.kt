package com.saldovault.app

import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Run prepare and verify separately around read-only GUI/cold-launch journeys. */
class NavigationGuiPhase {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private fun target():File {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val state=runBlocking { repo.snapshot() }
        check(state.userAccounts().map { it.id }.toSet()==setOf("survey-egp","survey-eur"))
        check(state.entries.map { it.idempotencyKey }.toSet()==setOf("opening:survey-egp","opening:survey-eur","survey-lunch-v1"))
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        require(Regex("[a-z0-9-]{1,24}").matches(label))
        return File(context.filesDir,"qa-navigation-gui/$label.json").also { it.parentFile!!.mkdirs() }
    }
    @Test fun prepare():Unit=runBlocking {
        val file=target();check(!file.exists())
        repo.db.withTransaction {
            val appearance=JSONObject()
            for(key in listOf("language","theme"))appearance.put(key,repo.dao.document("setting:$key")?.let { JSONObject().put("payload",it.payload).put("updatedAt",it.updatedAt) }?:JSONObject.NULL)
            file.writeText(JSONObject().put("appearance",appearance).put("fingerprint",repo.fingerprint()).toString())
        }
        repo.setting("language","en");repo.setting("theme","dark")
    }
    @Test fun verify():Unit=runBlocking {
        val file=target();val before=JSONObject(file.readText())
        val appearance=before.getJSONObject("appearance")
        repo.db.withTransaction {
            for(key in listOf("language","theme"))if(appearance.isNull(key))repo.dao.deleteDocument("setting:$key")else appearance.getJSONObject(key).let { repo.dao.document(DocumentRow("setting:$key","setting",it.getString("payload"),it.getLong("updatedAt"))) }
        }
        assertEquals("GUI changed money or unrelated rows",before.getString("fingerprint"),repo.fingerprint())
        File(file.parentFile,file.nameWithoutExtension+"-verified.json").writeText(JSONObject().put("fullWalletUnchanged",true).put("fingerprint",repo.fingerprint()).toString())
    }
}
