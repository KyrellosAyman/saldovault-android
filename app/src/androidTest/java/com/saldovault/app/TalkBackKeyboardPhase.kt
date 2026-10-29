package com.saldovault.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.withTransaction
import com.saldovault.app.data.fingerprint
import kotlinx.coroutines.runBlocking
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import com.saldovault.app.data.*
import com.saldovault.core.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Explicit emulator phase with installed TalkBack enabled; no Compose automation suppresses it. */
@RunWith(AndroidJUnit4::class)
class TalkBackKeyboardPhase {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var automation:UiAutomation
    private val runId=InstrumentationRegistry.getArguments().getString("qaRunId")?:java.util.UUID.randomUUID().toString()
    private var keySequence=0
    private fun waitFor(message:String,timeoutMs:Long=30000,condition:()->Boolean) {
        val deadline=SystemClock.uptimeMillis()+timeoutMs
        while(SystemClock.uptimeMillis()<deadline){if(condition())return;SystemClock.sleep(100)}
        val nodes=org.json.JSONArray()
        fun record(node:AccessibilityNodeInfo?) {
            if(node==null)return
            nodes.put(org.json.JSONObject().put("package",node.packageName).put("text",node.text).put("description",node.contentDescription).put("hint",node.hintText).put("editable",node.isEditable).put("windowId",node.windowId).put("clickable",node.isClickable).put("checkable",node.isCheckable).put("visible",node.isVisibleToUser).put("focused",node.isAccessibilityFocused).put("stateDescription",node.stateDescription).put("heading",node.isHeading).put("role",node.className).put("inputFocused",node.isFocused).put("native",node.toString()).put("paneTitle",node.paneTitle))
            for(i in 0 until node.childCount)record(node.getChild(i))
        }
        record(automation.rootInActiveWindow)
        java.io.File(context.filesDir,"qa03-$runId-failure.json").writeText(nodes.toString(2))
        fail("$message; active package=${automation.rootInActiveWindow?.packageName}")
    }
    private fun find(node:AccessibilityNodeInfo?,predicate:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo? {
        if(node==null||!node.refresh())return null
        if(predicate(node))return node
        for(i in 0 until node.childCount)find(node.getChild(i),predicate)?.let { return it }
        return null
    }
    private fun focus()=automation.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)?.takeIf { it.refresh()&&it.isAccessibilityFocused }
    private fun content(node:AccessibilityNodeInfo?):String {
        if(node==null)return ""
        return listOfNotNull(node.text?.toString(),node.contentDescription?.toString()).joinToString("\n")+"\n"+(0 until node.childCount).joinToString("\n"){content(node.getChild(it))}
    }
    private fun namedSwitch(node:AccessibilityNodeInfo?,label:String)=node?.let { it.isCheckable&&find(it){child->child.text?.contains(label)==true}!=null }==true
    private fun alt(key:Int,control:Boolean=false) {
        val sequence=++keySequence
        val request=org.json.JSONObject().put("runId",runId).put("sequence",sequence).put("key",key).put("control",control)
        java.io.File(context.filesDir,"qa03-key-request.json").writeText(request.toString())
        // Android's UiAutomation key injection bypasses TalkBack's input filter; the host uses evdev.
        waitFor("Host keyboard acknowledgement missing: $sequence",45000) {
            runCatching {
                val ack=org.json.JSONObject(java.io.File(context.filesDir,"qa03-key-ack.json").readText())
                ack.getString("runId")==runId&&ack.getInt("sequence")==sequence&&ack.getInt("key")==key
            }.getOrDefault(false)
        }
    }
    private fun dismissSuiteNotificationPrompt() {
        waitFor("Accessibility window unavailable") { automation.rootInActiveWindow!=null }
        val root=automation.rootInActiveWindow
        if(find(root){it.viewIdResourceName?.endsWith("/permission_message")==true}?.text?.contains("Android Accessibility Suite")==true) {
            val deny=find(root){it.viewIdResourceName?.endsWith("/permission_deny_button")==true||it.viewIdResourceName?.endsWith("/permission_deny_and_dont_ask_again_button")==true}
            assertNotNull("Accessibility Suite notification refusal unavailable",deny)
            assertTrue(deny!!.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            waitFor("Accessibility Suite notification prompt remained") { find(automation.rootInActiveWindow){it.viewIdResourceName?.endsWith("/permission_message")==true}?.text?.contains("Android Accessibility Suite")!=true }
        }
    }
    @Test fun allMainPagesHaveNamedKeyboardRoutesInFourModes()=auditMainPages(false)
    @Test fun moreBackRestoresReaderFocusInFourModes()=auditMainPages(true)
    @Test fun ratesBodyAndBackUseActualReaderInFourModes()=auditMainPages(false,ratesOnly=true)
    @Test fun statisticsBodyAndFiltersUseActualReaderInFourModes()=auditMainPages(false,statisticsOnly=true)
    @Test fun nestedDialogReaderFocusReturnsInFourModes()=auditMainPages(false,true)
    @Test fun secondaryDialogReaderFocusReturnsInFourModes()=auditMainPages(false,true,true)
    private fun auditMainPages(focusOnly:Boolean,dialogsOnly:Boolean=false,secondaryDialogs:Boolean=false,ratesOnly:Boolean=false,statisticsOnly:Boolean=false) {
        check(Build.HARDWARE in listOf("ranchu", "goldfish"))
        check(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0)
        automation = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        waitFor("Enable installed TalkBack") {
            context.getSystemService(AccessibilityManager::class.java)
                .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN)
                .any { it.id.startsWith("com.google.android.marvin.talkback/") }
        }
        dismissSuiteNotificationPrompt()
        runBlocking {
            kotlinx.coroutines.withTimeout(20000) { (context.applicationContext as VaultApp).scope.coroutineContext[kotlinx.coroutines.Job]!!.children.toList().forEach { it.join() } }
            repo.seed()
        }
        val before = runBlocking { repo.fingerprint() }
        val ledger=runBlocking { repo.snapshot() }
        check(ledger.userAccounts().map { it.id }.toSet()==setOf("survey-egp","survey-eur"))
        check(ledger.entries.map { it.idempotencyKey }.toSet()==setOf("opening:survey-egp","opening:survey-eur","survey-lunch-v1"))
        check(ledger.balance("survey-egp")==96500L&&ledger.balance("survey-eur")==10000L)
        val keys = listOf("language", "theme", "privacyScreen", "appLock")
        val settings = runBlocking { keys.associateWith { repo.dao.document("setting:$it") } }
        val budgetId=if(secondaryDialogs)"a11y-reader-budget:$runId" else null
        if(budgetId!=null)check(runBlocking { repo.dao.document(budgetId) }==null&&ledger.docs("budgets").isEmpty())
        var createdBudget=false
        val fxId=if(ratesOnly)"a11y-reader-fx:$runId"else null
        if(fxId!=null)check(runBlocking { repo.dao.document(fxId) }==null)
        val preimage=JSONObject().put("fingerprint",before)
            .put("ownedBudgetId",budgetId)
            .put("accounts",org.json.JSONArray(ledger.accounts.sortedBy { it.id }.map { a->JSONObject()
                .put("id",a.id).put("name",a.name).put("currency",a.currency).put("type",a.type).put("archived",a.archived) }))
            .put("entries",org.json.JSONArray(ledger.entries.sortedBy { it.id }.map { JsonCodec.entry(it) }))
            .put("rows",org.json.JSONArray(keys.map { key->
            val row=settings[key]
            JSONObject().put("key",key).put("row",if(row==null)JSONObject.NULL else JSONObject()
                .put("id",row.id).put("kind",row.kind).put("payload",row.payload).put("updatedAt",row.updatedAt))
        }))
        java.io.File(context.filesDir,"qa03-$runId-preimage.json").writeText(preimage.toString(2))
        val results = org.json.JSONArray()
        val nativeEvents=mutableListOf<JSONObject>()
        val searchDirections=org.json.JSONArray()
        var droppedEvents=0
        var scenario: ActivityScenario<MainActivity>? = null
        fun named(node: AccessibilityNodeInfo?, label: String) = find(node) {
            it.text?.toString() == label || it.contentDescription?.toString() == label || it.hintText?.toString()==label
        } != null
        fun menuNamed(node: AccessibilityNodeInfo?,label:String)=find(node){it.text?.toString()==label}!=null
        fun advance(key:Int) {
            val previous=focus()
            automation.executeAndWaitForEvent({alt(key)}, {
                it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&
                    it.packageName?.toString()==context.packageName&&
                    it.source?.let { source->source!=previous&&source==focus() }==true
            },5000)
        }
        fun keyboardTo(label: String,textOnly:Boolean=false) {
            fun target()=focus()?.let { it.isClickable && if(textOnly)menuNamed(it,label)else named(it,label) }==true
            alt(KeyEvent.KEYCODE_DPAD_LEFT, control = true)
            waitFor("Reader initial focus missing") { focus() != null }
            var moves = 0
            var backwards=false
            while (!target() && moves++ < 100) {
                val node=focus()
                val window=automation.rootInActiveWindow?.window?.title?.toString()
                // Jump-first preserves a scrolled viewport; walk back from its last navigation item.
                if(!backwards&&node?.isVisibleToUser==true&&((window in listOf("More","المزيد")&&node.isSelected)||
                    (statisticsOnly&&window in listOf("Statistics","الإحصائيات")))&&
                    (named(node,"More")||named(node,"المزيد"))) {
                    backwards=true
                    searchDirections.put(JSONObject().put("target",label).put("window",window)
                        .put("direction","previous").put("afterSequence",keySequence).put("from",node.toString()))
                }
                advance(if(backwards)KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)
            }
            check(target()) { "Keyboard did not reach $label" }
        }
        fun click(label: String,textOnly:Boolean=false) { keyboardTo(label,textOnly); alt(KeyEvent.KEYCODE_ENTER) }
        fun readPage(page:String,more:String):org.json.JSONArray {
            alt(KeyEvent.KEYCODE_DPAD_LEFT,control=true)
            automation.waitForIdle(100,5000)
            waitFor("Reader focus unavailable on $page") { focus()?.isVisibleToUser==true }
            val trace=org.json.JSONArray()
            repeat(160) {
                val node=checkNotNull(focus())
                check(node.packageName?.toString()==context.packageName) { "Reader left app on $page" }
                val bounds=android.graphics.Rect();node.getBoundsInScreen(bounds)
                if(node.isClickable)check(find(node){
                    (it.text?.toString().orEmpty()+it.contentDescription?.toString().orEmpty()+it.hintText?.toString().orEmpty()).any(Char::isLetterOrDigit)
                }!=null) { "Unnamed reader action on $page: $node" }
                trace.put(JSONObject().put("text",node.text).put("description",node.contentDescription).put("hint",node.hintText)
                    .put("content",content(node))
                    .put("class",node.className).put("role",androidx.core.view.accessibility.AccessibilityNodeInfoCompat.wrap(node).roleDescription)
                    .put("heading",node.isHeading).put("enabled",node.isEnabled).put("checkable",node.isCheckable)
                    .put("checked",node.isChecked).put("selected",node.isSelected).put("state",node.stateDescription)
                    .put("error",node.error).put("bounds",bounds.flattenToString()).put("native",node.toString()))
                if(!node.isHeading&&named(node,more)) {
                    check(trace.length()>3) { "Reader skipped the page body: $page" }
                    return trace
                }
                advance(KeyEvent.KEYCODE_DPAD_RIGHT)
            }
            error("Reader did not traverse $page to its final navigation tab")
        }
        try {
            if(fxId!=null)runBlocking {
                val now=java.time.Instant.now()
                val quote=FxSnapshot(fxId,"Accessibility integration fixture",now,now,null,mapOf(
                    Currency.USD to java.math.BigDecimal.ONE,Currency.EGP to java.math.BigDecimal("50"),Currency.EUR to java.math.BigDecimal("0.92")))
                repo.dao.document(com.saldovault.app.data.DocumentRow(fxId,"fx",JsonCodec.fx(quote).toString()))
            }
            if(budgetId!=null)runBlocking {
                com.saldovault.app.integration.SavingsPlans(repo).budget(budgetId,"Accessibility reader budget",Money(100000,Currency.EGP),"survey-egp","food")
                createdBudget=true
            }
            automation.serviceInfo=automation.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
            automation.setOnAccessibilityEventListener { event->
                if(event.packageName?.toString()==context.packageName&&event.eventType in listOf(
                    AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)) {
                    val source=event.source
                    synchronized(nativeEvents) {
                        if(nativeEvents.size<5000)nativeEvents.add(JSONObject().put("time",event.eventTime)
                            .put("type",event.eventType).put("contentChanges",event.contentChangeTypes)
                            .put("windowId",event.windowId).put("text",event.text.toString())
                            .put("windowTitle",source?.window?.title).put("paneTitle",source?.paneTitle)
                            .put("source",source?.toString()))else droppedEvents++
                    }
                }
            }
            runBlocking { repo.setting("privacyScreen", "false"); repo.setting("appLock", "false") }
            scenario = ActivityScenario.launch(MainActivity::class.java)
            waitFor("Main app window missing") { automation.rootInActiveWindow?.packageName?.toString() == context.packageName }
            for (ar in listOf(false, true)) for (theme in listOf("dark", "light")) {
                runBlocking { repo.setting("language", if (ar) "ar" else "en"); repo.setting("theme", theme) }
                waitFor("Requested reader mode not observed") {
                    var ready=false
                    checkNotNull(scenario).onActivity {
                        val state=androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java].state.value
                        ready=state?.setting("language","en")==if(ar)"ar"else"en"
                        ready=ready&&state?.setting("theme","dark")==theme
                    }
                    ready
                }
                val more = if (ar) "المزيد" else "More"
                waitFor("Localized navigation missing") { named(automation.rootInActiveWindow, more) }
                val pages = org.json.JSONArray()
                waitFor("More setup state unavailable") {
                    if(automation.rootInActiveWindow?.window?.title?.toString()==more)true
                    else { find(automation.rootInActiveWindow){it.isClickable&&named(it,more)}?.performAction(AccessibilityNodeInfo.ACTION_CLICK);false }
                }
                for ((en, arabic) in listOf("Voice diary" to "اليومية الصوتية", "Review inbox" to "مراجعة المعاملات",
                    "Read-only bank messages" to "رسائل البنك للقراءة فقط", "Recurring expenses" to "المصروفات المتكررة",
                    "Categories & icons" to "الفئات والأيقونات", "Budgets" to "الميزانيات", "Savings goals" to "أهداف الادخار",
                    "Currencies & rates" to "العملات وأسعار الصرف", "Backup & restore" to "النسخ والاستعادة",
                    "Corrections & history" to "التصحيح والتاريخ", "Settings" to "الإعدادات").filter { !statisticsOnly&&!dialogsOnly&&(!focusOnly||it.first in listOf("Voice diary","Settings"))&&(!ratesOnly||it.first=="Currencies & rates") }) {
                    val label = if (ar) arabic else en
                    keyboardTo(label,textOnly=true)
                    val opener=focus()?.toString()
                    alt(KeyEvent.KEYCODE_ENTER)
                    val back = if (ar) "رجوع" else "Back"
                    waitFor("Page did not open: $label") { named(automation.rootInActiveWindow, back) }
                    val nodes = org.json.JSONArray()
                    fun record(node: AccessibilityNodeInfo?) {
                        if (node == null) return
                        if (node.isVisibleToUser) {
                            val bounds = android.graphics.Rect(); node.getBoundsInScreen(bounds)
                            nodes.put(JSONObject().put("text", node.text).put("description", node.contentDescription).put("hint",node.hintText)
                                .put("role", node.className).put("heading", node.isHeading).put("clickable", node.isClickable)
                                .put("enabled", node.isEnabled).put("checked", node.isChecked).put("selected", node.isSelected)
                                .put("bounds", bounds.flattenToString()))
                            if (node.isClickable) check(find(node) {
                                (it.text?.toString().orEmpty() + it.contentDescription?.toString().orEmpty()+it.hintText?.toString().orEmpty()).any(Char::isLetterOrDigit)
                            } != null) { "Unnamed action on $label: $node" }
                        }
                        for (i in 0 until node.childCount) record(node.getChild(i))
                    }
                    record(automation.rootInActiveWindow)
                    pages.put(JSONObject().put("page", en).put("opener",opener).put("nodes", nodes))
                    if(!focusOnly)pages.getJSONObject(pages.length()-1).put("readerTrace",readPage(en,more))
                    java.io.File(context.filesDir, "qa03-$runId-focus.json").writeText(pages.toString(2))
                    click(back)
                    waitFor("Back did not return to More") { automation.rootInActiveWindow?.window?.title?.toString()==more }
                    waitFor("TalkBack did not return focus to $label") { menuNamed(focus(), label) }
                    val restored = menuNamed(focus(), label)
                    pages.getJSONObject(pages.length() - 1).put("focusReturnedToOpener", restored).put("returnFocus", focus()?.toString())
                    java.io.File(context.filesDir, "qa03-$runId-focus.json").writeText(pages.toString(2))
                    check(restored) { "TalkBack did not return focus to $label" }
                    val imageName="qa03-$runId-focus-${if(ar)"ar"else"en"}-$theme-${en.lowercase().replace(Regex("[^a-z0-9]+"),"-")}.png"
                    val image=checkNotNull(automation.takeScreenshot()) { "Native focus screenshot unavailable" }
                    try { java.io.File(context.filesDir,imageName).outputStream().use {
                        check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it))
                    } }finally { image.recycle() }
                    pages.getJSONObject(pages.length()-1).put("focusImage",imageName)
                    java.io.File(context.filesDir,"qa03-$runId-focus.json").writeText(pages.toString(2))
                }
                val primaryPages=org.json.JSONArray()
                if(!focusOnly&&!dialogsOnly&&!ratesOnly)for (pair in listOf("Records" to "السجل", "Statistics" to "الإحصائيات", "Accounts" to "الحسابات", "More" to "المزيد").filter { !statisticsOnly||it.first=="Statistics" }) {
                    val label=if(ar)pair.second else pair.first
                    if(statisticsOnly)check(find(automation.rootInActiveWindow){it.isClickable&&named(it,label)}?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true)
                    else click(label)
                    waitFor("Selected tab state missing: $label") { find(automation.rootInActiveWindow){it.isSelected&&named(it,label)}!=null }
                    val selected=checkNotNull(find(automation.rootInActiveWindow){it.isSelected&&named(it,label)}).toString()
                    primaryPages.put(JSONObject().put("page",pair.first).put("selectedTabObserved",true)
                        .put("selectionNode",selected).put("readerTrace",readPage(pair.first,more)))
                    if(statisticsOnly) {
                        primaryPages.getJSONObject(primaryPages.length()-1).put("pagePreparation","native selection; reader traversal and filter activation use hardware shortcuts")
                        java.io.File(context.filesDir,"qa03-$runId-statistics.json").writeText(primaryPages.toString(2))
                        val filters=if(ar)"الفلاتر"else"Filters"
                        click(filters)
                        waitFor("Reader did not expand Statistics filters") { find(automation.rootInActiveWindow){it.stateDescription?.toString()==if(ar)"موسعة"else"Expanded"}!=null }
                        keyboardTo(if(ar)"من · سنة-شهر-يوم"else"From · YYYY-MM-DD")
                        click(if(ar)"إخفاء الفلاتر"else"Hide filters")
                        waitFor("Reader did not collapse Statistics filters") { find(automation.rootInActiveWindow){it.stateDescription?.toString()==if(ar)"مطوية"else"Collapsed"}!=null }
                        primaryPages.getJSONObject(primaryPages.length()-1).put("filterKeyboardRoundtrip",true)
                    }
                }
                val dialogs=org.json.JSONArray()
                if(!focusOnly&&!secondaryDialogs&&!ratesOnly&&!statisticsOnly) {
                    click(if(ar)"الحسابات"else"Accounts")
                    val add=if(ar)"إضافة حساب"else"Add account"
                    click(add)
                    waitFor("Account editor heading missing") { find(automation.rootInActiveWindow){
                        it.isHeading&&it.text?.toString()==if(ar)"حساب جديد"else"New account"
                    }!=null }
                    val editorWindow=checkNotNull(automation.rootInActiveWindow).windowId
                    val currency=if(ar)"العملة"else"Currency"
                    keyboardTo(currency)
                    val anchorBefore=checkNotNull(focus())
                    check(anchorBefore.contentDescription?.toString()==currency&&anchorBefore.stateDescription?.toString()=="EGP") {
                        "Currency anchor did not expose its stable label and current state: $anchorBefore"
                    }
                    val choiceBefore=anchorBefore.toString()
                    alt(KeyEvent.KEYCODE_ENTER)
                    waitFor("Currency selection role/state missing") { find(automation.rootInActiveWindow){
                        it.isCheckable&&it.isChecked&&named(it,"EGP")
                    }!=null }
                    click("EUR")
                    waitFor("Nested currency choice did not restore its opener") {
                        automation.rootInActiveWindow?.windowId==editorWindow&&focus()?.contentDescription?.toString()==currency&&focus()?.stateDescription?.toString()=="EUR"
                    }
                    val choiceReturn=focus()?.toString()
                    click(if(ar)"إلغاء"else"Cancel")
                    waitFor("Editor cancellation did not restore Add account") { named(focus(),add) }
                    dialogs.put(JSONObject().put("editor","Account").put("selectedRadioRoleAndState",true)
                        .put("stableLabel",currency).put("stateBefore","EGP").put("stateAfter","EUR").put("anchorBefore",choiceBefore)
                        .put("currencyChangedInDraftTo","EUR").put("nestedFocusReturned",true).put("nestedReturn",choiceReturn)
                        .put("cancelFocusReturned",true).put("cancelReturn",focus()?.toString()))
                }
                val secondary=org.json.JSONArray()
                if(secondaryDialogs) {
                    val back=if(ar)"رجوع"else"Back"
                    val close=if(ar)"إغلاق"else"Close"
                    click(if(ar)"الميزانيات"else"Budgets")
                    val history=if(ar)"تاريخ الميزانية والرسم"else"Budget history & graph"
                    click(history)
                    waitFor("Budget detail heading missing") { find(automation.rootInActiveWindow){it.isHeading&&it.text?.toString()=="Accessibility reader budget"}!=null }
                    val budgetWindow=checkNotNull(automation.rootInActiveWindow).windowId
                    val month=if(ar)"الشهر"else"Month"
                    click(month)
                    val currentMonth=java.time.YearMonth.now(ledger.homeZone()).toString()
                    waitFor("Current budget month lacks checked radio state") { find(automation.rootInActiveWindow){it.isCheckable&&it.isChecked&&named(it,currentMonth)}!=null }
                    click(close)
                    waitFor("Month dismissal did not restore the budget opener") {
                        automation.rootInActiveWindow?.windowId==budgetWindow&&focus()?.contentDescription?.toString()==month&&focus()?.stateDescription?.toString()==currentMonth
                    }
                    val monthReturn=focus()?.toString()
                    click(if(ar)"تم"else"Done")
                    waitFor("Budget dismissal did not restore history action") { named(focus(),history) }
                    secondary.put(JSONObject().put("surface","Budget month").put("radioStateVerified",true)
                        .put("nestedFocusReturned",true).put("nestedReturn",monthReturn).put("parentFocusReturned",true).put("parentReturn",focus()?.toString()))
                    click(back)
                    waitFor("Budget Back did not return to More") { automation.rootInActiveWindow?.window?.title?.toString()==more }
                    click(if(ar)"الفئات والأيقونات"else"Categories & icons")
                    val newCategory=if(ar)"فئة جديدة"else"New category"
                    val chooseIcon=if(ar)"اختر أيقونة"else"Choose an icon"
                    click(newCategory);click(chooseIcon)
                    val search=if(ar)"ابحث بالعربية أو الإنجليزية"else"Search in Arabic or English"
                    val iconWindow=checkNotNull(automation.rootInActiveWindow).windowId
                    keyboardTo(search)
                    val searchNode=checkNotNull(find(focus()){it.isEditable}) { "Named icon search did not expose an editable field" }
                    alt(KeyEvent.KEYCODE_ENTER)
                    waitFor("Icon search input did not gain input focus") {
                        automation.rootInActiveWindow?.windowId==iconWindow&&searchNode.refresh()&&searchNode.isEditable&&searchNode.isFocused
                    }
                    android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input text Wallet")).use { it.readBytes() }
                    waitFor("Real icon search text missing") { searchNode.refresh()&&searchNode.text?.toString()=="Wallet" }
                    val emoji=if(ar)"أو اختر رمزاً تعبيرياً"else"Or choose an emoji"
                    click(emoji)
                    waitFor("Emoji choices lack unselected radio states") { find(automation.rootInActiveWindow){it.isCheckable&&!it.isChecked}!=null }
                    click(close)
                    waitFor("Emoji dismissal did not restore its icon-picker opener") {
                        automation.rootInActiveWindow?.windowId==iconWindow&&focus()?.contentDescription?.toString()==emoji
                    }
                    val emojiReturn=focus()?.toString()
                    click(close)
                    waitFor("Icon-picker dismissal did not restore Choose an icon") { named(focus(),chooseIcon) }
                    val iconReturn=focus()?.toString()
                    click(if(ar)"إلغاء"else"Cancel")
                    waitFor("Category cancellation did not restore New category") { named(focus(),newCategory) }
                    secondary.put(JSONObject().put("surface","Category emoji").put("radioStateVerified",true)
                        .put("nestedFocusReturned",true).put("nestedReturn",emojiReturn).put("parentFocusReturned",true)
                        .put("parentReturn",iconReturn).put("cancelFocusReturned",true).put("cancelReturn",focus()?.toString()))
                    click(if(ar)"الحسابات"else"Accounts")
                    waitFor("Accounts page title missing") { automation.rootInActiveWindow?.window?.title?.toString()==if(ar)"الحسابات"else"Accounts" }
                    val accountsWindow=checkNotNull(automation.rootInActiveWindow).windowId
                    val accountName=ledger.userAccounts().single { it.id=="survey-egp" }.name
                    click(accountName)
                    val addMethod=if(ar)"إضافة طريقة دفع"else"Add payment method"
                    click(addMethod)
                    val type=if(ar)"النوع"else"Type"
                    click(type)
                    waitFor("Default debit method lacks checked radio state") { find(automation.rootInActiveWindow){
                        it.isCheckable&&it.isChecked&&named(it,if(ar)"بطاقة خصم"else"Debit card")
                    }!=null }
                    val cash=if(ar)"نقدي"else"Cash"
                    click(cash)
                    waitFor("Payment type did not return its changed draft state") {
                        focus()?.contentDescription?.toString()==type&&focus()?.stateDescription?.toString()==cash
                    }
                    val typeReturn=focus()?.toString()
                    click(if(ar)"إلغاء"else"Cancel")
                    waitFor("Payment method cancellation did not restore Add payment method") { named(focus(),addMethod) }
                    val methodReturn=focus()?.toString()
                    click(if(ar)"تم"else"Done")
                    waitFor("Account dismissal did not restore its account row") {
                        automation.rootInActiveWindow?.windowId==accountsWindow&&focus()?.isClickable==true&&named(focus(),accountName)
                    }
                    secondary.put(JSONObject().put("surface","Account payment method").put("radioStateVerified",true)
                        .put("nestedFocusReturned",true).put("nestedReturn",typeReturn).put("parentFocusReturned",true)
                        .put("parentReturn",methodReturn).put("cancelFocusReturned",true).put("cancelReturn",focus()?.toString()))
                }
                results.put(JSONObject().put("language", if (ar) "ar" else "en").put("theme", theme)
                    .put("pages", pages).put("primaryPages",primaryPages).put("dialogs",dialogs).put("secondaryDialogs",secondary).put("keyboardRoutes", if(ratesOnly||statisticsOnly)1 else if(dialogsOnly)0 else if(focusOnly)2 else 15).put("fontScale", context.resources.configuration.fontScale))
                java.io.File(context.filesDir, "qa03-$runId-result.json").writeText(results.toString(2))
            }
        } finally {
            try { runBlocking {
                repo.db.withTransaction {
                    if(createdBudget)repo.dao.deleteDocument(checkNotNull(budgetId))
                    if(fxId!=null)repo.dao.deleteDocument(fxId)
                    for ((key, row) in settings) if (row == null) repo.dao.deleteDocument("setting:$key") else repo.dao.document(row)
                }
                val after=repo.fingerprint()
                java.io.File(context.filesDir,"qa03-$runId-guard.json").writeText(JSONObject()
                    .put("before",before).put("after",after).put("walletUnchanged",before==after).toString(2))
                assertEquals("Reader audit changed the wallet", before, after)
            } } finally {
                try {
                    automation.setOnAccessibilityEventListener(null)
                    java.io.File(context.filesDir,"qa03-$runId-search-directions.json").writeText(searchDirections.toString(2))
                    synchronized(nativeEvents) {
                        java.io.File(context.filesDir,"qa03-$runId-events.json").writeText(JSONObject()
                            .put("dropped",droppedEvents).put("events",org.json.JSONArray(nativeEvents)).toString(2))
                    }
                }finally { scenario?.close() }
            }
        }
    }

    @Test fun categorySearchDisclosureAndCancelUseActualTalkBackKeyboardInFourModes() {
        check(Build.HARDWARE in listOf("ranchu","goldfish"))
        require(Regex("[a-zA-Z0-9-]{1,64}").matches(runId))
        check(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val manager=context.getSystemService(AccessibilityManager::class.java)
        waitFor("Enable installed TalkBack") { manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).any { it.id.startsWith("com.google.android.marvin.talkback/") } }
        dismissSuiteNotificationPrompt()
        val before=runBlocking { repo.snapshot() };val original=runBlocking { repo.fingerprint() }
        val settings=listOf("language","theme","appLock","privacyScreen").associateWith { key->before.documents.singleOrNull { it.id=="setting:$key" } }
        val checkpoint=java.io.File(context.filesDir,"qa03-$runId-preimage.json")
        check(!checkpoint.exists())
        checkpoint.writeText(JSONObject().put("fingerprint",original).put("settings",JSONObject().also { all->settings.forEach { (key,row)->all.put(key,row?.let { JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt) }?:JSONObject.NULL) } }).toString())
        val scenario=ActivityScenario.launch(MainActivity::class.java);val results=org.json.JSONArray()
        fun named(node:AccessibilityNodeInfo?,label:String)=find(node){it.text?.toString()==label||it.contentDescription?.toString()==label}!=null
        fun click(label:String) {
            var target:AccessibilityNodeInfo?=null
            waitFor("Missing action: $label") { target=find(automation.rootInActiveWindow){it.isClickable&&named(it,label)};target!=null }
            assertTrue(requireNotNull(target).performAction(AccessibilityNodeInfo.ACTION_CLICK))
        }
        fun walkTo(trace:org.json.JSONArray,predicate:(AccessibilityNodeInfo)->Boolean) {
            try {
            repeat(50) {
                focus()?.let { if(predicate(it))return }
                val previous=focus()
                automation.executeAndWaitForEvent({alt(KeyEvent.KEYCODE_DPAD_RIGHT)}, {
                    it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&it.source?.let { source->source!=previous&&source==focus() }==true
                },5000)
                val current=requireNotNull(focus())
                trace.put(org.json.JSONObject().put("text",current.text).put("hint",current.hintText).put("editable",current.isEditable).put("description",current.contentDescription).put("role",current.className).put("stateDescription",current.stateDescription).put("movedFromPrevious",current!=previous))
                java.io.File(context.filesDir,"qa03-$runId-focus.json").writeText(trace.toString(2))
            }
            fail("TalkBack did not reach the named category control")
            }catch(failure:Throwable) {
                runCatching {
                    val nodes=org.json.JSONArray()
                    fun record(node:AccessibilityNodeInfo?) {
                        if(node==null)return
                        nodes.put(JSONObject().put("node",node.toString()).put("hint",node.hintText).put("editable",node.isEditable))
                        for(i in 0 until node.childCount)record(node.getChild(i))
                    }
                    record(automation.rootInActiveWindow)
                    java.io.File(context.filesDir,"qa03-$runId-failure.json").writeText(JSONObject().put("focus",focus()?.toString()).put("nodes",nodes).toString(2))
                    val image=requireNotNull(automation.takeScreenshot())
                    try { java.io.File(context.filesDir,"qa03-$runId-failure.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
                }.exceptionOrNull()?.let(failure::addSuppressed)
                throw failure
            }
        }
        var primary:Throwable?=null
        try {
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                val ar=language=="ar";val trace=org.json.JSONArray()
                runBlocking { repo.setting("language",language);repo.setting("theme",theme);repo.setting("appLock","false");repo.setting("privacyScreen","false") }
                scenario.recreate()
                waitFor("Requested category appearance not observed") {
                    var ready=false
                    scenario.onActivity { val state=androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java].state.value;ready=state?.setting("language","en")==language&&state.setting("theme","dark")==theme }
                    ready
                }
                if(results.length()>0)click(if(ar)"رجوع"else"Back")else click(if(ar)"المزيد"else"More")
                click(if(ar)"الفئات والأيقونات"else"Categories & icons")
                waitFor("Category page unavailable") { find(automation.rootInActiveWindow){it.isEditable}!=null }
                val initialSearch=requireNotNull(find(automation.rootInActiveWindow){it.isEditable})
                assertTrue("Category search must be visible before reader navigation",initialSearch.isVisibleToUser)
                val initialBounds=android.graphics.Rect().also(initialSearch::getBoundsInScreen)
                assertFalse(initialBounds.isEmpty)
                java.io.File(context.filesDir,"qa03-$runId-$language-$theme-start.json").writeText(JSONObject().put("search",initialSearch.toString()).put("bounds",initialBounds.toShortString()).put("focus",focus()?.toString()).toString(2))
                alt(KeyEvent.KEYCODE_DPAD_LEFT,true)
                walkTo(trace){it.isEditable&&named(it,if(ar)"ابحث في الفئات"else"Search categories")}
                val search=focus();assertNotNull(search)
                walkTo(trace){it.isCheckable&&named(it,if(ar)"عرض الفئات المؤرشفة"else"Show archived categories")}
                assertFalse(focus()!!.isChecked);alt(KeyEvent.KEYCODE_ENTER)
                waitFor("Archive switch did not enable") { focus()?.isChecked==true }
                alt(KeyEvent.KEYCODE_ENTER);waitFor("Archive switch did not disable") { focus()?.isChecked==false }
                alt(KeyEvent.KEYCODE_DPAD_LEFT,true)
                walkTo(trace){it.isClickable&&named(it,if(ar)"فئة جديدة"else"New category")};alt(KeyEvent.KEYCODE_ENTER)
                waitFor("Category editor did not open") { named(automation.rootInActiveWindow,if(ar)"تصميم الفئة"else"Category studio") }
                walkTo(trace){it.isEditable}
                val editorWindow=requireNotNull(automation.rootInActiveWindow).windowId
                val editorTitle=if(ar)"تصميم الفئة"else"Category studio"
                val iconsTitle=if(ar)"أيقونات الفئات"else"Category icons"
                val chooseLabel=if(ar)"اختر أيقونة"else"Choose an icon"
                val emojiLabel=if(ar)"أو اختر رمزاً تعبيرياً"else"Or choose an emoji"
                val coffeeLabel=if(ar)"قهوة"else"Coffee"
                fun openIcons():Int {
                    walkTo(trace){it.windowId==editorWindow&&it.isClickable&&named(it,chooseLabel)};alt(KeyEvent.KEYCODE_ENTER)
                    waitFor("Active icon picker did not open") { automation.rootInActiveWindow?.let { it.packageName?.toString()==context.packageName&&it.windowId!=editorWindow&&named(it,iconsTitle) }==true }
                    val pickerWindow=requireNotNull(automation.rootInActiveWindow).windowId
                    alt(KeyEvent.KEYCODE_DPAD_LEFT,true)
                    walkTo(trace){it.windowId==pickerWindow&&it.isEditable&&named(it,if(ar)"ابحث بالعربية أو الإنجليزية"else"Search in Arabic or English")}
                    return pickerWindow
                }
                fun returnedFromIcons() {
                    waitFor("Icon selection did not return to the originating category editor") { automation.rootInActiveWindow?.let { it.windowId==editorWindow&&named(it,editorTitle)&&!named(it,iconsTitle) }==true }
                    automation.waitForIdle(500,5000)
                    alt(KeyEvent.KEYCODE_DPAD_LEFT,true)
                    walkTo(trace){it.windowId==editorWindow&&it.isClickable&&named(it,chooseLabel)}
                    assertEquals(coffeeLabel,focus()!!.stateDescription?.toString())
                }
                val vectorWindow=openIcons()
                walkTo(trace){it.windowId==vectorWindow&&it.isClickable&&!it.isEditable&&named(it,coffeeLabel)}
                assertTrue(automation.rootInActiveWindow?.let { it.windowId==vectorWindow&&named(it,iconsTitle) }==true)
                alt(KeyEvent.KEYCODE_ENTER);returnedFromIcons()
                val pickerWindow=openIcons()
                walkTo(trace){it.windowId==pickerWindow&&it.isClickable&&named(it,emojiLabel)};alt(KeyEvent.KEYCODE_ENTER)
                val emojiCoffee="☕ · $coffeeLabel"
                var choiceWindow=-1
                waitFor("Active emoji options did not open") {
                    automation.rootInActiveWindow?.let { root->
                        val ready=root.packageName?.toString()==context.packageName&&root.windowId!=pickerWindow&&root.windowId!=editorWindow&&named(root,emojiLabel)&&find(root){it.isClickable&&!it.isEditable&&named(it,emojiCoffee)}!=null
                        if(ready)choiceWindow=root.windowId
                        ready
                    }==true
                }
                walkTo(trace){it.windowId==choiceWindow&&it.isClickable&&!it.isEditable&&named(it,emojiCoffee)}
                val option=requireNotNull(focus())
                assertTrue(automation.rootInActiveWindow?.let { it.packageName?.toString()==context.packageName&&it.windowId==choiceWindow&&named(it,emojiLabel) }==true)
                assertEquals(choiceWindow,option.windowId)
                val emojiObservation=JSONObject().put("window",choiceWindow).put("pickerWindow",pickerWindow).put("editorWindow",editorWindow).put("class",option.className).put("checkable",option.isCheckable).put("checked",option.isChecked).put("selected",option.isSelected)
                alt(KeyEvent.KEYCODE_ENTER)
                returnedFromIcons()
                assertNotNull("Chosen emoji preview is missing",find(automation.rootInActiveWindow){it.text?.toString()=="☕"})
                walkTo(trace){it.isClickable&&named(it,if(ar)"تفاصيل إضافية"else"More details")};alt(KeyEvent.KEYCODE_ENTER)
                waitFor("Vocabulary disclosure did not expose its expanded state") { find(automation.rootInActiveWindow){it.isClickable&&named(it,if(ar)"إخفاء التفاصيل"else"Hide details")&&it.stateDescription?.toString()==if(ar)"موسعة"else"Expanded"}!=null }
                walkTo(trace){it.isEditable&&named(it,if(ar)"كلمات بنفس المعنى · اختياري"else"Also understand · optional synonyms")}
                automation.waitForIdle(500,5000)
                val image=requireNotNull(automation.takeScreenshot())
                try { java.io.File(context.filesDir,"qa03-$runId-$language-$theme.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
                walkTo(trace){it.isClickable&&named(it,if(ar)"إلغاء"else"Cancel")};alt(KeyEvent.KEYCODE_ENTER)
                waitFor("Category editor remained open") { !named(automation.rootInActiveWindow,if(ar)"تصميم الفئة"else"Category studio") }
                waitFor("Reader did not return to the originating New category button") { focus()?.let { it.isClickable&&named(it,if(ar)"فئة جديدة"else"New category") }==true }
                results.put(org.json.JSONObject().put("language",language).put("theme",theme).put("searchRead",true).put("archiveToggled",true).put("detailsRead",true).put("nativeIconChosen",true).put("emojiChosen",true).put("emojiOption",emojiObservation).put("cancelledByKeyboard",true).put("focusReturned",true).put("focusTrace",trace))
                java.io.File(context.filesDir,"qa03-$runId-result.json").writeText(results.toString(2))
            }
        }catch(failure:Throwable) { primary=failure;throw failure }finally {
            val rollback=runCatching {
            val closing=runCatching { scenario.close() }
            try { runBlocking {
                repo.db.withTransaction { settings.forEach { (key,row)->if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) } }
                val after=repo.fingerprint()
                java.io.File(context.filesDir,"qa03-$runId-wallet.json").writeText(JSONObject().put("before",original).put("after",after).put("exactWalletRestored",original==after).toString())
                assertEquals("TalkBack category journey changed wallet",original,after)
            } }catch(failure:Throwable) { closing.exceptionOrNull()?.let(failure::addSuppressed);throw failure }
            closing.getOrThrow()
            }
            rollback.exceptionOrNull()?.let { failure->primary?.addSuppressed(failure)?:throw failure }
        }
    }
    @Test fun mixedRecordsAmountsAndChartUseActualTalkBackOrder() {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        waitFor("Installed TalkBack must be enabled") { context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).any { it.id.startsWith("com.google.android.marvin.talkback/") } }
        dismissSuiteNotificationPrompt()
        val state=runBlocking { repo.snapshot() };val original=runBlocking { repo.fingerprint() }
        check(state.userAccounts().map { it.id }.toSet()==setOf("f02-egp","f02-eur","f02-usd","f02-card")&&state.entries.size==8)
        val record=state.entries.single { it.idempotencyKey=="f02-lunch" }
        val results=org.json.JSONArray();val trace=org.json.JSONArray()
        fun clean(value:String)=value.filterNot { it in '\u2066'..'\u2069' }
        try {
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                val ar=language=="ar";val scenario=ActivityScenario.launch(MainActivity::class.java)
                try {
                    scenario.onActivity { activity->activity.setContent {
                        CompositionLocalProvider(LocalArabic provides ar,androidx.compose.ui.platform.LocalLayoutDirection provides if(ar)androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr) {
                            androidx.compose.material3.MaterialTheme(colorScheme=vaultColorScheme(theme=="dark"),typography=compactTypography(ar)) {
                                androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                                    EntryCard(state,record){}
                                    Currency.entries.forEach { currency->listOf(-123456L,123456L).forEach { value->androidx.compose.material3.Text(money(value,currency,signed=true)) } }
                                    ReportsPage(state,activity)
                                }
                            }
                        }
                    } }
                    waitFor("Mixed record unavailable") { find(automation.rootInActiveWindow){content(it).contains("Cafe القاهرة 123 / A-7")&&it.isClickable}!=null }
                    alt(KeyEvent.KEYCODE_DPAD_LEFT,control=true)
                    var moves=0
                    fun reach(label:String,predicate:(AccessibilityNodeInfo?)->Boolean) {
                        var attempts=0
                        while(!predicate(focus())&&attempts++<70) {
                            val previous=focus()
                            val event=automation.executeAndWaitForEvent({alt(KeyEvent.KEYCODE_DPAD_RIGHT)}, {
                                it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&it.source?.let { source->source!=previous&&source==focus() }==true
                            },5000)
                            try { trace.put(JSONObject().put("language",language).put("theme",theme).put("goal",label).put("text",clean(content(focus()))).put("eventText",event.text.toString()).put("class",focus()?.className).put("enabled",focus()?.isEnabled).put("movedFromPrevious",focus()!=previous)) }finally { event.recycle() }
                            java.io.File(context.filesDir,"qa03-$runId-focus.json").writeText(trace.toString(2));moves++
                        }
                        assertTrue("TalkBack did not reach $language/$theme/$label",predicate(focus()))
                    }
                    reach("mixed record") { it?.isClickable==true&&content(it).contains("Cafe القاهرة 123 / A-7") }
                    val spoken=clean(content(focus()))
                    val tokens=listOf("-12.5 EGP","Cash القاهرة","2026-10-20","Cafe القاهرة 123 / A-7")
                    assertTrue("Merged record omitted a token: $spoken",tokens.all(spoken::contains))
                    assertTrue("Merged record order changed: $spoken",tokens.map { spoken.indexOf(it) }.zipWithNext().all { (a,b)->a<b })
                    Currency.entries.forEach { currency->listOf(-123456L,123456L).forEach { value->val expected=clean(money(value,currency,signed=true));reach(expected){clean(content(it)).trim()==expected} } }
                    val fromLabel=if(ar)"من · سنة-شهر-يوم"else"From · YYYY-MM-DD"
                    reach("report date") { it?.isEditable==true&&it.isEnabled&&it.className?.toString()=="android.widget.EditText"&&find(it){child->child.text?.toString()==fromLabel}!=null }
                    val dateField=requireNotNull(focus())
                    val expectedDate=java.time.YearMonth.now(state.homeZone()).atDay(2).toString()
                    val rawDate=expectedDate.map { if(it in '0'..'9')'٠'+(it-'0')else it }.joinToString("")
                    val dateEvent=automation.executeAndWaitForEvent({
                        check(dateField.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,android.os.Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,rawDate) }))
                    }, { event->
                        event.eventType==AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED&&event.packageName?.toString()==context.packageName&&
                            event.source?.let { source->source==dateField&&source==focus() }==true
                    },5000)
                    val dateEvidence=try {
                        JSONObject().put("label",fromLabel).put("rawActionText",rawDate).put("expectedText",expectedDate)
                            .put("eventType",dateEvent.eventType).put("eventPackage",dateEvent.packageName?.toString())
                            .put("eventText",org.json.JSONArray(dateEvent.text.map { it.toString() })).put("beforeText",dateEvent.beforeText?.toString())
                            .put("sourceMatchesCapturedField",dateEvent.source==dateField).put("sourceMatchesAccessibilityFocus",dateEvent.source==focus())
                    }finally { dateEvent.recycle() }
                    waitFor("TalkBack date value was not canonical ASCII") {
                        focus()?.let { it==dateField&&it.isEnabled&&it.isEditable&&it.className?.toString()=="android.widget.EditText"&&it.text?.toString()==expectedDate }==true
                    }
                    val updatedDate=requireNotNull(focus())
                    dateEvidence.put("fieldValue",updatedDate.text?.toString()).put("role",updatedDate.className?.toString()).put("enabled",updatedDate.isEnabled)
                    val month=java.time.YearMonth.from(java.time.LocalDate.now(state.homeZone())).format(java.time.format.DateTimeFormatter.ofPattern("LLLL uuuu",java.util.Locale.forLanguageTag(language)))
                    reach("month"){clean(content(it)).trim()==month}
                    val income=(if(ar)"الدخل"else"Income")+" · "+clean(money(0,Currency.EGP))
                    val expense=(if(ar)"صافي الإنفاق"else"Net spending")+" · "+clean(money(0,Currency.EGP))
                    reach("chart income"){clean(content(it)).trim()==income}
                    reach("chart net spending"){clean(content(it)).trim()==expense}
                    results.put(JSONObject().put("language",language).put("theme",theme).put("fontScale",context.resources.configuration.fontScale).put("recordText",spoken).put("month",month).put("chartIncome",income).put("chartNetSpending",expense).put("focusMoves",moves).put("mixedRecordAndSixSignedAmountsRead",true).put("dateFieldValueRead",true).put("dateFieldEvidence",dateEvidence).put("chartOrderRead",true).put("walletUnchanged",runBlocking { repo.fingerprint() }==original))
                    java.io.File(context.filesDir,"qa03-$runId-result.json").writeText(results.toString(2))
                }finally { scenario.close() }
            }
        }finally { assertEquals("Reader presentation changed the wallet",original,runBlocking { repo.fingerprint() }) }
    }
    @Test fun talkBackKeyboardOpensAccountRenameAndCancelsInFourModes() {
        assertTrue(Build.HARDWARE in listOf("ranchu","goldfish"))
        assertTrue(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val manager=context.getSystemService(AccessibilityManager::class.java)
        waitFor("Enable installed TalkBack") { manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).any { it.id.startsWith("com.google.android.marvin.talkback/") } }
        dismissSuiteNotificationPrompt()
        val before=runBlocking { repo.snapshot() }
        check(before.userAccounts().map { it.id }.toSet()==setOf("accounts-bank","accounts-euro","accounts-card"))
        val original=runBlocking { repo.fingerprint() }
        val appearance=before.documents.filter { it.id in listOf("setting:language","setting:theme") }
        val scenario=ActivityScenario.launch(MainActivity::class.java)
        val results=org.json.JSONArray()
        fun named(node:AccessibilityNodeInfo?,label:String)=find(node){it.text?.toString()==label||it.contentDescription?.toString()==label}!=null
        fun action(label:String):AccessibilityNodeInfo {
            waitFor("Missing accessible action: $label") { find(automation.rootInActiveWindow){it.isClickable&&named(it,label)}!=null }
            return requireNotNull(find(automation.rootInActiveWindow){it.isClickable&&named(it,label)})
        }
        fun click(label:String) {
            var attempts=0
            while(focus()?.let { it.isClickable&&named(it,label) }!=true&&attempts++<60) {
                val previous=focus()
                automation.executeAndWaitForEvent({alt(KeyEvent.KEYCODE_DPAD_RIGHT)}, {
                    it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&it.source?.let { source->source!=previous&&source==focus() }==true
                },5000)
            }
            assertTrue("Keyboard did not reach $label",focus()?.let { it.isClickable&&named(it,label) }==true)
            alt(KeyEvent.KEYCODE_ENTER)
        }
        try {
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
                waitFor("Requested account language/theme not observed") {
                    var ready=false
                    scenario.onActivity { val state=androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java].state.value;ready=state?.setting("language","en")==language&&state.setting("theme","dark")==theme }
                    ready
                }
                val ar=language=="ar"
                if(find(automation.rootInActiveWindow){it.isSelected&&named(it,if(ar)"الحسابات"else"Accounts")}==null) {
                    assertTrue(action(if(ar)"الحسابات"else"Accounts").performAction(AccessibilityNodeInfo.ACTION_CLICK))
                }
                waitFor("Accounts tab not selected") { find(automation.rootInActiveWindow){it.isSelected&&named(it,if(ar)"الحسابات"else"Accounts")}!=null }
                repeat(8) {
                    val scroll=find(automation.rootInActiveWindow){it.isScrollable}
                    if(scroll?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)==true)android.os.SystemClock.sleep(300)
                }
                waitFor("Initial Accounts heading focus") {
                    val heading=find(automation.rootInActiveWindow){!it.isClickable&&it.text?.toString()==if(ar)"الحسابات"else"Accounts"}
                    heading!=null&&(focus()==heading||heading.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)&&focus()==heading)
                }
                click("Daily bank · البنك")
                waitFor("Payment methods heading missing") { find(automation.rootInActiveWindow){it.isHeading&&named(it,if(ar)"طرق الدفع"else"Payment methods")}!=null }
                val rename=if(ar)"تغيير اسم الحساب"else"Rename account"
                click(rename)
                waitFor("Keyboard did not open focused rename editor") { find(automation.rootInActiveWindow){it.isEditable&&it.text?.toString()=="Daily bank · البنك"}!=null }
                var fieldAttempts=0
                while(focus()?.isEditable!=true&&fieldAttempts++<12)alt(KeyEvent.KEYCODE_DPAD_RIGHT)
                assertTrue("Keyboard did not reach the name field",focus()?.isEditable==true)
                val trace=org.json.JSONArray();val cancel=if(ar)"إلغاء"else"Cancel"
                var attempts=0
                while(!named(focus(),cancel)&&attempts++<12) {
                    val previous=focus()
                    automation.executeAndWaitForEvent({alt(KeyEvent.KEYCODE_DPAD_RIGHT)}, {
                        it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&it.source?.let { source->source!=previous&&source==focus() }==true
                    },5000)
                    val current=requireNotNull(focus())
                    trace.put(org.json.JSONObject().put("text",current.text).put("description",current.contentDescription).put("role",current.className).put("enabled",current.isEnabled).put("movedFromPrevious",current!=previous))
                }
                assertTrue("TalkBack keyboard did not reach localized Cancel",named(focus(),cancel))
                assertTrue(focus()!!.isClickable&&focus()!!.isEnabled)
                alt(KeyEvent.KEYCODE_ENTER)
                waitFor("Cancel did not dismiss rename") { find(automation.rootInActiveWindow){it.isEditable}==null }
                waitFor("TalkBack focus did not return to Rename") { named(focus(),rename) }
                click(if(ar)"تم"else"Done")
                waitFor("Details did not close") { find(automation.rootInActiveWindow){it.isSelected&&named(it,if(ar)"الحسابات"else"Accounts")}!=null }
                results.put(org.json.JSONObject().put("language",language).put("theme",theme).put("keyboardOpenedRenameAndCancelled",true).put("focusMoves",attempts).put("focusTrace",trace))
                java.io.File(context.filesDir,"qa03-$runId-result.json").writeText(results.toString(2))
            }
        }finally {
            runBlocking { repo.db.withTransaction {
                appearance.forEach { repo.dao.document(it) }
                assertEquals("TalkBack account journey changed wallet",original,repo.fingerprint())
            } }
            scenario.close()
        }
    }
    @Test fun creditAllocationPreviewAndCancelUseActualTalkBackKeyboardInFourModes() {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        waitFor("Installed TalkBack must be enabled") { context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).any { it.id.startsWith("com.google.android.marvin.talkback/") } }
        runBlocking { repo.seed() };val original=runBlocking { repo.fingerprint() }
        val ar=mutableStateOf(false);val dark=mutableStateOf(true)
        val accounts=listOf(AccountRow("tb-card","TalkBack credit card","EGP","LIABILITY"),AccountRow("tb-bank","Bank","EGP","ASSET"),AccountRow("tb-equity","Equity","EGP","EQUITY"))
        val at=java.time.Instant.now();val today=java.time.LocalDate.now()
        val entries=listOf(JournalEntry("tb-opening","tb-opening",EntryKind.OPENING,at,"Opening",listOf(Posting("tb-card",-17345,Currency.EGP),Posting("tb-equity",17345,Currency.EGP))),JournalEntry("tb-payment","tb-payment",EntryKind.TRANSFER,at,"TalkBack repayment",listOf(Posting("tb-bank",-5000,Currency.EGP),Posting("tb-card",5000,Currency.EGP))))
        val statement=DocumentRow("tb-statement","statement",JSONObject().put("account","tb-card").put("currency","EGP").put("date",today.minusDays(5)).put("due",today.plusDays(5)).put("total",1999).put("minimum",JSONObject.NULL).put("allocations",org.json.JSONArray()).toString())
        val state=VaultState(accounts,entries,listOf(statement));com.saldovault.app.integration.CardStatements.validate(state)
        val scenario=ActivityScenario.launch(ComponentActivity::class.java)
        scenario.onActivity { activity->val model=androidx.lifecycle.ViewModelProvider(activity)[VaultModel::class.java];activity.setContent {
            CompositionLocalProvider(LocalArabic provides ar.value,androidx.compose.ui.platform.LocalLayoutDirection provides if(ar.value)androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr) {
                androidx.compose.material3.MaterialTheme(colorScheme=vaultColorScheme(dark.value),typography=compactTypography(ar.value)){AccountDetails(state,model,"tb-card") {}}
            }
        } }
        val results=org.json.JSONArray()
        fun contains(node:AccessibilityNodeInfo?,text:String)=node!=null&&find(node){it.text?.contains(text)==true||it.contentDescription?.contains(text)==true}!=null
        fun scrollTo(text:String,direction:Int=AccessibilityNodeInfo.ACTION_SCROLL_FORWARD):AccessibilityNodeInfo {
            var target:AccessibilityNodeInfo?=null
            waitFor("Credit action unavailable: $text") {
                target=find(automation.rootInActiveWindow){contains(it,text)&&it.text?.contains(text)==true&&it.isVisibleToUser}
                if(target!=null)true else {
                    find(automation.rootInActiveWindow){it.isScrollable}?.performAction(direction)
                    SystemClock.sleep(150);false
                }
            }
            return requireNotNull(target)
        }
        fun click(text:String,direction:Int=AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) { var node:AccessibilityNodeInfo?=scrollTo(text,direction);while(node!=null&&!node.isClickable)node=node.parent;check(node?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true) }
        fun keyboardTo(text:String) {
            alt(KeyEvent.KEYCODE_DPAD_LEFT,control=true)
            waitFor("Keyboard did not return to the first card item"){contains(focus(),"TalkBack credit card")}
            var moves=0
            while(!contains(focus(),text)&&moves++<48) {
                val previous=focus()
                automation.executeAndWaitForEvent({alt(KeyEvent.KEYCODE_DPAD_RIGHT)},{it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&it.source?.let { source->source!=previous&&source==focus() }==true},5000)
            }
            assertTrue("Keyboard did not reach $text",contains(focus(),text))
        }
        try {
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                scenario.onActivity { ar.value=language=="ar";dark.value=theme=="dark" };SystemClock.sleep(300)
                val settings=if(ar.value)"مواعيد البطاقة وحد الائتمان"else"Card dates and limit"
                waitFor("Initial card accessibility focus unavailable"){focus()?.isVisibleToUser==true}
                val rename=if(ar.value)"تغيير اسم الحساب"else"Rename account"
                keyboardTo(rename);alt(KeyEvent.KEYCODE_ENTER)
                waitFor("Credit rename field unavailable"){find(automation.rootInActiveWindow){it.isEditable&&it.text?.toString()=="TalkBack credit card"}!=null}
                val renameCancel=if(ar.value)"إلغاء"else"Cancel";val renameTrace=org.json.JSONArray();var renameMoves=0;var readRenameField=false
                fun atRenameCancel()=focus()?.let { it.isClickable&&find(it){child->child.text?.toString()==renameCancel}!=null }==true
                while(!atRenameCancel()&&renameMoves++<20) {
                    readRenameField=readRenameField||focus()?.isEditable==true
                    val previous=focus()
                    automation.executeAndWaitForEvent({alt(KeyEvent.KEYCODE_DPAD_RIGHT)},{it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&it.source?.let { source->source!=previous&&source==focus() }==true},5000)
                    val node=focus();renameTrace.put(JSONObject().put("text",find(node){it.text!=null}?.text).put("editable",node?.isEditable).put("class",node?.className).put("moved",node!=previous))
                }
                assertTrue("Keyboard did not read the rename field",readRenameField)
                assertTrue("Keyboard did not reach the exact rename Cancel action",atRenameCancel())
                alt(KeyEvent.KEYCODE_ENTER)
                waitFor("Credit rename cancellation did not return focus"){find(automation.rootInActiveWindow){it.isEditable}==null&&contains(focus(),rename)}
                automation.waitForIdle(500,5000);assertEquals(original,runBlocking { repo.fingerprint() })
                keyboardTo(settings)
                assertEquals(if(ar.value)"مطوي"else"Collapsed",focus()?.stateDescription?.toString())
                alt(KeyEvent.KEYCODE_ENTER)
                waitFor("Keyboard did not expand card settings"){focus()?.stateDescription?.toString()==if(ar.value)"موسّع"else"Expanded"}
                alt(KeyEvent.KEYCODE_ENTER)
                waitFor("Keyboard did not collapse card settings"){focus()?.stateDescription?.toString()==if(ar.value)"مطوي"else"Collapsed"}
                click(if(ar.value)"مطابقة سداد مسجل بالفعل"else"Match an already recorded repayment",AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
                var repayment:AccessibilityNodeInfo?=null
                waitFor("Repayment radio option unavailable") {
                    repayment=find(automation.rootInActiveWindow){it.isCheckable&&contains(it,"TalkBack repayment")&&it.isVisibleToUser}
                    repayment!=null
                }
                if(repayment!!.isClickable)check(repayment!!.performAction(AccessibilityNodeInfo.ACTION_CLICK))else {
                    check(repayment!!.isChecked||repayment!!.isSelected)
                    click(if(ar.value)"إغلاق"else"Close")
                }
                waitFor("Repayment picker did not close"){find(automation.rootInActiveWindow){it.text?.toString()=="TalkBack credit card"}!=null}
                automation.waitForIdle(500,5000)
                val allocate=if(ar.value)"تخصيص السداد المسجل"else"Allocate recorded payment"
                keyboardTo(allocate)
                alt(KeyEvent.KEYCODE_ENTER)
                val title=if(ar.value)"مراجعة تخصيص السداد"else"Review payment allocation"
                waitFor("Keyboard did not open allocation review"){find(automation.rootInActiveWindow){it.text?.toString()==title}!=null}
                val heading=find(automation.rootInActiveWindow){it.text?.toString()==title}!!
                if(!contains(focus(),title))heading.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
                waitFor("Review heading did not receive accessibility focus"){contains(focus(),title)}
                val trace=org.json.JSONArray();var moves=0
                val cancel=if(ar.value)"إلغاء"else"Cancel"
                while(!contains(focus(),cancel)&&moves++<32) {
                    val previous=focus()
                    automation.executeAndWaitForEvent({alt(KeyEvent.KEYCODE_DPAD_RIGHT)},{it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&it.source?.let { source->source!=previous&&source==focus() }==true},5000)
                    val node=focus();trace.put(JSONObject().put("text",find(node){it.text!=null}?.text).put("description",node?.contentDescription).put("moved",node!=previous).put("class",node?.className).put("clickable",node?.isClickable).put("enabled",node?.isEnabled).put("visible",node?.isVisibleToUser))
                    java.io.File(context.filesDir,"qa03-$runId-focus.json").writeText(trace.toString(2))
                }
                assertTrue("Keyboard did not reach Cancel",contains(focus(),cancel))
                assertTrue("Cancel is not an accessible action",focus()?.isClickable==true)
                val read=trace.toString()
                for(text in listOf(if(ar.value)"المبلغ المراد تخصيصه"else"Amount to allocate",if(ar.value)"المتبقي في الكشف بعد التخصيص"else"Statement remaining after allocation",if(ar.value)"الدين الحالي دون تغيير"else"Current debt unchanged"))assertTrue("Preview text was skipped: $text",read.contains(text))
                val confirm=if(ar.value)"تأكيد التخصيص"else"Confirm allocation"
                var confirmation=trace.objects().firstOrNull { it.optString("text").contains(confirm) }
                if(confirmation==null) {
                    var previous=focus()
                    automation.executeAndWaitForEvent({alt(KeyEvent.KEYCODE_DPAD_RIGHT)},{it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.source?.let { source->source!=previous&&source==focus() }==true},5000)
                    assertTrue("Confirm allocation was not next in keyboard order",contains(focus(),confirm))
                    confirmation=JSONObject().put("text",find(focus()){it.text!=null}?.text).put("clickable",focus()?.isClickable).put("enabled",focus()?.isEnabled).put("visible",focus()?.isVisibleToUser)
                    previous=focus()
                    automation.executeAndWaitForEvent({alt(KeyEvent.KEYCODE_DPAD_LEFT)},{it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.source?.let { source->source!=previous&&source==focus() }==true},5000)
                    assertTrue("Keyboard did not return to Cancel",contains(focus(),cancel))
                }
                assertTrue("Confirm allocation is not an enabled visible action",confirmation!!.getBoolean("clickable")&&confirmation!!.getBoolean("enabled")&&confirmation!!.getBoolean("visible"))
                val folder=java.io.File(context.filesDir,"qa-credit-talkback").apply { mkdirs() };val image=automation.takeScreenshot()
                try { java.io.File(folder,"$runId-$language-$theme.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
                alt(KeyEvent.KEYCODE_ENTER)
                waitFor("Keyboard Cancel did not return to the card") { find(automation.rootInActiveWindow){it.text?.toString()==title}==null&&find(automation.rootInActiveWindow){it.text?.toString()=="TalkBack credit card"}!=null }
                waitFor("Accessibility focus did not return inside the card dialog"){focus()?.let { it.isVisibleToUser&&it.packageName?.toString()==context.packageName }==true}
                automation.waitForIdle(500,5000)
                assertEquals(original,runBlocking { repo.fingerprint() })
                results.put(JSONObject().put("language",language).put("theme",theme).put("renameCancelledByKeyboard",true).put("renameFieldReadByKeyboard",readRenameField).put("renameTrace",renameTrace).put("previewReadByKeyboard",true).put("confirmEnabledAndNamed",true).put("confirmation",confirmation).put("cancelActivatedByKeyboard",true).put("focusReturnedToCard",true).put("focusReturnText",find(focus()){it.text!=null}?.text).put("walletUnchanged",true).put("focusMoves",moves).put("focusTrace",trace))
                java.io.File(context.filesDir,"qa03-$runId-result.json").writeText(results.toString(2))
            }
        }finally { assertEquals(original,runBlocking { repo.fingerprint() });scenario.close() }
    }
    @Test fun firstLaunchChoicesUseTalkBackKeyboardInFourModes() {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        waitFor("Installed TalkBack must be enabled") { context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).any { it.id.startsWith("com.google.android.marvin.talkback/") } }
        dismissSuiteNotificationPrompt()
        val original=runBlocking { repo.seed();repo.fingerprint() }
        val prior=runBlocking { listOf("language","theme","appLock","privacyScreen").associateWith { repo.dao.document("setting:$it") } }
        val results=org.json.JSONArray()
        try {
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                runBlocking { repo.setting("language",language);repo.setting("theme",theme);repo.setting("appLock","false");repo.setting("privacyScreen","false") }
                context.getSharedPreferences(AccessPlan.preferences,0).edit().clear().commit()
                val scenario=ActivityScenario.launch(MainActivity::class.java)
                try {
                    val microphone=if(language=="ar")"الميكروفون"else"Microphone"
                    val skip=if(language=="ar")"ليس الآن"else"Not now"
                    waitFor("First-run sheet unavailable") { find(automation.rootInActiveWindow){it.text?.toString()==if(language=="ar")"إدخال أسهل"else"Make entry effortless"}!=null }
                    alt(KeyEvent.KEYCODE_DPAD_LEFT,control=true)
                    val trace=org.json.JSONArray()
                    fun keyboardTo(predicate:(AccessibilityNodeInfo?)->Boolean) {
                        var attempts=0
                        while(!predicate(focus())&&attempts++<45) {
                            val previous=focus()
                            automation.executeAndWaitForEvent({alt(KeyEvent.KEYCODE_DPAD_RIGHT)}, {
                                it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&it.source?.let { source->source!=previous&&source==focus() }==true
                            },5000)
                            trace.put(org.json.JSONObject().put("text",focus()?.text).put("description",focus()?.contentDescription).put("class",focus()?.className).put("movedFromPrevious",focus()!=previous))
                            java.io.File(context.filesDir,"qa03-$runId-focus.json").writeText(trace.toString(2))
                        }
                        assertTrue("TalkBack did not reach the requested first-run action",predicate(focus()))
                    }
                    keyboardTo { namedSwitch(it,microphone) }
                    assertTrue(focus()!!.isChecked)
                    alt(KeyEvent.KEYCODE_ENTER)
                    waitFor("Microphone choice did not turn off") { focus()?.let { namedSwitch(it,microphone)&&!it.isChecked }==true }
                    alt(KeyEvent.KEYCODE_ENTER)
                    waitFor("Microphone choice did not turn on") { focus()?.let { namedSwitch(it,microphone)&&it.isChecked }==true }
                    keyboardTo { it?.isClickable==true&&find(it){child->child.text?.toString()==skip}!=null }
                    alt(KeyEvent.KEYCODE_ENTER)
                    waitFor("Keyboard Not now did not complete onboarding") { context.getSharedPreferences(AccessPlan.preferences,0).getInt("completed",0)==AccessPlan.version }
                    alt(KeyEvent.KEYCODE_DPAD_LEFT,control=true)
                    val settings=if(language=="ar")"الإعدادات"else"Settings"
                    keyboardTo { it?.isClickable==true&&find(it){child->child.contentDescription?.toString()==settings}!=null }
                    alt(KeyEvent.KEYCODE_ENTER)
                    waitFor("Settings did not open from the keyboard") { find(automation.rootInActiveWindow){it.text?.toString()==if(language=="ar")"التفضيلات"else"Preferences"}!=null }
                    alt(KeyEvent.KEYCODE_DPAD_LEFT,control=true)
                    val guidance=if(language=="ar")listOf("اضغط لمحاولة السماح بالرسائل مجدداً. تبقى الإضافة اليدوية متاحة.","اضغط لمحاولة السماح بالميكروفون مجدداً. يمكنك كتابة المعاملات بدلاً من التسجيل.","اضغط لتفعيل التذكيرات. إذا لم يظهر طلب أندرويد، افتح إعداداته من رسالة الأذونات.")else listOf("Tap to retry SMS access. Manual entries still work.","Tap to retry microphone access. You can type entries instead.","Tap to enable reminders. If Android no longer asks, use Android settings in the access message.")
                    guidance.forEach { text->keyboardTo { find(it){child->child.text?.toString()==text}!=null } }
                    results.put(org.json.JSONObject().put("language",language).put("theme",theme).put("choicesToggledAndSkipped",true).put("settingsGuidanceRead",true).put("focusMoves",trace.length()))
                    java.io.File(context.filesDir,"qa03-$runId-result.json").writeText(results.toString(2))
                }finally { scenario.close() }
            }
        }finally {
            runBlocking { repo.db.withTransaction { prior.forEach { (key,row)->if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) } };assertEquals(original,repo.fingerprint()) }
        }
    }
    @Test fun fxReportingCurrencyAndBackUseActualTalkBackKeyboardInFourModes() {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val manager=context.getSystemService(AccessibilityManager::class.java)
        waitFor("Enable TalkBack") { manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).any { it.id.startsWith("com.google.android.marvin.talkback/") } }
        dismissSuiteNotificationPrompt()
        val before=runBlocking { repo.snapshot() };val original=runBlocking { repo.fingerprint() }
        val keys=setOf("setting:language","setting:theme","setting:appLock","setting:privacyScreen","setting:currency")
        val saved=before.documents.filter { it.id in keys };val results=org.json.JSONArray()
        fun named(node:AccessibilityNodeInfo?,label:String)=find(node){it.text?.toString()==label||it.contentDescription?.toString()==label}!=null
        fun click(label:String) {
            var target:AccessibilityNodeInfo?=null
            waitFor("Missing setup action: $label") { target=find(automation.rootInActiveWindow){it.isClickable&&named(it,label)};target!=null }
            assertTrue(target!!.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        }
        try {
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                runBlocking { repo.setting("language",language);repo.setting("theme",theme);repo.setting("currency","EGP");repo.setting("appLock","false");repo.setting("privacyScreen","false") }
                val ar=language=="ar";val scenario=ActivityScenario.launch(MainActivity::class.java)
                try {
                    val trace=org.json.JSONArray()
                    fun walkTo(label:String) {
                        repeat(35) {
                            if(named(focus(),label))return
                            val previous=focus()
                            automation.executeAndWaitForEvent({alt(KeyEvent.KEYCODE_DPAD_RIGHT)}, { event->event.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&event.packageName?.toString()==context.packageName&&event.source?.let { it!=previous&&it==focus() }==true },5000)
                            val current=requireNotNull(focus());trace.put(JSONObject().put("text",current.text).put("description",current.contentDescription).put("movedFromPrevious",current!=previous))
                        }
                        fail("Keyboard did not reach $label")
                    }
                    click(if(ar)"الحسابات"else"Accounts");click(if(ar)"أسعار الصرف"else"Rates")
                    val back=if(ar)"رجوع"else"Back"
                    waitFor("Rate screen Back unavailable") {
                        var start=find(automation.rootInActiveWindow){it.contentDescription?.toString()==back}
                        while(start!=null&&!start.isClickable)start=start.parent
                        start?.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)==true&&focus()==start
                    }
                    walkTo(if(ar)"العملة الرئيسية"else"Main currency");alt(KeyEvent.KEYCODE_ENTER)
                    waitFor("Currency dialog unavailable") { find(automation.rootInActiveWindow){it.text?.toString()=="EUR"}!=null }
                    alt(KeyEvent.KEYCODE_DPAD_LEFT,control=true);walkTo("EUR");alt(KeyEvent.KEYCODE_ENTER)
                    waitFor("Reporting currency not saved") { runBlocking { repo.metadata(listOf("setting")).setting("currency","EGP")=="EUR" } }
                    alt(KeyEvent.KEYCODE_DPAD_LEFT,control=true);walkTo(back);alt(KeyEvent.KEYCODE_ENTER)
                    waitFor("Rates Back did not return to Accounts") { find(automation.rootInActiveWindow){it.text?.toString()==if(ar)"أسعار الصرف"else"Rates"}!=null }
                    val current=runBlocking { repo.snapshot() };assertEquals(before.accounts,current.accounts);assertEquals(before.entries,current.entries)
                    results.put(JSONObject().put("language",language).put("theme",theme).put("reportingCurrencyChosenByKeyboard",true).put("backByKeyboard",true).put("financialRowsUnchanged",true).put("focusMoves",trace.length()).put("focusTrace",trace))
                    java.io.File(context.filesDir,"qa03-$runId-result.json").writeText(results.toString(2))
                }finally { scenario.close() }
            }
        }finally { runBlocking {
            repo.db.withTransaction { keys.forEach { repo.dao.deleteDocument(it) };saved.forEach { repo.dao.document(it) };assertEquals(original,repo.fingerprint()) }
        } }
    }
    @Test fun talkBackKeyboardFindsAndActivatesNamedSwitchInFourModes() {
        assertTrue("Dedicated emulator only",Build.HARDWARE in listOf("ranchu","goldfish"))
        assertTrue("Debug QA only",context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val manager=context.getSystemService(AccessibilityManager::class.java)
        waitFor("Enable installed TalkBack before this explicit phase") {
            manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).any { it.id.startsWith("com.google.android.marvin.talkback/") }
        }
        dismissSuiteNotificationPrompt()
        runBlocking { repo.seed();repo.setting("language","en");repo.setting("theme","dark");repo.setting("appLock","false");repo.setting("privacyScreen","false") }
        val scenario=ActivityScenario.launch(MainActivity::class.java)
        val results=org.json.JSONArray()
        try {
            waitFor("Settings action unavailable") {
                var node=find(automation.rootInActiveWindow){it.contentDescription?.toString()=="Settings"}
                while(node!=null&&!node.isClickable)node=node.parent
                node?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true
            }
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
                waitFor("Requested language/theme not observed") {
                    var ready=false
                    scenario.onActivity { val s=androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java].state.value;ready=s?.setting("language","en")==language&&s.setting("theme","dark")==theme }
                    ready
                }
                val label=if(language=="ar")"إخفاء لقطات الشاشة"else"Hide screenshots"
                waitFor("Localized settings switch unavailable: $language/$theme") { find(automation.rootInActiveWindow){namedSwitch(it,label)}!=null }
                val back=if(language=="ar")"رجوع"else"Back"
                waitFor("Initial accessibility focus unavailable") {
                    var start=find(automation.rootInActiveWindow){it.contentDescription?.toString()==back}
                    while(start!=null&&!start.isClickable)start=start.parent
                    start?.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)==true&&focus()==start
                }
                var attempts=0
                val focusTrace=org.json.JSONArray()
                while((attempts==0||!namedSwitch(focus(),label))&&attempts++<40){
                    val previous=focus()
                    try {
                        automation.executeAndWaitForEvent({alt(KeyEvent.KEYCODE_DPAD_RIGHT)}, {
                            it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&
                                it.source?.let { source->source!=previous&&source==focus() }==true
                        },3000)
                    }catch(e:java.util.concurrent.TimeoutException) {
                        val nodes=org.json.JSONArray()
                        fun record(node:AccessibilityNodeInfo?) {
                            if(node==null)return
                            nodes.put(org.json.JSONObject().put("node",node.toString()))
                            for(i in 0 until node.childCount)record(node.getChild(i))
                        }
                        record(automation.rootInActiveWindow)
                        java.io.File(context.filesDir,"qa03-$runId-focus-timeout.json").writeText(org.json.JSONObject()
                            .put("capturedAt",System.currentTimeMillis()).put("language",language).put("theme",theme)
                            .put("attempt",attempts).put("serviceFlags",automation.serviceInfo.flags)
                            .put("accessibilityFocus",focus()?.toString()).put("nodes",nodes).toString(2))
                        throw e
                    }
                    focus()?.let { focusTrace.put(org.json.JSONObject().put("text",it.text).put("description",it.contentDescription).put("checkable",it.isCheckable).put("movedFromPrevious",it!=previous).put("namedSwitch",namedSwitch(it,label))) }
                    java.io.File(context.filesDir,"qa03-$runId-focus.json").writeText(focusTrace.toString(2))
                }
                val selected=focus();assertNotNull("TalkBack did not focus the named switch: $language/$theme",selected)
                assertTrue("Wrong TalkBack focus",namedSwitch(selected,label))
                assertTrue(selected!!.isCheckable);assertFalse(selected.isChecked)
                alt(KeyEvent.KEYCODE_ENTER)
                waitFor("TalkBack keyboard did not enable the setting: $language/$theme") { focus()?.let { namedSwitch(it,label)&&it.isChecked }==true }
                alt(KeyEvent.KEYCODE_ENTER)
                waitFor("TalkBack keyboard did not disable the setting: $language/$theme") { focus()?.let { namedSwitch(it,label)&&!it.isChecked }==true }
                results.put(org.json.JSONObject().put("language",language).put("theme",theme).put("label",label).put("keyboardFocusedNamedSwitch",true).put("focusMoves",attempts).put("focusTrace",focusTrace).put("keyboardEnabledThenDisabled",true))
                java.io.File(context.filesDir,"qa03-$runId-result.json").writeText(results.toString(2))
            }
        }finally { runBlocking { repo.setting("privacyScreen","false") };scenario.close() }
    }
    @Test fun budgetsSummarySourceAndBackUseActualTalkBackKeyboardInFourModes() {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(context.getSystemService(android.net.ConnectivityManager::class.java).activeNetwork==null)
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        waitFor("Installed TalkBack must be enabled") { context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).any { it.id.startsWith("com.google.android.marvin.talkback/") } }
        dismissSuiteNotificationPrompt()
        runBlocking { kotlinx.coroutines.withTimeout(30000){(context.applicationContext as VaultApp).scope.coroutineContext[kotlinx.coroutines.Job]!!.children.toList().forEach {it.join()}} }
        val before=runBlocking {repo.snapshot()};val original=runBlocking {repo.fingerprint()}
        val source=before.entries.filter {it.idempotencyKey.startsWith("budget-dinner:")}.maxBy {it.occurredAt}
        val account=source.postings.single {p->p.signedMinor== -2500L&&before.accounts.any {it.id==p.accountId&&it.type=="ASSET"&&it.currency=="EUR"&&!it.archived}}.accountId
        check(source.postings.single {it.accountId=="food:EUR"}.signedMinor==2500L)
        val quote=before.fxSnapshots().single {it.id==source.fxSnapshotId};check(quote.perUsd.getValue(Currency.EUR).compareTo(java.math.BigDecimal.ONE)==0&&quote.perUsd.getValue(Currency.EGP).compareTo(java.math.BigDecimal("50"))==0)
        check(before.entries.filter {e->e.postings.any {it.accountId==account}&&!e.idempotencyKey.startsWith("opening:")}.map {it.id}==listOf(source.id))
        val id="000-f17-reader:$runId";check(before.documents.none {it.id==id})
        val title="F17 reader budget";check(before.docs("budgets").none {JSONObject(it.payload).optString("name")==title});val keys=setOf("setting:language","setting:theme","setting:privacyScreen","setting:appLock")
        val saved=before.documents.filter {it.id in keys}
        java.io.File(context.filesDir,"qa03-$runId-preimage.json").writeText(JSONObject().put("before",original).put("ownedBudgetId",id).put("sourceEntry",JsonCodec.entry(source)).put("settings",org.json.JSONArray(saved.map {JSONObject().put("id",it.id).put("kind",it.kind).put("payload",it.payload).put("updatedAt",it.updatedAt)})).toString(2))
        val results=org.json.JSONArray();var scenario:ActivityScenario<MainActivity>?=null
        fun clean(value:CharSequence?)=value?.toString()?.filterNot {it.code in 0x2066..0x2069||it.code==0x200e||it.code==0x200f}.orEmpty()
        fun label(node:AccessibilityNodeInfo?,name:String)=find(node){clean(it.text)==name||clean(it.contentDescription).lineSequence().any {line->line==name}}!=null
        fun text(node:AccessibilityNodeInfo?):String {
            if(node==null)return ""
            return (listOf(clean(node.text),clean(node.contentDescription))+(0 until node.childCount).map {text(node.getChild(it))}).filter {it.isNotBlank()}.distinct().joinToString(" | ")
        }
        var trace=org.json.JSONArray()
        fun walk(name:String,clickable:Boolean=true) {
            alt(KeyEvent.KEYCODE_DPAD_LEFT,control=true);waitFor("Reader first focus missing"){focus()!=null}
            repeat(80) {
                val node=checkNotNull(focus())
                trace.put(JSONObject().put("text",clean(node.text)).put("description",clean(node.contentDescription)).put("spoken",text(node)).put("state",node.stateDescription).put("clickable",node.isClickable).put("enabled",node.isEnabled).put("role",node.className).put("native",node.toString()).put("window",node.windowId))
                java.io.File(context.filesDir,"qa03-$runId-focus.json").writeText(trace.toString(2))
                if(label(node,name)&&(!clickable||node.isClickable&&node.isEnabled))return
                val previous=node
                automation.executeAndWaitForEvent({alt(KeyEvent.KEYCODE_DPAD_RIGHT)},{event->event.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&event.packageName?.toString()==context.packageName&&event.source?.let {it!=previous&&it==focus()}==true},5000)
            }
            error("Reader keyboard did not reach $name")
        }
        fun click(name:String){walk(name);alt(KeyEvent.KEYCODE_ENTER)}
        fun setupClick(name:String) {
            waitFor("Setup action missing: $name"){find(automation.rootInActiveWindow){it.isClickable&&label(it,name)}?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true}
        }
        var primaryFailure:Throwable?=null
        try {
            runBlocking {com.saldovault.app.integration.SavingsPlans(repo).budget(id,title,Money(100000,Currency.EGP),account,"food");repo.setting("privacyScreen","false");repo.setting("appLock","false")}
            scenario=ActivityScenario.launch(MainActivity::class.java)
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                runBlocking {repo.setting("language",language);repo.setting("theme",theme)}
                waitFor("Requested budget reader mode not observed") {
                    var ready=false;checkNotNull(scenario).onActivity {val state=androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java].state.value;ready=state?.setting("language","en")==language&&state.setting("theme","dark")==theme&&state.docs("budgets").any {row->row.id==id}};ready
                }
                val ar=language=="ar";fun tr(en:String,arabic:String)=if(ar)arabic else en
                fun sourceReady():Boolean {
                    val root=automation.rootInActiveWindow
                    return find(root){it.isHeading&&label(it,tr("Matching entries","المعاملات المطابقة"))}!=null&&find(root){clean(it.text)==tr("Net spending: ","صافي الإنفاق: ")+"1250 EGP"}!=null&&find(root){it.isClickable&&label(it,"-25 EUR")&&label(it,before.accounts.single {row->row.id==account}.name)}!=null
                }
                if(find(automation.rootInActiveWindow){it.isHeading&&clean(it.text)==tr("Budgets","الميزانيات")}==null) {
                    setupClick(tr("More","المزيد"));setupClick(tr("Budgets","الميزانيات"))
                }
                waitFor("Budget reader route not ready"){find(automation.rootInActiveWindow){it.isHeading&&clean(it.text)==tr("Budgets","الميزانيات")}!=null}
                automation.waitForIdle(100,5000)
                trace=org.json.JSONArray()
                val opener=tr("Budget history & graph","تاريخ الميزانية والرسم")+": "+title
                var prepared=false
                repeat((before.docs("budgets").size+1)*3) {
                    if(find(automation.rootInActiveWindow){it.isClickable&&it.isVisibleToUser&&label(it,opener)}!=null)prepared=true
                    if(!prepared) {
                        waitFor("Budget viewport could not advance to owned fixture") {
                            if(find(automation.rootInActiveWindow){it.isClickable&&it.isVisibleToUser&&label(it,opener)}!=null){prepared=true;true}
                            else find(automation.rootInActiveWindow){it.isScrollable}?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)==true
                        }
                        automation.waitForIdle(100,5000)
                    }
                }
                check(prepared){"Reader budget action not visible after viewport setup"}
                click(opener)
                waitFor("Budget heading missing"){find(automation.rootInActiveWindow){it.isHeading&&clean(it.text)==title}!=null}
                val window=checkNotNull(automation.rootInActiveWindow).windowId;trace=org.json.JSONArray()
                walk(tr("Month","الشهر"))
                val summary=(0 until trace.length()).map {trace.getJSONObject(it).getString("spoken")}
                val spend=summary.indexOfFirst {it.contains(tr("Net spending: ","صافي الإنفاق: "))&&it.contains("1250 EGP")}
                val overspend=summary.indexOfFirst {it.contains(tr("Over budget by ","تجاوز الميزانية بـ "))&&it.contains("250 EGP")}
                check(spend>=0&&overspend>spend&&overspend<summary.lastIndex){"Reader summary must precede Month: $summary"}
                click(tr("Matching entries","المعاملات المطابقة"))
                // The note can start below the enlarged viewport; actual reader traversal must bring its card into view.
                waitFor("Matching source amount not present"){sourceReady()}
                val matchingWindow=checkNotNull(automation.rootInActiveWindow).windowId
                check(matchingWindow!=window){"Matching entries must own a separate dialog window"}
                click(entryDisplayNote(source,ar))
                waitFor("Source details did not open"){find(automation.rootInActiveWindow){it.isHeading&&label(it,tr("Transaction details","تفاصيل المعاملة"))}!=null}
                check(find(automation.rootInActiveWindow){clean(it.text)=="-25 EUR"}!=null)
                click(tr("Done","تم"))
                waitFor("Reader source focus did not return"){automation.rootInActiveWindow?.windowId==matchingWindow&&focus()?.className=="android.widget.Button"&&label(focus(),source.note)&&label(focus(),"-25 EUR")}
                click(tr("Back","رجوع"))
                waitFor("Reader overview focus did not return to Matching entries"){automation.rootInActiveWindow?.windowId==window&&focus()?.isClickable==true&&label(focus(),tr("Matching entries","المعاملات المطابقة"))}
                click(tr("Month","الشهر"))
                val month=java.time.YearMonth.now(before.homeZone()).toString()
                waitFor("Current month lacks checked radio state"){find(automation.rootInActiveWindow){it.isCheckable&&it.isChecked&&label(it,month)}!=null}
                click(tr("Close","إغلاق"))
                waitFor("Month reader focus did not return"){automation.rootInActiveWindow?.windowId==window&&focus()?.contentDescription?.toString()==tr("Month","الشهر")&&focus()?.stateDescription?.toString()==month}
                click(tr("Daily cumulative spending values","قيم الإنفاق التراكمي اليومية"))
                val daily=java.time.LocalDate.now(before.homeZone()).toString()+" · 1250 EGP"
                click(daily)
                waitFor("Daily source amount not present"){sourceReady()}
                val savedBudget=runBlocking {repo.dao.document(id)!!}
                val invalid=JSONObject(savedBudget.payload);invalid.getJSONArray("rules").getJSONObject(0).put("target",0)
                runBlocking {repo.dao.document(savedBudget.copy(payload=invalid.toString()))}
                val unavailable=tr("Budget history is unavailable.","تاريخ الميزانية غير متاح.")
                waitFor("Reader did not observe unavailable history"){text(automation.rootInActiveWindow).contains(unavailable)}
                click(tr("Retry","إعادة المحاولة"))
                waitFor("Reader retry did not retain qualified failure"){text(automation.rootInActiveWindow).contains(unavailable)}
                runBlocking {repo.dao.document(savedBudget)}
                waitFor("Reader history did not recover original source amount"){sourceReady()}
                check(runBlocking {repo.dao.document(id)}==savedBudget)
                click(tr("Back","رجوع"))
                waitFor("Reader daily focus did not return"){automation.rootInActiveWindow?.windowId==window&&focus()?.isClickable==true&&label(focus(),daily)}
                alt(KeyEvent.KEYCODE_DPAD_RIGHT,control=true)
                waitFor("Reader last-item shortcut did not focus Done"){automation.rootInActiveWindow?.windowId==window&&focus()?.isClickable==true&&label(focus(),tr("Done","تم"))}
                alt(KeyEvent.KEYCODE_ENTER)
                waitFor("Reader focus did not return to budget opener"){label(focus(),opener)}
                val imageName="qa03-$runId-focus-$language-$theme-budgets.png";val image=checkNotNull(automation.takeScreenshot())
                try {java.io.File(context.filesDir,imageName).outputStream().use {check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it))}}finally {image.recycle()}
                results.put(JSONObject().put("language",language).put("theme",theme).put("fontScale",context.resources.configuration.fontScale).put("summaryBeforeConfiguration",true).put("sourceOpenedAndFocusReturned",true).put("overviewFocusReturned",true).put("monthRadioAndFocusReturned",true).put("dailySourceAndFocusReturned",true).put("sourceRecreatedAfterReload",true).put("openerFocusReturned",true).put("lastItemShortcutToDone",true).put("focusMoves",trace.length()).put("focusTrace",trace).put("focusImage",imageName))
                java.io.File(context.filesDir,"qa03-$runId-result.json").writeText(results.toString(2))
            }
        }catch(failure:Throwable){primaryFailure=failure;throw failure}finally {
            val cleanup=runCatching {
                runBlocking {repo.db.withTransaction {repo.dao.deleteDocument(id);keys.forEach {repo.dao.deleteDocument(it)};saved.forEach {repo.dao.document(it)}}}
                val after=runBlocking {repo.fingerprint()}
                java.io.File(context.filesDir,"qa03-$runId-wallet.json").writeText(JSONObject().put("before",original).put("after",after).put("walletUnchanged",original==after).toString(2))
                assertEquals("Budget reader changed original wallet",original,after)
            }.exceptionOrNull()
            val closure=runCatching {scenario?.close()}.exceptionOrNull()
            val failures=listOfNotNull(cleanup,closure)
            if(primaryFailure!=null)failures.forEach {primaryFailure.addSuppressed(it)}
            else if(failures.isNotEmpty()){failures.drop(1).forEach(failures.first()::addSuppressed);throw failures.first()}
        }
    }
}
