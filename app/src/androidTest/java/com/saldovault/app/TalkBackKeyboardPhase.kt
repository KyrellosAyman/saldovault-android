package com.saldovault.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.withTransaction
import com.saldovault.app.data.fingerprint
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Explicit emulator phase with installed TalkBack enabled; no Compose automation suppresses it. */
@RunWith(AndroidJUnit4::class)
class TalkBackKeyboardPhase {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var automation:UiAutomation
    private val runId=InstrumentationRegistry.getArguments().getString("qaRunId")?:java.util.UUID.randomUUID().toString()
    private var keySequence=0
    private fun waitFor(message:String,condition:()->Boolean) {
        val deadline=SystemClock.uptimeMillis()+30000
        while(SystemClock.uptimeMillis()<deadline){if(condition())return;SystemClock.sleep(100)}
        val nodes=org.json.JSONArray()
        fun record(node:AccessibilityNodeInfo?) {
            if(node==null)return
            nodes.put(org.json.JSONObject().put("package",node.packageName).put("text",node.text).put("description",node.contentDescription).put("clickable",node.isClickable).put("checkable",node.isCheckable).put("heading",node.isHeading).put("role",node.className).put("inputFocused",node.isFocused).put("accessibilityFocused",node.isAccessibilityFocused))
            for(i in 0 until node.childCount)record(node.getChild(i))
        }
        record(automation.rootInActiveWindow)
        java.io.File(context.filesDir,"qa03-$runId-failure.json").writeText(nodes.toString(2))
        fail("$message; active package=${automation.rootInActiveWindow?.packageName}")
    }
    private fun find(node:AccessibilityNodeInfo?,predicate:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo? {
        if(node==null||!node.refresh())return null
        if(predicate(node))return node
        for(i in 0 until node.childCount)find(node.getChild(i),predicate)?.let { return it }
        return null
    }
    private fun focus()=automation.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)?.takeIf { it.refresh()&&it.isAccessibilityFocused }
    private fun namedSwitch(node:AccessibilityNodeInfo?,label:String)=node?.let { it.isCheckable&&find(it){child->child.text?.contains(label)==true}!=null }==true
    private fun alt(key:Int) {
        val sequence=++keySequence
        val request=org.json.JSONObject().put("runId",runId).put("sequence",sequence).put("key",key)
        java.io.File(context.filesDir,"qa03-key-request.json").writeText(request.toString())
        // Android's UiAutomation key injection bypasses TalkBack's input filter; the host uses evdev.
        waitFor("Host keyboard acknowledgement missing: $sequence") {
            runCatching {
                val ack=org.json.JSONObject(java.io.File(context.filesDir,"qa03-key-ack.json").readText())
                ack.getString("runId")==runId&&ack.getInt("sequence")==sequence&&ack.getInt("key")==key
            }.getOrDefault(false)
        }
    }
    private fun dismissSuiteNotificationPrompt() {
        waitFor("Accessibility window unavailable") { automation.rootInActiveWindow!=null }
        val root=automation.rootInActiveWindow
        if(find(root){it.viewIdResourceName?.endsWith("/permission_message")==true}?.text?.contains("Android Accessibility Suite")==true) {
            val deny=find(root){it.viewIdResourceName?.endsWith("/permission_deny_button")==true||it.viewIdResourceName?.endsWith("/permission_deny_and_dont_ask_again_button")==true}
            assertNotNull("Accessibility Suite notification refusal unavailable",deny)
            assertTrue(deny!!.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            waitFor("Accessibility Suite notification prompt remained") { find(automation.rootInActiveWindow){it.viewIdResourceName?.endsWith("/permission_message")==true}?.text?.contains("Android Accessibility Suite")!=true }
        }
    }
    @Test fun talkBackKeyboardOpensAccountRenameAndCancelsInFourModes() {
        assertTrue(Build.HARDWARE in listOf("ranchu","goldfish"))
        assertTrue(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val manager=context.getSystemService(AccessibilityManager::class.java)
        waitFor("Enable installed TalkBack") { manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).any { it.id.startsWith("com.google.android.marvin.talkback/") } }
        dismissSuiteNotificationPrompt()
        val before=runBlocking { repo.snapshot() }
        check(before.userAccounts().map { it.id }.toSet()==setOf("accounts-bank","accounts-euro","accounts-card"))
        val original=runBlocking { repo.fingerprint() }
        val appearance=before.documents.filter { it.id in listOf("setting:language","setting:theme") }
        val scenario=ActivityScenario.launch(MainActivity::class.java)
        val results=org.json.JSONArray()
        fun named(node:AccessibilityNodeInfo?,label:String)=find(node){it.text?.toString()==label||it.contentDescription?.toString()==label}!=null
        fun action(label:String):AccessibilityNodeInfo {
            waitFor("Missing accessible action: $label") { find(automation.rootInActiveWindow){it.isClickable&&named(it,label)}!=null }
            return requireNotNull(find(automation.rootInActiveWindow){it.isClickable&&named(it,label)})
        }
        fun click(label:String) {
            var attempts=0
            while(focus()?.let { it.isClickable&&named(it,label) }!=true&&attempts++<60) {
                val previous=focus()
                automation.executeAndWaitForEvent({alt(KeyEvent.KEYCODE_DPAD_RIGHT)}, {
                    it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&it.source?.let { source->source!=previous&&source==focus() }==true
                },5000)
            }
            assertTrue("Keyboard did not reach $label",focus()?.let { it.isClickable&&named(it,label) }==true)
            alt(KeyEvent.KEYCODE_ENTER)
        }
        try {
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
                waitFor("Requested account language/theme not observed") {
                    var ready=false
                    scenario.onActivity { val state=androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java].state.value;ready=state?.setting("language","en")==language&&state.setting("theme","dark")==theme }
                    ready
                }
                val ar=language=="ar"
                if(find(automation.rootInActiveWindow){it.isSelected&&named(it,if(ar)"الحسابات"else"Accounts")}==null) {
                    assertTrue(action(if(ar)"الحسابات"else"Accounts").performAction(AccessibilityNodeInfo.ACTION_CLICK))
                }
                waitFor("Accounts tab not selected") { find(automation.rootInActiveWindow){it.isSelected&&named(it,if(ar)"الحسابات"else"Accounts")}!=null }
                repeat(8) {
                    val scroll=find(automation.rootInActiveWindow){it.isScrollable}
                    if(scroll?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)==true)android.os.SystemClock.sleep(300)
                }
                waitFor("Initial Accounts heading focus") {
                    val heading=find(automation.rootInActiveWindow){!it.isClickable&&it.text?.toString()==if(ar)"الحسابات"else"Accounts"}
                    heading!=null&&(focus()==heading||heading.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)&&focus()==heading)
                }
                click("Daily bank · البنك")
                waitFor("Payment methods heading missing") { find(automation.rootInActiveWindow){it.isHeading&&named(it,if(ar)"طرق الدفع"else"Payment methods")}!=null }
                val rename=if(ar)"تغيير اسم الحساب"else"Rename account"
                click(rename)
                waitFor("Keyboard did not open focused rename editor") { find(automation.rootInActiveWindow){it.isEditable&&it.text?.toString()=="Daily bank · البنك"}!=null }
                var fieldAttempts=0
                while(focus()?.isEditable!=true&&fieldAttempts++<12)alt(KeyEvent.KEYCODE_DPAD_RIGHT)
                assertTrue("Keyboard did not reach the name field",focus()?.isEditable==true)
                val trace=org.json.JSONArray();val cancel=if(ar)"إلغاء"else"Cancel"
                var attempts=0
                while(!named(focus(),cancel)&&attempts++<12) {
                    val previous=focus()
                    automation.executeAndWaitForEvent({alt(KeyEvent.KEYCODE_DPAD_RIGHT)}, {
                        it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&it.source?.let { source->source!=previous&&source==focus() }==true
                    },5000)
                    val current=requireNotNull(focus())
                    trace.put(org.json.JSONObject().put("text",current.text).put("description",current.contentDescription).put("role",current.className).put("enabled",current.isEnabled).put("movedFromPrevious",current!=previous))
                }
                assertTrue("TalkBack keyboard did not reach localized Cancel",named(focus(),cancel))
                assertTrue(focus()!!.isClickable&&focus()!!.isEnabled)
                alt(KeyEvent.KEYCODE_ENTER)
                waitFor("Cancel did not dismiss rename") { find(automation.rootInActiveWindow){it.isEditable}==null }
                waitFor("TalkBack focus did not return to Rename") { named(focus(),rename) }
                click(if(ar)"تم"else"Done")
                waitFor("Details did not close") { find(automation.rootInActiveWindow){it.isSelected&&named(it,if(ar)"الحسابات"else"Accounts")}!=null }
                results.put(org.json.JSONObject().put("language",language).put("theme",theme).put("keyboardOpenedRenameAndCancelled",true).put("focusMoves",attempts).put("focusTrace",trace))
                java.io.File(context.filesDir,"qa03-$runId-result.json").writeText(results.toString(2))
            }
        }finally {
            runBlocking { repo.db.withTransaction {
                appearance.forEach { repo.dao.document(it) }
                assertEquals("TalkBack account journey changed wallet",original,repo.fingerprint())
            } }
            scenario.close()
        }
    }
    @Test fun talkBackKeyboardFindsAndActivatesNamedSwitchInFourModes() {
        assertTrue("Dedicated emulator only",Build.HARDWARE in listOf("ranchu","goldfish"))
        assertTrue("Debug QA only",context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val manager=context.getSystemService(AccessibilityManager::class.java)
        waitFor("Enable installed TalkBack before this explicit phase") {
            manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).any { it.id.startsWith("com.google.android.marvin.talkback/") }
        }
        dismissSuiteNotificationPrompt()
        runBlocking { repo.seed();repo.setting("language","en");repo.setting("theme","dark");repo.setting("appLock","false");repo.setting("privacyScreen","false") }
        val scenario=ActivityScenario.launch(MainActivity::class.java)
        val results=org.json.JSONArray()
        try {
            waitFor("Settings action unavailable") {
                var node=find(automation.rootInActiveWindow){it.contentDescription?.toString()=="Settings"}
                while(node!=null&&!node.isClickable)node=node.parent
                node?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true
            }
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
                waitFor("Requested language/theme not observed") {
                    var ready=false
                    scenario.onActivity { val s=androidx.lifecycle.ViewModelProvider(it)[VaultModel::class.java].state.value;ready=s?.setting("language","en")==language&&s.setting("theme","dark")==theme }
                    ready
                }
                val label=if(language=="ar")"إخفاء لقطات الشاشة"else"Hide screenshots"
                waitFor("Localized settings switch unavailable: $language/$theme") { find(automation.rootInActiveWindow){namedSwitch(it,label)}!=null }
                val back=if(language=="ar")"رجوع"else"Back"
                waitFor("Initial accessibility focus unavailable") {
                    var start=find(automation.rootInActiveWindow){it.contentDescription?.toString()==back}
                    while(start!=null&&!start.isClickable)start=start.parent
                    start?.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)==true&&focus()==start
                }
                var attempts=0
                val focusTrace=org.json.JSONArray()
                while((attempts==0||!namedSwitch(focus(),label))&&attempts++<40){
                    val previous=focus()
                    try {
                        automation.executeAndWaitForEvent({alt(KeyEvent.KEYCODE_DPAD_RIGHT)}, {
                            it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&
                                it.source?.let { source->source!=previous&&source==focus() }==true
                        },3000)
                    }catch(e:java.util.concurrent.TimeoutException) {
                        val nodes=org.json.JSONArray()
                        fun record(node:AccessibilityNodeInfo?) {
                            if(node==null)return
                            nodes.put(org.json.JSONObject().put("node",node.toString()))
                            for(i in 0 until node.childCount)record(node.getChild(i))
                        }
                        record(automation.rootInActiveWindow)
                        java.io.File(context.filesDir,"qa03-$runId-focus-timeout.json").writeText(org.json.JSONObject()
                            .put("capturedAt",System.currentTimeMillis()).put("language",language).put("theme",theme)
                            .put("attempt",attempts).put("serviceFlags",automation.serviceInfo.flags)
                            .put("accessibilityFocus",focus()?.toString()).put("nodes",nodes).toString(2))
                        throw e
                    }
                    focus()?.let { focusTrace.put(org.json.JSONObject().put("text",it.text).put("description",it.contentDescription).put("checkable",it.isCheckable).put("movedFromPrevious",it!=previous).put("namedSwitch",namedSwitch(it,label))) }
                    java.io.File(context.filesDir,"qa03-$runId-focus.json").writeText(focusTrace.toString(2))
                }
                val selected=focus();assertNotNull("TalkBack did not focus the named switch: $language/$theme",selected)
                assertTrue("Wrong TalkBack focus",namedSwitch(selected,label))
                assertTrue(selected!!.isCheckable);assertFalse(selected.isChecked)
                alt(KeyEvent.KEYCODE_ENTER)
                waitFor("TalkBack keyboard did not enable the setting: $language/$theme") { focus()?.let { namedSwitch(it,label)&&it.isChecked }==true }
                alt(KeyEvent.KEYCODE_ENTER)
                waitFor("TalkBack keyboard did not disable the setting: $language/$theme") { focus()?.let { namedSwitch(it,label)&&!it.isChecked }==true }
                results.put(org.json.JSONObject().put("language",language).put("theme",theme).put("label",label).put("keyboardFocusedNamedSwitch",true).put("focusMoves",attempts).put("focusTrace",focusTrace).put("keyboardEnabledThenDisabled",true))
                java.io.File(context.filesDir,"qa03-$runId-result.json").writeText(results.toString(2))
            }
        }finally { runBlocking { repo.setting("privacyScreen","false") };scenario.close() }
    }
}
