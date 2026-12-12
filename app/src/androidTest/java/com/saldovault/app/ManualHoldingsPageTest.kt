package com.saldovault.app

import android.content.pm.ApplicationInfo
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import com.saldovault.app.data.VaultState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.ManualAssets
import com.saldovault.core.AccountType
import com.saldovault.core.Currency
import com.saldovault.core.ManualAssets as AssetLedger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class ManualHoldingsPageTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun goldNameFollowsWeightAndKaratWithoutANameField() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val model=VaultModel(activity.application)
                activity.setContent {
                    CompositionLocalProvider(LocalArabic provides false) {
                        Column { ManualHoldings(VaultState(),model) }
                    }
                }
            }
            ui.onNodeWithTag("holding-add").performClick()
            ui.onNodeWithText("Holding name").assertDoesNotExist()
            fill("Weight · grams","10.50")
            ui.onNodeWithText("10.5 g · 24K").assertExists()
            ui.onNodeWithContentDescription("Purity · karat").performScrollTo().performClick()
            ui.onNode(hasText("21 K") and hasClickAction()).performScrollTo().performClick()
            ui.onNodeWithText("10.5 g · 21K").assertExists()
            ui.onNodeWithText("10.5 g · 24K").assertDoesNotExist()
        }
    }

    @Test fun datedForeignCurrencyHoldingCanBeValuedAndSoldThroughBilingualEditors() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(Build.HARDWARE in listOf("ranchu", "goldfish") && Build.SUPPORTED_ABIS.contains("x86_64"))
        check(context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
        val repo = (context.applicationContext as VaultApp).repository
        val destination = "qa-holding-bank"
        val today = runBlocking {
            repo.seed()
            check(repo.snapshot().userAccounts().isEmpty()) { "Requires a fresh synthetic emulator wallet" }
            repo.createAccount("Fixture USD", Currency.USD, AccountType.ASSET, 8_750, null, null, destination)
            repo.setting("language", "en")
            repo.setting("currency", "EGP")
            repo.setting("appLock", "false")
            LocalDate.now(repo.snapshot().homeZone())
        }
        val firstDate = today.minusDays(30)

        ActivityScenario.launch(MainActivity::class.java).use {
            openHoldings("Holdings")
            ui.onNodeWithTag("holding-add").performScrollTo().performClick()
            ui.onNodeWithText("Holding name").assertDoesNotExist()
            ui.onNodeWithContentDescription("Type").performScrollTo().performClick()
            ui.onNode(hasText("Property") and hasClickAction()).performScrollTo().performClick()
            fill("Holding name", "Synthetic property")
            ui.onNodeWithContentDescription("Currency").performScrollTo().performClick()
            ui.onNode(hasText("USD") and hasClickAction()).performScrollTo().performClick()
            fill("Cost basis · optional", "800")
            fill("Quantity · optional", "2.5")
            fill("Unit · optional", "oz")
            fill("Date · YYYY-MM-DD", firstDate.toString())
            fill("Estimated value · USD", "1000")
            ui.onNodeWithText("Save").performClick()
            show("Synthetic property")
            show("2.5 oz")
            show(money(100_000, Currency.USD))

            ui.onNodeWithText("Update estimate").performScrollTo().performClick()
            fill("Date · YYYY-MM-DD", today.minusDays(3).toString())
            fill("Estimated value · USD", "1200")
            ui.onNodeWithText("Save").performClick()
            show(money(120_000, Currency.USD))

            runBlocking { repo.setting("language", "ar") }
            show("تسجيل بيع").performClick()
            fill("متحصلات البيع · USD", "1100")
            ui.onNodeWithContentDescription("حساب الاستلام").performScrollTo().performClick()
            ui.onNode(hasText("Fixture USD") and hasClickAction()).performScrollTo().performClick()
            ui.onNodeWithText("حفظ").performClick()
            show("تم البيع")
            show("المتحصلات ${money(110_000, Currency.USD)}")
            show("التكلفة الأصلية ${money(80_000, Currency.USD)}")
            show("الربح أو الخسارة ${money(30_000, Currency.USD, signed = true)}")
        }

        runBlocking {
            val state = repo.snapshot()
            val header = ManualAssets.header(state.docs("manualAsset").single())
            val events = state.docs("manualAssetEvent").map(ManualAssets::event)
            val current = AssetLedger.replay(header, events)
            assertEquals(Currency.USD, header.currency)
            assertEquals(listOf(firstDate, today.minusDays(3), today),
                events.sortedBy { it.request.effectiveAt }.map { it.request.effectiveAt.atZone(state.homeZone()).toLocalDate() })
            assertEquals(30_000L, requireNotNull(requireNotNull(current.disposal).gainMinor))
            assertEquals(118_750L, state.entries.flatMap { it.postings }.filter { it.accountId == destination }.sumOf { it.signedMinor })
        }
    }

    private fun openHoldings(label: String) {
        ui.waitUntil(60_000) { ui.onAllNodesWithTag("nav-more").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("nav-more").performClick()
        show(label).performClick()
    }

    private fun fill(label: String, value: String) {
        val field = ui.onNode(hasText(label) and hasSetTextAction()).performScrollTo()
        field.performTextReplacement(value)
    }

    private fun show(label: String): SemanticsNodeInteraction {
        ui.waitUntil(30_000) { ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        return ui.onNodeWithText(label).performScrollTo().assertIsDisplayed()
    }
}
