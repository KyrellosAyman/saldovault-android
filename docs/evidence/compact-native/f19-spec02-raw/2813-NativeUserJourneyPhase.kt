package com.saldovault.app

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.core.EntryKind
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.util.UUID

/** Explicit synthetic-emulator journeys: all financial writes go through visible editors. */
class NativeUserJourneyPhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<MainActivity>
    private var arabic=false
    private lateinit var screenshots:File
    private fun text(en:String,ar:String)=if(arabic)ar else en
    private fun tap(label:String)=ui.onNodeWithText(label).performScrollTo().performClick()
    private fun option(label:String)=ui.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role,Role.RadioButton)).performScrollTo().performClick()
    private fun field(label:String,value:String) {
        val matcher=hasText(label) and hasSetTextAction()
        ui.waitUntil(30000){ui.onAllNodes(matcher).fetchSemanticsNodes().size==1}
        ui.onNode(matcher).performScrollTo().performTextReplacement(value)
    }
    private fun save() {
        ui.onNodeWithText(text("Save","حفظ")).performClick()
        ui.waitUntil(30000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
    }
    private fun waitFor(check:suspend ()->Boolean)=ui.waitUntil(30000){runBlocking { check() }}
    private fun capture(name:String) {
        ui.waitForIdle()
        ui.waitUntil(30000){instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString()==context.packageName}
        val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        File(screenshots,"$name.png").outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,it)) };image.recycle()
    }
    @After fun close(){if(::scenario.isInitialized)scenario.close()}
    @Test fun englishDarkAccountPaymentsTransferAndCorrection()=journey(false,"dark")
    @Test fun arabicLightAccountPaymentsTransferAndCorrection()=journey(true,"light")
    private fun journey(ar:Boolean,theme:String) {
        assertTrue("Dedicated emulator only",Build.HARDWARE in listOf("ranchu","goldfish"))
        arabic=ar;val suffix=UUID.randomUUID().toString().take(8)
        screenshots=File(context.filesDir,"qa-dev16-journeys/$suffix").apply { assertTrue(mkdirs()) }
        runBlocking { repo.seed();repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme);repo.setting("currency","EGP");repo.setting("appLock","false");repo.setting("privacyScreen","false") }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-accounts").fetchSemanticsNodes().isNotEmpty()}
        val bank=text("Journey bank ","بنك الرحلة ")+suffix
        val cash=text("Journey cash ","نقد الرحلة ")+suffix
        fun account(name:String,opening:String) {
            ui.onNodeWithTag("nav-accounts").performClick();tap(text("Add account","إضافة حساب"))
            field(text("Account name","اسم الحساب"),name);field(text("Opening balance","الرصيد الافتتاحي"),opening);save()
            waitFor { repo.snapshot().accounts.any { it.name==name } }
        }
        account(bank,"1000");account(cash,"0")
        val bankId=runBlocking { repo.snapshot().accounts.single { it.name==bank }.id }
        val cashId=runBlocking { repo.snapshot().accounts.single { it.name==cash }.id }
        capture("01-accounts")
        fun payment(kind:String,arKind:String,amount:String,note:String) {
            ui.onNodeWithTag("nav-home").performClick()
            ui.onNodeWithContentDescription(text("Add entry","إضافة معاملة")).performClick()
            if(kind!="Expense"){tap(text("Type","النوع"));option(text(kind,arKind))}
            tap(text("Account","الحساب"));option("$bank · EGP")
            field(text("Amount","المبلغ")+" · EGP",amount)
            tap(text("More details","تفاصيل إضافية"))
            field(text("Merchant or note","التاجر أو ملاحظة"),note)
            field(text("Tags · optional · comma separated","وسوم · اختياري · مفصولة بفاصلة"),"QA, رحلة")
            save();waitFor { repo.snapshot().entries.any { it.note==note } }
        }
        val expense="Lunch الغداء $suffix"
        payment("Expense","مصروف","25",expense)
        payment("Income","دخل","100","Salary المرتب $suffix")
        payment("Refund","استرداد","5","Refund استرداد $suffix")
        assertEquals(108000L,runBlocking { repo.snapshot().balance(bankId) })
        field(text("Search entries","البحث في المعاملات"),suffix)
        ui.onNodeWithText(expense,substring=true).assertExists();capture("02-records")
        ui.onNodeWithTag("nav-accounts").performClick();tap(text("Transfer between accounts","تحويل بين الحسابات"))
        tap(text("From","من"));option("$bank · EGP");tap(text("To","إلى"));option("$cash · EGP")
        field(text("Total debited","إجمالي الخصم")+" · EGP","102")
        field(text("Fee","الرسوم")+" · EGP","2")
        capture("03-transfer-editor");save()
        waitFor { repo.snapshot().balance(bankId)==97800L&&repo.snapshot().balance(cashId)==10000L }
        ui.onNodeWithTag("nav-home").performClick()
        field(text("Search entries","البحث في المعاملات"),suffix)
        ui.onNode(hasText(expense) and hasClickAction() and !hasSetTextAction()).performScrollTo().performClick()
        tap(text("Correct transaction","تصحيح المعاملة"))
        field(text("Amount","المبلغ")+" · EGP","30")
        field(text("Correction reason","سبب التصحيح"),"Receipt correction تصحيح الإيصال")
        capture("04-correction-editor");save()
        waitFor { repo.snapshot().balance(bankId)==97300L }
        val state=runBlocking { repo.snapshot() }
        val original=state.entries.single { it.note==expense&&it.kind==EntryKind.EXPENSE&&!it.idempotencyKey.startsWith("correction:") }
        assertTrue(state.entries.any { it.reversesId==original.id })
        assertEquals(setOf("QA","رحلة"),state.tags(original.id).toSet())
        assertEquals(10000L,state.balance(cashId))
        scenario.recreate()
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-accounts").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("nav-accounts").performClick();ui.onNodeWithText(bank).performScrollTo().assertIsDisplayed()
        assertEquals(97300L,runBlocking { repo.snapshot().balance(bankId) });capture("05-persisted-accounts")
    }
}
