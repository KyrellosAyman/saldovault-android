package com.saldovault.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.room.withTransaction
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Explicit synthetic emulator checks, including complete wallet preservation. */
class FirstLaunchDesignTest {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private lateinit var scenario:ActivityScenario<MainActivity>
    private lateinit var original:String
    private lateinit var prior:Map<String,DocumentRow?>
    private val run=InstrumentationRegistry.getArguments().getString("qaRunId")?:"first-launch"
    @Before fun prepare():Unit=runBlocking {
        check(android.os.Build.HARDWARE in listOf("ranchu","goldfish"))
        check(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE!=0)
        withTimeout(20000){(context.applicationContext as VaultApp).scope.coroutineContext[Job]!!.children.toList().forEach { it.join() }}
        repo.seed();original=repo.fingerprint()
        prior=listOf("language","theme","appLock","privacyScreen").associateWith { repo.dao.document("setting:$it") }
        repo.setting("appLock","false");repo.setting("privacyScreen","false")
    }
    @After fun close():Unit=runBlocking { withContext(NonCancellable) {
        if(::prior.isInitialized)repo.db.withTransaction { prior.forEach { (key,row)->if(row==null)repo.dao.deleteDocument("setting:$key")else repo.dao.document(row) } }
        if(::original.isInitialized)assertEquals("Onboarding changed wallet data",original,repo.fingerprint())
        if(::scenario.isInitialized)scenario.close()
    } }
    private fun launch(language:String="en",theme:String="dark") {
        runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
        context.getSharedPreferences(AccessPlan.preferences,0).edit().clear().commit()
        scenario=ActivityScenario.launch(MainActivity::class.java)
        ui.waitUntil(60000){ui.onAllNodesWithTag("setup-skip").fetchSemanticsNodes().isNotEmpty()}
    }
    private fun capture(name:String) {
        val folder=File(context.filesDir,"qa-first-launch/$run").apply { mkdirs() }
        ui.stableNativeScreenshot(instrumentation.uiAutomation).let { bitmap->try {
            File(folder,"$name.png").outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) }
        }finally { bitmap.recycle() } }
    }
    private fun readable(text:String) {
        val node=ui.onNodeWithText(text,useUnmergedTree=true).performScrollTo().assertIsDisplayed()
        val layouts=mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
        assertTrue("No text layout for $text",layouts.isNotEmpty())
        layouts.forEach { r->assertTrue("Clipped text: $text",!r.didOverflowHeight&&(0 until r.lineCount).all { line->
            r.getLineBottom(line)<=r.size.height+0.5f&&r.getLineRight(line)-r.getLineLeft(line)<=r.size.width+0.5f&&!r.isLineEllipsized(line)
        }) }
    }
    @Test fun individualAccessChoicesSurviveRecreation() {
        launch()
        capture("before-choices")
        ui.onNode(isToggleable() and hasText("Microphone")).performScrollTo().assertIsOn().performClick()
        scenario.recreate()
        ui.waitUntil(60000){ui.onAllNodesWithTag("setup-skip").fetchSemanticsNodes().isNotEmpty()}
        ui.onNode(isToggleable() and hasText("Microphone")).performScrollTo().assertIsOff()
        ui.onNode(isToggleable() and hasText("Bank SMS")).assertIsOn()
        ui.onNodeWithTag("setup-skip").performScrollTo().performClick()
        ui.waitUntil(30000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
        assertEquals(AccessPlan.version,context.getSharedPreferences(AccessPlan.preferences,0).getInt("completed",0))
    }
    @Test fun languageCanBeChosenBeforeAllowingAccess() {
        launch()
        ui.onNodeWithText("Language / اللغة").performScrollTo().performClick()
        ui.onNodeWithText("العربية").performClick()
        ui.waitUntil(30000){ui.onAllNodesWithText("إدخال أسهل").fetchSemanticsNodes().isNotEmpty()}
        ui.onNode(isToggleable() and hasText("الميكروفون")).performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("setup-skip").performScrollTo().performClick()
        scenario.recreate()
        ui.waitUntil(30000){ui.onAllNodesWithContentDescription("الإعدادات").fetchSemanticsNodes().isNotEmpty()}
        assertEquals("ar",runBlocking { repo.snapshot().setting("language","en") })
        listOf(android.Manifest.permission.READ_SMS,android.Manifest.permission.RECEIVE_SMS,android.Manifest.permission.RECORD_AUDIO,android.Manifest.permission.POST_NOTIFICATIONS).forEach {
            assertNotEquals(android.content.pm.PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(it))
        }
    }
    @Test fun firstRunAndDeniedSettingsAreReadableInFourModes() {
        for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
            launch(language,theme)
            readable(if(language=="ar")"إدخال أسهل"else"Make entry effortless")
            capture("$language-$theme-heading")
            readable("Language / اللغة")
            capture("$language-$theme-language")
            val names=if(language=="ar")listOf("رسائل البنك","الميكروفون","التنبيهات")else listOf("Bank SMS","Microphone","Notifications")
            for((index,name)in names.withIndex()) {
                ui.onNode(isToggleable() and hasText(name)).performScrollTo().assertIsDisplayed()
                readable(name)
                capture("$language-$theme-choice-$index")
            }
            for(tag in listOf("setup-allow","setup-skip")) {
                val action=ui.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertIsEnabled()
                val bounds=action.fetchSemanticsNode().touchBoundsInRoot
                assertTrue("Small action: $bounds",bounds.height+0.5f>=48*context.resources.displayMetrics.density)
            }
            capture("$language-$theme-actions")
            ui.onNodeWithTag("setup-skip").performClick()
            ui.onNodeWithContentDescription(if(language=="ar")"الإعدادات"else"Settings").performClick()
            for(name in if(language=="ar")listOf("رسائل البنك · قراءة فقط","الميكروفون","التنبيهات")else listOf("Bank SMS · read only","Microphone","Notifications")) {
                ui.onNode(hasText(name) and hasClickAction()).performScrollTo().assertIsDisplayed()
                capture("$language-$theme-settings-${names.indexOf(name)}-${name.length}")
            }
            for((index,guidance)in (if(language=="ar")listOf("اضغط لمحاولة السماح بالرسائل مجدداً. تبقى الإضافة اليدوية متاحة.","اضغط لمحاولة السماح بالميكروفون مجدداً. يمكنك كتابة المعاملات بدلاً من التسجيل.","اضغط لتفعيل التذكيرات. إذا لم يظهر طلب أندرويد، افتح إعداداته من رسالة الأذونات.")else listOf("Tap to retry SMS access. Manual entries still work.","Tap to retry microphone access. You can type entries instead.","Tap to enable reminders. If Android no longer asks, use Android settings in the access message.")).withIndex()) {
                readable(guidance)
                capture("$language-$theme-guidance-$index")
            }
            scenario.close()
        }
    }
}
