package com.saldovault.app

import android.graphics.Bitmap
import android.os.Build
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.withTransaction
import com.saldovault.app.data.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Actual editors on the synthetic wallet; the image Save case restores only its guarded rows. */
class EntryEditorSurveyPhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<MainActivity>
    private lateinit var model:VaultModel
    private lateinit var original:String
    private lateinit var folder:File
    private lateinit var transportLabels:List<String>
    private var appearance=emptyMap<String,DocumentRow?>()
    private var arabic=false
    private var dark=true
    private var diary=false
    private var transfer=false
    private var account=false
    private var reconciliation=false
    private var split=false
    private var recurring=false
    private var category=false
    private var plan:String?=null
    @Before fun setup():Unit=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        require(Regex("[a-z0-9-]{1,24}").matches(label))
        folder=File(context.filesDir,"qa-ux01-editors/$label/${context.resources.configuration.fontScale}")
        check(!folder.exists());check(folder.mkdirs())
        kotlinx.coroutines.withTimeout(20000) {
            (context.applicationContext as VaultApp).scope.coroutineContext[kotlinx.coroutines.Job]!!.children.toList().forEach { it.join() }
        }
        repo.db.withTransaction {
            appearance=listOf("language","theme").associateWith { repo.dao.document("setting:$it") }
            original=repo.fingerprint()
        }
        val state=repo.snapshot()
        check(state.userAccounts().map { it.id }.toSet()==setOf("survey-egp","survey-eur")&&state.entries.size==3)
        check(state.entries.map { it.idempotencyKey }.toSet()==setOf("opening:survey-egp","opening:survey-eur","survey-lunch-v1"))
        check(state.balance("survey-egp")==96500L&&state.balance("survey-eur")==10000L)
        check(state.setting("appLock","true")=="false"&&state.setting("privacyScreen","true")=="false")
        val transport=state.categoryRows().single { it.id=="transport" }
        transportLabels=listOf(categoryName(transport,false),categoryName(transport,true))
        val rows=org.json.JSONObject()
        for((key,row)in appearance)rows.put(key,row?.let { org.json.JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt) }?:org.json.JSONObject.NULL)
        val preimage=org.json.JSONObject().put("fingerprint",original).put("appearance",rows).toString(2)
        val checkpoint=File(folder,"preimage.json")
        java.io.FileOutputStream(checkpoint).use { it.write(preimage.toByteArray(Charsets.UTF_8));it.fd.sync() }
        check(checkpoint.readText(Charsets.UTF_8)==preimage)
        instrumentation.uiAutomation.serviceInfo=instrumentation.uiAutomation.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
    }
    @After fun close():Unit=runBlocking {
        val restored=runCatching<Unit> {
            // Restore owned rows before framework teardown can block.
            if(::original.isInitialized)repo.db.withTransaction {
                for((key,row)in appearance)if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row)
            }
            if(::original.isInitialized) {
                val after=repo.fingerprint()
                File(folder,"wallet-guard.json").writeText(org.json.JSONObject().put("before",original).put("after",after).put("walletUnchanged",original==after).toString(2))
                assertEquals("Editor survey changed the wallet",original,after)
            }
        }
        try { if(::scenario.isInitialized) {
            val automation=instrumentation.uiAutomation
            if(automation.windows.any { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD })
                android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input keyevent 4")).use { it.readBytes() }
            scenario.close()
        } }catch(failure:Throwable) {
            val primary=restored.exceptionOrNull()?:throw failure
            primary.addSuppressed(failure)
        }
        restored.getOrThrow()
    }
    @Test fun recordsOverviewInFourModes() {
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            arabic=ar;dark=theme
            runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",if(theme)"dark"else"light") }
            ui.waitUntil(30000) {
                model.state.value?.let { it.setting("language","en")==if(ar)"ar"else"en" }==true &&
                    model.state.value?.setting("theme","dark")==if(theme)"dark"else"light"
            }
            ui.onNodeWithTag("nav-accounts").performClick()
            ui.onNodeWithTag("nav-home").performClick().assertIsSelected()
            ui.onNodeWithText(if(ar)"الدخل"else"Income").assertIsDisplayed()
            ui.onNodeWithText(if(ar)"المصروفات"else"Expenses").assertIsDisplayed()
            ui.onNodeWithText(if(ar)"صافي التغير"else"Net change").assertIsDisplayed()
            capture("records-before-layout-check")
            for((i,amount)in listOf(0L,3500L,-3500L).withIndex()) {
                val value=ui.onNodeWithTag("records-amount-$i",useUnmergedTree=true).assertTextEquals(money(amount,com.saldovault.core.Currency.EGP))
                val layouts=mutableListOf<TextLayoutResult>()
                value.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                val r=layouts.single()
                // Paragraph width can include unused available space; check the actual glyph line.
                val fits=r.lineCount==1&&!r.didOverflowHeight&&r.getLineBottom(0)<=r.size.height+0.5f&&r.getLineRight(0)<=r.size.width+0.5f&&r.getLineLeft(0)>=-0.5f
                File(context.filesDir,"qa-records-layout-${folder.parentFile!!.name}.txt").appendText("$ar/$theme/$i: size=${r.size},lines=${r.lineCount},paragraph=${r.multiParagraph.width}/${r.multiParagraph.height},line=${r.getLineLeft(0)}/${r.getLineRight(0)}/${r.getLineBottom(0)},overflow=${r.hasVisualOverflow},fits=$fits\n")
                assertTrue("Record total clipped in $ar/$theme",fits)
            }
            for(p in listOf("daily","calendar","weekly","monthly","total")) {
                val touch=ui.onNodeWithTag("records-period-$p").fetchSemanticsNode().touchBoundsInRoot
                assertTrue("Period target smaller than48dp",touch.height+0.5f>=48*context.resources.displayMetrics.density)
            }
            val month=ui.onNodeWithTag("records-month").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().text
            for(name in if(ar)listOf("الشهر السابق","الشهر التالي")else listOf("Previous month","Next month")) {
                val node=ui.onNodeWithContentDescription(name).assertHasClickAction().fetchSemanticsNode()
                val touch=node.touchBoundsInRoot
                File(context.filesDir,"qa-records-layout-${folder.parentFile!!.name}.txt").appendText("$ar/$theme/$name: visual=${node.boundsInRoot},touch=$touch\n")
                assertTrue("Month target smaller than48dp",minOf(touch.width,touch.height)+0.5f>=48*context.resources.displayMetrics.density)
            }
            ui.onNodeWithContentDescription(if(ar)"الشهر السابق"else"Previous month").performClick()
            assertNotEquals(month,ui.onNodeWithTag("records-month").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().text)
            ui.onNodeWithContentDescription(if(ar)"الشهر التالي"else"Next month").performClick()
            ui.onNodeWithTag("records-month").assertTextEquals(month)
            capture("records-overview")
            ui.onNodeWithText(if(ar)"تقويم"else"Calendar").performScrollTo().performClick()
            ui.onNodeWithText("1").performScrollTo().assertIsDisplayed()
            capture("records-calendar")
            ui.onNodeWithText(if(ar)"يومي"else"Daily").performScrollTo().performClick()
        }
    }
    @Test fun calendarWeekdaysAndSelectedDateFilterActualRecords() {
        val state=runBlocking { repo.snapshot() }
        val date=state.entries.single { it.idempotencyKey=="survey-lunch-v1" }.occurredAt.atZone(state.homeZone()).toLocalDate()
        check(java.time.YearMonth.from(date)==java.time.YearMonth.now(state.homeZone())) { "Calendar fixture must belong to the current month" }
        val empty=(1..date.lengthOfMonth()).first { n->state.entries.none { it.occurredAt.atZone(state.homeZone()).dayOfMonth==n } }
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            arabic=ar;dark=theme
            val locale=java.util.Locale.forLanguageTag(if(ar)"ar"else"en")
            runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",if(theme)"dark"else"light") }
            ui.waitUntil(30000) { model.state.value?.let { it.setting("language","en")==if(ar)"ar"else"en" }==true && model.state.value?.setting("theme","dark")==if(theme)"dark"else"light" }
            ui.onNodeWithTag("nav-accounts").performClick();ui.onNodeWithTag("nav-home").performClick()
            ui.onNodeWithText(if(ar)"تقويم"else"Calendar").performScrollTo().performClick()
            capture("calendar-weekdays")
            for(weekday in java.time.DayOfWeek.values()) {
                val header=ui.onNodeWithTag("records-weekday-${weekday.value}",useUnmergedTree=true).performScrollTo().assertIsDisplayed()
                header.assertTextEquals(weekday.getDisplayName(if(ar)java.time.format.TextStyle.NARROW else java.time.format.TextStyle.SHORT,locale))
                header.assertContentDescriptionEquals(weekday.getDisplayName(java.time.format.TextStyle.FULL,locale))
                val layouts=mutableListOf<TextLayoutResult>();header.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                val r=layouts.single();val fits=!r.didOverflowHeight&&(0 until r.lineCount).all { r.getLineLeft(it)>=-0.5f&&r.getLineRight(it)<=r.size.width+0.5f&&r.getLineBottom(it)<=r.size.height+0.5f }
                assertTrue("Calendar weekday text clipped: $ar/$theme/$weekday",fits)
            }
            val selected=ui.onNodeWithTag("records-day-${date.dayOfMonth}").performScrollTo().assertHasClickAction()
            val touch=selected.fetchSemanticsNode().touchBoundsInRoot
            assertTrue("Calendar date target smaller than48dp",minOf(touch.width,touch.height)+0.5f>=48*context.resources.displayMetrics.density)
            selected.performClick().assertIsSelected().assertContentDescriptionEquals(date.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.FULL).withLocale(locale)))
            ui.onNodeWithText("Lunch · الغداء").performScrollTo().assertIsDisplayed();capture("calendar-selected")
            ui.onNodeWithTag("records-day-$empty").performScrollTo().performClick().assertIsSelected()
            ui.onNodeWithTag("records-day-${date.dayOfMonth}").assertIsNotSelected()
            ui.onNodeWithText("Lunch · الغداء").assertDoesNotExist()
            ui.onNodeWithText(if(ar)"لا توجد معاملات لهذه الفترة."else"No entries for this period.").performScrollTo().assertIsDisplayed();capture("calendar-empty")
        }
    }
    @Test fun statisticsOverviewBaselineInFourModes() {
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            arabic=ar;dark=theme
            runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",if(theme)"dark"else"light") }
            ui.waitUntil(30000) { model.state.value?.let { it.setting("language","en")==if(ar)"ar"else"en" }==true&&model.state.value?.setting("theme","dark")==if(theme)"dark"else"light" }
            ui.onNodeWithTag("nav-home").performClick();ui.onNodeWithTag("nav-stats").performClick().assertIsSelected()
            capture("statistics-baseline")
        }
    }
    @Test fun statisticsSummaryAndFiltersPreserveMoney() {
        val from=java.time.LocalDate.now(runBlocking { repo.snapshot() }.homeZone()).withDayOfMonth(1).toString()
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            arabic=ar;dark=theme
            runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",if(theme)"dark"else"light") }
            ui.waitUntil(30000) { model.state.value?.let { it.setting("language","en")==if(ar)"ar"else"en" }==true && model.state.value?.setting("theme","dark")==if(theme)"dark"else"light" }
            ui.onNodeWithTag("nav-home").performClick();ui.onNodeWithTag("nav-stats").performClick().assertIsSelected()
            capture("statistics-overview")
            val fromLabel=if(ar)"من · سنة-شهر-يوم"else"From · YYYY-MM-DD"
            val categoryLabel=if(ar)"الفئة"else"Category"
            ui.onNodeWithText(fromLabel).assertDoesNotExist()
            ui.onNodeWithTag("report-filters").assertIsEnabled().assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,if(ar)"مطوية"else"Collapsed"))
            val target=ui.onNodeWithTag("report-filters").fetchSemanticsNode().touchBoundsInRoot
            assertTrue("Filter target smaller than48dp",minOf(target.width,target.height)+0.5f>=48*context.resources.displayMetrics.density)
            for((i,amount)in listOf(0L,3500L,-3500L).withIndex()) {
                val node=ui.onNodeWithTag("report-amount-$i",useUnmergedTree=true).assertTextEquals(money(amount,com.saldovault.core.Currency.EGP)).assertIsDisplayed()
                val layouts=mutableListOf<TextLayoutResult>();node.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                val text=layouts.single()
                assertTrue("Report amount clipped in $ar/$theme",text.lineCount==1&&!text.didOverflowHeight&&text.getLineLeft(0)>=-0.5f&&text.getLineRight(0)<=text.size.width+0.5f&&text.getLineBottom(0)<=text.size.height+0.5f)
            }
            val period=ui.onNodeWithTag("report-period").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().text
            ui.onNodeWithTag("report-filters").performClick()
            ui.onNodeWithText(categoryLabel,substring=false).performScrollTo().performClick()
            ui.onNodeWithText(transportLabels[if(ar)1 else 0],substring=false).performScrollTo().performClick()
            ui.onNodeWithTag("report-filters").performScrollTo().performClick()
            ui.onNodeWithTag("report-active-filters").assertTextEquals(transportLabels[if(ar)1 else 0])
            ui.onNodeWithTag("report-amount-1",useUnmergedTree=true).assertTextEquals(money(0,com.saldovault.core.Currency.EGP))
            ui.onNodeWithText(if(ar)"لا توجد مصروفات في هذا النطاق."else"No expenses in this scope.").performScrollTo().assertIsDisplayed();capture("statistics-empty")
            scenario.recreate();scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
            ui.waitUntil(30000){ui.onAllNodesWithTag("report-amount-1",useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithTag("report-active-filters").assertTextEquals(transportLabels[if(ar)1 else 0])
            ui.onNodeWithTag("report-period").assertTextEquals(period)
            ui.onNodeWithTag("report-amount-1",useUnmergedTree=true).assertTextEquals(money(0,com.saldovault.core.Currency.EGP))
            ui.onNodeWithText(fromLabel).assertDoesNotExist()
            ui.onNodeWithTag("report-filters").performScrollTo().performClick()
            ui.onNodeWithText(categoryLabel,substring=false).performScrollTo().performClick()
            ui.onNodeWithText(if(ar)"كل الفئات"else"All categories",substring=false).performScrollTo().performClick()
            ui.onNodeWithText(fromLabel).performScrollTo().performTextReplacement("invalid");ui.onNodeWithText(fromLabel).performImeAction()
            ui.onNodeWithText(if(ar)"أدخل فترة تاريخ صحيحة لا تتجاوز عشر سنوات."else"Enter a valid date range of up to ten years.").performScrollTo().assertIsDisplayed()
            ui.onNodeWithTag("report-filters").assertIsNotEnabled();capture("statistics-invalid-range")
            ui.onNodeWithText(fromLabel).performScrollTo().performTextReplacement(from);ui.onNodeWithText(fromLabel).performImeAction()
            ui.onNodeWithTag("report-filters").performScrollTo().assertIsEnabled().performClick()
            ui.onNodeWithTag("report-amount-1",useUnmergedTree=true).assertTextEquals(money(3500,com.saldovault.core.Currency.EGP))
            ui.onNodeWithTag("report-active-filters").assertDoesNotExist()
            ui.onNodeWithTag("report-period").assertTextEquals(period);capture("statistics-reset")
            val alternateFrom=java.time.LocalDate.parse(from).minusDays(1).toString()
            val alternateThrough=java.time.LocalDate.parse(from).toString()
            val egp=runBlocking { repo.snapshot() }.userAccounts().single { it.id=="survey-egp" }
            ui.onNodeWithTag("report-filters").performScrollTo().performClick()
            val throughLabel=if(ar)"حتى · سنة-شهر-يوم"else"Through · YYYY-MM-DD"
            val through=ui.onNodeWithText(throughLabel).performScrollTo().fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text
            ui.onNodeWithText(fromLabel).performScrollTo().performTextReplacement(alternateFrom);ui.onNodeWithText(fromLabel).performImeAction()
            ui.onNodeWithText(throughLabel).performScrollTo().performTextReplacement(alternateThrough);ui.onNodeWithText(throughLabel).performImeAction()
            ui.onNodeWithText(if(ar)"الحساب"else"Account").performScrollTo().performClick()
            ui.onNodeWithText(egp.name+" · "+egp.currency).performScrollTo().performClick()
            scenario.recreate();scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
            ui.onNodeWithTag("report-filters").performScrollTo().assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,if(ar)"موسعة"else"Expanded"))
            ui.onNodeWithText(fromLabel).performScrollTo().assertTextContains(alternateFrom)
            ui.onNodeWithText(throughLabel).performScrollTo().assertTextContains(alternateThrough)
            ui.onNode(hasText(egp.name+" · "+egp.currency)and hasClickAction()).performScrollTo().assertIsDisplayed()
            capture("statistics-recreated-filters")
            // The route retains filters across tabs, so reset through its controls before the next mode.
            ui.onNodeWithText(fromLabel).performScrollTo().performTextReplacement(from);ui.onNodeWithText(fromLabel).performImeAction()
            ui.onNodeWithText(throughLabel).performScrollTo().performTextReplacement(through);ui.onNodeWithText(throughLabel).performImeAction()
            ui.onNodeWithText(if(ar)"الحساب"else"Account").performScrollTo().performClick()
            ui.onNodeWithText(if(ar)"كل الحسابات"else"All accounts",substring=false).performScrollTo().performClick()
            ui.onNodeWithTag("report-filters").performScrollTo().performClick().assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,if(ar)"مطوية"else"Collapsed"))
            ui.onNodeWithTag("report-period").assertTextEquals(period)
            ui.onNodeWithTag("report-active-filters").assertDoesNotExist()
            ui.onNodeWithTag("report-amount-1",useUnmergedTree=true).assertTextEquals(money(3500,com.saldovault.core.Currency.EGP))
        }
    }
    @Test fun statisticsFiltersAndBalanceHistoryUseOsInput() {
        val automation=instrumentation.uiAutomation
        fun shell(command:String) {
            ui.waitForIdle()
            android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { assertTrue(it.readBytes().isEmpty()) }
            ui.waitForIdle()
            automation.waitForIdle(300,5000)
        }
        fun find(node:AccessibilityNodeInfo?,label:String):AccessibilityNodeInfo? {
            if(node==null)return null
            if(node.isVisibleToUser&&(node.text?.toString()==label||node.contentDescription?.toString()==label))return node
            for(i in 0 until node.childCount)find(node.getChild(i),label)?.let { return it }
            return null
        }
        fun tap(label:String,direction:Int=1,activate:Boolean=true) {
            repeat(10) { attempt->
                if(Build.VERSION.SDK_INT>=34)automation.clearCache()
                val window=automation.windows.single { it.type==AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused&&it.root?.packageName?.toString()==context.packageName }
                val root=requireNotNull(window.root)
                val viewport=android.graphics.Rect().also(window::getBoundsInScreen)
                var node=find(root,label)
                while(activate&&node!=null&&!node.isClickable)node=node.parent
                val bounds=android.graphics.Rect();node?.getBoundsInScreen(bounds)
                if(node!=null&&node.isEnabled&&!bounds.isEmpty&&viewport.contains(bounds)) {
                    File(folder,"os-input.txt").appendText("$arabic/$dark/$label: $bounds\n")
                    if(activate)shell("input tap ${bounds.centerX()} ${bounds.centerY()}")
                    return
                }
                check(attempt<9) { "No reachable native control: $label" }
                val x=viewport.centerX();val upper=viewport.top+viewport.height()*35/100;val lower=viewport.top+viewport.height()*70/100
                shell("input swipe $x ${if(direction>0)lower else upper} $x ${if(direction>0)upper else lower} 400")
            }
        }
        val euro=runBlocking { repo.snapshot() }.userAccounts().single { it.id=="survey-eur" }
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            arabic=ar;dark=theme
            runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",if(theme)"dark"else"light") }
            ui.waitUntil(30000) { model.state.value?.let { it.setting("language","en")==if(ar)"ar"else"en" }==true&&model.state.value?.setting("theme","dark")==if(theme)"dark"else"light" }
            ui.onNodeWithTag("nav-home").performClick()
            tap(if(ar)"الإحصائيات"else"Statistics")
            ui.onNodeWithTag("nav-stats").assertIsSelected()
            tap(if(ar)"الفلاتر"else"Filters")
            tap(if(ar)"الفئة"else"Category")
            tap(transportLabels[if(ar)1 else 0])
            tap(if(ar)"إخفاء الفلاتر"else"Hide filters",-1)
            ui.onNodeWithTag("report-amount-1",useUnmergedTree=true).assertTextEquals(money(0,com.saldovault.core.Currency.EGP))
            capture("statistics-os-empty")
            tap(if(ar)"الفلاتر"else"Filters",-1);tap(if(ar)"الفئة"else"Category");tap(if(ar)"كل الفئات"else"All categories")
            tap(if(ar)"إخفاء الفلاتر"else"Hide filters",-1)
            ui.onNodeWithTag("report-amount-1",useUnmergedTree=true).assertTextEquals(money(3500,com.saldovault.core.Currency.EGP))
            capture("statistics-os-reset")
            tap(if(ar)"التقرير"else"Report",-1);tap(if(ar)"تاريخ الأرصدة"else"Balance history")
            tap(if(ar)"الحساب"else"Account");tap(euro.name+" · "+euro.currency)
            tap(if(ar)"عملة التاريخ"else"History currency",activate=false)
            val last=if(ar)"آخر رصيد معلوم: ${money(10000,com.saldovault.core.Currency.EUR)}"else"Last known: ${money(10000,com.saldovault.core.Currency.EUR)}"
            tap(last,activate=false)
            ui.onNodeWithText(last).assertIsDisplayed()
            capture("statistics-os-history")
            // The route retains report/account choices across tabs and appearance changes.
            tap(if(ar)"الحساب"else"Account",-1);tap(if(ar)"كل الحسابات"else"All accounts")
            tap(if(ar)"التقرير"else"Report",-1);tap(if(ar)"الدخل والإنفاق"else"Income & spending")
            ui.onNodeWithTag("report-filters").assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,if(ar)"مطوية"else"Collapsed"))
            ui.onNodeWithTag("report-active-filters").assertDoesNotExist()
            ui.onNodeWithTag("report-amount-1",useUnmergedTree=true).assertTextEquals(money(3500,com.saldovault.core.Currency.EGP))
            ui.onNodeWithTag("nav-home").performClick()
        }
    }
    @Test fun accountsBalancesAndDetailsPreserveNativeCurrencies() {
        val state=runBlocking { repo.snapshot() }
        check(state.latestFx()==null&&state.setting("currency","EGP")=="EGP") { "This survey requires the explicit missing-rate fixture" }
        val euro=state.userAccounts().single { it.id=="survey-eur" }
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            arabic=ar;dark=theme
            runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",if(theme)"dark"else"light") }
            ui.waitUntil(30000) { model.state.value?.let { it.setting("language","en")==if(ar)"ar"else"en" }==true && model.state.value?.setting("theme","dark")==if(theme)"dark"else"light" }
            ui.onNodeWithTag("nav-home").performClick();ui.onNodeWithTag("nav-accounts").performClick().assertIsSelected()
            ui.onAllNodesWithText(money(96500,com.saldovault.core.Currency.EGP)).assertCountEquals(2)
            ui.onNodeWithText(money(10000,com.saldovault.core.Currency.EUR)).assertExists()
            capture("accounts-overview")
            ui.onNodeWithText(if(ar)"إجمالي جزئي"else"Partial total").assertIsDisplayed()
            ui.onNodeWithTag("accounts-total").assertTextEquals(money(96500,com.saldovault.core.Currency.EGP))
            ui.onNodeWithTag("accounts-rates-missing").assertTextEquals((if(ar)"أسعار غير متاحة: "else"Missing rates: ")+"\u2066EUR\u2069")
            val row=ui.onNode(hasText(euro.name)and hasClickAction()).performScrollTo().assertIsDisplayed()
            val touch=row.fetchSemanticsNode().touchBoundsInRoot
            assertTrue("Account touch target smaller than48dp",minOf(touch.width,touch.height)+0.5f>=48*context.resources.displayMetrics.density)
            row.performClick()
            ui.onNode(hasText(money(10000,com.saldovault.core.Currency.EUR))and hasAnyAncestor(isDialog())).assertIsDisplayed()
            capture("accounts-euro-detail")
            ui.onNodeWithText(if(ar)"تم"else"Done").performClick()
            ui.onNodeWithTag("nav-accounts").assertIsSelected()
            for(stale in listOf(false,true)) {
                val before=runBlocking { repo.fingerprint() }
                val at=java.time.Instant.now().minusSeconds(if(stale)3*86400L else 60L)
                val quote=com.saldovault.core.FxSnapshot("qa-accounts-${folder.parentFile!!.name}-$ar-$theme-$stale","Synthetic UI fixture",at,at,at.plusSeconds(86400),mapOf(com.saldovault.core.Currency.USD to java.math.BigDecimal.ONE,com.saldovault.core.Currency.EUR to java.math.BigDecimal.ONE,com.saldovault.core.Currency.EGP to java.math.BigDecimal("50")))
                var owned:DocumentRow?=null
                try {
                    runBlocking { repo.db.withTransaction { repo.saveFx(quote);owned=requireNotNull(repo.dao.document(quote.id)) } }
                    ui.waitUntil(30000){model.state.value?.latestFx()?.id==quote.id}
                    ui.onNodeWithTag("nav-home").performClick();ui.onNodeWithTag("nav-accounts").performClick()
                    ui.onNodeWithText(if(ar)"صافي الثروة"else"Net worth").assertIsDisplayed()
                    ui.onNodeWithTag("accounts-total").assertTextEquals(money(596500,com.saldovault.core.Currency.EGP))
                    ui.onNodeWithTag("accounts-rates-missing").assertDoesNotExist()
                    ui.onNodeWithTag("accounts-rate-date").assertTextEquals((if(ar)"تاريخ السعر: "else"Rate date: ")+displayDateTime(at,state.homeZone(),ar))
                    if(stale)ui.onNodeWithTag("accounts-rates-stale").assertTextEquals(if(ar)"أسعار الصرف قديمة"else"Rates are out of date")else ui.onNodeWithTag("accounts-rates-stale").assertDoesNotExist()
                    ui.onNodeWithText(money(10000,com.saldovault.core.Currency.EUR)).assertExists()
                    capture(if(stale)"accounts-stale"else"accounts-cached")
                }finally {
                    runBlocking {
                        repo.db.withTransaction { owned?.let { check(repo.dao.document(it.id)==it);repo.dao.deleteDocument(it.id) } }
                        assertEquals("FX fixture changed other wallet rows",before,repo.fingerprint())
                    }
                }
                ui.waitUntil(30000){model.state.value?.latestFx()==null}
            }
        }
    }
    private fun openInMode(ar:Boolean,theme:Boolean) {
        arabic=ar;dark=theme
        runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",if(theme)"dark"else"light") }
        ui.waitUntil(30000){ui.onAllNodesWithText(if(ar)"السجل"else"Records").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("nav-more").performClick()
        ui.onNodeWithContentDescription(if(ar)"الإعدادات"else"Settings").performClick()
        val selected=if(theme){if(ar)"أسود وذهبي"else"Black Gold"}else{if(ar)"أبيض لؤلؤي"else"Porcelain"}
        ui.waitUntil(30000){ui.onAllNodesWithText(selected).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText(selected).performScrollTo().assertIsDisplayed();capture("mode-confirmation${plan?.let { "-$it" }.orEmpty()}")
        ui.onNodeWithContentDescription(if(ar)"رجوع"else"Back").performClick()
        ui.onNodeWithTag(if(recurring||category||plan!=null)"nav-more"else if(transfer||account||reconciliation||split)"nav-accounts"else"nav-home").performClick()
        if(plan!=null) {
            val budgets=plan=="budgets"
            ui.onNodeWithText(if(budgets){if(ar)"الميزانيات"else"Budgets"}else{if(ar)"أهداف الادخار"else"Savings goals"}).performScrollTo().performClick()
            ui.onNodeWithText(if(budgets){if(ar)"ميزانية جديدة"else"New budget"}else{if(ar)"هدف ادخار جديد"else"New savings goal"}).performScrollTo().performClick()
        }
        else if(category) {
            ui.onNodeWithText(if(ar)"الفئات والأيقونات"else"Categories & icons").performScrollTo().performClick()
            ui.onNodeWithText(if(ar)"فئة جديدة"else"New category").performScrollTo().assertIsDisplayed().performClick()
            assertEquals("",ui.onNodeWithText(if(ar)"الاسم بالإنجليزية"else"English name").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text)
        }
        else if(recurring) {
            ui.onNodeWithText(if(ar)"المصروفات المتكررة"else"Recurring expenses").performScrollTo().performClick()
            ui.onNodeWithText(if(ar)"مصروف متكرر جديد"else"New recurring expense").performScrollTo().performClick()
        }
        else if(account)ui.onNodeWithText(if(ar)"إضافة حساب"else"Add account").performScrollTo().performClick()
        else if(reconciliation)ui.onNodeWithText(if(ar)"مطابقة كشف حساب"else"Reconcile a statement").performScrollTo().performClick()
        else if(split)ui.onNodeWithText(if(ar)"تقسيم مصروف"else"Split purchase").performScrollTo().performClick()
        else if(transfer)ui.onNodeWithText(if(ar)"تحويل بين الحسابات"else"Transfer between accounts").performScrollTo().performClick()
        else if(diary)ui.onNodeWithText(if(ar)"إدخال سريع"else"Quick entry").performScrollTo().performClick()
        else ui.onNodeWithContentDescription(if(ar)"إضافة معاملة"else"Add entry").performClick()
    }
    private fun assertClosed() {
        if(category)ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
        val title=if(account){if(arabic)"حساب جديد"else"New account"}else if(reconciliation){if(arabic)"مطابقة كشف حساب"else"Reconcile a statement"}else if(transfer){if(arabic)"تحويل / سداد بطاقة"else"Transfer / card repayment"}else if(diary){if(arabic)"احكِ يومك"else"Tell your day"}else if(arabic)"إضافة معاملة"else"Add transaction"
        if(reconciliation||split||recurring||category||plan!=null)ui.onNodeWithText(if(arabic)"حفظ"else"Save").assertDoesNotExist()
        else ui.onNodeWithText(title).assertDoesNotExist()
        ui.onNodeWithTag(if(recurring||category||plan!=null)"nav-more"else if(transfer||account||reconciliation||split)"nav-accounts"else"nav-home").assertIsSelected()
    }
    private fun capture(name:String) {
        val prefix="${if(arabic)"ar"else"en"}-${if(dark)"dark"else"light"}"
        ui.waitForIdle()
        val start=android.os.SystemClock.elapsedRealtime();val clock=ui.mainClock.currentTime
        val bitmap=try { ui.stableNativeScreenshot(instrumentation.uiAutomation) }catch(failure:ComposeTimeoutException) {
            runCatching {
                val raw=requireNotNull(instrumentation.uiAutomation.takeScreenshot())
                try { File(folder,"$prefix-$name-unstable.png").outputStream().use { assertTrue(raw.compress(Bitmap.CompressFormat.PNG,100,it)) } }finally { raw.recycle() }
            }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }
        try {
            File(context.filesDir,"qa-ux01-capture-times-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$prefix-$name: realMs=${android.os.SystemClock.elapsedRealtime()-start},clockMs=${ui.mainClock.currentTime-clock}\n")
            File(folder,"$prefix-$name.png").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
        }finally { bitmap.recycle() }
    }
    private fun findNative(node:AccessibilityNodeInfo?,label:String):AccessibilityNodeInfo? {
        if(node==null)return null
        if(node.text?.toString()==label)return node
        for(i in 0 until node.childCount)findNative(node.getChild(i),label)?.let { return it }
        return null
    }
    private fun captureKeyboard(name:String,labels:List<String> = listOf(if(arabic)"حفظ"else"Save",if(arabic)"إلغاء"else"Cancel")) {
        instrumentation.uiAutomation.waitForIdle(500,5000)
        val automation=instrumentation.uiAutomation
        if(category)ui.stableNativeScreenshot(automation).recycle()
        val width=context.resources.displayMetrics.widthPixels;val height=context.resources.displayMetrics.heightPixels
        fun visuals()=labels.map { label->
            val node=ui.onNode(hasText(label) and hasClickAction()).fetchSemanticsNode()
            val at=node.positionOnScreen
            android.graphics.RectF(at.x,at.y,at.x+node.size.width,at.y+node.size.height) to with(node.layoutInfo.density){48.dp.toPx()}
        }
        var keyboard=android.graphics.Rect()
        var actionBounds=emptyList<Pair<AccessibilityNodeInfo,android.graphics.Rect>>()
        var visualBounds=emptyList<Pair<android.graphics.RectF,Float>>()
        var previous:List<android.graphics.Rect>?=null
        var first:List<android.graphics.Rect>?=null
        try {
            ui.waitUntil(10000) {
                val windows=automation.windows
                val ime=windows.singleOrNull { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                if(ime==null){previous=null;return@waitUntil false}
                keyboard=android.graphics.Rect().also(ime::getBoundsInScreen)
                actionBounds=labels.mapNotNull { label->
                    val nodes=windows.filter { it.type==AccessibilityWindowInfo.TYPE_APPLICATION&&it.root?.packageName?.toString()==context.packageName }.mapNotNull { findNative(it.root,label) }
                    var action=nodes.singleOrNull()?:return@mapNotNull null
                    while(!action.isClickable)action=action.parent?:return@mapNotNull null
                    action to android.graphics.Rect().also(action::getBoundsInScreen)
                }
                val geometry=listOf(keyboard)+actionBounds.map { it.second }
                if(first==null)first=geometry
                visualBounds=if(actionBounds.size==labels.size)visuals()else emptyList()
                val fits=actionBounds.size==labels.size&&!keyboard.isEmpty&&keyboard.top>=0&&keyboard.bottom<=height&&actionBounds.withIndex().all { (index,action)->
                    val bounds=action.second;val (visual,minTouch)=visualBounds[index]
                    !visual.isEmpty&&!bounds.isEmpty&&bounds.left>=0&&bounds.right<=width&&bounds.top>=0&&bounds.bottom<=keyboard.top&&
                        bounds.width()+1f>=minTouch&&bounds.height()+1f>=minTouch&&
                        bounds.left<=visual.left+1f&&bounds.top<=visual.top+1f&&bounds.right>=visual.right-1f&&bounds.bottom>=visual.bottom-1f
                }
                val settled=fits&&geometry==previous
                previous=geometry
                settled
            }
        }catch(failure:ComposeTimeoutException) {
            runCatching {
                android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("dumpsys window windows")).use {
                    File(context.filesDir,"qa-ux01-window-${folder.parentFile!!.name}-${folder.name}-$name.txt").writeBytes(it.readBytes())
                }
            }.exceptionOrNull()?.let(failure::addSuppressed)
            runCatching { capture("$name-unqualified") }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }finally {
            File(context.filesDir,"qa-ux01-editor-actions-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$arabic/$dark/$name: screen=$width/$height,first=$first,final=$previous,visuals=$visualBounds\n")
        }
        for((action,bounds) in actionBounds) {
            File(context.filesDir,"qa-ux01-editor-actions-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$arabic/$dark/$name: label=${action.text},bounds=$bounds,keyboard=$keyboard\n")
            assertTrue("Editor action must remain fully above the keyboard",bounds.bottom<=keyboard.top)
        }
        capture(name)
        for((action,bounds) in actionBounds) {
            assertTrue(action.refresh())
            assertEquals("Action moved during its screenshot",bounds,android.graphics.Rect().also(action::getBoundsInScreen))
        }
        assertEquals("Unclipped actions moved during their screenshot",visualBounds,visuals())
        val currentKeyboard=android.graphics.Rect().also { bounds->automation.windows.single { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }.getBoundsInScreen(bounds) }
        assertEquals("Keyboard moved during its screenshot",keyboard,currentKeyboard)
    }
    @Test fun transferFieldsRemainReadableAndDraftCanBeCancelled() {
        transfer=true
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            openInMode(ar,theme)
            ui.onNodeWithText(if(ar)"تحويل / سداد بطاقة"else"Transfer / card repayment").assertIsDisplayed();capture("empty")
            val fields=if(ar)listOf("إجمالي الخصم" to "12.34","المبلغ المستلم" to "0.25","الرسوم" to "2.50")else listOf("Total debited" to "12.34","Received" to "0.25","Fee" to "2.50")
            for((index,pair) in fields.withIndex()) {
                val (prefix,value)=pair
                val field=ui.onNode(hasText(prefix,substring=true) and hasSetTextAction())
                field.performScrollTo().performTouchInput { click() }.performTextReplacement(value)
                try {
                    ui.waitUntil(10000){instrumentation.uiAutomation.windows.any { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
                }catch(failure:ComposeTimeoutException) {
                    runCatching {
                        File(context.filesDir,"qa-ux01-transfer-focus-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme/$index: focusedFields=${ui.onAllNodes(isFocused() and hasSetTextAction()).fetchSemanticsNodes().map { it.boundsInRoot }},windows=${instrumentation.uiAutomation.windows.map { it.type }}\n")
                        capture("field-$index-ime-failed")
                    }.exceptionOrNull()?.let(failure::addSuppressed)
                    throw failure
                }
                instrumentation.uiAutomation.waitForIdle(500,5000)
                captureKeyboard("field-$index-keyboard")
                val labelText=prefix+" · "+if(index==1)"EUR"else"EGP"
                val label=ui.onNode(hasText(labelText) and !hasSetTextAction(),useUnmergedTree=true).fetchSemanticsNode()
                val layouts=mutableListOf<TextLayoutResult>()
                check(label.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
                val text=layouts.single()
                File(context.filesDir,"qa-ux01-transfer-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme/$index: lines=${text.lineCount},size=${text.size},bounds=${label.boundsInRoot}\n")
                assertEquals("Transfer amount labels must fit on one line",1,text.lineCount)
                assertTrue("Transfer label must remain complete",text.getLineEnd(0,visibleEnd=true)==labelText.length&&!text.isLineEllipsized(0))
                assertTrue("Transfer label must remain visible",label.boundsInRoot.width+0.5f>=text.size.width&&label.boundsInRoot.height+0.5f>=text.size.height)
                field.performImeAction()
                ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
                instrumentation.uiAutomation.waitForIdle(500,5000)
                capture("field-$index-done")
            }
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
        }
    }
    @Test fun diaryDraftCanBeReadEditedAndCancelledInFourModes() {
        diary=true
        val draft="دفعت 35 جنيه for lunch\nand 12 EUR للمواصلات"
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            openInMode(ar,theme)
            ui.onNodeWithText(if(ar)"احكِ يومك"else"Tell your day").assertIsDisplayed();capture("empty")
            val field=ui.onNodeWithText(if(ar)"عربي + English"else"Arabic + English")
            field.performScrollTo().performTouchInput { click() }.performTextReplacement(draft)
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.any { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            instrumentation.uiAutomation.waitForIdle(500,5000)
            ui.onNodeWithText(draft).assertIsDisplayed();ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").assertIsDisplayed()
            val caption=ui.onNode(hasText(if(ar)"راجع التفاصيل"else"before posting.",substring=true) and !hasSetTextAction()).fetchSemanticsNode()
            val layouts=mutableListOf<TextLayoutResult>()
            check(caption.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
            val text=layouts.single()
            File(context.filesDir,"qa-ux01-diary-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme: field=${field.fetchSemanticsNode().boundsInRoot},captionLines=${text.lineCount},captionSize=${text.size},captionBounds=${caption.boundsInRoot}\n")
            assertTrue("Diary guidance must remain fully visible above the keyboard",caption.boundsInRoot.height+0.5f>=text.size.height)
            captureKeyboard("draft-keyboard")
            android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("input keyevent 4")).use { it.readBytes() }
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            ui.onNodeWithText(draft).assertIsDisplayed();capture("draft")
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
        }
    }
    @Test fun invalidAmountIsLocalizedAndDraftCanBeEditedAndCancelled() {
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            openInMode(ar,theme)
            val save=if(ar)"حفظ"else"Save"
            val amount=(if(ar)"المبلغ"else"Amount")+" · EGP"
            val error=if(ar)"استخدم مبلغاً دقيقاً بمنزلتين عشريتين على الأكثر."else"Use an exact amount with at most two decimal places"
            ui.onNodeWithText(if(ar)"إضافة معاملة"else"Add transaction").assertIsDisplayed();capture("empty")
            ui.onNodeWithText(save).performClick()
            ui.waitUntil(10000){!model.busy.value&&ui.onAllNodesWithText(error).fetchSemanticsNodes().isNotEmpty()};capture("amount-error")
            assertNull("Inline validation must not also enqueue a snackbar",model.message.value)
            ui.onNodeWithText(error).assertIsDisplayed();ui.onNodeWithText(save).assertIsEnabled()
            ui.onNodeWithText(amount).performScrollTo().performTouchInput { click() }.performTextReplacement("12.34")
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.any { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            ui.onNodeWithText(error).assertDoesNotExist();ui.onNodeWithText("12.34").assertIsDisplayed();captureKeyboard("draft-keyboard")
            val label=ui.onNode(hasText(amount) and !hasSetTextAction(),useUnmergedTree=true).fetchSemanticsNode()
            val layouts=mutableListOf<TextLayoutResult>()
            check(label.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
            val text=layouts.single()
            File(context.filesDir,"qa-ux01-amount-label-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme: lines=${text.lineCount},overflow=${text.hasVisualOverflow},size=${text.size},paragraph=${text.multiParagraph.width}/${text.multiParagraph.height},line=${text.getLineLeft(0)}/${text.getLineTop(0)}/${text.getLineRight(0)}/${text.getLineBottom(0)},end=${text.getLineEnd(0,visibleEnd=true)},length=${amount.length},ellipsized=${text.isLineEllipsized(0)},bounds=${label.boundsInRoot}\n")
            assertEquals("Floating amount label must fit on one line",1,text.lineCount)
            assertTrue("Floating amount label must remain complete",text.getLineEnd(0,visibleEnd=true)==amount.length&&!text.isLineEllipsized(0))
            assertTrue("Floating amount label glyphs must fit",text.getLineRight(0)-text.getLineLeft(0)<=text.size.width+0.5f&&text.getLineTop(0)>=-0.5f&&text.getLineBottom(0)<=text.size.height+0.5f)
            assertTrue("Floating amount label must stay visible",label.boundsInRoot.width+0.5f>=text.size.width&&label.boundsInRoot.height+0.5f>=text.size.height)
            ui.onNodeWithText(amount).performImeAction()
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
            assertClosed()
        }
    }
    @Test fun amountErrorChangesKeepActionsAboveKeyboard() {
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            openInMode(ar,theme)
            val amount=(if(ar)"المبلغ"else"Amount")+" · EGP"
            val error=if(ar)"استخدم مبلغاً دقيقاً بمنزلتين عشريتين على الأكثر."else"Use an exact amount with at most two decimal places"
            ui.onNodeWithText(amount).performScrollTo().performTouchInput { click() }.performTextReplacement("1.234")
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.any { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            captureKeyboard("invalid-keyboard")
            ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick()
            ui.waitUntil(10000){!model.busy.value&&ui.onAllNodesWithText(error).fetchSemanticsNodes().isNotEmpty()}
            assertNull("Inline validation must not also enqueue a snackbar",model.message.value)
            captureKeyboard("error-keyboard")
            ui.onNodeWithText(amount).performScrollTo().performTouchInput { click() }.performTextReplacement("12.34")
            ui.onNodeWithText(error).assertDoesNotExist();captureKeyboard("cleared-keyboard")
            ui.onNodeWithText(amount).performImeAction()
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
        }
    }
    @Test fun splitSecondAmountStaysVisibleWithKeyboard() {
        split=true
        val hidden=mutableListOf<String>()
        for(theme in listOf(true,false)) {
            openInMode(true,theme)
            val field=ui.onAllNodes(hasText("المبلغ · EGP") and hasSetTextAction())[1].performScrollTo().performTouchInput { click() }
            field.performTextReplacement("2.34");captureKeyboard("second-amount-keyboard")
            val node=field.fetchSemanticsNode();val at=node.positionOnScreen
            val top=ui.onNode(hasText("تقسيم مصروف") and !hasClickAction()).fetchSemanticsNode().let { it.positionOnScreen.y+it.size.height }
            val bottom=listOf("حفظ","إلغاء").minOf { ui.onNode(hasText(it) and hasClickAction()).fetchSemanticsNode().positionOnScreen.y }
            val fits=at.y>=top&&at.y+node.size.height<=bottom
            val geometry="Arabic/$theme: field=$at/${node.size},body=$top..$bottom,visible=$fits"
            File(context.filesDir,"qa-ux01-split-field-${folder.parentFile!!.name}-${folder.name}.txt").appendText(geometry+"\n")
            if(!fits)hidden+=geometry
            field.performImeAction()
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            ui.onNodeWithText("إلغاء").performClick();assertClosed()
        }
        assertTrue("Focused amount must remain fully visible: $hidden",hidden.isEmpty())
    }

    @Test fun splitDraftPartsStayExactAndCanBeCancelled() {
        split=true
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            openInMode(ar,theme);capture("empty")
            val error=if(ar)"استخدم مبلغاً دقيقاً بمنزلتين عشريتين على الأكثر."else"Use an exact amount with at most two decimal places"
            ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick()
            ui.waitUntil(10000){!model.busy.value&&ui.onAllNodesWithText(error).fetchSemanticsNodes().isNotEmpty()}
            assertNull(model.message.value);capture("amount-error")
            ui.onNode(hasText(if(ar)"تم الدفع من"else"Paid from") and hasClickAction()).performScrollTo().performClick();capture("account-options")
            ui.onNodeWithText("Euro savings · اليورو · EUR",useUnmergedTree=true).performClick();ui.onNodeWithText(error).assertDoesNotExist()
            ui.onAllNodes(hasText(if(ar)"الفئة"else"Category") and hasClickAction())[0].performScrollTo().performClick();capture("category-options")
            val transport=transportLabels[if(ar)1 else 0]
            ui.onNode(hasText(transport) and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role,androidx.compose.ui.semantics.Role.RadioButton)).performScrollTo().performClick()
            val amount=if(ar)"المبلغ · EUR"else"Amount · EUR"
            ui.onAllNodes(hasText(amount) and hasSetTextAction()).assertCountEquals(2)
            for((index,value)in listOf("10.00","2.34").withIndex()) {
                val field=ui.onAllNodes(hasText(amount) and hasSetTextAction())[index].performScrollTo().performTouchInput { click() }
                field.performTextReplacement(value);captureKeyboard("amount-$index-keyboard");field.performImeAction()
                ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
                capture("amount-$index-done")
            }
            val total=hasText(if(ar)"إجمالي خصم واحد: "else"One total debit: ",substring=true) and hasText("12.34 EUR",substring=true)
            ui.onNode(total).performScrollTo().assertIsDisplayed()
            ui.onNodeWithText(if(ar)"إضافة جزء لفئة"else"Add category part").performScrollTo().performClick()
            ui.onNodeWithText(if(ar)"الجزء 3"else"Part 3").performScrollTo().assertIsDisplayed()
            ui.onAllNodes(hasText(amount) and hasSetTextAction()).assertCountEquals(3)
            ui.onAllNodesWithText(if(ar)"حذف الجزء"else"Remove part")[2].performScrollTo().performClick()
            ui.onNodeWithText(if(ar)"الجزء 3"else"Part 3").assertDoesNotExist()
            ui.onAllNodes(hasText(amount) and hasSetTextAction()).assertCountEquals(2)
            ui.onAllNodesWithText(transport).assertCountEquals(2)
            ui.onNodeWithText("10.00").assertExists();ui.onNodeWithText("2.34").assertExists()
            ui.onNode(total).performScrollTo().assertIsDisplayed();capture("parts-restored")
            for((index,pair)in (if(ar)listOf("التاجر أو ملاحظة" to "Split دفعة QA","وسوم · اختياري · مفصولة بفاصلة" to "work, مراجعة")else listOf("Merchant or note" to "Split دفعة QA","Tags · optional · comma separated" to "work, مراجعة")).withIndex()) {
                val field=ui.onNodeWithText(pair.first).performScrollTo().performTouchInput { click() }
                field.performTextReplacement(pair.second);captureKeyboard("note-tags-$index-keyboard");field.performImeAction()
                ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            }
            ui.onNodeWithText("Split دفعة QA").assertExists();ui.onNodeWithText("work, مراجعة").assertExists()
            ui.onNodeWithText(if(ar)"التاريخ · سنة-شهر-يوم"else"Date · YYYY-MM-DD").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText(if(ar)"تُحفظ كل الأجزاء وخصم الحساب معاً. يحتفظ التصحيح بالأصل ودليله."else"All category parts and the account debit save together. Correcting retains the original and its evidence.").performScrollTo().assertIsDisplayed();capture("draft")
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
        }
    }
    @Test fun categoryParentAndEmojiOptionsFitAndCanBeCancelled() {
        category=true
        val failures=mutableListOf<String>()
        val role=SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role,androidx.compose.ui.semantics.Role.RadioButton)
        fun option(label:String)=ui.onNode(hasText(label) and role)
        fun action(label:String,node:SemanticsNodeInteraction):Boolean {
            instrumentation.uiAutomation.waitForIdle(500,5000)
            var box=android.graphics.RectF()
            val minTouch=with(node.fetchSemanticsNode().layoutInfo.density){48.dp.toPx()}
            var bounds=android.graphics.Rect();var previous:android.graphics.Rect?=null
            try { ui.waitUntil(10000) {
                if(Build.VERSION.SDK_INT>=34)instrumentation.uiAutomation.clearCache()
                val window=instrumentation.uiAutomation.windows.singleOrNull { it.type==AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused&&it.root?.packageName?.toString()==context.packageName }?:return@waitUntil false
                var target=findNative(window.root,label)?:return@waitUntil false
                while(!target.isClickable&&!target.isCheckable)target=target.parent?:return@waitUntil false
                bounds=android.graphics.Rect().also(target::getBoundsInScreen)
                val visual=node.fetchSemanticsNode();val at=visual.positionOnScreen
                box=android.graphics.RectF(at.x,at.y,at.x+visual.size.width,at.y+visual.size.height)
                val screen=context.resources.displayMetrics
                val full=!bounds.isEmpty&&bounds.left>=0&&bounds.right<=screen.widthPixels&&bounds.top>=0&&bounds.bottom<=screen.heightPixels
                val settled=full&&bounds==previous;previous=android.graphics.Rect(bounds);settled
            }
            }catch(failure:ComposeTimeoutException) {
                fun dump(node:AccessibilityNodeInfo?,depth:Int=0):String {
                    if(node==null)return ""
                    val r=android.graphics.Rect().also(node::getBoundsInScreen)
                    return "${" ".repeat(depth)}${node.text}/${node.contentDescription},click=${node.isClickable},bounds=$r\n"+(0 until node.childCount).joinToString(""){dump(node.getChild(it),depth+1)}
                }
                File(context.filesDir,"qa-ux01-category-options-${folder.parentFile!!.name}-${folder.name}-timeout.txt").writeText("label=$label,visual=$box,native=$bounds,previous=$previous\n"+instrumentation.uiAutomation.windows.joinToString("\n"){"type=${it.type},focused=${it.isFocused}\n${dump(it.root)}"})
                runCatching { capture("option-timeout-unqualified") }.exceptionOrNull()?.let(failure::addSuppressed)
                throw failure
            }
            val hit=bounds.width()+1f>=minTouch&&bounds.height()+1f>=minTouch&&bounds.left<=box.left+1f&&bounds.top<=box.top+1f&&bounds.right>=box.right-1f&&bounds.bottom>=box.bottom-1f
            File(context.filesDir,"qa-ux01-category-options-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$arabic/$dark/action: label=$label,native=$bounds,visual=$box,minTouch=$minTouch,hit48=$hit\n")
            return hit
        }
        fun row(label:String,section:String,index:Int) {
            val node=option(label).performScrollTo().assertIsDisplayed()
            val hit=action(label,node)
            val text=ui.onNode(hasText(label) and hasAnyAncestor(role) and !hasClickAction(),useUnmergedTree=true).fetchSemanticsNode()
            val layouts=mutableListOf<TextLayoutResult>();check(text.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts));val layout=layouts.single()
            val full=text.boundsInRoot.width+0.5f>=layout.size.width&&text.boundsInRoot.height+0.5f>=layout.size.height&&layout.lineCount>0&&layout.getLineEnd(layout.lineCount-1,visibleEnd=true)==label.length&&
                (0 until layout.lineCount).all { !layout.isLineEllipsized(it)&&layout.getLineLeft(it)>=-0.5f&&layout.getLineRight(it)<=layout.size.width+0.5f&&layout.getLineBottom(it)<=layout.size.height+0.5f }
            File(context.filesDir,"qa-ux01-category-options-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$arabic/$dark/$section/$index: label=$label,lines=${layout.lineCount},size=${layout.size},bounds=${text.boundsInRoot},textFull=$full,hit48=$hit\n")
            if(!full||!hit)failures+="$arabic/$dark/$section/$index"
        }
        fun frame(name:String) {
            val dialog=isDialog() and hasAnyDescendant(role)
            val label=if(arabic)"إغلاق"else"Close"
            val close=ui.onNode(hasText(label) and hasClickAction() and hasAnyAncestor(dialog))
            if(!action(label,close))failures+="$arabic/$dark/$name/close"
            assertFalse(instrumentation.uiAutomation.windows.any { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD })
            capture(name)
        }
        fun closeChoice() {
            val dialog=isDialog() and hasAnyDescendant(role)
            ui.onNode(hasText(if(arabic)"إغلاق"else"Close") and hasClickAction() and hasAnyAncestor(dialog)).performClick()
            ui.onAllNodes(role).assertCountEquals(0)
        }
        val emojis=listOf("🍽","☕","🛒","🚗","✈","⌂","♥","🎓","🎁","🐾","🏋","💼","🏦","💎","🤝","👶","⛽","👕","💻","🌳")
        val englishNames=listOf("Utensils","Coffee","Shopping Cart","Car","Plane","House","Heart","Graduation Cap","Gift","Paw Print","Dumbbell","Briefcase","Landmark","Gem","Handshake","Baby","Fuel","Shirt","Laptop","Trees")
        val arabicNames=listOf("طعام","قهوة","بقالة","سيارة","طيران","منزل","صحة","تعليم","هدايا","حيوانات","رياضة","أعمال","بنك","مجوهرات","تبرعات","أطفال","وقود","ملابس","حاسوب","طبيعة")
        assertEquals(20,emojis.size);assertEquals(20,englishNames.size);assertEquals(20,arabicNames.size)
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            val emojiLabels=emojis.zip(if(ar)arabicNames else englishNames).map { (emoji,name)->"$emoji · $name" }
            openInMode(ar,theme)
            val parent=if(ar)"الفئة الرئيسية · اختياري"else"Parent category · optional"
            ui.onNode(hasText(parent) and hasClickAction()).performScrollTo().performClick()
            val parents=listOf(if(ar)"بدون"else"None")+runBlocking { repo.snapshot() }.categoryRows().map { categoryName(it,ar) }
            assertEquals(parents.size,parents.distinct().size)
            for((index,label)in parents.withIndex()) { row(label,"parent",index);if(index==0)frame("parent-first");if(index==parents.lastIndex)frame("parent-last") }
            closeChoice()
            ui.onNode(hasText(parent) and hasClickAction()).assert(hasText(if(ar)"بدون"else"None"));capture("parent-cancelled")
            ui.onNode(hasText(parent) and hasClickAction()).performScrollTo().performClick()
            val transport=transportLabels[if(ar)1 else 0];option(transport).performScrollTo().performClick()
            ui.onAllNodes(role).assertCountEquals(0);ui.onNode(hasText(parent) and hasClickAction()).assert(hasText(transport));capture("parent-selected")
            ui.onNodeWithText(if(ar)"اختر أيقونة"else"Choose an icon").performScrollTo().performClick()
            ui.onNode(hasText(if(ar)"أو اختر رمزاً تعبيرياً"else"Or choose an emoji") and hasClickAction()).revealCategoryControl().assertIsDisplayed().performClick()
            for((index,label)in emojiLabels.withIndex()) { row(label,"emoji",index);if(index==0)frame("emoji-first");if(index==emojiLabels.lastIndex)frame("emoji-last") }
            closeChoice()
            val emojiChoice=ui.onNode(hasText(if(ar)"أو اختر رمزاً تعبيرياً"else"Or choose an emoji") and hasClickAction())
            emojiChoice.revealCategoryControl().assert(hasText(if(ar)"اختر"else"Choose"));capture("emoji-closed")
            emojiChoice.revealCategoryControl().performClick()
            option(emojiLabels[1]).performScrollTo().performClick()
            ui.onAllNodes(role).assertCountEquals(0);ui.onNodeWithText(if(ar)"أيقونات الفئات"else"Category icons").assertDoesNotExist();ui.onNodeWithText("☕").assertIsDisplayed();capture("emoji-selected")
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
        }
        assertTrue("Category options need full text and48dp touch targets: $failures",failures.isEmpty())
    }

    @Test fun categoryPhotoPickerCancellationPreservesDraft() {
        category=true
        fun focusedPackage():String? {
            if(Build.VERSION.SDK_INT>=34)instrumentation.uiAutomation.clearCache()
            return instrumentation.uiAutomation.windows.singleOrNull { it.type==AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused }?.root?.packageName?.toString()
        }
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            openInMode(ar,theme)
            val parent=if(ar)"الفئة الرئيسية · اختياري"else"Parent category · optional"
            val transport=transportLabels[if(ar)1 else 0]
            val role=SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role,androidx.compose.ui.semantics.Role.RadioButton)
            ui.onNode(hasText(parent) and hasClickAction()).performScrollTo().performClick()
            ui.onNode(hasText(transport) and role).performScrollTo().performClick()
            ui.onNode(hasText(parent) and hasClickAction()).assert(hasText(transport))
            val picker=ui.onNodeWithText(if(ar)"استخدام صورة شخصية"else"Use a personal image").performScrollTo()
            capture("photo-before")
            val before=runBlocking { repo.fingerprint() }
            picker.performClick()
            ui.waitUntil(10000){focusedPackage()=="com.google.android.documentsui"}
            instrumentation.uiAutomation.waitForIdle(500,5000)
            capture("photo-chooser")
            instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            ui.waitUntil(10000){focusedPackage()==context.packageName}
            ui.onNodeWithText(if(ar)"تصميم الفئة"else"Category studio").assertIsDisplayed()
            ui.onNode(hasText(parent) and hasClickAction()).performScrollTo().assert(hasText(transport))
            assertEquals("Cancelling the chooser changed the wallet",before,runBlocking { repo.fingerprint() })
            capture("photo-return")
            File(context.filesDir,"qa-ux01-photo-return-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme: chooser=com.google.android.documentsui,returnedToEditor=true,parentPreserved=true,walletUnchanged=true\n")
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
        }
    }

    private fun selectCategoryPhoto(filename:String,prefix:String) {
        val automation=instrumentation.uiAutomation
        fun find(node:AccessibilityNodeInfo?,matches:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo? {
            if(node==null)return null
            if(matches(node))return node
            for(i in 0 until node.childCount)find(node.getChild(i),matches)?.let { return it }
            return null
        }
        fun chooser():AccessibilityNodeInfo? {
            if(Build.VERSION.SDK_INT>=34)automation.clearCache()
            return automation.windows.singleOrNull { it.type==AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused&&it.root?.packageName?.toString()=="com.google.android.documentsui" }?.root
        }
        fun click(matches:(AccessibilityNodeInfo)->Boolean) {
            automation.waitForIdle(500,5000)
            var target:AccessibilityNodeInfo?=null
            ui.waitUntil(10000){target=find(chooser(),matches);target!=null}
            val bounds=android.graphics.Rect().also(requireNotNull(target)::getBoundsInScreen)
            assertFalse(bounds.isEmpty)
            android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input tap ${bounds.centerX()} ${bounds.centerY()}")).use { assertTrue(it.readBytes().isEmpty()) }
        }
            ui.onNodeWithText(if(arabic)"استخدام صورة شخصية"else"Use a personal image").performScrollTo().performClick()
            ui.waitUntil(10000){chooser()!=null}
            capture("$prefix-open")
            click { it.contentDescription?.toString()=="Show roots" }
            ui.waitUntil(10000){find(chooser()){it.viewIdResourceName=="com.google.android.documentsui:id/roots_list"}!=null}
            click { it.text?.toString()=="Downloads"&&it.viewIdResourceName=="android:id/title" }
            ui.waitUntil(10000){find(chooser()){it.contentDescription?.toString()?.startsWith("$filename,")==true}!=null}
            capture("$prefix-chooser")
            click { it.contentDescription?.toString()?.startsWith("$filename,")==true }
    }

    @Test fun categoryInvalidPhotoShowsLocalizedFeedbackWithoutSaving() {
        rejectedCategoryPhoto("invalid","SaldoVault-QA-invalid-258.png","Choose a PNG, WebP or JPEG image","اختر صورة بصيغة PNG أو WebP أو JPEG.")
    }
    @Test fun categoryOversizedPhotoShowsLocalizedFeedbackWithoutSaving() {
        rejectedCategoryPhoto("oversized","SaldoVault-QA-oversized-337.png","Choose an image smaller than 4 MB","اختر صورة أصغر من ٤ ميجابايت.")
    }
    private fun rejectedCategoryPhoto(kind:String,filename:String,englishError:String,arabicError:String) {
        category=true
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            openInMode(ar,theme)
            val name=if(ar)"الاسم بالإنجليزية"else"English name"
            ui.onNode(hasText(name) and hasSetTextAction()).performScrollTo().performTextReplacement("QA $kind photo")
            val before=runBlocking { repo.fingerprint() }
            selectCategoryPhoto(filename,"$kind-photo")
            val error=if(ar)arabicError else englishError
            ui.waitUntil(10000){!model.busy.value&&(model.message.value!=null||ui.onAllNodesWithText(error).fetchSemanticsNodes().isNotEmpty())}
            capture("$kind-photo-feedback")
            ui.onNode(hasText(error) and hasAnyAncestor(isDialog())).assertIsDisplayed()
            assertNull("Visible image error also published global feedback",model.message.value)
            assertEquals("Rejected image changed the wallet",before,runBlocking { repo.fingerprint() })
            ui.onNode(hasText(name) and hasSetTextAction()).performScrollTo().assert(hasText("QA $kind photo"))
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
            File(context.filesDir,"qa-ux01-photo-$kind-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme: actualFileSelected=true,kind=$kind,localizedFeedback=true,draftPreserved=true,walletUnchanged=true\n")
        }
    }

    private fun assertBlueCategoryPreview(stage:String) {
            val button=ui.onNodeWithText(if(arabic)"اختر أيقونة"else"Choose an icon").performScrollTo().assertIsDisplayed().fetchSemanticsNode()
            capture(stage)
            val image=android.graphics.BitmapFactory.decodeFile(File(folder,"${if(arabic)"ar"else"en"}-${if(dark)"dark"else"light"}-$stage.png").absolutePath)
            val density=context.resources.displayMetrics.density
            val x=(button.positionOnScreen.x+(if(arabic)button.size.width+26*density else -26*density)).toInt()
            val y=(button.positionOnScreen.y+button.size.height/2).toInt()
            try { val pixel=image.getPixel(x,y);assertTrue("Selected blue image is not previewed: $pixel",android.graphics.Color.blue(pixel)>220&&android.graphics.Color.red(pixel)<30&&android.graphics.Color.green(pixel)<30) }finally { image.recycle() }
    }
    @Test fun categoryValidPhotoPreviewAndCancelLeaveNoAsset() {
        category=true
        val asset=CategoryAssets.prepare(instrumentation.context.assets.open("qa-category-blue.png").use { it.readBytes() })
        assertNull(runBlocking { repo.dao.document(asset.id) })
        try {
            for(ar in listOf(false,true))for(theme in listOf(true,false)) {
                openInMode(ar,theme)
                val before=runBlocking { repo.fingerprint() }
                val name=if(ar)"الاسم بالإنجليزية"else"English name"
                ui.onNode(hasText(name) and hasSetTextAction()).performScrollTo().performTextReplacement("QA valid photo")
                selectCategoryPhoto("SaldoVault-QA-valid-287.png","valid-photo")
                ui.waitUntil(10000){!model.busy.value};assertNull(model.message.value)
                assertBlueCategoryPreview("valid-photo-preview")
                scenario.recreate();scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
                ui.waitUntil(30000){ui.onAllNodesWithText(if(ar)"تصميم الفئة"else"Category studio").fetchSemanticsNodes().isNotEmpty()}
                assertBlueCategoryPreview("valid-photo-recreated")
                ui.onNodeWithText(if(ar)"اختر أيقونة"else"Choose an icon").performScrollTo().performClick()
                ui.onNode(hasText(if(ar)"أو اختر رمزاً تعبيرياً"else"Or choose an emoji") and hasClickAction()).revealCategoryControl().assertIsDisplayed().performClick()
                val role=SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role,androidx.compose.ui.semantics.Role.RadioButton)
                ui.onNode(hasText(if(ar)"☕ · قهوة"else"☕ · Coffee") and role).performScrollTo().performClick()
                ui.waitUntil(10000){ui.onAllNodesWithText("☕").fetchSemanticsNodes().isNotEmpty()}
                ui.onNodeWithText("☕").assertIsDisplayed();capture("valid-photo-emoji")
                ui.onNode(hasText(name) and hasSetTextAction()).performScrollTo().assert(hasText("QA valid photo"))
                ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
                val remaining=runBlocking { repo.dao.document(asset.id)!=null }
                File(context.filesDir,"qa-ux01-photo-valid-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme: bluePreview=true,cancelled=true,assetRemains=$remaining\n")
                assertEquals("Cancelling a personal-image draft left an asset or changed the wallet",before,runBlocking { repo.fingerprint() })
            }
        }finally {
            // Remove only this exact test-owned asset after preserving a failed Cancel assertion.
            runBlocking { repo.dao.document(asset.id)?.let { assertEquals(asset.copy(updatedAt=it.updatedAt),it);repo.dao.deleteDocument(asset.id) } }
        }
    }

    private fun openTransportEditor() {
        ui.onNodeWithTag("category-list").performScrollToIndex(0)
        val label=transportLabels[if(arabic)1 else 0]
        ui.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("category-search"))).performTextReplacement(label)
        ui.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("category-search"))).performImeAction()
        ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
        ui.waitForIdle()
        val result=hasText(label) and !hasSetTextAction()
        val edit=hasText(if(arabic)"تعديل"else"Edit") and hasClickAction()
        fun edits(node:androidx.compose.ui.semantics.SemanticsNode):List<androidx.compose.ui.semantics.SemanticsNode> =
            (if(edit.matches(node))listOf(node)else emptyList())+node.children.flatMap(::edits)
        ui.onNode(result).performScrollTo()
        var parent=ui.onNode(result).fetchSemanticsNode().parent
        var target:Int?=null
        while(parent!=null) {
            val found=edits(parent)
            if(found.size==1){target=found.single().id;break}
            parent=parent.parent
        }
        assertNotNull("No unique Edit in the observed Transport card",target)
        ui.onNode(SemanticsMatcher("Observed Transport Edit"){it.id==target}).performScrollTo().assertIsDisplayed().performClick()
        val title=if(arabic)"تصميم الفئة"else"Category studio"
        try {
            ui.waitUntil(10000){runCatching { ui.onNodeWithText(title).assertIsDisplayed() }.isSuccess}
        }catch(failure:Throwable) {
            runCatching { capture("saved-photo-editor-open-failed") }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }
    }

    @Test fun categoryPhotoSaveAndReopenPreserveMoneyAndOriginalRows() {
        category=true
        val asset=CategoryAssets.prepare(instrumentation.context.assets.open("qa-category-blue.png").use { it.readBytes() })
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            openInMode(ar,theme)
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
            val before=runBlocking { repo.snapshot() };val fingerprint=runBlocking { repo.fingerprint() }
            val old=before.documents.single { it.id=="transport"&&it.kind=="category" }
            val previous=before.categoryRows().single { it.id=="transport" }
            val revision="categoryRevision:transport:${previous.revision}"
            assertNull(before.documents.firstOrNull { it.id==asset.id||it.id==revision })
            val changed=setOf("transport",asset.id,revision)
            try {
                openTransportEditor()
                selectCategoryPhoto("SaldoVault-QA-valid-287.png","saved-photo")
                ui.waitUntil(10000){!model.busy.value};assertNull(model.message.value)
                assertBlueCategoryPreview("saved-photo-preview")
                ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick()
                ui.waitUntil(30000){!model.busy.value&&ui.onAllNodesWithText(if(ar)"حفظ"else"Save").fetchSemanticsNodes().isEmpty()}
                assertNull(model.message.value);assertClosed()
                val saved=runBlocking { repo.snapshot() }
                assertEquals(previous.copy(icon=asset.id,revision=previous.revision+1),saved.categoryRows().single { it.id=="transport" })
                assertEquals(before.accounts.toSet(),saved.accounts.toSet());assertEquals(before.entries,saved.entries)
                assertEquals(before.documents.filterNot { it.id in changed }.toSet(),saved.documents.filterNot { it.id in changed }.toSet())
                assertEquals(old.payload,saved.documents.single { it.id==revision&&it.kind=="categoryRevision" }.payload)
                val stored=saved.documents.single { it.id==asset.id };assertEquals(asset.copy(updatedAt=stored.updatedAt),stored)
                val savedFingerprint=runBlocking { repo.fingerprint() }
                scenario.recreate();scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
                ui.waitUntil(30000){ui.onAllNodesWithText(transportLabels[if(ar)1 else 0]).fetchSemanticsNodes().isNotEmpty()}
                openTransportEditor();assertBlueCategoryPreview("saved-photo-reopened")
                ui.onNode(hasText(if(ar)"الاسم بالإنجليزية"else"English name") and hasSetTextAction()).performScrollTo().assert(hasText(previous.english))
                ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
                assertEquals(savedFingerprint,runBlocking { repo.fingerprint() })
                File(context.filesDir,"qa-ux01-photo-save-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme: saved=true,reopenedBlue=true,moneyUnchanged=true,unrelatedRowsUnchanged=true\n")
            }finally {
                runBlocking {
                    repo.db.withTransaction {
                        val now=repo.snapshot()
                        val current=now.categoryRows().single { it.id=="transport" }
                        assertTrue(current==previous||current==previous.copy(icon=asset.id,revision=previous.revision+1))
                        repo.dao.document(asset.id)?.let { assertEquals(asset.copy(updatedAt=it.updatedAt),it);repo.dao.deleteDocument(asset.id) }
                        repo.dao.document(revision)?.let { assertEquals("categoryRevision",it.kind);assertEquals(old.payload,it.payload);repo.dao.deleteDocument(revision) }
                        repo.dao.document(old)
                    }
                    assertEquals("Image Save test did not restore its complete baseline",fingerprint,repo.fingerprint())
                }
            }
        }
    }

    @Test fun categoryDraftAndIconPickerRemainUsable() {
        category=true
        val hidden=mutableListOf<String>()
        fun tap(field:SemanticsNodeInteraction,supporting:SemanticsNodeInteraction?=null) {
            val node=field.fetchSemanticsNode();val at=node.positionOnScreen
            assertTrue("Touch field is clipped",node.boundsInRoot.height+1>=node.size.height)
            val inputBottom=supporting?.assertIsDisplayed()?.fetchSemanticsNode()?.positionOnScreen?.y?:at.y+node.size.height
            assertTrue("Supporting text must follow the input area",inputBottom>at.y&&inputBottom<=at.y+node.size.height)
            val x=(at.x+node.size.width/2).toInt();val y=((at.y+inputBottom)/2).toInt()
            android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("input tap $x $y")).use { assertTrue(it.readBytes().isEmpty()) }
            if(supporting!=null)File(context.filesDir,"qa-ux01-category-focus-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$arabic/$dark: actual error-input tap=$x/$y,fieldTop=${at.y},supportTop=$inputBottom\n")
        }
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            openInMode(ar,theme);capture("category-empty")
            val english=if(ar)"الاسم بالإنجليزية"else"English name"
            val arabicName=if(ar)"الاسم بالعربية"else"Arabic name"
            val aliases=if(ar)"كلمات بنفس المعنى · اختياري"else"Also understand · optional synonyms"
            val notes=if(ar)"ملاحظات شخصية"else"Personal notes"
            val nameError=if(ar)"اكتب اسماً بالإنجليزية من حرف إلى ٦٠ حرفاً."else"Enter an English name of 1 to 60 characters."
            ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick()
            ui.waitUntil(10000){ui.onAllNodesWithText(nameError).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText(nameError).assertIsDisplayed();assertNull(model.message.value);capture("category-name-error")
            for((index,c)in listOf(english to "QA category",arabicName to "فئة تجريبية",aliases to "coffee, قهوة",notes to "English and عربي").withIndex()) {
                if(index==2)ui.onNodeWithText(if(ar)"تفاصيل إضافية"else"More details").revealCategoryControl().performClick()
                val field=ui.onNode(hasText(c.first) and hasSetTextAction()).revealCategoryControl();tap(field)
                field.performTextReplacement(c.second);captureKeyboard("category-field-$index-keyboard")
                val node=field.fetchSemanticsNode();val at=node.positionOnScreen
                val fieldBounds=android.graphics.RectF(at.x,at.y,at.x+node.size.width,at.y+node.size.height)
                val keyboard=android.graphics.Rect().also { instrumentation.uiAutomation.windows.single { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }.getBoundsInScreen(it) }
                val actions=listOf(if(ar)"حفظ"else"Save",if(ar)"إلغاء"else"Cancel").map { ui.onNode(hasText(it) and hasClickAction()).fetchSemanticsNode() }.map { android.graphics.RectF(it.positionOnScreen.x,it.positionOnScreen.y,it.positionOnScreen.x+it.size.width,it.positionOnScreen.y+it.size.height) }
                val fits=node.boundsInRoot.height+1>=node.size.height&&node.boundsInRoot.width+1>=node.size.width&&fieldBounds.top>=0&&fieldBounds.bottom<=keyboard.top+1&&actions.none { android.graphics.RectF.intersects(fieldBounds,it) }
                File(context.filesDir,"qa-ux01-category-fields-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme/$index: field=$fieldBounds,clipped=${node.boundsInRoot},keyboard=$keyboard,actions=$actions,full=$fits\n")
                if(!fits)hidden+="$ar/$theme/$index"
                ui.onNode(hasText(c.second) and hasSetTextAction()).assertExists()
                if(index<2)field.performImeAction()else instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
                instrumentation.uiAutomation.waitForIdle(500,5000)
            }
            ui.onNodeWithText(nameError).assertDoesNotExist()
            val accent=if(ar)"لون التمييز · \u2066#RRGGBB\u2069"else"Accent · #RRGGBB"
            val accentField=ui.onNode(hasText(accent) and hasSetTextAction()).revealCategoryControl()
            accentField.performTextReplacement("wrong")
            ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick()
            val colourError=if(ar)"اكتب لوناً بصيغة \u2066#RRGGBB\u2069، مثل \u2066#D9B76A\u2069."else"Enter a colour as #RRGGBB, for example #D9B76A."
            ui.waitUntil(10000){ui.onAllNodesWithText(colourError).fetchSemanticsNodes().isNotEmpty()}
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            ui.onNodeWithText(colourError).assertIsDisplayed();assertNull(model.message.value);capture("category-colour-error")
            val invalid=accentField.fetchSemanticsNode()
            assertTrue("Full invalid accent field and label must be visible after Save",invalid.boundsInRoot.height+1>=invalid.size.height&&invalid.boundsInRoot.width+1>=invalid.size.width&&accentField.isDisplayed())
            accentField.revealCategoryControl();tap(accentField,ui.onNodeWithText(colourError,useUnmergedTree=true))
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.any { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick()
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            ui.onNodeWithText(colourError).assertIsDisplayed()
            accentField.revealCategoryControl();tap(accentField,ui.onNodeWithText(colourError,useUnmergedTree=true))
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.any { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            accentField.performTextReplacement("#88AABB");ui.onNodeWithText(colourError).assertDoesNotExist()
            captureKeyboard("category-colour-corrected-keyboard")
            val corrected=accentField.fetchSemanticsNode()
            val correctedIme=android.graphics.Rect().also { instrumentation.uiAutomation.windows.single { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }.getBoundsInScreen(it) }
            assertTrue("Corrected accent field must fit above the actual keyboard",corrected.boundsInRoot.height+1>=corrected.size.height&&corrected.boundsInRoot.width+1>=corrected.size.width&&corrected.positionOnScreen.y>=0&&corrected.positionOnScreen.y+corrected.size.height<=correctedIme.top+1)
            ui.onNodeWithText(if(ar)"اختر أيقونة"else"Choose an icon").revealCategoryControl().performClick()
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.any { it.type==AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused&&findNative(it.root,if(ar)"أيقونات الفئات"else"Category icons")!=null }}
            val search=ui.onNode(hasText(if(ar)"ابحث بالعربية أو الإنجليزية"else"Search in Arabic or English") and hasSetTextAction());tap(search)
            search.assertIsFocused()
            captureKeyboard("category-icons-open-keyboard",listOf(if(ar)"إغلاق"else"Close"))
            File(context.filesDir,"qa-ux01-category-focus-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme: nativeWindowFocused=true,searchFocusedAfterTouch=true,keyboardShownBeforeInput=true\n")
            search.performTextReplacement("zz_no_icon")
            ui.onNodeWithText(if(ar)"لا توجد أيقونات مطابقة"else"No matching icons").revealCategoryControl().assertIsDisplayed()
            captureKeyboard("category-icons-empty-keyboard",listOf(if(ar)"إغلاق"else"Close"))
            search.revealCategoryControl().performTextReplacement("coffee")
            val coffee=ui.onNode(hasText(if(ar)"قهوة"else"Coffee") and hasClickAction() and !hasSetTextAction()).revealCategoryControl().assertIsDisplayed()
            captureKeyboard("category-icons-match-keyboard",listOf(if(ar)"إغلاق"else"Close"))
            tap(coffee)
            ui.onNodeWithText(if(ar)"أيقونات الفئات"else"Category icons").assertDoesNotExist()
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
        }
        assertTrue("Category fields must remain fully visible while edited: $hidden",hidden.isEmpty())
    }

    @Test fun goalAllocationLabelFitsWithoutClipping() {
        plan="goals"
        val failures=mutableListOf<String>()
        fun phase(step:String) { File(context.filesDir,"qa-ux01-goal-focus-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$arabic/$dark: $step\n") }
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            phase("open-$ar-$theme");openInMode(ar,theme);phase("opened")
            val old=if(ar)"تخصيص مدخرات موجودة · EGP"else"Allocate existing savings · EGP"
            val compact=if(ar)"مدخرات مخصصة · EGP"else"Allocated savings · EGP"
            val names=hasText(old) or hasText(compact)
            val field=ui.onNode(names and hasSetTextAction()).performScrollTo().assertIsDisplayed()
            val label=ui.onNode(names and !hasSetTextAction(),useUnmergedTree=true).assertIsDisplayed().fetchSemanticsNode()
            val layouts=mutableListOf<TextLayoutResult>();check(label.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
            val layout=layouts.single();val shown=label.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text }
            val full=label.boundsInRoot.height+0.5f>=layout.size.height&&label.boundsInRoot.width+0.5f>=layout.size.width
            File(context.filesDir,"qa-ux01-goal-label-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme: label=$shown,lines=${layout.lineCount},size=${layout.size},bounds=${label.boundsInRoot},full=$full\n")
            phase("label-capture");capture("allocation-label")
            phase("touch");field.performTouchInput { click() };phase("replace");field.performTextReplacement("12.34");phase("replaced")
            phase("keyboard-capture");captureKeyboard("allocation-keyboard");phase("keyboard-captured")
            ui.onNode(hasText("12.34") and hasSetTextAction()).assertExists()
            phase("cancel");ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed();phase("closed")
            if(layout.lineCount!=1||!full)failures+="$ar/$theme"
        }
        assertTrue("Goal allocation label must fit one complete readable line: $failures",failures.isEmpty())
    }

    @Test fun planInvalidInputsStayInlineAndCanBeCorrected() {
        val failures=mutableListOf<String>()
        for(kind in listOf("budgets","goals"))for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            plan=kind;openInMode(ar,theme);capture("$kind-empty")
            val name=if(ar)"الاسم"else"Name"
            val target=if(ar)"الهدف · "else"Target · "
            val allocation=if(ar)"مدخرات مخصصة · "else"Allocated savings · "
            ui.onNodeWithText(name).performScrollTo().performTextReplacement("Plan QA")
            ui.onNode(hasText(target,substring=true) and hasSetTextAction()).performScrollTo().performTextReplacement("12.34")
            val nameError=if(ar)"استخدم اسماً من حرف إلى ٨٠ حرفاً."else"Use a name from 1 to 80 characters."
            val cases=mutableListOf(
                listOf(name,"","Plan QA",nameError),
                listOf(name,"x".repeat(81),"Plan QA",nameError),
                listOf(target,"0","12.34",if(ar)"اكتب مبلغاً أكبر من صفر."else"Enter an amount greater than zero.")
            )
            if(kind=="goals")cases+=listOf(allocation,"12.35","0",if(ar)"خصص مبلغاً من صفر حتى المبلغ المستهدف."else"Allocate between zero and the target amount.")
            for((index,c)in cases.withIndex()) {
                val field=ui.onNode(hasText(c[0],substring=c[0]!=name) and hasSetTextAction())
                field.performScrollTo().performTextReplacement(c[1])
                ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick()
                ui.waitUntil(10000){!model.busy.value&&(model.message.value!=null||ui.onAllNodesWithText(c[3]).fetchSemanticsNodes().isNotEmpty())}
                val inline=ui.onAllNodesWithText(c[3]).fetchSemanticsNodes().isNotEmpty()&&model.message.value==null
                val shown=model.message.value?:ui.onNodeWithText(c[3]).assertIsDisplayed().fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text }
                capture("$kind-invalid-$index")
                field.performScrollTo().performTextReplacement(c[2]);ui.waitForIdle()
                val cleared=model.message.value==null&&ui.onAllNodesWithText(c[3]).fetchSemanticsNodes().isEmpty()
                File(context.filesDir,"qa-ux01-plan-errors-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$kind/$ar/$theme/$index: shown=$shown,inline=$inline,cleared=$cleared\n")
                if(shown!=c[3]||!inline||!cleared)failures+="$kind/$ar/$theme/$index"
                ui.runOnIdle { model.clearMessage() }
            }
            ui.onNodeWithText("Plan QA").assertExists();ui.onNodeWithText("12.34").assertExists()
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
        }
        assertTrue("Plan errors must be actionable,inline and clear on correction: $failures",failures.isEmpty())
    }

    @Test fun recurringInvalidInputsStayInlineAndCanBeCorrected() {
        recurring=true
        val failures=mutableListOf<String>()
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            openInMode(ar,theme)
            val name=if(ar)"الاسم"else"Name"
            val amount=if(ar)"المبلغ · بعملة الحساب"else"Amount · account currency"
            val every=if(ar)"كل"else"Every"
            val date=if(ar)"أول تاريخ · سنة-شهر-يوم"else"First date · YYYY-MM-DD"
            val time=if(ar)"الوقت · ساعة:دقيقة · "else"Time · HH:mm · "
            val lead=if(ar)"التنبيه قبل · أيام"else"Warn before · days"
            val today=java.time.LocalDate.now(runBlocking { repo.snapshot() }.homeZone()).toString()
            ui.onNodeWithText(name).performScrollTo().performTextReplacement("Recurring QA")
            ui.onNodeWithText(amount).performScrollTo().performTextReplacement("12.34")
            val cases=listOf(
                listOf(name,"","Recurring QA",if(ar)"اكتب اسماً للمصروف المتكرر."else"Enter a recurring expense name."),
                listOf(amount,"0","12.34",if(ar)"اكتب مبلغاً أكبر من صفر."else"Enter an amount greater than zero."),
                listOf(every,"0","1",if(ar)"اكتب فترة تكرار من ١ إلى ٣٦٥."else"Enter a repeat interval from 1 to 365."),
                listOf(every,"366","1",if(ar)"اكتب فترة تكرار من ١ إلى ٣٦٥."else"Enter a repeat interval from 1 to 365."),
                listOf(date,"2026-02-30",today,if(ar)"أدخل تاريخاً صحيحاً بصيغة سنة-شهر-يوم."else"Enter a valid date in YYYY-MM-DD format."),
                listOf(time,"25:00","09:00",if(ar)"اكتب وقتاً صحيحاً بصيغة ساعة:دقيقة."else"Enter a valid time in HH:mm format."),
                listOf(lead,"91","7",if(ar)"اكتب مهلة تنبيه من ٠ إلى ٩٠ يوماً."else"Enter reminder days from 0 to 90.")
            )
            for((index,c)in cases.withIndex()) {
                val field=ui.onNode(hasText(c[0],substring=c[0]==time) and hasSetTextAction())
                field.performScrollTo().performTextReplacement(c[1])
                ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick()
                ui.waitUntil(10000){!model.busy.value&&(model.message.value!=null||ui.onAllNodesWithText(c[3]).fetchSemanticsNodes().isNotEmpty())}
                val inline=ui.onAllNodesWithText(c[3]).fetchSemanticsNodes().isNotEmpty()&&model.message.value==null
                val shown=model.message.value?:ui.onNodeWithText(c[3]).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text }
                if(inline)ui.onNodeWithText(c[3]).assertIsDisplayed()
                capture("invalid-$index")
                field.performScrollTo().performTextReplacement(c[2]);ui.waitForIdle()
                val cleared=model.message.value==null&&ui.onAllNodesWithText(c[3]).fetchSemanticsNodes().isEmpty()
                File(context.filesDir,"qa-ux01-recurring-errors-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme/$index: shown=$shown,inline=$inline,cleared=$cleared\n")
                if(shown!=c[3]||!inline||!cleared)failures+="$ar/$theme/$index"
                ui.runOnIdle { model.clearMessage() }
            }
            ui.onNodeWithText("Recurring QA").assertExists();ui.onNodeWithText("12.34").assertExists()
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
        }
        assertTrue("Recurring errors must be actionable,inline and clear on correction: $failures",failures.isEmpty())
    }

    @Test fun recurringWeekdayOptionsAreLocalizedAndCanBeCancelled() {
        recurring=true
        val failures=mutableListOf<String>()
        val arabicDays=listOf("الاثنين","الثلاثاء","الأربعاء","الخميس","الجمعة","السبت","الأحد")
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            openInMode(ar,theme)
            ui.onNode(hasText(if(ar)"الفترة"else"Period") and hasClickAction()).performScrollTo().performClick()
            ui.onNodeWithText(if(ar)"يوم محدد كل شهر"else"Weekday each month",useUnmergedTree=true).performClick()
            val weekday=(hasText(if(ar)"اليوم · الاثنين=١"else"Weekday · Monday=1") or hasText(if(ar)"اليوم"else"Weekday")) and hasClickAction()
            ui.onNode(weekday).performScrollTo().performClick()
            val options=SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role,androidx.compose.ui.semantics.Role.RadioButton) and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Text)
            ui.onAllNodes(options).assertCountEquals(7)
            val labels=ui.onAllNodes(options).fetchSemanticsNodes().map { it.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { value->value.text } }
            for((index,label)in labels.withIndex()) {
                val localized=if(ar)label==arabicDays[index]else label.equals(java.time.DayOfWeek.of(index+1).name,ignoreCase=true)
                File(context.filesDir,"qa-ux01-weekdays-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme/${index+1}: label=$label,localized=$localized\n")
                if(!localized)failures+="$ar/$theme/${index+1}"
            }
            capture("weekday-options")
            ui.onAllNodes(options)[0].performScrollTo().performClick()
            ui.onNode(weekday and hasText(labels[0])).performScrollTo().assertIsDisplayed();capture("weekday-selection")
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
        }
        assertTrue("Weekday labels must follow the selected language: $failures",failures.isEmpty())
    }

    @Test fun splitEmptyAndInvalidDatesGiveActionableGuidance() {
        split=true
        val failures=mutableListOf<String>()
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            openInMode(ar,theme)
            val amount=if(ar)"المبلغ · EGP"else"Amount · EGP"
            for((index,value)in listOf("10.00","2.34").withIndex())ui.onAllNodes(hasText(amount) and hasSetTextAction())[index].performScrollTo().performTextReplacement(value)
            ui.onNodeWithText(if(ar)"التاجر أو ملاحظة"else"Merchant or note").performScrollTo().performTextReplacement("Date validation QA")
            val date=ui.onNodeWithText(if(ar)"التاريخ · سنة-شهر-يوم"else"Date · YYYY-MM-DD")
            val expected=if(ar)"أدخل تاريخاً صحيحاً بصيغة سنة-شهر-يوم."else"Enter a valid date in YYYY-MM-DD format."
            for((value,name)in listOf("" to "empty-date","2026-02-30" to "invalid-date")) {
                date.performScrollTo().performTextReplacement(value)
                ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick()
                val error=hasText(expected) or hasText("could not be parsed",substring=true)
                ui.waitUntil(10000){!model.busy.value&&ui.onAllNodes(error).fetchSemanticsNodes().isNotEmpty()}
                assertNull("Date validation must remain inline",model.message.value)
                val node=ui.onNode(error).assertIsDisplayed().fetchSemanticsNode()
                val shown=node.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text }
                capture(name)
                val useful=shown==expected
                File(context.filesDir,"qa-ux01-split-dates-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme/$name: shown=$shown,useful=$useful\n")
                if(!useful)failures+="$ar/$theme/$name"
                date.performScrollTo().performTextReplacement(java.time.LocalDate.now(runBlocking { repo.snapshot() }.homeZone()).toString())
                ui.onNodeWithText(shown).assertDoesNotExist()
            }
            ui.onNodeWithText("Date validation QA").assertExists()
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
        }
        assertTrue("Invalid dates need localized guidance: $failures",failures.isEmpty())
    }

    @Test fun splitMissingNoteAndFutureDateGiveActionableGuidance() {
        split=true
        val failures=mutableListOf<String>()
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            openInMode(ar,theme)
            val amount=if(ar)"المبلغ · EGP"else"Amount · EGP"
            for((index,value)in listOf("10.00","2.34").withIndex()) {
                val field=ui.onAllNodes(hasText(amount) and hasSetTextAction())[index].performScrollTo().performTouchInput { click() }
                field.performTextReplacement(value);field.performImeAction()
                ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            }
            fun checkError(expected:String,name:String) {
                ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick()
                val generic=if(ar)"تحقق من البيانات وحاول مجدداً."else"Check the details and try again."
                ui.waitUntil(10000){!model.busy.value&&(ui.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty()||ui.onAllNodesWithText(generic).fetchSemanticsNodes().isNotEmpty())}
                assertNull("Split validation must remain inline",model.message.value)
                val useful=ui.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty()
                ui.onNodeWithText(if(useful)expected else generic).assertIsDisplayed();capture(name)
                File(context.filesDir,"qa-ux01-split-errors-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme/$name: expected=$expected,useful=$useful\n")
                if(!useful)failures+="$ar/$theme/$name"
            }
            checkError(if(ar)"اكتب اسم التاجر أو ملاحظة."else"Enter a merchant or note.","note-error")
            val note=ui.onNodeWithText(if(ar)"التاجر أو ملاحظة"else"Merchant or note").performScrollTo()
            note.performTextReplacement("Split دفعة QA")
            val date=ui.onNodeWithText(if(ar)"التاريخ · سنة-شهر-يوم"else"Date · YYYY-MM-DD").performScrollTo()
            val today=java.time.LocalDate.now(runBlocking { repo.snapshot() }.homeZone())
            date.performTextReplacement(today.plusDays(1).toString())
            checkError(if(ar)"اختر تاريخ اليوم أو تاريخاً سابقاً."else"Choose today or an earlier date.","date-error")
            date.performScrollTo().performTextReplacement(today.toString())
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
        }
        assertTrue("Split validation must explain the invalid field: $failures",failures.isEmpty())
    }
    @Test fun reconciliationNegativeSignStaysBeforeDigits() {
        reconciliation=true
        for(ar in listOf(true,false))for(theme in listOf(true,false)) {
            openInMode(ar,theme)
            val label=if(ar)"الرصيد الفعلي · سالب للدين"else"Actual signed balance · negative if owed"
            val field=ui.onNodeWithText(label).performScrollTo().performTouchInput { click() }
            field.performTextReplacement("-12.34")
            captureKeyboard("negative-keyboard")
            val layouts=mutableListOf<TextLayoutResult>()
            field.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
            val text=layouts.single();assertEquals("-12.34",text.layoutInput.text.text)
            val centres=(0..5).map { text.getBoundingBox(it).center.x }
            File(context.filesDir,"qa-ux01-reconcile-direction-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme: -12.34 centres=$centres\n")
            assertTrue("The negative sign and digits must read left to right",centres.zipWithNext().all { (a,b)->a<b })
            field.performImeAction()
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
        }
    }
    @Test fun reconciliationDraftIsLocalizedEditableAndCanBeCancelled() {
        reconciliation=true
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            openInMode(ar,theme);capture("empty")
            ui.onNode(hasText(if(ar)"الرصيد المسجل: "else"Recorded balance: ",substring=true) and hasText("965 EGP",substring=true)).performScrollTo().assertIsDisplayed()
            val save=if(ar)"حفظ"else"Save"
            val amountError=if(ar)"استخدم مبلغاً دقيقاً بمنزلتين عشريتين على الأكثر."else"Use an exact amount with at most two decimal places"
            val referenceError=if(ar)"اكتب مرجع كشف الحساب أو سبب المطابقة."else"A statement reference or reason is required"
            ui.onNodeWithText(save).performClick()
            ui.waitUntil(10000){!model.busy.value&&ui.onAllNodesWithText(amountError).fetchSemanticsNodes().isNotEmpty()}
            assertNull(model.message.value);ui.onNodeWithText(amountError).performScrollTo().assertIsDisplayed();capture("amount-error")
            val choice=if(ar)"الحساب"else"Account"
            ui.onNode(hasText(choice) and hasClickAction()).performScrollTo().performClick();capture("account-options")
            ui.onNodeWithText("Euro savings · اليورو · EUR",useUnmergedTree=true).performClick()
            ui.onNodeWithText(amountError).assertDoesNotExist()
            ui.onNode(hasText(if(ar)"الرصيد المسجل: "else"Recorded balance: ",substring=true) and hasText("100 EUR",substring=true)).performScrollTo().assertIsDisplayed();capture("euro-balance")
            val actual=if(ar)"الرصيد الفعلي · سالب للدين"else"Actual signed balance · negative if owed"
            ui.onNodeWithText(actual).performScrollTo().performTouchInput { click() }.performTextReplacement("-12.34")
            captureKeyboard("actual-keyboard")
            ui.onNodeWithText(actual).performImeAction()
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            ui.onNodeWithText(save).performClick()
            ui.waitUntil(10000){!model.busy.value&&ui.onAllNodesWithText(referenceError).fetchSemanticsNodes().isNotEmpty()}
            assertNull(model.message.value);ui.onNodeWithText(referenceError).performScrollTo().assertIsDisplayed();capture("reference-error")
            val reference=if(ar)"مرجع الكشف / السبب"else"Statement reference / reason"
            ui.onNodeWithText(reference).performScrollTo().performTouchInput { click() }.performTextReplacement("Statement كشف Oct 2026")
            ui.onNodeWithText(referenceError).assertDoesNotExist();captureKeyboard("reference-keyboard")
            ui.onNodeWithText(reference).performImeAction()
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            ui.onNodeWithText("Statement كشف Oct 2026").assertExists();ui.onNodeWithText("-12.34").assertExists()
            ui.onNodeWithText(if(ar)"يُسجل فرق ظاهر للمطابقة ولا ينشئ دخلاً أو مصروفاً."else"A visible adjustment balances the difference. It does not create income or spending.").performScrollTo().assertIsDisplayed();capture("draft")
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
            ui.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        }
    }
    @Test fun accountDraftShowsUsefulValidationAndCanBeCancelled()=accountDraftInModes(listOf(false to true,false to false,true to true,true to false))
    @Test fun accountArabicTransitionKeepsActionsAboveKeyboard()=accountDraftInModes(listOf(false to false,true to true))
    @Test fun accountArabicLightDraftRemainsUsable()=accountDraftInModes(listOf(true to false))
    private fun accountDraftInModes(modes:List<Pair<Boolean,Boolean>>)=try {
        account=true
        for((ar,theme)in modes) {
            openInMode(ar,theme);capture("empty")
            val error=if(ar)"استخدم اسماً للحساب من حرف إلى ٨٠ حرفاً."else"Use an account name from 1 to 80 characters."
            ui.onNodeWithText(if(ar)"حفظ"else"Save").performClick()
            try { ui.waitUntil(10000){!model.busy.value&&ui.onAllNodesWithText(error).fetchSemanticsNodes().isNotEmpty()} }
            catch(failure:ComposeTimeoutException){runCatching { capture("name-error-unqualified") }.exceptionOrNull()?.let(failure::addSuppressed);throw failure}
            assertNull("Inline validation must not also enqueue a snackbar",model.message.value)
            ui.onNodeWithText(error).performScrollTo().assertIsDisplayed();capture("name-error")
            ui.onNodeWithText(if(ar)"اسم الحساب"else"Account name").performScrollTo().performClick().performTextReplacement("Daily bank البنك اليومي")
            ui.onNodeWithText(error).assertDoesNotExist()
            val currency=if(ar)"العملة"else"Currency"
            ui.onNode(hasText(currency) and hasClickAction()).performScrollTo().performClick();capture("currency-options")
            for(code in listOf("EGP","EUR","USD"))ui.onNode(hasText(code) and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role,androidx.compose.ui.semantics.Role.RadioButton)).assertIsDisplayed()
            ui.onNodeWithText("EUR",useUnmergedTree=true).performClick()
            val kind=if(ar)"نوع الحساب"else"Account type"
            ui.onNode(hasText(kind) and hasClickAction()).performScrollTo().performClick();capture("type-options")
            val cash=if(ar)"نقدي"else"Cash"
            ui.onNodeWithText(cash,useUnmergedTree=true).performClick()
            val suffix=if(ar)"آخر ٤ أرقام للبطاقة · اختياري"else"Card last 4 digits · optional"
            ui.onNodeWithText(suffix).assertDoesNotExist()
            ui.onNode(hasText(kind) and hasClickAction()).performScrollTo().performClick()
            ui.onNodeWithText(if(ar)"بطاقة ائتمان / التزام"else"Credit card / liability",useUnmergedTree=true).performClick()
            ui.onNodeWithText(suffix).performScrollTo().assertIsDisplayed()
            val opening=if(ar)"الدين الافتتاحي"else"Opening amount owed"
            ui.onNodeWithText(opening).performScrollTo().performTouchInput { click() }.performTextReplacement("12.34")
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.any { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            captureKeyboard("opening-keyboard")
            ui.onNodeWithText(opening).performImeAction()
            ui.waitUntil(10000){instrumentation.uiAutomation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
            ui.onNodeWithText("12.34").assertExists();capture("draft")
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick();assertClosed()
        }
    }catch(failure:Throwable) {
        runCatching {
            File(context.filesDir,"qa-ux01-account-failure-${folder.parentFile!!.name}-${folder.name}.txt").writeText(failure.stackTraceToString())
        }.exceptionOrNull()?.let(failure::addSuppressed)
        throw failure
    }
    @Test fun categoryChoiceFitsAndStillSelects() {
        for(ar in listOf(false,true))for(theme in listOf(true,false)) {
            openInMode(ar,theme)
            val category=if(ar)"الفئة"else"Category"
            val node=ui.onNodeWithText(category,useUnmergedTree=true).performScrollTo().fetchSemanticsNode()
            capture("category-choice")
            val layouts=mutableListOf<TextLayoutResult>()
            check(node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts))
            val text=layouts.single()
            File(context.filesDir,"qa-ux01-choice-${folder.parentFile!!.name}-${folder.name}.txt").appendText("$ar/$theme: size=${text.size},paragraph=${text.multiParagraph.width}/${text.multiParagraph.height},lines=${text.lineCount},widthOverflow=${text.didOverflowWidth},heightOverflow=${text.didOverflowHeight},line=${text.getLineLeft(0)}/${text.getLineTop(0)}/${text.getLineRight(0)}/${text.getLineBottom(0)}\n")
            assertEquals("Short category label must remain a whole word",1,text.lineCount)
            assertFalse(text.didOverflowWidth||text.didOverflowHeight)
            ui.onNode(hasText(category) and hasClickAction()).assertHeightIsAtLeast(48.dp).performClick()
            val transport=transportLabels[if(ar)1 else 0]
            ui.onNodeWithText(transport,useUnmergedTree=true).performClick()
            ui.onNodeWithText(transport).assertIsDisplayed();capture("category-selected")
            ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performClick()
            assertClosed()
        }
    }
}
