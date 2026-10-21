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
        ui.onNodeWithText(secretLabel).assertIsDisplayed()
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
            ui.waitUntil(120000){imeGeometry().first>0}
            ui.waitForIdle()
            val (keyboard,height)=imeGeometry()
            assertTrue("Software keyboard must be visible",keyboard>0&&height>keyboard)
            val top=(height-keyboard).toFloat()
            val nav=ui.onNodeWithText(navigation).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("Navigation is covered by the keyboard in $language/$theme: $nav, top=$top",nav.bottom<=top+1f)
            val action=ui.onNodeWithText(restore).performScrollTo().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("Restore action is covered by the keyboard in $language/$theme: $action, top=$top",action.bottom<=top+1f)
            field.performScrollTo().assert(expected).performImeAction()
            ui.waitUntil(120000){imeGeometry().first==0}
            field.assert(expected)
        }
    }

}
