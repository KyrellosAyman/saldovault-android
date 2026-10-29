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

/** Backup schedule controls using the existing finite hardware-key protocol. */
class BackupScheduleReaderPhase {
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var automation:UiAutomation
    private val runId= requireNotNull(InstrumentationRegistry.getArguments().getString("qaRunId")).also { require(Regex("[a-zA-Z0-9-]{1,40}").matches(it)) }
    private var sequence=0
    private val modes=JSONArray()
    private val setups=JSONArray()
    private fun file(suffix:String)=File(context.filesDir,"qa-f25-reader-$runId-$suffix.json")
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
            .put("clickable",node.isClickable).put("bounds",bounds.flattenToString()).put("native",node.toString()).put("checkable",node.isCheckable).put("checked",node.isChecked).put("selected",node.isSelected).put("children",JSONArray(nodes(node).map { JSONObject().put("native",it.toString()).put("class",it.className).put("text",it.text).put("description",it.contentDescription).put("checkable",it.isCheckable).put("checked",it.isChecked).put("selected",it.isSelected) })).put("sequence",sequence)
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
        try { File(context.filesDir,"qa-f25-reader-$runId-$language-$theme-$stage.png").outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { bitmap.recycle() }
        val after=fullStatusLayout(label,scenario)
        observation.put("layoutAfterCapture",after);observations.put(observation);file("trace").writeText(setups.toString(2))
        check(after.getBoolean("valid")&&after.getString("signature")==observation.getJSONObject("layout").getString("signature")) { "Backup status layout changed during capture: $label" }
        return observation
    }
    @Test fun scheduleStatusAndCustomIntervalUseActualTalkBackInFourModes():Unit=runBlocking {
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        automation.serviceInfo=automation.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        check(context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).any { it.id.startsWith("com.google.android.marvin.talkback/") })
        BackupFixturePreimage.capture(Description.createTestDescription(javaClass,"reader-$runId"))
        var before:String?=null;var scenario:ActivityScenario<MainActivity>?=null;var primary:Throwable?=null
        try {
            before=repo.fingerprint();check(before=="7b6a1ecb0ecd956aea204c1cfd580efe848232a301e63cf13f593990c05b38cf")
            val generation=java.util.UUID.randomUUID().toString()
            val work=androidx.work.WorkManager.getInstance(context)
            val request=androidx.work.OneTimeWorkRequestBuilder<com.saldovault.app.integration.BackupWorker>().addTag("drive-start:$generation").setInitialDelay(3,java.util.concurrent.TimeUnit.DAYS).build()
            BackupFixturePreimage().ownWork(request.id)
            work.enqueueUniqueWork("drive-backup",androidx.work.ExistingWorkPolicy.REPLACE,request).result.get(10,java.util.concurrent.TimeUnit.SECONDS)
            repo.setting("backupGeneration",generation);repo.setting("backupEnabled","true");repo.setting("backupLastError","")
            val info=checkNotNull(work.getWorkInfoById(request.id).get(10,java.util.concurrent.TimeUnit.SECONDS))
            check(info.state==androidx.work.WorkInfo.State.ENQUEUED&&info.nextScheduleTimeMillis in 1 until Long.MAX_VALUE)
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                repo.setting("language",language);repo.setting("theme",theme);repo.setting("privacyScreen","false");repo.setting("appLock","false")
                val ar=language=="ar";fun tr(en:String,arabic:String)=if(ar)arabic else en
                scenario=ActivityScenario.launch(MainActivity::class.java)
                lateinit var model:VaultModel
                scenario.onActivity { model=androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java] }
                waitFor("Requested mode did not settle") { model.state.value?.let { it.setting("language","en")==language&&it.setting("theme","dark")==theme }==true&&named(root(),tr("More","المزيد")) }
                reach(tr("More","المزيد"));waitFor("More setup route missing") { root()?.window?.title?.toString()==tr("More","المزيد") }
                reach(tr("Backup & restore","النسخ والاستعادة"));waitFor("Backup setup route missing") { root()?.window?.title?.toString()==tr("Backup & restore","النسخ والاستعادة") }
                // Native assignment and route preparation are setup, not keyboard typing acceptance.
                reach(tr("Recovery secret · 12+ characters","سر الاستعادة · ١٢ حرفاً أو أكثر"),false)
                val input=nodes(root()).single { it.isEditable&&it.isPassword }
                check(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,android.os.Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"Synthetic schedule secret 2026") }))
                scenario.onActivity { androidx.core.view.WindowCompat.getInsetsController(it.window,it.window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime()) }
                reach(tr("Automatic backup & options","النسخ التلقائي والخيارات"))
                waitFor("Schedule disclosure did not expand") { named(root(),tr("Hide details","إخفاء التفاصيل")) }
                val nextLabel=tr("Next eligible run: ","أقرب تشغيل متاح: ")+displayDateTime(java.time.Instant.ofEpochMilli(info.nextScheduleTimeMillis),java.time.ZoneId.of("Africa/Cairo"),ar)+" · "+timeZoneLabel(java.time.ZoneId.of("Africa/Cairo"),ar)
                reach(nextLabel,false);val nextTrace=readerTo(nextLabel,reset=true)
                val nextFrame=visibleStatus(nextLabel,"next",language,theme,false,checkNotNull(scenario))
                val notifications=context.getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()
                var notificationTrace=JSONArray()
                if(!notifications) {
                    val denied=tr("Notifications are off. Backup status stays on this page.","التنبيهات متوقفة. تظل حالة النسخ ظاهرة في هذه الصفحة.")
                    reach(denied,false);notificationTrace=readerTo(denied,reset=true);visibleStatus(denied,"notifications",language,theme,false,checkNotNull(scenario))
                }
                val timeLabel=tr("Time · HH:mm · ","الوقت · ساعة:دقيقة · ")+timeZoneLabel(java.time.ZoneId.of("Africa/Cairo"),ar)
                reach(timeLabel,false)
                val timeInput=nodes(root()).single { it.isEditable&&!it.isPassword }
                check(timeInput.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,android.os.Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"25:99") }))
                scenario.onActivity { androidx.core.view.WindowCompat.getInsetsController(it.window,it.window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime()) }
                val custom=tr("Custom interval","فاصل مخصص");val interval=tr("Every N periods","كل عدد من الفترات")
                reach(custom,false);val customTrace=readerTo(custom,reset=true);check(nodes(focus()).any { it.isCheckable&&!it.isChecked })
                visibleStatus(custom,"custom-off",language,theme,true,checkNotNull(scenario))
                key(KeyEvent.KEYCODE_ENTER)
                waitFor("Reader activation did not enable custom interval") { named(root(),interval)&&named(focus(),custom)&&nodes(focus()).any { it.isCheckable&&it.isChecked } }
                val customOn=observe();visibleStatus(custom,"custom-on",language,theme,true,checkNotNull(scenario))
                val intervalTrace=JSONArray().put(observe())
                repeat(4) { if(!named(focus(),interval))intervalTrace.put(next()) }
                check(named(focus(),interval)&&nodes(focus()).any { it.isEditable })
                val intervalFrame=visibleStatus(interval,"interval",language,theme,false,checkNotNull(scenario))
                val backTrace=JSONArray().put(observe())
                repeat(4) { if(!named(focus(),custom))backTrace.put(next(previous=true)) }
                check(named(focus(),custom));key(KeyEvent.KEYCODE_ENTER)
                waitFor("Custom-off did not retain its reader focus and hide interval") { named(focus(),custom)&&nodes(focus()).any { it.isCheckable&&!it.isChecked }&&!named(root(),interval) }
                // Read the existing choice dialog through its actual focused native window.
                repeat(8) { nodes(root()).singleOrNull { it.isScrollable&&it.isVisibleToUser }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);SystemClock.sleep(100) }
                val frequency=tr("Backup frequency","تكرار النسخ")
                reach(frequency,false);val choiceSetup=readerTo(frequency,reset=true);key(KeyEvent.KEYCODE_ENTER)
                waitFor("Frequency dialog missing") { root()?.window?.let { it.isActive&&it.isFocused&&named(root(),tr("Daily","يومي"))&&named(root(),tr("Weekly","أسبوعي"))&&named(root(),tr("Monthly","شهري")) }==true }
                val popup=readerTo(tr("Daily","يومي"));check(nodes(focus()).any { it.isSelected||it.isChecked })
                val options=JSONArray().put(observe());repeat(5) { if(!named(focus(),tr("Monthly","شهري")))options.put(next()) }
                check(named(focus(),tr("Monthly","شهري"))&&focus()!!.isClickable)
                val bounds=Rect().also(checkNotNull(focus())::getBoundsInScreen);val window=Rect().also(checkNotNull(root()?.window)::getBoundsInScreen)
                check(window.contains(bounds)&&bounds.height()+0.5f>=48*context.resources.displayMetrics.density)
                val bitmap=checkNotNull(automation.takeScreenshot());try { File(context.filesDir,"qa-f25-reader-$runId-$language-$theme-popup.png").outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { bitmap.recycle() }
                key(KeyEvent.KEYCODE_ENTER);waitFor("Monthly choice did not dismiss dialog") { root()?.window?.title?.toString()==tr("Backup & restore","النسخ والاستعادة")&&named(root(),tr("Day of month","اليوم من الشهر")) }
                val enable=tr("Enable scheduled backup","تفعيل النسخ المجدول")
                reach(enable,false);val enableTrace=readerTo(enable,reset=true)
                val enableFrame=visibleStatus(enable,"enable",language,theme,true,checkNotNull(scenario))
                key(KeyEvent.KEYCODE_ENTER)
                val validation=tr("Check the backup time, interval and day.","تحقق من وقت النسخ والتكرار واليوم.")
                waitFor("Local validation caption missing") { named(root(),validation)&&!model.busy.value }
                val validationTrace=readerTo(validation)
                check(nodes(root()).any { it.liveRegion==android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE&&named(it,validation) })
                val validationFrame=visibleStatus(validation,"validation",language,theme,false,checkNotNull(scenario))
                // The preflight denies notification permission; no permission state is changed here.
                modes.put(JSONObject().put("language",language).put("theme",theme).put("fontScale",context.resources.configuration.fontScale).put("nextScheduleTimeMillis",info.nextScheduleTimeMillis).put("nextTrace",nextTrace).put("nextFrame",nextFrame).put("notificationsEnabled",notifications).put("notificationTrace",notificationTrace).put("customTrace",customTrace).put("customOn",customOn).put("intervalTrace",intervalTrace).put("intervalFrame",intervalFrame).put("backTrace",backTrace).put("choiceSetup",choiceSetup).put("popupSetup",popup).put("options",options).put("customToggleRetainedFocus",true).put("monthlySelectedWithReader",true).put("programmaticInputSetup",true))
                modes.getJSONObject(modes.length()-1).put("enableTrace",enableTrace).put("enableFrame",enableFrame).put("validationTrace",validationTrace).put("validationFrame",validationFrame).put("localErrorReadWithTalkBack",true)
                file("result").writeText(modes.toString(2));scenario.close();scenario=null
            }
        }catch(failure:Throwable) {
            primary=failure
            runCatching { file("failure").writeText(JSONObject().put("failure",failure.toString()).put("sequence",sequence).put("owner",root()?.packageName).put("rootContent",content(root())).put("focusContent",content(focus())).toString(2));automation.takeScreenshot()?.let { image->try { File(context.filesDir,"qa-f25-reader-$runId-failure.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() } } }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }finally {
            var cleanupFailure:Throwable?=null
            try { BackupFixturePreimage.recoverPending() }catch(failure:Throwable) { cleanupFailure=failure }
            try { scenario?.close() }catch(failure:Throwable) { if(cleanupFailure==null)cleanupFailure=failure else cleanupFailure.addSuppressed(failure) }
            try { val after=repo.fingerprint();assertEquals(before,after);file("guard").writeText(JSONObject().put("before",before).put("after",after).put("walletUnchanged",true).toString(2)) }catch(failure:Throwable) { if(cleanupFailure==null)cleanupFailure=failure else cleanupFailure.addSuppressed(failure) }
            cleanupFailure?.let { if(primary==null)throw it else primary.addSuppressed(it) }
        }
    }
}
