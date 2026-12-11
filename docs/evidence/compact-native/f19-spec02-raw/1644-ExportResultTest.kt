package com.saldovault.app

import android.app.Activity
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.BackupCrypto
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Native result-registry contracts, with blocked picker launch and owned file URIs. */
@RunWith(AndroidJUnit4::class)
class ExportResultTest {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<MainActivity>
    private lateinit var root:File
    private lateinit var original:String
    private lateinit var prior:Map<String,DocumentRow?>
    private lateinit var payload:ByteArray
    private var complete=false
    private fun message(ar:Boolean)=if(ar)"توقّف التصدير. صدّر الملف من جديد."else"Export interrupted. Export again."
    @Before fun prepare()=runBlocking {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        repo.seed();prior=listOf("language","theme","appLock","privacyScreen").associateWith { repo.dao.document("setting:$it") };original=repo.fingerprint()
        root=File(context.cacheDir.canonicalFile,"qa-clean01-export-${UUID.randomUUID()}");check(root.parentFile==context.cacheDir.canonicalFile&&root.mkdir())
        val password="Synthetic export secret 2026".toCharArray()
        try { payload=BackupCrypto.encrypt("Synthetic export contract".toByteArray(),password) }finally { password.fill('\u0000') }
    }
    @After fun close()=runBlocking {
        if(::scenario.isInitialized)scenario.close()
        if(::prior.isInitialized)repo.db.withTransaction { prior.forEach { (key,row)->if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) } }
        if(::original.isInitialized)assertEquals(original,repo.fingerprint())
        if(::payload.isInitialized)payload.fill(0)
        if(complete) { check(root.parentFile==context.cacheDir.canonicalFile&&root.name.startsWith("qa-clean01-export-"));check(root.deleteRecursively()) }
    }
    private fun fresh(ar:Boolean,theme:String) {
        if(::scenario.isInitialized)scenario.close()
        runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme);repo.setting("appLock","false");repo.setting("privacyScreen","false") }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        ready()
    }
    private fun ready() {
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
        ui.waitForIdle()
    }
    private fun launch(archive:Boolean,source:File,bytes:ByteArray):Int {
        val intent=ActivityResultContracts.CreateDocument("application/octet-stream").createIntent(context,"synthetic.svbackup")
        val filter=IntentFilter(requireNotNull(intent.action)).apply { addDataType(requireNotNull(intent.type));intent.categories?.forEach { addCategory(it) } }
        val monitor=instrumentation.addMonitor(filter,null,true)
        try {
            scenario.onActivity { if(archive)it.exportArchive(source,java.time.ZoneId.of("Africa/Cairo"))else it.exportFile(bytes,"synthetic.svbackup") }
            ui.waitUntil(10000){monitor.hits==1}
            return launchedCode()
        }finally { instrumentation.removeMonitor(monitor) }
    }
    private fun launchedCode():Int {
        var code:Int?=null
        scenario.onActivity { activity->
            val state=Bundle();activity.activityResultRegistry.onSaveInstanceState(state)
            // Pinned Activity1.11 saves aligned keys/codes; infer the launched key, never field order.
            val launched=requireNotNull(state.getStringArrayList("KEY_COMPONENT_ACTIVITY_LAUNCHED_KEYS")).single()
            val keys=requireNotNull(state.getStringArrayList("KEY_COMPONENT_ACTIVITY_REGISTERED_KEYS"))
            val codes=requireNotNull(state.getIntegerArrayList("KEY_COMPONENT_ACTIVITY_REGISTERED_RCS"))
            check(keys.size==codes.size&&launched in keys);code=codes[keys.indexOf(launched)]
        }
        return requireNotNull(code)
    }
    private fun launchImport(archive:Boolean,received:(ByteArray)->Unit):Int {
        val intent=ActivityResultContracts.OpenDocument().createIntent(context,arrayOf("application/octet-stream","*/*"))
        val filter=IntentFilter(requireNotNull(intent.action)).apply { addDataType(requireNotNull(intent.type));intent.categories?.forEach { addCategory(it) } }
        val monitor=instrumentation.addMonitor(filter,null,true)
        try {
            scenario.onActivity { if(archive)it.importArchive { file->try { received(file.readBytes()) }finally { file.delete() } }else it.importBackup { bytes->try { received(bytes) }finally { bytes.fill(0) } } }
            ui.waitUntil(10000){monitor.hits==1}
            return launchedCode()
        }finally { instrumentation.removeMonitor(monitor) }
    }
    private fun deliver(code:Int,destination:File?,ar:Boolean=false,theme:String="dark") {
        scenario.onActivity {
            // Exercise callback-time English followed by the already-selected UI language.
            it.updateUiAppearance(theme=="dark",false)
            assertTrue(it.activityResultRegistry.dispatchResult(code,if(destination==null)Activity.RESULT_CANCELED else Activity.RESULT_OK,destination?.let { file->Intent().setData(Uri.fromFile(file)) }))
            it.updateUiAppearance(theme=="dark",ar)
        }
    }
    private fun interrupted(archive:Boolean) {
        val suffix=UUID.randomUUID().toString().take(8)
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            fresh(ar,theme)
            val source=File(root,"$ar-$theme-source.svbackup").apply { writeBytes(payload) }
            val destination=File(root,"$ar-$theme-destination.svbackup")
            val code=launch(archive,source,payload.copyOf())
            scenario.recreate();deliver(code,destination,ar,theme)
            ui.onNodeWithText(message(ar)).assertIsDisplayed()
            scenario.recreate();ready();ui.onNodeWithText(message(ar)).assertIsDisplayed()
            assertFalse("A lost payload must never open the destination stream",destination.exists())
            assertArrayEquals(payload,source.readBytes())
            val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
            try { val file=File(context.filesDir,"qa-clean01-export/$suffix-${if(archive)"archive"else"bytes"}-${if(ar)"ar"else"en"}-$theme.png");file.parentFile!!.mkdirs();file.outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
            ui.onNodeWithText(if(ar)"حسناً"else"OK").performClick()
            scenario.recreate();ready();ui.onAllNodesWithText(message(ar)).assertCountEquals(0)
        }
        complete=true
    }
    @Test fun recreatedArchiveExportShowsPersistentLocalizedInterruption()=interrupted(true)
    @Test fun recreatedByteExportShowsPersistentLocalizedInterruption()=interrupted(false)
    private fun interruptedImport(archive:Boolean) {
        val suffix=UUID.randomUUID().toString().take(8)
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            fresh(ar,theme)
            val source=File(root,"import-$archive-$ar-$theme.svbackup").apply { writeBytes(payload) }
            var received=0
            val code=launchImport(archive){received++}
            scenario.recreate();deliver(code,source,ar,theme)
            val message=if(archive)if(ar)"توقّف الاستيراد. اختر النسخة من جديد."else"Import interrupted. Choose the backup again."
                else if(ar)"توقّف الاستيراد. اختر الملف من جديد."else"Import interrupted. Choose the file again."
            ui.onNodeWithText(message).assertIsDisplayed()
            scenario.recreate();ready();ui.onNodeWithText(message).assertIsDisplayed()
            assertEquals("A lost import action must never run",0,received)
            assertArrayEquals(payload,source.readBytes())
            val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
            try { val file=File(context.filesDir,"qa-clean01-import/$suffix-${if(archive)"archive"else"bytes"}-${if(ar)"ar"else"en"}-$theme.png");file.parentFile!!.mkdirs();file.outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
            ui.onNodeWithText(if(ar)"حسناً"else"OK").performClick()
            scenario.recreate();ready();ui.onAllNodesWithText(message).assertCountEquals(0)
        }
        complete=true
    }
    @Test fun recreatedArchiveImportShowsPersistentLocalizedInterruption()=interruptedImport(true)
    @Test fun recreatedByteImportShowsPersistentLocalizedInterruption()=interruptedImport(false)
    @Test fun ordinaryImportsAndCancelledResultsRetainExistingBehavior() {
        for(archive in listOf(false,true))for(mode in listOf("success","cancel","recreated-cancel")) {
            fresh(false,"dark")
            val source=File(root,"import-$archive-$mode.svbackup").apply { writeBytes(payload) }
            val received=java.util.concurrent.atomic.AtomicReference<ByteArray?>()
            val code=launchImport(archive){received.set(it.copyOf())}
            if(mode=="recreated-cancel")scenario.recreate()
            deliver(code,if(mode=="success")source else null)
            if(mode=="success") {
                ui.waitUntil(10000){received.get()!=null}
                assertArrayEquals(payload,received.get())
                received.getAndSet(null)?.fill(0)
            }else { ui.waitForIdle();assertNull(received.get()) }
            assertArrayEquals(payload,source.readBytes())
            ui.onAllNodesWithText("Import interrupted. Choose the backup again.").assertCountEquals(0)
            ui.onAllNodesWithText("Import interrupted. Choose the file again.").assertCountEquals(0)
        }
        complete=true
    }
    @Test fun ordinaryExportsAndCancelledResultsRetainExistingBehavior() {
        for(archive in listOf(false,true))for(mode in listOf("success","cancel","recreated-cancel")) {
            fresh(false,"dark")
            val source=File(root,"$archive-$mode-source.svbackup").apply { writeBytes(payload) }
            val destination=File(root,"$archive-$mode-destination.svbackup")
            val handed=payload.copyOf();val code=launch(archive,source,handed)
            if(mode=="recreated-cancel")scenario.recreate()
            deliver(code,if(mode=="success")destination else null)
            if(mode=="success") {
                ui.waitUntil(10000){destination.exists()&&destination.readBytes().contentEquals(payload)&&if(archive)!source.exists()else handed.all { it==0.toByte() }}
                assertArrayEquals(payload,destination.readBytes())
            }else if(mode=="cancel")ui.waitUntil(10000){if(archive)!source.exists()else handed.all { it==0.toByte() }}
            ui.onAllNodesWithText(message(false)).assertCountEquals(0)
        }
        complete=true
    }
}
