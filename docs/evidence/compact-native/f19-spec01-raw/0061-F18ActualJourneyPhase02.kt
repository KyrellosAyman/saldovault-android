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
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.WindowInsets
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inspector.WindowInspector
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.text.*
import androidx.compose.ui.state.ToggleableState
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
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.ceil

/** SOURCE CANDIDATE ONLY. Actual metadata/history journeys; no financial writes or reader acceptance. */
class F18ActualJourneyPhase02 {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val expectedFontScale=requireNotNull(InstrumentationRegistry.getArguments().getString("qaExpectedFontScale")).let { require(it=="1.0"||it=="2.0");it.toFloat() }
    private lateinit var wallet:VaultState
    private lateinit var original:JSONObject
    private lateinit var folder:File
    private lateinit var model:VaultModel
    private var appearance=emptyMap<String,DocumentRow?>()
    private var scenario:ActivityScenario<MainActivity>?=null
    private val observations=JSONArray()
    private var arabic=false
    private var dark=true
    private var goalName:String?=null
    private var goalId:String?=null
    private val revisions=linkedMapOf<String,DocumentRow>()
    private var checkpoint=0
    private var settlementRefused=false
    private var restorationVerified=false
    private var route="more"
    private val mode get()="${if(arabic)"ar"else"en"}-${if(dark)"dark"else"light"}"
    private val bank get()=wallet.userAccounts().single()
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
    private fun syncDirectory(file:File) {
        val fd=android.system.Os.open(checkNotNull(file.parent),android.system.OsConstants.O_RDONLY,0)
        try { android.system.Os.fsync(fd) }finally { android.system.Os.close(fd) }
    }
    private fun write(name:String,value:JSONObject) {
        val file=File(folder,"$name.json");check(file.createNewFile()) { "Refusing evidence overwrite: $file" };val text=value.toString(2)
        FileOutputStream(file).use { it.write(text.toByteArray(Charsets.UTF_8));it.fd.sync() };check(file.readText(Charsets.UTF_8)==text);syncDirectory(file)
    }
    private fun frame(name:String) {
        val bitmap=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        try { val file=File(folder,"$name.png");check(file.createNewFile());FileOutputStream(file).use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it));it.fd.sync() };syncDirectory(file) }finally { bitmap.recycle() }
    }
    private fun environment() {
        check(Build.VERSION.SDK_INT==36&&"x86_64" in Build.SUPPORTED_ABIS&&Build.HARDWARE=="ranchu"&&context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE!=0)
        check(context.resources.configuration.fontScale==expectedFontScale)
        check(context.getSystemService(ConnectivityManager::class.java).activeNetwork==null)
        check(context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).isEmpty())
        for(permission in listOf(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS))assertNotEquals(permission,PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(permission))
        val voice=File(context.noBackupFilesDir,"voice");check(!voice.exists()||voice.walkTopDown().none { it.isFile })
    }
    private fun activityFont():Float {
        var actual=Float.NaN;checkNotNull(scenario).onActivity { actual=it.resources.configuration.fontScale };check(actual==expectedFontScale);return actual
    }
    private fun applyMode()=runBlocking { repo.setting("language",if(arabic)"ar"else"en");repo.setting("theme",if(dark)"dark"else"light") }
    private fun restoreAppearance() {
        settleWrites("appearance-restore")
        runBlocking { repo.db.withTransaction { for((key,row)in appearance)if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) } }
    }
    private fun settleWrites(stage:String) {
        check(!settlementRefused) { "Pending-write settlement was refused; external settled-state recovery is required before another producer" }
        val deadline=SystemClock.elapsedRealtime()+15000L
        try {
            while(true) {
                val latch=CountDownLatch(1);val idleAndNotBusy=AtomicBoolean(false)
                check(Handler(Looper.getMainLooper()).post {
                    Looper.myQueue().addIdleHandler {
                        idleAndNotBusy.set(!::model.isInitialized||!model.busy.value);latch.countDown();false
                    }
                })
                val remaining=deadline-SystemClock.elapsedRealtime()
                check(remaining>0&&latch.await(remaining,TimeUnit.MILLISECONDS)) { "Main idle/busy settlement deadline exceeded: $stage" }
                if(idleAndNotBusy.get())break
                check(SystemClock.elapsedRealtime()<deadline) { "Model writes remain busy: $stage" }
                SystemClock.sleep(minOf(25L,(deadline-SystemClock.elapsedRealtime()).coerceAtLeast(0L)))
            }
            observations.put(JSONObject().put("case",mode).put("stage",stage).put("writeSettlement","Main queue idle callback observed model.busy false before ownership discovery, cleanup, restoration, guard or close").put("joinedViewModelChildren",false))
        }catch(t:Throwable) {
            settlementRefused=true
            runCatching { write("settlement-refused-${checkpoint++}",JSONObject().put("stage",stage).put("failure",t.stackTraceToString()).put("modelBusy",if(::model.isInitialized)model.busy.value else JSONObject.NULL).put("cleanupMutationsAllowed",false).put("restorationClaimAllowed",false).put("nextProducerAdmission","Refuse until the external controller proves pending work settled and exact owned-state recovery completed; retain preimage and ownership checkpoints")) }.exceptionOrNull()?.let(t::addSuppressed)
            throw t
        }
    }
    private fun launch() {
        scenario=ActivityScenario.launch(MainActivity::class.java)
        checkNotNull(scenario).onActivity { check(it.resources.configuration.fontScale==expectedFontScale);model=ViewModelProvider(it)[VaultModel::class.java] }
        ui.waitUntil(30000) { ui.onAllNodesWithTag("nav-more").fetchSemanticsNodes().isNotEmpty()&&model.state.value?.setting("language","en")== (if(arabic)"ar"else"en")&&model.state.value?.setting("theme","dark")== (if(dark)"dark"else"light") }
        check(model.state.value?.setting("theme","dark")==if(dark)"dark"else"light");activityFont()
    }
    private fun imeWindows():List<AccessibilityWindowInfo> { instrumentation.uiAutomation.clearCache();return instrumentation.uiAutomation.windows.filter { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD } }
    private fun routeSelected()=ui.onNodeWithTag("nav-$route").assertIsSelected()
    private fun hideIme(stage:String) {
        fun record(suffix:String) {
            val roots=JSONArray()
            instrumentation.runOnMainSync { WindowInspector.getGlobalWindowViews().filter { it.context.packageName==context.packageName }.forEach { roots.put(JSONObject().put("focused",it.hasWindowFocus()).put("imeVisible",it.rootWindowInsets?.isVisible(WindowInsets.Type.ime())?:JSONObject.NULL)) } }
            observations.put(JSONObject().put("case","$mode-$stage-$suffix").put("preparation","Idempotent platform inset hide on actual focused root after Compose text replacement; no OS typing/navigation claim").put("roots",roots).put("nativeImeWindows",JSONArray(imeWindows().map { JSONObject().put("id",it.id).put("bounds",Rect().also(it::getBoundsInScreen).toShortString()) })))
            routeSelected()
        }
        record("before")
        instrumentation.runOnMainSync {
            val root=WindowInspector.getGlobalWindowViews().single { it.context.packageName==context.packageName&&it.hasWindowFocus() }
            checkNotNull(root.windowInsetsController).hide(WindowInsets.Type.ime())
        }
        record("after-request");ui.waitUntil(10000) { imeWindows().isEmpty() };record("settled")
    }
    private fun geometry(target:SemanticsNodeInteraction):JSONObject {
        target.assertIsDisplayed();val n=target.fetchSemanticsNode();check(n.layoutInfo.isPlaced);val at=n.positionOnScreen
        val visual=RectF(at.x,at.y,at.x+n.size.width,at.y+n.size.height);val root=n.boundsInRoot;val touch=n.touchBoundsInRoot
        val hit=RectF(at.x+touch.left-root.left,at.y+touch.top-root.top,at.x+touch.right-root.left,at.y+touch.bottom-root.top).apply { union(visual) }
        val automation=instrumentation.uiAutomation;automation.clearCache();val windows=automation.windows
        val window=windows.single { it.type==AccessibilityWindowInfo.TYPE_APPLICATION&&it.isFocused&&it.isActive&&it.root?.packageName?.toString()==context.packageName }
        val native=Rect().also(window::getBoundsInScreen);var viewport=RectF();var focused=false
        checkNotNull(scenario).onActivity { a->val bounds=a.windowManager.currentWindowMetrics.bounds;val insets=a.window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout());viewport=RectF((bounds.left+insets.left).toFloat(),(bounds.top+insets.top).toFloat(),(bounds.right-insets.right).toFloat(),(bounds.bottom-insets.bottom).toFloat());focused=a.hasWindowFocus() }
        val dialog=generateSequence(n){it.parent}.any { isDialog().matches(it) };val ime=windows.filter { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }.map { Rect().also(it::getBoundsInScreen) }
        val complete=(focused||dialog)&&!visual.isEmpty&&root.width+0.5f>=n.size.width&&root.height+0.5f>=n.size.height&&RectF(native).contains(visual)&&viewport.contains(visual)
        return JSONObject().put("windowId",window.id).put("nativeWindow",native.toShortString()).put("viewport",viewport.toShortString()).put("viewportEdges",JSONArray(listOf(viewport.left,viewport.top,viewport.right,viewport.bottom))).put("visual",visual.toShortString()).put("touch",hit.toShortString()).put("boundsInRoot",root.toString()).put("size",n.size.toString()).put("activityFocused",focused).put("dialog",dialog).put("complete",complete).put("touchContained",RectF(native).contains(hit)&&viewport.contains(hit)).put("touchClearOfIme",ime.isEmpty()).put("ime",JSONArray(ime.map { it.toShortString() }))
    }
    private fun reveal(target:SemanticsNodeInteraction) {
        ui.waitForIdle();if(runCatching { geometry(target).getBoolean("complete") }.getOrDefault(false))return
        if(generateSequence(target.fetchSemanticsNode().parent){it.parent}.any { it.config.getOrNull(SemanticsActions.ScrollBy)!=null }) {
            observations.put(JSONObject().put("case",mode).put("preparation","Compose performScrollTo only; activation uses subsequent named native bounds"));target.performScrollTo();ui.waitForIdle()
        }
    }
    private fun nativeNodes(root:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(root)+(0 until root.childCount).mapNotNull(root::getChild).flatMap(::nativeNodes)
    private fun tap(target:SemanticsNodeInteraction,name:String) {
        check(imeWindows().isEmpty());reveal(target);target.assertIsEnabled();var box=JSONObject();var signature="";var since=0L
        val readinessStart=SystemClock.elapsedRealtime()
        try {
            ui.waitUntil(10000) {
                box=geometry(target);val next=box.toString();val now=SystemClock.elapsedRealtime()
                val ready=box.getBoolean("complete")&&box.getBoolean("touchContained")&&box.getBoolean("touchClearOfIme")
                if(next!=signature) {
                    signature=next;since=now
                    observations.put(JSONObject(box.toString()).put("case",mode).put("tapReadinessFor",name).put("ready",ready).put("elapsedMs",now-readinessStart))
                }
                if(!ready){since=now;false}else now-since>=100
            }
        }catch(t:Throwable) {
            observations.put(JSONObject(box.toString()).put("case",mode).put("tapReadinessFor",name).put("readinessFailure",t.stackTraceToString()).put("elapsedMs",SystemClock.elapsedRealtime()-readinessStart));throw t
        }
        check(box.getBoolean("complete")&&box.getBoolean("touchContained")&&box.getBoolean("touchClearOfIme"))
        val n=target.fetchSemanticsNode();val density=n.layoutInfo.density.density;val centerX=(n.positionOnScreen.x+n.size.width/2).toInt();val centerY=(n.positionOnScreen.y+n.size.height/2).toInt()
        check(n.touchBoundsInRoot.width+0.5f>=48*density&&n.touchBoundsInRoot.height+0.5f>=48*density)
        val automation=instrumentation.uiAutomation;automation.clearCache()
        val window=automation.windows.single { it.id==box.getInt("windowId")&&it.isActive&&it.isFocused&&it.root?.packageName?.toString()==context.packageName }
        val matches=nativeNodes(checkNotNull(window.root)).filter { node->node.isVisibleToUser&&node.isEnabled&&node.isClickable&&nativeNodes(node).any { it.text?.toString()==name||it.contentDescription?.toString()==name } }.map { Rect().also(it::getBoundsInScreen) }.filter { it.contains(centerX,centerY) }.distinctBy { it.toShortString() }
        val native=matches.minByOrNull { it.width().toLong()*it.height() }?:error("No enabled native named target: $name")
        val nativeWindow=Rect().also(window::getBoundsInScreen);check(nativeWindow.contains(native)&&native.width()+0.5f>=48*density&&native.height()+0.5f>=48*density)
        val edges=box.getJSONArray("viewportEdges");check(RectF(edges.getDouble(0).toFloat(),edges.getDouble(1).toFloat(),edges.getDouble(2).toFloat(),edges.getDouble(3).toFloat()).contains(RectF(native)))
        check(native.contains(centerX,centerY));observations.put(box.put("case",mode).put("name",name).put("nativeNamedBounds",native.toShortString()).put("routing","OS input tap at current semantic center inside independently named native target"))
        val bytes=ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input tap $centerX $centerY")).use { it.readBytes() };assertTrue(String(bytes,Charsets.UTF_8),bytes.isEmpty());instrumentation.waitForIdleSync();ui.waitForIdle()
    }
    private fun button(en:String,ar:String,dialog:Boolean=false)=ui.onNode(hasText(label(en,ar)) and hasClickAction() and if(dialog)hasAnyAncestor(isDialog())else !hasAnyAncestor(isDialog()))
    private fun text(en:String,ar:String)=ui.onNodeWithText(label(en,ar),useUnmergedTree=true)
    private fun replace(en:String,ar:String,value:String) {
        val field=ui.onNode(hasText(label(en,ar)) and SemanticsMatcher.keyIsDefined(SemanticsActions.SetText) and if(route=="more")hasAnyAncestor(isDialog())else !hasAnyAncestor(isDialog()))
        observations.put(JSONObject().put("case",mode).put("preparation","Compose performTextReplacement only; Save and route actions are separate OS taps").put("field",label(en,ar)).put("value",value))
        field.performScrollTo().performTextReplacement(value);hideIme("field-${observations.length()}")
        val box=geometry(field);check(box.getBoolean("complete"));val node=field.fetchSemanticsNode();check(node.config.getOrNull(SemanticsProperties.EditableText)?.text==value)
        val layouts=mutableListOf<TextLayoutResult>();field.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)};check(layouts.single().layoutInput.density.fontScale==expectedFontScale)
        observations.put(box.put("case",mode).put("editableValue",value).put("editablePaintFontScale",layouts.single().layoutInput.density.fontScale).put("measurementScope","Editable input layout kept separate from String full-text paint"))
    }
    private fun paint(target:SemanticsNodeInteraction,name:String) {
        reveal(target);frame("$mode-$name");ui.waitForIdle();val box=geometry(target);val n=target.fetchSemanticsNode();val layouts=mutableListOf<TextLayoutResult>()
        target.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)};val raw=layouts.single();val input=raw.layoutInput;check(raw.size==n.size)
        check(input.density.fontScale==expectedFontScale&&context.resources.configuration.fontScale==expectedFontScale);val actual=activityFont()
        val intrinsics=MultiParagraphIntrinsics(input.text,resolveDefaults(input.style,input.layoutDirection),input.placeholders,input.density,input.fontFamilyResolver)
        val intrinsicWidth=ceil(intrinsics.maxIntrinsicWidth.toDouble()).toInt().coerceIn(input.constraints.minWidth,input.constraints.maxWidth);val width=raw.size.width
        // shortcut: accept only house-calibrated intrinsic/full-width String allocations; recalibrate for other widths.
        check(width==intrinsicWidth||width==input.constraints.maxWidth)
        val constraints=input.constraints.copy(minWidth=0,maxWidth=width);val paint=TextLayoutResult(input,MultiParagraph(intrinsics,constraints,input.maxLines,input.overflow),raw.size)
        val glyphs=input.text.text.indices.filter { !input.text[it].isWhitespace()&&Character.getType(input.text[it])!=Character.FORMAT.toInt() }.map { paint.getBoundingBox(it) }
        val full=!paint.didOverflowWidth&&!paint.didOverflowHeight&&paint.lineCount>0&&paint.getLineEnd(paint.lineCount-1,true)==input.text.length&&glyphs.all { it.left>=-0.5f&&it.right<=paint.size.width+0.5f&&it.top>=-0.5f&&it.bottom<=paint.size.height+0.5f }&&(0 until paint.lineCount).all { !paint.isLineEllipsized(it)&&paint.getLineStart(it)==(if(it==0)0 else paint.getLineEnd(it-1,false))&&paint.getLineLeft(it)>=-0.5f&&paint.getLineRight(it)<=paint.size.width+0.5f&&paint.getLineTop(it)>=-0.5f&&paint.getLineBottom(it)<=paint.size.height+0.5f }
        observations.put(box.put("case","$mode-$name").put("text",input.text.text).put("fullTextPaint",full).put("actualContextFontScale",context.resources.configuration.fontScale).put("actualActivityFontScale",actual).put("actualPaintFontScale",input.density.fontScale).put("inputConstraints",input.constraints.toString()).put("paintConstraints",constraints.toString()).put("rawParagraphWidth",raw.multiParagraph.width).put("rawDidOverflowWidth",raw.didOverflowWidth).put("rawDidOverflowHeight",raw.didOverflowHeight).put("lineCount",paint.lineCount).put("softWrap",input.softWrap).put("glyphBounds",JSONArray(glyphs.map { it.toString() })).put("lines",JSONArray((0 until paint.lineCount).map { JSONObject().put("start",paint.getLineStart(it)).put("end",paint.getLineEnd(it,false)).put("visibleEnd",paint.getLineEnd(it,true)).put("ellipsized",paint.isLineEllipsized(it)).put("left",paint.getLineLeft(it)).put("right",paint.getLineRight(it)).put("top",paint.getLineTop(it)).put("bottom",paint.getLineBottom(it)) })))
        assertTrue("$mode/$name outside focused native viewport",box.getBoolean("complete"));assertTrue("$mode/$name incomplete text paint",full)
    }
    private fun goalPayload(row:DocumentRow,allocation:Long?=null,archived:Boolean?=null) {
        require(row.kind in setOf("goals","planRevision"));val j=JSONObject(row.payload)
        require(j.keys().asSequence().toSet()==setOf("archived","name","target","allocated","currency","account"))
        require(j.get("archived") is Boolean)
        require(j.getString("name")==goalName&&checkNotNull(goalName).startsWith("F18QA-")&&j.getString("account")==bank.id&&j.getString("currency")=="EGP"&&j.getLong("target")==5000L)
        require(j.getLong("allocated") in listOf(1250L,5000L));if(allocation!=null)require(j.getLong("allocated")==allocation);if(archived!=null)require(j.getBoolean("archived")==archived)
    }
    private fun ownedCheckpoint(stage:String):DocumentRow? {
        settleWrites("owned-discovery-$stage")
        return runBlocking { repo.db.withTransaction {
        val named=repo.dao.documents().filter { it.kind=="goals"&&JSONObject(it.payload).optString("name")==goalName }
        require(named.size<=1);val goal=named.singleOrNull()
        if(goal!=null) {
            require(UUID.fromString(goal.id).toString()==goal.id);require(original.getJSONArray("documents").objects().none { it.getString("id")==goal.id });goalPayload(goal)
            if(goalId==null)goalId=goal.id else require(goalId==goal.id)
        }
        if(goalId!=null) {
            require(goal!=null&&goal.id==goalId)
            val prefix="planRevision:${goalId}:";val found=repo.dao.documents().filter { it.id.startsWith(prefix) }
            require(found.size<=2)
            for(row in found) {
                require(UUID.fromString(row.id.removePrefix(prefix)).toString()==row.id.removePrefix(prefix));require(row.kind=="planRevision");goalPayload(row,5000L)
                require(original.getJSONArray("documents").objects().none { it.getString("id")==row.id })
                revisions[row.id]?.let { require(it==row) };revisions[row.id]=row
            }
            require(revisions.keys==found.map { it.id }.toSet())
            require(found.map { JSONObject(it.payload).getBoolean("archived") }.sorted()==when(found.size){0->emptyList();1->listOf(false);else->listOf(false,true)})
            require(JSONObject(checkNotNull(goal).payload).getBoolean("archived")== (found.size==1))
            if(found.isNotEmpty())goalPayload(goal,5000L)
        }
        write("$mode-owned-${checkpoint++}-$stage",JSONObject().put("goalName",goalName?:JSONObject.NULL).put("originalGoalNameAbsent",true).put("goal",goal?.let(::document)?:JSONObject.NULL).put("revisions",JSONArray(revisions.values.map(::document))))
        goal
        } }
    }
    private suspend fun unrelatedUnchanged() {
        val after=rawWallet();for(key in listOf("accounts","entries"))assertEquals("Unrelated $key changed",original.getJSONArray(key).toString(),after.getJSONArray(key).toString())
        val excluded=setOfNotNull(goalId)+revisions.keys+setOf("setting:language","setting:theme")
        assertEquals(original.getJSONArray("documents").objects().filter { it.getString("id") !in excluded }.toString(),after.getJSONArray("documents").objects().filter { it.getString("id") !in excluded }.toString())
        assertEquals(8750L,repo.snapshot().balance(bank.id))
    }
    private fun cleanupGoal() {
        if(goalName==null)return
        // Recover the Save-before-checkpoint window only through the durable unique exact name and strict payload/UUID checks.
        ownedCheckpoint("cleanup-discovery")
        runBlocking { repo.db.withTransaction {
            unrelatedUnchanged()
            goalId?.let { id->val row=requireNotNull(repo.dao.document(id));goalPayload(row);for((revisionId,expected)in revisions){require(repo.dao.document(revisionId)==expected);goalPayload(expected,5000L);repo.dao.deleteDocument(revisionId)};repo.dao.deleteDocument(id) }
        } }
        write("$mode-cleanup",JSONObject().put("removedGoalId",goalId?:JSONObject.NULL).put("removedExactRevisionIds",JSONArray(revisions.keys.toList())).put("originalGoalAbsent",true));goalName=null;goalId=null;revisions.clear()
    }
    private fun guarded(journey:String,onlyEnglishLight:Boolean=false,body:()->Unit) {
        environment();runBlocking { withTimeout(20000) { (context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() } } };wallet=runBlocking { repo.snapshot() }
        assertEquals(34,wallet.accounts.size);assertEquals(2,wallet.entries.size);assertEquals(14,wallet.documents.size);assertEquals("Compact bank",bank.name);assertEquals("EGP",bank.currency);assertEquals("ASSET",bank.type);assertFalse(bank.archived);assertEquals(8750L,wallet.balance(bank.id))
        check(wallet.docs("goals").isEmpty());for(kind in listOf("fx","source","candidate","voice","voicechunk","recurring","occurrence","notice","cursor","entrymeta"))check(wallet.docs(kind).isEmpty())
        check(wallet.setting("currency","EGP")=="EGP"&&wallet.setting("appLock","false")=="false"&&wallet.setting("privacyScreen","true")=="false"&&wallet.setting("hideAmounts","false")=="false")
        val evaluation=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,24}").matches(evaluation))
        val parent=File(context.filesDir,"qa-f18-actual");if(!parent.exists()){check(parent.mkdir());syncDirectory(parent)};folder=File(parent,evaluation);check(folder.mkdir());syncDirectory(folder)
        original=runBlocking { repo.db.withTransaction { appearance=listOf("language","theme").associateWith { repo.dao.document("setting:$it") };rawWallet() } }
        assertEquals("09d83781d4e1f6adbee8f4099d2ab38f10b44848034a791e75dc1f2a7bb37a4d",original.getString("fingerprint"));assertEquals(4,original.getJSONArray("entries").objects().sumOf { it.getJSONArray("rawPostings").length() })
        write("before",original);write("preimage",JSONObject().put("journey",journey).put("evaluationLabel",evaluation).put("expectedFontScale",expectedFontScale).put("rawWallet",original).put("originalGoalsAbsent",true).put("appearance",JSONArray(appearance.map { (key,row)->JSONObject().put("key",key).put("absent",row==null).put("row",row?.let(::document)?:JSONObject.NULL) })).put("financialMutation",false).put("readerAcceptance",false).put("activityCloseLimit","Synchronous ActivityScenario.close may block; external controller must bound the whole invocation. No timeout cancellation claim."))
        val automation=instrumentation.uiAutomation;val flags=automation.serviceInfo.flags;var primary:Throwable?=null
        try {
            automation.serviceInfo=automation.serviceInfo.apply { this.flags=this.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
            for(ar in listOf(false,true))for(isDark in listOf(true,false)) {
                if(onlyEnglishLight&&(ar||isDark))continue
                arabic=ar;dark=isDark;applyMode();launch();body()
                cleanupGoal();restoreAppearance();val modeAfter=runBlocking { rawWallet() };val exact=original.toString()==modeAfter.toString();write("$mode-guard-before-close",JSONObject().put("rawRowsUnchanged",exact).put("after",modeAfter));assertTrue("Per-mode exact original wallet/settings changed",exact);hideIme("before-close");checkNotNull(scenario).close();scenario=null
            }
            write("observations",JSONObject().put("journey",journey).put("modes",if(onlyEnglishLight)1 else 4).put("expectedFontScale",expectedFontScale).put("observations",observations))
        }catch(t:Throwable) { primary=t;runCatching { write("failure",JSONObject().put("failure",t.stackTraceToString()).put("observations",observations)) }.exceptionOrNull()?.let(t::addSuppressed);if(scenario!=null)runCatching { frame("failure") }.exceptionOrNull()?.let(t::addSuppressed);throw t }
        finally {
            var cleanup:Throwable?=null;fun attempt(block:()->Unit){try{block()}catch(t:Throwable){if(cleanup==null)cleanup=t else cleanup!!.addSuppressed(t)}}
            var settled=false
            attempt { settleWrites("finally-before-any-cleanup");settled=true }
            if(settled) {
                attempt { cleanupGoal() }
                attempt { restoreAppearance() }
                if(!settlementRefused) {
                    attempt { val after=runBlocking { rawWallet() };val exact=original.toString()==after.toString();write("guard",JSONObject().put("rawRowsUnchanged",exact).put("after",after).put("checkedBeforeActivityClose",true));assertTrue("Exact original wallet/settings/timestamps changed",exact);environment();if(scenario!=null)activityFont();restorationVerified=true }
                    attempt { if(scenario!=null){hideIme("final-close");checkNotNull(scenario).close();scenario=null} }
                }
            }
            attempt { automation.serviceInfo=automation.serviceInfo.apply { this.flags=flags } }
            if(primary!=null&&cleanup!=null)primary!!.addSuppressed(cleanup!!)
            val finalFailure=primary?:cleanup
            try { write("final-result",JSONObject().put("passed",finalFailure==null).put("failureIncludingSuppressed",finalFailure?.stackTraceToString()?:JSONObject.NULL).put("activityClosed",scenario==null).put("writeSettlementRefused",settlementRefused).put("restorationVerified",restorationVerified).put("nextProducerAdmission",if(settlementRefused)"Refused until external settled-state recovery"else"Requires independent root readback")) }
            catch(t:Throwable) { if(finalFailure!=null)finalFailure.addSuppressed(t)else throw t }
            if(primary==null&&cleanup!=null)throw cleanup!!
        }
    }
    private fun goalsRoute() {
        route="more";tap(ui.onNodeWithTag("nav-more"),label("More","المزيد"));routeSelected();tap(button("Savings goals","أهداف الادخار"),label("Savings goals","أهداف الادخار"));button("New savings goal","هدف ادخار جديد").assertExists()
    }
    private fun savedGoal(allocation:Long,archived:Boolean=false):DocumentRow {
        settleWrites("saved-goal-readback")
        val row=runBlocking { requireNotNull(repo.dao.document(checkNotNull(goalId))) };goalPayload(row,allocation,archived)
        ui.waitUntil(10000) { model.state.value?.documents?.any { it==row }==true };runBlocking { unrelatedUnchanged() };return row
    }
    private fun card(stage:String,allocation:Long) {
        ui.onNodeWithText(checkNotNull(goalName)).assertExists()
        for((i,pair)in listOf("Target: " to "الهدف: ","Allocated existing savings: " to "مدخرات مخصصة: ","Remaining to allocate: " to "المتبقي للتخصيص: ").withIndex()) {
            val amount=listOf(5000L,allocation,Math.subtractExact(5000L,allocation))[i];paint(ui.onNodeWithText(label(pair.first,pair.second)+money(amount,Currency.EGP),useUnmergedTree=true),"$stage-money-$i")
        }
        paint(text(if(allocation==5000L)"Completed"else"Partial",if(allocation==5000L)"مكتمل"else"جزئي"),"$stage-state")
    }
    @Test fun englishLightUnpostedGoalSaveGeometryDiagnostic()=guarded("en-light-unposted-save-geometry",onlyEnglishLight=true) {
        check(!arabic&&!dark&&goalName==null&&goalId==null&&revisions.isEmpty());goalsRoute()
        val beforeForm=runBlocking { rawWallet() };val unpostedName="F18Diag-${UUID.randomUUID()}"
        write("$mode-non-posting-intent",JSONObject().put("name",unpostedName).put("targetMinor",5000).put("allocatedMinor",1250).put("saveActivationAllowed",false).put("goalMetadataMutationAllowed",false))
        tap(button("New savings goal","هدف ادخار جديد"),label("New savings goal","هدف ادخار جديد"))
        replace("Name","الاسم",unpostedName);replace("Target · EGP","الهدف · EGP","50");replace("Allocated savings · EGP","مدخرات مخصصة · EGP","12.5");check(imeWindows().isEmpty())
        val save=button("Save","حفظ",true);save.assertIsEnabled();val started=SystemClock.elapsedRealtime();val samples=JSONArray()
        fun sample(stage:String) {
            val observedAt=SystemClock.elapsedRealtime();val box=geometry(save);val roots=JSONArray()
            instrumentation.runOnMainSync {
                for(view in WindowInspector.getGlobalWindowViews().filter { it.context.packageName==context.packageName&&it.hasWindowFocus() }) {
                    val xy=IntArray(2);view.getLocationOnScreen(xy)
                    roots.put(JSONObject().put("class",view.javaClass.name).put("screenBounds",Rect(xy[0],xy[1],xy[0]+view.width,xy[1]+view.height).toShortString()).put("width",view.width).put("height",view.height).put("focused",view.hasWindowFocus()).put("attached",view.isAttachedToWindow).put("windowVisibility",view.windowVisibility).put("imeVisible",view.rootWindowInsets?.isVisible(WindowInsets.Type.ime())?:JSONObject.NULL))
                }
            }
            check(roots.length()==1);routeSelected()
            val record=box.put("case",mode).put("diagnosticFor","Save before activation; no input dispatched").put("stage",stage).put("elapsedMs",observedAt-started).put("observationDurationMs",SystemClock.elapsedRealtime()-observedAt).put("focusedRootViews",roots).put("boundsContract","Accessibility nativeWindow and actual focused root screenBounds are independent observations; neither substitutes for the other in containment checks")
            samples.put(record);observations.put(record)
        }
        sample("before-first-stable-frame");val firstFrameAt=SystemClock.elapsedRealtime();frame("$mode-save-diagnostic-before");sample("after-first-stable-frame")
        val sequenceStarted=SystemClock.elapsedRealtime();val sequenceDeadline=sequenceStarted+3000L
        for(index in 0 until 12) {
            val remaining=sequenceDeadline-SystemClock.elapsedRealtime();if(remaining<=0)break
            SystemClock.sleep(minOf(250L,remaining));sample("sequence-$index")
        }
        val lastFrameAt=SystemClock.elapsedRealtime();frame("$mode-save-diagnostic-after");sample("after-last-stable-frame")
        write("$mode-save-geometry-diagnostic",JSONObject().put("nonPosting",true).put("saveActivated",false).put("samplingBudgetMs",3000).put("maximumSequenceSamples",12).put("firstStableFrameStartedMs",firstFrameAt-started).put("sequenceStartedMs",sequenceStarted-started).put("lastStableFrameStartedMs",lastFrameAt-started).put("totalElapsedMs",SystemClock.elapsedRealtime()-started).put("screenshotTimingScope","Each existing stableNativeScreenshot has its own 10000ms deadline; frame acquisition and main callbacks are measured separately from the three-second sampling window").put("samples",samples))
        settleWrites("non-posting-diagnostic-guard");assertEquals(beforeForm.toString(),runBlocking { rawWallet() }.toString());check(goalName==null&&goalId==null&&revisions.isEmpty())
    }
    @Test fun actualGoalMetadataSaveCancelEditActivityRelaunchArchiveRestoreInFourModes()=guarded("actual-owned-goal-activity-relaunch") {
        goalsRoute();goalName="F18QA-${UUID.randomUUID()}";goalId=null;revisions.clear()
        check(runBlocking { repo.dao.documents().none { it.kind=="goals"&&JSONObject(it.payload).optString("name")==goalName } })
        write("$mode-save-intent",JSONObject().put("goalName",goalName).put("originalNameAbsent",true).put("originalGoalIdAbsent",true).put("goalIdSource","MainActivity PlanEditor generates its own UUID; test does not supply or overwrite an ID").put("expectedTargetMinor",5000).put("expectedAllocatedMinor",1250).put("accountId",bank.id).put("currency","EGP"))
        tap(button("New savings goal","هدف ادخار جديد"),label("New savings goal","هدف ادخار جديد"))
        replace("Name","الاسم",checkNotNull(goalName));replace("Target · EGP","الهدف · EGP","50");replace("Allocated savings · EGP","مدخرات مخصصة · EGP","12.5")
        tap(button("Save","حفظ",true),label("Save","حفظ"))
        ui.waitUntil(10000) { runBlocking { repo.dao.documents().count { it.kind=="goals"&&JSONObject(it.payload).optString("name")==goalName } }==1 }
        val first=requireNotNull(ownedCheckpoint("immediately-after-save"));goalPayload(first,1250L,false);assertTrue(revisions.isEmpty());savedGoal(1250);card("saved",1250)
        val beforeCancel=runBlocking { rawWallet() };tap(button("Edit plan","تعديل الخطة"),label("Edit plan","تعديل الخطة"));replace("Target · EGP","الهدف · EGP","60");tap(button("Cancel","إلغاء",true),label("Cancel","إلغاء"));settleWrites("cancel-readback");assertEquals(beforeCancel.toString(),runBlocking { rawWallet() }.toString());assertEquals(first,runBlocking { repo.dao.document(checkNotNull(goalId)) });assertTrue(revisions.isEmpty());card("cancelled",1250)
        tap(button("Edit plan","تعديل الخطة"),label("Edit plan","تعديل الخطة"));replace("Target · EGP","الهدف · EGP","50");replace("Allocated savings · EGP","مدخرات مخصصة · EGP","50");tap(button("Save","حفظ",true),label("Save","حفظ"))
        ui.waitUntil(10000) { runBlocking { repo.dao.document(checkNotNull(goalId))?.let { JSONObject(it.payload).getLong("allocated")==5000L }==true } };val full=savedGoal(5000);ownedCheckpoint("after-valid-edit");assertTrue(revisions.isEmpty());card("edited",5000)
        observations.put(JSONObject().put("case",mode).put("lifecycleScope","Activity close/relaunch in the same process. True process-cold readback requires a separate coordinated read-only producer after this mutating producer ends."))
        hideIme("activity-relaunch-close");restoreAppearance();checkNotNull(scenario).close();scenario=null;applyMode();launch();goalsRoute();assertEquals(full,savedGoal(5000));card("activity-relaunch",5000)
        tap(button("Archive plan","أرشفة الخطة"),label("Archive plan","أرشفة الخطة"));ui.waitUntil(10000) { runBlocking { repo.dao.document(checkNotNull(goalId))?.let { JSONObject(it.payload).getBoolean("archived") }==true } };ownedCheckpoint("after-archive");assertEquals(1,revisions.size);assertEquals(full.payload,revisions.values.single().payload);savedGoal(5000,true)
        val toggle=ui.onNode(hasText(label("Show archived plans","عرض الخطط المؤرشفة")) and isToggleable());toggle.assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState,ToggleableState.Off));tap(toggle,label("Show archived plans","عرض الخطط المؤرشفة"));toggle.assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState,ToggleableState.On))
        paint(text("Archived · history retained","مؤرشفة · التاريخ محفوظ"),"archived-state");val archived=runBlocking { requireNotNull(repo.dao.document(checkNotNull(goalId))) }
        tap(button("Restore plan","استعادة الخطة"),label("Restore plan","استعادة الخطة"));ui.waitUntil(10000) { runBlocking { repo.dao.document(checkNotNull(goalId))?.let { !JSONObject(it.payload).getBoolean("archived") }==true } };ownedCheckpoint("after-restore");assertEquals(2,revisions.size);assertEquals(listOf(full.payload,archived.payload).sorted(),revisions.values.map { it.payload }.sorted());savedGoal(5000);card("restored",5000)
    }
    @Test fun actualOriginalBankHistoryNativeCurrencyAndMissingRatesInFourModes()=guarded("actual-read-only-history") {
        route="stats";val day=wallet.entries.single { it.kind==EntryKind.EXPENSE }.occurredAt.atZone(wallet.homeZone()).toLocalDate();assertEquals(LocalDate.of(2026,10,28),day)
        tap(ui.onNodeWithTag("nav-stats"),label("Statistics","الإحصائيات"));routeSelected();tap(button("Report","التقرير"),label("Report","التقرير"));tap(button("Balance history","تاريخ الأرصدة",true),label("Balance history","تاريخ الأرصدة"))
        frame("$mode-history-current-before-controls")
        tap(button("Account","الحساب"),label("Account","الحساب"));tap(ui.onNode(hasText(bank.name+" · EGP") and hasClickAction() and hasAnyAncestor(isDialog())),bank.name+" · EGP")
        replace("From · YYYY-MM-DD","من · سنة-شهر-يوم",day.toString());replace("Through · YYYY-MM-DD","حتى · سنة-شهر-يوم",day.toString());ui.onNodeWithTag("report-period").assertTextEquals("$day · $day");paint(ui.onNodeWithTag("report-period"),"history-period")
        val currency=button("History currency","عملة التاريخ");currency.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"EGP"));reveal(currency);frame("$mode-history-native-controls")
        tap(currency,label("History currency","عملة التاريخ"));val egp=ui.onNode(hasText("EGP") and isSelectable() and hasAnyAncestor(isDialog()));egp.assertIsSelected();paint(ui.onNode(hasText("EGP") and hasAnyAncestor(isDialog()),useUnmergedTree=true),"history-native-egp-option");tap(button("Close","إغلاق",true),label("Close","إغلاق"))
        val first=label("First known: ","أول رصيد معلوم: ")+money(8750,Currency.EGP);val last=label("Last known: ","آخر رصيد معلوم: ")+money(8750,Currency.EGP)
        ui.waitUntil(10000) { ui.onAllNodesWithText(first,useUnmergedTree=true).fetchSemanticsNodes().size==1 };paint(ui.onNodeWithText(first,useUnmergedTree=true),"history-first");paint(ui.onNodeWithText(last,useUnmergedTree=true),"history-last")
        val points=BalanceHistory.daily(wallet.accounts.map { it.domain() },wallet.entries,wallet.fxSnapshots(),Currency.EGP,day,day,bank.id,wallet.homeZone());assertEquals(1,points.size);assertEquals(8750L,points.single().total.minor);assertTrue(points.single().complete)
        val dayRow=ui.onNode(hasText(day.toString()) and hasAnySibling(hasText(money(8750,Currency.EGP))),useUnmergedTree=true);paint(dayRow,"history-day");paint(ui.onNode(hasText(money(8750,Currency.EGP)) and hasAnySibling(hasText(day.toString())),useUnmergedTree=true),"history-native-amount")
        tap(currency,label("History currency","عملة التاريخ"));tap(ui.onNode(hasText("EUR") and hasClickAction() and hasAnyAncestor(isDialog())),"EUR");currency.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"EUR"))
        val gap=label("Some days have no complete historical conversion. Gaps are not zero balances.","بعض الأيام ليس لها تحويل تاريخي كامل. الفجوات لا تعني رصيداً صفراً.")
        ui.waitUntil(10000) { ui.onAllNodesWithText(gap,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty() };paint(ui.onNodeWithText(gap,useUnmergedTree=true),"history-missing-gap");paint(text("Rates missing","أسعار مفقودة"),"history-rates-missing")
        ui.onNodeWithText(label("First known: ","أول رصيد معلوم: "),substring=true).assertDoesNotExist();ui.onNodeWithText(label("Last known: ","آخر رصيد معلوم: "),substring=true).assertDoesNotExist();ui.onNodeWithText(money(0,Currency.EUR)).assertDoesNotExist()
        val missing=BalanceHistory.daily(wallet.accounts.map { it.domain() },wallet.entries,wallet.fxSnapshots(),Currency.EUR,day,day,bank.id,wallet.homeZone());assertEquals(1,missing.size);assertFalse(missing.single().complete)
        observations.put(JSONObject().put("case",mode).put("historyDay",day.toString()).put("nativeClosingMinor",8750).put("nativeCurrency","EGP").put("missingCurrency","EUR").put("completeForeignPoint",false).put("financialMutation",false));settleWrites("history-raw-guard");runBlocking { unrelatedUnchanged() }
    }
}
