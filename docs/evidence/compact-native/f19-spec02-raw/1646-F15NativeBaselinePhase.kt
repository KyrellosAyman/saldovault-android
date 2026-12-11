package com.saldovault.app

// Copied-state baseline; all findings and the exact original wallet must survive the run.
import android.graphics.Rect
import android.graphics.RectF
import android.net.ConnectivityManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.WindowInsets
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityWindowInfo
import android.accessibilityservice.AccessibilityServiceInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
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
import java.math.BigDecimal
import java.time.Instant

/** Native presentation only. No account/journal/source/FX/settings writes or Refresh activation. */
class F15NativeBaselinePhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var folder:File
    private var scenario:ActivityScenario<ComponentActivity>?=null
    private var arabic=false
    private fun label(en:String,ar:String)=if(arabic)ar else en
    private val original09d="09d83781d4e1f6adbee8f4099d2ab38f10b44848034a791e75dc1f2a7bb37a4d"
    private val observations=JSONArray()
    private val findings=mutableListOf<String>()
    private fun persist(name:String,value:JSONObject) {
        val file=File(folder,"$name.json");check(!file.exists());val text=value.toString(2)
        FileOutputStream(file).use { it.write(text.toByteArray(Charsets.UTF_8));it.fd.sync() }
        check(file.readText(Charsets.UTF_8)==text)
    }
    private fun rawWallet():JSONObject=runBlocking { repo.db.withTransaction {
        JSONObject().put("fingerprint",repo.fingerprint())
            .put("accounts",JSONArray(repo.dao.accounts().sortedBy { it.id }.map { a->JSONObject().put("id",a.id).put("name",a.name).put("currency",a.currency).put("type",a.type).put("archived",a.archived) }))
            .put("entries",JSONArray(repo.dao.entries().sortedBy { it.entry.id }.map { e->JSONObject().put("journal",JsonCodec.entry(e.domain())).put("rawPostings",JSONArray(e.postings.sortedBy { it.id }.map { p->JSONObject().put("id",p.id).put("entryId",p.entryId).put("accountId",p.accountId).put("signedMinor",p.signedMinor).put("currency",p.currency).put("categoryId",p.categoryId?:JSONObject.NULL) })) }))
            .put("documents",JSONArray(repo.dao.documents().sortedBy { it.id }.map { d->JSONObject().put("id",d.id).put("kind",d.kind).put("payload",d.payload).put("updatedAt",d.updatedAt) }))
    } }
    private fun capture(name:String) {
        val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        try { val file=File(folder,"$name.png");check(!file.exists());FileOutputStream(file).use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it));it.fd.sync() } }finally { image.recycle() }
    }
    private fun node(id:Int)=ui.onNode(SemanticsMatcher("semantics id $id"){it.id==id},useUnmergedTree=true)
    private fun dialogScoped(n:SemanticsNode)=generateSequence(n){it.parent}.any { isDialog().matches(it) }
    private fun editable(n:SemanticsNode)=n.config.getOrNull(SemanticsActions.SetText)!=null||n.config.getOrNull(SemanticsProperties.EditableText)!=null||n.config.getOrNull(SemanticsProperties.InputText)!=null
    private fun staticText(value:String,inDialog:Boolean=false)=ui.onNode(SemanticsMatcher("unmerged static Text $value"){n->
        !editable(n)&&dialogScoped(n)==inDialog&&n.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text==value&&n.config.getOrNull(SemanticsActions.GetTextLayoutResult)!=null
    },useUnmergedTree=true)
    private fun action(value:String,inDialog:Boolean=false)=ui.onNode(hasClickAction() and hasAnyDescendant(hasText(value)) and SemanticsMatcher("correct action surface"){dialogScoped(it)==inDialog},useUnmergedTree=true)
    private fun reveal(target:SemanticsNodeInteraction) {
        ui.waitForIdle()
        if(runCatching { geometry(target).getBoolean("complete") }.getOrDefault(false))return
        val scrollable=generateSequence(target.fetchSemanticsNode().parent){it.parent}.any { it.config.getOrNull(SemanticsActions.ScrollBy)!=null }
        if(scrollable){target.performScrollTo();ui.waitForIdle()}
        // Unscrollable headings/actions stay in place; the strict geometry/text oracle rejects clipping.
    }
    private fun geometry(target:SemanticsNodeInteraction):JSONObject {
        target.assertIsDisplayed();val n=target.fetchSemanticsNode();val at=n.positionOnScreen;val visual=RectF(at.x,at.y,at.x+n.size.width,at.y+n.size.height)
        val touch=n.touchBoundsInRoot;val root=n.boundsInRoot
        val hit=RectF(at.x+touch.left-root.left,at.y+touch.top-root.top,at.x+touch.right-root.left,at.y+touch.bottom-root.top).apply { union(visual) }
        if(Build.VERSION.SDK_INT>=34)instrumentation.uiAutomation.clearCache()
        val windows=instrumentation.uiAutomation.windows
        val focused=windows.single { it.type==AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused&&it.isActive&&it.root?.packageName?.toString()==context.packageName }
        val native=Rect().also(focused::getBoundsInScreen);var viewport=RectF();var activityFocused=false
        scenario!!.onActivity { a->val bounds=a.windowManager.currentWindowMetrics.bounds;val insets=a.window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout());viewport=RectF((bounds.left+insets.left).toFloat(),(bounds.top+insets.top).toFloat(),(bounds.right-insets.right).toFloat(),(bounds.bottom-insets.bottom).toFloat());activityFocused=a.hasWindowFocus() }
        val ime=windows.filter { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }.map { Rect().also(it::getBoundsInScreen) };check(ime.isEmpty()) { "Unexpected IME in read-only FX fixture" }
        fun named(root:android.view.accessibility.AccessibilityNodeInfo?,value:String):Boolean {
            if(root==null)return false
            if(listOf(root.text,root.contentDescription,root.hintText).any { it?.toString()==value })return true
            return (0 until root.childCount).any { named(root.getChild(it),value) }
        }
        val inDialog=dialogScoped(n)
        val dialogMatches=inDialog&&named(focused.root,label("Main currency","العملة الرئيسية"))&&named(focused.root,label("Close","إغلاق"))
        val correctFocus=if(inDialog)dialogMatches else activityFocused
        val complete=correctFocus&&!visual.isEmpty&&root.width+0.5f>=n.size.width&&root.height+0.5f>=n.size.height&&RectF(native).contains(visual)&&viewport.contains(visual)
        return JSONObject().put("windowId",focused.id).put("nativeWindow",native.toShortString()).put("activityWindowFocused",activityFocused).put("dialogScoped",inDialog).put("nativeDialogContentMatches",dialogMatches).put("correctFocus",correctFocus).put("focusRule",if(inDialog)"Dialog scope and Main currency title/Close in the active/focused native window"else"Activity and native app window both focused").put("viewport",viewport.toShortString()).put("visual",visual.toShortString()).put("touch",hit.toShortString())
            .put("boundsInRoot",root.toString()).put("size",n.size.toString()).put("complete",complete).put("touchContained",RectF(native).contains(hit)&&viewport.contains(hit))
            .put("ime",JSONArray(ime.map { it.toShortString() })).put("touchClearOfIme",ime.all { hit.bottom<=it.top })
    }
    private fun tap(target:SemanticsNodeInteraction,case:String) {
        reveal(target);target.assertIsEnabled();ui.waitForIdle()
        var receipt=JSONObject();var signature="";var since=0L
        ui.waitUntil(10000) { receipt=geometry(target);val next=receipt.toString();if(next!=signature){signature=next;since=SystemClock.elapsedRealtime();false}else SystemClock.elapsedRealtime()-since>=100 }
        check(receipt.getBoolean("complete")&&receipt.getBoolean("touchContained")&&receipt.getBoolean("touchClearOfIme"))
        val n=target.fetchSemanticsNode();val density=n.layoutInfo.density.density;val touch=n.touchBoundsInRoot
        check(touch.width+0.5f>=48*density&&touch.height+0.5f>=48*density)
        val at=n.positionOnScreen;val x=(at.x+n.size.width/2).toInt();val y=(at.y+n.size.height/2).toInt()
        observations.put(receipt.put("case",case).put("action","OS input tap").put("x",x).put("y",y))
        val output=ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("input tap $x $y")).use { String(it.readBytes(),Charsets.UTF_8) }
        check(output.isBlank());instrumentation.waitForIdleSync();ui.waitForIdle()
    }
    private fun editableDiagnostics(case:String) {
        val inputs=ui.onAllNodes(SemanticsMatcher("unmerged editable diagnostic"){editable(it)},useUnmergedTree=true).fetchSemanticsNodes()
        inputs.forEachIndexed { i,n->
            val input=node(n.id);reveal(input);val box=geometry(input);val layouts=mutableListOf<TextLayoutResult>()
            input.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
            observations.put(box.put("case","$case-input-$i").put("layoutKind","Editable input; excluded only from String paint reconstruction")
                .put("semanticsText",JSONArray(n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }))
                .put("editableText",n.config.getOrNull(SemanticsProperties.EditableText)?.text?:JSONObject.NULL)
                .put("inputText",n.config.getOrNull(SemanticsProperties.InputText)?.text?:JSONObject.NULL)
                .put("layouts",JSONArray(layouts.map { layout->JSONObject().put("text",layout.layoutInput.text.text).put("softWrap",layout.layoutInput.softWrap).put("size",layout.size.toString()).put("constraints",layout.layoutInput.constraints.toString()) })))
            if(!box.getBoolean("complete"))findings+="$case-input-$i: incomplete editable field bounds"
        }
    }
    private fun text(target:SemanticsNodeInteraction,expected:String,case:String):TextLayoutResult? = try {
        measureText(target,expected,case)
    }catch(t:Throwable) {
        // Baseline keeps all cells; every absent/ambiguous/unmeasurable text remains a final failure.
        findings+="$case: expected text could not be fully measured: $expected"
        observations.put(JSONObject().put("case",case).put("expected",expected).put("full",false).put("failure",t.stackTraceToString()))
        capture("$case-unmeasured");null
    }
    private fun measureText(target:SemanticsNodeInteraction,expected:String,case:String):TextLayoutResult {
        val semantic=target.fetchSemanticsNode();check(!editable(semantic));check(semantic.config[SemanticsProperties.Text].single().text==expected)
        reveal(target);val box=geometry(target)
        val values=mutableListOf<TextLayoutResult>();target.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(values)}
        val raw=values.single();val input=raw.layoutInput;check(input.softWrap)
        // Same pinned String paint constraints as LedgerViewsPhase, with every clipping predicate retained.
        val intrinsics=MultiParagraphIntrinsics(input.text,resolveDefaults(input.style,input.layoutDirection),input.placeholders,input.density,input.fontFamilyResolver)
        val intrinsicWidth=kotlin.math.ceil(intrinsics.maxIntrinsicWidth.toDouble()).toInt().coerceIn(input.constraints.minWidth,input.constraints.maxWidth)
        val width=raw.size.width
        observations.put(JSONObject().put("case",case+"-width-diagnostic").put("expected",expected).put("semanticSize",semantic.size.toString()).put("rawSize",raw.size.toString()).put("resolvedWidth",intrinsicWidth).put("rawConstraints",input.constraints.toString()).put("rawStyle",input.style.toString()).put("resolvedStyle",resolveDefaults(input.style,input.layoutDirection).toString()).put("rawParagraph",raw.multiParagraph.width).put("resolvedIntrinsic",intrinsics.maxIntrinsicWidth))
        check(raw.size==semantic.size)
        // shortcut: only witnessed intrinsic/full-width allocations, recalibrate before admitting intermediate forced widths.
        check(width==intrinsicWidth||width==input.constraints.maxWidth) { "Unsupported String paint allocation: intrinsic=$intrinsicWidth, raw=${raw.size}, constraints=${input.constraints}" }
        val paintConstraints=input.constraints.copy(minWidth=0,maxWidth=width)
        val paint=TextLayoutResult(input,MultiParagraph(intrinsics,paintConstraints,input.maxLines,input.overflow),raw.size)
        val full=box.getBoolean("complete")&&input.text.text==expected&&!paint.didOverflowHeight&&!paint.didOverflowWidth&&paint.lineCount>0&&
            paint.getLineEnd(paint.lineCount-1,visibleEnd=true)==expected.length&&(0 until paint.lineCount).all { !paint.isLineEllipsized(it)&&paint.getLineLeft(it)>=-0.5f&&paint.getLineRight(it)<=paint.size.width+0.5f&&paint.getLineBottom(it)<=paint.size.height+0.5f }
        observations.put(box.put("case",case).put("expected",expected).put("actual",input.text.text).put("lines",paint.lineCount).put("full",full)
            .put("rawParagraphWidth",raw.multiParagraph.width).put("rawDidOverflowWidth",raw.didOverflowWidth).put("rawDidOverflowHeight",raw.didOverflowHeight)
            .put("paintWidth",width).put("inputConstraints",input.constraints.toString()).put("paintConstraints",paintConstraints.toString())
            .put("resolvedMaxIntrinsicWidth",intrinsics.maxIntrinsicWidth).put("inputLayoutDirection",input.layoutDirection.toString())
            .put("inputTextDirection",input.style.textDirection.toString()).put("resolvedTextDirection",resolveDefaults(input.style,input.layoutDirection).textDirection.toString())
            .put("didOverflowWidth",paint.didOverflowWidth).put("didOverflowHeight",paint.didOverflowHeight)
            .put("lineGeometry",JSONArray((0 until paint.lineCount).map { JSONObject().put("left",paint.getLineLeft(it)).put("right",paint.getLineRight(it)).put("bottom",paint.getLineBottom(it)).put("visibleEnd",paint.getLineEnd(it,true)).put("ellipsis",paint.isLineEllipsized(it)) })))
        capture(case);if(!full)findings+="$case: incomplete text/window bounds";return paint
    }
    private fun rateMetadata(quote:FxSnapshot,zone:java.time.ZoneId,case:String) {
        val checkedValues=listOf(label("Checked: ","آخر تحقق: ")+displayDateTime(quote.fetchedAt,zone,arabic))
        fun leaves(name:String,match:(String)->Boolean)=ui.onAllNodes(SemanticsMatcher(name){n->
            !editable(n)&&!dialogScoped(n)&&n.config.getOrNull(SemanticsActions.GetTextLayoutResult)!=null&&n.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text?.let(match)==true
        },useUnmergedTree=true).fetchSemanticsNodes()
        val checked=leaves("Fetched/check time"){value->checkedValues.any(value::contains)}
        val attribution=leaves("Primary attribution"){it.contains("Rates By Exchange Rate API")}
        val primary=quote.provider=="ExchangeRate-API"
        if(checked.isEmpty())findings+="$case: fetched/check time is missing"
        if(primary&&attribution.isEmpty())findings+="$case: primary-rate attribution is missing"
        if(!primary&&attribution.isNotEmpty())findings+="$case: primary attribution shown for fallback quotes"
        observations.put(JSONObject().put("case",case).put("syntheticProvider",quote.provider).put("effectiveAt",quote.effectiveAt).put("fetchedAt",quote.fetchedAt)
            .put("fetchedTimestampPresent",checked.isNotEmpty()).put("primaryAttributionRequired",primary).put("primaryAttributionPresent",attribution.isNotEmpty())
            .put("attributionScope","Direct RatesPage; actual production shell link/URL requires integrated acceptance"))
        for((kind,nodes)in listOf("checked" to checked,"attribution" to attribution))nodes.forEachIndexed { i,n->
            text(node(n.id),n.config[SemanticsProperties.Text].single().text,"$case-$kind-$i")
        }
        // Post-fix: pin exact translated checked-time/provider/link labels; retain this paint oracle.
    }
    private fun assertWalletUnchanged(original:JSONObject):JSONObject {
        val after=rawWallet()
        assertEquals("Original09d admission/preservation",original09d,after.getString("fingerprint"))
        assertEquals(original.getString("fingerprint"),after.getString("fingerprint"))
        for(key in listOf("accounts","entries","documents"))assertEquals("Raw $key, including posting IDs and metadata timestamps",original.getJSONArray(key).toString(),after.getJSONArray(key).toString())
        return after
    }
    @Test fun missingFreshStaleFallbackBusyAndCurrencyCancelPreserveCompactWallet() {
        check(Build.VERSION.SDK_INT==36&&"x86_64" in Build.SUPPORTED_ABIS&&Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(context.getSystemService(ConnectivityManager::class.java).activeNetwork==null)
        check(context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).isEmpty()) { "Reader phase is separate" }
        for(p in listOf(android.Manifest.permission.READ_SMS,android.Manifest.permission.RECEIVE_SMS,android.Manifest.permission.RECORD_AUDIO,android.Manifest.permission.POST_NOTIFICATIONS))assertNotEquals(android.content.pm.PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(p))
        runBlocking { withTimeout(20000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }} }
        val before=runBlocking { repo.snapshot() };val bank=before.userAccounts().single()
        assertEquals("Compact bank",bank.name);assertEquals("EGP",bank.currency);assertEquals("ASSET",bank.type);assertFalse(bank.archived)
        assertEquals(2,before.entries.size);assertEquals(8750L,before.balance(bank.id))
        assertEquals(listOf(Posting(bank.id,10000,Currency.EGP),Posting("equity:EGP",-10000,Currency.EGP)).sortedBy { it.accountId },before.entries.single { it.kind==EntryKind.OPENING }.postings.sortedBy { it.accountId })
        assertEquals(listOf(Posting(bank.id,-1250,Currency.EGP),Posting("food:EGP",1250,Currency.EGP,"food:EGP")).sortedBy { it.accountId },before.entries.single { it.kind==EntryKind.EXPENSE }.postings.sortedBy { it.accountId })
        check(before.setting("appLock","false")=="false"&&before.setting("privacyScreen","true")=="false"&&before.setting("hideAmounts","false")=="false")
        check(listOf("candidate","source","voice","voicechunk").all { before.docs(it).isEmpty() })
        val evaluation=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,24}").matches(evaluation))
        folder=File(context.filesDir,"qa-f15-baseline/$evaluation/${context.resources.configuration.fontScale}");check(!folder.exists()&&folder.mkdirs())
        val original=rawWallet();assertEquals("Use the retained original09d wallet",original09d,original.getString("fingerprint"));persist("preimage",JSONObject(original.toString()).put("scope","In-memory native FX presentation; no persisted currency/FX/account/financial writes; not live quotes or reader acceptance"))
        val automation=instrumentation.uiAutomation;val flags=automation.serviceInfo.flags
        var held:Job?=null;var primary:Throwable?=null
        try {
            automation.serviceInfo=automation.serviceInfo.apply { this.flags=this.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
            scenario=ActivityScenario.launch(ComponentActivity::class.java);lateinit var model:VaultModel;scenario!!.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
            val now=Instant.ofEpochMilli(Instant.now().toEpochMilli());val euro=AccountRow("f15-memory-eur","EUR salary · راتب اليورو","EUR","ASSET")
            val opening=JournalEntry("f15-memory-opening","f15-memory-opening",EntryKind.OPENING,now,"In-memory EUR only",listOf(Posting(euro.id,100000,Currency.EUR),Posting("equity:EUR",-100000,Currency.EUR)))
            opening.validate((before.accounts+euro).map { it.domain() }.associateBy { it.id })
            for(ar in listOf(false,true))for(dark in listOf(true,false))for(kind in listOf("missing","fresh","stale","fallback")) {
                arabic=ar;val prefix="${if(ar)"ar"else"en"}-${if(dark)"dark"else"light"}-$kind"
                val effective=now.minusSeconds(if(kind=="stale")3*86400L else 3600L);val fetched=now.minusSeconds(30)
                val quote=if(kind=="missing")null else FxSnapshot("f15-memory-$kind",if(kind=="fallback")"Fawaz exchange-api"else"ExchangeRate-API",effective,fetched,if(kind=="fallback")null else effective.plusSeconds(86400),mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal.ONE,Currency.EGP to BigDecimal("50")))
                val docs=before.documents.filter { it.kind!="fx"&&it.id !in setOf("setting:currency","setting:language","setting:theme") }+
                    listOf(DocumentRow("setting:currency","setting","EGP",0),DocumentRow("setting:language","setting",if(ar)"ar"else"en",0),DocumentRow("setting:theme","setting",if(dark)"dark"else"light",0))+listOfNotNull(quote?.let { DocumentRow(it.id,"fx",JsonCodec.fx(it).toString(),0) })
                val state=VaultState(before.accounts+euro,before.entries+opening,docs);var rates by mutableStateOf(false)
                scenario!!.onActivity { it.setContent { val busy by model.busy.collectAsState();CompositionLocalProvider(LocalArabic provides ar,LocalAmountsHidden provides false,LocalBusy provides busy,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    MaterialTheme(colorScheme=vaultColorScheme(dark),typography=compactTypography(ar)){Surface(Modifier.fillMaxSize()){Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
                        if(rates)RatesPage(state,model)else AccountsPage(state,{error("No account creation")},{rates=true},{error("No transfer")},{error("No account edit")})
                    }}}
                } } }
                ui.waitForIdle();capture("$prefix-accounts-original");text(ui.onNodeWithTag("accounts-total",useUnmergedTree=true),money(if(quote==null)8750L else 5008750L,Currency.EGP),"$prefix-total")
                val native=text(staticText(money(100000,Currency.EUR)),money(100000,Currency.EUR),"$prefix-native-eur")
                if(quote!=null) {
                    val convertedValue="≈ "+money(5000000L,Currency.EGP)
                    val converted=text(staticText(convertedValue),convertedValue,"$prefix-converted-eur")
                    if(native!=null&&converted!=null) {
                        val nativeSize=native.layoutInput.style.fontSize;val convertedSize=converted.layoutInput.style.fontSize
                        val prominent=nativeSize.value.isFinite()&&convertedSize.value.isFinite()&&nativeSize.type==convertedSize.type&&nativeSize.value>convertedSize.value
                        observations.put(JSONObject().put("case","$prefix-account-hierarchy").put("nativeFontSize",nativeSize.toString()).put("convertedFontSize",convertedSize.toString()).put("nativeProminent",prominent).put("scope","Per-account native balance versus its own secondary conversion; aggregate wealth is not compared"))
                        if(!prominent)findings+="$prefix: per-account native balance is not larger than its converted caption"
                    }
                }
                if(quote==null) { val missing=(if(ar)"أسعار غير متاحة: "else"Missing rates: ")+"\u2066EUR\u2069";text(ui.onNodeWithTag("accounts-rates-missing",useUnmergedTree=true),missing,"$prefix-missing-status") }
                else { val date=(if(ar)"تاريخ السعر: "else"Rate date: ")+displayDateTime(effective,state.homeZone(),ar);text(ui.onNodeWithTag("accounts-rate-date",useUnmergedTree=true),date,"$prefix-account-rate-date");if(kind=="stale")text(ui.onNodeWithTag("accounts-rates-stale",useUnmergedTree=true),label("Rates are out of date","أسعار الصرف قديمة"),"$prefix-stale-status")else if(ui.onAllNodesWithTag("accounts-rates-stale",useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty())findings+="$prefix: fresh/fallback rates unexpectedly marked stale" }
                tap(action(label("Rates","أسعار الصرف")),"$prefix-open-rates");capture("$prefix-rates-original")
                val currency=label("Main currency","العملة الرئيسية");text(staticText(currency),currency,"$prefix-main-currency");editableDiagnostics(prefix)
                if(quote==null)text(staticText(if(ar)"لا توجد أسعار صرف بعد. الأرصدة الأصلية متاحة والإجمالي بعملات أخرى غير مكتمل."else"No rate snapshot yet. Native balances are available; combined foreign totals remain incomplete."),if(ar)"لا توجد أسعار صرف بعد. الأرصدة الأصلية متاحة والإجمالي بعملات أخرى غير مكتمل."else"No rate snapshot yet. Native balances are available; combined foreign totals remain incomplete.","$prefix-rates-empty")
                else {
                    text(staticText("1 EUR ≈ 50 EGP"),"1 EUR ≈ 50 EGP","$prefix-rate")
                    text(staticText(quote.provider),quote.provider,"$prefix-provider")
                    val rateDate=label("Rate date: ","تاريخ السعر: ")+displayDateTime(effective,state.homeZone(),ar)
                    text(staticText(rateDate),rateDate,"$prefix-rate-effective")
                    if(kind=="stale")text(staticText(label("Stale cached rates","أسعار محفوظة قديمة")),label("Stale cached rates","أسعار محفوظة قديمة"),"$prefix-rates-stale")
                    rateMetadata(quote,state.homeZone(),prefix)
                }
                if(kind=="fresh") {
                    tap(action(currency),"$prefix-currency-open")
                    ui.waitUntil(10000){ui.onAllNodes(isDialog(),useUnmergedTree=true).fetchSemanticsNodes().size==1}
                    if(runCatching { ui.onNode(isSelectable() and hasAnyDescendant(hasText("EGP")) and hasAnyAncestor(isDialog()),useUnmergedTree=true).assertIsSelected() }.isFailure)findings+="$prefix: original EGP currency is not selected"
                    text(staticText(currency,true),currency,"$prefix-currency-title")
                    for(code in listOf("EGP","EUR","USD"))text(staticText(code,true),code,"$prefix-currency-$code")
                    text(staticText(label("Close","إغلاق"),true),label("Close","إغلاق"),"$prefix-currency-close-label")
                    tap(action(label("Close","إغلاق"),true),"$prefix-currency-close")
                    ui.waitUntil(10000){ui.onAllNodes(isDialog(),useUnmergedTree=true).fetchSemanticsNodes().isEmpty()};assertWalletUnchanged(original)
                    held=model.execute { awaitCancellation() };ui.waitUntil(10000){model.busy.value}
                    val busyFailure=runCatching {
                        val refresh=action(label("Refresh rates","تحديث الأسعار"));reveal(refresh);val refreshBox=geometry(refresh);check(refreshBox.getBoolean("complete")&&refreshBox.getBoolean("touchContained")&&refreshBox.getBoolean("touchClearOfIme"));val disabled=runCatching { refresh.assertIsNotEnabled() }.isSuccess
                        observations.put(refreshBox.put("case","$prefix-busy").put("expectedDisabled",true).put("actualDisabled",disabled));capture("$prefix-busy")
                        if(!disabled)findings+="$prefix: Refresh remains enabled during held nonfinancial job"
                    }.exceptionOrNull()
                    if(busyFailure!=null){findings+="$prefix: Refresh could not be fully measured while busy";observations.put(JSONObject().put("case","$prefix-busy").put("failure",busyFailure.stackTraceToString()));capture("$prefix-busy-unmeasured")}
                    runBlocking { held!!.cancelAndJoin() };held=null;ui.waitUntil(10000){!model.busy.value}
                }
                assertWalletUnchanged(original)
            }
            persist("observations",JSONObject().put("fontScale",context.resources.configuration.fontScale).put("cells",16).put("busyCells",4).put("currencyCancelCells",4).put("observations",observations).put("findings",JSONArray(findings)))
            assertTrue("F15 baseline findings: $findings",findings.isEmpty())
        }catch(t:Throwable){primary=t;runCatching { persist("failure",JSONObject().put("failure",t.stackTraceToString()).put("observations",observations).put("findings",JSONArray(findings))) }.exceptionOrNull()?.let(t::addSuppressed);runCatching { capture("failure") }.exceptionOrNull()?.let(t::addSuppressed);throw t}
        finally {
            var cleanup:Throwable?=null;fun attempt(block:()->Unit){try{block()}catch(t:Throwable){if(cleanup==null)cleanup=t else cleanup!!.addSuppressed(t)}}
            attempt { runBlocking { held?.cancelAndJoin() } };attempt { scenario?.close() }
            attempt { val after=rawWallet();val exact=listOf("accounts","entries","documents").all { original.getJSONArray(it).toString()==after.getJSONArray(it).toString() };persist("guard",JSONObject().put("expectedOriginal09d",original09d).put("before",original.getString("fingerprint")).put("after",after).put("rawRowsUnchanged",exact));assertTrue("Raw original financial/metadata rows changed",exact);assertWalletUnchanged(original) }
            attempt { automation.serviceInfo=automation.serviceInfo.apply { this.flags=flags } }
            cleanup?.let { if(primary==null)throw it else primary!!.addSuppressed(it) }
        }
    }
}
