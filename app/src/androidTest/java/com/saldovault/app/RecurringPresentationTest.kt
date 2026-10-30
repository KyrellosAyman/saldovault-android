package com.saldovault.app

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.MultiParagraph
import androidx.compose.ui.text.MultiParagraphIntrinsics
import androidx.compose.ui.text.resolveDefaults
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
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
import org.junit.rules.TestName
import java.io.File
import java.time.*

/** Synthetic presentation only. Invalid submissions and Cancel never post to the real wallet. */
class RecurringPresentationTest {
    @get:Rule val ui=createEmptyComposeRule()
    @get:Rule val testName=TestName()
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val context=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<ComponentActivity>
    private lateinit var before:String
    private lateinit var folder:File
    private lateinit var original:VaultState
    private lateinit var model:VaultModel
    private var stage by mutableStateOf("bills")
    private var mode by mutableStateOf(0)
    private var generation by mutableStateOf(0)
    private var flags:Int?=null
    @Before fun setup():Unit=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        withTimeout(20000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        before=repo.fingerprint();check(before=="6ec307854a40d4320d594e6fb772d2dd2690054ea7f0ac548f4492400cd027d2")
        InstrumentationRegistry.getArguments().getString("expectedFont")?.let { check(kotlin.math.abs(context.resources.configuration.fontScale-it.toFloat())<0.01f) }
        original=repo.snapshot();check(original.entries.isEmpty()&&original.userAccounts().isEmpty())
        val label=InstrumentationRegistry.getArguments().getString("evaluationLabel")?:"presentation"
        require(Regex("[a-z0-9-]{1,40}").matches(label))
        folder=File(context.filesDir,"qa-ux-f16/$label/${testName.methodName}");check(!folder.exists());check(folder.mkdirs())
        flags=instrumentation.uiAutomation.serviceInfo.flags
        instrumentation.uiAutomation.serviceInfo=instrumentation.uiAutomation.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        scenario=ActivityScenario.launch(ComponentActivity::class.java)
        scenario.onActivity { activity->
            model=ViewModelProvider(activity)[VaultModel::class.java]
            activity.setContent {
                val ar=mode>=2
                CompositionLocalProvider(LocalArabic provides ar,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    MaterialTheme(colorScheme=vaultColorScheme(mode%2==0),typography=compactTypography(ar)) {
                        key(mode,stage,generation) {
                            val state=sample(stage=="overflow")
                            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                                when(stage) {
                                    "new"->RecurringEditor(state,model){stage="empty"}
                                    "edit"->RecurringEditor(state,model,"rule"){stage="bills"}
                                    "settle"->SettleEditor(state,model,"partial"){stage="bills"}
                                    "empty"->BillsPage(original,model,{}, {})
                                    else->BillsPage(state,model,{}, {})
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    @After fun cleanup():Unit=runBlocking {
        // No fixture rows are written; verify before closing the host or doing evidence I/O.
        val after=if(::before.isInitialized)repo.fingerprint()else null
        if(::scenario.isInitialized)scenario.close()
        flags?.let { old->instrumentation.uiAutomation.serviceInfo=instrumentation.uiAutomation.serviceInfo.apply { flags=old } }
        if(::folder.isInitialized)File(folder,"wallet.json").writeText(JSONObject().put("before",before).put("after",after).put("exactWalletUnchanged",before==after).toString())
        if(::before.isInitialized)assertEquals("Presentation changed actual wallet",before,after)
    }
    private fun sample(overflow:Boolean=false):VaultState {
        val zone=ZoneId.of("Africa/Cairo");val today=LocalDate.now(zone)
        val rule=JSONObject().put("name","Synthetic rent").put("account","bank").put("category","housing").put("minor",10000).put("currency","EGP").put("anchor",today.toString()).put("time","09:00").put("zone",zone.id).put("every",1).put("unit","MONTHS").put("weekday",5).put("nth",-1).put("lead",7).put("active",false).put("auto",false)
        fun due(id:String,day:LocalDate,paid:Boolean=false):DocumentRow {
            val allocation=if(paid)JSONArray().put(JSONObject().put("id","payment").put("principal",if(stage=="interest")0 else 2500).put("interest",200).put("fees",100).put("paidAt",today.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()))else JSONArray()
            if(stage=="undated"&&paid)allocation.getJSONObject(0).remove("paidAt")
            return DocumentRow(id,"occurrence",JSONObject().put("rule","rule").put("name",if(id=="partial")"Partial synthetic rent"else"Synthetic rent").put("account","bank").put("category","housing").put("currency","EGP").put("expectedMinor",if(overflow)Long.MAX_VALUE else 10000L).put("dueAt",day.atTime(9,0).atZone(zone).toInstant().toEpochMilli()).put("localDate",day.toString()).put("allocations",allocation).toString())
        }
        if(stage=="edit")rule.put("zone","Asia/Tokyo").put("auto",true).put("every",2).put("end",today.plusYears(1).toString()).put("maxCount",5).put("loanAccount","mortgage")
        val partial=due("partial",if(stage=="future-partial")today.plusDays(2)else today.minusDays(2),!overflow)
        val first=if(stage=="history")partial.copy(payload=JSONObject(partial.payload).put("allocations",JSONArray((0..14).map { n->JSONObject().put("id","history-$n").put("principal",1).put("interest",1).put("fees",1).put("paidAt",today.minusDays(15L-n).atStartOfDay(zone).toInstant().toEpochMilli()) })).toString())else partial
        val next=due("next",if(stage=="due")today else today.plusDays(3))
        val future=when(stage) {
            "due"->next.copy(payload=JSONObject(next.payload).put("dueAt",today.atTime(LocalTime.MAX).atZone(zone).toInstant().toEpochMilli()).toString())
            "prepared"->next.copy(payload=JSONObject(next.payload).put("preparedAt",Instant.now().toEpochMilli()).toString())
            else->next
        }
        return original.copy(accounts=original.accounts+listOf(AccountRow("bank","Synthetic bank","EGP","ASSET"),AccountRow("other","Other bank","EGP","ASSET"),AccountRow("euro","Euro bank","EUR","ASSET"),AccountRow("mortgage","Synthetic mortgage","EGP","LIABILITY")),documents=original.documents+listOf(DocumentRow("rule","recurring",rule.toString()),first,future))
    }
    private fun show(surface:String,index:Int=0) { ui.runOnUiThread { stage=surface;mode=index;generation++ };ui.waitForIdle() }
    private fun capture(name:String) {
        ui.waitForIdle();instrumentation.waitForIdleSync()
        ui.waitUntil(10000){instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString()==context.packageName}
        val bitmap=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        try { File(folder,"$name.png").outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { bitmap.recycle() }
        assertEquals(context.packageName,instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString())
        val automation=instrumentation.uiAutomation
        automation.clearCache()
        val dialogs=ui.onAllNodes(isDialog()).fetchSemanticsNodes()
        val actions=JSONArray()
        if(dialogs.isNotEmpty()) {
            var previous:String?=null
            val observations=JSONArray()
            ui.waitUntil(10000) {
                automation.clearCache()
                val active=automation.windows.singleOrNull { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION&&it.isActive&&it.isFocused&&it.root?.packageName?.toString()==context.packageName }?:return@waitUntil false
                val ime=automation.windows.singleOrNull { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.let { android.graphics.Rect().also(it::getBoundsInScreen) }
                val frames=JSONArray();var fits=true
                for(label in if(mode>=2)listOf("حفظ","إلغاء")else listOf("Save","Cancel")) {
                    var action=nativeNamed(active.root,label)
                    while(action!=null&&!action.isClickable)action=action.parent
                    if(action==null){fits=false;continue}
                    val bounds=android.graphics.Rect().also(action::getBoundsInScreen)
                    val node=ui.onNode(hasText(label) and hasClickAction()).fetchSemanticsNode()
                    val point=node.positionOnScreen;val min=with(node.layoutInfo.density){48.dp.toPx()}
                    val complete=bounds.width()+1>=min&&bounds.height()+1>=min&&bounds.left>=0&&bounds.top>=0&&bounds.right<=context.resources.displayMetrics.widthPixels&&bounds.bottom<=context.resources.displayMetrics.heightPixels&&bounds.left<=point.x+1&&bounds.top<=point.y+1&&bounds.right>=point.x+node.size.width-1&&bounds.bottom>=point.y+node.size.height-1&&(ime==null||bounds.bottom<=ime.top)
                    fits=fits&&complete
                    frames.put(JSONObject().put("label",label).put("native",bounds.toString()).put("paintedPosition",point.toString()).put("paintedSize",node.size.toString()).put("minimumPixels",min).put("complete",complete))
                }
                val geometry=JSONObject().put("ime",ime?.toString()).put("actions",frames).toString()
                observations.put(JSONObject(geometry));File(folder,"$name-geometry.json").writeText(observations.toString(2))
                val settled=fits&&geometry==previous;previous=geometry;settled
            }
            // Native accessibility geometry can lag the already-stable IME pixels; retain the final settled frame.
            val settled=ui.stableNativeScreenshot(automation)
            try { File(folder,"$name.png").outputStream().use { check(settled.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { settled.recycle() }
        }
        automation.clearCache()
        val window=automation.windows.single { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION&&it.isActive&&it.isFocused&&it.root?.packageName?.toString()==context.packageName }
        if(dialogs.isNotEmpty()) {
            val title=when(stage){"new"->if(mode>=2)"مصروف متكرر"else"Recurring expense";"edit"->if(mode>=2)"تعديل المصروف المتكرر"else"Edit recurring expense";"settle"->if(mode>=2)"السداد الفعلي"else"Actual payment";else->if(mode>=2)"تصحيح السداد الفعلي"else"Correct actual payment"}
            assertEquals("Focused native dialog must own its window title",title,window.title?.toString())
            for(label in if(mode>=2)listOf("حفظ","إلغاء")else listOf("Save","Cancel")) {
                var action=requireNotNull(nativeNamed(window.root,label))
                while(!action.isClickable)action=requireNotNull(action.parent)
                val bounds=android.graphics.Rect().also(action::getBoundsInScreen)
                val node=ui.onNode(hasText(label) and hasClickAction()).fetchSemanticsNode()
                val point=node.positionOnScreen;val min=with(node.layoutInfo.density){48.dp.toPx()}
                assertTrue("Complete 48dp native dialog action: $label $bounds",bounds.width()+1>=min&&bounds.height()+1>=min&&bounds.left>=0&&bounds.top>=0&&bounds.right<=context.resources.displayMetrics.widthPixels&&bounds.bottom<=context.resources.displayMetrics.heightPixels&&bounds.left<=point.x+1&&bounds.top<=point.y+1&&bounds.right>=point.x+node.size.width-1&&bounds.bottom>=point.y+node.size.height-1)
                val ime=automation.windows.singleOrNull { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.let { android.graphics.Rect().also(it::getBoundsInScreen) }
                assertTrue("Dialog action must clear actual IME",ime==null||bounds.bottom<=ime.top)
                actions.put(JSONObject().put("label",label).put("bounds",bounds.toString()).put("minimumPixels",min).put("ime",ime?.toString()))
            }
        }
        val layouts=ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),useUnmergedTree=true).fetchSemanticsNodes()
        val measurements=JSONArray()
        for(node in layouts) {
            if(node.config.contains(SemanticsProperties.EditableText))continue
            val results=mutableListOf<TextLayoutResult>();node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            for(raw in results) {
                assertEquals("Semantic and placed text size must agree",node.size,raw.size)
                val input=raw.layoutInput
                // shortcut: pinned Compose 1.9.4 String semantics omit RTL paint defaults; remove when semantics match paint.
                val r=TextLayoutResult(input,MultiParagraph(MultiParagraphIntrinsics(input.text,resolveDefaults(input.style,input.layoutDirection),input.placeholders,input.density,input.fontFamilyResolver),Constraints(maxWidth=node.size.width),input.maxLines,input.overflow),node.size)
                val full=!r.didOverflowHeight&&(0 until r.lineCount).all { line->!r.isLineEllipsized(line)&&r.getLineLeft(line)>=-1f&&r.getLineRight(line)<=r.size.width+1f&&r.getLineBottom(line)<=r.size.height+1f }
                measurements.put(JSONObject().put("text",input.text.text).put("size",node.size.toString()).put("rawLines",raw.lineCount).put("paintLines",r.lineCount).put("paintWidth",r.multiParagraph.width).put("full",full))
                File(folder,"$name-layout.json").writeText(measurements.toString(2))
                assertTrue("Text must wrap without truncation in $name: ${input.text.text}, size=${r.size}, paragraph=${r.multiParagraph.width}/${r.multiParagraph.height}",full)
            }
        }
        File(folder,"$name.json").writeText(JSONObject().put("stage",stage).put("mode",mode).put("fontScale",context.resources.configuration.fontScale).put("widthDp",context.resources.configuration.screenWidthDp).put("heightDp",context.resources.configuration.screenHeightDp).put("nativeForeground",context.packageName).put("focusedDialog",dialogs.isNotEmpty()).put("actions",actions).put("checkedTextLayouts",layouts.size).put("stableNativeFrame",true).toString())
    }
    private fun nativeNamed(node:android.view.accessibility.AccessibilityNodeInfo?,label:String):android.view.accessibility.AccessibilityNodeInfo? {
        if(node==null||!node.refresh())return null
        if(node.isVisibleToUser&&!node.isEditable&&(node.text?.toString()==label||node.contentDescription?.toString()==label))return node
        for(index in 0 until node.childCount)nativeNamed(node.getChild(index),label)?.let { return it }
        return null
    }
    @Test fun captureCurrentBillsEmptyNewPaymentAndInvalidStates() {
        for(index in 0..3)for(surface in listOf("bills","empty","new","settle")) {
            show(surface,index);capture("mode-$index-$surface")
            if(surface=="new") { ui.onNodeWithText(if(index>=2)"حفظ"else"Save").performClick();ui.waitUntil(10000){!model.busy.value};capture("mode-$index-new-error") }
            if(surface=="settle") {
                ui.onNode(hasSetTextAction() and hasText(if(index>=2)"المبلغ المسدد من القسط"else"Actual installment paid",substring=true)).performScrollTo().performTextReplacement("0")
                ui.onNodeWithText(if(index>=2)"حفظ"else"Save").performClick();ui.waitUntil(10000){!model.busy.value};capture("mode-$index-payment-error");ui.runOnIdle { model.clearMessage() }
            }
        }
    }
    @Test fun unpaidRowsPrecedeSchedulesAndPartialOverdueKeepsBothFacts() {
        show("bills")
        val due=ui.onNodeWithText("Partial synthetic rent").fetchSemanticsNode().positionOnScreen.y
        val schedule=ui.onNode(hasText("Prepare future occurrences") and isToggleable()).fetchSemanticsNode().positionOnScreen.y
        assertTrue("Unpaid rows must precede schedule controls",due<schedule)
        ui.onNodeWithText("Partially paid · overdue").assertExists()
    }
    @Test fun commonEditorDisclosesAdvancedFieldsAndPreviewsDates() {
        show("new")
        ui.onNodeWithText("Every").assertDoesNotExist()
        ui.onNodeWithText("Next dates").assertExists()
        ui.onNodeWithText("Advanced schedule").performScrollTo().assertExists()
    }
    @Test fun paymentShowsExactCashTotalAndKeepsErrorsInline() {
        show("settle")
        ui.onNodeWithText("Total cash paid: ",substring=true).assertExists()
        ui.onNode(hasSetTextAction() and hasText("Actual installment paid",substring=true)).performTextReplacement("0")
        ui.onNodeWithText("Save").performClick();ui.waitUntil(10000){!model.busy.value}
        assertNull(model.message.value)
        ui.onNodeWithText("Enter a total payment greater than zero.").assertExists()
    }
    @Test fun aggregateOverflowShowsRecoverableNativeError() {
        for(index in 0..3) {
            val error=operationFailureMessage("long overflow",index>=2)
            show("overflow",index)
            ui.onNodeWithText(error).assertExists()
            ui.onNodeWithText("Partial synthetic rent").assertExists()
            capture("mode-$index-overflow")
            show("bills",index)
            ui.onNodeWithText(error).assertDoesNotExist()
        }
    }
    @Test fun allPresetsAndAdvancedLimitsPreviewWithoutPosting() {
        for(index in 0..3) {
            show("new",index);val ar=index>=2
            val names=if(ar)listOf("أيام","أسابيع","أشهر","سنوات","يوم محدد كل شهر","أيام أسبوع محددة","آخر يوم في الشهر")else listOf("Days","Weeks","Months","Years","Weekday each month","Selected weekdays","Last day of month")
            for((n,label)in names.withIndex()) {
                ui.onNode(hasText(if(ar)"الفترة"else"Period") and hasClickAction()).performScrollTo().performClick()
                ui.onNodeWithText(label,useUnmergedTree=true).performScrollTo().performClick()
                val r=Recurrence("preview",LocalDate.now(ZoneId.of("Africa/Cairo")),unit=RepeatUnit.entries[n])
                for(date in recurringPreview(r,r.anchor))assertTrue(ui.onAllNodesWithText(date.date.toString()).fetchSemanticsNodes().isNotEmpty())
                if(n==5) {
                    val monday=java.time.DayOfWeek.MONDAY.getDisplayName(java.time.format.TextStyle.FULL,if(ar)java.util.Locale("ar")else java.util.Locale.ENGLISH)
                    ui.onNode(isToggleable() and hasText(monday)).performScrollTo().performClick().assertIsOn()
                }
                capture("mode-$index-pattern-$n")
            }
            val disclosure=ui.onNode(hasText(if(ar)"خيارات الجدول المتقدمة"else"Advanced schedule") and hasClickAction())
            disclosure.performScrollTo().performClick()
            ui.onNode(hasText(if(ar)"أقصى عدد للاستحقاقات · اختياري"else"Maximum occurrences · optional") and hasSetTextAction()).performScrollTo().performTextReplacement("1")
            disclosure.performScrollTo()
            ui.stableNativeScreenshot(instrumentation.uiAutomation).recycle()
            val prior=disclosure.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
            disclosure.performSemanticsAction(SemanticsActions.OnClick){check(it())};ui.waitForIdle()
            val after=disclosure.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
            File(folder,"mode-$index-disclosure.json").writeText(JSONObject().put("before",prior).put("after",after).toString())
            capture("mode-$index-after-collapse")
            disclosure.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,if(ar)"مطوي"else"Collapsed"))
            ui.onNodeWithText(if(ar)"كل"else"Every").assertDoesNotExist()
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();ui.waitForIdle()
            show("new",index);ui.onNodeWithText(if(ar)"كل"else"Every").assertDoesNotExist()
        }
    }
    @Test fun editLoadsSavedZoneLimitsAndLegacyAutomationOff() {
        for(index in 0..3) {
            show("edit",index);val ar=index>=2
            ui.onNodeWithText("Synthetic rent").assertExists()
            ui.onNodeWithText("100.00").assertExists()
            ui.onNodeWithText("09:00 · "+timeZoneLabel(ZoneId.of("Asia/Tokyo"),ar)).assertExists()
            ui.onNode(isToggleable() and hasText(if(ar)"تجهيز القيود المتوقعة تلقائياً"else"Automatically prepare expected records")).performScrollTo().assertIsOff()
            ui.onNodeWithText(if(ar)"خيارات الجدول المتقدمة"else"Advanced schedule").performScrollTo().performClick()
            ui.onNode(hasSetTextAction() and hasText(if(ar)"كل"else"Every")).assertTextContains("2")
            ui.onNode(hasSetTextAction() and hasText(if(ar)"أقصى عدد للاستحقاقات · اختياري"else"Maximum occurrences · optional")).assertTextContains("5")
            capture("mode-$index-edit")
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
        }
    }
    @Test fun paymentInvalidInputsRemainInlineClearAndNeverPost() {
        for(index in 0..3) {
            show("settle",index);val ar=index>=2
            val principal=ui.onNode(hasSetTextAction() and hasText(if(ar)"المبلغ المسدد من القسط"else"Actual installment paid",substring=true))
            for((value,en)in listOf("-1" to "Use non-negative principal, interest and fees.","0" to "Enter a total payment greater than zero.","75.01" to "Principal cannot exceed the remaining installment.","92233720368547758.08" to "This amount exceeds the supported range. Use a smaller amount.")) {
                principal.performScrollTo().performTextReplacement(value)
                ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick();ui.waitUntil(10000){!model.busy.value}
                val expected=operationFailureMessage(en,ar);ui.onNodeWithText(expected).assertExists();assertNull(model.message.value)
                capture("mode-$index-payment-invalid-${value.replace('.','-')}")
                principal.performScrollTo().performTextReplacement("75");ui.onNodeWithText(expected).assertDoesNotExist()
            }
            val date=ui.onNode(hasSetTextAction() and hasText(if(ar)"تاريخ السداد"else"Payment date"))
            for((value,en)in listOf("2026-02-30" to "Enter a valid date in YYYY-MM-DD format.",LocalDate.now(original.homeZone()).plusDays(1).toString() to "Choose today or an earlier date.")) {
                date.performScrollTo().performTextReplacement(value);ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick();ui.waitUntil(10000){!model.busy.value}
                ui.onNodeWithText(operationFailureMessage(en,ar)).assertExists();assertNull(model.message.value)
                date.performScrollTo().performTextReplacement(LocalDate.now(original.homeZone()).toString())
            }
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
        }
    }
    @Test fun oldHistoryRemainsReachableAndBlankCorrectionStaysInline() {
        for(index in 0..3) {
            val ar=index>=2;val correct=if(ar)"تصحيح هذا السداد"else"Correct this payment"
            val error=operationFailureMessage("Enter a correction reason, up to 500 characters.",ar)
            show("history",index)
            ui.onAllNodesWithText(correct).assertCountEquals(12)
            ui.onNodeWithText(if(ar)"عرض المزيد من تاريخ السداد"else"Show more payment history").performScrollTo().performClick()
            ui.onAllNodesWithText(correct).assertCountEquals(15)
            ui.onAllNodesWithText(correct).onLast().performScrollTo().performClick()
            ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick();ui.waitUntil(10000){!model.busy.value}
            ui.onNodeWithText(error).assertExists();assertNull(model.message.value)
            capture("mode-$index-old-history-error")
            ui.onNode(hasText(if(ar)"سبب التصحيح"else"Correction reason") and hasSetTextAction()).performTextReplacement("Synthetic draft correction")
            ui.onNodeWithText(error).assertDoesNotExist()
            capture("mode-$index-old-history-correction");ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
        }
    }
    @Test fun interestOnlyActualPaymentStillShowsPartialOverdue() {
        show("interest")
        ui.onNodeWithText("Partially paid · overdue").assertExists()
        ui.onAllNodesWithText("Remaining: "+money(10000,Currency.EGP)).assertCountEquals(2)
        ui.onNodeWithText("Partial synthetic rent · Payment history").assertExists()
    }
    @Test fun legacyUndatedPaymentHistoryDoesNotInventDateOrCrash() {
        for(index in 0..3) {
            show("undated",index);val ar=index>=2
            ui.onNodeWithText(if(ar)"تاريخ السداد غير متاح"else"Payment date unavailable").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Partial synthetic rent · "+if(ar)"تاريخ السداد"else"Payment history").assertExists()
            ui.onNodeWithText(if(ar)"تصحيح هذا السداد"else"Correct this payment").assertExists()
            capture("mode-$index-undated")
        }
    }
    @Test fun reselectingCompatibleSourceKeepsMortgageAndCurrencyChangeClearsIt() {
        show("edit")
        ui.onNodeWithText("Advanced schedule").performScrollTo().performClick()
        val debt=hasText("Principal reduces debt · optional") and hasClickAction()
        ui.onNode(debt and hasText("Synthetic mortgage")).assertExists()
        for(source in listOf("Synthetic bank · EGP","Other bank · EGP")) {
            ui.onNode(hasText("Source account") and hasClickAction()).performScrollTo().performClick()
            ui.onNode(hasText(source) and SemanticsMatcher.expectValue(SemanticsProperties.Role,androidx.compose.ui.semantics.Role.RadioButton)).performScrollTo().performClick()
            ui.onNode(debt and hasText("Synthetic mortgage")).assertExists()
        }
        ui.onNode(hasText("Source account") and hasClickAction()).performScrollTo().performClick()
        ui.onNode(hasText("Euro bank · EUR") and SemanticsMatcher.expectValue(SemanticsProperties.Role,androidx.compose.ui.semantics.Role.RadioButton)).performScrollTo().performClick()
        ui.onNode(debt and hasText("Record as expense")).assertExists()
        ui.onNodeWithText("Cancel").performClick()
    }
    @Test fun dueTodayUpcomingPreparedAndEmptyStatesRemainDistinct() {
        for(index in 0..3) {
            val ar=index>=2
            show("due",index);ui.onNodeWithText(if(ar)"مستحق اليوم · غير مسدد"else"Due today · unpaid").assertExists();capture("mode-$index-due")
            show("future-partial",index)
            val partial=ui.onNodeWithText(if(ar)"سداد جزئي"else"Partially paid",useUnmergedTree=true)
            val layouts=mutableListOf<TextLayoutResult>();partial.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
            assertEquals(vaultColorScheme(index%2==0).error,layouts.single().layoutInput.style.color)
            capture("mode-$index-future-partial")
            show("prepared",index);ui.onNodeWithText(if(ar)"قادم · غير مسدد"else"Upcoming · unpaid").assertExists()
            ui.onNodeWithText(if(ar)"قيد متوقع مُجهز · غير مؤكد"else"Prepared expected record · unconfirmed").assertExists();capture("mode-$index-prepared")
            show("empty",index);ui.onNodeWithText(if(ar)"مصروف متكرر جديد"else"New recurring expense").assertIsNotEnabled()
            ui.onNodeWithText(if(ar)"أضف حساباً من الحسابات قبل إنشاء مصروف متكرر."else"Add an account from Accounts before creating a recurring expense.").assertExists()
        }
    }
}
