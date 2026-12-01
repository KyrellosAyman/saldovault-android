package com.saldovault.app

import android.content.pm.ApplicationInfo
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.linkReimbursement
import com.saldovault.core.AccountType
import com.saldovault.core.Currency
import com.saldovault.core.EntryKind
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import java.time.Instant

class ReimbursementPageTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun opensBilingualGrossShareAndOutstandingAfterAPartialRepayment() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(Build.HARDWARE in listOf("ranchu", "goldfish") && Build.SUPPORTED_ABIS.contains("x86_64"))
        check(context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
        val repo = (context.applicationContext as VaultApp).repository
        runBlocking {
            repo.seed()
            check(repo.snapshot().userAccounts().isEmpty()) { "Requires a fresh synthetic emulator wallet" }
            repo.createAccount("Fixture", Currency.EGP, AccountType.ASSET, 100_000, null, null, "qa-reimbursement-bank")
            val time = Instant.now().minusSeconds(3600)
            repo.postPayment("qa-reimbursement-bank", "food", 60_000, EntryKind.EXPENSE, "Shared outing", time, "qa-outlay")
            repo.postPayment("qa-reimbursement-bank", "food", 12_000, EntryKind.INCOME, "Received", time.plusSeconds(30), "qa-received")
            val entries = repo.snapshot().entries.associateBy { it.idempotencyKey }
            val outlay = entries.getValue("qa-outlay").id
            repo.linkReimbursement(outlay, outlay, 40_000, "qa-claim")
            repo.linkReimbursement(outlay, entries.getValue("qa-received").id, 12_000, "qa-repayment")
            repo.setting("language", "en")
            repo.setting("appLock", "false")
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.waitUntil(60_000) { ui.onAllNodesWithTag("nav-more").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("nav-more").performClick()
            ui.onNodeWithText("Reimbursements").performScrollTo().performClick()
            for ((label, minor) in listOf("Gross paid" to 60_000L, "Your share" to 20_000L, "Outstanding" to 28_000L)) {
                ui.onNodeWithText("$label · ${money(minor, Currency.EGP)}").performScrollTo().assertIsDisplayed()
            }
            runBlocking { repo.setting("language", "ar") }
            val arabic = "المتبقي للتحصيل · ${money(28_000, Currency.EGP)}"
            ui.waitUntil(30_000) { ui.onAllNodesWithText(arabic).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText(arabic).performScrollTo().assertIsDisplayed()
            ui.onNodeWithTag("nav-accounts").performClick()
            ui.onNodeWithText("تحويل بين الحسابات").performScrollTo().assertIsNotEnabled()
        }
    }
}
