package com.saldovault.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith

/** A picker or authorization activity stops the wallet without destroying its Activity. */
@RunWith(AndroidJUnit4::class)
class ExternalActivityStateTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private val repo get()=(InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as VaultApp).repository
    private val secretLabel="Recovery secret · 12+ characters"
    @Before fun prepare()=runBlocking {
        repo.seed();repo.setting("language","en");repo.setting("theme","dark");repo.setting("appLock","false");repo.setting("privacyScreen","false")
    }
    @After fun reset()=runBlocking { repo.setting("appLock","false") }
    private fun backgroundAndReturn() {
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }
    private fun openBackup() {
        // Refresh after setup even if the first onStart snapshot preceded @Before.
        backgroundAndReturn()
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
}
