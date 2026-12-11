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
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Real TalkBack with the established finite host-key protocol; never posts money. */
class EvidenceAccessibilityPhase {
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
    private fun waitFor(message:String,condition:()->Boolean) {
        val end=SystemClock.uptimeMillis()+15000
        while(SystemClock.uptimeMillis()<end){if(condition())return;SystemClock.sleep(100)}
        val tree=StringBuilder("$message\n${focus()}\n")
        fun record(node:AccessibilityNodeInfo?) {
            if(node==null)return
            tree.append(node).append('\n')
            for(i in 0 until node.childCount)record(node.getChild(i))
        }
        record(automation.rootInActiveWindow);File(folder,"failure.txt").writeText(tree.toString())
        fail(message)
    }
    private fun key(code:Int) {
        val request=JSONObject().put("runId",runId).put("sequence",++sequence).put("key",code)
        File(context.filesDir,"qa03-key-request.json").writeText(request.toString())
        waitFor("Missing key acknowledgement $sequence") {
            runCatching { val ack=JSONObject(File(context.filesDir,"qa03-key-ack.json").readText());ack.getString("runId")==runId&&ack.getInt("sequence")==sequence&&ack.getInt("key")==code }.getOrDefault(false)
        }
    }
    private fun traverse(name:String) {
        key(21)
        var count=0
        while(!named(focus(),name)&&count++<65) {
            val prior=focus()
            automation.executeAndWaitForEvent({key(22)},{it.eventType==AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED&&it.packageName?.toString()==context.packageName&&it.source?.let { node->node!=prior&&node==focus() }==true},5000)
            val current=focus();assertNotEquals(prior,current)
            events.put(JSONObject().put("target",name).put("text",current?.text).put("description",current?.contentDescription).put("clickable",current?.isClickable).put("checkable",current?.isCheckable).put("checked",current?.isChecked))
            File(folder,"focus.json").writeText(events.toString(2))
        }
        assertTrue("TalkBack did not reach $name",named(focus(),name))
    }
    private fun activate(name:String) {
        traverse(name);assertTrue("Named action not clickable",focus()!!.isClickable);key(66)
    }
    private fun back() { android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("input keyevent 4")).use { it.readBytes() } }
    private fun click(name:String):Boolean {
        var node=find(automation.rootInActiveWindow){it.text?.toString()==name||it.contentDescription?.toString()==name}
        while(node!=null&&!node.isClickable) { if(node.isSelected)return true;node=node.parent }
        return node?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true
    }
    @Test fun readerKeyboardReachesMatchDecisionAndReturnsFromUnlink() {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        require(Regex("[a-zA-Z0-9-]{1,40}").matches(runId))
        folder=File(context.filesDir,"qa-evidence-a11y/$runId");check(folder.mkdirs())
        automation=instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        automation.serviceInfo=automation.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        check(context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).any { it.id.startsWith("com.google.android.marvin.talkback/") })
        check(runBlocking { repo.snapshot().userAccounts().all { it.id.startsWith("f08-") } })
        check(runBlocking { repo.snapshot().docs("candidate").size==1 }) { "Prepare exactly one Review source first" }
        val scenario=ActivityScenario.launch(MainActivity::class.java)
        try {
            for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
                fun text(en:String,ar:String)=if(language=="ar")ar else en
                runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
                waitFor("Appearance not loaded") { var ready=false;scenario.onActivity { val state=ViewModelProvider(it)[VaultModel::class.java].state.value;ready=state?.setting("language","en")==language&&state.setting("theme","dark")==theme };ready }
                val before=runBlocking { repo.fingerprint() }
                waitFor("More tab unavailable") { click(text("More","المزيد")) }
                activate(text("Review inbox","مراجعة المعاملات"))
                traverse(text("Original source","المصدر الأصلي"))
                activate(text("Review details","مراجعة التفاصيل"))
                waitFor("Reviewed fields not disclosed") { find(automation.rootInActiveWindow){it.text?.contains(text("Actual amount","المبلغ الفعلي"))==true}!=null }
                activate(text("Fewer details","تفاصيل أقل"))
                traverse(text("Same account, currency and amount, within 24 hours. This is a suggestion, not proof.","نفس الحساب والعملة والمبلغ خلال ٢٤ ساعة. هذا اقتراح وليس دليلاً مؤكداً."))
                activate(text("This was a separate payment","هذه معاملة أخرى مستقلة"))
                waitFor("Separate-payment state not announced") { focus()?.isChecked==true }
                key(66);waitFor("Separate-payment state not cleared") { focus()?.isChecked==false }
                back();waitFor("Records did not return") { click(text("Records","السجل"))&&find(automation.rootInActiveWindow){it.isEditable}!=null }
                val search=find(automation.rootInActiveWindow){it.isEditable}!!
                search.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,android.os.Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"Manual lunch") })
                waitFor("Original record unavailable") {
                    var row=find(automation.rootInActiveWindow){!it.isEditable&&it.text?.contains("Manual lunch")==true}
                    while(row!=null&&!row.isClickable)row=row.parent
                    if(row!=null)row.performAction(AccessibilityNodeInfo.ACTION_CLICK)else { find(automation.rootInActiveWindow){it.isScrollable}?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);false }
                }
                activate(text("Undo link","إلغاء الربط"))
                traverse(text("Confirm unlink","تأكيد إلغاء الربط"));assertTrue(focus()!!.isClickable)
                val screenshot=automation.takeScreenshot();assertNotNull(screenshot)
                try { File(folder,"$language-$theme.png").outputStream().use { check(screenshot!!.compress(Bitmap.CompressFormat.PNG,100,it)) } }finally { screenshot?.recycle() }
                back();waitFor("Unlink dismissal did not restore its opener") { named(focus(),text("Undo link","إلغاء الربط")) }
                back()
                assertEquals("Accessibility navigation changed wallet",before,runBlocking { repo.fingerprint() })
                File(folder,"$language-$theme.json").writeText(JSONObject().put("unchangedWallet",true).put("focusReturned",true).put("fontScale",context.resources.configuration.fontScale).put("keys",sequence).toString(2))
            }
        }finally { scenario.close() }
    }
}
