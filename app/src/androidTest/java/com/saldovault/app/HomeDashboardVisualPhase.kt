package com.saldovault.app

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.time.Instant

/** Synthetic, emulator-only visual checks. Never run against an owner's ledger. */
class HomeDashboardVisualPhase {
    @get:Rule val ui=createEmptyComposeRule()
    private val ins get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=ins.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository

    @Test fun captureBothLanguagesAndThemesWithoutChangingTheLedger() {
        check(Build.HARDWARE in listOf("ranchu","goldfish"))
        check(Build.SUPPORTED_ABIS.contains("x86_64"))
        check(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0)
        val folder=File(context.filesDir,"qa-home-dashboard")
        check(!folder.exists());check(folder.mkdirs())
        runBlocking {
            repo.seed()
            check(repo.snapshot().userAccounts().isEmpty()) { "Requires a fresh synthetic emulator wallet" }
            repo.createAccount("Cash · كاش",Currency.EGP,AccountType.ASSET,685000,null,null,"qa-home-cash")
            repo.createAccount("Bank · البنك",Currency.EGP,AccountType.ASSET,800000,null,null,"qa-home-bank")
            val at=Instant.now()
            repo.postPayment("qa-home-bank","",1200000,EntryKind.INCOME,"Salary · المرتب",at,"qa-home-income")
            for ((category,minor) in listOf("groceries" to 210000L,"transport" to 90000L,"food" to 75000L,"utilities" to 60000L))
                repo.postPayment("qa-home-cash",category,minor,EntryKind.EXPENSE,"Sample · مثال $category",at,"qa-home-$category")
            repo.setting("appLock","false");repo.setting("privacyScreen","false")
            repo.setting("currency","EGP");repo.setting("language","en");repo.setting("theme","light")
        }
        check(context.getSharedPreferences(AccessPlan.preferences,android.content.Context.MODE_PRIVATE)
            .edit().putInt("completed",AccessPlan.version).commit())
        val entriesBefore=runBlocking { repo.snapshot().entries }
        val scenario=ActivityScenario.launch(MainActivity::class.java)
        try {
            lateinit var model:VaultModel
            scenario.onActivity { model=ViewModelProvider(it)[VaultModel::class.java] }
            ui.waitUntil(60000){ui.onAllNodesWithTag("home-dashboard").fetchSemanticsNodes().isNotEmpty()}
            for(language in listOf("en","ar"))for(theme in listOf("light","dark")) {
                runBlocking { repo.setting("language",language);repo.setting("theme",theme) }
                ui.waitUntil(30000){model.state.value?.let { it.setting("language","en")==language&&it.setting("theme","system")==theme }==true}
                ui.onNodeWithTag("nav-home").performClick()
                ui.onNodeWithTag("home-total").performScrollTo().assertTextEquals(money(2250000,Currency.EGP))
                capture(folder,"$language-$theme-home")
                ui.waitUntil(30_000) { ui.onAllNodesWithTag("home-expense-bar").fetchSemanticsNodes().isNotEmpty() }
                ui.onNodeWithTag("home-expense-bar").performScrollTo().assertIsDisplayed()
                capture(folder,"$language-$theme-chart")
                ui.onNodeWithTag("home-income-bar").assertExists()
                assertEquals("2250000",runBlocking { repo.snapshot().currentValuation(Currency.EGP).total.minor.toString() })
            }
            ui.onNodeWithTag("home-manual-entry").performScrollTo().performClick()
            // Unlocking the dialog is not part of the fixture; cancel without saving a record.
            ui.onNodeWithText("إلغاء").performClick()
            runBlocking { repo.setting("hideAmounts","true") }
            ui.waitUntil(30_000) { ui.onAllNodesWithText("مخفي · EGP",useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("home-total").assertTextEquals("مخفي · EGP")
            ui.onNodeWithTag("home-income-bar").assertDoesNotExist()
            ui.onNodeWithTag("home-expense-bar").assertDoesNotExist()
            // Preference writes change the full snapshot. Financial records must stay fixed.
            val snapshot=runBlocking { repo.snapshot() }
            assertEquals(250000L,snapshot.balance("qa-home-cash"))
            assertEquals(2000000L,snapshot.balance("qa-home-bank"))
            assertEquals(entriesBefore,snapshot.entries)
            assertEquals(7,snapshot.entries.size)
            File(folder,"checks.txt").writeText("Both languages and manual themes captured. Cash 2500 EGP; bank 20000 EGP; net worth 22500 EGP. Seven opening/payment entries retained unchanged.")
        } finally { scenario.close() }
    }
    private fun capture(folder:File,name:String) {
        val bitmap=ui.stableNativeScreenshot(ins.uiAutomation)
        try { File(folder,"$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) } }finally { bitmap.recycle() }
        File(folder,"$name.txt").writeText(ui.onAllNodes(isRoot(),useUnmergedTree=true).printToString(maxDepth=45))
    }
}
