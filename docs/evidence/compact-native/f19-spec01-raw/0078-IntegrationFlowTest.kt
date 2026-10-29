package com.saldovault.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertEquals
import org.junit.runner.RunWith
import android.graphics.Bitmap
import java.io.File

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
        ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithText("Backup & restore").performScrollTo().assertIsDisplayed()
    }
    @Test fun arabicAndPorcelainSettingsRemainSelectable() {
        ui.waitUntil(120000){ui.onAllNodesWithText("More",useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("More").performClick();ui.onNodeWithText("Settings").performScrollTo().performClick()
        ui.onNodeWithText("Appearance").performClick();ui.onNodeWithText("Porcelain").performClick()
        ui.onNodeWithText("Language").performClick();ui.onNodeWithText("العربية").performClick()
        ui.waitUntil(10000){ui.onAllNodesWithText("العملة الرئيسية").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("العملة الرئيسية").performClick();ui.onNodeWithText("USD").performClick();ui.onNodeWithText("اللغة").assertIsDisplayed()
    }
    @Test fun currencyDialogScreenshotsInBothThemesAndLanguages() {
        ui.waitUntil(120000){ui.onAllNodesWithText("More",useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithText("More").performClick();ui.onNodeWithText("Currencies & rates").performScrollTo().performClick()
        for(language in listOf("en","ar"))for(theme in listOf("dark","light")) {
            runBlocking { repo.setting("theme",theme);repo.setting("language",language) }
            val label=if(language=="ar")"العملة الرئيسية"else"Main currency"
            ui.waitUntil(20000){ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()};ui.waitForIdle()
            ui.onNodeWithText(label).performClick()
            listOf("EGP","EUR","USD").forEach { currency->ui.onNode(hasText(currency,substring=false) and hasAnyAncestor(isDialog())).assertIsDisplayed() }
            ui.waitForIdle()
            ui.waitUntil(20000) {
                val active=InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow
                val own=active?.packageName?.toString()=="com.saldovault.app";active?.recycle();own
            }
            val root=InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow
            assertEquals("Another Android window obscures the capture","com.saldovault.app",root?.packageName?.toString());root?.recycle()
            val shot=ui.stableNativeScreenshot(InstrumentationRegistry.getInstrumentation().uiAutomation)
            val file=File(repoContext().filesDir,"qa-screenshots/rates-$theme-$language.png");file.parentFile!!.mkdirs();file.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG,100,it) };shot.recycle()
            ui.onNodeWithText(if(language=="ar")"إغلاق"else"Close").performClick()
        }
    }
    private fun repoContext()=InstrumentationRegistry.getInstrumentation().targetContext
}
