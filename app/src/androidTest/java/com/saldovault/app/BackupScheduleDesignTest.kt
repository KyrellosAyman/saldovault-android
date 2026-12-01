package com.saldovault.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.*
import com.saldovault.app.data.*
import com.saldovault.app.integration.BackupWorker
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Existing synthetic wallet and delayed owned work; no Google or permission changes. */
class BackupScheduleDesignTest {
    @get:Rule(order=0) val preimage=BackupFixturePreimage()
    @get:Rule(order=1) val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val work get()=WorkManager.getInstance(context)
    private lateinit var scenario:ActivityScenario<MainActivity>
    private lateinit var model:VaultModel
    private val runId=UUID.randomUUID().toString()
    private val observations=JSONArray()
    private val keyboardFrames=JSONArray()
    private fun tr(ar:Boolean,en:String,arabic:String)=if(ar)arabic else en
    @Before fun prepare() {
        assertEquals("7b6a1ecb0ecd956aea204c1cfd580efe848232a301e63cf13f593990c05b38cf",runBlocking { repo.fingerprint() })
        runBlocking { repo.setting("language","en");repo.setting("theme","dark");repo.setting("appLock","false");repo.setting("privacyScreen","false") }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
        instrumentation.uiAutomation.serviceInfo=instrumentation.uiAutomation.serviceInfo.apply { flags=flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        ui.waitUntil(30000){ui.onAllNodesWithTag("nav-more").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("nav-more").performClick()
        ui.onNodeWithText("Backup & restore").performScrollTo().performClick()
        ui.onNodeWithText("Automatic backup & options").performScrollTo().performClick()
    }
    @After fun close() { if(::scenario.isInitialized)scenario.close() }
    private fun observed(block:()->Unit) {
        try { block() }catch(failure:Throwable) {
            runCatching {
                val automation=instrumentation.uiAutomation
                val root=automation.rootInActiveWindow
                val record=JSONObject().put("failure",failure.toString()).put("fontScale",context.resources.configuration.fontScale).put("serviceFlags",automation.serviceInfo.flags).put("root",root?.toString()).put("nativeInputFocus",root?.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT)?.toString()).put("keyboardFrames",keyboardFrames).put("modeObservations",observations)
                scenario.onActivity { record.put("windowFocused",it.hasWindowFocus()).put("nativeViewFocus",it.currentFocus?.toString()).put("imeBottom",androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)?.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime())?.bottom) }
                val folder=File(context.filesDir,"qa-f25-design").apply { mkdirs() }
                automation.takeScreenshot()?.let { image->try { File(folder,"$runId-${context.resources.configuration.fontScale}-failure.png").outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) } }finally { image.recycle() } }
                File(folder,"$runId-${context.resources.configuration.fontScale}-failure.json").writeText(record.toString(2))
            }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }
    }
    private fun mode(ar:Boolean,theme:String) {
        runBlocking { repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme) }
        ui.waitUntil(30000){model.state.value?.let { it.setting("language","en")== (if(ar)"ar"else"en")&&it.setting("theme","dark")==theme }==true}
        ui.waitForIdle()
    }
    private fun enqueue(generation:String,days:Long,tag:String="drive-start:$generation"):UUID {
        val request=OneTimeWorkRequestBuilder<BackupWorker>().addTag(tag).setInputData(workDataOf("generation" to generation,"scheduledAt" to System.currentTimeMillis()+TimeUnit.DAYS.toMillis(days))).setInitialDelay(days,TimeUnit.DAYS).build()
        preimage.ownWork(request.id)
        work.enqueueUniqueWork("drive-backup",ExistingWorkPolicy.REPLACE,request).result.get(10,TimeUnit.SECONDS)
        return request.id
    }
    private fun capture(ar:Boolean,theme:String,stage:String) {
        val image=ui.stableNativeScreenshot(instrumentation.uiAutomation)
        try {
            val file=File(context.filesDir,"qa-f25-design/$runId-${context.resources.configuration.fontScale}-${if(ar)"ar"else"en"}-$theme-$stage.png")
            file.parentFile!!.mkdirs();check(!file.exists())
            file.outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) }
        }finally { image.recycle() }
    }
    private fun geometry(node:SemanticsNodeInteraction):JSONObject {
        val target=node.fetchSemanticsNode()
        val scroll=ui.onAllNodes(hasScrollAction()).fetchSemanticsNodes().single { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
        val position=target.positionOnScreen;val viewport=scroll.boundsInRoot
        val valid=target.size.width>0&&target.size.height>0&&target.boundsInRoot.width+0.5f>=target.size.width&&target.boundsInRoot.height+0.5f>=target.size.height&&position.y>=scroll.positionOnScreen.y-0.5f&&position.y+target.size.height<=scroll.positionOnScreen.y+scroll.size.height+0.5f
        var ime=0;scenario.onActivity { ime=androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)?.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime())?.bottom?:0 }
        val imeWindows=instrumentation.uiAutomation.windows.count { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        return JSONObject().put("position",position.toString()).put("size",target.size.toString()).put("clipped",target.boundsInRoot.toString()).put("viewport",viewport.toString()).put("valid",valid).put("imeBottom",ime).put("imeWindows",imeWindows).put("signature","$position/${target.size}/${target.boundsInRoot}/$viewport/$ime/$imeWindows")
    }
    private fun whole(node:SemanticsNodeInteraction)=geometry(node).also { assertTrue("Target clipped or outside viewport: $it",it.getBoolean("valid")) }
    private fun keyboardFrame(node:SemanticsNodeInteraction,imeShown:Boolean=false):JSONObject {
        var signature="";var stableAt=android.os.SystemClock.uptimeMillis();var result=JSONObject()
        ui.waitUntil(15000) {
            result=geometry(node);val next=result.getString("signature");val now=android.os.SystemClock.uptimeMillis()
            val valid=result.getBoolean("valid")&&if(imeShown)result.getInt("imeBottom")>0&&result.getInt("imeWindows")==1 else result.getInt("imeBottom")==0&&result.getInt("imeWindows")==0
            if(next!=signature){keyboardFrames.put(result);signature=next;stableAt=now}
            if(!valid)stableAt=now
            valid&&now-stableAt>=300
        }
        return result
    }
    private fun saveObservations()=File(context.filesDir,"qa-f25-design/$runId-${context.resources.configuration.fontScale}-result.json").writeText(observations.toString(2))
    private fun choose(ar:Boolean,value:String) {
        val control=ui.onNodeWithContentDescription(tr(ar,"Backup frequency","تكرار النسخ"))
        if(control.fetchSemanticsNode().config[SemanticsProperties.StateDescription]!=value) {
            control.performScrollTo().performTouchInput { click() }
            ui.onNodeWithText(value).performClick();ui.waitForIdle()
        }
    }
    private fun hideKeyboard() {
        scenario.onActivity { androidx.core.view.WindowCompat.getInsetsController(it.window,it.window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime()) }
        ui.waitUntil(15000){var hidden=false;scenario.onActivity { hidden=androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())!=true };hidden&&instrumentation.uiAutomation.windows.none { it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }}
        ui.waitForIdle()
    }
    @Test fun defaultScheduleShowsNextRunAndOptionalIntervalInFourModes()=observed {
        val generation=UUID.randomUUID().toString()
        val id=enqueue(generation,3)
        runBlocking { repo.setting("backupGeneration",generation);repo.setting("backupEnabled","true");repo.setting("backupLastError","") }
        val info=requireNotNull(work.getWorkInfoById(id).get(10,TimeUnit.SECONDS));assertEquals(WorkInfo.State.ENQUEUED,info.state);assertTrue(info.nextScheduleTimeMillis in 1 until Long.MAX_VALUE)
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(ar,theme)
            val modeObservation=JSONObject().put("language",if(ar)"ar"else"en").put("theme",theme).put("fontScale",context.resources.configuration.fontScale)
            observations.put(modeObservation)
            ui.waitUntil(10000){model.state.value?.setting("backupGeneration","")==generation}
            val interval=tr(ar,"Every N periods","كل عدد من الفترات")
            val custom=tr(ar,"Custom interval","فاصل مخصص")
            val customNode=ui.onNodeWithText(custom)
            if(ui.onAllNodesWithText(custom).fetchSemanticsNodes().isNotEmpty()&&customNode.fetchSemanticsNode().config[SemanticsProperties.ToggleableState]==androidx.compose.ui.state.ToggleableState.On)customNode.performScrollTo().performTouchInput { click() }
            choose(ar,tr(ar,"Daily","يومي"))
            ui.onNodeWithText(tr(ar,"Wi-Fi only","واي فاي فقط")).performScrollTo();capture(ar,theme,"overview")
            ui.onNodeWithText(interval).assertDoesNotExist()
            customNode.performScrollTo().assertIsOff()
            val expected=tr(ar,"Next eligible run: ","أقرب تشغيل متاح: ")+displayDateTime(Instant.ofEpochMilli(info.nextScheduleTimeMillis),ZoneId.of("Africa/Cairo"),ar)+" · "+timeZoneLabel(ZoneId.of("Africa/Cairo"),ar)
            val next=ui.onNodeWithText(expected)
            ui.waitUntil(10000){ui.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty()};next.performScrollTo().assertIsDisplayed();val nextBounds=whole(next);capture(ar,theme,"next")
            val notifications=context.getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()
            if(!notifications)ui.onNodeWithText(tr(ar,"Notifications are off. Backup status stays on this page.","التنبيهات متوقفة. تظل حالة النسخ ظاهرة في هذه الصفحة.")).performScrollTo().assertIsDisplayed()
            customNode.performScrollTo().performTouchInput { click() }
            ui.onNodeWithText(interval).performScrollTo().performTextReplacement("2")
            customNode.performScrollTo().performTouchInput { click() };ui.onNodeWithText(interval).assertDoesNotExist()
            customNode.performScrollTo().performTouchInput { click() };ui.onNodeWithText(interval).assertTextContains("1")
            val inputModeSetup=JSONObject()
            modeObservation.put("inputModeSetup",inputModeSetup)
            scenario.onActivity { activity->
                inputModeSetup.put("touchModeBefore",activity.window.decorView.isInTouchMode)
                inputModeSetup.put("requestFocusFromTouch",activity.window.decorView.requestFocusFromTouch())
                inputModeSetup.put("touchModeAfter",activity.window.decorView.isInTouchMode)
            }
            ui.waitForIdle();customNode.performScrollTo()
            val alreadyFocused=customNode.fetchSemanticsNode().config.getOrElse(SemanticsProperties.Focused){false}
            inputModeSetup.put("alreadyFocused",alreadyFocused)
            if(!alreadyFocused)customNode.performSemanticsAction(SemanticsActions.RequestFocus) { inputModeSetup.put("requestFocusAccepted",it.invoke()) }
            customNode.assertIsFocused()
            val window=checkNotNull(instrumentation.uiAutomation.rootInActiveWindow?.window)
            check(window.isActive&&window.isFocused)
            instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_TAB)
            ui.waitForIdle();ui.onNodeWithText(interval).assertIsFocused();val keyboardBounds=keyboardFrame(ui.onNodeWithText(interval),imeShown=true);capture(ar,theme,"keyboard-next")
            assertEquals(keyboardBounds.getString("signature"),geometry(ui.onNodeWithText(interval)).getString("signature"))
            instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_TAB)
            ui.waitForIdle();val wifiControl=ui.onNodeWithText(tr(ar,"Wi-Fi only","واي فاي فقط"));wifiControl.assertIsFocused()
            hideKeyboard();val exitBounds=keyboardFrame(wifiControl)
            modeObservation.put("ordinaryTabExitToWifi",true).put("exitBounds",exitBounds)
            customNode.performScrollTo().performTouchInput { click() }
            choose(ar,tr(ar,"Weekly","أسبوعي"));val weekday=ui.onNodeWithContentDescription(tr(ar,"Weekday","اليوم"));weekday.performScrollTo().assertIsDisplayed();whole(weekday);capture(ar,theme,"weekly")
            choose(ar,tr(ar,"Monthly","شهري"));val day=ui.onNodeWithText(tr(ar,"Day of month","اليوم من الشهر"));day.performScrollTo().assertIsDisplayed();whole(day);capture(ar,theme,"monthly")
            modeObservation.put("queuedWork",id.toString()).put("nextScheduleTimeMillis",info.nextScheduleTimeMillis).put("notificationsEnabled",notifications).put("nextBounds",nextBounds).put("keyboardBounds",keyboardBounds).put("ordinarySingleTabToInterval",true).put("defaultIntervalHidden",true).put("customOffResetsOne",true)
            choose(ar,tr(ar,"Daily","يومي"))
        }
        saveObservations()
    }
    @Test fun scheduleValidationStaysLocalInFourModes()=observed {
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(ar,theme);scenario.onActivity { model.clearMessage() }
            val secret=ui.onNodeWithText(tr(ar,"Recovery secret · 12+ characters","سر الاستعادة · ١٢ حرفاً أو أكثر"))
            secret.performScrollTo().performTextReplacement(com.saldovault.core.BackupRecoveryKey.generate());hideKeyboard()
            val time=ui.onNodeWithText(tr(ar,"Time · HH:mm · ","الوقت · ساعة:دقيقة · ")+timeZoneLabel(ZoneId.of("Africa/Cairo"),ar))
            val enable=ui.onNodeWithText(tr(ar,"Enable scheduled backup","تفعيل النسخ المجدول"))
            val error=tr(ar,"Check the backup time, interval and day.","تحقق من وقت النسخ والتكرار واليوم.")
            val guidance=tr(ar,"Connect Google Drive before using cloud backups.","اربط Google Drive أولاً لاستخدام النسخ السحابية.")
            time.performScrollTo().performTextReplacement("25:99");hideKeyboard();enable.performScrollTo().performTouchInput { click() }
            ui.waitUntil(10000){ui.onAllNodesWithText(error).fetchSemanticsNodes().isNotEmpty()}
            keyboardFrame(enable);whole(ui.onNodeWithText(error));capture(ar,theme,"invalid-time")
            ui.onNodeWithText(guidance).assertDoesNotExist();assertFalse(model.busy.value)
            time.performScrollTo().performTextReplacement(if(ar)"٠٢:٠٠"else"02:00");hideKeyboard()
            val custom=ui.onNodeWithText(tr(ar,"Custom interval","فاصل مخصص"))
            if(custom.fetchSemanticsNode().config[SemanticsProperties.ToggleableState]==androidx.compose.ui.state.ToggleableState.Off)custom.performScrollTo().performTouchInput { click() }
            val interval=ui.onNodeWithText(tr(ar,"Every N periods","كل عدد من الفترات"))
            interval.performScrollTo().performTextReplacement("0");hideKeyboard();enable.performScrollTo().performTouchInput { click() }
            ui.waitUntil(10000){ui.onAllNodesWithText(error).fetchSemanticsNodes().isNotEmpty()};keyboardFrame(enable);whole(ui.onNodeWithText(error));capture(ar,theme,"invalid-interval")
            ui.onNodeWithText(guidance).assertDoesNotExist();assertFalse(model.busy.value)
            interval.performScrollTo().performTextReplacement(if(ar)"٢"else"2");hideKeyboard();enable.performScrollTo().performTouchInput { click() }
            ui.waitUntil(10000){ui.onAllNodesWithText(guidance).fetchSemanticsNodes().isNotEmpty()};ui.onNodeWithText(guidance).assertIsDisplayed();capture(ar,theme,"connection-guidance")
            assertTrue(work.getWorkInfosForUniqueWork("drive-backup").get(10,TimeUnit.SECONDS).none { !it.state.isFinished })
            observations.put(JSONObject().put("language",if(ar)"ar"else"en").put("theme",theme).put("fontScale",context.resources.configuration.fontScale).put("invalidTimeStayedLocal",true).put("zeroIntervalStayedLocal",true).put("normalizedDigitsReachedConnectionGuard",true).put("noWorkCreated",true))
        }
        saveObservations()
    }
    @Test fun queuedStatusRejectsStaleAndFinishedWorkInFourModes()=observed {
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(ar,theme)
            val generation=UUID.randomUUID().toString();val stale=UUID.randomUUID().toString()
            val current=OneTimeWorkRequestBuilder<BackupWorker>().addTag("drive-following:$generation:123").setInputData(workDataOf("generation" to generation)).setInitialDelay(3,TimeUnit.DAYS).build()
            val old=OneTimeWorkRequestBuilder<BackupWorker>().addTag("drive-start:$stale").setInputData(workDataOf("generation" to stale)).setInitialDelay(1,TimeUnit.DAYS).build()
            preimage.ownWork(current.id);preimage.ownWork(old.id)
            work.enqueueUniqueWork("drive-backup",ExistingWorkPolicy.REPLACE,listOf(current,old)).result.get(10,TimeUnit.SECONDS)
            runBlocking { repo.setting("backupGeneration",generation);repo.setting("backupEnabled","true") }
            val next=requireNotNull(work.getWorkInfoById(current.id).get(10,TimeUnit.SECONDS)).nextScheduleTimeMillis
            val expected=tr(ar,"Next eligible run: ","أقرب تشغيل متاح: ")+displayDateTime(Instant.ofEpochMilli(next),ZoneId.of("Africa/Cairo"),ar)+" · "+timeZoneLabel(ZoneId.of("Africa/Cairo"),ar)
            ui.waitUntil(10000){ui.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty()};ui.onNodeWithText(expected).performScrollTo();whole(ui.onNodeWithText(expected));capture(ar,theme,"generation-current")
            runBlocking { repo.setting("backupGeneration",UUID.randomUUID().toString()) }
            val checking=tr(ar,"Checking the next backup…","جارٍ التحقق من النسخ التالي…")
            ui.waitUntil(10000){ui.onAllNodesWithText(checking).fetchSemanticsNodes().isNotEmpty()};ui.onNodeWithText(checking).performScrollTo();capture(ar,theme,"generation-unknown");ui.onNodeWithText(expected).assertDoesNotExist()
            runBlocking { repo.setting("backupGeneration",generation) };work.cancelUniqueWork("drive-backup").result.get(10,TimeUnit.SECONDS)
            val empty=tr(ar,"No backup is queued. Review the schedule and enable it again.","لا توجد نسخة مجدولة في الانتظار. راجع الجدول وفعّله من جديد.")
            ui.waitUntil(10000){ui.onAllNodesWithText(empty).fetchSemanticsNodes().isNotEmpty()};ui.onNodeWithText(empty).performScrollTo();whole(ui.onNodeWithText(empty));capture(ar,theme,"generation-finished")
            observations.put(JSONObject().put("language",if(ar)"ar"else"en").put("theme",theme).put("fontScale",context.resources.configuration.fontScale).put("currentNext",next).put("staleEarlierWorkIgnored",true).put("unknownGenerationChecking",true).put("finishedWorkExcluded",true))
        }
        saveObservations()
    }
}
