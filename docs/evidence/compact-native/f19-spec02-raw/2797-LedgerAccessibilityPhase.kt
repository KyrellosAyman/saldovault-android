package com.saldovault.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.Instant

/** Explicit synthetic-emulator phase; host evdev keys go through the real TalkBack filter. */
class LedgerAccessibilityPhase {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var automation:UiAutomation
    private lateinit var folder:File
    private val runId=requireNotNull(InstrumentationRegistry.getArguments().getString("qaRunId"))
    private var sequence=0
    private val events=JSONArray()
    private fun find(node:AccessibilityNodeInfo?,predicate:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo? {
        if(node==null)return null
        if(predicate(node))return node
        for(i in 0 until node.childCount)find(node.getChild(i),predicate)?.let { return it }
        return null
    }
    private fun named(node:AccessibilityNodeInfo?,name:String)=find(node){it.text?.toString()==name||it.contentDescription?.toString()==name}!=null
    private fun focus()=automation.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
    private fun click(name:String):Boolean {
        var node=find(automation.rootInActiveWindow){it.text?.toString()==name||it.contentDescription?.toString()==name}
        while(node!=null&&!node.isClickable)node=node.parent
        return node?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true
    }
    private fun waitFor(message:String,condition:()->Boolean) {
        val end=SystemClock.uptimeMillis()+15000
        while(SystemClock.uptimeMillis()<end){if(condition())return;SystemClock.sleep(100)}
        val tree=StringBuilder("$message\nfocus=${focus()}\n")
        fun record(node:AccessibilityNodeInfo?) {
            if(node==null)return
            tree.append(node.toString()).append('\n')
            for(i in 0 until node.childCount)record(node.getChild(i))
        }
        record(automation.rootInActiveWindow)
        File(folder,"failure.txt").writeText(tree.toString())
        fail(message)
    }
    private fun alt(code:Int) {
        val request=JSONObject().put("runId",runId).put("sequence",++sequence).put("key",code)
        File(context.filesDir,"qa03-key-request.json").writeText(request.toString())
        waitFor("Host key acknowledgement $sequence missing") {
            runCatching { val ack=JSONObject(File(context.filesDir,"qa03-key-ack.json").readText());ack.getString("runId")==runId&&ack.getInt("sequence")==sequence&&ack.getInt("key")==code }.getOrDefault(false)
        }
    }
    private fun traverseTo(name:String) {
        var moves=0
        while(!named(focus(),name)&&moves++<40) {
            val previous=focus()
            automation.executeAndWaitForEvent({alt(22)}, {
                it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&it.source?.let { node->node!=previous&&node==focus() }==true
            },5000)
            val current=focus();assertNotEquals(previous,current)
            events.put(JSONObject().put("target",name).put("text",current?.text).put("description",current?.contentDescription).put("class",current?.className).put("moved",true))
            File(folder,"focus.json").writeText(events.toString(2))
        }
        assertTrue("TalkBack could not reach $name",named(focus(),name))
        assertTrue("Named action must be clickable",focus()!!.isClickable)
    }
    private fun initialFocus(name:String) {
        waitFor("Missing initial focus $name") {
            val node=find(automation.rootInActiveWindow){it.text?.toString()==name}
            node!=null&&(focus()==node||node.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)&&focus()==node)
        }
    }
    private fun back() {
        fun sendBack() { android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input keyevent 4")).use { it.readBytes() } }
        val keyboard=automation.windows.any { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        File(folder,"back-$sequence.json").writeText(JSONObject().put("keyboardVisible",keyboard).put("focus",focus()?.toString()).toString(2))
        if(keyboard) {
            sendBack()
            waitFor("Keyboard did not close before dialog Back") { automation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD } }
        }
        sendBack()
    }
    @Test fun talkBackKeyboardTraversesDisclosureAndReversalInFourModes() {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        require(Regex("[a-zA-Z0-9-]{1,40}").matches(runId))
        folder=File(context.filesDir,"qa-ledger-a11y/$runId");check(folder.mkdirs())
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        automation.serviceInfo=automation.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        waitFor("TalkBack must be enabled") { context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).any { it.id.startsWith("com.google.android.marvin.talkback/") } }
        runBlocking {
            check(repo.snapshot().userAccounts().all { it.id.startsWith("lifecycle-") })
            repo.setting("appLock","false");repo.setting("privacyScreen","false")
            repo.postPayment("lifecycle-cash","food",123,EntryKind.EXPENSE,"Lifecycle accessibility",Instant.now(),"lifecycle-accessibility")
        }
        val scenario=ActivityScenario.launch(MainActivity::class.java)
        try {
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                val ar=language=="ar"
                fun text(en:String,arabic:String)=if(ar)arabic else en
                runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
                waitFor("Appearance not loaded") { var ready=false;scenario.onActivity { val s=ViewModelProvider(it)[VaultModel::class.java].state.value;ready=s?.setting("language","en")==language&&s.setting("theme","dark")==theme };ready }
                val before=runBlocking { repo.fingerprint() }
                waitFor("Add entry missing") { click(text("Add entry","إضافة معاملة")) }
                initialFocus(text("Add transaction","إضافة معاملة"))
                traverseTo(text("More details","تفاصيل إضافية"));alt(66)
                waitFor("Disclosure did not expand") { named(focus(),text("Fewer details","تفاصيل أقل")) }
                alt(66);waitFor("Disclosure did not collapse") { named(focus(),text("More details","تفاصيل إضافية")) }
                back();waitFor("Entry did not close") { find(automation.rootInActiveWindow){it.contentDescription?.toString()==text("Add entry","إضافة معاملة")}!=null }
                // Set only the search prerequisite; navigation/activation below uses real TalkBack keys.
                val search=find(automation.rootInActiveWindow){it.isEditable};assertNotNull(search)
                search!!.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,android.os.Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"Lifecycle accessibility") })
                waitFor("Record target missing") {
                    var row=find(automation.rootInActiveWindow){!it.isEditable&&it.text?.contains("Lifecycle accessibility")==true}
                    while(row!=null&&!row.isClickable)row=row.parent
                    if(row!=null){row.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);row.performAction(AccessibilityNodeInfo.ACTION_CLICK)}else {
                        find(automation.rootInActiveWindow){it.isScrollable}?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);false
                    }
                }
                initialFocus(text("Transaction details","تفاصيل المعاملة"))
                traverseTo(text("Reverse record","عكس القيد"));alt(66)
                waitFor("Reversal confirmation missing") { find(automation.rootInActiveWindow){it.text?.toString()==text("Reverse this record?","عكس هذا القيد؟")}!=null }
                traverseTo(text("Confirm reversal","تأكيد عكس القيد"))
                val image=automation.takeScreenshot();assertNotNull(image)
                try { File(folder,"$language-$theme.png").outputStream().use { check(image!!.compress(Bitmap.CompressFormat.PNG,100,it)) } }finally { image?.recycle() }
                back();waitFor("Reversal dismissal did not restore focus") { named(focus(),text("Reverse record","عكس القيد")) }
                back()
                assertEquals("Accessibility navigation changed money",before,runBlocking { repo.fingerprint() })
                File(folder,"$language-$theme.json").writeText(JSONObject().put("language",language).put("theme",theme).put("fontScale",context.resources.configuration.fontScale).put("keys",sequence).put("unchangedWallet",true).put("focusReturned",true).toString(2))
            }
        }finally { scenario.close() }
    }
}
