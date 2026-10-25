package com.saldovault.app

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Actual account dialog with in-memory state; no financial or settings fixture writes. */
class CardStatementPresentationTest {
    @get:Rule val ui=createEmptyComposeRule()
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<ComponentActivity>
    private lateinit var original:String
    private var state by mutableStateOf(VaultState())
    private var ar by mutableStateOf(false)
    private var dark by mutableStateOf(true)
    @Before fun setup()=runBlocking {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        repo.seed();original=repo.fingerprint();state=sample(-12345)
        scenario=ActivityScenario.launch(ComponentActivity::class.java)
        scenario.onActivity { activity->
            val model=ViewModelProvider(activity)[VaultModel::class.java]
            activity.setContent {
                CompositionLocalProvider(LocalArabic provides ar,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    MaterialTheme(colorScheme=vaultColorScheme(dark),typography=compactTypography(ar)) { AccountDetails(state,model,"qa-card"){} }
                }
            }
        }
        ui.waitForIdle()
    }
    @After fun close()=runBlocking {
        if(::scenario.isInitialized)scenario.close()
        if(::original.isInitialized)assertEquals(original,repo.fingerprint())
    }
    private fun sample(balance:Long):VaultState {
        val accounts=listOf(AccountRow("qa-card","Synthetic statement card","EGP","LIABILITY"),AccountRow("qa-equity","Equity","EGP","EQUITY"),AccountRow("qa-extra","Boundary equity","EGP","EQUITY"))
        val offsets=if(balance==Long.MIN_VALUE)listOf(Posting("qa-equity",Long.MAX_VALUE,Currency.EGP),Posting("qa-extra",1,Currency.EGP))else listOf(Posting("qa-equity",-balance,Currency.EGP))
        val entry=JournalEntry("qa-opening","qa-opening",EntryKind.OPENING,Instant.parse("2026-10-24T12:00:00Z"),"Opening",listOf(Posting("qa-card",balance,Currency.EGP))+offsets)
        val card=DocumentRow("card:qa-card","card",JSONObject().put("account","qa-card").put("statementDay",31).put("dueDay",15).put("limit",JSONObject.NULL).toString())
        return VaultState(accounts,listOf(entry),listOf(card))
    }
    @Test fun unknownStatementIsExplicitInFourModes() {
        val failures=mutableListOf<String>()
        for(language in listOf(false,true))for(theme in listOf(true,false)) {
            ui.runOnUiThread { ar=language;dark=theme };ui.waitForIdle()
            val debt=(if(language)"الدين الحالي: "else"Current debt: ")+money(12345,Currency.EGP)
            ui.onNodeWithText(debt).performScrollTo().assertIsDisplayed()
            val unknown=if(language)"لم يُدخل كشف الحساب"else"Statement not provided"
            if(ui.onAllNodesWithText(unknown).fetchSemanticsNodes().size!=1)failures.add("$language/$theme missing unknown statement")
            else ui.onNodeWithText(unknown).performScrollTo().assertIsDisplayed()
            ui.onAllNodesWithText(if(language)"رصيد الكشف: "+money(0,Currency.EGP)else"Statement balance: "+money(0,Currency.EGP)).assertCountEquals(0)
        }
        assertTrue(failures.joinToString(),failures.isEmpty())
    }
    @Test fun minimumSupportedLiabilityDisplaysExactPositiveDebt() {
        ui.runOnUiThread { state=sample(Long.MIN_VALUE) };ui.waitForIdle()
        ui.onNodeWithText("Current debt: \u206692233720368547758.08 EGP\u2069").performScrollTo().assertIsDisplayed()
    }
    @Test fun voidedAndReversedAllocationHistoryIsExplicitInFourModes() {
        val today=LocalDate.now(ZoneId.of("Africa/Cairo"));val failures=mutableListOf<String>()
        val payment=JournalEntry("qa-repayment","qa-repayment",EntryKind.TRANSFER,Instant.parse("2026-10-24T12:00:00Z"),"Synthetic repayment",listOf(Posting("qa-bank",-50,Currency.EGP),Posting("qa-card",50,Currency.EGP)))
        for(language in listOf(false,true))for(theme in listOf(true,false))for(reversed in listOf(false,true)) {
            val history=org.json.JSONArray().put(JSONObject().put("id","undone").put("entry",payment.id).put("minor",50).put("at",1).put("voided",true).put("voidedAt",2)).put(JSONObject().put("id","live").put("entry",payment.id).put("minor",50).put("at",3).put("voided",false))
            val statement=DocumentRow("qa-statement","statement",JSONObject().put("account","qa-card").put("currency","EGP").put("date",today.minusDays(5)).put("due",today.plusDays(5)).put("total",1999).put("minimum",JSONObject.NULL).put("allocations",history).toString())
            val reversal=payment.copy(id="qa-reversal",idempotencyKey="qa-reversal",kind=EntryKind.REVERSAL,reversesId=payment.id,postings=payment.postings.map { it.copy(signedMinor=-it.signedMinor) })
            val next=sample(-12345).let { it.copy(accounts=it.accounts+AccountRow("qa-bank","Bank","EGP","ASSET"),entries=it.entries+payment+if(reversed)listOf(reversal)else emptyList(),documents=it.documents+statement) }
            com.saldovault.app.integration.CardStatements.validate(next);next.entries.forEach { it.validate(next.accounts.map { a->a.domain() }.associateBy { it.id }) }
            ui.runOnUiThread { ar=language;dark=theme;state=next };ui.waitForIdle()
            for(label in listOf(if(language)"تخصيص مُلغى: "else"Allocation undone: ",if(reversed){if(language)"سداد معكوس: "else"Payment reversed: "}else{if(language)"المخصص: "else"Allocated: "})) {
                val text=label+money(50,Currency.EGP)
                if(ui.onAllNodesWithText(text).fetchSemanticsNodes().size!=1)failures.add("$language/$theme/$reversed missing distinct $label")else ui.onNodeWithText(text).performScrollTo().assertIsDisplayed()
            }
            val undo=if(language)"إلغاء التخصيص · إبقاء السداد الفعلي"else"Undo allocation · keep actual payment"
            if(ui.onAllNodesWithText(undo).fetchSemanticsNodes().size!=if(reversed)0 else 1)failures.add("$language/$theme/$reversed incorrect undo availability")
        }
        assertTrue(failures.joinToString(),failures.isEmpty())
    }
    @Test fun knownZeroAndDueStatesKeepStatementSeparateFromDebtInFourModes() {
        val today=LocalDate.now(ZoneId.of("Africa/Cairo"))
        for(language in listOf(false,true))for(theme in listOf(true,false))for((total,offset) in listOf(0L to 0L,19999L to -1L,15000L to 0L,21000L to 1L)) {
            val statement=DocumentRow("qa-statement","statement",JSONObject().put("account","qa-card").put("currency","EGP").put("date",today.minusDays(5)).put("due",today.plusDays(offset)).put("total",total).put("minimum",JSONObject.NULL).put("allocations",org.json.JSONArray()).toString())
            ui.runOnUiThread { ar=language;dark=theme;state=sample(-12345).let { it.copy(documents=it.documents+statement) } };ui.waitForIdle()
            for((en,arabic,value) in listOf(Triple("Current debt: ","الدين الحالي: ",12345L),Triple("Statement balance: ","رصيد الكشف: ",total),Triple("Confirmed payments: ","المدفوعات المؤكدة: ",0L),Triple("Remaining: ","المتبقي: ",total)))ui.onNodeWithText((if(language)arabic else en)+money(value,Currency.EGP)).performScrollTo().assertIsDisplayed()
            ui.onNodeWithText(if(language)"لم يُدخل الحد الأدنى"else"Minimum payment not provided").performScrollTo().assertIsDisplayed()
            ui.onAllNodesWithText(if(language)"لم يُدخل كشف الحساب"else"Statement not provided").assertCountEquals(0)
            val overdue=if(language)"مرّ الاستحقاق · راجع كشف البنك"else"Due date passed · review bank statement"
            if(offset<0&&total>0)ui.onNodeWithText(overdue).performScrollTo().assertIsDisplayed()else ui.onAllNodesWithText(overdue).assertCountEquals(0)
        }
    }
}
