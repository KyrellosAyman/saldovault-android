package com.saldovault.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

/** Explicit synthetic-emulator phase. Revoke/clear permission flags on the host before EACH method. */
class PermissionFlowPhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private lateinit var scenario:ActivityScenario<MainActivity>
    private val names=listOf(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS)
    @Before fun prepare() {
        assertTrue("Dedicated API33+ emulator required",Build.VERSION.SDK_INT>=33&&Build.HARDWARE in listOf("ranchu","goldfish"))
        names.forEach { assertNotEquals("Revoke $it before this phase",PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(it)) }
        context.getSharedPreferences(AccessPlan.preferences,0).edit().clear().commit()
        runBlocking { val repo=(context.applicationContext as VaultApp).repository;repo.seed();repo.setting("language","en");repo.setting("appLock","false") }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        ui.waitUntil(120000){ui.onAllNodesWithTag("setup-allow").fetchSemanticsNodes().isNotEmpty()}
    }
    @After fun close() {
        if(::scenario.isInitialized)scenario.close()
        context.getSharedPreferences(AccessPlan.preferences,0).edit().putInt("completed",AccessPlan.version).commit()
    }
    private fun find(node:AccessibilityNodeInfo?,id:String):AccessibilityNodeInfo? {
        if(node==null)return null
        if(node.viewIdResourceName?.endsWith("/"+id)==true)return node
        for(i in 0 until node.childCount)find(node.getChild(i),id)?.let { return it }
        return null
    }
    private fun nativeClick(id:String,prompt:String) {
        ui.waitUntil(30000){
            val root=instrumentation.uiAutomation.rootInActiveWindow
            find(root,"permission_message")?.text?.contains(prompt,ignoreCase=true)==true&&find(root,id)?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true
        }
        ui.waitUntil(30000){find(instrumentation.uiAutomation.rootInActiveWindow,"permission_message")?.text?.contains(prompt,ignoreCase=true)!=true}
    }
    private fun finished() {
        ui.waitUntil(30000){context.getSharedPreferences(AccessPlan.preferences,0).getInt("completed",0)==AccessPlan.version}
        ui.onNodeWithTag("setup-allow").assertDoesNotExist()
    }
    @Test fun allowRequestsSmsMicrophoneAndNotificationsSequentially() {
        ui.onNodeWithTag("setup-allow").performClick()
        nativeClick("permission_allow_button","SMS")
        nativeClick("permission_allow_foreground_only_button","record audio")
        nativeClick("permission_allow_button","notifications")
        finished()
        names.forEach { assertEquals("Expected native grant: $it",PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(it)) }
        scenario.recreate()
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("setup-allow").assertDoesNotExist()
    }
    @Test fun deselectedAccessNeverReachesAndroidDialogs() {
        ui.onNode(isToggleable() and hasText("Bank SMS")).performScrollTo().performClick()
        ui.onNode(isToggleable() and hasText("Notifications")).performScrollTo().performClick()
        scenario.recreate()
        ui.waitUntil(30000){ui.onAllNodesWithTag("setup-allow").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("setup-allow").performScrollTo().performClick()
        nativeClick("permission_allow_foreground_only_button","record audio")
        finished()
        assertEquals(PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        names.filter { it!=Manifest.permission.RECORD_AUDIO }.forEach { assertNotEquals("Unselected permission granted: $it",PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(it)) }
    }
    @Test fun noSelectedAccessCompletesWithoutAnySystemDialog() {
        for(name in listOf("Bank SMS","Microphone","Notifications"))ui.onNode(isToggleable() and hasText(name)).performScrollTo().performClick()
        ui.onNodeWithTag("setup-allow").performScrollTo().performClick()
        finished()
        names.forEach { assertNotEquals(PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(it)) }
    }
    @Test fun denialAndOneTimeMicrophoneCompleteSetupAndPermanentDenialOpensSettings() {
        ui.onNodeWithTag("setup-allow").performClick()
        nativeClick("permission_deny_button","SMS")
        nativeClick("permission_allow_one_time_button","record audio")
        nativeClick("permission_deny_button","notifications")
        finished()
        assertEquals(PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        assertNotEquals(PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(Manifest.permission.READ_SMS))
        assertNotEquals(PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS))
        scenario.onActivity { it.requestSms() }
        nativeClick("permission_deny_and_dont_ask_again_button","SMS")
        ui.onNodeWithText("OK").performClick()
        scenario.onActivity { it.requestSms() }
        ui.waitUntil(30000){runCatching { ui.onAllNodesWithText("Android settings").fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)}
        ui.onNodeWithText("Android settings").performClick()
        ui.waitUntil(30000){instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString()=="com.android.settings"}
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("input keyevent 4")).use { it.readBytes() }
        ui.waitUntil(30000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("setup-allow").assertDoesNotExist()
    }
}
