package com.saldovault.app

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.MultiParagraph
import androidx.compose.ui.text.MultiParagraphIntrinsics
import androidx.compose.ui.text.resolveDefaults
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.core.*
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.math.BigDecimal
import java.time.*

/** Explicit synthetic emulator phase. Restore owned rows before independent wallet checks. */
class BudgetUiPhase {
    @get:Rule val ui=createEmptyComposeRule()
    @get:Rule val testName=org.junit.rules.TestName()
    private val ins get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=ins.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<MainActivity>
    private lateinit var model:VaultModel
    private lateinit var before:VaultState
    private lateinit var fingerprint:String
    private lateinit var folder:File
    private val settings=setOf("setting:language","setting:theme","setting:currency","setting:appLock","setting:privacyScreen")
    private val month get()=YearMonth.now(ZoneId.of("Africa/Cairo"))
    @Before fun setup()=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(context.getSystemService(android.net.ConnectivityManager::class.java).activeNetwork==null)
        withTimeout(30000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        before=repo.snapshot();check(before.accounts.none { it.id.startsWith("f17-") });check(before.documents.none { it.id.contains("f17-") })
        fingerprint=repo.fingerprint()
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,32}").matches(label))
        folder=File(context.filesDir,"qa-budgets/$label/${testName.methodName}");check(!folder.exists());check(folder.mkdirs())
        repo.saveCategory(Category("f17-food","Everyday family food, groceries and dining","الطعام والبقالة والمطاعم اليومية للعائلة","lucide:utensils","#66D0AE",emptyList()))
        repo.createAccount("Budget euro · اليورو",Currency.EUR,AccountType.ASSET,100000,PaymentMethod.DEBIT,null,"f17-euro")
        val at=Instant.ofEpochMilli(System.currentTimeMillis()-1000)
        repo.saveFx(FxSnapshot("fx:f17-rate","Synthetic reference",at,at,null,mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal.ONE,Currency.EGP to BigDecimal("50"))))
        val s=repo.snapshot()
        repo.post(Ledger.payment("f17-dinner","f17-dinner",s.accounts.single { it.id=="f17-euro" }.domain(),s.accounts.single { it.id=="f17-food:EUR" }.domain(),Money(2500,Currency.EUR),EntryKind.EXPENSE,"Family dinner · عشاء العائلة",at,"fx:f17-rate"))
        SavingsPlans(repo).budget("f17-budget","Family dining · ميزانية طعام العائلة",Money(100000,Currency.EGP),"f17-euro","f17-food")
        val row=repo.dao.document("f17-budget")!!;val j=JSONObject(row.payload)
        j.put("startedMonth",month.minusMonths(1).toString());j.getJSONArray("rules").getJSONObject(0).put("effective",month.minusMonths(1).toString())
        repo.dao.document(row.copy(payload=j.toString()))
        repo.setting("appLock","false");repo.setting("privacyScreen","false");repo.setting("currency","EGP");repo.setting("language","en");repo.setting("theme","dark")
        scenario=ActivityScenario.launch(MainActivity::class.java);scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
        ui.waitUntil(60000){ui.onAllNodesWithTag("nav-more").fetchSemanticsNodes().isNotEmpty()}
    }
    @After fun restore()=runBlocking { withContext(NonCancellable) {
        if(::fingerprint.isInitialized) {
            repo.db.withTransaction {
                val current=repo.snapshot();val writer=repo.db.openHelper.writableDatabase
                current.entries.filter { it.idempotencyKey in setOf("opening:f17-euro","f17-dinner","f17-refund","f17-negative-refund") }.forEach { entry->writer.execSQL("DELETE FROM postings WHERE entryId=?",arrayOf(entry.id));writer.execSQL("DELETE FROM entries WHERE id=?",arrayOf(entry.id)) }
                current.documents.filter { it.id.contains("f17-")||it.id in settings }.forEach { repo.dao.deleteDocument(it.id) }
                current.accounts.filter { it.id.startsWith("f17-") }.forEach { writer.execSQL("DELETE FROM accounts WHERE id=?",arrayOf(it.id)) }
                before.documents.filter { it.id in settings }.forEach { repo.dao.document(it) }
            }
            assertEquals("Budget journey changed the original wallet",fingerprint,repo.fingerprint())
            File(folder,"wallet.json").writeText(JSONObject().put("fullWalletRestored",true).put("originalFingerprint",fingerprint).put("finalFingerprint",repo.fingerprint()).toString(2))
        }
        if(::scenario.isInitialized)scenario.close()
    } }
    private fun ar()=model.state.value?.setting("language","en")=="ar"
    private fun text(en:String,arabic:String)=if(ar())arabic else en
    private fun mode(language:String,theme:String) {
        runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
        ui.waitUntil(30000){model.state.value?.let { it.setting("language","en")==language&&it.setting("theme","dark")==theme }==true}
    }
    private fun open(spending:Long=125000L) {
        ui.onNodeWithTag("nav-more").performClick();ui.onNodeWithText(text("Budgets","الميزانيات"),substring=false).performScrollTo().performClick()
        ui.onNodeWithTag("budget-details:f17-budget").performScrollTo().performClick()
        val amount=BigDecimal.valueOf(spending,2).stripTrailingZeros().toPlainString()+" EGP"
        ui.waitUntil(30000){ui.onAllNodes(hasVisibleText(text("Net spending: ","صافي الإنفاق: ")+amount) and hasAnyAncestor(isDialog())).fetchSemanticsNodes().isNotEmpty()}
    }
    private fun capture(name:String) {
        val bitmap=ui.stableNativeScreenshot(ins.uiAutomation)
        try { File(folder,"$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) } }finally { bitmap.recycle() }
        File(folder,"$name.txt").writeText(ui.onAllNodes(isRoot(),useUnmergedTree=true).printToString(maxDepth=35))
    }
    private fun readable(label:String) {
        val node=ui.onNode(hasText(label,substring=true) and hasAnyAncestor(isDialog())).performScrollTo().assertIsDisplayed()
        val layouts=mutableListOf<TextLayoutResult>();node.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
        assertTrue(layouts.isNotEmpty());layouts.forEach { raw->
            val input=raw.layoutInput
            // Match the calibrated Compose 1.9.4 String-text audit used by AccessibilityDesignTest.
            val r=TextLayoutResult(input,MultiParagraph(MultiParagraphIntrinsics(input.text,resolveDefaults(input.style,input.layoutDirection),input.placeholders,input.density,input.fontFamilyResolver),input.constraints,input.maxLines,input.overflow),raw.size)
            File(folder,"text-layout.txt").appendText("$label size=${r.size} paragraph=${r.multiParagraph.width}/${r.multiParagraph.height} overflow=${r.didOverflowWidth}/${r.didOverflowHeight} lines="+(0 until r.lineCount).joinToString { "${r.getLineLeft(it)}/${r.getLineRight(it)}/${r.getLineBottom(it)}" }+"\n")
            try {
                assertFalse("Clipped $label",r.didOverflowHeight)
                (0 until r.lineCount).forEach { line->
                    assertFalse(r.isLineEllipsized(line));assertTrue("Glyph bounds overflow $label",r.getLineRight(line)-r.getLineLeft(line)<=r.size.width+1f&&r.getLineBottom(line)<=r.size.height+0.5f)
                }
            }catch(failure:AssertionError) {
                runCatching { capture("text-failure-${label.hashCode()}") }.exceptionOrNull()?.let(failure::addSuppressed)
                throw failure
            }
        }
    }
    private fun back() { android.os.ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand("input keyevent 4")).use { it.readBytes() };ui.waitForIdle() }
    @Test fun overviewGraphAndMatchingEntriesInFourModes() {
        val beforeStage=InstrumentationRegistry.getArguments().getString("qaStage")=="before"
        for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
            mode(language,theme);open();capture("$language-$theme-overview")
            if(beforeStage) {
                ui.onNodeWithText(text("Cumulative spending","الإنفاق التراكمي"),substring=false).performScrollTo().assertIsDisplayed();capture("$language-$theme-graph")
                ui.onNodeWithText(text("Done","تم"),substring=false).performClick();continue
            }
            readable(text("Over budget by ","تجاوز الميزانية بـ ")+money(25000,Currency.EGP))
            readable(text("Cumulative spending","الإنفاق التراكمي"));capture("$language-$theme-graph")
            readable(text("Zero baseline: ","خط الصفر: ")+money(0,Currency.EGP))
            ui.onNodeWithText(text("Matching entries","المعاملات المطابقة"),substring=false).performScrollTo().performClick()
            ui.onNodeWithText("Family dinner · عشاء العائلة").performScrollTo().assertIsDisplayed();capture("$language-$theme-entries")
            ui.onNodeWithText("Family dinner · عشاء العائلة").performClick()
            ui.onNodeWithText(text("Transaction details","تفاصيل المعاملة"),substring=false).assertIsDisplayed()
            ui.onNodeWithTag("detail-amount-f17-euro").assertTextEquals(money(-2500,Currency.EUR,true));capture("$language-$theme-source")
            back();ui.onNodeWithText(text("Matching entries","المعاملات المطابقة"),substring=false).assertExists()
            back();ui.onNodeWithText(text("Cumulative spending","الإنفاق التراكمي"),substring=false).assertExists()
            ui.onNodeWithText(text("Month","الشهر"),substring=false).performScrollTo().performClick()
            ui.onNodeWithText(month.minusMonths(1).toString(),substring=false).performClick()
            readable(text("Net spending: ","صافي الإنفاق: ")+money(0,Currency.EGP))
            ui.onNodeWithText(text("Matching entries","المعاملات المطابقة"),substring=false).performScrollTo().performClick()
            ui.onNodeWithText(text("No spending entries in this period.","لا توجد معاملات إنفاق في هذه الفترة."),substring=false).assertIsDisplayed();capture("$language-$theme-empty")
            back();ui.onNodeWithText(text("Done","تم"),substring=false).performClick()
            assertEquals(97500L,runBlocking { repo.snapshot() }.balance("f17-euro"))
        }
    }
    @Test fun missingRateAndRefundNeverPresentAPartialRemainingAsComplete() {
        val row=runBlocking { repo.dao.document("fx:f17-rate")!! }
        for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
            mode(language,theme);runBlocking { repo.dao.deleteDocument(row.id) }
            ui.onNodeWithTag("nav-more").performClick();ui.onNodeWithText(text("Budgets","الميزانيات"),substring=false).performScrollTo().performClick()
            ui.onNodeWithTag("budget-details:f17-budget").performScrollTo().performClick()
            readable(text("Incomplete historical conversion.","تحويل تاريخي غير مكتمل."));capture("$language-$theme-missing-rate")
            ui.onAllNodesWithText(text("Remaining: ","المتبقي: "),substring=true).assertCountEquals(0)
            ui.onNodeWithText(text("Done","تم"),substring=false).performClick();runBlocking { repo.dao.document(row) }
        }
    }
    @Test fun zeroNegativeRefundsAndArchivedHistoryStayExactInFourModes() {
        val original=runBlocking { repo.snapshot().entries.single { it.id=="f17-dinner" } }
        for((key,refund,expected)in listOf(Triple("f17-refund",2500L,0L),Triple("f17-negative-refund",100L,-5000L))) {
            runBlocking {
                val s=repo.snapshot()
                repo.post(Ledger.payment(key,key,s.accounts.single { it.id=="f17-euro" }.domain(),s.accounts.single { it.id=="f17-food:EUR" }.domain(),Money(refund,Currency.EUR),EntryKind.REFUND,"Synthetic dining refund",Instant.now(),"fx:f17-rate"))
            }
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                mode(language,theme);open(expected)
                readable(text("Net spending: ","صافي الإنفاق: ")+money(expected,Currency.EGP))
                capture("$language-$theme-${if(expected==0L)"zero"else"negative"}")
                ui.onNodeWithText(text("Done","تم"),substring=false).performClick()
            }
        }
        val beforeArchive=runBlocking { val s=repo.snapshot();BudgetPlans.periods(s,s.docs("budgets").single { it.id=="f17-budget" },month) }
        runBlocking { SavingsPlans(repo).archive("f17-budget",true) }
        ui.waitUntil(30000){ui.onAllNodesWithTag("budget-details:f17-budget").fetchSemanticsNodes().isEmpty()}
        ui.onNodeWithText(text("Show archived plans","عرض الخطط المؤرشفة")).performScrollTo().performClick()
        ui.onNodeWithTag("budget-details:f17-budget").performScrollTo().performClick()
        readable(text("Net spending: ","صافي الإنفاق: ")+money(-5000,Currency.EGP));capture("archived-history")
        ui.onNodeWithText(text("Done","تم"),substring=false).performClick()
        runBlocking {
            val s=repo.snapshot();assertEquals(original,s.entries.single { it.id==original.id });assertEquals(100100L,s.balance("f17-euro"))
            assertEquals(beforeArchive,BudgetPlans.periods(s,s.docs("budgets").single { it.id=="f17-budget" },month))
        }
    }
}
