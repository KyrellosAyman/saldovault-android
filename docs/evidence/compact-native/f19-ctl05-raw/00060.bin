package com.saldovault.app

import android.Manifest
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Rect
import android.graphics.RectF
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

/** One-shot, actual typed capture observation; a target miss is a valid measured result. */
class FullTypedCaptureJourneyPhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private var originalAutomationFlags:Int?=null
    @Before fun retrieveWindows() {
        val automation=instrumentation.uiAutomation;originalAutomationFlags=automation.serviceInfo.flags
        automation.serviceInfo=automation.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
    }
    @After fun restoreWindows() { originalAutomationFlags?.let { original->instrumentation.uiAutomation.let { it.serviceInfo=it.serviceInfo.apply { flags=original } } } }
    private fun shell(command:String) {
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { val output=it.readBytes();assertTrue(String(output),output.isEmpty()) }
        instrumentation.waitForIdleSync();ui.waitForIdle();instrumentation.uiAutomation.waitForIdle(500,5000)
    }
    private fun imeBounds():Rect? {
        check(instrumentation.uiAutomation.serviceInfo.flags and AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS!=0) { "Native window capability is not enabled" }
        val windows=instrumentation.uiAutomation.windows.filter { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }.map { Rect().also(it::getBoundsInScreen) }.filterNot { it.isEmpty }
        check(windows.size<=1) { "Ambiguous native IME windows: $windows" };return windows.singleOrNull()
    }
    private data class Geometry(val visual:RectF,val touch:RectF,val ime:Rect?,val application:Rect?,val appWindow:JSONObject?,val windows:JSONArray,val width:Int,val height:Int) {
        val inFocusedApplication get()=application!=null&&!application.isEmpty&&application.left>=0&&application.top>=0&&application.right<=width&&application.bottom<=height&&RectF(application).contains(visual)
        val clear get()=!visual.isEmpty&&!touch.isEmpty&&touch.left>=0&&touch.top>=0&&touch.right<=width&&touch.bottom<=height&&
            inFocusedApplication&&(ime==null||(ime.left>=0&&ime.top>=0&&ime.right<=width&&ime.bottom<=height&&touch.bottom<=ime.top))
        fun json()=JSONObject().put("visual",JSONArray(listOf(visual.left,visual.top,visual.right,visual.bottom))).put("touch",JSONArray(listOf(touch.left,touch.top,touch.right,touch.bottom)))
            .put("ime",ime?.let { JSONArray(listOf(it.left,it.top,it.right,it.bottom)) }?:JSONObject.NULL).put("screenWidth",width).put("screenHeight",height).put("clearOfIme",clear)
            .put("focusedApplication",appWindow?:JSONObject.NULL).put("insideFocusedApplication",inFocusedApplication).put("nativeWindows",windows)
    }
    private fun geometry(node:SemanticsNodeInteraction):Geometry {
        val semantic=node.fetchSemanticsNode();val at=semantic.positionOnScreen
        val visual=RectF(at.x,at.y,at.x+semantic.size.width,at.y+semantic.size.height)
        val expanded=semantic.touchBoundsInRoot;val root=semantic.boundsInRoot
        val touch=RectF(at.x+expanded.left-root.left,at.y+expanded.top-root.top,at.x+expanded.right-root.left,at.y+expanded.bottom-root.top).apply { union(visual) }
        val automation=instrumentation.uiAutomation;if(Build.VERSION.SDK_INT>=34)automation.clearCache()
        val windows=automation.windows
        fun metadata(window:AccessibilityWindowInfo):JSONObject {
            val bounds=Rect().also(window::getBoundsInScreen)
            return JSONObject().put("id",window.id).put("type",window.type).put("focused",window.isFocused).put("active",window.isActive)
                .put("package",window.root?.packageName?.toString()?:JSONObject.NULL).put("bounds",JSONArray(listOf(bounds.left,bounds.top,bounds.right,bounds.bottom)))
        }
        val focused=windows.singleOrNull { it.type==AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused&&it.root?.packageName?.toString()==context.packageName }
        val application=focused?.let { Rect().also(it::getBoundsInScreen) }
        return Geometry(visual,touch,imeBounds(),application,focused?.let(::metadata),JSONArray(windows.map(::metadata)),context.resources.displayMetrics.widthPixels,context.resources.displayMetrics.heightPixels)
    }
    private fun nativeTap(node:SemanticsNodeInteraction,before:(Geometry)->Unit = {}):Geometry {
        node.assertIsDisplayed().assertIsEnabled();val g=geometry(node);assertTrue("Physical click target is occluded, outside screen or outside the unique focused application: ${g.json()}",g.clear)
        before(g)
        shell("input tap ${g.visual.centerX().toInt()} ${g.visual.centerY().toInt()}");return g
    }
    private fun guardBlank(language:String):String {
        require(language in listOf("en","ar"));check(Build.VERSION.SDK_INT>=30&&Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE!=0)
        for(p in listOf(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS))assertNotEquals(p,PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(p))
        assertEquals(language,runBlocking { repo.snapshot().setting("language","en") });return runBlocking { repo.fingerprint() }
    }
    private fun observationFolder(prefix:String):File {
        val name=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,24}").matches(name))
        return File(context.filesDir,"$prefix/$name").also { check(!it.exists()&&it.mkdirs()) }
    }
    private fun export(folder:File,name:String)=runBlocking {
        val bytes=repo.exportJson();try { File(folder,"$name.json").writeBytes(bytes) }finally { bytes.fill(0) }
    }
    private fun screenshot(folder:File,name:String) {
        val file=File(folder,"$name.png");check(!file.exists());val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        try { file.outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
    }
    private fun finishBlank(folder:File,name:String,report:JSONObject,scenario:ActivityScenario<MainActivity>,fingerprint:String) {
        try { scenario.close() }finally {
            val after=runBlocking { repo.fingerprint() };report.put("beforeFingerprint",fingerprint).put("afterFingerprint",after).put("walletUnchanged",fingerprint==after)
            try { File(folder,name).writeText(report.toString(2)) }finally { assertEquals("Blank capture changed the whole wallet",fingerprint,after) }
        }
    }
    @Test fun quickEntryReadyWithoutScrollingOrFocusTap() {
        val language=requireNotNull(InstrumentationRegistry.getArguments().getString("qaLanguage"));val fingerprint=guardBlank(language)
        val folder=observationFolder("qa-capture-focus");val report=JSONObject().put("language",language).put("passed",false).put("minimumTargetPx",48*context.resources.displayMetrics.density).put("routing","awaited UiAutomation shell input");val samples=JSONArray();report.put("samples",samples)
        val scenario=ActivityScenario.launch(MainActivity::class.java)
        try {
            ui.waitUntil(30000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
            screenshot(folder,"records-start")
            report.put("quickTap",nativeTap(ui.onNodeWithText(if(language=="ar")"إدخال سريع"else"Quick entry",substring=false)).json())
            val field=ui.onNodeWithText(if(language=="ar")"عربي + English"else"Arabic + English")
            field.assertIsDisplayed().assertIsFocused();report.put("fontScale",field.fetchSemanticsNode().layoutInfo.density.fontScale)
            ui.waitUntil(10000){imeBounds()!=null}
            val typed=InstrumentationRegistry.getArguments().getString("qaTypedDraft")=="true"
            report.put("typedDraft",typed)
            if(typed)field.performTextInput(if(language=="ar")"دفعت ٢٣.٥٤ جنيه للغداء من Compact bank"else"Paid EGP 23.53 for lunch with Compact bank")
            val save=ui.onNode(hasText(if(language=="ar")"حفظ"else"Save") and hasClickAction())
            val cancel=ui.onNode(hasText(if(language=="ar")"إلغاء"else"Cancel") and hasClickAction())
            var previous:String?=null;var stableAt=0L
            ui.waitUntil(10000) {
                val controls=listOf(save,cancel).map(::geometry);val sample=JSONArray(controls.map { it.json() });val signature=sample.toString()
                val valid=controls.all { it.ime!=null&&it.clear&&it.touch.width()+0.5f>=48*context.resources.displayMetrics.density&&it.touch.height()+0.5f>=48*context.resources.displayMetrics.density }
                if(previous!=signature){previous=signature;stableAt=SystemClock.elapsedRealtime();samples.put(sample);false}
                else if(valid&&SystemClock.elapsedRealtime()-stableAt>=100){samples.put(sample);true}else false
            }
            screenshot(folder,"ready-input")
            report.put("cancelTap",nativeTap(cancel).json())
            ui.waitUntil(10000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
            report.put("passed",true).put("stableSamples",2)
        }catch(failure:Throwable) { report.put("failure",failure.toString());runCatching { screenshot(folder,"failure") }.exceptionOrNull()?.let(failure::addSuppressed);throw failure
        }finally { finishBlank(folder,"geometry.json",report,scenario,fingerprint) }
    }
    @Test fun captureBackDismissesKeyboardThenEditorWithoutPosting() {
        val language=requireNotNull(InstrumentationRegistry.getArguments().getString("qaLanguage"));val fingerprint=guardBlank(language);val folder=observationFolder("qa-capture-back")
        val report=JSONObject().put("language",language).put("passed",false).put("routing","awaited UiAutomation shell input");val draft=if(language=="ar")"مسودة غير محفوظة"else"Unposted capture draft"
        val scenario=ActivityScenario.launch(MainActivity::class.java)
        try {
            ui.waitUntil(30000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()};nativeTap(ui.onNodeWithText(if(language=="ar")"إدخال سريع"else"Quick entry",substring=false))
            val field=ui.onNodeWithText(if(language=="ar")"عربي + English"else"Arabic + English");field.assertIsFocused();report.put("fontScale",field.fetchSemanticsNode().layoutInfo.density.fontScale);field.performTextInput(draft)
            ui.waitUntil(10000){imeBounds()!=null};report.put("beforeBack",geometry(field).json());screenshot(folder,"draft-keyboard")
            shell("input keyevent 4");ui.waitUntil(10000){imeBounds()==null};field.assertExists().assertTextContains(draft);assertTrue(ui.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty());screenshot(folder,"keyboard-dismissed")
            shell("input keyevent 4");ui.waitUntil(10000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()};ui.onNodeWithTag("nav-home").assertIsSelected()
            assertEquals(fingerprint,runBlocking { repo.fingerprint() });report.put("passed",true).put("backActions",2).put("draftSurvivedFirstBack",true).put("fingerprintUnchanged",true);screenshot(folder,"records-return")
        }catch(failure:Throwable) { report.put("failure",failure.toString());runCatching { screenshot(folder,"failure") }.exceptionOrNull()?.let(failure::addSuppressed);throw failure
        }finally { finishBlank(folder,"readback.json",report,scenario,fingerprint) }
    }
    @Test fun measureFullTypedPurchase() {
        val arguments=InstrumentationRegistry.getArguments();val language=requireNotNull(arguments.getString("qaLanguage"));require(language in listOf("en","ar"))
        val name=requireNotNull(arguments.getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,24}").matches(name))
        fun label(en:String,ar:String)=if(language=="ar")ar else en
        val minor=(arguments.getString("purchaseMinor")?:"2351").toLong();require(minor in 2351L..2354L)
        val amount="23.${minor-2300}";val arabicAmount=when(minor){2351L->"٢٣.٥١";2352L->"٢٣.٥٢";2353L->"٢٣.٥٣";else->"٢٣.٥٤"}
        val phrase=label("Paid EGP $amount for lunch with Compact bank","دفعت $arabicAmount جنيه للغداء من Compact bank")
        check(Build.VERSION.SDK_INT>=30&&Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE!=0)
        fun denied() { for(p in listOf(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS))assertNotEquals(p,PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(p)) }
        denied();val before=runBlocking { repo.snapshot() };val account=before.userAccounts().single()
        assertEquals("Compact bank",account.name);assertEquals("EGP",account.currency);assertEquals("ASSET",account.type);assertFalse(account.archived)
        assertEquals(language,before.setting("language","en"));check(before.setting("appLock","false")=="false"&&before.setting("privacyScreen","true")=="false")
        assertEquals(8750L,before.balance(account.id));check(before.docs("candidate").isEmpty())
        assertEquals(listOf(Posting(account.id,10000,Currency.EGP),Posting("equity:EGP",-10000,Currency.EGP)).sortedBy { it.accountId },before.entries.single { it.kind==EntryKind.OPENING }.postings.sortedBy { it.accountId })
        assertEquals(listOf(Posting(account.id,-1250,Currency.EGP),Posting("food:EGP",1250,Currency.EGP,"food:EGP")).sortedBy { it.accountId },before.entries.single { it.kind==EntryKind.EXPENSE&&it.postings.any { p->p.accountId==account.id&&p.signedMinor== -1250L } }.postings.sortedBy { it.accountId })
        val instrument=JSONObject(before.docs("instrument").single().payload);assertEquals(account.id,instrument.getString("account"));assertEquals("DEBIT",instrument.getString("method"))
        val prior=JSONObject(File(context.filesDir,"qa-reviewed-capture-fixture/fixture.json").readText());val fixtureLanguage=prior.getString("language");require(fixtureLanguage in listOf("en","ar"))
        val expense=JsonCodec.readEntry(prior.getJSONObject("postedExpense"));val reversal=before.entries.single { it.id==prior.getString("reversalId") }
        assertEquals(EntryKind.EXPENSE,expense.kind);assertEquals(listOf(Posting(account.id,-2350,Currency.EGP),Posting("food:EGP",2350,Currency.EGP,"food:EGP")).sortedBy { it.accountId },expense.postings.sortedBy { it.accountId })
        assertEquals(expense.id,reversal.reversesId);assertEquals(EntryKind.REVERSAL,reversal.kind);assertEquals(expense.evidenceId,reversal.evidenceId)
        assertEquals(expense.postings.map { it.copy(signedMinor=Math.negateExact(it.signedMinor)) }.sortedBy { it.accountId },reversal.postings.sortedBy { it.accountId })
        val base=prior.getJSONObject("before").getJSONArray("entries").objects().map(JsonCodec::readEntry)+expense+reversal;val baseIds=base.map { it.id }.toSet()
        assertEquals(4,base.size);assertEquals(base.sortedBy { it.id },before.entries.filter { it.id in baseIds }.sortedBy { it.id })
        val extra=before.entries.filter { it.id !in baseIds };val paired=mutableSetOf<String>()
        fun expensePostings(value:Long)=listOf(Posting(account.id,-value,Currency.EGP),Posting("food:EGP",value,Currency.EGP,"food:EGP")).sortedBy { it.accountId }
        fun opposite(original:JournalEntry)=original.postings.map { it.copy(signedMinor=Math.negateExact(it.signedMinor)) }.sortedBy { it.accountId }
        for(entry in extra.filter { it.kind==EntryKind.EXPENSE }) {
            val value=Math.negateExact(entry.postings.single { it.accountId==account.id }.signedMinor);require(value in 2351L..2354L);assertEquals(expensePostings(value),entry.postings.sortedBy { it.accountId })
            val evidence=before.docs("source").single { it.id==entry.evidenceId };assertEquals(Digits.normalize(JSONObject(evidence.payload).getString("text")),entry.note)
            assertEquals("candidate:${evidence.id}:0",entry.idempotencyKey)
            val undo=extra.single { it.reversesId==entry.id };assertEquals(EntryKind.REVERSAL,undo.kind);assertEquals("reverse:${entry.id}",undo.idempotencyKey)
            assertEquals(entry.evidenceId,undo.evidenceId);assertEquals(opposite(entry),undo.postings.sortedBy { it.accountId });paired+=entry.id;paired+=undo.id
        }
        assertEquals(extra.map { it.id }.toSet(),paired)
        check(before.docs("source").size>=2)
        val known=prior.getJSONObject("source");assertEquals(DocumentRow(known.getString("id"),known.getString("kind"),known.getString("payload"),known.getLong("updatedAt")),before.docs("source").single { it.id==known.getString("id") })
        val missing=before.docs("source").single { JSONObject(it.payload).optString("sourceId")=="manual-text:compact-missing-$fixtureLanguage" }
        assertEquals(if(fixtureLanguage=="ar")"دفعت ٢٣.٥٠ جنيه للغداء"else"Paid EGP 23.50 for lunch",JSONObject(missing.payload).getString("text"))
        check(before.docs("source").none { JSONObject(it.payload).optString("text")==phrase }) { "Never replay this source" }
        val allowedTyped=listOf("Paid EGP 23.51 for lunch with Compact bank","Paid EGP 23.52 for lunch with Compact bank","Paid EGP 23.53 for lunch with Compact bank","Paid EGP 23.54 for lunch with Compact bank",
            "دفعت ٢٣.٥١ جنيه للغداء من Compact bank","دفعت ٢٣.٥٢ جنيه للغداء من Compact bank","دفعت ٢٣.٥٣ جنيه للغداء من Compact bank","دفعت ٢٣.٥٤ جنيه للغداء من Compact bank")
        before.docs("source").filter { it.id !in setOf(known.getString("id"),missing.id) }.forEach { val raw=JSONObject(it.payload);require(raw.getString("text") in allowedTyped);check(raw.getString("sourceId").startsWith("manual-text:")) }
        val folder=File(context.filesDir,"qa-full-typed-capture/$name");val once=File(context.filesDir,"qa-full-typed-capture-$language-$minor.json")
        check(!folder.exists()&&!once.exists()) { "Observation or one-shot fixture already exists; preserve interrupted evidence" };check(folder.mkdirs())
        val report=JSONObject().put("language",language).put("financialFixtureLanguage",fixtureLanguage).put("purchaseMinor",minor).put("completed",false).put("targetActions",3).put("confirmed",false)
            .put("gestureRouting","awaited UiAutomation shell input; global visual target inside unique focused application window; full touch bounds checked against native IME window")
            .put("scope","Automated formative full typed capture from Records through explicit confirmation when within three actions, otherwise saved capture plus prospective Confirm. Typed characters excluded; actual focus taps,swipes and keyboard dismissal counted. Subsequent visible reversal or Ignore excluded. Not a human study.")
            .put("beforeFingerprint",runBlocking { repo.fingerprint() });val actions=JSONArray();report.put("actions",actions)
        export(folder,"before");once.writeText(JSONObject().put("evaluationLabel",name).put("beforeFingerprint",report.getString("beforeFingerprint")).toString(2));File(folder,"observation.json").writeText(report.toString(2))
        var count=0;var swipes=0;val started=SystemClock.elapsedRealtime();val scenario=ActivityScenario.launch(MainActivity::class.java)
        fun record(kind:String,control:String,budget:Boolean=true,physical:JSONObject?=null) { if(budget)count++;actions.put(JSONObject().put("kind",kind).put("control",control).put("budget",budget).put("physical",physical).put("elapsedMs",SystemClock.elapsedRealtime()-started)) }
        fun reveal(node:SemanticsNodeInteraction,budget:Boolean=true) {
            while(!runCatching { node.assertIsDisplayed();check(geometry(node).clear) }.isSuccess) {
                check(swipes++<8) { "Refuse more than eight native swipes" }
                val scroll=SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
                val viewport=ui.onAllNodes(if(ui.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty())scroll and hasAnyAncestor(isDialog())else scroll).fetchSemanticsNodes().filter { it.boundsInRoot.width>0&&it.boundsInRoot.height>0 }.maxBy { it.boundsInRoot.width*it.boundsInRoot.height }
                val global=geometry(ui.onNode(SemanticsMatcher("Visible scroll viewport"){it.id==viewport.id}))
                val application=requireNotNull(global.application) { "No unique focused application for swipe: ${global.json()}" }
                val area=RectF(global.visual);check(area.intersect(RectF(application))&&area.intersect(0f,0f,global.width.toFloat(),(global.ime?.top?:global.height).toFloat())&&area.width()>2&&area.height()>24) { "No native application swipe viewport above IME: ${global.json()}" }
                record("swipeUp",area.toString(),budget,global.json().put("gestureViewport",area.toString()))
                shell("input swipe ${area.centerX().toInt()} ${(area.top+area.height()*0.8f).toInt()} ${area.centerX().toInt()} ${(area.top+area.height()*0.2f).toInt()} 300")
            }
        }
        fun tap(node:SemanticsNodeInteraction,name:String,budget:Boolean=true) { nativeTap(node) { record("tap",name,budget,it.json()) } }
        fun unchanged(state:VaultState,extra:Set<String>,added:List<JournalEntry> = emptyList(),balance:Long=8750L) {
            val ids=added.map { it.id }.toSet();assertEquals(before.accounts.sortedBy { it.id },state.accounts.sortedBy { it.id });assertEquals(before.entries.sortedBy { it.id },state.entries.filter { it.id !in ids }.sortedBy { it.id })
            assertEquals(added.sortedBy { it.id },state.entries.filter { it.id in ids }.sortedBy { it.id });assertEquals(ids,state.entries.map { it.id }.toSet()-before.entries.map { it.id }.toSet())
            assertEquals(before.documents.sortedBy { it.id },state.documents.filter { it.id !in extra }.sortedBy { it.id });assertEquals(extra,state.documents.map { it.id }.toSet()-before.documents.map { it.id }.toSet())
            assertEquals(balance,state.balance(account.id));denied()
        }
        try {
            ui.waitUntil(30000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()};ui.onNodeWithTag("nav-home").assertIsSelected();screenshot(folder,"records-start")
            val quick=ui.onNodeWithText(label("Quick entry","إدخال سريع"),substring=false);reveal(quick);tap(quick,"Quick entry")
            val field=ui.onNodeWithText(label("Arabic + English","عربي + English"));reveal(field)
            val focused=runCatching { field.assertIsFocused() }.isSuccess;report.put("fieldInitiallyFocused",focused)
            if(!focused)tap(field,"Capture field focus")
            ui.waitUntil(10000){val ready=geometry(field);ready.ime!=null&&ready.clear}
            report.put("inputReadyGeometry",geometry(field).json());field.performTextInput(phrase)
            field.assertTextContains(phrase);record("typeText","Characters excluded from action budget",false);screenshot(folder,"typed-input")
            val save=ui.onNodeWithText(label("Save","حفظ"),substring=false)
            val saveGeometry=geometry(save);report.put("saveWithKeyboard",saveGeometry.json())
            if(saveGeometry.ime!=null&&saveGeometry.touch.bottom>saveGeometry.ime.top){assertTrue(saveGeometry.json().toString(),saveGeometry.inFocusedApplication);record("back","Dismiss occluding keyboard",physical=saveGeometry.json());shell("input keyevent 4");ui.waitUntil(5000){imeBounds()==null}}
            reveal(save);tap(save,"Save capture")
            ui.waitUntil(30000){runBlocking { repo.snapshot().docs("candidate").isNotEmpty() }}
            val prepared=runBlocking { repo.snapshot() };val pending=prepared.docs("candidate").single();val value=JSONObject(pending.payload)
            val source=prepared.docs("source").single { it.id==value.getString("evidence") };val raw=JSONObject(source.payload)
            assertEquals(phrase,raw.getString("text"));assertTrue(raw.getString("sourceId").startsWith("manual-text:"))
            assertEquals("source:"+FinancialParser.fingerprint(raw.getString("sourceId")+":"+phrase),source.id);assertEquals("candidate:${source.id}:0",pending.id)
            assertEquals(Digits.normalize(phrase),value.getString("text"));assertEquals(minor,value.getLong("minor"));assertEquals("EGP",value.getString("currency"));assertEquals("EXPENSE",value.getString("kind"))
            assertEquals(account.id,value.getString("account"));assertEquals("food",value.getString("category"));assertEquals(0,value.getJSONArray("issues").length());assertFalse(value.getBoolean("provisional"))
            unchanged(prepared,setOf(source.id,pending.id));export(folder,"captured")
            ui.waitUntil(30000){ui.onAllNodesWithText(phrase,substring=false).fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithText("Compact bank · EGP",substring=false).assertExists();ui.onNodeWithText(label("Food & dining","الطعام والمطاعم"),substring=false).assertExists()
            ui.onNodeWithText(label("Actual amount · account currency","المبلغ الفعلي · بعملة الحساب")).assertTextContains(amount)
            val confirm=ui.onNodeWithText(label("Confirm actual entry","تأكيد المعاملة الفعلية"),substring=false);reveal(confirm)
            ui.waitUntil(30000){ui.onAllNodes(hasText(label("Confirm actual entry","تأكيد المعاملة الفعلية")) and isEnabled()).fetchSemanticsNodes().isNotEmpty()};confirm.assertIsDisplayed().assertIsEnabled()
            val withinBudget=count+1<=3
            report.put("actionsBeforeConfirm",count).put("prospectiveActionsIncludingConfirm",count+1).put("targetMet",withinBudget).put("stoppedBeforeConfirmation",!withinBudget)
                .put("sourceId",source.id).put("candidateId",pending.id).put("rawSource",raw).put("candidate",value).put("capturedFingerprint",runBlocking { repo.fingerprint() })
            File(folder,"observation.json").writeText(report.toString(2));screenshot(folder,"before-confirm")
            if(withinBudget) {
                assertEquals("Captured wallet changed before financial confirmation",report.getString("capturedFingerprint"),runBlocking { repo.fingerprint() })
                tap(confirm,"Confirm actual entry");report.put("confirmTapped",true);File(folder,"observation.json").writeText(report.toString(2))
                ui.waitUntil(30000){runBlocking { repo.snapshot().entries.any { it.idempotencyKey==pending.id } }}
                val posted=runBlocking { repo.snapshot() };val entry=posted.entries.single { it.idempotencyKey==pending.id };val learningId="capture-learning:${pending.id}"
                assertEquals(EntryKind.EXPENSE,entry.kind);assertEquals(Digits.normalize(phrase),entry.note);assertEquals(source.id,entry.evidenceId);assertEquals(expensePostings(minor),entry.postings.sortedBy { it.accountId })
                val learning=posted.documents.single { it.id==learningId };assertEquals("captureLearning",learning.kind);val learned=JSONObject(learning.payload)
                assertEquals(entry.id,learned.getString("entry"));assertEquals(source.id,learned.getString("evidence"));assertEquals("food",learned.getString("category"))
                unchanged(posted,setOf(source.id,learningId),listOf(entry),8750L-minor);assertEquals(source,posted.documents.single { it.id==source.id });assertTrue(posted.docs("candidate").isEmpty())
                export(folder,"posted");report.put("confirmed",true).put("completed",true).put("completionMeaning","Actual typed capture saved and financially confirmed within budget; visible reversal measured separately")
                    .put("confirmedBudgetActions",count).put("postedEntry",JsonCodec.entry(entry)).put("postedFingerprint",runBlocking { repo.fingerprint() })
                File(folder,"observation.json").writeText(report.toString(2));screenshot(folder,"posted")
                tap(ui.onNodeWithTag("nav-home"),"Records after measurement",false)
                ui.waitUntil(30000){ui.onAllNodesWithTag("entry-${entry.id}").fetchSemanticsNodes().isNotEmpty()}
                val card=ui.onNodeWithTag("entry-${entry.id}");reveal(card,false);tap(card,"Open posted record",false)
                val reverse=ui.onNodeWithText(label("Reverse record","عكس القيد"),substring=false);reveal(reverse,false);tap(reverse,"Reverse record",false)
                val reason=ui.onNodeWithText(label("Correction reason","سبب التصحيح"),substring=false);reveal(reason,false);tap(reason,"Reversal reason focus",false)
                val explanation="Compact full typed $minor undo";reason.performTextInput(explanation);record("typeText","Reversal reason outside benchmark",false)
                val undo=ui.onNodeWithText(label("Confirm reversal","تأكيد عكس القيد"),substring=false)
                val undoGeometry=geometry(undo)
                if(undoGeometry.ime!=null&&undoGeometry.touch.bottom>undoGeometry.ime.top){assertTrue(undoGeometry.json().toString(),undoGeometry.inFocusedApplication);record("back","Dismiss reversal keyboard",false,undoGeometry.json());shell("input keyevent 4");ui.waitUntil(5000){imeBounds()==null}}
                reveal(undo,false);tap(undo,"Confirm reversal",false)
                ui.waitUntil(30000){runBlocking { repo.snapshot().entries.any { it.reversesId==entry.id } }}
                val after=runBlocking { repo.snapshot() };val reversalEntry=after.entries.single { it.reversesId==entry.id }
                assertEquals(EntryKind.REVERSAL,reversalEntry.kind);assertEquals("reverse:${entry.id}",reversalEntry.idempotencyKey);assertEquals("Reversed: $explanation",reversalEntry.note)
                assertEquals(entry.evidenceId,reversalEntry.evidenceId);assertEquals(opposite(entry),reversalEntry.postings.sortedBy { it.accountId })
                unchanged(after,setOf(source.id,learningId),listOf(entry,reversalEntry));assertEquals(source,after.documents.single { it.id==source.id });assertEquals(learning,after.documents.single { it.id==learningId })
                export(folder,"after-reversal");report.put("reversalEntry",JsonCodec.entry(reversalEntry)).put("afterFingerprint",runBlocking { repo.fingerprint() }).put("visiblyReversed",true)
                File(folder,"readback.json").writeText(JSONObject().put("originalsUnchanged",true).put("sourceRetained",true).put("postedExpenseRetained",true).put("balanceMinor",8750).put("entries",before.entries.size+2).put("fingerprint",report.getString("afterFingerprint")).toString(2))
                File(folder,"observation.json").writeText(report.toString(2));ui.onNodeWithText(label("Reversed · original retained in history","معكوس · الأصل محفوظ في التاريخ")).assertExists();screenshot(folder,"reversed-original")
            }else {
                report.put("completed",true).put("completionMeaning","Capture saved and prospective explicit-Confirm action measured; no financial confirmation attempted")
                File(folder,"observation.json").writeText(report.toString(2))
                val ignore=ui.onNodeWithText(label("Ignore","تجاهل"),substring=false);reveal(ignore,false);tap(ignore,"Ignore after measurement",false)
                ui.waitUntil(30000){runBlocking { repo.snapshot().docs("candidate").isEmpty() }}
                val after=runBlocking { repo.snapshot() };unchanged(after,setOf(source.id));assertEquals(source,after.documents.single { it.id==source.id });export(folder,"after-ignore")
                report.put("ignoredWithoutPosting",true).put("afterFingerprint",runBlocking { repo.fingerprint() });File(folder,"readback.json").writeText(JSONObject().put("originalsUnchanged",true).put("sourceRetained",true).put("balanceMinor",8750).put("entries",before.entries.size).put("fingerprint",report.getString("afterFingerprint")).toString(2))
                File(folder,"observation.json").writeText(report.toString(2));screenshot(folder,"ignored")
            }
        }finally { try { report.put("actualBudgetActions",count).put("elapsedMs",SystemClock.elapsedRealtime()-started);File(folder,"observation.json").writeText(report.toString(2)) }finally { scenario.close() } }
    }
}
