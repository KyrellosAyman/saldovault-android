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

/** Local backup controls, using the existing host evdev request protocol. */
class BackupReaderPhase {
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var automation:UiAutomation
    private val runId= requireNotNull(InstrumentationRegistry.getArguments().getString("qaRunId")).also { require(Regex("[a-zA-Z0-9-]{1,40}").matches(it)) }
    private var sequence=0
    private val modes=JSONArray()
    private fun file(suffix:String)=File(context.filesDir,"qa-f21-reader-$runId-$suffix.json")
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
    @Test fun changedControlsUseActualTalkBackKeyboardInFourModes():Unit=runBlocking {
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        automation.serviceInfo=automation.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        check(context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).any { it.id.startsWith("com.google.android.marvin.talkback/") })
        BackupFixturePreimage.capture(Description.createTestDescription(javaClass,"reader-$runId"))
        var before:String?=null
        var scenario:ActivityScenario<MainActivity>?=null
        var primary:Throwable?=null
        try {
            before=repo.fingerprint();check(before=="7b6a1ecb0ecd956aea204c1cfd580efe848232a301e63cf13f593990c05b38cf")
            val state=repo.snapshot()
            check(state.userAccounts().map { it.id }.toSet()==setOf("survey-egp","survey-eur","qa06-bank-f20-csv42")&&state.entries.size==10)
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                repo.setting("language",language);repo.setting("theme",theme);repo.setting("privacyScreen","false");repo.setting("appLock","false");repo.setting("backupAudio",(theme=="light").toString())
                val ar=language=="ar";fun tr(en:String,arabic:String)=if(ar)arabic else en
                scenario=ActivityScenario.launch(MainActivity::class.java)
                lateinit var model:VaultModel
                scenario.onActivity { model=androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java] }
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
                val arguments=android.os.Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,com.saldovault.core.BackupRecoveryKey.generate()) }
                check(nodes(root()).single { it.isEditable&&it.isPassword }.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,arguments))
                scenario.onActivity { androidx.core.view.WindowCompat.getInsetsController(it.window,it.window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime()) }
                waitFor("Secret setup IME did not fully close") {
                    var visible=false
                    checkNotNull(scenario).onActivity { visible=androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())==true }
                    !visible&&automation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                }
                val export=tr("Export encrypted local backup","تصدير نسخة محلية مشفرة")
                val restore=tr("Restore local copy · replaces records","استعادة نسخة محلية · تستبدل البيانات")
                val exportSetup=readerTo(export)
                val prior=context.cacheDir.listFiles().orEmpty().map { it.name }.toSet()
                key(KeyEvent.KEYCODE_ENTER)
                waitFor("Keyboard did not open native archive save") { root()?.packageName?.toString()=="com.google.android.documentsui" }
                val archive=context.cacheDir.listFiles().orEmpty().single { it.name !in prior&&it.name.startsWith("portable-")&&it.extension=="svbackup" }
                val archiveBytes=archive.length();val archiveAt=archive.lastModified()
                check(archiveBytes>0&&archiveAt>0)
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                waitFor("Save cancellation did not restore opener focus") { root()?.packageName?.toString()==context.packageName&&named(focus(),export) }
                val summarySetup=readerTo(tr("On this phone","على هذا الهاتف"))
                val summary=JSONArray().put(next())
                check(content(focus()).contains(tr("Records, icons, transcripts and settings.","المعاملات والأيقونات والنصوص والإعدادات.")))
                check(content(focus()).contains(if(theme=="light")tr("Original audio will be included","سيتضمن النسخ التالي الصوت الأصلي")else tr("will not include original audio","لن يتضمن النسخ التالي الصوت الأصلي")))
                summary.put(next());check(content(focus()).startsWith(tr("Last prepared:","آخر تجهيز:")))
                val metadata=content(focus()).replace('٠','0').replace('١','1').replace('٢','2').replace('٣','3').replace('٤','4').replace('٥','5').replace('٦','6').replace('٧','7').replace('٨','8').replace('٩','9').replace(",","").replace("٬","")
                check(Regex("(?<![0-9])$archiveBytes(?![0-9])").containsMatchIn(metadata)&&metadata.contains("2026"))
                summary.put(next());check(named(focus(),export))
                summary.put(next());check(named(focus(),restore))
                key(KeyEvent.KEYCODE_ENTER)
                val title=tr("Replace local records?","استبدال البيانات المحلية؟")
                waitFor("Replacement native title missing") { named(root(),title)&&root()?.window?.title?.toString()==title }
                val dialogSetup=readerTo(title);val dialog=JSONArray().put(observe())
                dialog.put(next());check(content(focus()).contains(tr("Choosing a file starts restore","اختيار الملف يبدأ الاستعادة")))
                val cancel=tr("Cancel","إلغاء");val choose=tr("Choose backup","اختيار النسخة")
                val seen=mutableSetOf<String>()
                repeat(4) {
                    if(seen.size<2) {
                        dialog.put(next())
                        for(label in listOf(cancel,choose))if(named(focus(),label)) { check(focus()!!.isClickable&&focus()!!.isEnabled);seen.add(label) }
                    }
                }
                check(seen==setOf(cancel,choose))
                val cancelSetup=readerTo(cancel);key(KeyEvent.KEYCODE_ENTER)
                waitFor("Dialog cancellation did not restore opener focus") { !named(root(),title)&&named(focus(),restore) }
                val reopenSetup=readerTo(restore)
                key(KeyEvent.KEYCODE_ENTER)
                waitFor("Replacement dialog did not reopen") { named(root(),title)&&root()?.window?.title?.toString()==title }
                val chooseSetup=readerTo(choose);key(KeyEvent.KEYCODE_ENTER)
                waitFor("Keyboard did not open native archive restore") { root()?.packageName?.toString()=="com.google.android.documentsui" }
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                waitFor("Restore picker cancellation did not restore opener focus") { root()?.packageName?.toString()==context.packageName&&named(focus(),restore) }
                modes.put(JSONObject().put("language",language).put("theme",theme).put("fontScale",context.resources.configuration.fontScale)
                    .put("exportSetup",exportSetup).put("summarySetup",summarySetup).put("summaryTrace",summary).put("dialogSetup",dialogSetup).put("dialogTrace",dialog)
                    .put("cancelSetup",cancelSetup).put("reopenSetup",reopenSetup).put("chooseSetup",chooseSetup).put("archiveBytes",archiveBytes).put("archivePreparedAt",archiveAt)
                    .put("programmaticInputSetup",true).put("inputFocusAndImeClearanceVerified",true)
                    .put("saveCancelRestoredOpenerFocus",true).put("dialogCancelRestoredOpenerFocus",true).put("restoreCancelRestoredOpenerFocus",true))
                file("result").writeText(modes.toString(2));scenario.close();scenario=null
            }
        }catch(failure:Throwable) {
            primary=failure
            runCatching {
                file("failure").writeText(JSONObject().put("failure",failure.toString()).put("sequence",sequence).put("owner",root()?.packageName).put("rootContent",content(root())).put("focusContent",content(focus())).toString(2))
                automation.takeScreenshot()?.let { image->
                    try { File(context.filesDir,"qa-f21-reader-$runId-failure.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }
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
