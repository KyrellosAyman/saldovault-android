package com.saldovault.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.CardStatements
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** Real account journey; only owned synthetic rows are removed, with a full-wallet guard. */
class CreditAllocationJourneyTest {
    @get:Rule val ui=createEmptyComposeRule()
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<MainActivity>
    private lateinit var original:VaultState
    private lateinit var fingerprint:String
    private val suffix=UUID.randomUUID().toString().take(8)
    private val bank="credit-bank:$suffix"
    private val card="credit-card:$suffix"
    private val name="Credit journey $suffix"
    private var statement:String?=null
    private fun snapshot()=runBlocking { repo.snapshot() }
    private fun capture(label:String) {
        scenario.onActivity { check(it.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE==0) { "Synthetic screenshot preference is not applied" } }
        val folder=File(context.filesDir,"qa-credit-journey").apply { mkdirs() }
        val image=ui.stableNativeScreenshot(InstrumentationRegistry.getInstrumentation().uiAutomation)
        try { File(folder,"$label.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
    }
    @Before fun setup() {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        runBlocking { repo.seed() }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        ui.waitUntil(30000){ui.onAllNodesWithTag("nav-accounts").fetchSemanticsNodes().isNotEmpty()}
        original=snapshot();fingerprint=runBlocking { repo.fingerprint() }
        runBlocking {
            repo.setting("privacyScreen","false")
            repo.createAccount("Payment bank $suffix",Currency.EGP,AccountType.ASSET,100000,null,null,bank)
            repo.createAccount(name,Currency.EGP,AccountType.LIABILITY,-17345,null,null,card)
        }
    }
    @After fun cleanup()=runBlocking {
        try {
            if(::original.isInitialized)repo.db.withTransaction {
                val current=repo.snapshot();val owned=current.entries.filter { e->e.postings.any { it.accountId in setOf(bank,card) } }
                assertEquals(original.entries.sortedBy { it.id },current.entries.filterNot { it in owned }.sortedBy { it.id })
                assertEquals(original.accounts.sortedBy { it.id },current.accounts.filterNot { it.id in setOf(bank,card) }.sortedBy { it.id })
                val appearance=setOf("setting:language","setting:theme","setting:privacyScreen")
                assertEquals(original.documents.filterNot { it.id in appearance }.sortedBy { it.id },current.documents.filterNot { it.id in appearance||it.id==statement }.sortedBy { it.id })
                val sql=repo.db.openHelper.writableDatabase
                owned.forEach { sql.execSQL("DELETE FROM postings WHERE entryId=?",arrayOf(it.id));sql.execSQL("DELETE FROM entries WHERE id=?",arrayOf(it.id)) }
                listOf(bank,card).forEach { sql.execSQL("DELETE FROM accounts WHERE id=?",arrayOf(it)) }
                statement?.let { repo.dao.deleteDocument(it) }
                appearance.forEach { id->original.documents.firstOrNull { it.id==id }?.let { repo.dao.document(it) }?:repo.dao.deleteDocument(id) }
                assertEquals("Credit journey changed original wallet",fingerprint,repo.fingerprint())
            }
        }finally { if(::scenario.isInitialized)scenario.close() }
    }
    @Test fun previewCancelConfirmUndoAndReversalKeepExactMoneyInFourModes() {
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            val language=if(ar)"ar"else"en";val note="QA repayment $language $theme $suffix"
            val payment="credit-payment:$language:$theme:$suffix"
            runBlocking {
                repo.setting("language",language);repo.setting("theme",theme)
                val s=repo.snapshot()
                repo.post(Ledger.transfer(payment,payment,s.accounts.single { it.id==bank }.domain(),s.accounts.single { it.id==card }.domain(),Money(5000,Currency.EGP),Money(5000,Currency.EGP),Instant.now(),note))
            }
            ui.waitUntil(30000){var ready=false;scenario.onActivity { val s=ViewModelProvider(it)[VaultModel::class.java].state.value;ready=s?.setting("language","en")==language&&s.setting("theme","dark")==theme&&s.entries.any { it.id==payment } };ready}
            ui.onNodeWithTag("nav-accounts").performClick()
            ui.onNodeWithText(name).performScrollTo().performClick()
            if(statement==null) {
                ui.onNodeWithText("Add bank statement").performScrollTo().performClick()
                ui.onNodeWithText("Payment due date").performTextInput(LocalDate.now().plusDays(10).toString())
                ui.onNodeWithText("Statement balance · EGP").performScrollTo().performTextInput("19.99")
                ui.onNodeWithText("Save").performClick()
                ui.waitUntil(15000){snapshot().docs("statement").any { JSONObject(it.payload).getString("account")==card }}
                statement=snapshot().docs("statement").single { JSONObject(it.payload).getString("account")==card }.id
            }
            val before=snapshot();val beforeHash=runBlocking { repo.fingerprint() }
            val rename=if(ar)"تغيير اسم الحساب"else"Rename account"
            val accountName=if(ar)"اسم الحساب"else"Account name"
            ui.onNodeWithText(rename).performScrollTo().performClick()
            ui.onNode(hasText(accountName) and hasSetTextAction()).performTextReplacement(" $name ")
            ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick()
            ui.waitUntil(15000){ui.onAllNodes(hasText(accountName) and hasSetTextAction()).fetchSemanticsNodes().isEmpty()}
            assertEquals("Normalized rename changed credit rows",beforeHash,runBlocking { repo.fingerprint() })
            ui.onNodeWithText(rename).performScrollTo().performClick()
            ui.onNode(hasText(accountName) and hasSetTextAction()).performTextReplacement("Cancelled credit rename")
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
            ui.waitUntil(15000){ui.onAllNodes(hasText(accountName) and hasSetTextAction()).fetchSemanticsNodes().isEmpty()}
            assertEquals("Rename cancellation changed credit rows",beforeHash,runBlocking { repo.fingerprint() })
            fun review() {
                ui.onNodeWithText(if(ar)"مطابقة سداد مسجل بالفعل"else"Match an already recorded repayment").performScrollTo().performClick()
                ui.onNode(hasText(note,substring=true) and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role,androidx.compose.ui.semantics.Role.RadioButton)).performScrollTo().performClick()
                ui.onNodeWithText(if(ar)"تخصيص السداد المسجل"else"Allocate recorded payment").performScrollTo().performClick()
                ui.onNodeWithText(if(ar)"مراجعة تخصيص السداد"else"Review payment allocation").assertIsDisplayed()
            }
            fun paid()=snapshot().let { CardStatements.paid(it,JSONObject(it.documents.single { d->d.id==statement }.payload)) }
            review()
            ui.onNodeWithText((if(ar)"الدين الحالي دون تغيير: "else"Current debt unchanged: ")+money(12345,Currency.EGP)).performScrollTo().assertIsDisplayed()
            val confirm=ui.onNodeWithText(if(ar)"تأكيد التخصيص"else"Confirm allocation").assertIsDisplayed()
            val touch=confirm.fetchSemanticsNode().touchBoundsInRoot
            assertTrue(touch.width+0.5f>=48*context.resources.displayMetrics.density&&touch.height+0.5f>=48*context.resources.displayMetrics.density)
            capture("$language-$theme-preview")
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
            assertEquals(beforeHash,runBlocking { repo.fingerprint() })
            review();ui.onNodeWithText(if(ar)"تأكيد التخصيص"else"Confirm allocation").performClick()
            ui.waitUntil(15000){paid()==1999L}
            assertEquals(before.entries.sortedBy { it.id },snapshot().entries.sortedBy { it.id })
            assertEquals(95000L,snapshot().balance(bank));assertEquals(-12345L,snapshot().balance(card))
            ui.onNodeWithText((if(ar)"المتبقي: "else"Remaining: ")+money(0,Currency.EGP)).performScrollTo().assertIsDisplayed()
            capture("$language-$theme-allocated")
            ui.onNodeWithText(if(ar)"إلغاء التخصيص · إبقاء السداد الفعلي"else"Undo allocation · keep actual payment").performScrollTo().performClick()
            ui.waitUntil(15000){paid()==0L}
            assertEquals(before.entries.sortedBy { it.id },snapshot().entries.sortedBy { it.id })
            review();ui.onNodeWithText(if(ar)"تأكيد التخصيص"else"Confirm allocation").performClick()
            ui.waitUntil(15000){paid()==1999L}
            val history=snapshot().documents.single { it.id==statement }
            runBlocking { repo.reverse(payment,"Credit journey reversal") }
            ui.waitUntil(15000){paid()==0L}
            val after=snapshot()
            assertEquals(100000L,after.balance(bank));assertEquals(-17345L,after.balance(card))
            assertEquals(history,after.documents.single { it.id==statement })
            assertEquals(before.entries.size+1,after.entries.size)
            before.entries.forEach { old->assertEquals(old,after.entries.single { it.id==old.id }) }
            CardStatements.validate(after)
            ui.onNodeWithText((if(ar)"المتبقي: "else"Remaining: ")+money(1999,Currency.EGP)).performScrollTo().assertIsDisplayed()
            capture("$language-$theme-reopened")
            ui.onNodeWithText(if(ar)"تم"else"Done").performClick()
        }
    }
}
