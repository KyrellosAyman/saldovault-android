package com.saldovault.app

import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.Instant

/** Explicit prepare, real Maestro navigation/save, then exact readback on a new scale AVD. */
class LedgerScaleMaestroPhase {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private fun marker():File {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(context.packageManager.getPackageInfo(context.packageName,0).longVersionCode==25L)
        check(InstrumentationRegistry.getArguments().getString("scaleFixture")=="led04-empty-scale-avd")
        return File(context.filesDir,"qa-led04-scale-prepared.json")
    }
    @Test fun prepareEmptyScaleWallet():Unit=runBlocking {
        val file=marker();check(!file.exists()) { "Scale fixture already prepared; preserve its evidence" }
        repo.seed();val initial=repo.snapshot();check(initial.entries.isEmpty()&&initial.userAccounts().isEmpty()) { "A new empty synthetic wallet is required" }
        repo.setting("language","en");repo.setting("theme","dark");repo.setting("currency","EGP");repo.setting("privacyScreen","false");repo.setting("appLock","false")
        val synchronous=repo.db.openHelper.writableDatabase.query("PRAGMA synchronous").use { c->check(c.moveToFirst());c.getInt(0) };assertEquals(2,synchronous)
        repo.createAccount("LED04 Scale cash",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.CASH,null,"bank")
        repo.seedLedgerScale(Instant.parse("2026-10-24T12:00:00Z"),1,100000)
        val state=repo.snapshot();assertEquals(110001,state.entries.size);assertEquals(10000L,state.balance("bank"))
        assertEquals(90000L,FinancialReports.total(state.accounts.map { it.domain() },state.entries,emptyList(),AccountType.EXPENSE,Currency.EGP).amount.minor)
        file.writeText(JSONObject().put("entries",110001).put("cashMinor",10000).put("expenseMinor",90000).put("synchronous",synchronous).toString())
    }
    @Test fun verifySingleVisibleScaleCommit():Unit=runBlocking {
        val file=marker();check(file.isFile);val output=File(context.filesDir,"qa-led04-scale-verified.json");check(!output.exists())
        val state=repo.snapshot();assertEquals("en",state.setting("language","en"));assertEquals("dark",state.setting("theme","dark"));assertEquals(110002,state.entries.size)
        val payment=state.entries.single { it.note=="LED04 visible scale purchase" };assertEquals(EntryKind.EXPENSE,payment.kind)
        assertEquals(listOf(Posting("bank",-123,Currency.EGP),Posting("food:EGP",123,Currency.EGP,"food:EGP")).sortedBy { it.accountId },payment.postings.sortedBy { it.accountId })
        val originals=state.entries.filter { it.id!=payment.id };assertEquals(110001,originals.size);assertEquals(100000,originals.count { it.id.startsWith("scale:") });assertEquals(10000,originals.count { it.id.startsWith("undo:") })
        for(e in originals) {
            if(e.kind==EntryKind.OPENING){assertEquals("opening:bank",e.idempotencyKey);assertEquals("Opening balance",e.note);assertEquals(listOf(Posting("bank",100000,Currency.EGP),Posting("equity:EGP",-100000,Currency.EGP)).sortedBy { it.accountId },e.postings.sortedBy { it.accountId });continue}
            assertNull(e.fxSnapshotId);assertNull(e.evidenceId)
            val reversal=e.id.startsWith("undo:");val n=e.id.substringAfter(':').toInt();assertEquals(e.id,e.idempotencyKey);assertEquals(Instant.parse("2026-10-24T12:00:00Z").minusSeconds(n.toLong()),e.occurredAt)
            assertEquals(if(reversal)EntryKind.REVERSAL else EntryKind.EXPENSE,e.kind);assertEquals(if(reversal)"scale:$n" else null,e.reversesId);assertEquals(if(n%100==0)"Scale needle إبرة" else "Scale receipt",e.note)
            assertEquals(listOf(Posting("bank",if(reversal)1 else -1,Currency.EGP),Posting("food:EGP",if(reversal)-1 else 1,Currency.EGP,"food")).sortedBy { it.accountId },e.postings.sortedBy { it.accountId })
        }
        assertEquals(9877L,state.balance("bank"));assertEquals(90123L,FinancialReports.total(state.accounts.map { it.domain() },state.entries,emptyList(),AccountType.EXPENSE,Currency.EGP).amount.minor)
        output.writeText(JSONObject().put("verified",true).put("entries",110002).put("newVisiblePayments",1).put("originalEntriesChecked",110001).put("cashMinor",9877).put("expenseMinor",90123).toString())
    }
}
