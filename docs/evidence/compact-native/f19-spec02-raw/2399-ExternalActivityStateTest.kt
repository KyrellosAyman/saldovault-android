package com.saldovault.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.Lifecycle
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith

/** A picker or authorization activity stops the wallet without destroying its Activity. */
@RunWith(AndroidJUnit4::class)
class ExternalActivityStateTest {
    @get:Rule val ui=createEmptyComposeRule()
    private lateinit var scenario:ActivityScenario<MainActivity>
    private val repo get()=(InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as VaultApp).repository
    private val secretLabel="Recovery secret · 12+ characters"
    @Before fun prepare() {
        // Establish settings before launching: setup must not race the first wallet frame.
        runBlocking { repo.seed();repo.setting("language","en");repo.setting("theme","dark");repo.setting("appLock","false");repo.setting("privacyScreen","false") }
        scenario=ActivityScenario.launch(MainActivity::class.java)
    }
    @After fun reset() {
        if(::scenario.isInitialized)scenario.close()
        runBlocking { repo.setting("appLock","false") }
    }
    private fun waitForFocus() {
        ui.waitUntil(120000){var focused=false;scenario.onActivity { focused=it.hasWindowFocus() };focused}
        ui.waitForIdle()
    }
    private fun backgroundAndReturn() {
        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.moveToState(Lifecycle.State.RESUMED)
        // Compose semantics can click before the resumed window has received focus.
        // Real picker input waits for that event; do not race cold text composition against it.
        waitForFocus()
    }
    private fun openBackup() {
        waitForFocus()
        ui.waitUntil(120000){ui.onAllNodesWithText("More").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("More").performClick()
        ui.onNodeWithText("Backup & restore").performScrollTo().performClick()
        ui.onNodeWithText(secretLabel).performScrollTo().assertIsDisplayed()
    }
    @Test fun unlockedExternalReturnPreservesPageAndUnsavedRecoveryInput() {
        openBackup()
        val synthetic="Synthetic recovery 2026"
        ui.onNodeWithText(secretLabel).performTextInput(synthetic)
        val expected=SemanticsMatcher.expectValue(SemanticsProperties.InputText,AnnotatedString(synthetic))
        ui.onNodeWithText(secretLabel).assert(expected)
        backgroundAndReturn()
        ui.waitUntil(30000){ui.onAllNodesWithText(secretLabel).fetchSemanticsNodes().size==1}
        ui.onNodeWithText(secretLabel).assertIsDisplayed().assert(expected)
    }
    @Test fun enabledAppLockStillHidesWalletAfterExternalReturn() {
        openBackup()
        runBlocking { repo.setting("appLock","true") }
        backgroundAndReturn()
        ui.waitUntil(120000){ui.onAllNodesWithText("Unlock / فتح").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("Unlock / فتح").assertIsDisplayed()
        ui.onNodeWithText(secretLabel).assertDoesNotExist()
    }
    private fun imeGeometry():Pair<Int,Int> {
        var result=0 to 0
        scenario.onActivity { activity->
            val decor=activity.window.decorView
            result=(ViewCompat.getRootWindowInsets(decor)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom?:0) to decor.height
        }
        return result
    }
    private fun waitForIme(visible:Boolean,language:String,theme:String) {
        // Native IME animations run outside the Compose test clock.
        var previous=-1;var unchangedAt=android.os.SystemClock.uptimeMillis()
        try { ui.waitUntil(120000){
            val bottom=imeGeometry().first;val now=android.os.SystemClock.uptimeMillis()
            if(bottom!=previous){previous=bottom;unchangedAt=now}
            (if(visible)bottom>0 else bottom==0)&&now-unchangedAt>=300
        } }catch(failure:ComposeTimeoutException) {
            runCatching {
                val instrumentation=InstrumentationRegistry.getInstrumentation()
                val automation=instrumentation.uiAutomation
                val report=org.json.JSONObject().put("language",language).put("theme",theme).put("expectedVisible",visible)
                scenario.onActivity { activity->
                    val decor=activity.window.decorView
                    val insets=ViewCompat.getRootWindowInsets(decor)
                    report.put("windowFocus",activity.hasWindowFocus()).put("decorHeight",decor.height)
                        .put("imeBottom",insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom)
                        .put("imeVisible",insets?.isVisible(WindowInsetsCompat.Type.ime()))
                        .put("focusedViewClass",activity.currentFocus?.javaClass?.name)
                        .put("softInputMode",activity.window.attributes.softInputMode)
                }
                val focus=automation.rootInActiveWindow?.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT)
                val bounds=android.graphics.Rect();focus?.getBoundsInScreen(bounds)
                report.put("nativeFocusClass",focus?.className?.toString()).put("nativeFocusBounds",bounds.toShortString())
                    .put("serviceFlags",automation.serviceInfo.flags)
                val run=java.util.UUID.randomUUID().toString().take(8)
                val name="qa-ux02-$run-$language-$theme-${if(visible)"show"else"hide"}"
                java.io.File(instrumentation.targetContext.filesDir,"$name.json").writeText(report.toString(2))
                automation.takeScreenshot()?.let { image->
                    try { java.io.File(instrumentation.targetContext.filesDir,"$name.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) } }
                    finally { image.recycle() }
                }
            }.onFailure { android.util.Log.w("SaldoVaultQA","Keyboard diagnostic failed",it) }
            throw failure
        }
        ui.waitForIdle()
    }
    @Test fun keyboardKeepsNavigationAndRestoreActionReachableInAllFourModes() {
        openBackup()
        val synthetic="Synthetic recovery 2026"
        val expected=SemanticsMatcher.expectValue(SemanticsProperties.InputText,AnnotatedString(synthetic))
        for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
            runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
            val label=if(language=="ar")"سر الاستعادة · ١٢ حرفاً أو أكثر"else secretLabel
            val navigation=if(language=="ar")"المزيد"else"More"
            val restore=if(language=="ar")"استعادة نسخة محلية · تستبدل البيانات"else"Restore local copy · replaces records"
            ui.waitUntil(120000){ui.onAllNodesWithText(label).fetchSemanticsNodes().size==1}
            val field=ui.onNodeWithText(label)
            field.performScrollTo().performClick()
            if(language=="en"&&theme=="dark")field.performTextInput(synthetic)
            waitForIme(true,language,theme)
            val (keyboard,height)=imeGeometry()
            assertTrue("Software keyboard must be visible",keyboard>0&&height>keyboard)
            val top=(height-keyboard).toFloat()
            val nav=ui.onNodeWithText(navigation).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            if(nav.bottom>top+1f) {
                val context=InstrumentationRegistry.getInstrumentation().targetContext
                InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()?.let { image->
                    val file=java.io.File(context.filesDir,"qa-keyboard-failure-$language-$theme.png")
                    file.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) };image.recycle()
                }
                scenario.onActivity { activity->
                    val insets=ViewCompat.getRootWindowInsets(activity.window.decorView)
                    android.util.Log.i("SaldoVaultQA","keyboardGeometry nav=$nav top=$top decor=${activity.window.decorView.height} status=${insets?.getInsets(WindowInsetsCompat.Type.statusBars())?.top} ime=${insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom}")
                }
            }
            assertTrue("Navigation is covered by the keyboard in $language/$theme: $nav, top=$top",nav.bottom<=top+1f)
            val action=ui.onNodeWithText(restore).performScrollTo().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("Restore action is covered by the keyboard in $language/$theme: $action, top=$top",action.bottom<=top+1f)
            field.performScrollTo().assert(expected).performImeAction()
            waitForIme(false,language,theme)
            field.assert(expected)
        }
    }

}
