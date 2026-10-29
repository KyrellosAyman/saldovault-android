package com.saldovault.app

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.view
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
    private val createdPlans=mutableSetOf<String>()
    private val osEvents=org.json.JSONArray()
    private val settings=setOf("setting:language","setting:theme","setting:currency","setting:appLock","setting:privacyScreen")
    private val month get()=YearMonth.now(ZoneId.of("Africa/Cairo"))
    @Before fun setup()=runBlocking {
        ins.uiAutomation.serviceInfo=ins.uiAutomation.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(context.getSystemService(android.net.ConnectivityManager::class.java).activeNetwork==null)
        withTimeout(30000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        before=repo.snapshot();check(before.accounts.none { it.id.startsWith("f17-") });check(before.documents.none { it.id.contains("f17-") });check(before.entries.none { it.idempotencyKey.startsWith("f17-") })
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
                current.entries.filter { it.idempotencyKey in setOf("opening:f17-euro","f17-dinner","f17-refund","f17-negative-refund")||it.idempotencyKey in (0..7).map { n->"f17-scroll-$n" } }.forEach { entry->writer.execSQL("DELETE FROM postings WHERE entryId=?",arrayOf(entry.id));writer.execSQL("DELETE FROM entries WHERE id=?",arrayOf(entry.id)) }
                current.documents.filter { it.id.contains("f17-")||it.id in settings||it.id in createdPlans||createdPlans.any { id->it.id.startsWith("budgetRevision:$id:")||it.id.startsWith("planRevision:$id:") } }.forEach { repo.dao.deleteDocument(it.id) }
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
        val node=ui.onNode(hasText(label,substring=true) and !hasClickAction() and inBudgetDialog(false)).performScrollTo().assertIsDisplayed()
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
    private fun nativeSourceText(tag:String,fragment:String) {
        val host=checkNotNull(ui.onNodeWithTag(tag).fetchSemanticsNode().layoutInfo.view)
        ins.runOnMainSync {
            val button=checkNotNull(host.findViewWithTag<android.widget.Button>(tag))
            val label=button.text.toString().replace(Regex("[\\u2066-\\u2069]"),"")
            assertTrue("Native source label missing $fragment",label.contains(fragment))
            val layout=checkNotNull(button.layout)
            assertTrue(layout.height<=button.height-button.compoundPaddingTop-button.compoundPaddingBottom)
            repeat(layout.lineCount){line->assertEquals(0,layout.getEllipsisCount(line));assertTrue(layout.getLineRight(line)-layout.getLineLeft(line)<=layout.width+1f)}
            val visible=android.graphics.Rect();assertTrue(button.getGlobalVisibleRect(visible));assertEquals(button.height,visible.height());assertEquals(button.width,visible.width())
            assertEquals(button.resources.getFont(if(ar())R.font.noto_arabic_600 else R.font.manrope_600),button.typeface)
            File(folder,"native-source-layout.txt").appendText("$tag label=$label width=${button.width} height=${button.height} lines=${layout.lineCount}\n")
        }
    }
    private fun nativeEntryLabel() {
        val tag="budget-entry:f17-dinner";val host=checkNotNull(ui.onNodeWithTag(tag).fetchSemanticsNode().layoutInfo.view)
        ins.runOnMainSync {
            val button=checkNotNull(host.findViewWithTag<android.widget.Button>(tag));val node=button.createAccessibilityNodeInfo()
            val label=node.contentDescription.toString().replace(Regex("[\\u2066-\\u2069]"),"")
            assertEquals(listOf("-25 EUR","Budget euro · اليورو",text("Everyday family food, groceries and dining","الطعام والبقالة والمطاعم اليومية للعائلة"),LocalDate.now(ZoneId.of("Africa/Cairo")).toString(),"Family dinner · عشاء العائلة"),label.lines())
            assertEquals("android.widget.Button",node.className);assertTrue(node.isClickable&&node.isEnabled);assertEquals(0,node.childCount)
            val visible=android.graphics.Rect();assertTrue(button.getGlobalVisibleRect(visible));assertEquals(button.height,visible.height());assertEquals(button.width,visible.width())
            assertTrue(button.height+1>=48*context.resources.displayMetrics.density)
            File(folder,"native-entry-label.txt").appendText("$tag $node label=$label\n")
        }
    }
    private fun back() { android.os.ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand("input keyevent 4")).use { it.readBytes() };ui.waitForIdle() }
    private fun inBudgetDialog(matching:Boolean)=hasAnyAncestor(isDialog() and hasAnyDescendant(hasText(if(matching)text("Matching entries","المعاملات المطابقة")else "Family dining · ميزانية طعام العائلة") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)))
    private fun dialogScroll(matching:Boolean=false)=ui.onNode(hasScrollAction() and inBudgetDialog(matching)).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
    private fun waitForMatching()=ui.waitUntil(5000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().size==2&&ui.onAllNodes(hasText(text("Matching entries","المعاملات المطابقة")) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).fetchSemanticsNodes().size==1}
    private fun waitForOverview()=ui.waitUntil(5000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().size==1&&ui.onAllNodes(hasText(text("Matching entries","المعاملات المطابقة")) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).fetchSemanticsNodes().isEmpty()}
    @Test fun overviewGraphAndMatchingEntriesInFourModes() {
        runBlocking {
            val s=repo.snapshot()
            repeat(8) { n->repo.post(Ledger.payment("f17-scroll-$n","f17-scroll-$n",s.accounts.single { it.id=="f17-euro" }.domain(),s.accounts.single { it.id=="f17-food:EUR" }.domain(),Money(1,Currency.EUR),if(n%2==0)EntryKind.EXPENSE else EntryKind.REFUND,"Scroll fixture $n",Instant.now(),"fx:f17-rate")) }
        }
        val beforeStage=InstrumentationRegistry.getArguments().getString("qaStage")=="before"
        for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
            mode(language,theme);open();capture("$language-$theme-overview")
            val palette=vaultColorScheme(theme=="dark");val surface=palette.surfaceContainerHigh.toArgb()
            for(color in listOf(palette.onSurface,palette.onSurfaceVariant,palette.primary,palette.error))assertTrue("Budget text contrast below4.5",ChartColors.contrast(color.toArgb(),surface)>=4.5)
            assertTrue(ChartColors.contrast(ChartColors.visible(android.graphics.Color.parseColor("#66D0AE"),surface),surface)>=3.0)
            ui.onNodeWithTag("budget-matching").performScrollTo().assertIsDisplayed()
            val touch=ui.onNodeWithTag("budget-matching").fetchSemanticsNode().touchBoundsInRoot
            assertTrue(touch.width+1>=48*context.resources.displayMetrics.density&&touch.height+1>=48*context.resources.displayMetrics.density)
            nativeSourceText("budget-matching",text("Matching entries","المعاملات المطابقة"))
            if(beforeStage) {
                ui.onNodeWithText(text("Cumulative spending","الإنفاق التراكمي"),substring=false).performScrollTo().assertIsDisplayed();capture("$language-$theme-graph")
                ui.onNodeWithText(text("Done","تم"),substring=false).performClick();continue
            }
            readable(text("Over budget by ","تجاوز الميزانية بـ ")+money(25000,Currency.EGP))
            readable(text("Cumulative spending","الإنفاق التراكمي"))
            readable(text("Everyday family food, groceries and dining","الطعام والبقالة والمطاعم اليومية للعائلة"))
            readable(text("Budget allowance: ","المتاح للميزانية: ")+money(100000,Currency.EGP));capture("$language-$theme-graph")
            readable(text("Zero baseline: ","خط الصفر: ")+money(0,Currency.EGP));capture("$language-$theme-baseline")
            ui.onNodeWithTag("budget-chart").performScrollTo().assertIsDisplayed();capture("$language-$theme-plot")
            ui.onNodeWithTag("budget-matching").performScrollTo().performClick()
            try {waitForMatching()}catch(failure:Throwable) {
                capture("matching-not-open")
                val host=checkNotNull(ui.onNodeWithTag("budget-matching").fetchSemanticsNode().layoutInfo.view)
                ins.runOnMainSync {
                    val button=checkNotNull(host.findViewWithTag<android.widget.Button>("budget-matching"))
                    File(folder,"matching-native-state.json").writeText(JSONObject().put("inputFocused",button.isFocused).put("focusableInTouchMode",button.isFocusableInTouchMode).put("inTouchMode",button.isInTouchMode).put("windowFocused",button.hasWindowFocus()).put("clickable",button.isClickable).put("node",button.createAccessibilityNodeInfo().toString()).toString(2))
                }
                File(folder,"matching-merged-tree.txt").writeText(ui.onAllNodes(isRoot()).printToString(maxDepth=35))
                throw failure
            }
            ui.onNodeWithTag("budget-entry:f17-dinner").performScrollTo().assertIsDisplayed();capture("$language-$theme-entries")
            nativeEntryLabel()
            val listScroll=dialogScroll(true);assertTrue("Source row did not exercise list scrolling",listScroll>0)
            ui.onNodeWithTag("budget-entry:f17-dinner").performClick()
            ui.onNodeWithText(text("Transaction details","تفاصيل المعاملة"),substring=false).assertIsDisplayed()
            ui.onNodeWithTag("detail-amount-f17-euro").assertTextEquals(money(-2500,Currency.EUR,true));capture("$language-$theme-source")
            back();try { waitForMatching() }catch(failure:Throwable){capture("back-failure");File(folder,"back-window.txt").writeBytes(android.os.ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand("dumpsys window windows")).use { it.readBytes() });throw failure};capture("$language-$theme-returned-entries");ui.onNode(hasText(text("Matching entries","المعاملات المطابقة")) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertExists()
            assertEquals("Matching list lost scroll",listScroll,dialogScroll(true),1f)
            back();waitForOverview()
            ui.onNodeWithText(text("Cumulative spending","الإنفاق التراكمي"),substring=false).assertExists()
            ui.onNodeWithText(text("Daily cumulative spending values","قيم الإنفاق التراكمي اليومية"),substring=false).performScrollTo().performSemanticsAction(SemanticsActions.OnClick){it()}
            ui.onNodeWithTag("budget-day:${month.atDay(1)}").performScrollTo();val dayScroll=dialogScroll()
            nativeSourceText("budget-day:${month.atDay(1)}",month.atDay(1).toString())
            val dayTouch=ui.onNodeWithTag("budget-day:${month.atDay(1)}").fetchSemanticsNode().touchBoundsInRoot
            assertTrue(dayTouch.width+1>=48*context.resources.displayMetrics.density&&dayTouch.height+1>=48*context.resources.displayMetrics.density)
            ui.onNodeWithTag("budget-day:${month.atDay(1)}").performClick()
            waitForMatching();capture("$language-$theme-daily-empty-initial")
            ui.onNodeWithText(text("No spending entries in this period.","لا توجد معاملات إنفاق في هذه الفترة."),substring=false).performScrollTo().assertIsDisplayed();capture("$language-$theme-daily-empty")
            back();waitForOverview()
            assertEquals("Daily overview lost scroll",dayScroll,dialogScroll(),1f)
            ui.onNodeWithTag("budget-day:${LocalDate.now(ZoneId.of("Africa/Cairo"))}").performScrollTo().performClick()
            ui.onNodeWithTag("budget-entry:f17-dinner").assertExists();capture("$language-$theme-daily-entries")
            back()
            ui.onNodeWithText(text("Month","الشهر"),substring=false).performScrollTo().performClick()
            ui.onNodeWithText(month.minusMonths(1).toString(),substring=false).performClick()
            readable(text("Net spending: ","صافي الإنفاق: ")+money(0,Currency.EGP))
            ui.onNodeWithTag("budget-matching").performScrollTo().performClick()
            ui.onNodeWithText(text("No spending entries in this period.","لا توجد معاملات إنفاق في هذه الفترة."),substring=false).performScrollTo().assertIsDisplayed();capture("$language-$theme-empty")
            back();waitForOverview()
            ui.onNodeWithContentDescription(text("Month","الشهر")).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,month.minusMonths(1).toString()))
            ui.onNodeWithText(text("Done","تم"),substring=false).performClick()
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
            ui.onAllNodes(hasText(text("Remaining: ","المتبقي: "),substring=true) and hasAnyAncestor(isDialog())).assertCountEquals(0)
            ui.onNodeWithTag("budget-chart").performScrollTo().assertIsDisplayed();capture("$language-$theme-missing-plot")
            ui.onNodeWithText(text("Daily cumulative spending values","قيم الإنفاق التراكمي اليومية"),substring=false).performScrollTo().performSemanticsAction(SemanticsActions.OnClick){it()}
            val today=LocalDate.now(ZoneId.of("Africa/Cairo"))
            ui.onNodeWithTag("budget-day:$today").performScrollTo()
            nativeSourceText("budget-day:$today",text("Partial total · historical rate missing","إجمالي جزئي · سعر تاريخي مفقود"))
            capture("$language-$theme-partial-day");ui.onNodeWithTag("budget-day:$today").performClick()
            ui.onNodeWithTag("budget-entry:f17-dinner").performScrollTo().assertIsDisplayed()
            ui.onNode(hasText(text("Partial total · historical rate missing","إجمالي جزئي · سعر تاريخي مفقود")) and inBudgetDialog(true)).assertExists();capture("$language-$theme-missing-entries")
            back();waitForOverview()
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
                readable(text("Remaining: ","المتبقي: ")+money(100000-expected,Currency.EGP))
                ui.onAllNodes(hasText(text("Over budget by ","تجاوز الميزانية بـ "),substring=true) and hasAnyAncestor(isDialog())).assertCountEquals(0)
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
    @Test fun unavailableHistoryCanRetryCancelAndRecoverWithoutChangingMoney() {
        val original=runBlocking { repo.dao.document("f17-budget")!! }
        val malformed=JSONObject(original.payload).put("target",Long.MAX_VALUE)
        malformed.getJSONArray("rules").getJSONObject(0).put("target",Long.MAX_VALUE).put("rollover","UNUSED")
        val financial=runBlocking { repo.snapshot() }.entries
        for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
            mode(language,theme);runBlocking { repo.dao.document(original.copy(payload=malformed.toString())) }
            ui.onNodeWithTag("nav-more").performClick();ui.onNodeWithText(text("Budgets","الميزانيات"),substring=false).performScrollTo().performClick()
            ui.onNodeWithTag("budget-details:f17-budget").performScrollTo().performClick()
            readable(text("Budget history is unavailable.","تاريخ الميزانية غير متاح."));capture("$language-$theme-unavailable")
            ui.onNodeWithText(text("Retry","إعادة المحاولة"),substring=false).performScrollTo().performClick()
            readable(text("Budget history is unavailable.","تاريخ الميزانية غير متاح."))
            back();ui.onAllNodes(isDialog()).assertCountEquals(0)
            runBlocking { repo.dao.document(original) };open()
            readable(text("Over budget by ","تجاوز الميزانية بـ ")+money(25000,Currency.EGP));capture("$language-$theme-recovered")
            ui.onNodeWithText(text("Done","تم"),substring=false).performClick()
        }
        assertEquals(financial,runBlocking { repo.snapshot() }.entries)
    }
    private fun osTap(target:SemanticsNodeInteraction) {
        val before=target.fetchSemanticsNode()
        if(generateSequence(before.parent){it.parent}.any { it.config.contains(SemanticsActions.ScrollBy) })target.performScrollTo()
        val node=target.assertIsDisplayed().assertIsEnabled().fetchSemanticsNode()
        val point=node.positionOnScreen+androidx.compose.ui.geometry.Offset(node.size.width/2f,node.size.height/2f)
        val metrics=context.resources.displayMetrics
        check(point.x in 0f..metrics.widthPixels.toFloat()&&point.y in 0f..metrics.heightPixels.toFloat())
        val down=android.os.SystemClock.uptimeMillis()
        for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)) {
            val event=android.view.MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),action,point.x,point.y,0)
            try { assertTrue("OS touch injection refused",ins.uiAutomation.injectInputEvent(event,true)) }finally { event.recycle() }
        }
        osEvents.put(JSONObject().put("kind","OS touch").put("x",point.x).put("y",point.y).put("node",node.id))
        File(folder,"os-input.json").writeText(osEvents.toString(2));ui.waitForIdle()
    }
    private fun osReplace(target:SemanticsNodeInteraction,value:String) {
        osTap(target)
        ui.waitUntil(10000){target.fetchSemanticsNode().config.getOrElse(SemanticsProperties.Focused){false}&&ins.uiAutomation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
        ins.uiAutomation.waitForIdle(100,5000)
        val current=target.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        check(current.length<=80&&current.all { it.code in 32..126 }&&value.all { it.code in 32..126 })
        ins.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_MOVE_END)
        try {
            repeat(current.length) {
                val length=target.fetchSemanticsNode().config[SemanticsProperties.EditableText].text.length
                ins.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_DEL)
                ui.waitUntil(10000){target.fetchSemanticsNode().config[SemanticsProperties.EditableText].text.length==length-1}
            }
        }catch(failure:Throwable) {
            File(folder,"os-clear-failure.json").writeText(JSONObject().put("original",current).put("actual",target.fetchSemanticsNode().config[SemanticsProperties.EditableText].text).put("focused",target.fetchSemanticsNode().config.getOrElse(SemanticsProperties.Focused){false}).put("selection",target.fetchSemanticsNode().config.getOrElse(SemanticsProperties.TextSelectionRange){androidx.compose.ui.text.TextRange.Zero}.toString()).toString(2))
            runCatching {capture("os-clear-failure")}.exceptionOrNull()?.let(failure::addSuppressed);throw failure
        }
        ins.sendStringSync(value)
        try { ui.waitUntil(10000){target.fetchSemanticsNode().config[SemanticsProperties.EditableText].text==value} }catch(failure:Throwable) {
            File(folder,"os-typing-failure.json").writeText(JSONObject().put("expected",value).put("actual",target.fetchSemanticsNode().config[SemanticsProperties.EditableText].text).put("focused",target.fetchSemanticsNode().config.getOrElse(SemanticsProperties.Focused){false}).toString(2))
            runCatching { capture("os-input-failure") }.exceptionOrNull()?.let(failure::addSuppressed);throw failure
        }
        osEvents.put(JSONObject().put("kind","OS keyboard replace").put("value",value));File(folder,"os-input.json").writeText(osEvents.toString(2))
    }
    @Test fun osCreateDatedTargetArchiveRestoreAndCancelInFourModes() {
        val financial=runBlocking { repo.snapshot() }
        for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
            mode(language,theme)
            osTap(ui.onNodeWithTag("nav-more"));osTap(ui.onNode(hasText(text("Budgets","الميزانيات")) and hasClickAction()))
            capture("$language-$theme-plans-before")
            val originalBudgets=runBlocking { repo.snapshot().docs("budgets").associateBy { it.id } }
            osTap(ui.onNodeWithText(text("New budget","ميزانية جديدة")))
            val name="F17 OS $language $theme"
            osReplace(ui.onNode(hasText(text("Name","الاسم")) and hasSetTextAction()),name)
            osTap(ui.onNodeWithContentDescription(text("Account scope","نطاق الحساب")))
            osTap(ui.onNodeWithText("Budget euro · اليورو · EUR"))
            osTap(ui.onNodeWithContentDescription(text("Category scope","نطاق الفئة")))
            osTap(ui.onNodeWithText(text("Everyday family food, groceries and dining","الطعام والبقالة والمطاعم اليومية للعائلة")))
            val target=ui.onNode(hasText(text("Target","الهدف")+" · EGP") and hasSetTextAction())
            osReplace(target,"0");osTap(ui.onNodeWithText(text("Save","حفظ")))
            val reason=operationFailureMessage("Enter an amount greater than zero.",language=="ar")
            ui.waitUntil(30000){ui.onAllNodesWithText(reason).fetchSemanticsNodes().isNotEmpty()}
            capture("$language-$theme-invalid-target")
            assertEquals(originalBudgets,runBlocking { repo.snapshot().docs("budgets").associateBy { it.id } })
            osReplace(target,"1000");osTap(ui.onNodeWithText(text("Save","حفظ")))
            ui.waitUntil(30000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
            val created=runBlocking { repo.snapshot().docs("budgets").filter { it.id !in originalBudgets } }.single();createdPlans+=created.id
            val j=JSONObject(created.payload);assertEquals(name,j.getString("name"));assertEquals("EGP",j.getString("currency"));assertEquals("f17-euro",j.getString("account"));assertEquals("f17-food",j.getString("category"));assertEquals(100000L,j.getLong("target"))
            ui.waitUntil(30000){ui.onAllNodesWithTag("budget-details:${created.id}").fetchSemanticsNodes().isNotEmpty()}
            fun action(label:String)=ui.onNode(hasText(label) and hasClickAction() and hasAnySibling(hasTestTag("budget-details:${created.id}")))
            osTap(action(text("Edit plan","تعديل الخطة")))
            osTap(ui.onNodeWithContentDescription(text("Apply target from","تطبيق الهدف من")))
            osTap(ui.onNodeWithText(month.plusMonths(1).toString()))
            osTap(ui.onNodeWithContentDescription(text("Rollover","الترحيل")))
            osTap(ui.onNodeWithText(text("Carry unused funds","ترحيل المتبقي فقط")))
            osReplace(ui.onNode(hasText(text("Target","الهدف")+" · EGP") and hasSetTextAction()),"2000")
            osTap(ui.onNodeWithText(text("Save","حفظ")))
            ui.waitUntil(30000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
            val updated=runBlocking { repo.dao.document(created.id)!! }
            assertEquals(listOf(BudgetRollover.RESET,BudgetRollover.UNUSED),BudgetPlans.rules(updated).map { it.rollover })
            val periods=runBlocking { BudgetPlans.periods(repo.snapshot(),updated,month.plusMonths(1)) }
            assertEquals(listOf(100000L,200000L),periods.map { it.target });assertEquals(listOf(125000L,0L),periods.map { it.spent });assertEquals(200000L,periods.last().available)
            osTap(ui.onNodeWithTag("budget-details:${created.id}"))
            ui.waitUntil(30000){ui.onAllNodes(hasVisibleText(text("Net spending: 1250 EGP","صافي الإنفاق: 1250 EGP")) and hasAnyAncestor(isDialog())).fetchSemanticsNodes().isNotEmpty()}
            capture("$language-$theme-saved-history")
            osTap(ui.onNodeWithTag("budget-matching"))
            osTap(ui.onNodeWithTag("budget-entry:f17-dinner"))
            ui.waitUntil(10000){ui.onAllNodesWithText(text("Transaction details","تفاصيل المعاملة")).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithTag("detail-amount-f17-euro").assertTextEquals(money(-2500,Currency.EUR,true));capture("$language-$theme-os-source")
            back();waitForMatching()
            back();waitForOverview()
            osTap(ui.onNodeWithText(text("Done","تم")))
            osTap(action(text("Archive plan","أرشفة الخطة")))
            ui.waitUntil(30000){ui.onAllNodesWithTag("budget-details:${created.id}").fetchSemanticsNodes().isEmpty()}
            osTap(ui.onNodeWithText(text("Show archived plans","عرض الخطط المؤرشفة")))
            osTap(ui.onNodeWithTag("budget-details:${created.id}"))
            ui.waitUntil(30000){ui.onAllNodesWithTag("budget-chart").fetchSemanticsNodes().isNotEmpty()};capture("$language-$theme-archived-history")
            assertEquals(periods,runBlocking { BudgetPlans.periods(repo.snapshot(),repo.dao.document(created.id)!!,month.plusMonths(1)) })
            osTap(ui.onNodeWithText(text("Done","تم")));osTap(action(text("Restore plan","استعادة الخطة")))
            ui.waitUntil(30000){!JSONObject(runBlocking { repo.dao.document(created.id)!!.payload }).getBoolean("archived")}
            osTap(ui.onNodeWithText(text("Show archived plans","عرض الخطط المؤرشفة")))
            val beforeCancel=runBlocking { repo.dao.document(created.id)!! }
            osTap(action(text("Edit plan","تعديل الخطة")))
            osReplace(ui.onNode(hasText(text("Name","الاسم")) and hasSetTextAction()),"Unsaved F17 change")
            osTap(ui.onNodeWithText(text("Cancel","إلغاء")))
            ui.waitUntil(30000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()};capture("$language-$theme-cancelled")
            runBlocking { val after=repo.snapshot();assertEquals(beforeCancel,repo.dao.document(created.id));assertEquals(financial.accounts,after.accounts);assertEquals(financial.entries,after.entries) }
        }
    }
}
