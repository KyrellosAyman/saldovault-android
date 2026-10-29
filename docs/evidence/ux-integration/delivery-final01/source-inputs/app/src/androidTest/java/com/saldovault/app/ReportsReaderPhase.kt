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

/** Changed report/import controls, using the existing host evdev request protocol. */
class ReportsReaderPhase {
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var automation:UiAutomation
    private val runId= requireNotNull(InstrumentationRegistry.getArguments().getString("qaRunId")).also { require(Regex("[a-zA-Z0-9-]{1,40}").matches(it)) }
    private var sequence=0
    private val modes=JSONArray()
    private fun file(suffix:String)=File(context.filesDir,"qa-f20-reader-$runId-$suffix.json")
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
    private fun next():JSONObject {
        val before=focus()
        val event=automation.executeAndWaitForEvent({key(KeyEvent.KEYCODE_DPAD_RIGHT)}, {
            it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&
                it.source?.let { source->source!=before&&source==focus() }==true
        },45000)
        return try { observe().put("focusEvent",JSONObject().put("type",event.eventType).put("source",event.source.toString()).put("time",event.eventTime)) }
        finally { event.recycle() }
    }
    private fun readerTo(label:String):JSONArray {
        // Native focus requests can leave TalkBack's traversal cursor elsewhere; let its first-item shortcut own setup.
        key(KeyEvent.KEYCODE_DPAD_LEFT,true)
        waitFor("Reader setup focus unavailable") { focus()?.packageName?.toString()==context.packageName }
        val trace=JSONArray().put(observe())
        repeat(60) {
            if(named(focus(),label))return trace
            trace.put(next())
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
    private fun providerFile(filename:String) {
        val owner="com.google.android.documentsui"
        waitFor("Native CSV provider missing") { root()?.packageName?.toString()==owner }
        fun click(label:String) {
            val current=checkNotNull(root());check(current.packageName?.toString()==owner)
            var node=nodes(current).single { it.text?.toString()==label||it.contentDescription?.toString()==label }
            while(!node.isClickable)node=checkNotNull(node.parent)
            check(node.isEnabled&&node.isVisibleToUser&&node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        }
        // This owned provider already uses Downloads; wait for its asynchronous directory contents.
        waitFor("Owned CSV input missing") { named(root(),filename) };click(filename)
    }
    @Test fun changedControlsUseActualTalkBackKeyboardInFourModes():Unit=runBlocking {
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        automation.serviceInfo=automation.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        check(context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).any { it.id.startsWith("com.google.android.marvin.talkback/") })
        BackupFixturePreimage.capture(Description.createTestDescription(javaClass,"reader-$runId"))
        var before:String?=null
        var scenario:ActivityScenario<MainActivity>?=null
        var primary:Throwable?=null
        try {
            before=repo.fingerprint()
            val state=repo.snapshot()
            check(state.userAccounts().map { it.id }.toSet()==setOf("survey-egp","survey-eur")&&state.entries.size==3)
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                repo.setting("language",language);repo.setting("theme",theme);repo.setting("privacyScreen","false");repo.setting("appLock","false")
                val ar=language=="ar";fun tr(en:String,arabic:String)=if(ar)arabic else en
                scenario=ActivityScenario.launch(MainActivity::class.java)
                lateinit var model:VaultModel
                scenario.onActivity { model=androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java] }
                waitFor("Requested mode did not settle") { model.state.value?.let { it.setting("language","en")==language&&it.setting("theme","dark")==theme }==true&&named(root(),tr("More","المزيد")) }
                reach(tr("More","المزيد"))
                waitFor("More setup route did not settle") { root()?.window?.title?.toString()==tr("More","المزيد") }
                reach(tr("Backup & restore","النسخ والاستعادة"))
                waitFor("Backup setup route did not settle") { root()?.window?.title?.toString()==tr("Backup & restore","النسخ والاستعادة") }
                reach(tr("Import & export","الاستيراد والتصدير"))
                val importSetup=readerTo(tr("Import transaction CSV · preview first","استيراد CSV للمعاملات · معاينة أولاً"))
                val csvTrace=JSONArray();csvTrace.put(next())
                check(named(focus(),tr("CSV format","تنسيق CSV"))&&focus()?.stateDescription?.toString()==tr("Collapsed","مطوية"))
                val bounds=Rect().also(checkNotNull(focus())::getBoundsInScreen)
                check(bounds.height()+1>=48*context.resources.displayMetrics.density)
                key(KeyEvent.KEYCODE_ENTER)
                waitFor("Disclosure did not expand by keyboard") { named(focus(),tr("Hide CSV format","إخفاء تنسيق CSV"))&&focus()?.stateDescription?.toString()==tr("Expanded","موسعة") }
                csvTrace.put(observe());csvTrace.put(next());check(content(focus()).contains("UTF-8"))
                key(KeyEvent.KEYCODE_DPAD_LEFT)
                waitFor("Disclosure keyboard focus lost") { named(focus(),tr("Hide CSV format","إخفاء تنسيق CSV")) }
                key(KeyEvent.KEYCODE_ENTER)
                waitFor("Disclosure did not collapse") { focus()?.stateDescription?.toString()==tr("Collapsed","مطوية") }
                csvTrace.put(observe())
                key(KeyEvent.KEYCODE_DPAD_LEFT)
                waitFor("Import opener did not receive reader focus") { named(focus(),tr("Import transaction CSV · preview first","استيراد CSV للمعاملات · معاينة أولاً")) }
                key(KeyEvent.KEYCODE_ENTER);providerFile("UX-F20-valid.csv")
                val review=tr("Review CSV import","مراجعة استيراد CSV")
                waitFor("CSV preview did not open with its native title") { named(root(),review)&&root()?.window?.title?.toString()==review }
                val previewSetup=readerTo(review)
                val previewTrace=JSONArray().put(observe())
                previewTrace.put(next());check(content(focus()).contains(tr("3 valid rows","3 صفوف صالحة")))
                previewTrace.put(next());check(content(focus()).contains("Scope lunch"))
                previewTrace.put(next());check(named(focus(),tr("Account: Daily bank · البنك","الحساب: Daily bank · البنك")))
                previewTrace.put(next());check(named(focus(),tr("Category: Food & dining","الفئة: الطعام والمطاعم")))
                var cancelReached=false
                for(step in 0 until 24) {
                    check(named(root(),review)) { "Reader left CSV dialog before cancellation" }
                    previewTrace.put(next())
                    if(named(focus(),tr("Cancel","إلغاء"))&&focus()?.isClickable==true) { cancelReached=true;break }
                }
                check(cancelReached);key(KeyEvent.KEYCODE_ENTER)
                waitFor("CSV cancellation did not restore opener focus") { !named(root(),review)&&named(focus(),tr("Import transaction CSV · preview first","استيراد CSV للمعاملات · معاينة أولاً")) }
                scenario.close();scenario=null
                scenario=ActivityScenario.launch(MainActivity::class.java)
                waitFor("Statistics navigation missing") { named(root(),tr("Statistics","الإحصائيات")) }
                reach(tr("Statistics","الإحصائيات"))
                val reportSetup=readerTo(tr("Account: All accounts","الحساب: كل الحسابات"))
                val reportTrace=JSONArray().put(observe())
                for(label in listOf(tr("Category: All categories","الفئة: كل الفئات"),tr("Tag: All tags","الوسم: كل الوسوم"),tr("Records: 3","السجلات: 3"),tr("Print / save report as PDF","طباعة / حفظ التقرير PDF"))) {
                    reportTrace.put(next());check(named(focus(),label)) { "Expected next reader content: $label; actual=${content(focus())}" }
                }
                key(KeyEvent.KEYCODE_ENTER)
                waitFor("Keyboard did not open native print") { root()?.packageName?.toString()=="com.android.printspooler" }
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                waitFor("Print cancellation did not restore opener focus") { root()?.packageName?.toString()==context.packageName&&named(focus(),tr("Print / save report as PDF","طباعة / حفظ التقرير PDF")) }
                modes.put(JSONObject().put("language",language).put("theme",theme).put("fontScale",context.resources.configuration.fontScale).put("importSetup",importSetup).put("previewSetup",previewSetup).put("reportSetup",reportSetup).put("csvTrace",csvTrace).put("previewTrace",previewTrace).put("csvPreviewReadAndCancelled",true).put("csvCancelRestoredOpenerFocus",true).put("reportTrace",reportTrace).put("nativePrintOpenedAndCancelled",true).put("printCancelRestoredOpenerFocus",true))
                file("result").writeText(modes.toString(2));scenario.close();scenario=null
            }
        }catch(failure:Throwable) {
            primary=failure
            runCatching {
                file("failure").writeText(JSONObject().put("failure",failure.toString()).put("sequence",sequence).put("owner",root()?.packageName).put("rootContent",content(root())).put("focusContent",content(focus())).toString(2))
                automation.takeScreenshot()?.let { image->
                    try { File(context.filesDir,"qa-f20-reader-$runId-failure.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }
                    finally { image.recycle() }
                }
            }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }
        finally {
            try {
                BackupFixturePreimage.recoverPending()
                val after=repo.fingerprint();assertEquals(before,after)
                file("guard").writeText(JSONObject().put("before",before).put("after",after).put("walletUnchanged",true).toString(2))
                scenario?.close()
            }catch(cleanup:Throwable) { if(primary==null)throw cleanup else primary.addSuppressed(cleanup) }
        }
    }
}
