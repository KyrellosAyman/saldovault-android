package com.saldovault.app

import android.app.NotificationManager
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.VaultJobs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Explicit synthetic, read-only language audit; settings are restored before activity teardown. */
class LocalizationFeedbackTest {
    @get:Rule val ui=createEmptyComposeRule()
    @get:Rule val testName=org.junit.rules.TestName()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<MainActivity>
    private lateinit var model:VaultModel
    private lateinit var prior:Map<String,DocumentRow?>
    private lateinit var original:String
    private lateinit var folder:File
    private val keys=listOf("language","theme","privacyScreen","appLock","backupLastError","backupRetentionError","captureAttention")
    @Before fun setup()=runBlocking {
        check(Build.HARDWARE in listOf("ranchu","goldfish")&&context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        withTimeout(20000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        repo.seed()
        prior=keys.associateWith { repo.dao.document("setting:$it") };original=repo.fingerprint()
        val label=requireNotNull(InstrumentationRegistry.getArguments().getString("evaluationLabel"))
        require(Regex("[a-z0-9-]{1,24}").matches(label))
        folder=File(context.filesDir,"qa-f02/$label/feedback/${testName.methodName}")
        check(!folder.exists());check(folder.mkdirs())
        repo.setting("privacyScreen","false");repo.setting("appLock","false")
        scenario=ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
        ui.waitUntil(30000){model.state.value!=null&&ui.onAllNodesWithTag("nav-more").fetchSemanticsNodes().isNotEmpty()}
    }
    @After fun close()=runBlocking {
        context.getSystemService(NotificationManager::class.java).cancel("qa-f02-reminder".hashCode())
        if(::prior.isInitialized) {
            repo.db.withTransaction { prior.forEach { (key,row)->if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) } }
            assertEquals("Language audit changed persisted records",original,repo.fingerprint())
            File(folder,"preservation.json").writeText(JSONObject().put("fingerprintBefore",original).put("fingerprintAfter",repo.fingerprint()).toString(2))
        }
        if(::scenario.isInitialized)scenario.close()
    }
    private fun mode(ar:Boolean,theme:String) {
        runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme) }
        try { ui.waitUntil(10000){model.state.value?.let { it.setting("language","en")==if(ar)"ar"else"en" }==true&&model.state.value?.setting("theme","dark")==theme} }
        catch(error:Throwable) {
            val saved=runBlocking { repo.snapshot() }
            File(folder,"mode-timeout.json").writeText(JSONObject().put("expectedLanguage",if(ar)"ar"else"en").put("expectedTheme",theme)
                .put("storedLanguage",saved.setting("language","en")).put("storedTheme",saved.setting("theme","dark"))
                .put("observedLanguage",model.state.value?.setting("language","en")).put("observedTheme",model.state.value?.setting("theme","dark")).put("busy",model.busy.value).toString(2))
            capture("mode-timeout");throw error
        }
        ui.waitForIdle()
    }
    private fun capture(name:String) {
        val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        try { File(folder,"$name.png").outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() }
        File(folder,"$name.txt").writeText(ui.onAllNodes(isRoot(),useUnmergedTree=true).printToString(maxDepth=40))
    }
    @Test fun pendingFailureUsesTheLanguageAtCompletionAndHidesInput() {
        for(ar in listOf(true,false)) {
            mode(!ar,"dark")
            val started=CompletableDeferred<Unit>();val finish=CompletableDeferred<Unit>()
            scenario.onActivity { model.execute { started.complete(Unit);finish.await();throw IllegalArgumentException("Text 'private merchant 1234.56' could not be parsed at index 0") } }
            runBlocking { started.await() }
            mode(ar,"dark");finish.complete(Unit)
            val expected=if(ar)"تحقق من البيانات وحاول مجدداً."else"Check the details and try again."
            ui.waitUntil(10000){model.message.value==expected}
            ui.onNodeWithText(expected).assertIsDisplayed()
            ui.onAllNodesWithText("private merchant",substring=true).assertCountEquals(0)
            capture("pending-${if(ar)"ar"else"en"}")
            ui.onNodeWithText(if(ar)"إغلاق"else"Dismiss").performClick()
            ui.waitUntil(10000){model.message.value==null}
        }
    }
    @Test fun pendingCustomFailureUsesLanguageAfterLeavingItsPage() {
        for(ar in listOf(true,false)) {
            mode(!ar,"dark")
            ui.onNodeWithTag("nav-more").performClick()
            ui.onNodeWithText(if(!ar)"النسخ والاستعادة"else"Backup & restore").performScrollTo().performClick()
            val started=CompletableDeferred<Unit>();val finish=CompletableDeferred<Unit>()
            scenario.onActivity { model.execute(failureMessage={error,currentArabic->csvImportFeedback(error.message,currentArabic)}) { started.complete(Unit);finish.await();throw IllegalArgumentException("Unclosed quoted CSV field") } }
            runBlocking { started.await() }
            ui.onNodeWithContentDescription(if(!ar)"الإعدادات"else"Settings").performClick()
            mode(ar,"dark");finish.complete(Unit)
            ui.waitUntil(10000){model.message.value!=null&&!model.busy.value}
            capture("custom-${if(ar)"ar"else"en"}")
            val expected=if(ar)"يوجد حقل في ملف CSV بعلامة اقتباس غير مغلقة."else"Unclosed quoted CSV field"
            assertEquals(expected,model.message.value)
            ui.onNodeWithText(expected).assertIsDisplayed()
            ui.onNodeWithText(if(ar)"إغلاق"else"Dismiss").performClick()
            ui.waitUntil(10000){model.message.value==null}
        }
    }
    @Test fun savedWorkerFeedbackUsesCurrentLanguageAndNeverShowsDiagnostics() {
        val raw="java.io.IOException: /private/merchant-1234.56 token=secret"
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(ar,theme)
            runBlocking { repo.setting("backupLastError",raw);repo.setting("backupRetentionError",raw) }
            ui.waitUntil(10000){model.state.value?.let { it.setting("backupLastError","")==raw&&it.setting("backupRetentionError","")==raw }==true}
            ui.onNodeWithTag("nav-more").performClick()
            ui.onNodeWithText(if(ar)"النسخ والاستعادة"else"Backup & restore").performScrollTo().performClick()
            val expected=if(ar)"تعذر التحقق من أحدث نسخة. راجع الاتصال وحاول النسخ مجدداً."else"The latest backup could not be verified. Check your connection and try backing up again."
            ui.onNodeWithText(expected).performScrollTo().assertIsDisplayed()
            ui.onAllNodesWithText(raw).assertCountEquals(0)
            capture("backup-${if(ar)"ar"else"en"}-$theme")
            ui.onNodeWithText(if(ar)"النسخ التلقائي والخيارات"else"Automatic backup & options").performScrollTo().performClick()
            val retention=if(ar)"تعذر إكمال تنظيف النسخ الاحتياطية. راجع النسخ المحفوظة قبل المحاولة مجدداً."else"Backup cleanup could not finish. Review your saved copies before trying again."
            ui.onNodeWithText(retention).performScrollTo().assertIsDisplayed()
            capture("retention-${if(ar)"ar"else"en"}-$theme")
            assertEquals(raw,runBlocking { repo.snapshot().setting("backupLastError","") })
            assertEquals(raw,runBlocking { repo.snapshot().setting("backupRetentionError","") })
        }
    }
    @Test fun reminderChannelAndNotificationFollowCurrentAppLanguage()=runBlocking {
        val manager=context.getSystemService(NotificationManager::class.java)
        check(manager.areNotificationsEnabled())
        for(ar in listOf(false,true,false)) {
            mode(ar,"dark")
            VaultJobs.notice(context,"qa-f02-reminder","Backup needs attention","Open SaldoVault to reconnect Google Drive")
            assertEquals(if(ar)"التذكيرات المالية"else"Financial reminders",manager.getNotificationChannel("finance").name.toString())
            ui.waitUntil(10000){manager.activeNotifications.any { it.id=="qa-f02-reminder".hashCode()&&it.notification.extras.getString("android.title")==if(ar)"تحتاج النسخة الاحتياطية إلى مراجعة"else"Backup needs attention" }}
            val notice=manager.activeNotifications.single { it.id=="qa-f02-reminder".hashCode() }.notification
            assertEquals(if(ar)"تحتاج النسخة الاحتياطية إلى مراجعة"else"Backup needs attention",notice.extras.getString("android.title"))
            assertEquals(if(ar)"افتح SaldoVault لإعادة ربط Google Drive"else"Open SaldoVault to reconnect Google Drive",notice.extras.getString("android.text"))
        }
        manager.cancel("qa-f02-reminder".hashCode())
    }
}
