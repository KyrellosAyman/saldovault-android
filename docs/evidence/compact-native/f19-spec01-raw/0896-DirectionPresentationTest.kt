package com.saldovault.app

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.MultiParagraph
import androidx.compose.ui.text.MultiParagraphIntrinsics
import androidx.compose.ui.text.resolveDefaults
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.YearMonth
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Native glyph positions, using original financial rows without posting or editing them. */
class DirectionPresentationTest {
    @get:Rule val ui=createEmptyComposeRule()
    @get:Rule val testName=org.junit.rules.TestName()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<MainActivity>
    private lateinit var state:VaultState
    private lateinit var original:String
    private lateinit var folder:File
    private var arabic by mutableStateOf(false)
    private var dark by mutableStateOf(true)
    private var screen by mutableStateOf("record")
    private var balanceAccount by mutableStateOf("f02-egp")
    private val observations=JSONArray()
    private val actionBounds=JSONArray()
    private val failures=mutableListOf<String>()
    private var priorAutomationFlags:Int?=null
    @Before fun setup():Unit=runBlocking {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        withTimeout(20000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        state=repo.snapshot();check(state.userAccounts().map { it.id }.toSet()==setOf("f02-egp","f02-eur","f02-usd","f02-card")&&state.entries.size==8)
        check(state.setting("privacyScreen","true")=="false") { "Synthetic captures require the existing screenshot setting to be off" }
        original=repo.fingerprint()
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,24}").matches(label))
        folder=File(context.filesDir,"qa-f02/$label/direction/${testName.methodName}");check(!folder.exists());check(folder.mkdirs())
        val automation=instrumentation.uiAutomation
        priorAutomationFlags=automation.serviceInfo.flags
        automation.serviceInfo=automation.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { activity->
            activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            val model=ViewModelProvider(activity)[VaultModel::class.java];activity.setContent {
            CompositionLocalProvider(LocalArabic provides arabic,LocalLayoutDirection provides if(arabic)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                MaterialTheme(colorScheme=vaultColorScheme(dark),typography=compactTypography(arabic)) {
                    Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                        if(screen=="card")AccountDetails(state,model,"f02-card"){}
                        else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            when(screen) {
                                "record"->EntryCard(state,state.entries.single { it.idempotencyKey=="f02-lunch" }){}
                                "money"->{Currency.entries.forEach { currency->for(value in listOf(-123456L,123456L))Text(money(value,currency,signed=true)) };Text("مطعم Cairo · A-7 / 123")}
                                "chart"->ReportsPage(state,activity)
                                "balances"->BalanceHistorySection(state,LocalDate.parse("2026-10-20"),LocalDate.now(state.homeZone()),balanceAccount)
                                "date-entry"->EntryEditor(state,model){}
                            }
                        }
                    }
                }
            }
        } }
    }
    @After fun close()=runBlocking {
        try { if(::folder.isInitialized)File(folder,"observations.json").writeText(JSONObject().put("fontScale",context.resources.configuration.fontScale).put("observations",observations).put("actionBounds",actionBounds).put("failures",JSONArray(failures)).toString(2)) }
        finally {
            priorAutomationFlags?.let { prior->instrumentation.uiAutomation.serviceInfo=instrumentation.uiAutomation.serviceInfo.apply { flags=prior } }
            if(::scenario.isInitialized)scenario.close()
            if(::original.isInitialized)assertEquals("Presentation changed original financial/configuration rows",original,repo.fingerprint())
        }
    }
    private fun text(matcher:SemanticsMatcher):TextLayoutResult {
        val node=ui.onNode(matcher,useUnmergedTree=true).performScrollTo().assertIsDisplayed().fetchSemanticsNode()
        val layouts=mutableListOf<TextLayoutResult>();check(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
        val raw=layouts.single();val input=raw.layoutInput
        // Editable fields expose the painted result directly, unlike String text semantics.
        if(node.config.contains(androidx.compose.ui.semantics.SemanticsProperties.EditableText))return raw
        // shortcut: Compose 1.9.4 omits RTL defaults in semantic String re-layout; remove when it matches paint.
        return TextLayoutResult(input,MultiParagraph(
            MultiParagraphIntrinsics(input.text,resolveDefaults(input.style,input.layoutDirection),input.placeholders,input.density,input.fontFamilyResolver),
            input.constraints,input.maxLines,input.overflow
        ),raw.size)
    }
    private fun order(label:String,layout:TextLayoutResult,offsets:List<Int>) {
        val boxes=offsets.map(layout::getBoundingBox)
        val ordered=boxes.zipWithNext().all { (a,b)->a.center.x<b.center.x&&kotlin.math.abs(a.center.y-b.center.y)<1f }
        observations.put(JSONObject().put("case",label).put("arabic",arabic).put("dark",dark).put("text",layout.layoutInput.text.text).put("layoutDirection",layout.layoutInput.layoutDirection.toString()).put("textDirection",layout.layoutInput.style.textDirection.toString()).put("offsets",JSONArray(offsets)).put("bounds",JSONArray(boxes.map { it.toString() })).put("ordered",ordered))
        if(!ordered)failures+="$label/$arabic/$dark"
    }
    private fun measureBounds(label:String,target:SemanticsNodeInteraction,action:Boolean) {
        val frame=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        val width=frame.width;val height=frame.height;frame.recycle()
        val node=target.fetchSemanticsNode();val position=node.positionOnScreen
        val dx=position.x-node.positionInRoot.x;val dy=position.y-node.positionInRoot.y
        val visual=RectF(position.x,position.y,position.x+node.size.width,position.y+node.size.height)
        val clipped=node.boundsInRoot.let { RectF(it.left+dx,it.top+dy,it.right+dx,it.bottom+dy) }
        val touch=node.touchBoundsInRoot.let { RectF(it.left+dx,it.top+dy,it.right+dx,it.bottom+dy) }
        val density=node.layoutInfo.density.density;val minimum=48*density
        fun onScreen(bounds:RectF)=!bounds.isEmpty&&bounds.left>=-0.5f&&bounds.top>=-0.5f&&bounds.right<=width+0.5f&&bounds.bottom<=height+0.5f
        val complete=onScreen(visual)&&clipped.left<=visual.left+0.5f&&clipped.top<=visual.top+0.5f&&clipped.right>=visual.right-0.5f&&clipped.bottom>=visual.bottom-0.5f
        val touch48=touch.width()+0.5f>=minimum&&touch.height()+0.5f>=minimum
        val imeVisible=instrumentation.uiAutomation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        val fits=complete&&!imeVisible&&(!action||(touch48&&onScreen(touch)))
        actionBounds.put(JSONObject().put("case",label).put("arabic",arabic).put("dark",dark).put("action",action)
            .put("visualBounds",visual.toString()).put("visibleBounds",clipped.toString()).put("touchBounds",touch.toString())
            .put("visualWidthPixels",visual.width()).put("visualHeightPixels",visual.height()).put("touchWidthPixels",touch.width()).put("touchHeightPixels",touch.height())
            .put("density",density).put("minimumTouchPixels",minimum).put("screenWidthPixels",width).put("screenHeightPixels",height)
            .put("screenWidthDp",context.resources.configuration.screenWidthDp).put("screenHeightDp",context.resources.configuration.screenHeightDp)
            .put("fontScale",context.resources.configuration.fontScale).put("imeVisible",imeVisible).put("fullyVisible",complete).put("touch48dp",touch48).put("fits",fits))
        if(!fits)failures+="$label/$arabic/$dark full=$complete touch48=$touch48"
    }
    private fun capture(name:String) {
        scenario.onActivity { check(it.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE==0) }
        val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        try {
            check((image.height/8 until image.height*7/8 step 20).any { y->(image.width/8 until image.width*7/8 step 20).any { x->image.getPixel(x,y) and 0xFFFFFF!=0 } }) { "Protected black frames are not visual evidence" }
            File(folder,"$name.png").outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG,100,it)) }
        }finally { image.recycle() }
        File(folder,"$name.txt").writeText(ui.onAllNodes(isRoot(),useUnmergedTree=true).printToString(maxDepth=40))
    }
    private fun modes(target:String,check:()->Unit) {
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            ui.runOnUiThread { screen=target;arabic=ar;dark=theme };ui.waitForIdle()
            ui.stableNativeScreenshot(instrumentation.uiAutomation).recycle()
            check();capture("${if(ar)"ar"else"en"}-${if(theme)"dark"else"light"}")
        }
        assertTrue("Native direction failures: $failures",failures.isEmpty())
    }
    @Test fun datesAndMixedMerchantsKeepTheirLogicalTokenOrder()=modes("record") {
        val date=text(hasText("2026-10-20",substring=true));val at=date.layoutInput.text.text.indexOf("2026-10-20")
        order("year-month-day",date,listOf(at,at+5,at+8))
        val merchant=text(hasText("Cafe القاهرة 123 / A-7",substring=true));val value=merchant.layoutInput.text.text
        order("merchant-original",merchant,listOf(value.indexOf("Cafe"),value.indexOf("A-7")))
        val name=text(hasText("Cash القاهرة",substring=true));val label=name.layoutInput.text.text
        order("mixed-account",name,listOf(label.indexOf("Cash"),label.indexOf("القاهرة")))
        measureBounds("entry-card",ui.onNodeWithTag("entry-${state.entries.single { it.idempotencyKey=="f02-lunch" }.id}"),true)
    }
    @Test fun signedAmountsKeepSignDigitsAndCurrencyTogether()=modes("money") {
        for(currency in Currency.entries)for(value in listOf(-123456L,123456L)) {
            val layout=text(hasText(money(value,currency,signed=true)));val token=layout.layoutInput.text.text
            order("$value-$currency",layout,listOf(token.indexOf(if(value<0)'-'else'+'),token.indexOf('1'),token.indexOf(currency.name)))
        }
        val mixed=text(hasText("مطعم Cairo · A-7 / 123"));val value=mixed.layoutInput.text.text
        order("arabic-first-latin-code",mixed,listOf(value.indexOf("A-7"),value.indexOf("A-7")+2))
        order("arabic-first-number",mixed,listOf(value.indexOf("123"),value.indexOf("123")+2))
    }
    @Test fun cardSuffixAndStatementDatesStayLeftToRight()=modes("card") {
        val suffix=text(hasText("5678",substring=true));val start=suffix.layoutInput.text.text.indexOf("5678")
        order("last-four",suffix,listOf(start,start+3));capture("${if(arabic)"ar"else"en"}-${if(dark)"dark"else"light"}-suffix")
        val statement=text(hasText("2026-10-20",substring=true));val value=statement.layoutInput.text.text;val at=value.indexOf("2026-10-20")
        order("statement-date",statement,listOf(at,at+5,at+8))
        val due=value.indexOf("2026-11-15");check(due>=0);order("due-date",statement,listOf(due,due+5,due+8))
    }
    @Test fun chartMonthLabelsUseTheCurrentLanguage()=modes("chart") {
        ui.onNodeWithText(if(arabic)"الدخل والإنفاق الشهري"else"Monthly income & spending").performScrollTo().assertIsDisplayed()
        val expected=YearMonth.now(state.homeZone()).format(DateTimeFormatter.ofPattern("LLLL uuuu",Locale.forLanguageTag(if(arabic)"ar"else"en")))
        val present=ui.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty()
        observations.put(JSONObject().put("case","chart-month").put("arabic",arabic).put("dark",dark).put("expected",expected).put("present",present))
        if(!present)failures+="chart-month/$arabic/$dark"else ui.onNodeWithText(expected).performScrollTo().assertIsDisplayed()
    }
    @Test fun balanceHistoryLabelsKeepDatesAndPositiveNegativeValuesLegible()=modes("balances") {
        for(account in listOf("f02-egp","f02-card")) {
            ui.runOnUiThread { balanceAccount=account }
            val expected=(if(arabic)"آخر رصيد معلوم: "else"Last known: ")+money(state.balance(account),Currency.EGP)
            ui.waitUntil(10000){ui.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty()}
            val last=text(hasText(expected));val value=last.layoutInput.text.text;val digit=value.indexOfFirst { it in '0'..'9' }
            order("balance-$account",last,if(state.balance(account)<0)listOf(value.indexOf('-'),digit,value.indexOf("EGP"))else listOf(digit,value.indexOf("EGP")))
            capture("${if(arabic)"ar"else"en"}-${if(dark)"dark"else"light"}-$account-chart")
            val day=LocalDate.now(state.homeZone()).toString();val date=text(hasText(day));val at=date.layoutInput.text.text.indexOf(day)
            order("balance-day-$account",date,listOf(at,at+5,at+8))
        }
    }
    @Test fun dateEntryNormalizesKeyboardDigitsWithoutChangingNotesOrSaving()=modes("date-entry") {
        val more=if(arabic)"تفاصيل إضافية"else"More details"
        if(ui.onAllNodesWithText(more).fetchSemanticsNodes().isNotEmpty())ui.onNodeWithText(more).performScrollTo().performClick()
        fun field(label:String)=ui.onNode(hasSetTextAction() and hasText(label))
        val amount=if(arabic)"المبلغ · EGP"else"Amount · EGP"
        val note=if(arabic)"التاجر أو ملاحظة"else"Merchant or note"
        val date=if(arabic)"التاريخ · سنة-شهر-يوم"else"Date · YYYY-MM-DD"
        val originalNote="Cafe القاهرة 123 / A-7"
        field(amount).performScrollTo().performTextReplacement("12.5")
        field(note).performScrollTo().performTextReplacement(originalNote)
        for((script,input,expected) in listOf(Triple("arabic","٢٠٢٦-١٠-٢٠","2026-10-20"),Triple("persian","۲۰۲۶-۱۰-۲۰","2026-10-20"),Triple("latin","2026-10-20","2026-10-20"),Triple("invalid","٢٠٢٦-١٣-٤٠","2026-13-40"))) {
            field(date).performScrollTo().performTextReplacement(input)
            field(date).performImeAction()
            capture("${if(arabic)"ar"else"en"}-${if(dark)"dark"else"light"}-$script-date")
            assertEquals("Date rendering must preserve the original IME input",input,field(date).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.InputText].text)
            field(date).assertTextContains(expected)
            val layout=text(hasSetTextAction() and hasText(input))
            assertEquals(expected,layout.layoutInput.text.text)
            order("date-entry-$script",layout,listOf(0,5,8))
            field(amount).assertTextContains("12.5");field(note).assertTextContains(originalNote)
        }
        field(date).performScrollTo().performTextReplacement("2026-10-20")
        field(date).performTextInputSelection(androidx.compose.ui.text.TextRange(5,7))
        field(date).performTextInput("١١")
        field(date).assertTextContains("2026-11-20")
        assertEquals("2026-١١-20",field(date).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.InputText].text)
        assertEquals(androidx.compose.ui.text.TextRange(7),field(date).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.TextSelectionRange])
        field(date).performImeAction()
        order("date-entry-middle-edit",text(hasSetTextAction() and hasText("2026-11-20")),listOf(0,5,8))
        field(note).assertTextContains(originalNote)
        capture("${if(arabic)"ar"else"en"}-${if(dark)"dark"else"light"}-middle-date")
        ui.waitUntil(15000){instrumentation.uiAutomation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
        field(date).performScrollTo()
        measureBounds("date-field-ime-closed",field(date),false)
        for(label in if(arabic)listOf("حفظ","إلغاء")else listOf("Save","Cancel"))
            measureBounds("$label-ime-closed",ui.onNode(hasText(label) and hasClickAction() and hasAnyAncestor(isDialog())),true)
    }
}
