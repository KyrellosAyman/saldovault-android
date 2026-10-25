package com.saldovault.app

import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Explicit prepare/Maestro/verify order on the fresh synthetic feature emulator only. */
class AccountMaestroPhase {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private fun marker():File {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(context.packageManager.getPackageInfo(context.packageName,0).longVersionCode==25L)
        return File(context.filesDir,"qa-acc01-maestro.json")
    }
    @Test fun prepareEmptyAccountJourney():Unit=runBlocking {
        val file=marker();check(!file.exists()) { "Account journey already prepared; preserve its evidence" }
        repo.seed();val before=repo.snapshot()
        check(before.userAccounts().isEmpty()&&before.entries.isEmpty()) { "Fresh synthetic wallet required" }
        repo.setting("language","en");repo.setting("theme","dark");repo.setting("privacyScreen","false")
        file.writeText(JSONObject().put("prepared",true).put("initialAccounts",0).put("initialEntries",0).toString())
    }
    @Test fun verifyVisibleAccountJourney():Unit=runBlocking {
        val file=marker();check(file.isFile&&JSONObject(file.readText()).getBoolean("prepared"))
        val result=File(context.filesDir,"qa-acc01-maestro-verified.json");check(!result.exists())
        val state=repo.snapshot()
        val expected=listOf(
            Triple("ACC01 Cash","EGP",12345L),Triple("ACC01 Euro","EUR",10025L),
            Triple("ACC01 Card","USD",-2500L),Triple("ACC01 Arabic cash","EGP",6789L))
        assertEquals(expected.map { it.first }.toSet(),state.userAccounts().map { it.name }.toSet())
        assertEquals(4,state.entries.size)
        for((name,currency,minor) in expected) {
            val account=state.userAccounts().single { it.name==name }
            assertEquals(currency,account.currency);assertEquals(minor,state.balance(account.id))
            assertEquals(if(minor<0)"LIABILITY"else"ASSET",account.type)
            assertEquals(name=="ACC01 Euro",account.archived)
            val instrument=JSONObject(state.documents.single { it.id=="instrument:${account.id}" }.payload)
            assertEquals(when(name){"ACC01 Euro"->"DEBIT";"ACC01 Card"->"CREDIT";else->"CASH"},instrument.getString("method"))
            val opening=state.entries.single { it.idempotencyKey=="opening:${account.id}" }
            assertEquals(EntryKind.OPENING,opening.kind);assertEquals(2,opening.postings.size)
            assertEquals(minor,opening.postings.single { it.accountId==account.id }.signedMinor)
            assertEquals(-minor,opening.postings.single { it.accountId=="equity:$currency" }.signedMinor)
        }
        assertTrue(state.entries.all { it.kind==EntryKind.OPENING })
        assertTrue(state.accounts.filter { it.type in listOf("INCOME","EXPENSE") }.all { state.balance(it.id)==0L })
        assertEquals("en",state.setting("language","en"));assertEquals("dark",state.setting("theme","dark"))
        result.writeText(JSONObject().put("verified",true).put("accounts",4).put("openingEntries",4).put("openingDoesNotCreateCashflow",true).put("archivedEuroPreserved",true).put("restoredCashPreserved",true).toString())
    }
}
