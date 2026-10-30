package com.saldovault.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.Description
import java.io.File

/** Interrupted-backup controls using the existing finite hardware-key protocol. */
class BackupJobsReaderPhase {
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var automation:UiAutomation
    private val runId= requireNotNull(InstrumentationRegistry.getArguments().getString("qaRunId")).also { require(Regex("[a-zA-Z0-9-]{1,40}").matches(it)) }
    private var sequence=0
    private val modes=JSONArray()
    private val setups=JSONArray()
    private fun file(suffix:String)=File(context.filesDir,"qa-f23-reader-$runId-$suffix.json")
    private fun nodes(node:AccessibilityNodeInfo?):List<AccessibilityNodeInfo> = if(node==null)emptyList()else listOf(node)+(0 until node.childCount).flatMap { nodes(node.getChild(it)) }
    private fun root():AccessibilityNodeInfo? { if(Build.VERSION.SDK_INT>=34)automation.clearCache();return automation.rootInActiveWindow }
    private fun content(node:AccessibilityNodeInfo?)=nodes(node).flatMap { listOfNotNull(it.text?.toString(),it.contentDescription?.toString()) }.joinToString("\n")
    private fun waitFor(message:String,condition:()->Boolean) {
        val deadline=SystemClock.uptimeMillis()+45000
        while(SystemClock.uptimeMillis()<deadline) { if(condition())return;SystemClock.sleep(100) }
        file("failure").writeText(JSONObject().put("message",message).put("owner",root()?.packageName).put("content",content(root())).toString(2))
        error(message)
    }
    private fun key(key:Int,control:Boolean=false) {
        val request=JSONObject().put("runId",runId).put("sequence",++sequence).put("key",key).put("control",control)
        File(context.filesDir,"qa03-key-request.json").writeText(request.toString())
        waitFor("Host key acknowledgement missing: $sequence") {
            runCatching { JSONObject(File(context.filesDir,"qa03-key-ack.json").readText()).let { it.getString("runId")==runId&&it.getInt("sequence")==sequence&&it.getInt("key")==key } }.getOrDefault(false)
        }
    }
    private fun focus()=root()?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)?.takeIf { it.refresh()&&it.isAccessibilityFocused }
    private fun named(node:AccessibilityNodeInfo?,label:String)=nodes(node).any { it.text?.toString()==label||it.contentDescription?.toString()==label }
    private fun observe():JSONObject {
        val node=checkNotNull(focus());check(node.packageName?.toString()==context.packageName&&node.isVisibleToUser)
        val bounds=Rect().also(node::getBoundsInScreen)
        return JSONObject().put("content",content(node)).put("state",node.stateDescription).put("enabled",node.isEnabled)
            .put("clickable",node.isClickable).put("bounds",bounds.flattenToString()).put("native",node.toString()).put("sequence",sequence)
    }
    private fun next(previous:Boolean=false):JSONObject {
        val before=focus()
        val event=automation.executeAndWaitForEvent({key(if(previous)KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)}, {
            it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&
                it.source?.let { source->source!=before&&source==focus() }==true
        },45000)
        return try { observe().put("direction",if(previous)"previous"else"next").put("focusEvent",JSONObject().put("type",event.eventType).put("source",event.source.toString()).put("time",event.eventTime)) }
        finally { event.recycle() }
    }
    private fun readerTo(label:String,reset:Boolean=false):JSONArray {
        automation.waitForIdle(300,5000)
        val initial=focus()
        if(initial!=null&&content(initial).trim()==label) {
            val trace=JSONArray().put(observe())
            setups.put(JSONObject().put("label",label).put("alreadyFocused",true).put("trace",trace));file("trace").writeText(setups.toString(2))
            return trace
        }
        val targets=nodes(root()).filter { (it.text?.toString()==label||it.contentDescription?.toString()==label)&&it.isVisibleToUser }
        check(targets.size==1) { "Reader setup target is not uniquely visible before navigation: $label; count=${targets.size}" }
        val targetBounds=Rect().also(targets.single()::getBoundsInScreen)
        val anchored=content(initial).trim() in setOf("Back","رجوع","Records","السجل")
        val disabledAnchor=initial!=null&&!initial.isEnabled
        if((reset||disabledAnchor)&&!anchored) {
            val event=automation.executeAndWaitForEvent({key(KeyEvent.KEYCODE_DPAD_LEFT,true)}, {
                it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&
                    it.source?.let { source->source!=initial&&source==focus() }==true
            },5000)
            event.recycle();automation.waitForIdle(300,5000)
        }
        waitFor("Reader setup focus unavailable") { focus()?.packageName?.toString()==context.packageName }
        val anchorBounds=Rect().also(checkNotNull(focus())::getBoundsInScreen)
        check(!targetBounds.isEmpty&&!anchorBounds.isEmpty)
        val previous=targetBounds.centerY()<anchorBounds.centerY()
        val trace=JSONArray().put(observe())
        setups.put(JSONObject().put("label",label).put("alreadyFocused",false).put("initialReset",reset).put("disabledAnchorReset",disabledAnchor).put("existingAnchor",anchored).put("direction",if(previous)"previous"else"next").put("targetBoundsBeforeNavigation",targetBounds.flattenToString()).put("anchorBounds",anchorBounds.flattenToString()).put("trace",trace));file("trace").writeText(setups.toString(2))
        repeat(60) {
            if(named(focus(),label))return trace
            trace.put(next(previous))
            file("trace").writeText(setups.toString(2))
        }
        error("Reader setup did not reach $label")
    }
    private fun reach(label:String,activate:Boolean=true) {
        var observation=""
        repeat(12) { attempt->
            val current=root();check(current?.packageName?.toString()==context.packageName)
            val matching=nodes(current).filter { it.text?.toString()==label||it.contentDescription?.toString()==label }
            if(matching.size==1) {
                var node=matching.single()
                if(activate)while(!node.isClickable)node=checkNotNull(node.parent)
                val bounds=Rect().also(node::getBoundsInScreen)
                val viewport=Rect().also { checkNotNull(current!!.window).getBoundsInScreen(it) }
                observation="target=$node; bounds=$bounds; viewport=$viewport"
                if(node.isVisibleToUser&&!bounds.isEmpty&&viewport.contains(bounds)) {
                    check(node.isEnabled)
                    if(activate)check(node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                    else check(focus()==node||node.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS))
                    return
                }
            }
            check(attempt<11) { "Native setup control unreachable: $label; matches=${matching.size}; $observation" }
            val scrolls=nodes(current).filter { it.isScrollable&&it.isVisibleToUser }
            check(scrolls.size==1) { "Expected one setup scroll owner for $label; actual=${scrolls.size}" }
            scrolls.single().performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            SystemClock.sleep(250)
        }
    }
    @android.annotation.SuppressLint("RestrictedApi")
    private fun fullStatusLayout(label:String,scenario:ActivityScenario<MainActivity>):JSONObject {
        var result=JSONObject()
        scenario.onActivity { activity->
            fun views(view:android.view.View):List<android.view.View> = listOf(view)+if(view is android.view.ViewGroup)(0 until view.childCount).flatMap { views(view.getChildAt(it)) }else emptyList()
            val owner=views(activity.window.decorView).filterIsInstance<ViewRootForTest>().single()
            val all=owner.semanticsOwner.getAllSemanticsNodes(mergingEnabled=true)
            val target=all.single { it.config.contains(SemanticsProperties.Text)&&it.config[SemanticsProperties.Text].any { text->text.text==label } }
            val scroll=all.single { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
            val rootPosition=owner.semanticsOwner.rootSemanticsNode.positionOnScreen
            val full=androidx.compose.ui.geometry.Rect(target.positionOnScreen.x,target.positionOnScreen.y,target.positionOnScreen.x+target.size.width,target.positionOnScreen.y+target.size.height)
            val clipped=target.boundsInRoot.translate(rootPosition)
            val viewport=scroll.boundsInRoot.translate(rootPosition)
            val valid=target.size.width>0&&target.size.height>0&&clipped.width+0.5f>=target.size.width&&clipped.height+0.5f>=target.size.height&&full.left>=viewport.left-0.5f&&full.top>=viewport.top-0.5f&&full.right<=viewport.right+0.5f&&full.bottom<=viewport.bottom+0.5f
            val focused=all.filter { it.config.contains(SemanticsProperties.Focused)&&it.config[SemanticsProperties.Focused] }.map { it.config.toString() }
            result=JSONObject().put("full",full.toString()).put("clipped",clipped.toString()).put("viewport",viewport.toString()).put("size",target.size.toString()).put("valid",valid).put("signature","$full/$clipped/$viewport").put("nativeViewInputFocus",activity.currentFocus?.toString()).put("composeInputFocus",JSONArray(focused))
        }
        return result
    }
    private fun visibleStatus(label:String,stage:String,language:String,theme:String,action:Boolean,scenario:ActivityScenario<MainActivity>):JSONObject {
        var observation=JSONObject()
        var geometry="";var stableAt=android.os.SystemClock.uptimeMillis()
        val observations=JSONArray()
        setups.put(JSONObject().put("kind","status visibility").put("label",label).put("stage",stage).put("trace",observations))
        automation.waitForIdle(300,5000)
        waitFor("Backup status not fully stable before reader traversal: $label") {
            val current=root();val matches=nodes(current).filter { it.text?.toString()==label||it.contentDescription?.toString()==label }
            if(matches.size!=1)return@waitFor false
            var target=matches.single()
            if(action)while(!target.isClickable)target=target.parent?:return@waitFor false
            val owners=nodes(current).filter { it.isScrollable&&it.isVisibleToUser }
            if(owners.size!=1)return@waitFor false
            val bounds=Rect().also(target::getBoundsInScreen);val viewport=Rect().also(owners.single()::getBoundsInScreen)
            val layout=fullStatusLayout(label,scenario)
            val currentGeometry=bounds.flattenToString()+"/"+viewport.flattenToString()+"/"+layout.getString("signature")
            val now=android.os.SystemClock.uptimeMillis()
            val valid=layout.getBoolean("valid")&&target.isVisibleToUser&&!bounds.isEmpty&&viewport.contains(bounds)&&(!action||(target.isEnabled&&bounds.height()+0.5f>=48*context.resources.displayMetrics.density))
            if(currentGeometry!=geometry||!valid){stableAt=now;geometry=currentGeometry}
            observation=JSONObject().put("target",target.toString()).put("bounds",bounds.flattenToString()).put("viewport",viewport.flattenToString()).put("sequence",sequence).put("valid",valid).put("stableMilliseconds",now-stableAt).put("layout",layout).put("nativeInputFocus",current?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.toString()).put("readerFocus",content(focus()))
            if(observations.length()==0||observations.getJSONObject(observations.length()-1).getJSONObject("layout").getString("signature")!=layout.getString("signature")){observations.put(observation);file("trace").writeText(setups.toString(2))}
            valid&&now-stableAt>=300
        }
        val bitmap=checkNotNull(automation.takeScreenshot())
        try { File(context.filesDir,"qa-f23-reader-$runId-$language-$theme-$stage.png").outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { bitmap.recycle() }
        val after=fullStatusLayout(label,scenario)
        observation.put("layoutAfterCapture",after);observations.put(observation);file("trace").writeText(setups.toString(2))
        check(after.getBoolean("valid")&&after.getString("signature")==observation.getJSONObject("layout").getString("signature")) { "Backup status layout changed during capture: $label" }
        return observation
    }
    @Test fun pendingRestartAndStopUseActualTalkBackKeyboardInFourModes():Unit=runBlocking {
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        automation.serviceInfo=automation.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        check(context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).any { it.id.startsWith("com.google.android.marvin.talkback/") })
        BackupFixturePreimage.capture(Description.createTestDescription(javaClass,"reader-$runId"))
        var before:String?=null
        var scenario:ActivityScenario<MainActivity>?=null
        var currentModel:VaultModel?=null
        var primary:Throwable?=null
        try {
            before=repo.fingerprint();check(before=="7b6a1ecb0ecd956aea204c1cfd580efe848232a301e63cf13f593990c05b38cf")
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                repo.setting("language",language);repo.setting("theme",theme);repo.setting("privacyScreen","false");repo.setting("appLock","false");repo.setting("backupAudio",(theme=="light").toString())
                val ar=language=="ar";fun tr(en:String,arabic:String)=if(ar)arabic else en
                scenario=ActivityScenario.launch(MainActivity::class.java)
                lateinit var model:VaultModel
                scenario.onActivity { model=androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java];currentModel=model;model.reviewBackup(com.saldovault.app.integration.PendingDriveBackup("2026-10-23T10:30:00Z",false,false,"a".repeat(64),"b".repeat(64))) }
                waitFor("Requested mode did not settle") { model.state.value?.let { it.setting("language","en")==language&&it.setting("theme","dark")==theme }==true&&named(root(),tr("More","المزيد")) }
                reach(tr("More","المزيد"))
                waitFor("More setup route did not settle") { root()?.window?.title?.toString()==tr("More","المزيد") }
                reach(tr("Backup & restore","النسخ والاستعادة"))
                waitFor("Backup setup route did not settle") { root()?.window?.title?.toString()==tr("Backup & restore","النسخ والاستعادة") }
                // Accessibility text assignment is setup, not a physical typing acceptance claim.
                reach(tr("Recovery secret · 12+ characters","سر الاستعادة · ١٢ حرفاً أو أكثر"),false)
                waitFor("Secret input missing") { nodes(root()).count { it.isEditable&&it.isPassword }==1 }
                val input=nodes(root()).single { it.isEditable&&it.isPassword }
                check(input.isFocused||input.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
                waitFor("Secret setup did not acquire input focus") { nodes(root()).singleOrNull { it.isEditable&&it.isPassword }?.isFocused==true }
                val arguments=android.os.Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"Synthetic recovery 1234") }
                check(nodes(root()).single { it.isEditable&&it.isPassword }.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,arguments))
                scenario.onActivity { androidx.core.view.WindowCompat.getInsetsController(it.window,it.window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime()) }
                waitFor("Secret setup IME did not fully close") {
                    var visible=false
                    checkNotNull(scenario).onActivity { visible=androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())==true }
                    !visible&&automation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                }
                val restart=tr("Start a new backup","بدء نسخة جديدة")
                val pendingSetup=readerTo(tr("Unfinished backup","نسخة غير مكتملة"),reset=true)
                val pendingTrace=JSONArray().put(observe())
                repeat(4){pendingTrace.put(next())}
                val snapshotAt=displayDateTime(java.time.Instant.parse("2026-10-23T10:30:00Z"),requireNotNull(model.state.value).homeZone(),ar)
                check(pendingTrace.getJSONObject(1).getString("content").trim()==snapshotAt)
                check(pendingTrace.getJSONObject(2).getString("content").trim()==tr("Without original audio","بدون الصوت الأصلي"))
                check(pendingTrace.getJSONObject(3).getString("content").trim()==tr("Resume saves this earlier snapshot.","الاستكمال يحفظ هذه النسخة السابقة."))
                check(named(focus(),tr("Resume backup","استكمال النسخة"))&&focus()!!.isClickable&&focus()!!.isEnabled)
                pendingTrace.put(next());check(named(focus(),restart)&&focus()!!.isClickable&&focus()!!.isEnabled)
                key(KeyEvent.KEYCODE_ENTER)
                val title=tr("Start a new backup?","بدء نسخة جديدة؟")
                waitFor("Restart dialog did not open") { named(root(),title) }
                val dialogSetup=readerTo(title);val dialogTrace=JSONArray().put(observe())
                dialogTrace.put(next())
                check(content(focus()).contains(tr("Your ledger stays unchanged.","دون تغيير سجلك.")))
                val cancel=tr("Cancel","إلغاء");val confirm=tr("Start new backup","بدء نسخة جديدة الآن")
                val seen=mutableSetOf<String>()
                repeat(4) {
                    if(seen.size<2) {
                        dialogTrace.put(next())
                        for(label in listOf(cancel,confirm))if(named(focus(),label)) {
                            val action=checkNotNull(focus());check(action.isClickable&&action.isEnabled)
                            val bounds=Rect().also(action::getBoundsInScreen)
                            check(bounds.height()+0.5f>=48*context.resources.displayMetrics.density)
                            seen.add(label)
                        }
                    }
                }
                check(seen==setOf(cancel,confirm))
                val cancelSetup=JSONArray().put(observe())
                setups.put(JSONObject().put("label",cancel).put("direction","previous").put("source","observed dialog action order").put("trace",cancelSetup));file("trace").writeText(setups.toString(2))
                repeat(4) { if(!named(focus(),cancel)){cancelSetup.put(next(previous=true));file("trace").writeText(setups.toString(2))} }
                check(named(focus(),cancel)&&focus()!!.isClickable&&focus()!!.isEnabled)
                key(KeyEvent.KEYCODE_ENTER)
                waitFor("Restart cancellation did not restore opener focus") { !named(root(),title)&&named(focus(),restart)&&focus()!!.isClickable }
                val returned=observe()
                automation.waitForIdle(300,5000)
                scenario.onActivity { model.startBackup { kotlinx.coroutines.awaitCancellation() } }
                waitFor("Synthetic backup did not start") { model.backupRun.value==BackupRun.RUNNING }
                val runningVisible=visibleStatus(tr("Cancel backup","إلغاء النسخ"),"running",language,theme,true,checkNotNull(scenario))
                val stopSetup=readerTo(tr("Cancel backup","إلغاء النسخ"));check(focus()!!.isClickable&&focus()!!.isEnabled)
                setups.put(JSONObject().put("kind","before Cancel input focus").put("sequence",sequence).put("layout",fullStatusLayout(tr("Cancel backup","إلغاء النسخ"),checkNotNull(scenario))).put("readerFocus",observe()));file("trace").writeText(setups.toString(2))
                val stopEvents=java.util.Collections.synchronizedList(mutableListOf<JSONObject>())
                automation.setOnAccessibilityEventListener { event->
                    if(event.packageName?.toString()==context.packageName) {
                        val source=event.source
                        try {
                            if(event.eventType in setOf(AccessibilityEvent.TYPE_VIEW_SCROLLED,AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED,AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)||(event.eventType==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED&&source?.liveRegion==android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE))
                                stopEvents.add(JSONObject().put("type",event.eventType).put("time",event.eventTime).put("observedAt",SystemClock.uptimeMillis()).put("sequence",sequence).put("scrollY",event.scrollY).put("maxScrollY",event.maxScrollY).put("nativeLiveRegion",source?.liveRegion).put("contentChangeTypes",event.contentChangeTypes).put("eventText",JSONArray(event.text.map { it.toString() })).put("source",source?.toString()).put("content",content(source)))
                        }finally { source?.recycle() }
                    }
                }
                val stopped=tr("Backup stopped.","توقف النسخ.")
                lateinit var stoppedBeforeTraversal:JSONObject
                val stopRequestedAt=SystemClock.uptimeMillis()
                try {
                    key(KeyEvent.KEYCODE_ENTER)
                    waitFor("Backup stop did not finish") { model.backupRun.value==BackupRun.IDLE&&!model.busy.value }
                    waitFor("Stopped acknowledgement missing") { model.backupStopped.value }
                    waitFor("Native polite stopped-status update missing before reader traversal") { synchronized(stopEvents) { stopEvents.any { it.getLong("time")>=stopRequestedAt&&it.optInt("nativeLiveRegion")==android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE&&it.optInt("type")==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED&&it.optString("content").trim()==stopped } } }
                    val status=nodes(root()).single { named(it,stopped)&&content(it).trim()==stopped&&it.liveRegion==android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE }
                    stoppedBeforeTraversal=fullStatusLayout(stopped,checkNotNull(scenario)).put("nativeLiveRegion",status.liveRegion).put("sequence",sequence).put("observedAt",SystemClock.uptimeMillis()).put("scope","Observation only; full pre-traversal viewport visibility is not asserted")
                    val beforeImage=checkNotNull(automation.takeScreenshot())
                    try { File(context.filesDir,"qa-f23-reader-$runId-$language-$theme-stopped-before-reader.png").outputStream().use { check(beforeImage.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { beforeImage.recycle() }
                    stoppedBeforeTraversal.put("layoutAfterPartialCapture",fullStatusLayout(stopped,checkNotNull(scenario)))
                }finally {
                    automation.setOnAccessibilityEventListener(null)
                    val captured=synchronized(stopEvents){JSONArray(stopEvents.toList())}
                    setups.put(JSONObject().put("kind","actual Stop focus and scroll events").put("events",captured));file("trace").writeText(setups.toString(2))
                }
                val acknowledgement=readerTo(stopped);val acknowledgementFocus=observe()
                val stoppedVisible=visibleStatus(stopped,"stopped",language,theme,false,checkNotNull(scenario))
                scenario.recreate()
                waitFor("Recreated backup route did not settle") { root()?.window?.title?.toString()==tr("Backup & restore","النسخ والاستعادة") }
                val recreatedAcknowledgement=readerTo(stopped)
                check(model.backupStopped.value&&named(focus(),stopped))
                modes.put(JSONObject().put("language",language).put("theme",theme).put("fontScale",context.resources.configuration.fontScale)
                    .put("pendingSetup",pendingSetup).put("pendingTrace",pendingTrace).put("dialogSetup",dialogSetup).put("dialogTrace",dialogTrace)
                    .put("cancelSetup",cancelSetup).put("returnedOpener",returned).put("stopSetup",stopSetup).put("acknowledgement",acknowledgement)
                    .put("acknowledgementFocus",acknowledgementFocus).put("recreatedAcknowledgement",recreatedAcknowledgement)
                    .put("runningVisibleBeforeReaderTraversal",runningVisible).put("stoppedObservationBeforeReaderTraversal",stoppedBeforeTraversal).put("stoppedVisibleAfterReaderFocus",stoppedVisible).put("automaticStoppedStatusUpdateVerified",true).put("stopRequestedAt",stopRequestedAt).put("stopEvents",synchronized(stopEvents){JSONArray(stopEvents.toList())})
                    .put("restartCancelRestoredOpenerFocus",true).put("stoppedAcknowledgementRetained",true).put("programmaticInputSetup",true))
                file("result").writeText(modes.toString(2));scenario.close();scenario=null;currentModel=null
            }
        }catch(failure:Throwable) {
            primary=failure
            runCatching {
                file("failure").writeText(JSONObject().put("failure",failure.toString()).put("sequence",sequence).put("owner",root()?.packageName).put("rootContent",content(root())).put("focusContent",content(focus())).toString(2))
                automation.takeScreenshot()?.let { image->try { File(context.filesDir,"qa-f23-reader-$runId-failure.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() } }
            }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }finally {
            try {
                currentModel?.let { model->scenario?.onActivity { model.cancelBackup() };waitFor("Owned backup job still active during cleanup") { model.backupRun.value==BackupRun.IDLE&&!model.busy.value } }
                scenario?.close();BackupFixturePreimage.recoverPending()
                val after=repo.fingerprint();assertEquals(before,after)
                file("guard").writeText(JSONObject().put("before",before).put("after",after).put("walletUnchanged",true).toString(2))
            }catch(cleanup:Throwable) { if(primary==null)throw cleanup else primary.addSuppressed(cleanup) }
        }
    }
}
