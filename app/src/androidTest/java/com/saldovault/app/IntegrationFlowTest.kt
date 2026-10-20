package com.saldovault.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IntegrationFlowTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private val repo get()=(InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as VaultApp).repository
    @Before fun prepare()=runBlocking { repo.seed();repo.setting("language","en");repo.setting("theme","dark");repo.setting("appLock","false");repo.setting("privacyScreen","false") }
    @Test fun currencySelectorUsesVisibleLabeledRadioOptions() {
        ui.waitUntil(120000){ui.onAllNodesWithText("More",useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("More").performClick();ui.onNodeWithText("Currencies & rates").performScrollTo().performClick()
        ui.onNodeWithText("Main currency").performClick();ui.onNodeWithText("EUR").performClick()
        ui.waitUntil(10000){runBlocking{repo.snapshot().setting("currency","EGP")=="EUR"}}
        ui.onNodeWithText("Main currency").assertIsDisplayed();ui.onNodeWithText("EUR",substring=false).assertIsDisplayed()
    }
    @Test fun arabicAndPorcelainSettingsRemainSelectable() {
        ui.waitUntil(120000){ui.onAllNodesWithText("More",useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("More").performClick();ui.onNodeWithText("Settings").performScrollTo().performClick()
        ui.onNodeWithText("Appearance").performClick();ui.onNodeWithText("Porcelain").performClick()
        ui.onNodeWithText("Language").performClick();ui.onNodeWithText("العربية").performClick()
        ui.waitUntil(10000){ui.onAllNodesWithText("العملة الرئيسية").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("العملة الرئيسية").performClick();ui.onNodeWithText("USD").performClick();ui.onNodeWithText("اللغة").assertIsDisplayed()
    }
}
