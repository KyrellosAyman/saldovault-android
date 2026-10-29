package com.saldovault.app

import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.withTransaction
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.Instant
import java.nio.ByteBuffer
import java.security.MessageDigest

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
    private fun digest(entries:List<JournalEntry>):String {
        val digest=MessageDigest.getInstance("SHA-256")
        entries.sortedBy { it.id }.forEach { e->
            val row=JsonCodec.entry(e.copy(postings=e.postings.sortedWith(compareBy<Posting> { it.accountId }.thenBy { it.signedMinor }.thenBy { it.currency.name }.thenBy { it.categoryId.orEmpty() }))).toString().toByteArray(Charsets.UTF_8)
            digest.update(ByteBuffer.allocate(4).putInt(row.size).array());digest.update(row)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
    @Test fun preservationDigestRejectsIdentityAndReferenceChanges() {
        val a=JournalEntry("scale:1","scale:1",EntryKind.EXPENSE,Instant.parse("2026-10-24T12:00:00Z"),"Scale receipt",listOf(Posting("bank",-1,Currency.EGP),Posting("food:EGP",1,Currency.EGP,"food")))
        val b=a.copy(id="scale:2",idempotencyKey="scale:2");val expected=digest(listOf(a,b))
        assertEquals(expected,digest(listOf(b.copy(postings=b.postings.reversed()),a)))
        for(changed in listOf(a.copy(id="scale:100001",idempotencyKey="scale:100001"),a.copy(occurredAt=a.occurredAt.plusMillis(1)),a.copy(fxSnapshotId="changed"),a.copy(evidenceId="changed"),a.copy(reversesId="changed"),a.copy(postings=a.postings+a.postings)))assertNotEquals(expected,digest(listOf(changed,b)))
    }
    @Test fun prepareEmptyScaleWallet():Unit=runBlocking {
        val file=marker();check(!file.exists()) { "Scale fixture already prepared; preserve its evidence" }
        repo.seed();val initial=repo.snapshot();check(initial.entries.isEmpty()&&initial.userAccounts().isEmpty()) { "A new empty synthetic wallet is required" }
        repo.setting("language","en");repo.setting("theme","dark");repo.setting("currency","EGP");repo.setting("privacyScreen","false");repo.setting("appLock","false")
        val synchronous=repo.db.withTransaction { repo.db.openHelper.writableDatabase.query("PRAGMA synchronous").use { c->check(c.moveToFirst());c.getInt(0) } };assertEquals(2,synchronous)
        repo.createAccount("LED04 Scale cash",Currency.EGP,AccountType.ASSET,100000,PaymentMethod.CASH,null,"bank")
        repo.seedLedgerScale(Instant.parse("2026-10-24T12:00:00Z"),1,100000)
        val state=repo.snapshot();assertEquals(110001,state.entries.size);assertEquals(10000L,state.balance("bank"))
        assertEquals(90000L,FinancialReports.total(state.accounts.map { it.domain() },state.entries,emptyList(),AccountType.EXPENSE,Currency.EGP).amount.minor)
        file.writeText(JSONObject().put("entries",110001).put("cashMinor",10000).put("expenseMinor",90000).put("synchronous",synchronous).put("entriesSha256",digest(state.entries)).toString())
    }
    @Test fun verifySingleVisibleScaleCommit():Unit=runBlocking {
        val file=marker();check(file.isFile);val output=File(context.filesDir,"qa-led04-scale-verified.json");check(!output.exists())
        val state=repo.snapshot();assertEquals("en",state.setting("language","en"));assertEquals("dark",state.setting("theme","dark"));assertEquals(110002,state.entries.size)
        val payment=state.entries.single { it.note=="LED04 visible scale purchase" };assertEquals(EntryKind.EXPENSE,payment.kind)
        assertEquals(listOf(Posting("bank",-123,Currency.EGP),Posting("food:EGP",123,Currency.EGP,"food:EGP")).sortedBy { it.accountId },payment.postings.sortedBy { it.accountId })
        val originals=state.entries.filter { it.id!=payment.id };assertEquals(110001,originals.size)
        assertEquals(JSONObject(file.readText()).getString("entriesSha256"),digest(originals))
        assertEquals(9877L,state.balance("bank"));assertEquals(90123L,FinancialReports.total(state.accounts.map { it.domain() },state.entries,emptyList(),AccountType.EXPENSE,Currency.EGP).amount.minor)
        output.writeText(JSONObject().put("verified",true).put("entries",110002).put("newVisiblePayments",1).put("originalEntriesChecked",110001).put("originalEntriesDigestUnchanged",true).put("cashMinor",9877).put("expenseMinor",90123).toString())
    }
}
