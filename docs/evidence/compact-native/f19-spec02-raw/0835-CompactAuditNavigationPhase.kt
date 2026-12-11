package com.saldovault.app

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RectF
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
import androidx.compose.material3.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.MultiParagraph
import androidx.compose.ui.text.MultiParagraphIntrinsics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.resolveDefaults
import androidx.compose.ui.text.style.TextDirection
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
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** Native presentation baselines. Copied entries only; never submit a reversal or change settings. */
class CompactAuditNavigationPhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var wallet:VaultState
    private lateinit var fixture:VaultState
    private lateinit var folder:File
    private lateinit var scenario:ActivityScenario<ComponentActivity>
    private lateinit var model:VaultModel
    private val observations=JSONArray()
    private val failures=mutableListOf<String>()
    private val sameNote="Compact lunch · غداء مشترك"
    private var arabic=false
    private var dark=true
    private val mode get()="${if(arabic)"ar"else"en"}-${if(dark)"dark"else"light"}"
    private fun label(en:String,ar:String)=if(arabic)ar else en
    private fun write(name:String,value:JSONObject) {
        val file=File(folder,"$name.json");check(!file.exists());val bytes=value.toString(2).toByteArray(Charsets.UTF_8)
        FileOutputStream(file).use { it.write(bytes);it.fd.sync() };check(file.readBytes().contentEquals(bytes))
    }
    private fun rawWallet():JSONObject=runBlocking { repo.db.withTransaction {
        JSONObject().put("fingerprint",repo.fingerprint())
            .put("accounts",JSONArray(repo.dao.accounts().sortedBy { it.id }.map { a->JSONObject().put("id",a.id).put("name",a.name).put("currency",a.currency).put("type",a.type).put("archived",a.archived) }))
            .put("entries",JSONArray(repo.dao.entries().sortedBy { it.entry.id }.map { e->JSONObject().put("journal",JsonCodec.entry(e.domain())).put("rawPostings",JSONArray(e.postings.sortedBy { it.id }.map { p->JSONObject().put("id",p.id).put("entryId",p.entryId).put("accountId",p.accountId).put("signedMinor",p.signedMinor).put("currency",p.currency).put("categoryId",p.categoryId?:JSONObject.NULL) })) }))
            .put("documents",JSONArray(repo.dao.documents().sortedBy { it.id }.map { d->JSONObject().put("id",d.id).put("kind",d.kind).put("payload",d.payload).put("updatedAt",d.updatedAt) }))
    } }
    private fun screenshot(name:String):Bitmap {
        val bitmap=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        try { val file=File(folder,"$name.png");check(!file.exists());FileOutputStream(file).use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it));it.fd.sync() } }
        catch(t:Throwable){bitmap.recycle();throw t};return bitmap
    }
    private fun frame(name:String) { screenshot(name).recycle() }
    private fun imeVisible():Boolean {
        if(Build.VERSION.SDK_INT>=34)instrumentation.uiAutomation.clearCache()
        return instrumentation.uiAutomation.windows.any { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }
    }
    private fun shell(command:String) {
        val output=ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
        assertTrue(String(output,Charsets.UTF_8),output.isEmpty());instrumentation.waitForIdleSync();ui.waitForIdle()
    }
    private fun guarded(name:String,body:()->Unit) {
        check(Build.VERSION.SDK_INT>=30&&Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).isEmpty()) { "Reader acceptance is a separate phase" }
        for(p in listOf(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS))assertNotEquals(p,PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(p))
        runBlocking { withTimeout(20000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }} }
        wallet=runBlocking { repo.snapshot() };val bank=wallet.userAccounts().single()
        assertEquals("Compact bank",bank.name);assertEquals("EGP",bank.currency);assertEquals("ASSET",bank.type);assertFalse(bank.archived)
        assertEquals(2,wallet.entries.size);assertEquals(8750L,wallet.balance(bank.id))
        val expense=wallet.entries.single { it.kind==EntryKind.EXPENSE }
        assertEquals(listOf(Posting(bank.id,10000,Currency.EGP),Posting("equity:EGP",-10000,Currency.EGP)).sortedBy { it.accountId },wallet.entries.single { it.kind==EntryKind.OPENING }.postings.sortedBy { it.accountId })
        assertEquals(listOf(Posting(bank.id,-1250,Currency.EGP),Posting("food:EGP",1250,Currency.EGP,"food:EGP")).sortedBy { it.accountId },expense.postings.sortedBy { it.accountId })
        check(wallet.setting("appLock","false")=="false"&&wallet.setting("privacyScreen","true")=="false"&&wallet.setting("hideAmounts","false")=="false")
        check(listOf("candidate","source","voice","voicechunk").all { wallet.docs(it).isEmpty() })
        val evaluation=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,24}").matches(evaluation))
        folder=File(context.filesDir,"qa-compact-audit/$evaluation/$name");check(!folder.exists()&&folder.mkdirs())
        val original=rawWallet();write("before",original)
        val first=expense.copy(id="audit-memory-first",idempotencyKey="audit-memory-first",occurredAt=Instant.parse("2026-10-10T09:15:00Z"),note=sameNote)
        val second=first.copy(id="audit-memory-second",idempotencyKey="audit-memory-second",postings=listOf(Posting(bank.id,-2350,Currency.EGP),Posting("food:EGP",2350,Currency.EGP,"food:EGP")))
        fixture=wallet.copy(entries=listOf(first,second,wallet.entries.single { it.kind==EntryKind.OPENING }))
        fixture.entries.forEach { it.validate(fixture.accounts.map { a->a.domain() }.associateBy { a->a.id }) }
        write("fixture",JSONObject().put("scope","In-memory native presentation only; not persisted audit/reversal acceptance").put("entries",JSONArray(fixture.entries.map(JsonCodec::entry))).put("fontScale",context.resources.configuration.fontScale))
        val automation=instrumentation.uiAutomation;val flags=automation.serviceInfo.flags;var primary:Throwable?=null
        try {
            automation.serviceInfo=automation.serviceInfo.apply { this.flags=this.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
            scenario=ActivityScenario.launch(ComponentActivity::class.java);scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
            body();write("observations",JSONObject().put("observations",observations).put("failures",JSONArray(failures)));assertTrue(failures.joinToString(),failures.isEmpty())
        }catch(t:Throwable){primary=t;runCatching { write("failure",JSONObject().put("failure",t.stackTraceToString()).put("observations",observations).put("failures",JSONArray(failures))) }.exceptionOrNull()?.let(t::addSuppressed);runCatching { frame("failure") }.exceptionOrNull()?.let(t::addSuppressed);throw t}
        finally {
            var cleanup:Throwable?=null;fun attempt(block:()->Unit){try{block()}catch(t:Throwable){if(cleanup==null)cleanup=t else cleanup!!.addSuppressed(t)}}
            attempt { if(::scenario.isInitialized)scenario.close() }
            attempt { val after=rawWallet();val exact=listOf("accounts","entries","documents").all { original.getJSONArray(it).toString()==after.getJSONArray(it).toString() };write("guard",JSONObject().put("beforeFingerprint",original.getString("fingerprint")).put("after",after).put("rawRowsUnchanged",exact));assertTrue("Raw original rows/settings changed",exact);assertEquals(original.getString("fingerprint"),after.getString("fingerprint")) }
            attempt { automation.serviceInfo=automation.serviceInfo.apply { this.flags=flags } }
            cleanup?.let { if(primary==null)throw it else primary!!.addSuppressed(it) }
        }
    }
    private fun modes(page:String,check:()->Unit) {
        for(ar in listOf(false,true))for(isDark in listOf(true,false)) {
            arabic=ar;dark=isDark;val identity="$page-$mode"
            scenario.onActivity { it.setContent { CompositionLocalProvider(LocalArabic provides ar,LocalAmountsHidden provides false,LocalBusy provides false,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                MaterialTheme(colorScheme=vaultColorScheme(isDark),typography=compactTypography(ar)){Surface(Modifier.fillMaxSize()){Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) { key(identity) {
                    if(page=="audit")AuditPage(fixture,model)else {
                        Box(Modifier.fillMaxWidth().testTag("audit-menu-wrapper")){MenuRow(label("Corrections & history","التصحيح والتاريخ")){error("Direction probe must not navigate")}}
                        Surface(color=MaterialTheme.colorScheme.surface) { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Row(Modifier.padding(12.dp),horizontalArrangement=Arrangement.spacedBy(24.dp)) {
                            Text("›",Modifier.testTag("chevron-reference-right"),color=MaterialTheme.colorScheme.onSurfaceVariant,style=LocalTextStyle.current.copy(textDirection=TextDirection.Ltr))
                            Text("‹",Modifier.testTag("chevron-reference-left"),color=MaterialTheme.colorScheme.onSurfaceVariant,style=LocalTextStyle.current.copy(textDirection=TextDirection.Ltr))
                        } } }
                    }
                } } } }
            } } };ui.waitForIdle();check()
        }
    }
    private fun node(id:Int)=ui.onNode(SemanticsMatcher("semantics id $id"){it.id==id},useUnmergedTree=true)
    private fun descendants(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::descendants)
    private fun texts(n:SemanticsNode)=descendants(n).flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { a->a.text } }
    private fun dialogScoped(n:SemanticsNode)=generateSequence(n){it.parent}.any { isDialog().matches(it) }
    private fun reveal(target:SemanticsNodeInteraction) {
        ui.waitForIdle()
        if(runCatching { geometry(target).getBoolean("complete") }.getOrDefault(false))return
        val scrollable=generateSequence(target.fetchSemanticsNode().parent){it.parent}.any { it.config.getOrNull(SemanticsActions.ScrollBy)!=null }
        if(scrollable){target.performScrollTo();ui.waitForIdle()}
        // Unscrollable headings/actions stay in place; the strict geometry/text oracle rejects clipping.
    }
    private fun reverse(index:Int)=ui.onAllNodes(hasText(label("Reverse record","عكس القيد")) and hasClickAction())[index]
    private fun historyRow(index:Int):SemanticsNodeInteraction {
        var candidate=reverse(index).fetchSemanticsNode().parent
        val note=if(index<2)sameNote else openingNote()
        while(candidate!=null) {
            if(texts(candidate).count { it==note }==1)return node(candidate.id)
            candidate=candidate.parent
        }
        error("No independently scoped native audit row for index $index")
    }
    private fun openingNote():String {
        val note=fixture.entries.last().note
        return if(note=="Opening balance")label("Opening balance","الرصيد الافتتاحي")else note
    }
    private fun geometry(target:SemanticsNodeInteraction):JSONObject {
        target.assertIsDisplayed();val n=target.fetchSemanticsNode();val at=n.positionOnScreen;val visual=RectF(at.x,at.y,at.x+n.size.width,at.y+n.size.height)
        val touch=n.touchBoundsInRoot;val root=n.boundsInRoot
        val hit=RectF(at.x+touch.left-root.left,at.y+touch.top-root.top,at.x+touch.right-root.left,at.y+touch.bottom-root.top).apply { union(visual) }
        if(Build.VERSION.SDK_INT>=34)instrumentation.uiAutomation.clearCache()
        val windows=instrumentation.uiAutomation.windows
        val focused=windows.single { it.type==AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused&&it.isActive&&it.root?.packageName?.toString()==context.packageName }
        val native=Rect().also(focused::getBoundsInScreen);var viewport=RectF();var activityFocused=false
        scenario.onActivity { a->val bounds=a.windowManager.currentWindowMetrics.bounds;val insets=a.window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout());viewport=RectF((bounds.left+insets.left).toFloat(),(bounds.top+insets.top).toFloat(),(bounds.right-insets.right).toFloat(),(bounds.bottom-insets.bottom).toFloat());activityFocused=a.hasWindowFocus() }
        val ime=windows.filter { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }.map { Rect().also(it::getBoundsInScreen) };check(ime.size<=1)
        fun named(root:android.view.accessibility.AccessibilityNodeInfo?,value:String):Boolean {
            if(root==null)return false
            if(listOf(root.text,root.contentDescription,root.hintText).any { it?.toString()==value })return true
            return (0 until root.childCount).any { named(root.getChild(it),value) }
        }
        val inDialog=dialogScoped(n)
        val dialogMatches=inDialog&&named(focused.root,label("Reverse this record?","عكس هذا القيد؟"))&&named(focused.root,label("Correction reason","سبب التصحيح"))&&named(focused.root,label("Cancel","إلغاء"))
        val correctFocus=if(inDialog)dialogMatches else activityFocused
        val complete=correctFocus&&!visual.isEmpty&&root.width+0.5f>=n.size.width&&root.height+0.5f>=n.size.height&&RectF(native).contains(visual)&&viewport.contains(visual)
        return JSONObject().put("windowId",focused.id).put("nativeWindow",native.toShortString()).put("activityWindowFocused",activityFocused).put("dialogScoped",inDialog).put("nativeDialogContentMatches",dialogMatches).put("correctFocus",correctFocus).put("focusRule",if(inDialog)"Dialog scope and title/reason/Cancel in the active/focused native window"else"Activity and native app window both focused").put("viewport",viewport.toShortString()).put("visual",visual.toShortString()).put("touch",hit.toShortString())
            .put("boundsInRoot",root.toString()).put("size",n.size.toString()).put("complete",complete).put("touchContained",RectF(native).contains(hit)&&viewport.contains(hit))
            .put("ime",JSONArray(ime.map { it.toShortString() })).put("touchClearOfIme",ime.all { hit.bottom<=it.top })
    }
    private fun tap(target:SemanticsNodeInteraction,name:String) {
        check(!imeVisible()) { "Close the actual keyboard before physical $name" };reveal(target);target.assertIsEnabled();ui.waitForIdle()
        var receipt=JSONObject();var signature="";var since=0L
        ui.waitUntil(10000) { receipt=geometry(target);val next=receipt.toString();if(next!=signature){signature=next;since=SystemClock.elapsedRealtime();false}else SystemClock.elapsedRealtime()-since>=100 }
        observations.put(receipt.put("case","$mode-$name").put("routing","OS input tap"));check(receipt.getBoolean("complete")&&receipt.getBoolean("touchContained")&&receipt.getBoolean("touchClearOfIme"))
        val n=target.fetchSemanticsNode();val d=n.layoutInfo.density.density;assertTrue(n.touchBoundsInRoot.width+0.5f>=48*d&&n.touchBoundsInRoot.height+0.5f>=48*d)
        shell("input tap ${(n.positionOnScreen.x+n.size.width/2).toInt()} ${(n.positionOnScreen.y+n.size.height/2).toInt()}")
    }
    private fun wholeText(target:SemanticsNodeInteraction,name:String):TextLayoutResult {
        reveal(target);val box=geometry(target);val values=mutableListOf<TextLayoutResult>();target.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(values)}
        val raw=values.single();val input=raw.layoutInput;check(input.softWrap)
        // Same pinned String paint constraints as LedgerViewsPhase, with every clipping predicate retained.
        val intrinsics=MultiParagraphIntrinsics(input.text,resolveDefaults(input.style,input.layoutDirection),input.placeholders,input.density,input.fontFamilyResolver)
        val width=ceil(intrinsics.maxIntrinsicWidth.toDouble()).toInt().coerceIn(input.constraints.minWidth,input.constraints.maxWidth);check(width==raw.size.width)
        val paint=TextLayoutResult(input,MultiParagraph(intrinsics,input.constraints.copy(minWidth=0,maxWidth=width),input.maxLines,input.overflow),raw.size)
        val full=box.getBoolean("complete")&&!paint.didOverflowWidth&&!paint.didOverflowHeight&&paint.lineCount>0&&paint.getLineEnd(paint.lineCount-1,visibleEnd=true)==input.text.length&&
            (0 until paint.lineCount).all { !paint.isLineEllipsized(it)&&paint.getLineLeft(it)>=-0.5f&&paint.getLineRight(it)<=paint.size.width+0.5f&&paint.getLineBottom(it)<=paint.size.height+0.5f }
        observations.put(box.put("case","$mode-$name").put("text",input.text.text).put("full",full).put("rawParagraphWidth",raw.multiParagraph.width).put("paintWidth",width)
            .put("didOverflowWidth",paint.didOverflowWidth).put("didOverflowHeight",paint.didOverflowHeight).put("lines",JSONArray((0 until paint.lineCount).map { JSONObject().put("left",paint.getLineLeft(it)).put("right",paint.getLineRight(it)).put("bottom",paint.getLineBottom(it)).put("visibleEnd",paint.getLineEnd(it,true)).put("ellipsis",paint.isLineEllipsized(it)) })))
        if(!full)failures+="$mode/$name: incomplete painted text";return paint
    }
    private fun contextIn(scope:SemanticsNodeInteraction,index:Int,name:String) {
        val unmerged=node(scope.fetchSemanticsNode().id)
        reveal(unmerged);val scopeBox=geometry(unmerged);observations.put(scopeBox.put("case","$mode-$name-scope"));if(!dialogScoped(unmerged.fetchSemanticsNode())&&!scopeBox.getBoolean("complete"))failures+="$mode/$name: incomplete history row"
        val entry=fixture.entries[index];val posting=entry.postings.single { it.accountId==wallet.userAccounts().single().id }
        val expectedDate=DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM,FormatStyle.SHORT).withLocale(Locale.forLanguageTag(if(arabic)"ar"else"en")).withZone(wallet.homeZone()).format(entry.occurredAt)
        val required=listOf("Compact bank",money(posting.signedMinor,Currency.EGP,signed=true),expectedDate,if(index<2)sameNote else openingNote())
        val content=texts(unmerged.fetchSemanticsNode()).joinToString("\n");val missing=required.filterNot(content::contains)
        observations.put(JSONObject().put("case","$mode-$name").put("entryId",entry.id).put("expectedSignedMinor",posting.signedMinor).put("required",JSONArray(required)).put("observed",content).put("missing",JSONArray(missing)))
        if(missing.isNotEmpty())failures+="$mode/$name: missing $missing"
        fun editable(n:SemanticsNode)=n.config.getOrNull(SemanticsActions.SetText)!=null||n.config.getOrNull(SemanticsProperties.EditableText)!=null||n.config.getOrNull(SemanticsProperties.InputText)!=null
        val candidates=descendants(unmerged.fetchSemanticsNode()).filter { it.config.getOrNull(SemanticsActions.GetTextLayoutResult)!=null&&(it.config.getOrNull(SemanticsProperties.Text)?.isNotEmpty()==true||editable(it)) }
        candidates.forEachIndexed { i,semantic->
            if(editable(semantic)) {
                // A field can inherit label Text; its real editable layout is not synthetic String Text.
                val input=node(semantic.id);reveal(input);val box=geometry(input);val layouts=mutableListOf<TextLayoutResult>()
                input.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
                observations.put(box.put("case","$mode-$name-input-$i").put("layoutKind","Editable input; excluded only from String paint reconstruction")
                    .put("semanticsText",JSONArray(semantic.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }))
                    .put("editableText",semantic.config.getOrNull(SemanticsProperties.EditableText)?.text?:JSONObject.NULL)
                    .put("inputText",semantic.config.getOrNull(SemanticsProperties.InputText)?.text?:JSONObject.NULL)
                    .put("layouts",JSONArray(layouts.map { layout->JSONObject().put("text",layout.layoutInput.text.text).put("softWrap",layout.layoutInput.softWrap).put("size",layout.size.toString()).put("constraints",layout.layoutInput.constraints.toString()) })))
                if(!box.getBoolean("complete"))failures+="$mode/$name-input-$i: incomplete editable field bounds"
            }else wholeText(node(semantic.id),"$name-text-$i")
        };frame("$mode-$name")
    }
    private fun cancel(name:String) {
        assertFalse(imeVisible());tap(ui.onNode(hasText(label("Cancel","إلغاء")) and hasClickAction() and hasAnyAncestor(isDialog())),name)
        ui.waitUntil(10000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty()}
    }
    @Test fun auditRowsAndReversalConfirmationsIdentifyExactRecord()=guarded("context") {
        modes("audit") {
            for(index in fixture.entries.indices) {
                contextIn(historyRow(index),index,"row-$index")
                tap(reverse(index),"open-$index");ui.waitUntil(10000){ui.onAllNodes(isDialog()).fetchSemanticsNodes().size==1}
                contextIn(ui.onNode(isDialog()),index,"confirmation-$index");cancel("cancel-$index")
            }
        }
    }
    @Test fun cancellingReasonDoesNotPrefillDifferentRecord()=guarded("cancel-reason") {
        modes("audit") {
            tap(reverse(0),"open-first")
            val field=ui.onNode(hasText(label("Correction reason","سبب التصحيح")) and hasSetTextAction() and hasAnyAncestor(isDialog()))
            tap(field,"focus-reason");ui.waitUntil(10000){imeVisible()};val reason=label("Discard this reason","سبب لن يُحفظ");field.performTextInput(reason)
            assertEquals(reason,field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text);frame("$mode-typed-reason")
            shell("input keyevent 4");ui.waitUntil(10000){!imeVisible()};ui.onNode(isDialog()).assertExists();frame("$mode-ime-closed")
            cancel("cancel-first");tap(reverse(1),"open-second")
            val second=ui.onNode(hasText(label("Correction reason","سبب التصحيح")) and hasSetTextAction() and hasAnyAncestor(isDialog()))
            val actual=second.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
            val secondBox=geometry(second);observations.put(secondBox.put("case","$mode-second-reason").put("firstEntryId",fixture.entries[0].id).put("secondEntryId",fixture.entries[1].id).put("expected","").put("actual",actual));frame("$mode-second-reason");assertTrue("Reopened reason field is clipped",secondBox.getBoolean("complete"))
            if(actual.isNotEmpty())failures+="$mode: cancelled reason leaked into another record"
            if(imeVisible()){shell("input keyevent 4");ui.waitUntil(10000){!imeVisible()}}
            cancel("cancel-second")
        }
    }
    private data class Ink(val grid:DoubleArray,val bend:Double,val pixels:Int,val bounds:Rect) {
        fun json()=JSONObject().put("bend",bend).put("pixels",pixels).put("inkBounds",bounds.toShortString()).put("normalizedGrid",JSONArray(grid.toList()))
    }
    private fun ink(bitmap:Bitmap,target:SemanticsNodeInteraction):Ink {
        val n=target.fetchSemanticsNode();val at=n.positionOnScreen
        val crop=Rect(floor(at.x.toDouble()).toInt(),floor(at.y.toDouble()).toInt(),ceil((at.x+n.size.width).toDouble()).toInt(),ceil((at.y+n.size.height).toDouble()).toInt())
        check(crop.left>=0&&crop.top>=0&&crop.right<=bitmap.width&&crop.bottom<=bitmap.height&&!crop.isEmpty)
        val corners=listOf(bitmap.getPixel(crop.left,crop.top),bitmap.getPixel(crop.right-1,crop.top),bitmap.getPixel(crop.left,crop.bottom-1),bitmap.getPixel(crop.right-1,crop.bottom-1))
        val background=corners.groupingBy { it }.eachCount().maxBy { it.value }.key
        fun weight(x:Int,y:Int):Double { val color=bitmap.getPixel(x,y);val delta=maxOf(abs(Color.red(color)-Color.red(background)),abs(Color.green(color)-Color.green(background)),abs(Color.blue(color)-Color.blue(background)));return if(delta>=24)delta/255.0 else 0.0 }
        val points=mutableListOf<Triple<Int,Int,Double>>()
        for(y in crop.top until crop.bottom)for(x in crop.left until crop.right){val w=weight(x,y);if(w>0)points+=Triple(x,y,w)}
        check(points.size>=8) { "Chevron has too few independently visible ink pixels" }
        val box=Rect(points.minOf { it.first },points.minOf { it.second },points.maxOf { it.first }+1,points.maxOf { it.second }+1);check(box.width()>=3&&box.height()>=5)
        fun meanX(band:(Double)->Boolean):Double { val selected=points.filter { band((it.second-box.top+0.5)/box.height()) };check(selected.isNotEmpty());return selected.sumOf { (it.first-box.left+0.5)*it.third }/selected.sumOf { it.third }/box.width() }
        val bend=meanX { it in 0.35..0.65 }-meanX { it<=0.25||it>=0.75 }
        val grid=DoubleArray(32*32)
        for(y in 0 until 32)for(x in 0 until 32)grid[y*32+x]=weight(box.left+((x+0.5)*box.width()/32).toInt().coerceAtMost(box.width()-1),box.top+((y+0.5)*box.height()/32).toInt().coerceAtMost(box.height()-1))
        return Ink(grid,bend,points.size,box)
    }
    @Test fun menuChevronPointsInPhysicalNavigationDirection()=guarded("chevron") {
        modes("menu") {
            val glyph=ui.onNode(SemanticsMatcher("MenuRow chevron text"){n->n.config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text?.let { it in listOf("‹","›") }==true} and hasAnyAncestor(hasTestTag("audit-menu-wrapper")),useUnmergedTree=true)
            val right=ui.onNodeWithTag("chevron-reference-right",useUnmergedTree=true);val left=ui.onNodeWithTag("chevron-reference-left",useUnmergedTree=true)
            wholeText(glyph,"menu-glyph");wholeText(right,"reference-right");wholeText(left,"reference-left")
            val bitmap=screenshot("$mode-chevron-original")
            try {
                val r=ink(bitmap,right);val l=ink(bitmap,left);val target=ink(bitmap,glyph)
                check(r.bend>0.15&&l.bend< -0.15) { "Native LTR arrow references failed physical-shape calibration: ${r.bend}/${l.bend}" }
                fun distance(a:Ink,b:Ink)=a.grid.indices.sumOf { abs(a.grid[it]-b.grid[it]) }/a.grid.size
                val separation=distance(r,l);check(separation>0.05)
                val toRight=distance(target,r);val toLeft=distance(target,l);val actual=if(toRight<toLeft)"right"else"left"
                check(abs(toRight-toLeft)>separation*0.2&&if(actual=="right")target.bend>0.15 else target.bend< -0.15) { "Ambiguous raster direction; do not infer from Unicode" }
                val expected=if(arabic)"left"else"right"
                observations.put(JSONObject().put("case","$mode-physical-chevron").put("expected",expected).put("actual",actual).put("rightReference",r.json()).put("leftReference",l.json()).put("target",target.json()).put("distanceRight",toRight).put("distanceLeft",toLeft).put("referenceSeparation",separation))
                if(actual!=expected)failures+="$mode: expected physical $expected chevron; raster points $actual"
            }finally { bitmap.recycle() }
        }
    }
}
