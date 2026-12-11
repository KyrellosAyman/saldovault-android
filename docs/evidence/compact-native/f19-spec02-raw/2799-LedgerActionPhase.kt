package com.saldovault.app

import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.withTransaction
import com.saldovault.app.data.*
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Ordered prepare/Maestro/verify phases, never an unordered whole-class suite. */
class LedgerActionPhase {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private fun label():String {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(context.packageManager.getPackageInfo(context.packageName,0).longVersionCode==23L)
        return requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel")).also { require(Regex("[a-z0-9-]{1,24}").matches(it)) }
    }
    @Test fun prepareNativeActions():Unit=runBlocking {
        val file=File(context.filesDir,"qa-ux01b-actions-${label()}.json");check(!file.exists()) { "Use a fresh evaluation label" }
        withTimeout(20000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        val s=repo.snapshot();check(s.setting("language","en")=="en"&&s.setting("theme","dark")=="dark"&&s.setting("appLock","false")=="false"&&s.setting("privacyScreen","true")=="false")
        val before=repo.db.withTransaction {
            val settings=JSONObject()
            for(key in listOf("language","theme")) {
                val row=repo.dao.document("setting:$key")
                settings.put(key,if(row==null)JSONObject.NULL else JSONObject().put("payload",row.payload).put("updatedAt",row.updatedAt))
            }
            JSONObject().put("kind","ledger-actions/v2").put("settings",settings).put("fingerprint",repo.fingerprint())
        }
        file.writeText(before.toString())
    }
    @Test fun verifyNativeActions():Unit=runBlocking {
        val id=label();val file=File(context.filesDir,"qa-ux01b-actions-$id.json");check(file.isFile)
        val result=File(context.filesDir,"qa-ux01b-actions-$id-verified.json");check(!result.exists())
        val before=JSONObject(file.readText());check(before.getString("kind")=="ledger-actions/v2")
        val current=repo.snapshot();check(current.setting("language","en")=="en"&&current.setting("theme","dark")=="dark")
        val currentRows=listOf("language","theme").associateWith { key->current.documents.singleOrNull { it.id=="setting:$key" } }
        withContext(NonCancellable) { repo.db.withTransaction {
            // Appearance choices rewrite timestamps; restore only these owned fixture rows.
            val settings=before.getJSONObject("settings")
            check(currentRows.all { (key,row)->repo.dao.document("setting:$key")==row }) { "Appearance changed during verification" }
            for(key in listOf("language","theme")) {
                if(settings.isNull(key))repo.dao.deleteDocument("setting:$key")
                else { val row=settings.getJSONObject(key);repo.dao.document(DocumentRow("setting:$key","setting",row.getString("payload"),row.getLong("updatedAt"))) }
            }
            assertEquals("Native action journey changed non-fixture data",before.getString("fingerprint"),repo.fingerprint())
        } }
        result.writeText(JSONObject().put("verified",true).put("full_wallet_fingerprint_unchanged",true).toString())
    }
    @Test fun recoverFailedManualControl():Unit=runBlocking {
        val id=label();val args=InstrumentationRegistry.getArguments()
        val suffix=requireNotNull(args.getString("fixtureSuffix"));require(Regex("[0-9a-f]{8}").matches(suffix))
        val expected=requireNotNull(args.getString("expectedFingerprint"));require(Regex("[0-9a-f]{64}").matches(expected))
        val file=File(context.filesDir,"qa-ux01d-recovery-$id.json");check(!file.exists())
        val text="Paid EGP 25 for lunch at QuickCaptureQA $suffix en dark"
        val result=withContext(NonCancellable) { repo.db.withTransaction {
            val snapshot=repo.snapshot();val source=snapshot.docs("source").single { JSONObject(it.payload).optString("text")==text }
            check(JSONObject(source.payload).getString("sourceId").startsWith("manual-text:"))
            check(snapshot.entries.none { it.evidenceId==source.id }) { "Cannot remove evidence of a posted entry" }
            val candidates=snapshot.docs("candidate").filter { JSONObject(it.payload).getString("evidence")==source.id }
            check(candidates.all { it.id.startsWith("candidate:${source.id}:") })
            val owned=listOf(source)+candidates
            check(owned.all { repo.dao.document(it.id)==it })
            owned.forEach { repo.dao.deleteDocument(it.id) }
            assertEquals("Owned-fixture recovery must restore the original full wallet",expected,repo.fingerprint())
            JSONObject().put("verified",true).put("original_full_fingerprint_restored",true).put("owned_source_removed",1).put("owned_candidates_removed",candidates.size)
        } }
        file.writeText(result.toString())
    }
}
