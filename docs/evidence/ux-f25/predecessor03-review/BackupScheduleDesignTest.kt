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
    private fun tr(ar:Boolean,en:String,arabic:String)=if(ar)arabic else en
    @Before fun prepare() {
        assertEquals("7b6a1ecb0ecd956aea204c1cfd580efe848232a301e63cf13f593990c05b38cf",runBlocking { repo.fingerprint() })
        runBlocking { repo.setting("language","en");repo.setting("theme","dark");repo.setting("appLock","false");repo.setting("privacyScreen","false") }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
        ui.waitUntil(30000){ui.onAllNodesWithTag("nav-more").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("nav-more").performClick()
        ui.onNodeWithText("Backup & restore").performScrollTo().performClick()
        ui.onNodeWithText("Automatic backup & options").performScrollTo().performClick()
    }
    @After fun close() { if(::scenario.isInitialized)scenario.close() }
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
    private fun whole(node:SemanticsNodeInteraction):JSONObject {
        val target=node.fetchSemanticsNode()
        val scroll=ui.onAllNodes(hasScrollAction()).fetchSemanticsNodes().single { it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
        val position=target.positionOnScreen;val viewport=scroll.boundsInRoot
        assertTrue("Clipped target: ${target.config}",target.boundsInRoot.width+0.5f>=target.size.width&&target.boundsInRoot.height+0.5f>=target.size.height)
        assertTrue("Target outside scroll viewport",position.y>=scroll.positionOnScreen.y-0.5f&&position.y+target.size.height<=scroll.positionOnScreen.y+scroll.size.height+0.5f)
        return JSONObject().put("position",position.toString()).put("size",target.size.toString()).put("clipped",target.boundsInRoot.toString()).put("viewport",viewport.toString())
    }
    private fun choose(ar:Boolean,value:String) {
        val control=ui.onNodeWithContentDescription(tr(ar,"Backup frequency","تكرار النسخ"))
        if(control.fetchSemanticsNode().config[SemanticsProperties.StateDescription]!=value) {
            control.performScrollTo().performTouchInput { click() }
            ui.onNodeWithText(value).performClick();ui.waitForIdle()
        }
    }
    private fun hideKeyboard() {
        scenario.onActivity { androidx.core.view.WindowCompat.getInsetsController(it.window,it.window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime()) }
        ui.waitUntil(15000){var hidden=false;scenario.onActivity { hidden=androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())!=true };hidden}
        ui.waitForIdle()
    }
    @Test fun defaultScheduleShowsNextRunAndOptionalIntervalInFourModes() {
        val generation=UUID.randomUUID().toString()
        val id=enqueue(generation,3)
        runBlocking { repo.setting("backupGeneration",generation);repo.setting("backupEnabled","true");repo.setting("backupLastError","") }
        val info=requireNotNull(work.getWorkInfoById(id).get(10,TimeUnit.SECONDS));assertEquals(WorkInfo.State.ENQUEUED,info.state);assertTrue(info.nextScheduleTimeMillis in 1 until Long.MAX_VALUE)
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            mode(ar,theme)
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
            customNode.performScrollTo().performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it.invoke()) }
            instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_TAB)
            ui.onNodeWithText(interval).assertIsFocused();val keyboardBounds=whole(ui.onNodeWithText(interval));capture(ar,theme,"keyboard-next");hideKeyboard()
            customNode.performScrollTo().performTouchInput { click() }
            choose(ar,tr(ar,"Weekly","أسبوعي"));val weekday=ui.onNodeWithContentDescription(tr(ar,"Weekday","اليوم"));weekday.performScrollTo().assertIsDisplayed();whole(weekday);capture(ar,theme,"weekly")
            choose(ar,tr(ar,"Monthly","شهري"));val day=ui.onNodeWithText(tr(ar,"Day of month","اليوم من الشهر"));day.performScrollTo().assertIsDisplayed();whole(day);capture(ar,theme,"monthly")
            observations.put(JSONObject().put("language",if(ar)"ar"else"en").put("theme",theme).put("fontScale",context.resources.configuration.fontScale).put("queuedWork",id.toString()).put("nextScheduleTimeMillis",info.nextScheduleTimeMillis).put("notificationsEnabled",notifications).put("nextBounds",nextBounds).put("keyboardBounds",keyboardBounds).put("ordinarySingleTabToInterval",true).put("defaultIntervalHidden",true).put("customOffResetsOne",true))
            choose(ar,tr(ar,"Daily","يومي"))
        }
        File(context.filesDir,"qa-f25-design/$runId-${context.resources.configuration.fontScale}-result.json").writeText(observations.toString(2))
    }
}
