package com.saldovault.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class CompactDesignTest {
    @get:Rule val ui=createEmptyComposeRule()
    private lateinit var scenario:ActivityScenario<MainActivity>
    private val repo get()=(InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as VaultApp).repository
    @Before fun prepare() {
        runBlocking { repo.seed();repo.setting("language","en");repo.setting("theme","dark");repo.setting("appLock","false");repo.setting("privacyScreen","false") }
        scenario=ActivityScenario.launch(MainActivity::class.java)
        ui.waitUntil(120000){ui.onAllNodesWithTag("nav-home").fetchSemanticsNodes().isNotEmpty()}
    }
    @After fun close(){if(::scenario.isInitialized)scenario.close()}
    @Test fun voiceShowsBundledExperimentalSpeechWithoutDownloadSelectors() {
        ui.onNodeWithTag("nav-more").performClick()
        ui.onNodeWithText("Voice diary").performScrollTo().performClick()
        ui.onNodeWithText("On-device speech · experimental").assertIsDisplayed()
        ui.onNodeWithText("Included in the app. Check the transcript and every draft before saving.").assertIsDisplayed()
        ui.onNodeWithText("Install selected speech model").assertDoesNotExist()
        ui.onNodeWithText("Private speech quality").assertDoesNotExist()
        ui.onNodeWithText("Start recording").assertIsEnabled()
        ui.onNodeWithText("Stop recording").assertIsNotEnabled()
    }
    @Test fun settingsSwitchExposesItsNameStateAndWholeRowAction() {
        ui.onNodeWithContentDescription("Settings").performClick()
        val row=ui.onNodeWithText("Hide screenshots").performScrollTo()
        row.assertIsToggleable().assertIsOff()
        try {
            row.performClick()
            ui.waitUntil(30000){ui.onAllNodes(hasText("Hide screenshots") and isOn()).fetchSemanticsNodes().isNotEmpty()}
            row.assertIsOn()
        }finally{runBlocking { repo.setting("privacyScreen","false") }}
    }
    @Test fun settingsReturnsToOriginalTabAfterRecreation() {
        for(tab in listOf("home","stats","accounts","more")) {
            ui.onNodeWithTag("nav-$tab").performClick()
            ui.onNodeWithContentDescription("Settings").performClick()
            ui.onNodeWithText("Appearance").assertIsDisplayed()
            scenario.recreate()
            ui.waitUntil(120000){ui.onAllNodesWithText("Appearance").fetchSemanticsNodes().isNotEmpty()}
            ui.onNodeWithContentDescription("Back").performClick()
            ui.onNodeWithTag("nav-$tab").assertIsSelected()
            ui.onNodeWithText("Appearance").assertDoesNotExist()
        }
    }
    @Test fun navigationLabelsAreCenteredUnderTheirOwnIconsInFourModes() {
        for(ar in listOf(false,true))for(theme in listOf("dark","light")) {
            runBlocking {repo.setting("language",if(ar)"ar"else"en");repo.setting("theme",theme)}
            val expected=if(ar)"السجل"else"Records"
            ui.waitUntil(30000){ui.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty()};ui.waitForIdle()
            listOf("home","stats","accounts","more").forEach { key->
                val parent=ui.onNodeWithTag("nav-$key").fetchSemanticsNode().boundsInRoot
                val icon=ui.onNodeWithTag("nav-icon-$key",useUnmergedTree=true).fetchSemanticsNode().boundsInRoot
                val label=ui.onNodeWithTag("nav-label-$key",useUnmergedTree=true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                assertTrue("Label shifted away from icon: $ar/$theme/$key",abs(label.center.x-icon.center.x)<2f)
                assertTrue("Label crosses item boundaries: $key",label.left>=parent.left-1f&&label.right<=parent.right+1f)
                assertTrue(label.top>=icon.bottom-1f)
            }
        }
    }
    @Test fun emptyBackupSecretShowsInlineGuidanceBeforeFileOrGoogleUi() {
        ui.onNodeWithText("More").performClick();ui.onNodeWithText("Backup & restore").performScrollTo().performClick()
        ui.onNodeWithText("Back up now").performScrollTo().performClick()
        ui.onNodeWithText("Enter a recovery secret of at least 12 characters.").performScrollTo().assertIsDisplayed()
        ui.onAllNodes(isDialog()).assertCountEquals(0)
        ui.onNodeWithText("Restore local copy · replaces records").performScrollTo().performClick()
        ui.onAllNodes(isDialog()).assertCountEquals(0)
        ui.onNodeWithText("Recovery secret · 12+ characters").performScrollTo().performTextInput("Synthetic recovery 2026")
        ui.onNodeWithText("Recovery secret · 12+ characters").performImeAction()
        ui.onNodeWithText("Enter a recovery secret of at least 12 characters.").assertDoesNotExist()
    }
}
