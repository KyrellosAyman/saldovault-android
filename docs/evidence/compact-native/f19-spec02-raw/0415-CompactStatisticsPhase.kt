package com.saldovault.app

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.RectF
import android.net.ConnectivityManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.WindowInsets
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.*
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate

/** Read-only Statistics journey on the exact original Compact wallet; only appearance rows are owned. */
class CompactStatisticsPhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private var scenario:ActivityScenario<MainActivity>?=null
    private lateinit var model:VaultModel
    private lateinit var folder:File
    private val observations=JSONArray()
    private var arabic=false
    private var dark=true
    private val mode get()="${if(arabic)"ar"else"en"}-${if(dark)"dark"else"light"}"
    private fun label(en:String,ar:String)=if(arabic)ar else en
    private fun document(row:DocumentRow)=JSONObject().put("id",row.id).put("kind",row.kind).put("payload",row.payload).put("updatedAt",row.updatedAt)
    private suspend fun rawWallet():JSONObject=repo.db.withTransaction {
        JSONObject().put("fingerprint",repo.fingerprint())
            .put("accounts",JSONArray(repo.dao.accounts().sortedBy { it.id }.map { a->JSONObject().put("id",a.id).put("name",a.name).put("currency",a.currency).put("type",a.type).put("archived",a.archived) }))
            .put("entries",JSONArray(repo.dao.entries().sortedBy { it.entry.id }.map { e->JSONObject().put("journal",JsonCodec.entry(e.domain()))
                .put("rawEntry",JSONObject().put("id",e.entry.id).put("idempotencyKey",e.entry.idempotencyKey).put("kind",e.entry.kind).put("occurredAt",e.entry.occurredAt).put("note",e.entry.note).put("fxId",e.entry.fxId?:JSONObject.NULL).put("evidenceId",e.entry.evidenceId?:JSONObject.NULL).put("reversesId",e.entry.reversesId?:JSONObject.NULL))
                .put("rawPostings",JSONArray(e.postings.sortedBy { it.id }.map { p->JSONObject().put("id",p.id).put("entryId",p.entryId).put("accountId",p.accountId).put("signedMinor",p.signedMinor).put("currency",p.currency).put("categoryId",p.categoryId?:JSONObject.NULL) })) }))
            .put("documents",JSONArray(repo.dao.documents().sortedBy { it.id }.map(::document)))
    }
    private fun write(name:String,value:JSONObject) {
        val file=File(folder,"$name.json");check(!file.exists());val text=value.toString(2)
        FileOutputStream(file).use { it.write(text.toByteArray(Charsets.UTF_8));it.fd.sync() };check(file.readText(Charsets.UTF_8)==text)
        val directory=android.system.Os.open(checkNotNull(file.parent),android.system.OsConstants.O_RDONLY,0)
        try { android.system.Os.fsync(directory) }finally { android.system.Os.close(directory) }
    }
    private fun frame(name:String) {
        val bitmap=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        try { val file=File(folder,"$name.png");check(!file.exists());FileOutputStream(file).use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it));it.fd.sync() } }finally { bitmap.recycle() }
    }
    private fun imeVisible():Boolean {
        instrumentation.uiAutomation.clearCache()
        return instrumentation.uiAutomation.windows.any { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }
    }
    private fun shell(command:String) {
        val bytes=ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
        assertTrue(String(bytes,Charsets.UTF_8),bytes.isEmpty());instrumentation.waitForIdleSync();ui.waitForIdle()
    }
    private fun geometry(target:SemanticsNodeInteraction):JSONObject {
        target.assertIsDisplayed();val n=target.fetchSemanticsNode();val at=n.positionOnScreen
        val visual=RectF(at.x,at.y,at.x+n.size.width,at.y+n.size.height);val root=n.boundsInRoot;val touch=n.touchBoundsInRoot
        val hit=RectF(at.x+touch.left-root.left,at.y+touch.top-root.top,at.x+touch.right-root.left,at.y+touch.bottom-root.top).apply { union(visual) }
        val automation=instrumentation.uiAutomation;automation.clearCache();val windows=automation.windows
        val window=windows.single { it.type==AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused&&it.isActive&&it.root?.packageName?.toString()==context.packageName }
        val native=Rect().also(window::getBoundsInScreen);var viewport=RectF();var focused=false
        checkNotNull(scenario).onActivity { a->val bounds=a.windowManager.currentWindowMetrics.bounds;val insets=a.window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout());viewport=RectF((bounds.left+insets.left).toFloat(),(bounds.top+insets.top).toFloat(),(bounds.right-insets.right).toFloat(),(bounds.bottom-insets.bottom).toFloat());focused=a.hasWindowFocus() }
        val dialog=generateSequence(n){it.parent}.any { isDialog().matches(it) }
        val ime=windows.filter { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }.map { Rect().also(it::getBoundsInScreen) };check(ime.size<=1)
        val complete=(focused||dialog)&&!visual.isEmpty&&root.width+0.5f>=n.size.width&&root.height+0.5f>=n.size.height&&RectF(native).contains(visual)&&viewport.contains(visual)
        return JSONObject().put("windowId",window.id).put("nativeWindow",native.toShortString()).put("viewport",viewport.toShortString()).put("visual",visual.toShortString()).put("touch",hit.toShortString()).put("boundsInRoot",root.toString()).put("size",n.size.toString())
            .put("activityFocused",focused).put("dialog",dialog).put("complete",complete).put("touchContained",RectF(native).contains(hit)&&viewport.contains(hit)).put("ime",JSONArray(ime.map { it.toShortString() })).put("touchClearOfIme",ime.all { hit.bottom<=it.top })
    }
    private fun reveal(target:SemanticsNodeInteraction) {
        ui.waitForIdle()
        if(runCatching { geometry(target).getBoolean("complete") }.getOrDefault(false))return
        if(generateSequence(target.fetchSemanticsNode().parent){it.parent}.any { it.config.getOrNull(SemanticsActions.ScrollBy)!=null }) {
            observations.put(JSONObject().put("case",mode).put("preparation","Compose performScrollTo; activation is a subsequent OS tap"));target.performScrollTo();ui.waitForIdle()
        }
    }
    private fun tap(target:SemanticsNodeInteraction,name:String) {
        check(!imeVisible());reveal(target);target.assertIsEnabled();var box=JSONObject();var signature="";var since=0L
        ui.waitUntil(10000) { box=geometry(target);val next=box.toString();if(next!=signature){signature=next;since=SystemClock.elapsedRealtime();false}else SystemClock.elapsedRealtime()-since>=100 }
        observations.put(box.put("case","$mode-$name").put("routing","OS input tap"));check(box.getBoolean("complete")&&box.getBoolean("touchContained")&&box.getBoolean("touchClearOfIme"))
        val n=target.fetchSemanticsNode();val density=n.layoutInfo.density.density;assertTrue("$name target below48dp",n.touchBoundsInRoot.width+0.5f>=48*density&&n.touchBoundsInRoot.height+0.5f>=48*density)
        shell("input tap ${(n.positionOnScreen.x+n.size.width/2).toInt()} ${(n.positionOnScreen.y+n.size.height/2).toInt()}")
    }
    private fun totals(stage:String) {
        check(!imeVisible())
        for((index,value)in listOf(0L,1250L,-1250L).withIndex()) {
            val target=ui.onNodeWithTag("report-amount-$index",useUnmergedTree=true);val expected=money(value,Currency.EGP)
            target.assertTextEquals(expected);reveal(target);val box=geometry(target);val semantic=target.fetchSemanticsNode();val layouts=mutableListOf<TextLayoutResult>()
            target.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)};val raw=layouts.single();val input=raw.layoutInput;check(input.softWrap&&raw.size==semantic.size)
            val intrinsics=MultiParagraphIntrinsics(input.text,resolveDefaults(input.style,input.layoutDirection),input.placeholders,input.density,input.fontFamilyResolver)
            val intrinsicWidth=kotlin.math.ceil(intrinsics.maxIntrinsicWidth.toDouble()).toInt().coerceIn(input.constraints.minWidth,input.constraints.maxWidth);val width=raw.size.width
            // shortcut: use only the house-calibrated intrinsic/full-width allocations, recalibrate before admitting other widths.
            check(width==intrinsicWidth||width==input.constraints.maxWidth)
            val constraints=input.constraints.copy(minWidth=0,maxWidth=width);val paint=TextLayoutResult(input,MultiParagraph(intrinsics,constraints,input.maxLines,input.overflow),raw.size)
            val full=box.getBoolean("complete")&&input.text.text==expected&&!paint.didOverflowWidth&&!paint.didOverflowHeight&&paint.lineCount==1&&paint.getLineEnd(0,true)==expected.length&&!paint.isLineEllipsized(0)&&paint.getLineLeft(0)>=-0.5f&&paint.getLineRight(0)<=paint.size.width+0.5f&&paint.getLineBottom(0)<=paint.size.height+0.5f
            observations.put(box.put("case","$mode-$stage-amount-$index").put("expected",expected).put("actual",input.text.text).put("full",full).put("rawParagraphWidth",raw.multiParagraph.width).put("rawDidOverflowWidth",raw.didOverflowWidth).put("rawDidOverflowHeight",raw.didOverflowHeight).put("paintWidth",width).put("inputConstraints",input.constraints.toString()).put("paintConstraints",constraints.toString()).put("resolvedMaxIntrinsicWidth",intrinsics.maxIntrinsicWidth).put("didOverflowWidth",paint.didOverflowWidth).put("didOverflowHeight",paint.didOverflowHeight).put("lineCount",paint.lineCount))
            frame("$mode-$stage-amount-$index");assertTrue("$mode/$stage/amount$index clipped or outside native viewport",full)
        }
    }
    private fun account()=ui.onNode(hasText(label("Account","الحساب")) and hasClickAction())
    private fun collapsed()=ui.onNodeWithTag("report-filters").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,label("Collapsed","مطوية")))
    @Test fun originalWalletStatisticsScopeSurvivesRecreationAndTabsInFourModes() {
        check(Build.VERSION.SDK_INT==36&&"x86_64" in Build.SUPPORTED_ABIS&&Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val font=context.resources.configuration.fontScale;check(font in listOf(1f,2f))
        check(context.getSystemService(ConnectivityManager::class.java).activeNetwork==null)
        check(context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).isEmpty())
        fun denied(){for(permission in listOf(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS))assertNotEquals(permission,PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(permission))};denied()
        runBlocking { withTimeout(20000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }} }
        val wallet=runBlocking { repo.snapshot() };val bank=wallet.userAccounts().single();val expense=wallet.entries.single { it.kind==EntryKind.EXPENSE }
        assertEquals(34,wallet.accounts.size);assertEquals(2,wallet.entries.size);assertEquals(14,wallet.documents.size)
        assertEquals("Compact bank",bank.name);assertEquals("EGP",bank.currency);assertEquals("ASSET",bank.type);assertFalse(bank.archived);assertEquals(8750L,wallet.balance(bank.id))
        assertEquals(listOf(Posting(bank.id,10000,Currency.EGP),Posting("equity:EGP",-10000,Currency.EGP)).sortedBy { it.accountId },wallet.entries.single { it.kind==EntryKind.OPENING }.postings.sortedBy { it.accountId })
        assertEquals(listOf(Posting(bank.id,-1250,Currency.EGP),Posting("food:EGP",1250,Currency.EGP,"food:EGP")).sortedBy { it.accountId },expense.postings.sortedBy { it.accountId })
        check(wallet.setting("currency","EGP")=="EGP"&&wallet.setting("appLock","false")=="false"&&wallet.setting("privacyScreen","true")=="false"&&wallet.setting("hideAmounts","false")=="false")
        for(kind in listOf("fx","source","candidate","voice","voicechunk","recurring","occurrence","notice","cursor","entrymeta"))check(wallet.docs(kind).isEmpty())
        val voice=File(context.noBackupFilesDir,"voice");check(!voice.exists()||voice.walkTopDown().none { it.isFile })
        val today=LocalDate.now(wallet.homeZone());val first=today.withDayOfMonth(1);val expenseDay=expense.occurredAt.atZone(wallet.homeZone()).toLocalDate()
        check(expenseDay in first..today) { "Original expense is outside the default home-month-to-today report; refusing before preference mutation" }
        for(scope in listOf(ReportScope(first,today),ReportScope(expenseDay,expenseDay,bank.id))) {
            val income=FinancialReports.total(wallet.accounts.map { it.domain() },wallet.entries,wallet.fxSnapshots(),AccountType.INCOME,Currency.EGP,scope,wallet.homeZone())
            val spending=FinancialReports.total(wallet.accounts.map { it.domain() },wallet.entries,wallet.fxSnapshots(),AccountType.EXPENSE,Currency.EGP,scope,wallet.homeZone())
            check(income.complete&&spending.complete);assertEquals(0L,income.amount.minor);assertEquals(1250L,spending.amount.minor)
        }
        val evaluation=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,24}").matches(evaluation))
        folder=File(context.filesDir,"qa-compact-statistics/$evaluation");check(!folder.exists()&&folder.mkdirs())
        var appearance=emptyMap<String,DocumentRow?>()
        val original=runBlocking { repo.db.withTransaction { appearance=listOf("language","theme").associateWith { repo.dao.document("setting:$it") };rawWallet() } }
        assertEquals("09d83781d4e1f6adbee8f4099d2ab38f10b44848034a791e75dc1f2a7bb37a4d",original.getString("fingerprint"))
        assertEquals(4,original.getJSONArray("entries").objects().sumOf { it.getJSONArray("rawPostings").length() })
        write("before",original)
        write("preimage",JSONObject().put("evaluationLabel",evaluation).put("fontScale",font).put("rawWallet",original).put("homeZone",wallet.homeZone().id).put("defaultFrom",first.toString()).put("defaultThrough",today.toString()).put("expenseDay",expenseDay.toString()).put("appearance",JSONArray(appearance.map { (key,row)->JSONObject().put("key",key).put("absent",row==null).put("row",row?.let(::document)?:JSONObject.NULL) })))
        val automation=instrumentation.uiAutomation;val flags=automation.serviceInfo.flags;var primary:Throwable?=null
        try {
            automation.serviceInfo=automation.serviceInfo.apply { this.flags=this.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
            for(ar in listOf(false,true))for(isDark in listOf(true,false)) {
                arabic=ar;dark=isDark
                runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",if(isDark)"dark"else"light") }
                scenario=ActivityScenario.launch(MainActivity::class.java);checkNotNull(scenario).onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
                ui.waitUntil(120000){ui.onAllNodesWithTag("nav-stats").fetchSemanticsNodes().isNotEmpty()&&model.state.value?.setting("language","en")== (if(ar)"ar"else"en")&&model.state.value?.setting("theme","dark")== (if(isDark)"dark"else"light")}
                tap(ui.onNodeWithTag("nav-stats"),"open-statistics");ui.onNodeWithTag("nav-stats").assertIsSelected()
                collapsed();ui.onNodeWithText(label("Income & spending","الدخل والإنفاق")).assertExists();ui.onNodeWithTag("report-period").assertTextEquals("$first · $today");ui.onNodeWithTag("report-active-filters").assertDoesNotExist()
                frame("$mode-before");totals("default")
                tap(ui.onNodeWithTag("report-filters"),"open-filters");tap(account(),"open-account")
                tap(ui.onNode(hasText(bank.name+" · "+bank.currency) and hasClickAction() and hasAnyAncestor(isDialog())),"select-original-bank")
                for(field in listOf(label("From · YYYY-MM-DD","من · سنة-شهر-يوم"),label("Through · YYYY-MM-DD","حتى · سنة-شهر-يوم"))) {
                    observations.put(JSONObject().put("case","$mode-date-input").put("routing","Compose test text replacement and IME action; no financial save").put("field",field).put("value",expenseDay.toString()))
                    ui.onNodeWithText(field).performScrollTo().performTextReplacement(expenseDay.toString());ui.onNodeWithText(field).performImeAction()
                }
                fun imePreparation(stage:String) {
                    var visible:Boolean?=null
                    checkNotNull(scenario).onActivity { visible=it.window.decorView.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) }
                    automation.clearCache()
                    val windows=automation.windows.filter { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }.map { window->JSONObject().put("windowId",window.id).put("bounds",Rect().also(window::getBoundsInScreen).toShortString()).put("active",window.isActive).put("focused",window.isFocused).put("package",window.root?.packageName?.toString()?:JSONObject.NULL) }
                    val selected=ui.onAllNodesWithTag("nav-stats").fetchSemanticsNodes().singleOrNull()?.config?.getOrNull(SemanticsProperties.Selected)
                    observations.put(JSONObject().put("case","$mode-date-ime-$stage").put("routing","Platform window insets hide; test preparation after Compose date input, not OS user navigation").put("activityImeVisible",visible?:JSONObject.NULL).put("nativeImeWindows",JSONArray(windows)).put("navStatsSelected",selected?:JSONObject.NULL))
                    ui.onNodeWithTag("nav-stats").assertIsSelected()
                }
                imePreparation("before-hide")
                checkNotNull(scenario).onActivity { checkNotNull(it.window.insetsController).hide(WindowInsets.Type.ime()) }
                imePreparation("after-hide")
                ui.waitUntil(10000){!imeVisible()}
                imePreparation("after-settled")
                tap(ui.onNodeWithTag("report-filters"),"hide-filters")
                fun scope(){collapsed();ui.onNodeWithTag("report-period").assertTextEquals("$expenseDay · $expenseDay");ui.onNodeWithTag("report-active-filters").assertTextEquals(bank.name+" · "+bank.currency)}
                scope();totals("scoped")
                checkNotNull(scenario).recreate();checkNotNull(scenario).onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
                ui.waitUntil(30000){ui.onAllNodesWithTag("report-period").fetchSemanticsNodes().isNotEmpty()};scope();totals("recreated")
                tap(ui.onNodeWithTag("nav-home"),"leave-statistics");tap(ui.onNodeWithTag("nav-stats"),"return-statistics");scope();totals("tab-return")
                tap(ui.onNodeWithTag("report-filters"),"reopen-filters");tap(account(),"reopen-account")
                tap(ui.onNode(hasText(label("Close","إغلاق")) and hasClickAction() and hasAnyAncestor(isDialog())),"cancel-account-choice")
                ui.waitUntil(10000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()};val focus=geometry(account());check(focus.getBoolean("complete")&&focus.getBoolean("activityFocused"))
                observations.put(focus.put("case","$mode-account-dialog-return").put("focusContract","Owned focused native Activity window; opener semantic focus recorded separately").put("openerFocused",account().fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused)?:JSONObject.NULL))
                tap(ui.onNodeWithTag("report-filters"),"close-filters-after-cancel");scope();frame("$mode-after")
                check(!imeVisible());checkNotNull(scenario).close();scenario=null
            }
            write("observations",JSONObject().put("fontScale",font).put("modes",4).put("observations",observations))
        }catch(t:Throwable){primary=t;runCatching { write("failure",JSONObject().put("failure",t.stackTraceToString()).put("observations",observations)) }.exceptionOrNull()?.let(t::addSuppressed);if(scenario!=null)runCatching { frame("failure") }.exceptionOrNull()?.let(t::addSuppressed);throw t}
        finally {
            var cleanup:Throwable?=null;fun attempt(body:()->Unit){try{body()}catch(t:Throwable){if(cleanup==null)cleanup=t else cleanup!!.addSuppressed(t)}}
            attempt { runBlocking { repo.db.withTransaction { for((key,row)in appearance)if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) } } }
            attempt { val after=runBlocking { rawWallet() };val exact=listOf("accounts","entries","documents").all { original.getJSONArray(it).toString()==after.getJSONArray(it).toString() };write("guard",JSONObject().put("beforeFingerprint",original.getString("fingerprint")).put("after",after).put("rawRowsUnchanged",exact));assertTrue("Original raw wallet/preferences changed",exact);assertEquals(original.getString("fingerprint"),after.getString("fingerprint"));denied();check(context.getSystemService(ConnectivityManager::class.java).activeNetwork==null);check(!voice.exists()||voice.walkTopDown().none { it.isFile }) }
            attempt { if(scenario!=null){if(imeVisible())shell("input keyevent 4");checkNotNull(scenario).close();scenario=null} }
            attempt { automation.serviceInfo=automation.serviceInfo.apply { this.flags=flags } }
            cleanup?.let { if(primary==null)throw it else primary!!.addSuppressed(it) }
        }
    }
}
