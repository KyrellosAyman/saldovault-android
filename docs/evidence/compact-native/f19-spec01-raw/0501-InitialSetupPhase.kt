package com.saldovault.app

import android.Manifest
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Explicit prepare/GUI/cold-reopen/readback on the empty PERM04 synthetic fixture. */
class InitialSetupPhase {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val before get()=File(context.filesDir,"qa-perm04-before.json")
    private fun guard() {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE!=0)
        listOf(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS).forEach {
            assertNotEquals("Optional permission must remain denied: $it",PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(it))
        }
    }
    @Test fun prepareEmptySetup():Unit=runBlocking {
        guard();check(!before.exists());repo.seed();val s=repo.snapshot()
        assertTrue(s.userAccounts().isEmpty());assertTrue(s.entries.isEmpty())
        assertEquals("en",s.setting("language","en"));assertEquals("EGP",s.setting("currency","EGP"))
        val bytes=repo.exportJson();try { before.writeBytes(bytes) }finally { bytes.fill(0) }
        context.getSharedPreferences(AccessPlan.preferences,0).edit().clear().commit()
    }
    @Test fun verifyFirstAccountAndPreferences():Unit=runBlocking {
        guard();val original=JSONObject(before.readText());val s=repo.snapshot()
        assertEquals("ar",s.setting("language","en"));assertEquals("EUR",s.setting("currency","EGP"));assertEquals("UTC",s.homeZone().id)
        assertEquals(AccessPlan.version,context.getSharedPreferences(AccessPlan.preferences,0).getInt("completed",0))
        val account=s.userAccounts().single();assertEquals("PERM04 Euro cash",account.name);assertEquals("EUR",account.currency);assertEquals(1234L,s.balance(account.id))
        val instrument=s.docs("instrument").single();assertEquals("instrument:${account.id}",instrument.id)
        val method=JSONObject(instrument.payload);assertEquals(account.id,method.getString("account"));assertEquals("CASH",method.getString("method"));assertTrue(method.isNull("suffix"));assertEquals(0,method.getJSONArray("aliases").length())
        assertEquals(1,s.entries.size);val opening=s.entries.single();assertEquals(EntryKind.OPENING,opening.kind)
        assertEquals(listOf(Posting(account.id,1234,Currency.EUR),Posting("equity:EUR",-1234,Currency.EUR)).sortedBy { it.accountId },opening.postings.sortedBy { it.accountId })
        val oldAccounts=original.getJSONArray("accounts").objects()
        assertEquals(oldAccounts.map { it.toString() }.sorted(),s.accounts.filter { it.id!=account.id }.map { JSONObject().put("id",it.id).put("name",it.name).put("currency",it.currency).put("type",it.type).put("archived",it.archived).toString() }.sorted())
        val allowed=setOf("setting:language","setting:currency","setting:homeTimezone","setting:privacyScreen")
        fun row(j:JSONObject)=listOf(j.getString("id"),j.getString("kind"),j.getString("payload"),j.getLong("updatedAt").toString())
        val oldDocs=original.getJSONArray("documents").objects().filter { it.getString("id") !in allowed }.map(::row).sortedBy { it[0] }
        val nowDocs=s.documents.filter { it.id !in allowed&&it.kind!="device"&&!it.id.startsWith("device:")&&it.kind!="instrument" }.map { listOf(it.id,it.kind,it.payload,it.updatedAt.toString()) }.sortedBy { it[0] }
        assertEquals(oldDocs,nowDocs)
        val report=JSONObject().put("verified",true).put("accounts",1).put("entries",1).put("currency","EUR").put("minor",1234).put("language","ar").put("zone","UTC").put("optionalPermissionsDenied",true).put("originalSeedRowsPreserved",true)
        File(context.filesDir,"qa-perm04-result.json").writeText(report.toString())
    }
}
