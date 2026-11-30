package com.saldovault.app

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.JsonCodec
import com.saldovault.core.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Disposable synthetic wallet only. Every financial operation is entered through the app. */
@RunWith(AndroidJUnit4::class)
class LargeWalletUiTest {
    @get:Rule val ui=createEmptyComposeRule()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val repo get()=(context.applicationContext as VaultApp).repository
    private val metrics=JSONObject()

    private fun appeared(tag:String) = ui.waitUntil(90_000) {
        ui.onAllNodesWithTag(tag,useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()
    }
    private fun measure(name:String,action:()->Unit) {
        val started=SystemClock.elapsedRealtime()
        try { action() } catch(failure:Throwable) {
            val tree=runCatching { ui.onAllNodes(isRoot(),useUnmergedTree=true).printToString(maxDepth=6) }
            instrumentation.sendStatus(2,Bundle().apply { putString("stream","SCALE_UI_FAILURE $name ${tree.getOrNull().orEmpty().take(8000)}\n") })
            throw failure
        }
        val duration=SystemClock.elapsedRealtime()-started
        metrics.put(name,duration)
        instrumentation.sendStatus(2,Bundle().apply { putString("stream","SCALE_UI $name=$duration ms\n") })
    }

    private fun digest(entries:List<JournalEntry>):ByteArray {
        val hash=MessageDigest.getInstance("SHA-256")
        for(entry in entries.sortedBy { it.id }) {
            hash.update(JsonCodec.entry(entry).toString().toByteArray(Charsets.UTF_8))
            hash.update(0.toByte())
        }
        return hash.digest()
    }

    @Test fun opensSearchesReportsAndPostsExactlyOnce() {
        check(Build.HARDWARE in listOf("ranchu","goldfish") && Build.SUPPORTED_ABIS.contains("x86_64"))
        check(context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0)
        check(context.packageManager.getPackageInfo(context.packageName,0).longVersionCode == 28L)
        val zone=ZoneId.of("Africa/Cairo")
        val today=LocalDate.now(zone)
        val oldDigest=runBlocking {
            repo.seed()
            val empty=repo.snapshot()
            check(empty.entries.isEmpty() && empty.userAccounts().isEmpty())
            for((id,value) in mapOf("language" to "en","theme" to "dark","currency" to "EGP","appLock" to "false","privacyScreen" to "false"))repo.setting(id,value)
            repo.createAccount("Scale cash",Currency.EGP,AccountType.ASSET,100000L,null,null,"bank")
            repo.seedLedgerScale(Instant.now(),1,100000)
            val seeded=repo.snapshot()
            assertEquals(110001,seeded.entries.size)
            assertEquals(10000L,seeded.balance("bank"))
            digest(seeded.entries)
        }
        check(context.getSharedPreferences(AccessPlan.preferences,Context.MODE_PRIVATE).edit()
            .putInt("completed",AccessPlan.version).commit())
        var scenario:ActivityScenario<MainActivity>?=null
        try {
            measure("launchToBalance") {
                scenario=ActivityScenario.launch(MainActivity::class.java)
                appeared("home-total")
                ui.onNodeWithTag("home-total").assertTextEquals(money(10000L,Currency.EGP))
            }
            ui.onNodeWithTag("home-all-records").performScrollTo().performClick()
            appeared("records-amount-1")
            measure("searchToResult") {
                val search=ui.onNodeWithText("Search entries").performScrollTo()
                search.performTextInput("needle")
                search.performImeAction()
                ui.waitUntil(90_000) { ui.onAllNodesWithText("Scale needle إبرة").fetchSemanticsNodes().isNotEmpty() }
            }
            ui.onNodeWithTag("nav-stats").performClick()
            appeared("report-amount-1")
            ui.onNodeWithTag("report-filters").performClick()
            measure("dateFilterToExactReport") {
                val from=ui.onNodeWithText("From · YYYY-MM-DD").performScrollTo()
                from.performTextReplacement(today.minusDays(2).toString())
                from.performImeAction()
                ui.waitUntil(90_000) {
                    ui.onAllNodes(hasTestTag("report-amount-1") and hasText(money(90000L,Currency.EGP)),
                        useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()
                }
            }
            ui.onNodeWithTag("nav-home").performClick()
            ui.onNodeWithTag("home-manual-entry").performScrollTo().performClick()
            ui.onNodeWithText("Amount · EGP").performScrollTo().performTextInput("1.23")
            ui.onNodeWithText("More details").performScrollTo().performClick()
            val note=ui.onNodeWithText("Merchant or note").performScrollTo()
            note.performTextInput("Visible scale purchase")
            note.performImeAction()
            measure("saveToVisibleBalance") {
                ui.onNodeWithText("Save").performClick()
                ui.waitUntil(90_000) {
                    ui.onAllNodes(hasTestTag("home-total") and hasText(money(9877L,Currency.EGP))).fetchSemanticsNodes().isNotEmpty()
                }
            }
            val current=runBlocking { repo.snapshot() }
            assertEquals(110002,current.entries.size)
            val purchase=current.entries.single { it.note=="Visible scale purchase" }
            assertEquals(EntryKind.EXPENSE,purchase.kind)
            assertEquals(-123L,purchase.postings.single { it.accountId=="bank" }.signedMinor)
            assertArrayEquals(oldDigest,digest(current.entries.filterNot { it.id==purchase.id }))
            assertEquals(9877L,current.balance("bank"))
            assertEquals(90123L,FinancialReports.total(current.accounts.map { it.domain() },current.entries,emptyList(),AccountType.EXPENSE,Currency.EGP).amount.minor)
            instrumentation.sendStatus(2,Bundle().apply { putString("stream","SCALE_UI_VERIFIED $metrics\n") })
        } finally { scenario?.close() }
    }
}
