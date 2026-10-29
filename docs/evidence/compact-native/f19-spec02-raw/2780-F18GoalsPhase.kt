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
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.MultiParagraph
import androidx.compose.ui.text.MultiParagraphIntrinsics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.resolveDefaults
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil

/** Copied native goal presentations only. No settings, goal, revision or ledger writes. */
class F18GoalsPhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val expectedFontScale=requireNotNull(InstrumentationRegistry.getArguments().getString("qaExpectedFontScale")) { "qaExpectedFontScale is required: exactly 1.0 or 2.0" }.let {
        require(it=="1.0"||it=="2.0") { "qaExpectedFontScale must be exactly 1.0 or 2.0" };it.toFloat()
    }
    private lateinit var wallet:VaultState
    private lateinit var folder:File
    private var scenario:ActivityScenario<ComponentActivity>?=null
    private lateinit var model:VaultModel
    private val observations=JSONArray()
    private var arabic=false
    private var dark=true
    private var caseName="setup"
    private val identity get()="$caseName-${if(arabic)"ar"else"en"}-${if(dark)"dark"else"light"}"
    private fun label(en:String,ar:String)=if(arabic)ar else en

    private fun rawWallet():JSONObject=runBlocking { repo.db.withTransaction {
        JSONObject().put("fingerprint",repo.fingerprint())
            .put("accounts",JSONArray(repo.dao.accounts().sortedBy { it.id }.map { a->JSONObject().put("id",a.id).put("name",a.name).put("currency",a.currency).put("type",a.type).put("archived",a.archived) }))
            .put("entries",JSONArray(repo.dao.entries().sortedBy { it.entry.id }.map { e->JSONObject().put("journal",JsonCodec.entry(e.domain()))
                .put("rawEntry",JSONObject().put("id",e.entry.id).put("idempotencyKey",e.entry.idempotencyKey).put("kind",e.entry.kind).put("occurredAt",e.entry.occurredAt).put("note",e.entry.note).put("fxId",e.entry.fxId?:JSONObject.NULL).put("evidenceId",e.entry.evidenceId?:JSONObject.NULL).put("reversesId",e.entry.reversesId?:JSONObject.NULL))
                .put("rawPostings",JSONArray(e.postings.sortedBy { it.id }.map { p->JSONObject().put("id",p.id).put("entryId",p.entryId).put("accountId",p.accountId).put("signedMinor",p.signedMinor).put("currency",p.currency).put("categoryId",p.categoryId?:JSONObject.NULL) })) }))
            .put("documents",JSONArray(repo.dao.documents().sortedBy { it.id }.map { d->JSONObject().put("id",d.id).put("kind",d.kind).put("payload",d.payload).put("updatedAt",d.updatedAt) }))
    } }
    private fun syncDirectory(file:File) {
        val directory=android.system.Os.open(checkNotNull(file.parent),android.system.OsConstants.O_RDONLY,0)
        try { android.system.Os.fsync(directory) }finally { android.system.Os.close(directory) }
    }
    private fun write(name:String,value:JSONObject) {
        val file=File(folder,"$name.json");check(file.createNewFile()) { "Refusing evidence overwrite: $file" };val text=value.toString(2)
        FileOutputStream(file).use { it.write(text.toByteArray(Charsets.UTF_8));it.fd.sync() }
        check(file.readText(Charsets.UTF_8)==text);syncDirectory(file)
    }
    private fun frame(name:String) {
        val bitmap=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        try {
            val file=File(folder,"$name.png");check(file.createNewFile()) { "Refusing screenshot overwrite: $file" }
            FileOutputStream(file).use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it));it.fd.sync() };syncDirectory(file)
        }finally { bitmap.recycle() }
    }
    private fun denied() {
        for(permission in listOf(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS))
            assertNotEquals(permission,PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(permission))
    }
    private fun environment() {
        check(Build.VERSION.SDK_INT==36&&"x86_64" in Build.SUPPORTED_ABIS&&Build.HARDWARE=="ranchu"&&context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(context.resources.configuration.fontScale in listOf(1f,2f))
        check(context.resources.configuration.fontScale==expectedFontScale) { "Context font does not match explicit qaExpectedFontScale=$expectedFontScale" }
        check(context.getSystemService(ConnectivityManager::class.java).activeNetwork==null)
        check(context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).isEmpty())
        denied()
    }
    private fun guarded(red:Boolean,body:()->Unit) {
        environment()
        runBlocking { withTimeout(20000) { (context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() } } }
        wallet=runBlocking { repo.snapshot() };val bank=wallet.userAccounts().single();val expense=wallet.entries.single { it.kind==EntryKind.EXPENSE }
        assertEquals(34,wallet.accounts.size);assertEquals(2,wallet.entries.size);assertEquals(14,wallet.documents.size)
        assertEquals("Compact bank",bank.name);assertEquals("EGP",bank.currency);assertEquals("ASSET",bank.type);assertFalse(bank.archived);assertEquals(8750L,wallet.balance(bank.id))
        assertEquals(listOf(Posting(bank.id,10000,Currency.EGP),Posting("equity:EGP",-10000,Currency.EGP)).sortedBy { it.accountId },wallet.entries.single { it.kind==EntryKind.OPENING }.postings.sortedBy { it.accountId })
        assertEquals(listOf(Posting(bank.id,-1250,Currency.EGP),Posting("food:EGP",1250,Currency.EGP,"food:EGP")).sortedBy { it.accountId },expense.postings.sortedBy { it.accountId })
        check(wallet.setting("currency","EGP")=="EGP"&&wallet.setting("appLock","false")=="false"&&wallet.setting("privacyScreen","true")=="false"&&wallet.setting("hideAmounts","false")=="false")
        check(wallet.docs("goals").isEmpty())
        for(kind in listOf("fx","source","candidate","voice","voicechunk","recurring","occurrence","notice","cursor","entrymeta"))check(wallet.docs(kind).isEmpty())
        val voice=File(context.noBackupFilesDir,"voice");check(!voice.exists()||voice.walkTopDown().none { it.isFile })
        val evaluation=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,24}").matches(evaluation))
        val parent=File(context.filesDir,"qa-f18-goals");if(!parent.isDirectory){check(parent.mkdir());syncDirectory(parent)}
        folder=File(parent,evaluation);check(folder.mkdir()) { "Use a unique evaluationLabel for each method and font; refusing existing $folder" };syncDirectory(folder)
        val original=rawWallet()
        assertEquals("09d83781d4e1f6adbee8f4099d2ab38f10b44848034a791e75dc1f2a7bb37a4d",original.getString("fingerprint"))
        val entries=original.getJSONArray("entries");assertEquals(4,(0 until entries.length()).sumOf { entries.getJSONObject(it).getJSONArray("rawPostings").length() })
        write("before",original)
        write("preimage",JSONObject().put("evaluationLabel",evaluation).put("fontScale",context.resources.configuration.fontScale).put("expectedFontScale",expectedFontScale).put("actualContextFontScale",context.resources.configuration.fontScale).put("redContract",red)
            .put("sourcePhase","copied presentation, no persistence claim").put("rawWallet",original).put("originalBankBalance",8750)
            .put("appearanceMutation",false).put("financialMutation",false).put("activityCloseLimit","ActivityScenario.close is synchronous and may block; the external controller must bound the invocation, with no fake cancellation claim."))
        val automation=instrumentation.uiAutomation;val flags=automation.serviceInfo.flags;var primary:Throwable?=null
        try {
            automation.serviceInfo=automation.serviceInfo.apply { this.flags=this.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
            scenario=ActivityScenario.launch(ComponentActivity::class.java);checkNotNull(scenario).onActivity { check(it.resources.configuration.fontScale==expectedFontScale);model=ViewModelProvider(it)[VaultModel::class.java] }
            body();write("observations",JSONObject().put("sourcePhase","copied presentation, no persistence claim").put("observations",observations))
        }catch(t:Throwable) {
            primary=t;runCatching { write("failure",JSONObject().put("failure",t.stackTraceToString()).put("observations",observations)) }.exceptionOrNull()?.let(t::addSuppressed)
            if(scenario!=null)runCatching { frame("failure") }.exceptionOrNull()?.let(t::addSuppressed);throw t
        }finally {
            var cleanup:Throwable?=null;fun attempt(block:()->Unit){try{block()}catch(t:Throwable){if(cleanup==null)cleanup=t else cleanup!!.addSuppressed(t)}}
            attempt {
                val after=rawWallet();val exact=original.toString()==after.toString()
                write("guard",JSONObject().put("rawRowsUnchanged",exact).put("beforeFingerprint",original.getString("fingerprint")).put("after",after).put("checkedBeforeActivityClose",true))
                assertTrue("Exact original accounts, raw entry fields/posting IDs, documents or fingerprint changed",exact)
                assertEquals(8750L,runBlocking { repo.snapshot() }.balance(bank.id));environment();if(scenario!=null)actualActivityFontScale();check(!voice.exists()||voice.walkTopDown().none { it.isFile })
            }
            attempt { scenario?.close();scenario=null }
            attempt { automation.serviceInfo=automation.serviceInfo.apply { this.flags=flags } }
            cleanup?.let { if(primary==null)throw it else primary!!.addSuppressed(it) }
        }
    }
    private fun imeVisible():Boolean {
        instrumentation.uiAutomation.clearCache()
        return instrumentation.uiAutomation.windows.any { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }
    }
    private fun actualActivityFontScale():Float {
        var actual=Float.NaN;checkNotNull(scenario).onActivity { actual=it.resources.configuration.fontScale }
        check(actual==expectedFontScale) { "Activity font $actual does not match explicit qaExpectedFontScale=$expectedFontScale" };return actual
    }
    private fun geometry(target:SemanticsNodeInteraction):JSONObject {
        target.assertIsDisplayed();val n=target.fetchSemanticsNode();check(n.layoutInfo.isPlaced)
        val at=n.positionOnScreen;val visual=RectF(at.x,at.y,at.x+n.size.width,at.y+n.size.height);val root=n.boundsInRoot;val touch=n.touchBoundsInRoot
        val hit=RectF(at.x+touch.left-root.left,at.y+touch.top-root.top,at.x+touch.right-root.left,at.y+touch.bottom-root.top).apply { union(visual) }
        instrumentation.uiAutomation.clearCache();val windows=instrumentation.uiAutomation.windows
        val window=windows.single { it.type==AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused&&it.isActive&&it.root?.packageName?.toString()==context.packageName }
        val native=Rect().also(window::getBoundsInScreen);var viewport=RectF();var focused=false;var activityIme=true
        checkNotNull(scenario).onActivity { a->val bounds=a.windowManager.currentWindowMetrics.bounds;val insets=a.window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout());viewport=RectF((bounds.left+insets.left).toFloat(),(bounds.top+insets.top).toFloat(),(bounds.right-insets.right).toFloat(),(bounds.bottom-insets.bottom).toFloat());focused=a.hasWindowFocus();activityIme=a.window.decorView.rootWindowInsets.isVisible(WindowInsets.Type.ime()) }
        val ime=windows.filter { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }.map { Rect().also(it::getBoundsInScreen) };check(ime.size<=1)
        val complete=focused&&!visual.isEmpty&&root.width+0.5f>=n.size.width&&root.height+0.5f>=n.size.height&&RectF(native).contains(visual)&&viewport.contains(visual)
        return JSONObject().put("windowId",window.id).put("nativeWindow",native.toShortString()).put("activityFocused",focused).put("activityImeVisible",activityIme).put("viewport",viewport.toShortString())
            .put("visual",visual.toShortString()).put("touch",hit.toShortString()).put("boundsInRoot",root.toString()).put("measuredSize",n.size.toString()).put("isPlaced",n.layoutInfo.isPlaced)
            .put("complete",complete).put("touchContained",RectF(native).contains(hit)&&viewport.contains(hit)).put("ime",JSONArray(ime.map { it.toShortString() })).put("touchClearOfIme",!activityIme&&ime.all { hit.bottom<=it.top })
    }
    private fun reveal(target:SemanticsNodeInteraction) {
        ui.waitForIdle()
        if(runCatching { geometry(target).getBoolean("complete") }.getOrDefault(false))return
        if(generateSequence(target.fetchSemanticsNode().parent){it.parent}.any { it.config.getOrNull(SemanticsActions.ScrollBy)!=null }) {
            observations.put(JSONObject().put("case",identity).put("preparation","Compose performScrollTo only; no activation/persistence claim"));target.performScrollTo();ui.waitForIdle()
        }
    }
    private fun showArchived() {
        val target=ui.onNode(hasText(label("Show archived plans","عرض الخطط المؤرشفة")) and isToggleable())
        target.assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState,ToggleableState.Off));check(!imeVisible());reveal(target);target.assertIsEnabled()
        var box=JSONObject();var signature="";var since=0L
        ui.waitUntil(10000) { box=geometry(target);val next=box.toString();if(next!=signature){signature=next;since=SystemClock.elapsedRealtime();false}else SystemClock.elapsedRealtime()-since>=100 }
        check(box.getBoolean("complete")&&box.getBoolean("touchContained")&&box.getBoolean("touchClearOfIme"))
        val n=target.fetchSemanticsNode();val density=n.layoutInfo.density.density;check(n.touchBoundsInRoot.width+0.5f>=48*density&&n.touchBoundsInRoot.height+0.5f>=48*density)
        observations.put(box.put("case",identity).put("routing","Guarded OS tap on Show archived toggle only; never Archive/Restore"))
        val bytes=ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("input tap ${(n.positionOnScreen.x+n.size.width/2).toInt()} ${(n.positionOnScreen.y+n.size.height/2).toInt()}")).use { it.readBytes() }
        assertTrue(String(bytes,Charsets.UTF_8),bytes.isEmpty());instrumentation.waitForIdleSync();ui.waitForIdle()
        target.assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState,ToggleableState.On))
    }
    private fun fixture(name:String):VaultState {
        val bank=wallet.userAccounts().single();val target=if(name=="huge")Long.MAX_VALUE else 5000L
        val allocated=when(name){"partial","accountless-partial"->1250L;"full","underfunded","archived","accountless-full"->5000L;else->0L}
        val account=when(name){"accountless-full"->JSONObject.NULL;"accountless-partial"->null;else->bank.id}
        val rows=if(name=="empty")wallet.documents else wallet.documents+DocumentRow("f18-copied-$name","goals",JSONObject().put("name","F18 $name").put("target",target).put("allocated",allocated).put("currency","EGP").put("account",account).put("archived",name=="archived").toString(),0L)
        val entries=if(name=="underfunded")wallet.entries.map { if(it.kind==EntryKind.EXPENSE)it.copy(postings=listOf(Posting(bank.id,-6000,Currency.EGP),Posting("food:EGP",6000,Currency.EGP,"food:EGP")))else it }else wallet.entries
        val result=wallet.copy(documents=rows,entries=entries)
        assertEquals(wallet.accounts,result.accounts);assertEquals(if(name=="underfunded")4000L else 8750L,result.balance(bank.id));if(name!="underfunded")assertEquals(wallet.entries,result.entries)
        entries.forEach { it.validate(result.accounts.map { a->a.domain() }.associateBy { a->a.id }) }
        check(allocated in 0..target);assertEquals(if(name=="huge")Long.MAX_VALUE else when(name){"partial","accountless-partial"->3750L;"full","underfunded","archived","accountless-full"->0L;else->5000L},Math.subtractExact(target,allocated))
        if(name.startsWith("accountless-"))assertNull(result.docs("goals").single().let { JSONObject(it.payload).optional("account") })
        observations.put(JSONObject().put("case",identity).put("expectedFontScale",expectedFontScale).put("actualContextFontScale",context.resources.configuration.fontScale).put("actualActivityFontScale",actualActivityFontScale()).put("sourcePhase","copied presentation, no persistence claim").put("hypotheticalCopiedExpense",name=="underfunded").put("copiedBankBalance",result.balance(bank.id)).put("actualOriginalBankBalance",8750)
            .put("copiedGoals",JSONArray(result.docs("goals").map { JSONObject(it.payload) })).put("copiedEntries",JSONArray(result.entries.map(JsonCodec::entry))))
        return result
    }
    private fun render(state:VaultState) {
        check(context.resources.configuration.fontScale==expectedFontScale)
        val ar=arabic;val isDark=dark;val renderIdentity=identity
        checkNotNull(scenario).onActivity { activity->check(activity.resources.configuration.fontScale==expectedFontScale);activity.setContent {
            CompositionLocalProvider(LocalArabic provides ar,LocalAmountsHidden provides false,LocalBusy provides false,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                MaterialTheme(colorScheme=vaultColorScheme(isDark),typography=compactTypography(ar)) {
                    Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
                        key(renderIdentity) { Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            PlansPage(state,model,"goals",onAdd={error("Presentation probe must not add a goal")},onEdit={error("Presentation probe must not edit a goal")},onEntry={error("Presentation probe must not open an entry")})
                        } }
                    }
                }
            }
        } };ui.waitForIdle();check(!imeVisible())
        if(caseName=="archived")showArchived()
        frame("$identity-before")
    }
    private fun paint(target:SemanticsNodeInteraction,name:String,requireWhole:Boolean) {
        reveal(target);frame("$identity-$name");ui.waitForIdle();val box=geometry(target);val node=target.fetchSemanticsNode();val layouts=mutableListOf<TextLayoutResult>()
        target.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)};val raw=layouts.single();val input=raw.layoutInput;check(raw.size==node.size)
        check(context.resources.configuration.fontScale==expectedFontScale);val activityFont=actualActivityFontScale();check(input.density.fontScale==expectedFontScale) { "Paint font ${input.density.fontScale} does not match explicit qaExpectedFontScale=$expectedFontScale" }
        val intrinsics=MultiParagraphIntrinsics(input.text,resolveDefaults(input.style,input.layoutDirection),input.placeholders,input.density,input.fontFamilyResolver)
        val intrinsicWidth=ceil(intrinsics.maxIntrinsicWidth.toDouble()).toInt().coerceIn(input.constraints.minWidth,input.constraints.maxWidth);val width=raw.size.width
        // shortcut: accept only house-calibrated intrinsic/full-width allocations; recalibrate before admitting other widths.
        check(width==intrinsicWidth||width==input.constraints.maxWidth)
        val constraints=input.constraints.copy(minWidth=0,maxWidth=width);val paint=TextLayoutResult(input,MultiParagraph(intrinsics,constraints,input.maxLines,input.overflow),raw.size)
        val glyphs=input.text.text.indices.filter { !input.text[it].isWhitespace()&&Character.getType(input.text[it])!=Character.FORMAT.toInt() }.map { paint.getBoundingBox(it) }
        val full=!paint.didOverflowWidth&&!paint.didOverflowHeight&&paint.lineCount>0&&paint.getLineEnd(paint.lineCount-1,true)==input.text.length&&
            glyphs.all { it.left>=-0.5f&&it.right<=paint.size.width+0.5f&&it.top>=-0.5f&&it.bottom<=paint.size.height+0.5f }&&
            (0 until paint.lineCount).all { !paint.isLineEllipsized(it)&&paint.getLineStart(it)==(if(it==0)0 else paint.getLineEnd(it-1,false))&&paint.getLineLeft(it)>=-0.5f&&paint.getLineRight(it)<=paint.size.width+0.5f&&paint.getLineTop(it)>=-0.5f&&paint.getLineBottom(it)<=paint.size.height+0.5f }
        observations.put(box.put("case","$identity-$name").put("expectedFontScale",expectedFontScale).put("actualContextFontScale",context.resources.configuration.fontScale).put("actualActivityFontScale",activityFont).put("actualPaintFontScale",input.density.fontScale).put("text",input.text.text).put("fullTextPaint",full).put("rawParagraphWidth",raw.multiParagraph.width).put("rawDidOverflowWidth",raw.didOverflowWidth).put("rawDidOverflowHeight",raw.didOverflowHeight)
            .put("paintWidth",width).put("intrinsicWidth",intrinsicWidth).put("resolvedMaxIntrinsicWidth",intrinsics.maxIntrinsicWidth).put("inputConstraints",input.constraints.toString()).put("paintConstraints",constraints.toString()).put("softWrap",input.softWrap)
            .put("didOverflowWidth",paint.didOverflowWidth).put("didOverflowHeight",paint.didOverflowHeight).put("glyphBounds",JSONArray(glyphs.map { it.toString() })).put("lines",JSONArray((0 until paint.lineCount).map { JSONObject().put("start",paint.getLineStart(it)).put("end",paint.getLineEnd(it,false)).put("visibleEnd",paint.getLineEnd(it,true)).put("ellipsized",paint.isLineEllipsized(it)).put("left",paint.getLineLeft(it)).put("right",paint.getLineRight(it)).put("top",paint.getLineTop(it)).put("bottom",paint.getLineBottom(it)) })))
        assertTrue("$identity/$name unsafe native geometry",box.getBoolean("complete"));if(requireWhole)assertTrue("$identity/$name clipped text",full)
    }
    private fun contract(state:VaultState,red:Boolean) {
        if(caseName=="empty") {
            ui.onNodeWithText(label("New savings goal","هدف ادخار جديد")).assertExists();ui.onNodeWithText(label("Edit plan","تعديل الخطة")).assertDoesNotExist()
        }else {
            val j=JSONObject(state.docs("goals").single().payload);val target=j.getLong("target");val allocated=j.getLong("allocated");val accountless=caseName.startsWith("accountless-")
            val expected=listOf(label("Target: ","الهدف: ")+money(target,Currency.EGP),label("Allocated existing savings: ","مدخرات مخصصة: ")+money(allocated,Currency.EGP),label("Remaining to allocate: ","المتبقي للتخصيص: ")+money(Math.subtractExact(target,allocated),Currency.EGP))
            for((index,text)in expected.withIndex()) {
                val node=ui.onNodeWithText(text,useUnmergedTree=true);val exists=ui.onAllNodesWithText(text,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()
                observations.put(JSONObject().put("case",identity).put("requiredLabel",text).put("present",exists))
                // Keep this first assertion before geometry/paint checks so pre-change red identifies the absent Target label.
                if(red)node.assertExists("$identity missing exact goal amount label $index: $text")
            }
            if(!red)observations.put(JSONObject().put("case",identity).put("unlabeledRatioPresent",ui.onAllNodesWithText(money(allocated,Currency.EGP)+" / "+money(target,Currency.EGP),useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()))
            ui.onNodeWithText("F18 $caseName",useUnmergedTree=true).assertExists()
            if(!accountless)ui.onNodeWithText("Compact bank",useUnmergedTree=true).assertExists()
            ui.onNodeWithText(label("Allocation labels existing savings; it does not create money.","التخصيص يصف مدخرات موجودة ولا يخلق أموالاً."),useUnmergedTree=true).assertExists()
            ui.onNodeWithText(label("Edit plan","تعديل الخطة"),useUnmergedTree=true).assertExists()
            ui.onNodeWithText(if(caseName=="archived")label("Restore plan","استعادة الخطة")else label("Archive plan","أرشفة الخطة"),useUnmergedTree=true).assertExists()
            if(caseName=="underfunded")ui.onNodeWithText(label("Savings have fallen below your allocations. Review funding.","انخفضت المدخرات عن المخصصات. راجع التمويل."),useUnmergedTree=true).assertExists()
            if(accountless)for(text in listOf(label("Completed","مكتمل"),label("Partial","جزئي"),label("Savings have fallen below your allocations. Review funding.","انخفضت المدخرات عن المخصصات. راجع التمويل."),"Compact bank")) {
                observations.put(JSONObject().put("case",identity).put("forbiddenText",text).put("present",ui.onAllNodesWithText(text,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()))
                ui.onNodeWithText(text,useUnmergedTree=true).assertDoesNotExist()
            }
            if(caseName=="archived")ui.onNodeWithText(label("Archived · history retained","مؤرشفة · التاريخ محفوظ"),useUnmergedTree=true).assertExists()
            if(red) {
                val status=when(caseName){"archived"->null;"underfunded","accountless-full","accountless-partial"->label("Review funding","راجع التمويل");"full"->label("Completed","مكتمل");else->label("Partial","جزئي")}
                status?.let { ui.onNodeWithText(it,useUnmergedTree=true).assertExists() }
                if(caseName!="full"&&!accountless)ui.onNodeWithText(label("Completed","مكتمل"),useUnmergedTree=true).assertDoesNotExist()
                if(caseName=="archived")ui.onNodeWithText(label("Partial","جزئي"),useUnmergedTree=true).assertDoesNotExist()
            }
        }
        val texts=ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),useUnmergedTree=true).fetchSemanticsNodes()
        for((index,node)in texts.withIndex())paint(ui.onNode(SemanticsMatcher("goal text ${node.id}"){it.id==node.id},useUnmergedTree=true),"text-$index",red)
    }
    private fun cases(red:Boolean) {
        // Partial first is intentional: the first red failure must be the missing explicit Target label.
        for(ar in listOf(false,true))for(isDark in listOf(true,false))for(name in listOf("partial","zero","full","underfunded","archived","huge","empty")) {
            check(context.resources.configuration.fontScale==expectedFontScale)
            arabic=ar;dark=isDark;caseName=name;val copied=fixture(name);render(copied);contract(copied,red)
        }
    }
    @Test fun captureGoalCardBaselineInFourModes()=guarded(false) { cases(false) }
    private fun accountlessCases() {
        for(ar in listOf(false,true))for(isDark in listOf(true,false))for(name in listOf("accountless-full","accountless-partial")) {
            check(context.resources.configuration.fontScale==expectedFontScale)
            arabic=ar;dark=isDark;caseName=name;val copied=fixture(name);render(copied)
            val review=label("Review funding","راجع التمويل")
            observations.put(JSONObject().put("case",identity).put("requiredStatus",review).put("present",ui.onAllNodesWithText(review,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()))
            ui.onNodeWithText(review,useUnmergedTree=true).assertExists("$identity missing required accountless funding status: $review")
            contract(copied,true)
        }
    }
    @Test fun goalCardAmountsAndFundingStatesAreExplicitInFourModes()=guarded(true) { cases(true);accountlessCases() }
    @Test fun accountlessGoalsRequireFundingReviewInFourModes()=guarded(true) { accountlessCases() }
    @Test fun aggregateGoalReservationsRequireFundingReviewInFourModes()=guarded(true) {
        for(ar in listOf(false,true))for(isDark in listOf(true,false)) {
            check(context.resources.configuration.fontScale==expectedFontScale)
            arabic=ar;dark=isDark;caseName="reservation-overflow"
            val bank=wallet.userAccounts().single()
            val goals=(1..2).map { index->DocumentRow("f18-copied-reservation-overflow-$index","goals",JSONObject()
                .put("name","F18 reservation overflow $index").put("target",Long.MAX_VALUE).put("allocated",Long.MAX_VALUE)
                .put("currency","EGP").put("account",bank.id).put("archived",false).toString(),0L) }
            val copied=wallet.copy(documents=wallet.documents+goals)
            assertEquals(wallet.accounts,copied.accounts);assertEquals(wallet.entries,copied.entries);assertEquals(8750L,copied.balance(bank.id))
            assertEquals(2,copied.docs("goals").size)
            goals.forEach { row->val j=JSONObject(row.payload);assertEquals(Long.MAX_VALUE,j.getLong("target"));assertEquals(Long.MAX_VALUE,j.getLong("allocated"));assertEquals(0L,Math.subtractExact(j.getLong("target"),j.getLong("allocated")));assertEquals(bank.id,j.getString("account"));assertFalse(j.getBoolean("archived")) }
            observations.put(JSONObject().put("case",identity).put("expectedFontScale",expectedFontScale).put("actualContextFontScale",context.resources.configuration.fontScale).put("actualActivityFontScale",actualActivityFontScale())
                .put("sourcePhase","copied presentation, no persistence claim").put("copiedBankBalance",copied.balance(bank.id)).put("actualOriginalBankBalance",8750)
                .put("copiedGoals",JSONArray(goals.map { JSONObject(it.payload) })).put("copiedEntries",JSONArray(copied.entries.map(JsonCodec::entry))))
            render(copied)
            for(index in 1..2)assertEquals("$identity unique goal title $index",1,ui.onAllNodesWithText("F18 reservation overflow $index",useUnmergedTree=true).fetchSemanticsNodes().size)
            val expected=listOf(
                label("Target: ","الهدف: ")+money(Long.MAX_VALUE,Currency.EGP),
                label("Allocated existing savings: ","مدخرات مخصصة: ")+money(Long.MAX_VALUE,Currency.EGP),
                label("Remaining to allocate: ","المتبقي للتخصيص: ")+money(0L,Currency.EGP),
                label("Review funding","راجع التمويل"),
                label("Savings have fallen below your allocations. Review funding.","انخفضت المدخرات عن المخصصات. راجع التمويل."),
                "Compact bank",
                label("Allocation labels existing savings; it does not create money.","التخصيص يصف مدخرات موجودة ولا يخلق أموالاً."),
                label("Edit plan","تعديل الخطة"),label("Archive plan","أرشفة الخطة"))
            for(text in expected) {
                val count=ui.onAllNodesWithText(text,useUnmergedTree=true).fetchSemanticsNodes().size
                observations.put(JSONObject().put("case",identity).put("requiredText",text).put("expectedCount",2).put("actualCount",count))
                assertEquals("$identity requires exact text on both goals: $text",2,count)
            }
            for(text in listOf(label("Completed","مكتمل"),label("Partial","جزئي"))) {
                val count=ui.onAllNodesWithText(text,useUnmergedTree=true).fetchSemanticsNodes().size
                observations.put(JSONObject().put("case",identity).put("forbiddenText",text).put("actualCount",count));assertEquals("$identity invalid funded status: $text",0,count)
            }
            val texts=ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),useUnmergedTree=true).fetchSemanticsNodes()
            for((index,node)in texts.withIndex())paint(ui.onNode(SemanticsMatcher("goal text ${node.id}"){it.id==node.id},useUnmergedTree=true),"text-$index",true)
        }
    }
    @Test fun copiedExtremeNativeEgpHistoryHasWholeTextInFourModes()=guarded(true) {
        val bank=wallet.userAccounts().single();val currency=Currency.EGP
        assertEquals(currency.name,bank.currency)
        val accounts=wallet.accounts.map { it.domain() }.associateBy { it.id };val equity=accounts.getValue("equity:EGP")
        assertEquals(AccountType.EQUITY,equity.type);assertEquals(currency,equity.currency);assertFalse(equity.archived)
        val day=java.time.LocalDate.parse("2026-10-20");val zone=wallet.homeZone();val at=day.atTime(12,0).atZone(zone).toInstant()
        check(day.isBefore(java.time.LocalDate.now(zone)))
        for(ar in listOf(false,true))for(isDark in listOf(true,false))for((name,minor)in listOf("positive-max" to Long.MAX_VALUE,"negative-max" to -Long.MAX_VALUE)) {
            check(context.resources.configuration.fontScale==expectedFontScale)
            arabic=ar;dark=isDark;caseName="history-$name"
            val opening=JournalEntry("f18-copied-history-$name","f18-copied-history-$name",EntryKind.OPENING,at,"Hypothetical copied history only",listOf(Posting(bank.id,minor,currency),Posting(equity.id,Math.negateExact(minor),currency)))
            opening.validate(accounts)
            val copied=wallet.copy(entries=listOf(opening))
            assertEquals(wallet.accounts,copied.accounts);assertEquals(wallet.documents,copied.documents);assertEquals(8750L,wallet.balance(bank.id));assertEquals(minor,copied.balance(bank.id))
            assertTrue(copied.fxSnapshots().isEmpty())
            val points=BalanceHistory.daily(copied.accounts.map { it.domain() },copied.entries,copied.fxSnapshots(),currency,day,day,bank.id,zone,at)
            assertEquals(listOf(BalancePoint(day,Money(minor,currency),true,null)),points)
            val amount=if(minor>0)"\u206692233720368547758.07 EGP\u2069"else"\u2066-92233720368547758.07 EGP\u2069"
            assertEquals(amount,money(minor,currency))
            val first=label("First known: ","أول رصيد معلوم: ")+amount;val last=label("Last known: ","آخر رصيد معلوم: ")+amount
            observations.put(JSONObject().put("case",identity).put("expectedFontScale",expectedFontScale).put("actualContextFontScale",context.resources.configuration.fontScale).put("actualActivityFontScale",actualActivityFontScale())
                .put("sourcePhase","copied history presentation; hypothetical OPENING replaces copied entries only; no persistence or full Statistics period/header claim")
                .put("financialMutation",false).put("appearanceMutation",false).put("copiedAccountId",bank.id).put("copiedBankBalanceMinor",minor).put("actualOriginalBankBalanceMinor",8750)
                .put("requestedFrom",day.toString()).put("requestedThrough",day.toString()).put("homeZone",zone.id).put("openingAt",at.toString()).put("domainAsOf",at.toString()).put("nativeCurrency",currency.name)
                .put("copiedEntries",JSONArray(copied.entries.map(JsonCodec::entry))).put("expectedPoint",JSONObject().put("day",day.toString()).put("minor",minor).put("currency",currency.name).put("complete",true).put("fxId",JSONObject.NULL))
                .put("requiredTexts",JSONArray(listOf(day.toString(),amount,first,last))).put("selection","Real section initializes native EGP from copied account; no selection activation, OS click, keyboard or reader acceptance"))
            val renderIdentity=identity
            checkNotNull(scenario).onActivity { activity->check(activity.resources.configuration.fontScale==expectedFontScale);activity.setContent {
                CompositionLocalProvider(LocalArabic provides ar,LocalAmountsHidden provides false,LocalBusy provides false,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    MaterialTheme(colorScheme=vaultColorScheme(isDark),typography=compactTypography(ar)) {
                        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
                            key(renderIdentity) { Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                BalanceHistorySection(copied,day,day,bank.id)
                            } }
                        }
                    }
                }
            } };ui.waitForIdle();check(!imeVisible())
            ui.waitUntil(10000) { ui.onAllNodesWithText(first,useUnmergedTree=true).fetchSemanticsNodes().size==1 }
            frame("$identity-before")
            ui.onNodeWithContentDescription(label("History currency","عملة التاريخ")).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"EGP"))
            for(text in listOf(label("Daily closing balances","أرصدة الإقفال اليومية"),day.toString(),amount,first,last)) {
                val count=ui.onAllNodesWithText(text,useUnmergedTree=true).fetchSemanticsNodes().size
                observations.put(JSONObject().put("case",identity).put("requiredText",text).put("expectedCount",1).put("actualCount",count))
                assertEquals("$identity requires exact text: $text",1,count)
            }
            ui.onNodeWithText(label("Rates missing","أسعار مفقودة"),useUnmergedTree=true).assertDoesNotExist()
            val texts=ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),useUnmergedTree=true).fetchSemanticsNodes()
            assertTrue("$identity requires real history text layouts",texts.isNotEmpty())
            for((index,node)in texts.withIndex())paint(ui.onNode(SemanticsMatcher("history text ${node.id}"){it.id==node.id},useUnmergedTree=true),"text-$index",true)
        }
    }
}
