package com.saldovault.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Actual production report -> Android print -> DocumentsUI; output is retained for host PDF inspection. */
class ArabicReportPrintPhase {
    @get:Rule(order=0) val preimage=BackupFixturePreimage()
    @get:Rule(order=1) val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val automation get()=instrumentation.uiAutomation
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val documentsUi="com.google.android.documentsui"
    private val spooler="com.android.printspooler"
    private val filename="f02-arabic-report27.pdf"
    private val output="/sdcard/Download/$filename"
    private lateinit var folder:File
    private val receipt=JSONObject().put("filename",filename).put("outputPath",output).put("hostPdfInspectionPending",true)

    private fun shell(command:String)=ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { String(it.readBytes(),Charsets.UTF_8) }
    private fun root():AccessibilityNodeInfo? { if(Build.VERSION.SDK_INT>=34)automation.clearCache();return automation.rootInActiveWindow }
    private fun owner()=root()?.packageName?.toString()
    private fun nodes(node:AccessibilityNodeInfo?):List<AccessibilityNodeInfo> = if(node==null)emptyList()else listOf(node)+(0 until node.childCount).flatMap { nodes(node.getChild(it)) }
    private fun text(node:AccessibilityNodeInfo?)=nodes(node).flatMap { listOfNotNull(it.text?.toString(),it.contentDescription?.toString()) }.joinToString("\n")
    private fun onScreen(node:AccessibilityNodeInfo):Boolean {
        val bounds=Rect().also(node::getBoundsInScreen);val metrics=context.resources.displayMetrics
        return node.isVisibleToUser&&bounds.width()>0&&bounds.height()>0&&Rect(0,0,metrics.widthPixels,metrics.heightPixels).contains(bounds)
    }
    private fun nativeTree(node:AccessibilityNodeInfo?):JSONObject {
        if(node==null)return JSONObject()
        return JSONObject().put("package",node.packageName?.toString()).put("id",node.viewIdResourceName)
            .put("text",node.text?.toString()).put("description",node.contentDescription?.toString()).put("class",node.className?.toString())
            .put("bounds",Rect().also(node::getBoundsInScreen).toShortString()).put("clickable",node.isClickable)
            .put("editable",node.isEditable).put("enabled",node.isEnabled).put("visible",node.isVisibleToUser)
            .put("children",JSONArray((0 until node.childCount).map { nativeTree(node.getChild(it)) }))
    }
    private fun writeReceipt() { File(folder,"result.json").writeText(receipt.toString(2),Charsets.UTF_8) }
    private fun capture(name:String) {
        File(folder,"$name.json").writeText(JSONObject().put("owner",owner()).put("locales",Resources.getSystem().configuration.locales.toLanguageTags())
            .put("root",nativeTree(root())).toString(2),Charsets.UTF_8)
        val image=ui.stableNativeScreenshot(automation)
        try { File(folder,"$name.png").outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG,100,it)) } }
        finally { image.recycle() }
    }
    private fun click(node:AccessibilityNodeInfo) {
        var action:AccessibilityNodeInfo?=node
        while(action!=null&&!action.isClickable)action=action.parent
        check(action!=null&&action.isEnabled&&onScreen(action)) { "Observed native control has no usable click ancestor" }
        check(action.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }
    private fun editable()=nodes(root()).filter { it.isEditable&&onScreen(it) }.single()

    @Test fun arabicReportSavesThroughActualPrintAndDownloadsProvider():Unit=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        assertEquals("ar",Resources.getSystem().configuration.locales[0].language)
        assertEquals(View.LAYOUT_DIRECTION_RTL,Resources.getSystem().configuration.layoutDirection)
        val state=repo.snapshot()
        check(state.userAccounts().map { it.id }.toSet()==setOf("f02-egp","f02-eur","f02-usd","f02-card")&&state.entries.size==8)
        check(context.getSharedPreferences(AccessPlan.preferences,0).getInt("completed",0)==AccessPlan.version)
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"));require(Regex("[a-z0-9-]{1,24}").matches(label))
        folder=File(context.filesDir,"qa-f02/$label/arabic-print");check(!folder.exists());check(folder.mkdirs())
        val directory=output.substringBeforeLast('/')
        assertTrue("Downloads is unavailable",shell("ls -ld $directory").trim().startsWith("d"))
        assertFalse("Refusing to replace an existing report",shell("ls -1 $directory").lineSequence().any { it.trim()==filename })
        val original=repo.fingerprint()
        val appearance=listOf("language","theme","appLock","privacyScreen").associateWith { repo.dao.document("setting:$it") }
        val access=context.getSharedPreferences(AccessPlan.preferences,0).all.toMap()
        receipt.put("fingerprintBefore",original).put("configuration",Resources.getSystem().configuration.toString()).put("outputInitiallyAbsent",true);writeReceipt()
        val serviceFlags=automation.serviceInfo.flags
        automation.serviceInfo=automation.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        var scenario:ActivityScenario<MainActivity>?=null
        var primary:Throwable?=null
        try {
            repo.setting("language","ar");repo.setting("theme","dark");repo.setting("appLock","false");repo.setting("privacyScreen","false")
            val active=ActivityScenario.launch(MainActivity::class.java);scenario=active
            lateinit var model:VaultModel
            active.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
            ui.waitUntil(30000){model.state.value?.setting("language","en")=="ar"&&ui.onAllNodesWithTag("nav-stats").fetchSemanticsNodes().isNotEmpty()}
            ui.stableNativeScreenshot(automation).recycle();ui.onNodeWithTag("nav-stats").performClick()
            val today=java.time.LocalDate.now(repo.snapshot().homeZone())
            for((name,canonical) in listOf("من · سنة-شهر-يوم" to today.withDayOfMonth(1).toString(),"حتى · سنة-شهر-يوم" to today.toString())) {
                val raw=canonical.map { if(it in '0'..'9')'٠'+(it-'0')else it }.joinToString("")
                val field=ui.onNode(hasSetTextAction() and hasText(name))
                field.performScrollTo().performTextReplacement(raw);field.performImeAction()
                assertEquals(raw,field.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.InputText].text)
            }
            receipt.put("arabicRangeInput",true).put("canonicalFrom",today.withDayOfMonth(1).toString()).put("canonicalThrough",today.toString());writeReceipt()
            capture("range-with-arabic-input")
            val print="طباعة / حفظ التقرير PDF"
            ui.onNodeWithText(print).performScrollTo().assertIsDisplayed();capture("report-before-print")
            ui.onNodeWithText(print).performClick()
            ui.waitUntil(20000){owner()==spooler&&nodes(root()).any { node->
                node.viewIdResourceName=="$spooler:id/destination_spinner"&&onScreen(node)&&text(node).isNotBlank()
            }};capture("print-destination-ar-os")
            var destination=nodes(root()).single { it.viewIdResourceName=="$spooler:id/destination_spinner" }
            if(!text(destination).contains("PDF")) {
                click(destination)
                ui.waitUntil(10000){nodes(root()).any { it.text?.contains("PDF")==true&&onScreen(it) }}
                capture("print-destination-options-ar-os")
                click(nodes(root()).single { it.text?.contains("PDF")==true&&onScreen(it) })
                ui.waitUntil(10000){nodes(root()).any { it.viewIdResourceName=="$spooler:id/destination_spinner"&&onScreen(it)&&text(it).contains("PDF") }}
                destination=nodes(root()).single { it.viewIdResourceName=="$spooler:id/destination_spinner" }
            }
            capture("print-pdf-selected-ar-os")
            assertTrue("Native destination is not Save as PDF",text(destination).contains("PDF"))
            assertTrue("Native PDF destination was not Arabic",text(destination).any { it in '\u0600'..'\u06ff' })
            ui.waitUntil(20000){nodes(root()).any { it.viewIdResourceName=="$spooler:id/print_button"&&it.isEnabled&&onScreen(it) }}
            receipt.put("printOwner",owner()).put("pdfDestination",text(destination));writeReceipt()
            click(nodes(root()).single { it.viewIdResourceName=="$spooler:id/print_button" })
            ui.waitUntil(20000){owner()==documentsUi&&nodes(root()).any { it.isEditable&&onScreen(it) }&&nodes(root()).any { it.contentDescription?.toString()=="عرض الجذور"&&onScreen(it) }};capture("save-picker-initial-ar-os")

            click(nodes(root()).single { it.contentDescription?.toString()=="عرض الجذور" })
            ui.waitUntil(10000){nodes(root()).any { it.viewIdResourceName=="$documentsUi:id/roots_list"&&onScreen(it) }}
            capture("save-roots-ar-os")
            val downloads=nodes(root()).single { it.viewIdResourceName=="android:id/title"&&it.text?.contains("تنزيل")==true&&onScreen(it) }
            receipt.put("downloadsRoot",downloads.text?.toString());click(downloads)
            ui.waitUntil(10000){nodes(root()).none { it.viewIdResourceName=="$documentsUi:id/roots_list"&&it.isVisibleToUser }&&nodes(root()).any { it.isEditable&&onScreen(it) }}
            assertTrue(editable().performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,filename) }))
            ui.waitUntil(10000){editable().text?.toString()==filename}
            capture("save-filename-ar-os")
            val save=nodes(root()).single { it.text?.toString()=="حفظ"&&onScreen(it) }
            receipt.put("saveOwner",owner()).put("saveControlId",save.viewIdResourceName).put("filenameObserved",editable().text?.toString());writeReceipt()
            click(save)
            ui.waitUntil(30000){owner()==context.packageName}
            ui.onNodeWithTag("nav-stats").assertIsSelected()
            ui.onNodeWithText(print).performScrollTo().assertIsDisplayed()
            capture("report-return-after-save")
            val bytes=shell("stat -c %s $output").trim().toLong()
            assertTrue("Provider produced an empty report",bytes>0)
            receipt.put("actualProductionPrintAction",true).put("actualDocumentsUiSave",true).put("providerOutputBytes",bytes)
                .put("appReturned",true).put("hostPdfInspectionPending",true);writeReceipt()
        }catch(failure:Throwable) {
            primary=failure;receipt.put("failure",failure.toString());writeReceipt()
            runCatching { capture("failure-native-surface") }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }finally {
            val cleanup=runCatching {
                // Back only dismisses this test's external surfaces; no generated file is deleted on failure.
                for(attempt in 0 until 4) {
                    if(owner() !in setOf(spooler,documentsUi))break
                    instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);automation.waitForIdle(500,5000)
                }
                // Commit exact preference rows before framework teardown can block.
                repo.db.withTransaction { appearance.forEach { (key,row)->if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) } }
                assertEquals(access,context.getSharedPreferences(AccessPlan.preferences,0).all)
                assertEquals("Printing changed original wallet rows",original,repo.fingerprint())
                receipt.put("fingerprintAfter",repo.fingerprint()).put("exactWalletRestored",true).put("accessPreferencesUnchanged",true);writeReceipt()
            }.exceptionOrNull()
            try { scenario?.close() }catch(failure:Throwable) { if(cleanup!=null)cleanup.addSuppressed(failure)else if(primary!=null)primary.addSuppressed(failure)else throw failure }
            finally { automation.serviceInfo=automation.serviceInfo.apply { flags=serviceFlags } }
            if(cleanup!=null){if(primary!=null)primary.addSuppressed(cleanup)else throw cleanup}
        }
    }
}
