package com.saldovault.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.*
import com.saldovault.app.data.*
import com.saldovault.app.integration.BackupWorker
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Dedicated synthetic emulator; no Google authorization or network claim. */
@RunWith(AndroidJUnit4::class)
class BackupControlsTest {
    @get:Rule(order=0) val preimage=BackupFixturePreimage()
    @get:Rule(order=1) val ui=createEmptyComposeRule()
    private lateinit var scenario:ActivityScenario<MainActivity>
    private lateinit var model:VaultModel
    private val started=CompletableDeferred<Unit>()
    private val finished=CompletableDeferred<Unit>()
    private val repo get()=(InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as VaultApp).repository
    @Before fun prepare() {
        runBlocking { withTimeout(20000){(InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }};repo.seed();repo.setting("language","en");repo.setting("theme","dark");repo.setting("appLock","false");repo.setting("privacyScreen","false") }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
        scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
    }
    @After fun close() {
        if(::scenario.isInitialized)scenario.close()
        if(started.isCompleted)runBlocking { withTimeout(10000){finished.await()} }
    }
    private fun openBackup() {
        ui.onNodeWithTag("nav-more").performClick()
        ui.onNodeWithText("Backup & restore").performScrollTo().performClick()
    }

    @Test fun settingsOffersDriveAndEncryptedFilesWhenAmountsAreHidden() {
        val hidden=runBlocking { repo.snapshot().setting("hideAmounts","false") }
        try {
            runBlocking { repo.setting("hideAmounts","true") }
            ui.waitUntil(10000) { model.state.value?.setting("hideAmounts","false")=="true" }
            ui.onNodeWithContentDescription("Settings").performClick()
            ui.onNodeWithTag("settings-drive-backup").performScrollTo().performClick()
            ui.onNodeWithTag("backup-google-sign-in").assertIsDisplayed()
            ui.onNodeWithTag("backup-local-export").performScrollTo().performTouchInput { click() }
            ui.onNodeWithTag("generated-recovery-key").assertIsDisplayed()
            ui.onNodeWithText("Cancel").performClick()
            ui.onNodeWithTag("backup-local-restore").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Import & export CSV").performScrollTo().performClick()
            ui.onNodeWithText("Export ledger CSV").assertDoesNotExist()
        } finally { runBlocking { repo.setting("hideAmounts",hidden) } }
    }

    @Test fun generatedKeyRequiresFullConfirmationInEnglishAndArabic() {
        val before=runBlocking { repo.snapshot().entries }
        openBackup()
        for(arabic in listOf(false,true)) {
            val language=if(arabic)"ar" else "en"
            runBlocking { repo.setting("language",language) }
            ui.waitUntil(10000) { model.state.value?.setting("language","en")==language }
            fun label(en:String,ar:String)=if(arabic)ar else en
            val secret=ui.onNodeWithText(label("Recovery secret · 12+ characters","سر الاستعادة · ١٢ حرفاً أو أكثر"))
            secret.performScrollTo().performTouchInput { click() }.performTextReplacement("Synthetic older passphrase")
            secret.performImeAction()
            waitForKeyboard(false)
            ui.onNodeWithTag("backup-local-export").performScrollTo().assertIsDisplayed().performTouchInput { click() }
            val newKeyGuidance=label("Generate a recovery key or enter a saved key to create a new backup.",
                "أنشئ مفتاح استعادة أو أدخل مفتاحاً محفوظاً لإنشاء نسخة جديدة.")
            ui.waitUntil(10000) { ui.onAllNodesWithText(newKeyGuidance).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText(newKeyGuidance).assertExists()
            ui.onNodeWithText(label("Generate recovery key","إنشاء مفتاح استعادة")).performScrollTo().performClick()
            val generated=ui.onNodeWithTag("generated-recovery-key").assertIsDisplayed().fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().text
            assertTrue(generated.startsWith("SVK1-"))
            ui.onNodeWithText(label("I saved my key","حفظت المفتاح")).performClick()
            ui.onNodeWithTag("generated-recovery-key").assertDoesNotExist()
            val keyInput=ui.onNodeWithText(label("Saved recovery key","مفتاح الاستعادة المحفوظ"))
            keyInput.performScrollTo().performTextInput(generated.dropLast(1))
            val confirm=ui.onNodeWithText(label("Use this key","استخدم هذا المفتاح"))
            confirm.performClick()
            ui.onNodeWithText(label("The keys do not match. Check the saved key.","المفتاحان غير متطابقين. تحقق من المفتاح المحفوظ.")).assertExists()
            keyInput.performTextReplacement(generated)
            confirm.performClick()
            confirm.assertDoesNotExist()
            val dismiss=label("Dismiss","إغلاق")
            ui.waitUntil(10000) { ui.onAllNodesWithText(dismiss).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText(dismiss).performClick()
        }
        assertEquals(before,runBlocking { repo.snapshot().entries })
    }
    private fun waitForKeyboard(visible:Boolean) {
        var previous=-1;var unchangedAt=android.os.SystemClock.uptimeMillis()
        try { ui.waitUntil(15000) {
            var bottom=0
            scenario.onActivity { bottom=androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)?.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime())?.bottom?:0 }
            val now=android.os.SystemClock.uptimeMillis()
            if(bottom!=previous){previous=bottom;unchangedAt=now}
            (if(visible)bottom>0 else bottom==0)&&now-unchangedAt>=300
        } }catch(failure:ComposeTimeoutException) {
            runCatching {
                val instrumentation=InstrumentationRegistry.getInstrumentation();val automation=instrumentation.uiAutomation
                val name="qa09-ime-${java.util.UUID.randomUUID()}";val context=instrumentation.targetContext
                val report=org.json.JSONObject().put("expectedVisible",visible).put("language",model.state.value?.setting("language","en")).put("theme",model.state.value?.setting("theme","dark"))
                scenario.onActivity { activity->
                    val decor=activity.window.decorView;val insets=androidx.core.view.ViewCompat.getRootWindowInsets(decor)
                    report.put("windowFocus",activity.hasWindowFocus()).put("decorHeight",decor.height).put("imeBottom",insets?.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime())?.bottom).put("imeVisible",insets?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())).put("focusedViewClass",activity.currentFocus?.javaClass?.name).put("softInputMode",activity.window.attributes.softInputMode)
                }
                val focus=automation.rootInActiveWindow?.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT);val bounds=android.graphics.Rect();focus?.getBoundsInScreen(bounds)
                report.put("nativeFocusClass",focus?.className?.toString()).put("nativeFocusBounds",bounds.toShortString())
                automation.takeScreenshot()?.let { image->try { java.io.File(context.filesDir,"$name.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) } }finally { image.recycle() } }
                java.io.File(context.filesDir,"$name.json").writeText(report.toString(2))
                report.put("editableCount",ui.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size).put("focusedEditableCount",ui.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().size)
                java.io.File(context.filesDir,"$name.json").writeText(report.toString(2))
            }.onFailure { android.util.Log.w("SaldoVaultQA","Keyboard diagnostic failed",it) }
            throw failure
        }
        ui.waitForIdle()
    }
    @android.annotation.SuppressLint("RestrictedApi")
    private fun unavailableScheduledSecret(corrupt:Boolean) {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val work=WorkManager.getInstance(context) as androidx.work.impl.WorkManagerImpl
        fun jobs()=work.getWorkInfosForUniqueWork("drive-backup").get(10,java.util.concurrent.TimeUnit.SECONDS)
        assertTrue("Requires no active Drive schedule",jobs().none { !it.state.isFinished })
        val initial=jobs().map { it.id }.toSet()
        val keys=listOf("language","theme","backupEnabled","backupGeneration","backupLastError","backupLastSuccess","backupRetentionError","driveConnected")
        val prior=runBlocking { keys.associateWith { repo.dao.document("setting:$it") } }
        val account=runBlocking { repo.dao.document("device:driveAccount") };val before=runBlocking { repo.fingerprint() }
        val base=java.io.File(context.noBackupFilesDir,"backup-secret.v1");val atomic=android.util.AtomicFile(base)
        assertFalse(java.io.File(base.path+".bak").exists());assertFalse(java.io.File(base.path+".new").exists())
        val original=base.takeIf { it.exists() }?.readBytes();val secret="Synthetic worker secret 2026".toCharArray()
        val suffix=java.util.UUID.randomUUID().toString().take(8)
        try {
            openBackup()
            DeviceSecrets(context).rememberRecoverySecret(secret)
            val damaged=if(corrupt)base.readBytes().also { it[it.lastIndex]=(it.last().toInt() xor 1).toByte();base.writeBytes(it) }else null
            if(!corrupt)assertTrue(base.delete())
            val generation=java.util.UUID.randomUUID().toString()
            val binding=DocumentRow("device:driveAccount","device",org.json.JSONObject().put("account","a".repeat(64)).put("revision",java.util.UUID.randomUUID().toString()).toString())
            runBlocking { repo.db.withTransaction { repo.setting("backupEnabled","true");repo.setting("backupGeneration",generation);repo.setting("driveConnected","true");repo.setting("backupLastError","");repo.dao.document(binding) } }
            val parameters=WorkerParameters(java.util.UUID.randomUUID(),workDataOf("generation" to generation,"scheduledAt" to java.time.Instant.now().plusSeconds(3*86400).toEpochMilli()),emptyList(),WorkerParameters.RuntimeExtras(),0,0,work.configuration.executor,Dispatchers.Default,work.workTaskExecutor,work.configuration.workerFactory,ProgressUpdater { _,_,_->error("Unexpected progress") },ForegroundUpdater { _,_,_->error("Unexpected foreground") })
            var authorizations=0
            val worker=object:BackupWorker(context.applicationContext,parameters) {
                override suspend fun accessToken():String? { authorizations++;error("Secret failure must stop before Google") }
            }
            assertEquals("Secret failure must become a handled stopped schedule",ListenableWorker.Result.success(),runBlocking { worker.doWork() })
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme) }
                val guidance=if(ar)"النسخ المجدول متوقف. اكتب سر الاستعادة وفعّله من جديد."else"Scheduled backup is off. Enter your recovery secret and enable it again."
                val state=runBlocking { repo.metadata(listOf("setting")) }
                assertEquals(0,authorizations);assertEquals("false",state.setting("backupEnabled","true"));assertNotEquals(generation,state.setting("backupGeneration",""));assertEquals("backup-secret-unavailable",state.setting("backupLastError",""));assertEquals("true",state.setting("driveConnected","false"))
                assertEquals(binding,runBlocking { repo.dao.document("device:driveAccount") });assertEquals(initial,jobs().map { it.id }.toSet())
                for(key in listOf("backupLastSuccess","backupRetentionError"))assertEquals(prior[key],runBlocking { repo.dao.document("setting:$key") })
                if(damaged==null)assertFalse(base.exists())else assertArrayEquals(damaged,base.readBytes())
                ui.waitUntil(10000){model.state.value?.setting("language","en")== (if(ar)"ar"else"en")&&model.state.value?.setting("theme","dark")==theme&&model.state.value?.setting("backupEnabled","true")=="false"&&model.state.value?.setting("backupLastError","")=="backup-secret-unavailable"}
                if(!ar&&theme=="dark")ui.onNodeWithText(guidance).assertIsDisplayed()
                else ui.onNodeWithText(guidance).performScrollTo().assertIsDisplayed()
                val image=ui.stableNativeScreenshot(InstrumentationRegistry.getInstrumentation().uiAutomation)
                try { val out=java.io.File(context.filesDir,"qa-job01-worker/$suffix-${if(corrupt)"corrupt"else"missing"}-${if(ar)"ar"else"en"}-$theme.png");out.parentFile!!.mkdirs();out.outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
                ui.onNodeWithText(if(ar)"النسخ التلقائي والخيارات"else"Automatic backup & options").performScrollTo().performClick()
                ui.onNodeWithText(if(ar)"النسخ المجدول متوقف"else"Scheduled backup is off").performScrollTo().assertIsDisplayed().assertIsNotEnabled()
                ui.onNodeWithText(if(ar)"إخفاء التفاصيل"else"Hide details").performScrollTo().performClick()
            }
        }finally { runBlocking { withContext(NonCancellable) {
            jobs().filter { it.id !in initial }.forEach { work.cancelWorkById(it.id).result.get(10,java.util.concurrent.TimeUnit.SECONDS) }
            repo.db.withTransaction { prior.forEach { (key,row)->if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) };if(account==null)repo.dao.deleteDocument("device:driveAccount")else repo.dao.document(account) }
            if(original==null)atomic.delete()else { val output=atomic.startWrite();try { output.write(original);atomic.finishWrite(output) }catch(e:Exception){atomic.failWrite(output);throw e} }
            original?.fill(0);secret.fill('\u0000')
            assertEquals(before,repo.fingerprint())
        } } }
    }
    @Test fun interruptedScheduleGuidanceIsVisibleInFourModes() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val keys=listOf("language","theme","backupEnabled","backupLastError")
        val prior=runBlocking { keys.associateWith { repo.dao.document("setting:$it") } };val before=runBlocking { repo.fingerprint() }
        val folder=java.io.File(context.filesDir,"qa-job01-reconcile").apply { mkdirs() };val suffix=java.util.UUID.randomUUID().toString().take(8)
        try {
            openBackup()
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                runBlocking { repo.db.withTransaction { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme);repo.setting("backupEnabled","false");repo.setting("backupLastError","backup-schedule-interrupted") } }
                ui.waitUntil(10000){model.state.value?.let { it.setting("language","en")== (if(ar)"ar"else"en")&&it.setting("theme","dark")==theme&&it.setting("backupLastError","")=="backup-schedule-interrupted" }==true}
                val guidance=if(ar)"توقف النسخ المجدول. راجع الجدول وفعّله من جديد."else"Scheduled backup was interrupted. Review the schedule and enable it again."
                ui.onNodeWithText(guidance).performScrollTo().assertIsDisplayed()
                assertEquals("backup-schedule-interrupted",runBlocking { repo.metadata(listOf("setting")).setting("backupLastError","") })
                val image=ui.stableNativeScreenshot(InstrumentationRegistry.getInstrumentation().uiAutomation)
                try { java.io.File(folder,"$suffix-${if(ar)"ar"else"en"}-$theme.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
            }
        }finally { runBlocking { withContext(NonCancellable) {
            repo.db.withTransaction { prior.forEach { (key,row)->if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) } };assertEquals(before,repo.fingerprint())
        } } }
    }
    @Test fun savedRestoreGuidanceFollowsCurrentLanguageWithoutRewritingStatus() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val keys=listOf("language","theme","backupLastError")
        val prior=runBlocking { keys.associateWith { repo.dao.document("setting:$it") } };val before=runBlocking { repo.fingerprint() }
        val folder=java.io.File(context.filesDir,"qa-l10n-status").apply { mkdirs() };val suffix=java.util.UUID.randomUUID().toString().take(8)
        val results=org.json.JSONArray();val failures=mutableListOf<String>()
        val messages=listOf(com.saldovault.app.integration.restoreCompleteMessage(false),com.saldovault.app.integration.restoreCompleteMessage(true),"Synthetic backup status unchanged")
        try {
            openBackup()
            for((index,stored)in messages.withIndex())for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                runBlocking { repo.db.withTransaction { repo.setting("backupLastError",stored);repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme) } }
                ui.waitUntil(10000) { model.state.value?.let { it.setting("language","en")== (if(ar)"ar"else"en")&&it.setting("theme","dark")==theme&&it.setting("backupLastError","")==stored }==true };ui.waitForIdle()
                val expected=if(index<2)com.saldovault.app.integration.restoreCompleteMessage(ar)else backupStatusMessage(stored,ar)
                val displayed=ui.onAllNodesWithText(expected).fetchSemanticsNodes().size==1
                ui.onNodeWithText(if(displayed)expected else stored).performScrollTo().assertIsDisplayed()
                if(!displayed)failures+="stored$index/${if(ar)"ar"else"en"}/$theme"
                assertEquals("Rendering must not rewrite stored status",stored,runBlocking { repo.metadata(listOf("setting")).setting("backupLastError","") })
                results.put(org.json.JSONObject().put("stored",index).put("language",if(ar)"ar"else"en").put("theme",theme).put("expectedVisible",displayed).put("storedPreserved",true))
                val image=ui.stableNativeScreenshot(InstrumentationRegistry.getInstrumentation().uiAutomation)
                try { java.io.File(folder,"$suffix-$index-${if(ar)"ar"else"en"}-$theme.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
            }
        }finally { runBlocking { withContext(NonCancellable) {
            repo.db.withTransaction { prior.forEach { (key,row)->if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) } }
            assertEquals("Status appearance fixture changed the wallet",before,repo.fingerprint())
        } };java.io.File(folder,"$suffix-result.json").writeText(results.toString(2)) }
        assertTrue("Saved restore guidance ignored current language: ${failures.joinToString()}",failures.isEmpty())
    }
    @Test fun missingScheduledSecretShowsRecoveryGuidanceInFourModes()=unavailableScheduledSecret(false)
    @Test fun corruptScheduledSecretShowsRecoveryGuidanceInFourModes()=unavailableScheduledSecret(true)
    @Test fun disablingScheduledBackupRotatesGenerationAndCancelsQueuedWork() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val work=androidx.work.WorkManager.getInstance(context)
        fun queued()=work.getWorkInfosForUniqueWork("drive-backup").get(10,java.util.concurrent.TimeUnit.SECONDS).filter { !it.state.isFinished }
        assertTrue("Requires an isolated emulator without another active Drive schedule",queued().isEmpty())
        val prior=runBlocking { repo.metadata(listOf("setting")) };val before=runBlocking { repo.snapshot().entries }
        val owned=mutableListOf<java.util.UUID>();val suffix=java.util.UUID.randomUUID().toString().take(8)
        try {
            openBackup();ui.onNodeWithText("Automatic backup & options").performScrollTo().performClick()
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                val generation=java.util.UUID.randomUUID().toString()
                runBlocking { repo.db.withTransaction { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme);repo.setting("backupGeneration",generation);repo.setting("backupEnabled","true") } }
                val request=androidx.work.OneTimeWorkRequestBuilder<com.saldovault.app.integration.BackupWorker>().setInputData(androidx.work.workDataOf("generation" to generation)).setInitialDelay(3,java.util.concurrent.TimeUnit.DAYS).build()
                preimage.ownWork(request.id);owned+=request.id;work.enqueueUniqueWork("drive-backup",androidx.work.ExistingWorkPolicy.REPLACE,request).result.get(10,java.util.concurrent.TimeUnit.SECONDS)
                assertEquals(request.id,queued().single().id)
                ui.waitUntil(10000){model.state.value?.setting("language","en")== (if(ar)"ar"else"en")&&model.state.value?.setting("theme","dark")==theme&&model.state.value?.setting("backupEnabled","false")=="true"};ui.waitForIdle()
                ui.onNodeWithText(if(ar)"إيقاف النسخ المجدول"else"Disable scheduled backup").performScrollTo().assertIsEnabled().performTouchInput { click() }
                ui.waitUntil(10000){model.state.value?.setting("backupEnabled","true")=="false"&&!model.busy.value}
                assertNotEquals("Disable must invalidate the old scheduled generation",generation,runBlocking { repo.metadata(listOf("setting")).setting("backupGeneration","") })
                assertEquals("Disable must await the queued cancellation",androidx.work.WorkInfo.State.CANCELLED,work.getWorkInfoById(request.id).get(10,java.util.concurrent.TimeUnit.SECONDS)?.state)
                ui.onNodeWithText(if(ar)"النسخ المجدول متوقف"else"Scheduled backup is off").performScrollTo().assertIsDisplayed().assertIsNotEnabled()
                val image=ui.stableNativeScreenshot(InstrumentationRegistry.getInstrumentation().uiAutomation)
                try { val file=java.io.File(context.filesDir,"qa09-schedule/$suffix-${context.resources.configuration.fontScale}-${if(ar)"ar"else"en"}-$theme-off.png");file.parentFile!!.mkdirs();file.outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
            }
            assertEquals(before,runBlocking { repo.snapshot().entries })
        }finally {
            owned.forEach { work.cancelWorkById(it).result.get(10,java.util.concurrent.TimeUnit.SECONDS) }
            runBlocking { repo.db.withTransaction { repo.setting("backupEnabled",prior.setting("backupEnabled","false"));repo.setting("backupGeneration",prior.setting("backupGeneration","")) } }
        }
    }
    @Test fun hiddenFocusedClearanceExercisesKeyboardFailureDiagnostic() {
        val instrumentation=InstrumentationRegistry.getInstrumentation();val context=instrumentation.targetContext
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        val before=runBlocking { repo.fingerprint() }
        val secret="Recovery secret · 12+ characters"
        val existing=context.filesDir.listFiles { file->file.name.startsWith("qa09-ime-")&&file.extension=="json" }!!.map { it.name }.toSet()
        try {
            openBackup()
            val field=ui.onNodeWithText(secret).performScrollTo()
            field.performTouchInput { click() };waitForKeyboard(true);field.assertIsFocused()
            field.performTextInput("Synthetic recovery 2026")
            instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);waitForKeyboard(false)
            field.assertIsFocused();ui.onNodeWithText("Backup & restore").assertIsDisplayed()
            scenario.onActivity { assertTrue("Control requires a focused app window",it.hasWindowFocus()) }
            field.performScrollTo().performTextClearance()
            assertEquals("",field.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text)
            var timeout:ComposeTimeoutException?=null
            try { waitForKeyboard(true) }catch(expected:ComposeTimeoutException) { timeout=expected }
            assertNotNull("Retained-focus semantic clearance unexpectedly requested the keyboard",timeout)
            val reportFile=context.filesDir.listFiles { file->file.name.startsWith("qa09-ime-")&&file.extension=="json"&&file.name !in existing }!!.single()
            val report=org.json.JSONObject(reportFile.readText())
            assertTrue(report.getBoolean("expectedVisible"));assertTrue(report.getBoolean("windowFocus"))
            assertEquals(0,report.getInt("imeBottom"));assertFalse(report.getBoolean("imeVisible"));assertEquals(1,report.getInt("focusedEditableCount"))
            check(java.io.File(context.filesDir,reportFile.nameWithoutExtension+".png").length()>0)
            field.assertIsFocused();field.performTouchInput { click() };waitForKeyboard(true)
            java.io.File(context.filesDir,reportFile.nameWithoutExtension+"-control.json").writeText(org.json.JSONObject().put("kind","controlled-hidden-focused-clearance").put("expected_timeout",timeout.toString()).put("physical_tap_restored_keyboard",true).put("database_fingerprint_unchanged_after_standard_setup",runBlocking { repo.fingerprint() }==before).toString(2))
        }finally { assertEquals("Keyboard control changed persisted data after standard setup",before,runBlocking { repo.fingerprint() }) }
    }
    @Test fun pendingCopyReviewAndRestartCancellationInFourModes() {
        val before=runBlocking { repo.snapshot().entries };val prior=runBlocking { repo.metadata(listOf("setting")) }
        val copy=com.saldovault.app.integration.PendingDriveBackup("2026-10-23T10:30:00Z",false,false,"a".repeat(64),"b".repeat(64))
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val suffix=java.util.UUID.randomUUID().toString().take(8)
        fun capture(name:String) {
            val bitmap=ui.stableNativeScreenshot(InstrumentationRegistry.getInstrumentation().uiAutomation)
            try { val out=java.io.File(context.filesDir,"qa09-pending/$suffix-${context.resources.configuration.fontScale}-$name.png");out.parentFile!!.mkdirs();out.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { bitmap.recycle() }
        }
        try {
            runBlocking { repo.setting("backupLastSuccess","") }
            scenario.onActivity { model.reviewBackup(copy) };openBackup()
            scenario.recreate()
            ui.waitUntil(10000){ui.onAllNodesWithText("Unfinished backup").fetchSemanticsNodes().size==1}
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme) }
                ui.waitUntil(30000){model.state.value?.setting("language","en")== (if(ar)"ar"else"en")&&model.state.value?.setting("theme","dark")==theme};ui.waitForIdle()
                val resume=if(ar)"استكمال النسخة"else"Resume backup"
                val restart=if(ar)"بدء نسخة جديدة"else"Start a new backup"
                val secret=if(ar)"سر الاستعادة · ١٢ حرفاً أو أكثر"else"Recovery secret · 12+ characters"
                val error=if(ar)"اكتب سر استعادة من ١٢ حرفاً على الأقل."else"Enter a recovery secret of at least 12 characters."
                ui.onNodeWithText(if(ar)"آخر نسخة: لا يوجد"else"Last backup: None").performScrollTo().assertIsDisplayed()
                ui.onNodeWithText(secret).performScrollTo().performTouchInput { click() }.performTextClearance()
                assertEquals("",ui.onNodeWithText(secret).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text)
                waitForKeyboard(true)
                ui.onNodeWithText(resume).performScrollTo().assertIsEnabled().performTouchInput { click() }
                try { ui.waitUntil(5000){ui.onAllNodesWithText(error).fetchSemanticsNodes().size==1} }
                catch(e:Throwable){capture("${if(ar)"ar"else"en"}-$theme-validation-failure");throw AssertionError("Missing inline error: "+ui.onRoot().printToString(),e)}
                ui.onNodeWithText(error).performScrollTo().assertIsDisplayed();assertEquals(BackupRun.IDLE,model.backupRun.value)
                ui.onNodeWithText(secret).performScrollTo().performTextInput(com.saldovault.core.BackupRecoveryKey.generate());ui.onNodeWithText(secret).performImeAction()
                waitForKeyboard(false)
                ui.onNodeWithText(error).assertDoesNotExist()
                val button=ui.onNodeWithTag("backup-restart").performScrollTo().assertIsDisplayed()
                assertTrue(button.fetchSemanticsNode().touchBoundsInRoot.height+0.5f>=48*context.resources.displayMetrics.density)
                capture("${if(ar)"ar"else"en"}-$theme-review")
                button.performTouchInput { click() }
                ui.onNodeWithText(if(ar)"بدء نسخة جديدة؟"else"Start a new backup?").assertIsDisplayed()
                capture("${if(ar)"ar"else"en"}-$theme-confirm")
                val warning=if(ar)"استبدل النسخة غير المكتملة على الهاتف ببياناتك الحالية دون تغيير سجلك. بعد التحقق من النسخة الجديدة تُحفظ أحدث ثلاث نسخ على Drive."else"Replace the unfinished copy on this phone with your current records. Your ledger stays unchanged. A verified new backup keeps the newest three Drive copies."
                val layouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                ui.onNodeWithText(warning).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult){it(layouts)}
                val layout=layouts.single()
                val observation=org.json.JSONObject().put("fullWarning",warning).put("width",layout.size.width).put("height",layout.size.height).put("paragraphHeight",layout.multiParagraph.height).put("overflow",layout.hasVisualOverflow).put("lastLineBottom",layout.getLineBottom(layout.lineCount-1))
                val report=java.io.File(context.filesDir,"qa09-pending/$suffix-${context.resources.configuration.fontScale}-${if(ar)"ar"else"en"}-$theme-layout.json")
                report.writeText(observation.toString(2))
                assertFalse("Restart warning is clipped",layout.hasVisualOverflow)
                fun actionBounds(text:String):androidx.compose.ui.geometry.Rect {
                    val node=ui.onNodeWithText(text).assertIsDisplayed().assertIsEnabled().fetchSemanticsNode()
                    val pos=node.positionOnScreen;val metrics=context.resources.displayMetrics
                    assertTrue(node.touchBoundsInRoot.height+0.5f>=48*metrics.density&&node.touchBoundsInRoot.width+0.5f>=48*metrics.density)
                    assertTrue(node.boundsInRoot.height+0.5f>=node.size.height&&node.boundsInRoot.width+0.5f>=node.size.width)
                    assertTrue(pos.x>=0&&pos.y>=0&&pos.x+node.size.width<=metrics.widthPixels+0.5f&&pos.y+node.size.height<=metrics.heightPixels+0.5f)
                    return node.touchBoundsInRoot
                }
                val cancelLabel=if(ar)"إلغاء"else"Cancel"
                val confirmLabel=if(ar)"بدء نسخة جديدة الآن"else"Start new backup"
                val cancelBounds=actionBounds(cancelLabel);val confirmBounds=actionBounds(confirmLabel)
                val overlap=cancelBounds.intersect(confirmBounds)
                assertTrue("Restart actions overlap",overlap.width<=0||overlap.height<=0)
                val body=ui.onNode(hasScrollAction() and hasAnyDescendant(hasText(warning)))
                val range=body.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange]
                var gestures=0
                while(range.value()+0.5f<range.maxValue()&&gestures<6) {
                    body.performTouchInput { swipeUp() };ui.waitForIdle();gestures++
                }
                assertTrue("Warning end not reachable by touch",range.value()+0.5f>=range.maxValue())
                if(gestures>0)capture("${if(ar)"ar"else"en"}-$theme-warning-end")
                val warningNode=ui.onNodeWithText(warning).fetchSemanticsNode();val viewport=body.fetchSemanticsNode()
                assertTrue("Warning last line remains below its viewport",warningNode.positionOnScreen.y+layout.getLineBottom(layout.lineCount-1)<=viewport.positionOnScreen.y+viewport.size.height+0.5f)
                actionBounds(cancelLabel);actionBounds(confirmLabel)
                report.writeText(observation.put("scrollGestures",gestures).put("scrollValue",range.value()).put("scrollMax",range.maxValue()).put("scrolled",gestures>0).put("lastLineReachable",true).put("actionsFullyVisibleAndDisjoint",true).toString(2))
                ui.onNodeWithText(if(ar)"إلغاء"else"Cancel").performTouchInput { click() }
                assertEquals(copy,model.pendingBackup.value);assertFalse(model.busy.value)
                val instrumentation=InstrumentationRegistry.getInstrumentation();val automation=instrumentation.uiAutomation
                automation.serviceInfo=automation.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
                fun focusedWindow(title:String):Boolean {
                    if(android.os.Build.VERSION.SDK_INT>=34)automation.clearCache()
                    val root=automation.rootInActiveWindow?:return false
                    val window=root.window?:return false
                    return root.packageName?.toString()==context.packageName&&window.isActive&&window.isFocused&&window.title?.toString()==title
                }
                fun focusedAction(name:String):Boolean {
                    if(android.os.Build.VERSION.SDK_INT>=34)automation.clearCache()
                    val focused=automation.rootInActiveWindow?.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT)?:return false
                    fun named(node:android.view.accessibility.AccessibilityNodeInfo):Boolean = node.text?.toString()==name||node.contentDescription?.toString()==name||(0 until node.childCount).any { node.getChild(it)?.let(::named)==true }
                    return focused.packageName?.toString()==context.packageName&&focused.isVisibleToUser&&focused.isClickable&&focused.isEnabled&&named(focused)
                }
                val dialogTitle=if(ar)"بدء نسخة جديدة؟"else"Start a new backup?"
                try {
                    ui.waitUntil(10000){focusedWindow(if(ar)"النسخ والاستعادة"else"Backup & restore")}
                    button.performScrollTo().performTouchInput { click() }
                    ui.waitUntil(10000){focusedWindow(dialogTitle)}
                    repeat(16) { if(!focusedAction(cancelLabel)){instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_TAB);ui.waitForIdle()} }
                    assertTrue("Native Tab did not focus restart Cancel",focusedAction(cancelLabel))
                }catch(failure:Throwable) {
                    runCatching {
                    val focus=automation.rootInActiveWindow?.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT)
                    java.io.File(context.filesDir,"qa09-pending/$suffix-${context.resources.configuration.fontScale}-${if(ar)"ar"else"en"}-$theme-tab-keyboard-focus.json").writeText(org.json.JSONObject().put("expected",cancelLabel).put("expectedWindow",dialogTitle).put("automationFlags",automation.serviceInfo.flags).put("failure",failure.toString()).put("focus",focus?.toString()).put("window",automation.rootInActiveWindow?.window?.toString()).toString(2))
                    automation.takeScreenshot()?.let { bitmap->try { java.io.File(context.filesDir,"qa09-pending/$suffix-${context.resources.configuration.fontScale}-${if(ar)"ar"else"en"}-$theme-tab-failure.png").outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { bitmap.recycle() } }
                    }.exceptionOrNull()?.let(failure::addSuppressed)
                    throw failure
                }
                instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_ENTER)
                ui.waitUntil(10000){ui.onAllNodesWithText(if(ar)"بدء نسخة جديدة؟"else"Start a new backup?").fetchSemanticsNodes().isEmpty()}
                assertEquals(copy,model.pendingBackup.value);assertFalse(model.busy.value)
                // The Activity window can regain focus after the dialog semantics disappear.
                try { ui.waitUntil(10000){focusedAction(restart)} }finally {
                capture("${if(ar)"ar"else"en"}-$theme-keyboard-return")
                if(android.os.Build.VERSION.SDK_INT>=34)automation.clearCache()
                val nativeFocus=automation.rootInActiveWindow?.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT)
                java.io.File(context.filesDir,"qa09-pending/$suffix-${context.resources.configuration.fontScale}-${if(ar)"ar"else"en"}-$theme-keyboard-focus.json").writeText(org.json.JSONObject().put("expected",restart).put("focusedNode",nativeFocus?.toString()).put("focusedParent",nativeFocus?.parent?.toString()).toString(2))
                android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("dumpsys activity top")).use { input->java.io.File(context.filesDir,"qa09-pending/$suffix-${context.resources.configuration.fontScale}-${if(ar)"ar"else"en"}-$theme-keyboard-native.txt").writeBytes(input.readBytes()) }
                }
                waitForKeyboard(false)
                assertTrue("Native keyboard cancellation lost the restart opener",focusedAction(restart))
                val backupNow=if(ar)"نسخ الآن"else"Back up now"
                instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_TAB)
                ui.waitUntil(10000){focusedAction(backupNow)}
                actionBounds(backupNow)
                capture("${if(ar)"ar"else"en"}-$theme-keyboard-next")
                report.writeText(observation.put("ordinaryKeyboardCancelVerified",true).put("ordinaryKeyboardOpenerRestored",true).put("ordinaryKeyboardNextBackupActionVerified",true).toString(2))
                scenario.onActivity { model.reviewBackup(copy.copy(damaged=true)) }
                ui.onNodeWithText(resume).performScrollTo().assertIsNotEnabled()
                scenario.onActivity { model.reviewBackup(copy) }
            }
            assertEquals(before,runBlocking { repo.snapshot().entries })
        }finally { scenario.onActivity { model.reviewBackup(null) };runBlocking { repo.setting("backupLastSuccess",prior.setting("backupLastSuccess","")) } }
    }
    @Test fun activeManualBackupCanBeCancelledAfterNavigationAndRecreation() {
        val before=runBlocking { repo.snapshot().entries }
        scenario.onActivity { model.startBackup {
            started.complete(Unit)
            try { awaitCancellation() }finally { finished.complete(Unit) }
        } }
        ui.waitUntil(10000){started.isCompleted&&model.busy.value}
        openBackup()
        ui.onNodeWithText("Cancel backup").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("nav-home").performClick();assertFalse(finished.isCompleted)
        openBackup();scenario.recreate()
        scenario.onActivity { assertSame(model,ViewModelProvider(it)[VaultModel::class.java]) }
        try { ui.waitUntil(10000){ui.onAllNodesWithText("Cancel backup").fetchSemanticsNodes().size==1} }
        catch(e:Exception){throw AssertionError("Cancel missing after recreation: "+ui.onRoot().printToString()+"\nUnmerged: "+ui.onRoot(useUnmergedTree=true).printToString(),e)}
        ui.onNodeWithText("Cancel backup").performScrollTo().assertIsDisplayed().performTouchInput { click() }
        ui.waitUntil(10000){finished.isCompleted&&!model.busy.value&&model.backupRun.value==BackupRun.IDLE}
        ui.onNodeWithText("Cancel backup").assertDoesNotExist()
        assertEquals(before,runBlocking { repo.snapshot().entries })
    }
    @Test fun stoppingStaysVisibleUntilBlockedWorkExitsInFourModes() {
        openBackup()
        val suffix=java.util.UUID.randomUUID().toString().take(8)
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val before=runBlocking { repo.snapshot().entries }
        val verifiedAt="2026-10-23T10:30:00Z"
        runBlocking { repo.setting("backupLastSuccess",verifiedAt) }
        fun capture(name:String) {
            ui.waitForIdle()
            val automatic=ui.mainClock.autoAdvance
            try {
                // Freeze only the progress animation while waiting for the native frame to settle.
                ui.mainClock.autoAdvance=false;ui.mainClock.advanceTimeByFrame();ui.waitForIdle()
                val bitmap=ui.stableNativeScreenshot(InstrumentationRegistry.getInstrumentation().uiAutomation)
                try {
                val out=java.io.File(context.filesDir,"qa09-controls/$suffix-${context.resources.configuration.fontScale}-$name.png")
                out.parentFile!!.mkdirs();out.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) }
                }finally { bitmap.recycle() }
            }finally { ui.mainClock.autoAdvance=automatic }
        }
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            val gate=java.util.concurrent.CountDownLatch(1)
            val entered=CompletableDeferred<Unit>();val done=CompletableDeferred<Unit>()
            val label=if(ar)"إلغاء النسخ"else"Cancel backup"
            val stopping=if(ar)"جارٍ إيقاف النسخ…"else"Stopping backup…"
            try {
                runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme) }
                ui.waitUntil(30000){model.state.value?.setting("language","en")== (if(ar)"ar"else"en")&&model.state.value?.setting("theme","dark")==theme}
                ui.waitForIdle()
                ui.onNodeWithText((if(ar)"آخر نسخة: "else"Last backup: ")+displayDateTime(java.time.Instant.parse(verifiedAt),requireNotNull(model.state.value).homeZone(),ar)).assertExists()
                scenario.onActivity { model.startBackup {
                    entered.complete(Unit)
                    try { check(gate.await(60,java.util.concurrent.TimeUnit.SECONDS));currentCoroutineContext().ensureActive() }finally { done.complete(Unit) }
                } }
                ui.waitUntil(10000){entered.isCompleted&&ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()}
                val button=ui.onNodeWithText(label).performScrollTo().assertIsDisplayed().assertIsEnabled()
                val bounds=button.fetchSemanticsNode().touchBoundsInRoot
                assertTrue("Cancel touch target below48dp",bounds.height+0.5f>=48*context.resources.displayMetrics.density)
                capture("${if(ar)"ar"else"en"}-$theme-running")
                button.performTouchInput { click() }
                ui.waitUntil(10000){ui.onAllNodesWithText(stopping).fetchSemanticsNodes().isNotEmpty()}
                ui.onNodeWithText(label).assertIsNotEnabled();assertFalse(done.isCompleted);assertTrue(model.busy.value)
                capture("${if(ar)"ar"else"en"}-$theme-stopping")
                gate.countDown()
                ui.waitUntil(10000){done.isCompleted&&!model.busy.value&&model.backupRun.value==BackupRun.IDLE}
                ui.onNodeWithText(label).assertDoesNotExist()
                capture("${if(ar)"ar"else"en"}-$theme-stopped")
                val stoppedLabel=if(ar)"توقف النسخ."else"Backup stopped."
                val firstDisplayed=ui.onNodeWithText(stoppedLabel).isDisplayed()
                val began=android.os.SystemClock.uptimeMillis();var stableAt=began
                var priorBounds:androidx.compose.ui.geometry.Rect?=null
                var fullyVisible=false;var lastGeometry=""
                try { ui.waitUntil(10000) {
                    val node=ui.onAllNodesWithText(stoppedLabel).fetchSemanticsNodes().singleOrNull()
                    val bounds=node?.boundsInRoot;val now=android.os.SystemClock.uptimeMillis()
                    val valid=node!=null&&node.size.height>0&&bounds!!.height+0.5f>=node.size.height&&bounds.width+0.5f>=node.size.width
                    if(bounds!=priorBounds||!valid){stableAt=now;priorBounds=bounds}
                    lastGeometry="position=${node?.positionOnScreen};clipped=$bounds;size=${node?.size}"
                    fullyVisible=valid&&now-stableAt>=100
                    fullyVisible
                } }finally {
                    val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
                    if(android.os.Build.VERSION.SDK_INT>=34)automation.clearCache()
                    val nativeFocus=automation.rootInActiveWindow?.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT)
                    val focused=ui.onAllNodes(isFocused(),useUnmergedTree=true).fetchSemanticsNodes().map { it.config.toString() }
                    val scrolls=ui.onAllNodes(hasScrollAction()).fetchSemanticsNodes().map { node->if(node.config.contains(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange))node.config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].let { "value=${it.value()},max=${it.maxValue()},bounds=${node.boundsInRoot}" }else"horizontal" }
                    var nativeViewFocus=""
                    scenario.onActivity { activity->nativeViewFocus="touchMode=${activity.window.decorView.isInTouchMode};focus=${activity.currentFocus};touchFocusable=${activity.currentFocus?.isFocusableInTouchMode}" }
                    java.io.File(context.filesDir,"qa09-controls/$suffix-${context.resources.configuration.fontScale}-${if(ar)"ar"else"en"}-$theme-stopped-observation.json").writeText(org.json.JSONObject().put("firstDisplayed",firstDisplayed).put("modelStopped",model.backupStopped.value).put("fontScale",context.resources.configuration.fontScale).put("fullyVisible",fullyVisible).put("readinessMilliseconds",android.os.SystemClock.uptimeMillis()-began).put("geometry",lastGeometry).put("testScrollOrFocusActions",0).put("nativeInputFocus",nativeFocus?.toString()).put("nativeInputDescription",nativeFocus?.contentDescription?.toString()).put("nativeViewFocus",nativeViewFocus).put("composeInputFocus",org.json.JSONArray(focused)).put("scrolls",org.json.JSONArray(scrolls)).toString(2))
                }
                capture("${if(ar)"ar"else"en"}-$theme-stopped-ready")
                ui.onNodeWithText(stoppedLabel).assertIsDisplayed()
                assertEquals("Stopping must preserve an already recorded result",verifiedAt,runBlocking { repo.metadata(listOf("setting")).setting("backupLastSuccess","") })
                scenario.onActivity { model.startBackup { } }
                ui.waitUntil(10000){!model.busy.value&&model.backupRun.value==BackupRun.IDLE&&!model.backupStopped.value}
                ui.onNodeWithText(if(ar)"توقف النسخ."else"Backup stopped.").assertDoesNotExist()
                scenario.onActivity { model.startBackup { throw CancellationException("Synthetic cancellation without a stop request") } }
                ui.waitUntil(10000){!model.busy.value&&model.backupRun.value==BackupRun.IDLE&&!model.backupStopped.value}
                ui.onNodeWithText(if(ar)"توقف النسخ."else"Backup stopped.").assertDoesNotExist()
                assertEquals(verifiedAt,runBlocking { repo.metadata(listOf("setting")).setting("backupLastSuccess","") })
            }finally {
                gate.countDown();scenario.onActivity { model.cancelBackup() }
                if(entered.isCompleted)runBlocking { withTimeout(10000){done.await()} }
            }
        }
        assertEquals(before,runBlocking { repo.snapshot().entries })
    }
    @Test fun missingConnectionKeepsCloudActionsOnNativePageInFourModes() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val account=runBlocking { repo.dao.document("device:driveAccount") };val connected=runBlocking { repo.dao.document("setting:driveConnected") }
        val prior=runBlocking { repo.metadata(listOf("setting")) };val before=runBlocking { repo.snapshot().entries }
        val suffix=java.util.UUID.randomUUID().toString().take(8)
        try {
            runBlocking { repo.dao.deleteDocument("device:driveAccount");repo.setting("driveConnected","true") }
            scenario.recreate()
            ui.waitUntil(30000){ui.onAllNodesWithTag("nav-more").fetchSemanticsNodes().isNotEmpty()}
            openBackup()
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme) }
                ui.waitUntil(30000){model.state.value?.setting("language","en")== (if(ar)"ar"else"en")&&model.state.value?.setting("theme","dark")==theme};ui.waitForIdle()
                val secret=if(ar)"سر الاستعادة · ١٢ حرفاً أو أكثر"else"Recovery secret · 12+ characters"
                ui.onNodeWithText(secret).performScrollTo().performTextReplacement(com.saldovault.core.BackupRecoveryKey.generate());ui.onNodeWithText(secret).performImeAction();waitForKeyboard(false)
                val message=if(ar)"اربط Google Drive أولاً لاستخدام النسخ السحابية."else"Connect Google Drive before using cloud backups."
                fun checkGuidance(label:String,capture:Boolean=false,dialog:Boolean=false) {
                    val action=ui.onNodeWithText(label)
                    (if(dialog)action else action.performScrollTo()).assertIsEnabled().performTouchInput { click() }
                    ui.waitUntil(10000){ui.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty()&&!model.busy.value}
                    ui.onNodeWithText(message).assertIsDisplayed();assertEquals(BackupRun.IDLE,model.backupRun.value)
                    if(capture) {
                        val bitmap=ui.stableNativeScreenshot(InstrumentationRegistry.getInstrumentation().uiAutomation)
                        try { val file=java.io.File(context.filesDir,"qa09-connect/$suffix-${context.resources.configuration.fontScale}-${if(ar)"ar"else"en"}-$theme.png");file.parentFile!!.mkdirs();file.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { bitmap.recycle() }
                    }
                    ui.onNodeWithText(if(ar)"إغلاق"else"Dismiss").performTouchInput { click() };ui.waitUntil(10000){model.message.value==null}
                }
                checkGuidance(if(ar)"نسخ الآن"else"Back up now")
                checkGuidance(if(ar)"عرض نسخ Drive"else"Find Drive copies",capture=true)
                scenario.onActivity { model.reviewBackup(com.saldovault.app.integration.PendingDriveBackup(null,null,false,"synthetic","revision")) }
                checkGuidance(if(ar)"استكمال النسخة"else"Resume backup")
                ui.onNodeWithTag("backup-restart").performScrollTo().performTouchInput { click() }
                checkGuidance(if(ar)"بدء نسخة جديدة الآن"else"Start new backup",dialog=true)
                scenario.onActivity { model.reviewBackup(null) }
                val enable=if(ar)"تفعيل النسخ المجدول"else"Enable scheduled backup"
                if(ui.onAllNodesWithText(enable).fetchSemanticsNodes().isEmpty())ui.onNodeWithText(if(ar)"النسخ التلقائي والخيارات"else"Automatic backup & options").performScrollTo().performClick()
                checkGuidance(enable)
            }
            assertEquals(before,runBlocking { repo.snapshot().entries })
        }finally {
            scenario.onActivity { model.reviewBackup(null) }
            runBlocking { repo.db.withTransaction {
                if(account==null)repo.dao.deleteDocument("device:driveAccount")else repo.dao.document(account)
                if(connected==null)repo.dao.deleteDocument("setting:driveConnected")else repo.dao.document(connected)
                repo.setting("language",prior.setting("language","en"));repo.setting("theme",prior.setting("theme","dark"))
            } }
        }
    }
    @Test fun changedBackupChoicesShowLocalizedReviewGuidanceInFourModes() {
        val before=runBlocking { repo.snapshot().entries };val prior=runBlocking { repo.metadata(listOf("setting")) }
        val context=InstrumentationRegistry.getInstrumentation().targetContext;val suffix=java.util.UUID.randomUUID().toString().take(8)
        try {
            openBackup()
            for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
                runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme) }
                ui.waitUntil(30000){model.state.value?.setting("language","en")== (if(ar)"ar"else"en")&&model.state.value?.setting("theme","dark")==theme};ui.waitForIdle()
                val message=if(ar)"تغيرت البيانات أو خيارات النسخ. راجع النسخة قبل المحاولة مجدداً."else"Records or backup choices changed. Review the backup before trying again."
                scenario.onActivity { model.execute { throw com.saldovault.app.integration.BackupPrivacyChanged() } }
                ui.waitUntil(10000){ui.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty()}
                ui.onNodeWithText(message).assertIsDisplayed()
                val bitmap=ui.stableNativeScreenshot(InstrumentationRegistry.getInstrumentation().uiAutomation)
                try { val file=java.io.File(context.filesDir,"qa09-privacy/$suffix-${context.resources.configuration.fontScale}-${if(ar)"ar"else"en"}-$theme.png");file.parentFile!!.mkdirs();file.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { bitmap.recycle() }
                ui.onNodeWithText(if(ar)"إغلاق"else"Dismiss").performClick()
                ui.waitUntil(10000){model.message.value==null&&!model.busy.value}
            }
            assertEquals(before,runBlocking { repo.snapshot().entries })
        }finally { runBlocking { repo.setting("language",prior.setting("language","en"));repo.setting("theme",prior.setting("theme","dark")) } }
    }
}
