package com.saldovault.app

import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.CardStatements
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.LocalDate

/** Explicit ordered phase: prepare once, run the GUI, then verify. Dedicated synthetic AVD only. */
class CreditMaestroPhase {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val checkpoint get()=File(context.filesDir,"qa-credit-maestro-before.txt")
    private fun guard() { check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0) }
    private suspend fun protectedState():String {
        val s=repo.snapshot();val allowed=setOf("setting:language","setting:theme","setting:privacyScreen")
        val documents=s.documents.filterNot { it.id in allowed }.map { if(it.id=="credit-maestro-statement")it.copy(payload=JSONObject(it.payload).put("allocations",org.json.JSONArray()).toString(),updatedAt=0)else it }.sortedBy { it.id }
        val value=s.copy(accounts=s.accounts.sortedBy { it.id },entries=s.entries.sortedBy { it.id },documents=documents).toString()
        return java.security.MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString(""){"%02x".format(it)}
    }
    @Test fun prepare():Unit=runBlocking {
        guard();check(!checkpoint.exists());repo.seed();check(repo.snapshot().accounts.none { it.id.startsWith("credit-maestro-") })
        repo.createAccount("Credit QA bank",Currency.EGP,AccountType.ASSET,100000,null,null,"credit-maestro-bank")
        repo.createAccount("Credit QA card",Currency.EGP,AccountType.LIABILITY,-17345,null,null,"credit-maestro-card")
        val s=repo.snapshot()
        repo.post(Ledger.transfer("credit-maestro-payment","credit-maestro-payment",s.accounts.single { it.id=="credit-maestro-bank" }.domain(),s.accounts.single { it.id=="credit-maestro-card" }.domain(),Money(5000,Currency.EGP),Money(5000,Currency.EGP),Instant.now(),"Credit QA repayment"))
        val day=LocalDate.now();CardStatements(repo).save("credit-maestro-statement","credit-maestro-card",day.minusDays(5),day.plusDays(10),1999,null)
        repo.setting("language","en");repo.setting("theme","dark");repo.setting("privacyScreen","false")
        checkpoint.writeText(protectedState())
    }
    @Test fun verify():Unit=runBlocking {
        guard();check(checkpoint.readText()==protectedState()) { "GUI changed original journals, accounts or unrelated metadata" }
        val s=repo.snapshot();val j=JSONObject(repo.dao.document("credit-maestro-statement")!!.payload);val history=j.getJSONArray("allocations").objects()
        check(history.size==2&&history.count { it.optBoolean("voided") }==1&&history.all { it.getLong("minor")==1999L&&it.getString("entry")=="credit-maestro-payment" })
        check(CardStatements.paid(s,j)==1999L&&s.balance("credit-maestro-bank")==95000L&&s.balance("credit-maestro-card")==-12345L)
        CardStatements.validate(s)
        File(context.filesDir,"qa-credit-maestro-verified.json").writeText(JSONObject().put("originalFinancialRowsUnchanged",true).put("allocations",2).put("live",1).put("voided",1).put("paidMinor",1999).put("bankMinor",95000).put("cardMinor",-12345).toString(2))
    }
}
