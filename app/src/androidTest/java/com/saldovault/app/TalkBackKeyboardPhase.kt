package com.saldovault.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
    private fun waitFor(message:String,condition:()->Boolean) {
        val deadline=SystemClock.uptimeMillis()+30000
        while(SystemClock.uptimeMillis()<deadline){if(condition())return;SystemClock.sleep(100)}
        val nodes=org.json.JSONArray()
        fun record(node:AccessibilityNodeInfo?) {
            if(node==null)return
            nodes.put(org.json.JSONObject().put("package",node.packageName).put("text",node.text).put("description",node.contentDescription).put("clickable",node.isClickable).put("checkable",node.isCheckable))
            for(i in 0 until node.childCount)record(node.getChild(i))
        }
        record(automation.rootInActiveWindow)
        java.io.File(context.filesDir,"qa-dev13-talkback-failure.json").writeText(nodes.toString(2))
        fail("$message; active package=${automation.rootInActiveWindow?.packageName}")
    }
    private fun find(node:AccessibilityNodeInfo?,predicate:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo? {
        if(node==null)return null
        if(predicate(node))return node
        for(i in 0 until node.childCount)find(node.getChild(i),predicate)?.let { return it }
        return null
    }
    private fun focus()=automation.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
    private fun namedSwitch(node:AccessibilityNodeInfo?,label:String)=node?.let { it.isCheckable&&find(it){child->child.text?.contains(label)==true}!=null }==true
    private fun alt(key:Int) {
        val time=SystemClock.uptimeMillis();val meta=KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        for((action,code,state) in listOf(Triple(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_ALT_LEFT,meta),Triple(KeyEvent.ACTION_DOWN,key,meta),Triple(KeyEvent.ACTION_UP,key,meta),Triple(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_ALT_LEFT,0))) {
            assertTrue("Native keyboard injection rejected",automation.injectInputEvent(KeyEvent(time,SystemClock.uptimeMillis(),action,code,0,state,KeyCharacterMap.VIRTUAL_KEYBOARD,0,0,InputDevice.SOURCE_KEYBOARD),true))
        }
    }
    @Test fun talkBackKeyboardFindsAndActivatesNamedSwitchInFourModes() {
        assertTrue("Dedicated emulator only",Build.HARDWARE in listOf("ranchu","goldfish"))
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val manager=context.getSystemService(AccessibilityManager::class.java)
        waitFor("Enable installed TalkBack before this explicit phase") {
            manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).any { it.id.startsWith("com.google.android.marvin.talkback/") }
        }
        // Resolve only the observed Accessibility Suite first-use prompt, before app checks.
        val root=automation.rootInActiveWindow
        if(find(root){it.viewIdResourceName?.endsWith("/permission_message")==true}?.text?.contains("Android Accessibility Suite")==true) {
            val deny=find(root){it.viewIdResourceName?.endsWith("/permission_deny_button")==true||it.viewIdResourceName?.endsWith("/permission_deny_and_dont_ask_again_button")==true}
            assertNotNull("Accessibility Suite notification refusal unavailable",deny)
            assertTrue(deny!!.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            waitFor("Accessibility Suite notification prompt remained") { find(automation.rootInActiveWindow){it.viewIdResourceName?.endsWith("/permission_message")==true}?.text?.contains("Android Accessibility Suite")!=true }
        }
        runBlocking { repo.seed();repo.setting("language","en");repo.setting("theme","dark");repo.setting("appLock","false");repo.setting("privacyScreen","false") }
        val scenario=ActivityScenario.launch(MainActivity::class.java)
        try {
            waitFor("Settings action unavailable") {
                var node=find(automation.rootInActiveWindow){it.contentDescription?.toString()=="Settings"}
                while(node!=null&&!node.isClickable)node=node.parent
                node?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true
            }
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
                val label=if(language=="ar")"إخفاء لقطات الشاشة"else"Hide screenshots"
                waitFor("Localized settings switch unavailable: $language/$theme") { find(automation.rootInActiveWindow){namedSwitch(it,label)}!=null }
                var attempts=0
                val focusTrace=org.json.JSONArray()
                while(!namedSwitch(focus(),label)&&attempts++<40){
                    try {
                        automation.executeAndWaitForEvent({alt(KeyEvent.KEYCODE_DPAD_RIGHT)}, {it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED},3000)
                    }catch(e:java.util.concurrent.TimeoutException) {
                        val nodes=org.json.JSONArray()
                        fun record(node:AccessibilityNodeInfo?) {
                            if(node==null)return
                            nodes.put(org.json.JSONObject().put("node",node.toString()))
                            for(i in 0 until node.childCount)record(node.getChild(i))
                        }
                        record(automation.rootInActiveWindow)
                        java.io.File(context.filesDir,"qa-dev16-talkback-focus-timeout.json").writeText(org.json.JSONObject()
                            .put("capturedAt",System.currentTimeMillis()).put("language",language).put("theme",theme)
                            .put("attempt",attempts).put("serviceFlags",automation.serviceInfo.flags)
                            .put("accessibilityFocus",focus()?.toString()).put("nodes",nodes).toString(2))
                        throw e
                    }
                    focus()?.let { focusTrace.put(org.json.JSONObject().put("text",it.text).put("description",it.contentDescription).put("checkable",it.isCheckable).put("namedSwitch",namedSwitch(it,label))) }
                    java.io.File(context.filesDir,"qa-dev13-talkback-keyboard-focus.json").writeText(focusTrace.toString(2))
                }
                val selected=focus();assertNotNull("TalkBack did not focus the named switch: $language/$theme",selected)
                assertTrue("Wrong TalkBack focus",namedSwitch(selected,label))
                assertTrue(selected!!.isCheckable);assertFalse(selected.isChecked)
                alt(KeyEvent.KEYCODE_ENTER)
                waitFor("TalkBack keyboard did not enable the setting: $language/$theme") { focus()?.let { namedSwitch(it,label)&&it.isChecked }==true }
                alt(KeyEvent.KEYCODE_ENTER)
                waitFor("TalkBack keyboard did not disable the setting: $language/$theme") { focus()?.let { namedSwitch(it,label)&&!it.isChecked }==true }
            }
        }finally { runBlocking { repo.setting("privacyScreen","false") };scenario.close() }
    }
}
