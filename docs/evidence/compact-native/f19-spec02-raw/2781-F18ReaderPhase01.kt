package com.saldovault.app

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.ConnectivityManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowInsets
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inspector.WindowInspector
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.SavingsPlans
import com.saldovault.core.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** External source candidate only. No Compose rule; actual reader actions require the reviewed host hardware controller.
 * VaultTestRunner writes the setup-completed preference and VaultApp runs normal startup recovery/jobs.
 * SQL guards cover wallet rows, not all app files, preferences, workers or OS settings; host readback remains required.
 * No acoustic, physical-phone, human acceptance or compiled/runtime claim follows from this source.
 */
class F18ReaderPhase01 {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val arguments get()=InstrumentationRegistry.getArguments()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val runId=checkNotNull(arguments.getString("qaRunId")).also { check(UUID.fromString(it).toString()==it) }
    private val font=checkNotNull(arguments.getString("qaExpectedFontScale")).also { check(it in listOf("1.0","2.0")) }.toFloat()
    private val bank="fdd0ff6d-4d00-462b-a0af-48dcfd76a9eb"
    private val fingerprint="09d83781d4e1f6adbee8f4099d2ab38f10b44848034a791e75dc1f2a7bb37a4d"
    private val fixtureSha="f0712a1be3a9a441a73b9c99e76eda6eb1514fb9fb3a727604aab3688411a02a"
    private lateinit var automation:UiAutomation
    private lateinit var original:JSONObject
    private lateinit var folder:File
    private lateinit var model:VaultModel
    private var scenario:ActivityScenario<MainActivity>?=null
    private var arabic=false
    private var dark=true
    private val mode get()="${if(arabic)"ar"else"en"}-${if(dark)"dark"else"light"}"
    @Volatile private var sequence=0
    private var checkpoint=0
    private var droppedEvents=0
    private var settlementRefused=false
    private var restorationVerified=false
    private val trace=JSONArray()
    private val events=mutableListOf<JSONObject>()
    private val appearance=linkedMapOf<String,DocumentRow?>()
    private val appearanceRevisions=linkedMapOf<String,MutableSet<DocumentRow?>>()
    private var goalId:String?=null
    private var goalName:String?=null
    private val goalRevisions=linkedSetOf<DocumentRow>()
    private var surfaceTitle=""
    private var surfaceDialog=false
    private var surfaceActions=emptyList<String>()
    private fun label(en:String,ar:String)=if(arabic)ar else en
    private fun document(row:DocumentRow)=JSONObject().put("id",row.id).put("kind",row.kind).put("payload",row.payload).put("updatedAt",row.updatedAt)
    private fun JSONArray.objects()=(0 until length()).map(::getJSONObject)
    private fun sha(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
    private fun expected():JSONObject {
        val bytes=android.util.Base64.decode(fixtureBase64,android.util.Base64.NO_WRAP);check(sha(bytes)==fixtureSha)
        return JSONObject(String(bytes,Charsets.UTF_8))
    }
    private suspend fun rawWallet():JSONObject=repo.db.withTransaction {
        val financial=JSONArray()
        for(table in listOf("accounts","entries","postings"))repo.db.openHelper.readableDatabase.query("SELECT * FROM $table ORDER BY id").use { cursor->
            val rows=JSONArray();while(cursor.moveToNext())rows.put(JSONArray().apply { for(column in 0 until cursor.columnCount)put(if(cursor.isNull(column))JSONObject.NULL else cursor.getString(column)) })
            financial.put(JSONObject().put("table",table).put("columns",JSONArray(cursor.columnNames.toList())).put("rows",rows))
        }
        JSONObject().put("fingerprint",repo.fingerprint()).put("financialRows",financial.toString()).put("documents",JSONArray(repo.dao.documents().sortedBy { it.id }.map(::document)))
    }
    private fun exact(before:JSONObject,after:JSONObject) {
        check(before.getString("fingerprint")==after.getString("fingerprint"));check(before.getString("financialRows")==after.getString("financialRows")) { "Raw financial rows/IDs differ" }
        check(before.getJSONArray("documents").toString()==after.getJSONArray("documents").toString()) { "Exact document payloads/timestamps differ" }
    }
    private fun directoryDiagnostic(directory:File) {
        val files=context.filesDir
        val observation=JSONObject().put("stage","before-reader-directory-create").put("filesPath",files.path).put("filesAbsolute",files.absolutePath).put("filesCanonical",files.canonicalPath).put("directoryPath",directory.path).put("directoryAbsolute",directory.absolutePath).put("directoryCanonical",directory.canonicalPath).put("directoryExists",directory.exists()).put("isDirectory",directory.isDirectory)
        instrumentation.sendStatus(2,Bundle().apply { putString("stream","\nF18_READER_DIRECTORY $observation\n") })
    }
    private fun syncDirectory(directory:File) {
        check(directory.isDirectory&&directory.canonicalFile==directory.absoluteFile)
        val fd=android.system.Os.open(directory.path,android.system.OsConstants.O_RDONLY,0)
        try { android.system.Os.fsync(fd) }finally { android.system.Os.close(fd) }
    }
    private fun write(name:String,value:JSONObject) {
        val file=File(folder,"$name.json");check(file.createNewFile()) { "Evidence already exists: $file" };val bytes=value.toString(2).toByteArray(Charsets.UTF_8)
        FileOutputStream(file).use { it.write(bytes);it.fd.sync() };check(file.readBytes().contentEquals(bytes));syncDirectory(folder)
    }
    private fun waitFor(message:String,timeout:Long=15000,condition:()->Boolean) {
        val deadline=SystemClock.elapsedRealtime()+timeout
        while(SystemClock.elapsedRealtime()<deadline) { if(condition())return;SystemClock.sleep(50) };error(message)
    }
    private val readerComponent=ComponentName("com.google.android.marvin.talkback","com.google.android.marvin.talkback.TalkBackService")
    private fun readerIds():List<String?> = context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).map { it.id }
    private fun readerEnabled()=readerIds().any { id->id?.let { ComponentName.unflattenFromString(it) }==readerComponent }
    private fun readerDiagnostic(stage:String) {
        val network=context.getSystemService(ConnectivityManager::class.java).activeNetwork
        val observation=JSONObject().put("stage",stage).put("readerComponent",readerComponent.flattenToString()).put("spokenServiceIds",JSONArray(readerIds())).put("activeNetwork",network?.toString()?:JSONObject.NULL).put("expectedFontScale",font).put("contextFontScale",context.resources.configuration.fontScale)
        instrumentation.sendStatus(2,Bundle().apply { putString("stream","\nF18_READER_ENV $observation\n") })
    }
    private fun awaitReader() {
        try { waitFor("Exact official TalkBack component not ready",15000) { readerEnabled() } }
        catch(t:Throwable) { runCatching { readerDiagnostic("reader-readiness-failed") }.exceptionOrNull()?.let(t::addSuppressed);throw t }
        readerDiagnostic("reader-ready")
    }
    private fun environment(requireReader:Boolean=true) {
        check(context.packageName=="com.saldovault.app"&&Build.VERSION.SDK_INT==36&&"x86_64" in Build.SUPPORTED_ABIS&&Build.HARDWARE=="ranchu")
        check(context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE!=0&&context.resources.configuration.fontScale==font)
        check(context.getSystemService(ConnectivityManager::class.java).activeNetwork==null) { "Active network present before reader metadata" }
        if(requireReader)check(readerEnabled()) { "Exact official TalkBack component absent: ${readerIds()}" }
        for(permission in listOf(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS))check(context.checkSelfPermission(permission)==PackageManager.PERMISSION_DENIED)
        val voice=File(context.noBackupFilesDir,"voice");check(!voice.exists()||voice.walkTopDown().none { it.isFile })
    }
    private fun settled(stage:String) {
        check(!settlementRefused) { "Settlement previously refused; external settled recovery required" }
        val deadline=SystemClock.elapsedRealtime()+15000
        try {
            while(true) {
                val latch=CountDownLatch(1);val idle=AtomicBoolean(false)
                check(Handler(Looper.getMainLooper()).post { Looper.myQueue().addIdleHandler { idle.set(!::model.isInitialized||!model.busy.value);latch.countDown();false } })
                val left=deadline-SystemClock.elapsedRealtime();check(left>0&&latch.await(left,TimeUnit.MILLISECONDS)) { "Main idle settlement timeout: $stage" }
                if(idle.get())break
                check(SystemClock.elapsedRealtime()<deadline) { "Model busy: $stage" };SystemClock.sleep(25)
            }
            trace.put(JSONObject().put("mode",mode).put("stage",stage).put("settledMainIdleModelNotBusy",true).put("joinedViewModelChildren",false))
        }catch(t:Throwable) {
            settlementRefused=true
            runCatching { write("settlement-refused-${checkpoint++}",JSONObject().put("stage",stage).put("failure",t.stackTraceToString()).put("cleanupMutationsAllowed",false).put("closeAllowed",false)) }.exceptionOrNull()?.let(t::addSuppressed);throw t
        }
    }
    private suspend fun unrelated() {
        val actual=rawWallet();check(original.getString("financialRows")==actual.getString("financialRows"))
        val excluded=setOfNotNull(goalId)+appearance.keys.map { "setting:$it" }
        fun unowned(raw:JSONObject)=JSONArray(raw.getJSONArray("documents").objects().filter { it.getString("id") !in excluded }).toString()
        check(unowned(original)==unowned(actual)) { "Unowned documents changed; cleanup refused" };check(repo.snapshot().balance(bank)==8750L)
        check(repo.dao.documents().none { it.id.startsWith("planRevision:${goalId}:") }) { "Unexpected goal revision; cleanup refused" }
    }
    private fun goalPayload(row:DocumentRow,allocation:Long) {
        check(row.id==goalId&&row.kind=="goals"&&row.updatedAt>0);val j=JSONObject(row.payload)
        check(j.keys().asSequence().toSet()==setOf("archived","name","target","allocated","currency","account"))
        check(j.get("archived")==false&&j.getString("name")==goalName&&j.getString("account")==bank&&j.getString("currency")=="EGP"&&j.getLong("target")==5000L&&j.getLong("allocated")==allocation)
    }
    private fun ownGoal(allocation:Long) {
        settled("before-owned-goal-$allocation")
        runBlocking { repo.db.withTransaction {
            unrelated();val id=checkNotNull(goalId);val previous=repo.dao.document(id)
            check(previous in goalRevisions||previous==null&&(goalRevisions.isEmpty()||restorationVerified))
            write("goal-write-intent-${checkpoint++}",JSONObject().put("goalId",id).put("originalGoalIdAbsent",true).put("previous",previous?.let(::document)?:JSONObject.NULL).put("expectedAllocatedMinor",allocation).put("targetMinor",5000).put("currency","EGP").put("account",bank))
            SavingsPlans(repo).goal(id,checkNotNull(goalName),Money(5000,Currency.EGP),allocation,bank)
            val row=checkNotNull(repo.dao.document(id));goalPayload(row,allocation);goalRevisions.add(row)
            write("owned-goal-${checkpoint++}",JSONObject().put("goal",document(row)).put("exactAllowedRevisions",JSONArray(goalRevisions.map(::document))).put("transactionNotYetCommitted",true).put("preparation","Synchronous SavingsPlans metadata only, no UI Save or financial write"));unrelated()
        } }
        restorationVerified=false
        settled("owned-goal-readback-$allocation");check(runBlocking { repo.dao.document(checkNotNull(goalId)) } in goalRevisions)
        if(scenario!=null)waitFor("Owned goal missing from actual model") { model.state.value?.documents?.any { it in goalRevisions&&JSONObject(it.payload).getLong("allocated")==allocation }==true }
    }
    private fun applyMode() {
        settled("before-appearance")
        runBlocking { repo.db.withTransaction {
            unrelated()
            for((key,value)in listOf("language" to if(arabic)"ar"else"en","theme" to if(dark)"dark"else"light")) {
                check(repo.dao.document("setting:$key") in checkNotNull(appearanceRevisions[key]));repo.setting(key,value)
                appearanceRevisions.getValue(key).add(repo.dao.document("setting:$key"))
            }
            write("$mode-appearance-${checkpoint++}",JSONObject().put("rows",JSONArray(appearance.keys.map { key->document(checkNotNull(repo.dao.document("setting:$key"))) })).put("transactionNotYetCommitted",true).put("preparation","Programmatic language/theme metadata; no OS selection claim"))
        } }
        restorationVerified=false
    }
    private fun restoreOwned() {
        restorationVerified=false
        settled("before-any-cleanup")
        runBlocking { repo.db.withTransaction {
            unrelated()
            goalId?.let { id->val actual=repo.dao.document(id);check(actual==null||actual in goalRevisions) { "Owned goal revision changed" };if(actual!=null)repo.dao.deleteDocument(id) }
            for((key,row)in appearance) { check(repo.dao.document("setting:$key") in checkNotNull(appearanceRevisions[key]));if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) }
            exact(original,rawWallet())
        } }
        restorationVerified=true
    }
    private fun nodes(root:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(root)+(0 until root.childCount).mapNotNull(root::getChild).flatMap(::nodes)
    private fun named(node:AccessibilityNodeInfo?,name:String)=node!=null&&nodes(node).any { it.text?.toString()==name||it.contentDescription?.toString()==name||it.hintText?.toString()==name }
    private fun window():AccessibilityWindowInfo? {
        if(Build.VERSION.SDK_INT>=34)automation.clearCache()
        return automation.windows.singleOrNull { it.type==AccessibilityWindowInfo.TYPE_APPLICATION&&it.isActive&&it.isFocused&&it.root?.packageName?.toString()==context.packageName }
    }
    private fun current()=window()?.root?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)?.takeIf { it.refresh()&&it.isAccessibilityFocused }
    private fun activityFocused():Boolean { var focused=false;checkNotNull(scenario).onActivity { check(it.resources.configuration.fontScale==font);focused=it.hasWindowFocus() };return focused }
    private fun surface(title:String,dialog:Boolean,actions:List<String> = emptyList()) {
        waitFor("Expected native surface unavailable: $title") {
            val root=window()?.root
            root!=null&&nodes(root).any { it.isHeading&&named(it,title) }&&actions.all { named(root,it) }&&activityFocused()!=dialog
        }
        surfaceTitle=title;surfaceDialog=dialog;surfaceActions=actions
    }
    private fun state(node:AccessibilityNodeInfo):JSONObject=JSONObject().put("native",node.toString()).put("name",node.text).put("description",node.contentDescription).put("hint",node.hintText).put("class",node.className)
        .put("roleDescription",androidx.core.view.accessibility.AccessibilityNodeInfoCompat.wrap(node).roleDescription).put("heading",node.isHeading).put("enabled",node.isEnabled).put("clickable",node.isClickable).put("checkable",node.isCheckable).put("checked",node.isChecked).put("selected",node.isSelected).put("editable",node.isEditable).put("state",node.stateDescription).put("visible",node.isVisibleToUser).put("accessibilityFocused",node.isAccessibilityFocused).put("inputFocused",node.isFocused).put("windowId",node.windowId).put("bounds",Rect().also(node::getBoundsInScreen).flattenToString())
    private fun subtree(node:AccessibilityNodeInfo):JSONObject=state(node).put("children",JSONArray((0 until node.childCount).mapNotNull { node.getChild(it)?.let(::subtree) }))
    private fun observe(stage:String):AccessibilityNodeInfo {
        val win=checkNotNull(window());val root=checkNotNull(win.root);val node=checkNotNull(current());check(node.windowId==win.id&&node.packageName?.toString()==context.packageName&&node.isVisibleToUser)
        val bounds=Rect().also(node::getBoundsInScreen);val outer=Rect().also(win::getBoundsInScreen);check(!bounds.isEmpty&&outer.contains(bounds))
        check(nodes(root).any { it.isHeading&&named(it,surfaceTitle) }&&surfaceActions.all { named(root,it) }&&activityFocused()!=surfaceDialog)
        if(node.isClickable)check(nodes(node).any { listOf(it.text,it.contentDescription,it.hintText).any { value->value?.any(Char::isLetterOrDigit)==true } }) { "Unnamed reader action" }
        trace.put(JSONObject().put("mode",mode).put("stage",stage).put("sequence",sequence).put("focus",subtree(node)).put("surfaceTitle",surfaceTitle).put("dialogScoped",surfaceDialog).put("window",JSONObject().put("id",win.id).put("title",win.title).put("bounds",outer.flattenToString()).put("active",win.isActive).put("focused",win.isFocused)).put("contextFontScale",context.resources.configuration.fontScale).put("activityFontScale",font))
        return node
    }
    private fun key(key:Int,control:Boolean=false) {
        check(key in listOf(KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_ENTER)&&(!control||key==KeyEvent.KEYCODE_DPAD_LEFT)&&sequence<6000)
        val request=JSONObject().put("runId",runId).put("sequence",++sequence).put("key",key).put("control",control)
        // Android UiAutomation key injection bypasses the reader filter; the reviewed host must deliver evdev and retain its kernel trace.
        File(context.filesDir,"qa03-key-request.json").writeText(request.toString())
        waitFor("Hardware acknowledgement missing; do not replay an uncertain DOWN: $sequence",45000) {
            runCatching { val ack=JSONObject(File(context.filesDir,"qa03-key-ack.json").readText());ack.getString("runId")==runId&&ack.getInt("sequence")==sequence&&ack.getInt("key")==key&&ack.get("control")==control }.getOrDefault(false)
        }
    }
    private fun first(stage:String) { key(KeyEvent.KEYCODE_DPAD_LEFT,true);automation.waitForIdle(100,5000);waitFor("No actual reader focus") { current()?.isVisibleToUser==true };observe("$stage-first") }
    private fun advance(stage:String,direction:Int=KeyEvent.KEYCODE_DPAD_RIGHT) {
        val previous=current()
        val event=automation.executeAndWaitForEvent({key(direction)},{ it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&it.source?.let { source->source!=previous&&source==current() }==true },5000)
        try { check(event.source==current());observe(stage) }finally { event.recycle() }
    }
    private fun seek(name:String,action:Boolean=false):AccessibilityNodeInfo {
        first("seek-$name");var backwards=false
        repeat(160) {
            val node=observe("seek-$name-$it")
            if(named(node,name)&&(!action||node.isClickable&&node.isEnabled))return node
            if(!surfaceDialog&&node.isSelected&&named(node,label("More","المزيد")))backwards=true
            advance("seek-$name-move-$it",if(backwards)KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)
        };error("Actual reader did not reach $name")
    }
    private fun click(name:String):AccessibilityNodeInfo { val opener=seek(name,true);key(KeyEvent.KEYCODE_ENTER);return opener }
    private fun readInOrder(stage:String,labels:List<String>) {
        first(stage)
        // Jump-first may retain a scrolled viewport; use reader previous until the actual heading, then read forward.
        if(!surfaceDialog&&current()?.let { it.isSelected&&named(it,label("More","المزيد")) }==true) {
            var reached=false
            for(index in 0 until 160) {
                if(current()?.let { it.isHeading&&named(it,surfaceTitle) }==true){reached=true;break}
                advance("$stage-return-to-heading-$index",KeyEvent.KEYCODE_DPAD_LEFT)
            }
            check(reached) { "Reader did not reach the actual route heading" }
        }
        var next=0
        repeat(160) {
            val node=observe("$stage-$it")
            while(next<labels.size&&named(node,labels[next])) { trace.put(JSONObject().put("mode",mode).put("stage",stage).put("orderedMatch",next).put("expected",labels[next]).put("sequence",sequence).put("focusedSubtree",subtree(node)));next++ }
            if(next==labels.size)return
            advance("$stage-move-$it")
        };error("Actual reader omitted ordered content: ${labels.drop(next)}")
    }
    private fun returned(opener:AccessibilityNodeInfo,name:String,title:String,dialog:Boolean=false,actions:List<String> = emptyList()) {
        surface(title,dialog,actions);automation.waitForIdle(100,5000)
        waitFor("Actual reader did not restore the original opener: $name") { current()?.let { it==opener&&named(it,name) }==true }
        observe("dismissal-original-opener-$name")
    }
    private fun buttonRole(node:AccessibilityNodeInfo):Boolean {
        if(node.className?.toString()=="android.widget.Button")return true
        if(node.className?.toString()!="android.view.View")return false
        val children=(0 until node.childCount).mapNotNull(node::getChild)
        if(children.size!=node.childCount)return false
        val proxy=children.singleOrNull { it.className?.toString()=="android.widget.Button" }?:return false
        if(proxy.childCount!=0||!proxy.text.isNullOrEmpty()||!proxy.contentDescription.isNullOrEmpty()||!proxy.hintText.isNullOrEmpty())return false
        if(proxy.isClickable||proxy.isAccessibilityFocused||proxy.isFocused||proxy.isCheckable||proxy.isEditable||proxy.isHeading||proxy.isEnabled!=node.isEnabled||!proxy.isVisibleToUser)return false
        if(proxy.packageName!=node.packageName||proxy.windowId!=node.windowId||children.any { it!=proxy&&(it.isClickable||it.isAccessibilityFocused||it.isFocused||it.isCheckable||it.isEditable) })return false
        val bounds=Rect().also(node::getBoundsInScreen);val roleBounds=Rect().also(proxy::getBoundsInScreen)
        return !bounds.isEmpty&&!roleBounds.isEmpty&&bounds.contains(roleBounds)
    }
    private fun recreatedMenuTarget(node:AccessibilityNodeInfo,name:String,title:String):Boolean {
        val win=window()?:return false;val root=win.root?:return false
        if(node!=current()||!node.isAccessibilityFocused||!node.isVisibleToUser||!node.isEnabled||!node.isClickable||node.isHeading||node.isCheckable||!buttonRole(node))return false
        if(node.packageName?.toString()!=context.packageName||node.windowId!=win.id||nodes(node).none { it.text?.toString()==name }||nodes(root).none { it.isHeading&&named(it,title) })return false
        var viewport=Rect();var hostFocused=false
        checkNotNull(scenario).onActivity { activity->
            check(activity.resources.configuration.fontScale==font);hostFocused=activity.hasWindowFocus()
            val bounds=activity.windowManager.currentWindowMetrics.bounds;val insets=activity.window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            viewport=Rect(bounds.left+insets.left,bounds.top+insets.top,bounds.right-insets.right,bounds.bottom-insets.bottom)
        }
        val bounds=Rect().also(node::getBoundsInScreen);val outer=Rect().also(win::getBoundsInScreen)
        return hostFocused&&!bounds.isEmpty&&outer.contains(bounds)&&viewport.contains(bounds)
    }
    private fun returnedRecreatedMenu(prior:AccessibilityNodeInfo,name:String,title:String) {
        // MorePage is disposed on route changes; require the same logical menu button with actual reader focus and a fresh event.
        check(prior.isEnabled&&prior.isClickable)
        val beforeSequence=sequence;val started=SystemClock.uptimeMillis()
        val event=automation.executeAndWaitForEvent({key(KeyEvent.KEYCODE_ENTER)},{ candidate->
            val focused=current()
            candidate.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&candidate.eventTime>=started&&candidate.packageName?.toString()==context.packageName&&focused!=null&&candidate.windowId==focused.windowId&&candidate.source==focused&&recreatedMenuTarget(focused,name,title)
        },15000)
        try {
            check(sequence==beforeSequence+1);surface(title,false)
            val focused=observe("route-return-recreated-logical-menu-$name")
            check(event.source==focused&&recreatedMenuTarget(focused,name,title))
            trace.put(JSONObject().put("mode",mode).put("stage","route-return-recreated-menu-proof").put("name",name).put("priorNative",state(prior)).put("returnedNative",subtree(focused)).put("sameNativeIdentity",prior==focused).put("sameLogicalMenuButton",true).put("actualFocusEvent",JSONObject().put("type",event.eventType).put("time",event.eventTime).put("windowId",event.windowId).put("source",event.source?.let(::subtree))).put("beforeActivationSequence",beforeSequence).put("afterReturnSequence",sequence).put("postReturnKeys",0).put("programmaticFocus",false))
        }finally { event.recycle() }
    }
    private fun launch() {
        scenario=ActivityScenario.launch(MainActivity::class.java)
        checkNotNull(scenario).onActivity { check(it.resources.configuration.fontScale==font);model=ViewModelProvider(it)[VaultModel::class.java] }
        val language=if(arabic)"ar"else"en";val theme=if(dark)"dark"else"light"
        waitFor("Actual model appearance not loaded") { model.state.value?.setting("language","en")==language&&model.state.value?.setting("theme","dark")==theme }
        surface("SaldoVault",false);environment()
    }
    private fun hideImePreparation(stage:String) {
        trace.put(JSONObject().put("mode",mode).put("stage",stage).put("preparation","Platform inset hide on actual focused root only; no reader dismissal or OS typing claim"))
        instrumentation.runOnMainSync { WindowInspector.getGlobalWindowViews().filter { it.context.packageName==context.packageName&&it.hasWindowFocus() }.forEach { checkNotNull(it.windowInsetsController).hide(WindowInsets.Type.ime()) } }
        waitFor("IME remains visible after programmatic preparation") { automation.clearCache();automation.windows.none { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD } }
    }
    private fun periodText(name:String,value:String) {
        val field=seek(name);check(field.isEditable)
        trace.put(JSONObject().put("mode",mode).put("stage","period-text").put("preparation","Nonreader native ACTION_SET_TEXT on reader-reached editable field; no OS text-entry/selection claim").put("field",name).put("value",value).put("before",subtree(field)))
        check(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value) }))
        waitFor("Programmatic period value missing") { window()?.root?.let { nodes(it).any { node->node.isEditable&&named(node,name)&&node.text?.toString()==value } }==true };hideImePreparation("period-$name")
    }
    private fun guarded(journey:String,goals:Boolean,body:()->Unit) {
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);val flags=automation.serviceInfo.flags
        readerDiagnostic("initial-preconditions");environment(false);awaitReader();environment();runBlocking { withTimeout(20000) { (context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() } } }
        original=runBlocking { rawWallet() };exact(expected(),original);check(original.getString("fingerprint")==fingerprint)
        val wallet=runBlocking { repo.snapshot() };check(wallet.accounts.size==34&&wallet.entries.size==2&&wallet.documents.size==14&&wallet.balance(bank)==8750L&&wallet.docs("goals").isEmpty())
        check(JSONArray(original.getString("financialRows")).getJSONObject(2).getJSONArray("rows").length()==4)
        check(wallet.userAccounts().single().let { it.id==bank&&it.name=="Compact bank"&&it.type=="ASSET"&&it.currency=="EGP"&&!it.archived })
        val evaluation=checkNotNull(arguments.getString("evaluationLabel"));check(Regex("[a-z0-9-]{1,24}").matches(evaluation))
        val parent=File(context.filesDir.canonicalFile,"qa-f18-reader");directoryDiagnostic(parent);if(!parent.exists()){check(parent.mkdir());syncDirectory(checkNotNull(parent.parentFile));syncDirectory(parent)};check(parent.canonicalFile==parent.absoluteFile)
        folder=File(parent,evaluation);check(folder.mkdir());syncDirectory(parent);syncDirectory(folder)
        runBlocking { for(key in listOf("language","theme")) { appearance[key]=repo.dao.document("setting:$key");appearanceRevisions[key]=linkedSetOf(appearance[key]) } }
        if(goals) { goalId=UUID.randomUUID().toString();goalName="F18Reader-$goalId";check(runBlocking { repo.dao.document(checkNotNull(goalId)) }==null) }
        write("preimage",JSONObject().put("runId",runId).put("journey",journey).put("expectedFontScale",font).put("originalRaw",original).put("goalId",goalId?:JSONObject.NULL).put("goalName",goalName?:JSONObject.NULL).put("originalGoalIdAbsent",true).put("appearance",JSONArray(appearance.map { (key,row)->JSONObject().put("key",key).put("row",row?.let(::document)?:JSONObject.NULL).put("absent",row==null) })).put("dontSuppressAccessibilityServices",true).put("retrieveInteractiveWindows",true).put("runnerAndStartupLimit","VaultTestRunner writes completed setup preference; normal VaultApp startup jobs run; host must compare nonwallet/OS state").put("activityCloseLimit","Synchronous ActivityScenario.close; external invocation deadline required, no timeout-cancellation claim"))
        var primary:Throwable?=null
        try {
            automation.serviceInfo=automation.serviceInfo.apply { this.flags=this.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
            automation.setOnAccessibilityEventListener { event->if(event.packageName?.toString()==context.packageName&&event.eventType in listOf(AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED,AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED))synchronized(events) {
                if(events.size<20000)events.add(JSONObject().put("time",event.eventTime).put("type",event.eventType).put("windowId",event.windowId).put("sequence",sequence).put("text",event.text.toString()).put("source",event.source?.let(::subtree)))else droppedEvents++
            } }
            for(ar in listOf(false,true))for(isDark in listOf(true,false)) {
                arabic=ar;dark=isDark;if(goals)ownGoal(1250);applyMode();launch();body();settled("$mode-body-finished");runBlocking { unrelated() };hideImePreparation("$mode-before-close")
                restoreOwned()
                val after=runBlocking { rawWallet() };exact(original,after);write("$mode-guard-before-close",JSONObject().put("rawWallet",after).put("originalRawRestored",true).put("financialRowsUnchanged",true).put("checkedBeforeActivityClose",true))
                checkNotNull(scenario).close();scenario=null
            }
            check(droppedEvents==0)
            write("observations",JSONObject().put("journey",journey).put("runId",runId).put("modes",4).put("expectedFontScale",font).put("trace",trace).put("keySequence",sequence).put("scope","Actual native reader navigation/focus and accessible content only; host kernel trace, APK binding and acoustic/phone/human scopes remain separate"))
        }catch(t:Throwable) { primary=t;runCatching { write("failure",JSONObject().put("failure",t.stackTraceToString()).put("trace",trace)) }.exceptionOrNull()?.let(t::addSuppressed) }
        finally {
            var cleanup:Throwable?=null;fun attempt(block:()->Unit) { try { block() }catch(t:Throwable) { if(cleanup==null)cleanup=t else cleanup!!.addSuppressed(t) } }
            var settlementOk=false;attempt { settled("finally-before-any-cleanup");settlementOk=true }
            if(settlementOk) {
                attempt { restoreOwned() }
                if(restorationVerified&&!settlementRefused) {
                    var guardVerified=false
                    attempt { exact(original,runBlocking { rawWallet() });environment();write("guard",JSONObject().put("originalRawRestored",true).put("checkedBeforeActivityClose",true).put("after",runBlocking { rawWallet() }));guardVerified=true }
                    if(guardVerified)attempt { if(scenario!=null) { hideImePreparation("finally-before-close");exact(original,runBlocking { rawWallet() });checkNotNull(scenario).close();scenario=null } }
                }
            }
            attempt { automation.setOnAccessibilityEventListener(null) }
            attempt { synchronized(events) { write("events",JSONObject().put("dropped",droppedEvents).put("events",JSONArray(events))) } }
            attempt { automation.serviceInfo=automation.serviceInfo.apply { this.flags=flags } }
            if(primary!=null&&cleanup!=null)primary!!.addSuppressed(cleanup!!)
            val failure=primary?:cleanup
            try { write("final-result",JSONObject().put("passed",failure==null).put("failureIncludingSuppressed",failure?.stackTraceToString()?:JSONObject.NULL).put("restorationVerified",restorationVerified).put("writeSettlementRefused",settlementRefused).put("activityClosed",scenario==null).put("nextProducerAdmission",if(settlementRefused||!restorationVerified)"Refuse pending external settled-state exact recovery"else"Requires independent controller readback")) }catch(t:Throwable) { if(failure!=null)failure.addSuppressed(t)else throw t }
            if(failure!=null)throw failure
        }
    }
    @Test fun actualGoalsAndEditorUseReaderInFourModes()=guarded("actual-goals-editor-reader",true) {
        click(label("More","المزيد"));surface(label("More","المزيد"),false)
        val goals=label("Savings goals","أهداف الادخار");val routeOpener=seek(goals,true);check(buttonRole(routeOpener));key(KeyEvent.KEYCODE_ENTER);surface(goals,false)
        fun card(allocation:Long) {
            readInOrder("goal-$allocation",listOf(checkNotNull(goalName),label("Target: ","الهدف: ")+money(5000,Currency.EGP),label("Allocated existing savings: ","مدخرات مخصصة: ")+money(allocation,Currency.EGP),label("Remaining to allocate: ","المتبقي للتخصيص: ")+money(5000-allocation,Currency.EGP),if(allocation==5000L)label("Completed","مكتمل")else label("Partial","جزئي"),"Compact bank",label("Allocation labels existing savings; it does not create money.","التخصيص يصف مدخرات موجودة ولا يخلق أموالاً.")))
        }
        card(1250)
        val edit=label("Edit plan","تعديل الخطة");val opener=click(edit);val cancel=label("Cancel","إلغاء");val save=label("Save","حفظ")
        surface(label("Savings goal","هدف ادخار"),true,listOf(cancel,save))
        readInOrder("goal-editor-fields",listOf(label("Name","الاسم"),label("Savings account","حساب الادخار"),label("Target","الهدف")+" · EGP",label("Allocated savings","مدخرات مخصصة")+" · EGP"))
        val saveNode=seek(save,true);check(saveNode.isEnabled);observe("goal-save-reachable-unactivated")
        click(cancel);returned(opener,edit,goals)
        settled("cancel-nonposting-readback");runBlocking { unrelated();check(repo.dao.document(checkNotNull(goalId)) in goalRevisions) }
        ownGoal(5000);card(5000)
        seek(label("Back","رجوع"),true);returnedRecreatedMenu(routeOpener,goals,label("More","المزيد"))
    }
    @Test fun actualBankHistoryUsesReaderInFourModes()=guarded("actual-bank-history-reader",false) {
        val stats=label("Statistics","الإحصائيات");click(stats);surface(stats,false)
        val report=label("Report","التقرير");val balance=label("Balance history","تاريخ الأرصدة");val reportOpener=click(report);surface(report,true,listOf(label("Close","إغلاق")))
        val selectedReport=seek(label("Income & spending","الدخل والإنفاق"));check(selectedReport.isCheckable&&selectedReport.isChecked)
        val choice=seek(balance,true);check(choice.isCheckable&&!choice.isChecked);key(KeyEvent.KEYCODE_ENTER);returned(reportOpener,report,stats);check(current()?.stateDescription?.toString()==balance)
        val account=label("Account","الحساب");val accountOpener=click(account);surface(account,true,listOf(label("Close","إغلاق")));val bankOption=seek("Compact bank · EGP",true);check(bankOption.isCheckable&&!bankOption.isChecked);key(KeyEvent.KEYCODE_ENTER);returned(accountOpener,account,stats);check(current()?.stateDescription?.toString()=="Compact bank · EGP")
        val day=runBlocking { repo.snapshot() }.let { it.entries.single { e->e.kind==EntryKind.EXPENSE }.occurredAt.atZone(it.homeZone()).toLocalDate() };check(day==LocalDate.of(2026,10,28))
        periodText(label("From · YYYY-MM-DD","من · سنة-شهر-يوم"),day.toString());periodText(label("Through · YYYY-MM-DD","حتى · سنة-شهر-يوم"),day.toString());seek("$day · $day")
        val currency=label("History currency","عملة التاريخ");val currencyOpener=click(currency);surface(currency,true,listOf(label("Close","إغلاق")))
        val egp=seek("EGP");check(egp.isCheckable&&egp.isChecked);observe("history-EGP-checked");click(label("Close","إغلاق"));returned(currencyOpener,currency,stats);check(current()?.stateDescription?.toString()=="EGP")
        readInOrder("history-native-EGP",listOf(label("Daily closing balances","أرصدة الإقفال اليومية"),label("First known: ","أول رصيد معلوم: ")+money(8750,Currency.EGP),label("Last known: ","آخر رصيد معلوم: ")+money(8750,Currency.EGP),day.toString(),money(8750,Currency.EGP)))
        val eurOpener=click(currency);surface(currency,true,listOf(label("Close","إغلاق")));val eur=seek("EUR",true);check(eur.isCheckable&&!eur.isChecked);key(KeyEvent.KEYCODE_ENTER);returned(eurOpener,currency,stats);check(current()?.stateDescription?.toString()=="EUR")
        readInOrder("history-missing-EUR",listOf(label("Some days have no complete historical conversion. Gaps are not zero balances.","بعض الأيام ليس لها تحويل تاريخي كامل. الفجوات لا تعني رصيداً صفراً."),day.toString(),label("Rates missing","أسعار مفقودة")))
        val root=checkNotNull(window()?.root);check(!named(root,money(0,Currency.EUR))&&!nodes(root).any { it.text?.toString()?.startsWith(label("First known: ","أول رصيد معلوم: "))==true||it.text?.toString()?.startsWith(label("Last known: ","آخر رصيد معلوم: "))==true })
        val closeOpener=click(currency);surface(currency,true,listOf(label("Close","إغلاق")));val selected=seek("EUR");check(selected.isCheckable&&selected.isChecked);click(label("Close","إغلاق"));returned(closeOpener,currency,stats)
    }

    private val fixtureBase64="ewogICJmaW5nZXJwcmludCI6ICIwOWQ4Mzc4MWQ0ZTFmNmFkYmVlOGY0MDk5ZDJhYjM4ZjEwYjQ0ODQ4MDM0YTc5MWU3NWRjMWYyYTdiYjM3YTRkIiwKICAiZmluYW5jaWFsUm93cyI6ICJbe1widGFibGVcIjpcImFjY291bnRzXCIsXCJjb2x1bW5zXCI6W1wiaWRcIixcIm5hbWVcIixcImN1cnJlbmN5XCIsXCJ0eXBlXCIsXCJhcmNoaXZlZFwiXSxcInJvd3NcIjpbW1wiZXF1aXR5OkVHUFwiLFwiT3BlbmluZyBlcXVpdHlcIixcIkVHUFwiLFwiRVFVSVRZXCIsXCIwXCJdLFtcImVxdWl0eTpFVVJcIixcIk9wZW5pbmcgZXF1aXR5XCIsXCJFVVJcIixcIkVRVUlUWVwiLFwiMFwiXSxbXCJlcXVpdHk6VVNEXCIsXCJPcGVuaW5nIGVxdWl0eVwiLFwiVVNEXCIsXCJFUVVJVFlcIixcIjBcIl0sW1wiZmRkMGZmNmQtNGQwMC00NjJiLWEwYWYtNDhkY2ZkNzZhOWViXCIsXCJDb21wYWN0IGJhbmtcIixcIkVHUFwiLFwiQVNTRVRcIixcIjBcIl0sW1wiZm9vZDpFR1BcIixcIkZvb2QgJiBkaW5pbmdcIixcIkVHUFwiLFwiRVhQRU5TRVwiLFwiMFwiXSxbXCJmb29kOkVVUlwiLFwiRm9vZCAmIGRpbmluZ1wiLFwiRVVSXCIsXCJFWFBFTlNFXCIsXCIwXCJdLFtcImZvb2Q6VVNEXCIsXCJGb29kICYgZGluaW5nXCIsXCJVU0RcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wiZ3JvY2VyaWVzOkVHUFwiLFwiR3JvY2VyaWVzXCIsXCJFR1BcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wiZ3JvY2VyaWVzOkVVUlwiLFwiR3JvY2VyaWVzXCIsXCJFVVJcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wiZ3JvY2VyaWVzOlVTRFwiLFwiR3JvY2VyaWVzXCIsXCJVU0RcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wiaGVhbHRoOkVHUFwiLFwiSGVhbHRoXCIsXCJFR1BcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wiaGVhbHRoOkVVUlwiLFwiSGVhbHRoXCIsXCJFVVJcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wiaGVhbHRoOlVTRFwiLFwiSGVhbHRoXCIsXCJVU0RcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wiaG91c2luZzpFR1BcIixcIkhvdXNpbmcgJiBtb3J0Z2FnZVwiLFwiRUdQXCIsXCJFWFBFTlNFXCIsXCIwXCJdLFtcImhvdXNpbmc6RVVSXCIsXCJIb3VzaW5nICYgbW9ydGdhZ2VcIixcIkVVUlwiLFwiRVhQRU5TRVwiLFwiMFwiXSxbXCJob3VzaW5nOlVTRFwiLFwiSG91c2luZyAmIG1vcnRnYWdlXCIsXCJVU0RcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wiaW5jb21lOkVHUFwiLFwiSW5jb21lXCIsXCJFR1BcIixcIklOQ09NRVwiLFwiMFwiXSxbXCJpbmNvbWU6RVVSXCIsXCJJbmNvbWVcIixcIkVVUlwiLFwiSU5DT01FXCIsXCIwXCJdLFtcImluY29tZTpVU0RcIixcIkluY29tZVwiLFwiVVNEXCIsXCJJTkNPTUVcIixcIjBcIl0sW1wiaW50ZXJlc3Q6RUdQXCIsXCJJbnRlcmVzdCAmIGZlZXNcIixcIkVHUFwiLFwiRVhQRU5TRVwiLFwiMFwiXSxbXCJpbnRlcmVzdDpFVVJcIixcIkludGVyZXN0ICYgZmVlc1wiLFwiRVVSXCIsXCJFWFBFTlNFXCIsXCIwXCJdLFtcImludGVyZXN0OlVTRFwiLFwiSW50ZXJlc3QgJiBmZWVzXCIsXCJVU0RcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wic3Vic2NyaXB0aW9uczpFR1BcIixcIlN1YnNjcmlwdGlvbnNcIixcIkVHUFwiLFwiRVhQRU5TRVwiLFwiMFwiXSxbXCJzdWJzY3JpcHRpb25zOkVVUlwiLFwiU3Vic2NyaXB0aW9uc1wiLFwiRVVSXCIsXCJFWFBFTlNFXCIsXCIwXCJdLFtcInN1YnNjcmlwdGlvbnM6VVNEXCIsXCJTdWJzY3JpcHRpb25zXCIsXCJVU0RcIixcIkVYUEVOU0VcIixcIjBcIl0sW1wic3lzdGVtOmZ4OkVHUFwiLFwiRlggY2xlYXJpbmdcIixcIkVHUFwiLFwiQ0xFQVJJTkdcIixcIjBcIl0sW1wic3lzdGVtOmZ4OkVVUlwiLFwiRlggY2xlYXJpbmdcIixcIkVVUlwiLFwiQ0xFQVJJTkdcIixcIjBcIl0sW1wic3lzdGVtOmZ4OlVTRFwiLFwiRlggY2xlYXJpbmdcIixcIlVTRFwiLFwiQ0xFQVJJTkdcIixcIjBcIl0sW1widHJhbnNwb3J0OkVHUFwiLFwiVHJhbnNwb3J0XCIsXCJFR1BcIixcIkVYUEVOU0VcIixcIjBcIl0sW1widHJhbnNwb3J0OkVVUlwiLFwiVHJhbnNwb3J0XCIsXCJFVVJcIixcIkVYUEVOU0VcIixcIjBcIl0sW1widHJhbnNwb3J0OlVTRFwiLFwiVHJhbnNwb3J0XCIsXCJVU0RcIixcIkVYUEVOU0VcIixcIjBcIl0sW1widXRpbGl0aWVzOkVHUFwiLFwiQmlsbHMgJiB1dGlsaXRpZXNcIixcIkVHUFwiLFwiRVhQRU5TRVwiLFwiMFwiXSxbXCJ1dGlsaXRpZXM6RVVSXCIsXCJCaWxscyAmIHV0aWxpdGllc1wiLFwiRVVSXCIsXCJFWFBFTlNFXCIsXCIwXCJdLFtcInV0aWxpdGllczpVU0RcIixcIkJpbGxzICYgdXRpbGl0aWVzXCIsXCJVU0RcIixcIkVYUEVOU0VcIixcIjBcIl1dfSx7XCJ0YWJsZVwiOlwiZW50cmllc1wiLFwiY29sdW1uc1wiOltcImlkXCIsXCJpZGVtcG90ZW5jeUtleVwiLFwia2luZFwiLFwib2NjdXJyZWRBdFwiLFwibm90ZVwiLFwiZnhJZFwiLFwiZXZpZGVuY2VJZFwiLFwicmV2ZXJzZXNJZFwiXSxcInJvd3NcIjpbW1wiM2ZkYjE4ZDctYzdmYS00OTM2LWEwYTAtMjA2NTBjOTBkMmI3XCIsXCJvcGVuaW5nOmZkZDBmZjZkLTRkMDAtNDYyYi1hMGFmLTQ4ZGNmZDc2YTllYlwiLFwiT1BFTklOR1wiLFwiMTc5MzE0MTA1OTE0NlwiLFwiT3BlbmluZyBiYWxhbmNlXCIsbnVsbCxudWxsLG51bGxdLFtcIjZkNWVhZmMyLTYzNzctNDkxNS04NzM2LWJlMWNkMzM2ODc3OVwiLFwiNmNhYzAxZmUtZmRlMi00MjIxLTg4MjMtMTQ5OWM1MjI1NzhiXCIsXCJFWFBFTlNFXCIsXCIxNzkzMTQxMDYxMjEwXCIsXCJGb29kICYgZGluaW5nXCIsbnVsbCxudWxsLG51bGxdXX0se1widGFibGVcIjpcInBvc3RpbmdzXCIsXCJjb2x1bW5zXCI6W1wiaWRcIixcImVudHJ5SWRcIixcImFjY291bnRJZFwiLFwic2lnbmVkTWlub3JcIixcImN1cnJlbmN5XCIsXCJjYXRlZ29yeUlkXCJdLFwicm93c1wiOltbXCIzZmRiMThkNy1jN2ZhLTQ5MzYtYTBhMC0yMDY1MGM5MGQyYjc6MFwiLFwiM2ZkYjE4ZDctYzdmYS00OTM2LWEwYTAtMjA2NTBjOTBkMmI3XCIsXCJmZGQwZmY2ZC00ZDAwLTQ2MmItYTBhZi00OGRjZmQ3NmE5ZWJcIixcIjEwMDAwXCIsXCJFR1BcIixudWxsXSxbXCIzZmRiMThkNy1jN2ZhLTQ5MzYtYTBhMC0yMDY1MGM5MGQyYjc6MVwiLFwiM2ZkYjE4ZDctYzdmYS00OTM2LWEwYTAtMjA2NTBjOTBkMmI3XCIsXCJlcXVpdHk6RUdQXCIsXCItMTAwMDBcIixcIkVHUFwiLG51bGxdLFtcIjZkNWVhZmMyLTYzNzctNDkxNS04NzM2LWJlMWNkMzM2ODc3OTowXCIsXCI2ZDVlYWZjMi02Mzc3LTQ5MTUtODczNi1iZTFjZDMzNjg3NzlcIixcImZkZDBmZjZkLTRkMDAtNDYyYi1hMGFmLTQ4ZGNmZDc2YTllYlwiLFwiLTEyNTBcIixcIkVHUFwiLG51bGxdLFtcIjZkNWVhZmMyLTYzNzctNDkxNS04NzM2LWJlMWNkMzM2ODc3OToxXCIsXCI2ZDVlYWZjMi02Mzc3LTQ5MTUtODczNi1iZTFjZDMzNjg3NzlcIixcImZvb2Q6RUdQXCIsXCIxMjUwXCIsXCJFR1BcIixcImZvb2Q6RUdQXCJdXX1dIiwKICAiZG9jdW1lbnRzIjogWwogICAgewogICAgICAiaWQiOiAiZGV2aWNlOnJlc3RvcmVFcG9jaCIsCiAgICAgICJraW5kIjogImRldmljZSIsCiAgICAgICJwYXlsb2FkIjogImEyYTZiMDUxLTZlNGQtNDc3MS1hZjNlLTk2NWI3YTgxMTQ0OCIsCiAgICAgICJ1cGRhdGVkQXQiOiAxNzkzMTQxMDUzNzg2CiAgICB9LAogICAgewogICAgICAiaWQiOiAiZm9vZCIsCiAgICAgICJraW5kIjogImNhdGVnb3J5IiwKICAgICAgInBheWxvYWQiOiAie1wiZW5cIjpcIkZvb2QgJiBkaW5pbmdcIixcImFyXCI6XCLYp9mE2LfYudin2YUg2YjYp9mE2YXYt9in2LnZhVwiLFwiaWNvblwiOlwi8J+NvVwiLFwiYWNjZW50XCI6XCIjRDlCNzZBXCIsXCJhbGlhc2VzXCI6W1wiY29mZmVlXCIsXCJkaW5uZXJcIixcImx1bmNoXCIsXCJyZXN0YXVyYW50XCIsXCLZhdi32LnZhVwiLFwi2YLZh9mI2KlcIixcIti62K/Yp9ihXCIsXCLYudi02KfYoVwiXSxcIm5vdGVzXCI6XCJcIixcInJldmlzaW9uXCI6MX0iLAogICAgICAidXBkYXRlZEF0IjogMTc5MzE0MTA1Mzc0MwogICAgfSwKICAgIHsKICAgICAgImlkIjogImdyb2NlcmllcyIsCiAgICAgICJraW5kIjogImNhdGVnb3J5IiwKICAgICAgInBheWxvYWQiOiAie1wiZW5cIjpcIkdyb2Nlcmllc1wiLFwiYXJcIjpcItin2YTYqNmC2KfZhNipXCIsXCJpY29uXCI6XCLwn5uSXCIsXCJhY2NlbnRcIjpcIiM2NkQwQUVcIixcImFsaWFzZXNcIjpbXCJzdXBlcm1hcmtldFwiLFwiZ3JvY2VyaWVzXCIsXCJjYXJyZWZvdXJcIixcItio2YLYp9mE2KlcIixcItiz2YjYqNixINmF2KfYsdmD2KpcIixcItmD2KfYsdmB2YjYsVwiXSxcIm5vdGVzXCI6XCJcIixcInJldmlzaW9uXCI6MX0iLAogICAgICAidXBkYXRlZEF0IjogMTc5MzE0MTA1Mzc0OQogICAgfSwKICAgIHsKICAgICAgImlkIjogImhlYWx0aCIsCiAgICAgICJraW5kIjogImNhdGVnb3J5IiwKICAgICAgInBheWxvYWQiOiAie1wiZW5cIjpcIkhlYWx0aFwiLFwiYXJcIjpcItin2YTYtdit2KlcIixcImljb25cIjpcIuKZpVwiLFwiYWNjZW50XCI6XCIjRTY5QkI1XCIsXCJhbGlhc2VzXCI6W1wicGhhcm1hY3lcIixcImRvY3RvclwiLFwiY2xpbmljXCIsXCLYtdmK2K/ZhNmK2KlcIixcItiv2YPYqtmI2LFcIixcIti52YrYp9iv2KlcIl0sXCJub3Rlc1wiOlwiXCIsXCJyZXZpc2lvblwiOjF9IiwKICAgICAgInVwZGF0ZWRBdCI6IDE3OTMxNDEwNTM3NTkKICAgIH0sCiAgICB7CiAgICAgICJpZCI6ICJob3VzaW5nIiwKICAgICAgImtpbmQiOiAiY2F0ZWdvcnkiLAogICAgICAicGF5bG9hZCI6ICJ7XCJlblwiOlwiSG91c2luZyAmIG1vcnRnYWdlXCIsXCJhclwiOlwi2KfZhNiz2YPZhiDZiNin2YTZgtiz2Lcg2KfZhNi52YLYp9ix2YpcIixcImljb25cIjpcIuKMglwiLFwiYWNjZW50XCI6XCIjRDlCNzZBXCIsXCJhbGlhc2VzXCI6W1wibW9ydGdhZ2VcIixcInJlbnRcIixcItmC2LPYt1wiLFwi2KfZitis2KfYsVwiLFwi2KXZitis2KfYsVwiXSxcIm5vdGVzXCI6XCJcIixcInJldmlzaW9uXCI6MX0iLAogICAgICAidXBkYXRlZEF0IjogMTc5MzE0MTA1Mzc2MwogICAgfSwKICAgIHsKICAgICAgImlkIjogImluc3RydW1lbnQ6ZmRkMGZmNmQtNGQwMC00NjJiLWEwYWYtNDhkY2ZkNzZhOWViIiwKICAgICAgImtpbmQiOiAiaW5zdHJ1bWVudCIsCiAgICAgICJwYXlsb2FkIjogIntcImFjY291bnRcIjpcImZkZDBmZjZkLTRkMDAtNDYyYi1hMGFmLTQ4ZGNmZDc2YTllYlwiLFwibWV0aG9kXCI6XCJERUJJVFwiLFwiYWxpYXNlc1wiOltdfSIsCiAgICAgICJ1cGRhdGVkQXQiOiAxNzkzMTQxMDU5MTQ1CiAgICB9LAogICAgewogICAgICAiaWQiOiAiaW50ZXJlc3QiLAogICAgICAia2luZCI6ICJjYXRlZ29yeSIsCiAgICAgICJwYXlsb2FkIjogIntcImVuXCI6XCJJbnRlcmVzdCAmIGZlZXNcIixcImFyXCI6XCLYp9mE2YHZiNin2KbYryDZiNin2YTYsdiz2YjZhVwiLFwiaWNvblwiOlwiJVwiLFwiYWNjZW50XCI6XCIjRTdBMzZEXCIsXCJhbGlhc2VzXCI6W1wiaW50ZXJlc3RcIixcImZlZVwiLFwi2YHZiNin2KbYr1wiLFwi2LHYs9mI2YVcIl0sXCJub3Rlc1wiOlwiXCIsXCJyZXZpc2lvblwiOjF9IiwKICAgICAgInVwZGF0ZWRBdCI6IDE3OTMxNDEwNTM3NzEKICAgIH0sCiAgICB7CiAgICAgICJpZCI6ICJzZXR0aW5nOmluaXRpYWxpemVkIiwKICAgICAgImtpbmQiOiAic2V0dGluZyIsCiAgICAgICJwYXlsb2FkIjogInRydWUiLAogICAgICAidXBkYXRlZEF0IjogMTc5MzE0MTA1Mzc3MwogICAgfSwKICAgIHsKICAgICAgImlkIjogInNldHRpbmc6bGFuZ3VhZ2UiLAogICAgICAia2luZCI6ICJzZXR0aW5nIiwKICAgICAgInBheWxvYWQiOiAiZW4iLAogICAgICAidXBkYXRlZEF0IjogMTc5MzE0MjM4OTk4MQogICAgfSwKICAgIHsKICAgICAgImlkIjogInNldHRpbmc6cHJpdmFjeVNjcmVlbiIsCiAgICAgICJraW5kIjogInNldHRpbmciLAogICAgICAicGF5bG9hZCI6ICJmYWxzZSIsCiAgICAgICJ1cGRhdGVkQXQiOiAxNzkzMTQxMDUzODIwCiAgICB9LAogICAgewogICAgICAiaWQiOiAic2V0dGluZzp0aGVtZSIsCiAgICAgICJraW5kIjogInNldHRpbmciLAogICAgICAicGF5bG9hZCI6ICJsaWdodCIsCiAgICAgICJ1cGRhdGVkQXQiOiAxNzkzMTQyMDk2MzQ2CiAgICB9LAogICAgewogICAgICAiaWQiOiAic3Vic2NyaXB0aW9ucyIsCiAgICAgICJraW5kIjogImNhdGVnb3J5IiwKICAgICAgInBheWxvYWQiOiAie1wiZW5cIjpcIlN1YnNjcmlwdGlvbnNcIixcImFyXCI6XCLYp9mE2KfYtNiq2LHYp9mD2KfYqlwiLFwiaWNvblwiOlwi4oa7XCIsXCJhY2NlbnRcIjpcIiNCQUExRTRcIixcImFsaWFzZXNcIjpbXCJzdWJzY3JpcHRpb25cIixcIm5ldGZsaXhcIixcItin2LTYqtix2KfZg1wiXSxcIm5vdGVzXCI6XCJcIixcInJldmlzaW9uXCI6MX0iLAogICAgICAidXBkYXRlZEF0IjogMTc5MzE0MTA1Mzc2NgogICAgfSwKICAgIHsKICAgICAgImlkIjogInRyYW5zcG9ydCIsCiAgICAgICJraW5kIjogImNhdGVnb3J5IiwKICAgICAgInBheWxvYWQiOiAie1wiZW5cIjpcIlRyYW5zcG9ydFwiLFwiYXJcIjpcItin2YTZhdmI2KfYtdmE2KfYqlwiLFwiaWNvblwiOlwi8J+al1wiLFwiYWNjZW50XCI6XCIjOERCN0YyXCIsXCJhbGlhc2VzXCI6W1widGF4aVwiLFwidWJlclwiLFwiZnVlbFwiLFwidHJhbnNwb3J0XCIsXCLYqtin2YPYs9mKXCIsXCLYp9mI2KjYsVwiLFwi2KjZhtiy2YrZhlwiLFwi2YXZiNin2LXZhNin2KpcIl0sXCJub3Rlc1wiOlwiXCIsXCJyZXZpc2lvblwiOjF9IiwKICAgICAgInVwZGF0ZWRBdCI6IDE3OTMxNDEwNTM3NTMKICAgIH0sCiAgICB7CiAgICAgICJpZCI6ICJ1dGlsaXRpZXMiLAogICAgICAia2luZCI6ICJjYXRlZ29yeSIsCiAgICAgICJwYXlsb2FkIjogIntcImVuXCI6XCJCaWxscyAmIHV0aWxpdGllc1wiLFwiYXJcIjpcItin2YTZgdmI2KfYqtmK2LEg2YjYp9mE2K7Yr9mF2KfYqlwiLFwiaWNvblwiOlwi4pqhXCIsXCJhY2NlbnRcIjpcIiNFN0EzNkRcIixcImFsaWFzZXNcIjpbXCJlbGVjdHJpY2l0eVwiLFwiaW50ZXJuZXRcIixcIndhdGVyIGJpbGxcIixcItmD2YfYsdio2KfYoVwiLFwi2KfZhtiq2LHZhtiqXCIsXCLYpdmG2KrYsdmG2KpcIixcItmB2KfYqtmI2LHYqVwiXSxcIm5vdGVzXCI6XCJcIixcInJldmlzaW9uXCI6MX0iLAogICAgICAidXBkYXRlZEF0IjogMTc5MzE0MTA1Mzc1NgogICAgfQogIF0KfQ=="
}
