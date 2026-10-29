package com.saldovault.app

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.MultiParagraph
import androidx.compose.ui.text.MultiParagraphIntrinsics
import androidx.compose.ui.text.resolveDefaults
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.withTransaction
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.io.FileOutputStream
import java.time.*
import java.util.UUID

/** In-memory dated matrix and actual-wallet navigation; only one reversible owned tag metadata row is written. */
class LedgerViewsPhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var wallet:VaultState
    private lateinit var original:String
    private lateinit var folder:File
    private var scenario:ActivityScenario<out ComponentActivity>?=null
    private var tagPreimage:Pair<String,DocumentRow?>?=null
    private var ownedTagRow:DocumentRow?=null
    private var closed=false
    private val presentationArabic get()=InstrumentationRegistry.getArguments().getString("qaLanguage","en").also { require(it in listOf("en","ar")) }=="ar"
    private val presentationDark get()=InstrumentationRegistry.getArguments().getString("qaTheme","dark").also { require(it in listOf("dark","light")) }=="dark"
    private fun label(en:String,ar:String)=if(presentationArabic)ar else en
    private val searchLabel get()=label("Search entries","البحث في المعاملات")
    private val fromLabel get()=label("From · YYYY-MM-DD","من · سنة-شهر-يوم")
    private val throughLabel get()=label("Through · YYYY-MM-DD","حتى · سنة-شهر-يوم")
    private val accountLabel get()=label("Account","الحساب")
    private val tagLabel get()=label("Tag","الوسم")
    @Before fun guard():Unit=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        wallet=repo.snapshot();val account=wallet.userAccounts().single();assertEquals("Compact bank",account.name);assertEquals("EGP",account.currency);assertEquals("ASSET",account.type);assertFalse(account.archived)
        assertEquals(2,wallet.entries.size);assertEquals(8750L,wallet.balance(account.id));check(wallet.docs("candidate").isEmpty())
        assertEquals(listOf(Posting(account.id,10000,Currency.EGP),Posting("equity:EGP",-10000,Currency.EGP)).sortedBy { it.accountId },wallet.entries.single { it.kind==EntryKind.OPENING }.postings.sortedBy { it.accountId })
        assertEquals(listOf(Posting(account.id,-1250,Currency.EGP),Posting("food:EGP",1250,Currency.EGP,"food:EGP")).sortedBy { it.accountId },wallet.entries.single { it.kind==EntryKind.EXPENSE }.postings.sortedBy { it.accountId })
        check(wallet.setting("appLock","false")=="false"&&wallet.setting("privacyScreen","true")=="false");original=repo.fingerprint()
    }
    private fun begin(name:String,presentation:Boolean=false) {
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,24}").matches(label))
        folder=File(context.filesDir,"qa-ledger-views/$label/$name");check(!folder.exists()&&folder.mkdirs())
        val preimage=JSONObject().put("fingerprint",original).put("scope",if(presentation)"In-memory native presentation only; not persisted financial acceptance"else"Actual two-journal wallet; no financial writes; optional owned tag metadata")
            .put("accounts",JSONArray(wallet.accounts.map { JSONObject().put("id",it.id).put("name",it.name).put("currency",it.currency).put("type",it.type).put("archived",it.archived) }))
            .put("entries",JSONArray(wallet.entries.map(JsonCodec::entry))).put("documents",JSONArray(wallet.documents.map { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt) })).toString(2)
        FileOutputStream(File(folder,"before.json")).use { it.write(preimage.toByteArray(Charsets.UTF_8));it.fd.sync() }
        check(File(folder,"before.json").readText(Charsets.UTF_8)==preimage)
    }
    private fun capture(name:String) {
        val image=ui.stableNativeScreenshot(instrumentation.uiAutomation);try { File(folder,"$name.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
    }
    @After fun close() {
        if(closed)return;closed=true;var failure:Throwable?=null
        fun attempt(block:()->Unit) { try { block() }catch(t:Throwable){if(failure==null)failure=t else failure!!.addSuppressed(t)} }
        attempt { scenario?.close();scenario=null }
        attempt { tagPreimage?.let { (id,row)->runBlocking { repo.db.withTransaction {
            val current=repo.dao.document(id);check(current==ownedTagRow||current==row) { "Refuse to replace an altered fixture row" }
            if(current!=row){if(row==null)repo.dao.deleteDocument(id)else repo.dao.document(row)}
            assertEquals("Restore exact tag payload, timestamp or absence",row,repo.dao.document(id))
        } } } }
        attempt { if(::original.isInitialized){val after=runBlocking { repo.fingerprint() };if(::folder.isInitialized)File(folder,"guard.json").writeText(JSONObject().put("before",original).put("after",after).put("walletUnchanged",original==after).toString(2));assertEquals("Ledger views changed the whole wallet",original,after)} }
        failure?.let { throw it }
    }
    private fun real(name:String):ActivityScenario<MainActivity> {
        begin(name);check(wallet.entries.all { YearMonth.from(it.occurredAt.atZone(wallet.homeZone()))==YearMonth.now(wallet.homeZone()) })
        val actual=ActivityScenario.launch(MainActivity::class.java);scenario=actual;ui.waitUntil(30000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()};ui.onNodeWithTag("nav-home").assertIsSelected();return actual
    }
    private fun period(value:String) {
        ui.onNodeWithTag("records-period-$value").performScrollTo().assertIsDisplayed().performClick()
        // Reveal the horizontal calendar through its vertical parent before scrolling individual days.
        if(value=="calendar")ui.onNode(SemanticsMatcher("Calendar horizontal scroller") {
            it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)!=null
        } and hasAnyDescendant(hasTestTag("records-day-1"))).performScrollTo()
    }
    private fun totals(income:Long,expense:Long,net:Long) { for((i,value)in listOf(income,expense,net).withIndex())ui.onNodeWithTag("records-amount-$i",useUnmergedTree=true).assertTextEquals(money(value,Currency.EGP)) }
    private fun records(vararg ids:String) {
        val actual=ui.onAllNodes(SemanticsMatcher("Entry card"){it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("entry-")==true}).fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag].removePrefix("entry-") }.toSet()
        assertEquals(ids.toSet(),actual)
    }
    @Test fun monthlySearchExcludesUnmatchedExpense() {
        real("monthly-search");period("monthly")
        ui.onNodeWithText(if(wallet.setting("language","en")=="ar")"البحث في المعاملات"else"Search entries").performScrollTo().assertIsDisplayed().performTextReplacement("ux04-unmatched-query")
        File(folder,"observation.json").writeText(JSONObject().put("expectedExpenseMinor",0).put("observedSummary",JSONArray((0..2).map { ui.onNodeWithTag("records-amount-$it",useUnmergedTree=true).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { text->text.text } })).toString(2))
        capture("excluded-search");totals(0,0,0);records()
    }
    @Test fun weeklyHasExactNativeRecordDrill() {
        real("weekly-drill");period("weekly");capture("before-drill")
        val expense=wallet.entries.single { it.kind==EntryKind.EXPENSE };ui.onNodeWithTag("entry-${expense.id}").assertExists().performScrollTo().assertIsDisplayed().performClick()
        ui.onNodeWithTag("detail-amount-${wallet.userAccounts().single().id}").assertTextEquals(money(-1250,Currency.EGP,signed=true));capture("native-detail")
    }
    @Test fun totalKeepsCurrentWealthAndMatchingRecords() {
        real("total-records");period("total");capture("total")
        ui.onNodeWithText(money(8750,Currency.EGP),substring=false).assertExists();records(*wallet.entries.map { it.id }.toTypedArray())
    }
    private fun presentation(name:String="dated-matrix",large:Boolean=false):VaultState {
        begin(name,true);val zone=wallet.homeZone();val month=YearMonth.now(zone)
        val a=Account("view-a",if(large)"Compact family current account حساب الأسرة للمصروفات اليومية والمدخرات المشتركة"else"In-memory bank A",Currency.EGP,AccountType.ASSET)
        val b=Account("view-b",if(large)"Household reserve savings account حساب احتياطي الأسرة للطوارئ والمشتريات المستقبلية"else"In-memory bank B",Currency.EGP,AccountType.ASSET)
        val equity=Account("equity:EGP","Equity",Currency.EGP,AccountType.EQUITY);val food=Account("food:EGP","Food",Currency.EGP,AccountType.EXPENSE);val income=Account("income:EGP","Income",Currency.EGP,AccountType.INCOME)
        fun at(day:Int)=month.atDay(day).atTime(12,0).atZone(zone).toInstant()
        fun payment(id:String,account:Account,minor:Long,day:Int,kind:EntryKind,note:String)=Ledger.payment(id,id,account,if(kind==EntryKind.INCOME)income else food,Money(minor,Currency.EGP),kind,note,at(day))
        val old=payment("old",a,2350,1,EntryKind.EXPENSE,"original-only")
        val entries=if(large)listOf(payment("large-a",a,123456789012345L,10,EntryKind.EXPENSE,"Mixed-language presentation only"),payment("large-b",b,23456789012345L,10,EntryKind.EXPENSE,"Large signed amount presentation only"))else listOf(JournalEntry("opening-a","opening-a",EntryKind.OPENING,at(1),"Opening A",listOf(Posting(a.id,10000,Currency.EGP),Posting(equity.id,-10000,Currency.EGP))),
            JournalEntry("opening-b","opening-b",EntryKind.OPENING,at(1),"Opening B",listOf(Posting(b.id,20000,Currency.EGP),Posting(equity.id,-20000,Currency.EGP))),old,old.reversal("reverse-old",at(1)).copy(id="reverse-old",note="Correction reversal"),
            payment("work",a,1250,10,EntryKind.EXPENSE,"Lunch work"),payment("salary",a,4000,10,EntryKind.INCOME,"Salary work"),payment("holiday",b,3000,20,EntryKind.EXPENSE,"Holiday trip"),payment("refund",b,500,20,EntryKind.REFUND,"Holiday refund"),
            payment("previous",b,700,1,EntryKind.EXPENSE,"Previous month").copy(occurredAt=month.atDay(1).minusDays(1).atTime(12,0).atZone(zone).toInstant()))
        val docs=wallet.documents.filter { it.kind in setOf("category","setting") }+listOf("old" to "work","work" to "work","salary" to "work","holiday" to "holiday","refund" to "holiday").map { (id,tag)->DocumentRow("entrymeta:$id","entrymeta",JSONObject().put("tags",JSONArray(listOf(tag))).toString(),0) }
        val state=VaultState(listOf(a,b,equity,food,income).map { AccountRow(it.id,it.name,it.currency.name,it.type.name) },entries,docs)
        val ar=presentationArabic;val dark=presentationDark
        File(folder,"presentation-mode.json").writeText(JSONObject().put("language",if(ar)"ar"else"en").put("theme",if(dark)"dark"else"light").put("fontScale",context.resources.configuration.fontScale).put("appearanceSettingsMutated",false).toString(2))
        val activity=ActivityScenario.launch(ComponentActivity::class.java);scenario=activity;activity.onActivity { it.setContent { CompositionLocalProvider(LocalArabic provides ar,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) { MaterialTheme(colorScheme=vaultColorScheme(dark),typography=compactTypography(ar)) { Surface(Modifier.fillMaxSize()){Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp)){TransactionPage(state,{},{},{},{})}} } } } };return state
    }
    @Test fun datedPresentationKeepsExactRowsAndReversalSearchAcrossFiveViews() {
        val state=presentation();val month=YearMonth.now(wallet.homeZone());val all=state.entries.filter { it.id!="previous" }.map { it.id }.toTypedArray()
        for(view in listOf("daily","weekly","monthly","total")){period(view);records(*all);totals(4000,3750,250);if(view=="daily")for(day in listOf(1,10,20))ui.onNodeWithTag("records-date-${month.atDay(day)}").assertExists();capture(view)}
        ui.onNodeWithTag("records-current-valuation").assertTextEquals(money(29550,Currency.EGP))
        period("calendar");ui.onNodeWithTag("records-day-10").performScrollTo().assertIsDisplayed().performClick();records("work","salary");totals(4000,1250,2750)
        period("daily");ui.onNodeWithText(searchLabel).performScrollTo().performTextReplacement("original-only");records("old","reverse-old");totals(0,0,0);capture("reversal-search")
        File(folder,"presentation.json").writeText(JSONObject().put("scope","In-memory only; no financial persistence claimed").put("month",month.toString()).put("days",JSONArray(listOf(1,10,20))).put("accounts",2).put("monthlyExpenseMinor",3750).put("currentAllDateWealthMinor",29550).toString(2))
    }
    private fun choose(label:String,value:String) {
        ui.onNode(hasText(label) and hasClickAction()).performScrollTo().assertIsDisplayed().performClick()
        ui.onNode(hasText(value) and hasAnyAncestor(isDialog())).performScrollTo().assertIsDisplayed().performClick()
        ui.waitUntil(10000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
    }
    private fun text(label:String,value:String) { ui.onNodeWithText(label).performScrollTo().assertIsDisplayed().performTextReplacement(value) }
    private fun visibleDateError(name:String) {
        val error=ui.onNode(hasText(label("Use valid dates, with From on or before Through.","استخدم تواريخ صحيحة، بحيث تكون البداية قبل النهاية أو مساوية لها.")) and hasAnyAncestor(hasTestTag("records-through-field")),useUnmergedTree=true)
        val field=ui.onNodeWithText(throughLabel)
        var last="";var stable=0
        try {
            ui.waitUntil(10000){runCatching {
                error.assertIsDisplayed();field.assertIsDisplayed()
                val bounds="${error.fetchSemanticsNode().boundsInRoot}|${field.fetchSemanticsNode().boundsInRoot}"
                stable=if(bounds==last)stable+1 else 0;last=bounds;stable>=2
            }.getOrDefault(false)}
        }finally {
            File(folder,"$name-bounds.json").writeText(JSONObject().put("errorAndFieldBoundsInRoot",last).put("stableSamples",stable).put("testScrollAfterEdit",false).toString(2));capture(name)
        }
    }
    @Test fun combinedPresentationFiltersIntersectAndInvalidDatesReject() {
        presentation("combined-filters");val month=YearMonth.now(wallet.homeZone());ui.onNodeWithTag("records-filters").performScrollTo().performClick()
        text(fromLabel,month.atDay(10).toString());text(throughLabel,month.atDay(20).toString())
        choose(accountLabel,"In-memory bank A · EGP");choose(tagLabel,"work");text(searchLabel,"WORK")
        records("work","salary");totals(4000,1250,2750);capture("account-a-work")
        choose(accountLabel,"In-memory bank B · EGP");records();totals(0,0,0)
        choose(tagLabel,"holiday");text(searchLabel,"");records("holiday","refund");totals(0,2500,-2500);capture("account-b-holiday-refund")
        period("total");records("holiday","refund");totals(0,2500,-2500)
        ui.onNodeWithTag("records-current-valuation").assertTextEquals(money(29550,Currency.EGP))
        ui.onNodeWithText(label("Current net worth · all accounts · all dates · current rates","صافي الثروة الحالي · كل الحسابات · جميع التواريخ · الأسعار الحالية")).assertExists();capture("filtered-flow-global-wealth")
        period("calendar");ui.onNodeWithTag("records-day-1").performScrollTo().performClick();records();totals(0,0,0);ui.onNodeWithTag("records-scope").assertTextContains(label("No dates overlap","لا توجد تواريخ متقاطعة مع هذا العرض"),substring=true)
        ui.onNodeWithText(fromLabel).assertTextContains(month.atDay(10).toString());ui.onNodeWithText(throughLabel).assertTextContains(month.atDay(20).toString());capture("calendar-outside-custom-range")
        period("daily");records("holiday","refund");totals(0,2500,-2500)
        text(fromLabel,"2026-02-30");visibleDateError("invalid-date");ui.onNodeWithTag("records-date-error").assertExists();records();ui.onNodeWithTag("records-amount-1").assertDoesNotExist()
        ui.onNodeWithText(fromLabel).assertTextContains("2026-02-30")
        text(fromLabel,month.atDay(20).toString());text(throughLabel,month.atDay(10).toString());visibleDateError("reversed-date");ui.onNodeWithTag("records-date-error").assertExists();records()
        File(folder,"filter-readback.json").writeText(JSONObject().put("scope","In-memory native UI only").put("accountAExpenseMinor",1250).put("accountBNetExpenseMinor",2500).put("caseFoldedTagSearch",true).put("invalidAndReversedDatesRejected",true).toString(2))
    }
    @Test fun blankDateBoundsFollowMonthAndEmptyPeriodsStayEmpty() {
        presentation("month-bounds");val month=YearMonth.now(wallet.homeZone())
        ui.onNodeWithTag("records-scope").assertTextContains(month.atDay(1).toString(),substring=true).assertTextContains(month.atEndOfMonth().toString(),substring=true)
        ui.onNodeWithContentDescription(label("Next month","الشهر التالي")).performScrollTo().assertIsDisplayed().performClick()
        ui.onNodeWithTag("records-scope").assertTextContains(month.plusMonths(1).atDay(1).toString(),substring=true).assertTextContains(month.plusMonths(1).atEndOfMonth().toString(),substring=true);records();totals(0,0,0);capture("empty-next-month")
        ui.onNodeWithContentDescription(label("Previous month","الشهر السابق")).performScrollTo().assertIsDisplayed().performClick();totals(4000,3750,250)
        ui.onNodeWithTag("records-filters").performScrollTo().performClick();text(fromLabel,month.minusMonths(1).atDay(1).toString());text(throughLabel,month.minusMonths(1).atEndOfMonth().toString())
        ui.onNodeWithTag("records-date-error").assertDoesNotExist();records();totals(0,0,0);capture("valid-disjoint-range")
    }
    @Test fun actualCombinedScopeSurvivesSettingsRecreationAndTabs() {
        var primary:Throwable?=null
        try {
        val actual=real("actual-scope-return");val ar=wallet.setting("language","en")=="ar";fun label(en:String,arabic:String)=if(ar)arabic else en
        val expense=wallet.entries.single { it.kind==EntryKind.EXPENSE };val date=expense.occurredAt.atZone(wallet.homeZone()).toLocalDate();val query=expense.note;check(query.isNotBlank())
        val id="entrymeta:${expense.id}";val before=wallet.documents.singleOrNull { it.id==id };val tag="qa-${UUID.randomUUID()}"
        check(before==null||before.kind=="entrymeta");check(wallet.entries.none { tag in wallet.tags(it.id) })
        val tags=EntryTags.validate(wallet.tags(expense.id)+tag);val payload=before?.let { JSONObject(it.payload) }?:JSONObject().put("entry",expense.id)
        val row=DocumentRow(id,"entrymeta",payload.put("tags",JSONArray(tags)).toString(),System.currentTimeMillis())
        val ownership=JSONObject().put("id",id).put("tag",tag).put("before",before?.let { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt) }?:JSONObject.NULL)
            .put("ownedPayload",row.payload).put("ownedUpdatedAt",row.updatedAt).toString(2)
        FileOutputStream(File(folder,"tag-preimage.json")).use { it.write(ownership.toByteArray(Charsets.UTF_8));it.fd.sync() }
        check(File(folder,"tag-preimage.json").readText(Charsets.UTF_8)==ownership)
        tagPreimage=id to before;ownedTagRow=row
        runBlocking { repo.db.withTransaction { assertEquals(original,repo.fingerprint());assertEquals(before,repo.dao.document(id));repo.dao.document(row) } }
        val tagged=runBlocking { repo.snapshot() };assertEquals(wallet.accounts,tagged.accounts);assertEquals(wallet.entries,tagged.entries)
        assertEquals(wallet.documents.filter { it.id!=id }.sortedBy { it.id },tagged.documents.filter { it.id!=id }.sortedBy { it.id })
        val search=label("Search entries","البحث في المعاملات");val from=label("From · YYYY-MM-DD","من · سنة-شهر-يوم");val through=label("Through · YYYY-MM-DD","حتى · سنة-شهر-يوم")
        period("calendar")
        val calendarDay=ui.onNodeWithTag("records-day-${date.dayOfMonth}")
        calendarDay.performScrollTo();ui.waitForIdle()
        fun observeCalendarDay(stage:String) {
            val node=calendarDay.fetchSemanticsNode();val point=node.positionOnScreen
            var viewport=android.graphics.RectF();var focused=false
            scenario!!.onActivity { activity->
                val bounds=activity.windowManager.currentWindowMetrics.bounds
                val insets=activity.window.decorView.rootWindowInsets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
                viewport=android.graphics.RectF((bounds.left+insets.left).toFloat(),(bounds.top+insets.top).toFloat(),(bounds.right-insets.right).toFloat(),(bounds.bottom-insets.bottom).toFloat());focused=activity.hasWindowFocus()
            }
            val visual=android.graphics.RectF(point.x,point.y,point.x+node.size.width,point.y+node.size.height)
            File(folder,"calendar-day-$stage.json").writeText(JSONObject().put("stage",stage).put("day",date.dayOfMonth).put("selected",node.config.getOrNull(SemanticsProperties.Selected)).put("positionOnScreen",visual.toShortString()).put("systemBarExcludedViewport",viewport.toShortString()).put("insideViewport",viewport.contains(visual)).put("activityFocused",focused).put("boundsInRoot",node.boundsInRoot.toString()).put("touchBoundsInRoot",node.touchBoundsInRoot.toString()).put("fontScale",context.resources.configuration.fontScale).toString(2),Charsets.UTF_8)
            capture("calendar-day-$stage")
        }
        observeCalendarDay("before-inapp-pointer")
        calendarDay.assertIsDisplayed().performClick();ui.waitForIdle()
        observeCalendarDay("after-inapp-pointer");calendarDay.assertIsSelected()
        ui.onNodeWithTag("records-filters").performScrollTo().performClick();text(from,date.toString());text(through,date.toString());choose(label("Account","الحساب"),"Compact bank · EGP");choose(label("Tag","الوسم"),tag);text(search,query);ui.onNodeWithText(search).performImeAction()
        fun retained() {
            ui.waitUntil(30000){ui.onAllNodesWithTag("records-filters").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithTag("records-period-calendar").assertIsSelected();ui.onNodeWithTag("records-day-${date.dayOfMonth}").assertIsSelected()
            ui.onNodeWithText(search).assertTextContains(query);ui.onNodeWithText(from).assertTextContains(date.toString());ui.onNodeWithText(through).assertTextContains(date.toString())
            ui.onNode(hasText(label("Account","الحساب")) and hasClickAction()).assertTextContains("Compact bank · EGP")
            ui.onNode(hasText(label("Tag","الوسم")) and hasClickAction()).assertTextContains(tag)
            ui.onNodeWithTag("records-filters").assertTextContains(label("Hide filters","إخفاء الفلاتر"));records(expense.id);totals(0,1250,-1250)
        }
        retained();ui.onNodeWithContentDescription(label("Settings","الإعدادات")).performClick();actual.recreate()
        ui.waitUntil(30000){ui.onAllNodesWithText(label("Appearance","المظهر")).fetchSemanticsNodes().isNotEmpty()}
        instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);retained()
        for(tab in listOf("stats","accounts","more")){ui.onNodeWithTag("nav-$tab").performClick().assertIsSelected();ui.onNodeWithTag("nav-home").performClick();retained()}
        capture("scope-retained");File(folder,"scope-readback.json").writeText(JSONObject().put("scope","Actual two-journal wallet; one reversible owned metadata row; no financial writes").put("expectedEntryId",expense.id).put("expenseMinor",1250).put("settingsRecreationAndTabsRetainScope",true).put("nonblankTag",tag).toString(2))
        }catch(t:Throwable){primary=t;throw t}finally { try { close() }catch(cleanup:Throwable){if(primary==null)throw cleanup else primary!!.addSuppressed(cleanup)} }
    }

    @Test fun mixedAccountLabelsAndLargeSignedAmountsRemainWhole() {
        val state=presentation("mixed-large",large=true);val observations=JSONArray()
        fun wholeText(node:SemanticsNodeInteraction,expected:String,name:String,mustWrap:Boolean=false) {
            node.performScrollTo().assertIsDisplayed();ui.waitForIdle()
            val layouts=mutableListOf<TextLayoutResult>();node.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
            val raw=layouts.single();val input=raw.layoutInput
            // String semantics uses parent width; paint resolves defaults and clamps ceil(intrinsic width).
            check(input.softWrap) { "This paint-layout oracle supports only soft-wrapped String Text" }
            val intrinsics=MultiParagraphIntrinsics(input.text,resolveDefaults(input.style,input.layoutDirection),input.placeholders,input.density,input.fontFamilyResolver)
            val paintWidth=kotlin.math.ceil(intrinsics.maxIntrinsicWidth.toDouble()).toInt().coerceIn(input.constraints.minWidth,input.constraints.maxWidth)
            check(raw.size.width==paintWidth) { "Paint width differs from pinned Compose finalMaxWidth: measured=${raw.size.width}, expected=$paintWidth" }
            val paintConstraints=input.constraints.copy(minWidth=0,maxWidth=paintWidth)
            val layout=TextLayoutResult(input,MultiParagraph(intrinsics,paintConstraints,input.maxLines,input.overflow),raw.size)
            val semantic=node.fetchSemanticsNode();val bounds=semantic.boundsInRoot;val position=semantic.positionOnScreen
            val visual=android.graphics.RectF(position.x,position.y,position.x+semantic.size.width,position.y+semantic.size.height)
            var viewport=android.graphics.RectF()
            scenario!!.onActivity { activity->
                val window=activity.windowManager.currentWindowMetrics.bounds
                val insets=activity.window.decorView.rootWindowInsets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
                viewport=android.graphics.RectF((window.left+insets.left).toFloat(),(window.top+insets.top).toFloat(),(window.right-insets.right).toFloat(),(window.bottom-insets.bottom).toFloat())
            }
            val insideSystemBars=viewport.contains(visual)
            val full=layout.layoutInput.text.text==expected&&!layout.didOverflowHeight&&!layout.didOverflowWidth&&layout.lineCount>0&&
                layout.getLineEnd(layout.lineCount-1,visibleEnd=true)==expected.length&&bounds.width+0.5f>=layout.size.width&&bounds.height+0.5f>=layout.size.height&&
                (0 until layout.lineCount).all { !layout.isLineEllipsized(it)&&layout.getLineLeft(it)>=-0.5f&&layout.getLineRight(it)<=layout.size.width+0.5f&&layout.getLineBottom(it)<=layout.size.height+0.5f }&&insideSystemBars
            val lines=JSONArray((0 until layout.lineCount).map { line->JSONObject().put("index",line).put("start",layout.getLineStart(line))
                .put("visibleEnd",layout.getLineEnd(line,visibleEnd=true)).put("logicalEnd",layout.getLineEnd(line,visibleEnd=false))
                .put("left",layout.getLineLeft(line)).put("right",layout.getLineRight(line)).put("top",layout.getLineTop(line)).put("bottom",layout.getLineBottom(line))
                .put("ellipsized",layout.isLineEllipsized(line)).put("leftFits",layout.getLineLeft(line)>=-0.5f).put("rightFits",layout.getLineRight(line)<=layout.size.width+0.5f).put("bottomFits",layout.getLineBottom(line)<=layout.size.height+0.5f) })
            observations.put(JSONObject().put("case",name).put("expected",expected).put("actual",layout.layoutInput.text.text).put("lines",layout.lineCount).put("size",layout.size.toString()).put("boundsInRoot",bounds.toString()).put("whole",full)
                .put("expectedLength",expected.length).put("actualLength",layout.layoutInput.text.length).put("textExact",layout.layoutInput.text.text==expected)
                .put("didOverflowHeight",layout.didOverflowHeight).put("didOverflowWidth",layout.didOverflowWidth).put("hasVisualOverflow",layout.hasVisualOverflow)
                .put("lastVisibleEndMatchesLength",layout.lineCount>0&&layout.getLineEnd(layout.lineCount-1,visibleEnd=true)==expected.length)
                .put("boundsWidth",bounds.width).put("boundsHeight",bounds.height).put("layoutWidth",layout.size.width).put("layoutHeight",layout.size.height)
                .put("boundsWidthFits",bounds.width+0.5f>=layout.size.width).put("boundsHeightFits",bounds.height+0.5f>=layout.size.height)
                .put("visualBoundsOnScreen",visual.toShortString()).put("systemBarsExcludedViewport",viewport.toShortString()).put("insideSystemBars",insideSystemBars)
                .put("expectedCodePoints",JSONArray(expected.codePoints().toArray().toList())).put("lineGeometry",lines))
            observations.getJSONObject(observations.length()-1)
                .put("rawDidOverflowWidth",raw.didOverflowWidth).put("rawDidOverflowHeight",raw.didOverflowHeight)
                .put("rawMultiParagraphWidth",raw.multiParagraph.width).put("rawMultiParagraphHeight",raw.multiParagraph.height)
                .put("resolvedMultiParagraphWidth",layout.multiParagraph.width).put("resolvedMultiParagraphHeight",layout.multiParagraph.height)
                .put("inputConstraints",input.constraints.toString()).put("inputLayoutDirection",input.layoutDirection.toString())
                .put("inputSoftWrap",input.softWrap).put("paintConstraints",paintConstraints.toString()).put("paintWidth",paintWidth).put("resolvedMaxIntrinsicWidth",intrinsics.maxIntrinsicWidth)
                .put("inputTextDirection",input.style.textDirection.toString()).put("resolvedTextDirection",resolveDefaults(input.style,input.layoutDirection).textDirection.toString())
                .put("rawLineGeometry",JSONArray((0 until raw.lineCount).map { line->JSONObject().put("index",line).put("visibleEnd",raw.getLineEnd(line,visibleEnd=true)).put("logicalEnd",raw.getLineEnd(line,visibleEnd=false)).put("left",raw.getLineLeft(line)).put("right",raw.getLineRight(line)).put("bottom",raw.getLineBottom(line)).put("ellipsized",raw.isLineEllipsized(line)) }))
            File(folder,"text-layout.json").writeText(JSONObject().put("scope","In-memory native presentation only; no postings persisted").put("observations",observations).toString(2));capture(name)
            assertTrue("Clipped or incomplete text: $name",full);if(mustWrap)assertTrue("Long mixed label must wrap: $name",layout.lineCount>1)
        }
        for(view in listOf("daily","weekly","monthly","total","calendar")) {
            period(view);if(view=="calendar")ui.onNodeWithTag("records-day-10").performScrollTo().performClick()
            records("large-a","large-b");totals(0,146913578024690L,-146913578024690L)
            wholeText(ui.onNodeWithTag("records-amount-2",useUnmergedTree=true),money(-146913578024690L,Currency.EGP),"$view-negative-net")
        }
        for((id,minor)in listOf("large-a" to 123456789012345L,"large-b" to 23456789012345L)) {
            val account=state.accounts.single { it.id==if(id=="large-a")"view-a"else"view-b" }
            val within=hasAnyAncestor(hasTestTag("entry-$id"))
            wholeText(ui.onNode(hasText(account.name) and within,useUnmergedTree=true),account.name,"$id-account",mustWrap=true)
            val amount=money(-minor,Currency.EGP,signed=true)
            wholeText(ui.onNode(hasText(amount) and within,useUnmergedTree=true),amount,"$id-signed-amount")
        }
    }
}
