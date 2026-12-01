package com.saldovault.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.content.pm.ApplicationInfo
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.integration.PortableBackup
import com.saldovault.core.BackupRecoveryKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class AndroidBackupFilePickerTest {
    @Test fun nativeFilePickerSavesAndOpensTheExactEncryptedArchive()=runBlocking {
        val instrument=InstrumentationRegistry.getInstrumentation()
        val context=instrument.targetContext
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val app=context.applicationContext as VaultApp
        withTimeout(20000) { app.scope.coroutineContext[Job]!!.children.toList().forEach { it.join() } }
        val zip=PortableBackup(context,app.repository).create(BackupRecoveryKey.generate().toCharArray(),false)
        val expected=MessageDigest.getInstance("SHA-256").digest(zip.readBytes())
        val saved=CompletableDeferred<Unit>()
        val reopened=CompletableDeferred<ByteArray>()
        val zone=ZoneOffset.UTC
        val name="SaldoVault-${LocalDate.now(zone)}.svbackup"
        val ui=instrument.uiAutomation
        val previousFlags=ui.serviceInfo.flags
        ui.serviceInfo=ui.serviceInfo.apply {
            flags=previousFlags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity -> activity.exportArchive(zip,zone,onSaved={saved.complete(Unit)}) }
                if(!clickPickerIfVisible(ui,"Save",5000)) {
                    if(clickPickerIfVisible(ui,"Show roots",4500)) clickPicker(ui,"Downloads")
                    clickPicker(ui,"Save")
                }
                withTimeout(25000) { saved.await() }
                scenario.onActivity { activity -> activity.importArchive { file ->
                    try { reopened.complete(MessageDigest.getInstance("SHA-256").digest(file.readBytes())) }
                    finally { file.delete() }
                } }
                if(!clickPickerIfVisible(ui,name,3000)) {
                    clickPicker(ui,"Show roots")
                    clickPicker(ui,"Downloads")
                    clickPicker(ui,name)
                }
                assertArrayEquals(expected,withTimeout(25000) { reopened.await() })
            }
        } finally {
            ui.serviceInfo=ui.serviceInfo.apply { flags=previousFlags }
            zip.delete()
        }
    }

    private suspend fun clickPicker(ui:UiAutomation,text:String) {
        if(!clickPickerIfVisible(ui,text,25000)) {
            val nodes=mutableListOf<String>()
            pickerRoots(ui).forEach { collectLabels(it,nodes) }
            fail("Android's document provider did not show $text. Picker labels: ${nodes.distinct().take(24)}")
        }
    }

    private suspend fun clickPickerIfVisible(ui:UiAutomation,text:String,timeoutMillis:Long):Boolean {
        val timeout=android.os.SystemClock.elapsedRealtime()+timeoutMillis
        do {
            for(root in pickerRoots(ui)) {
                val target=find(root,text)
                if(target?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true)return true
            }
            delay(100)
        } while(android.os.SystemClock.elapsedRealtime()<timeout)
        return false
    }

    private fun pickerRoots(ui:UiAutomation):List<AccessibilityNodeInfo> =
        (ui.windows.mapNotNull { it.root }+listOfNotNull(ui.rootInActiveWindow))
            .filter { it.packageName?.contains("documentsui",ignoreCase=true)==true }

    private fun collectLabels(node:AccessibilityNodeInfo,labels:MutableList<String>) {
        if(labels.size>=32)return
        if(node.isVisibleToUser) (node.text?:node.contentDescription)?.toString()?.takeIf { it.isNotBlank() }?.let { labels.add(it) }
        for(index in 0 until node.childCount) node.getChild(index)?.let { collectLabels(it,labels) }
    }

    private fun find(node:AccessibilityNodeInfo,text:String):AccessibilityNodeInfo? {
        if(node.isVisibleToUser&&(node.text?.toString().equals(text,ignoreCase=true)||node.contentDescription?.toString().equals(text,ignoreCase=true))) {
            var target:AccessibilityNodeInfo?=node
            while(target!=null) {
                if(target.isClickable&&target.isEnabled)return target
                target=target.parent
            }
        }
        for(index in 0 until node.childCount) {
            val child=node.getChild(index)?:continue
            find(child,text)?.let { return it }
        }
        return null
    }
}
