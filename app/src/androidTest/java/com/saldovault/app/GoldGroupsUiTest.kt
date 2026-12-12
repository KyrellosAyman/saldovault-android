package com.saldovault.app

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import com.saldovault.app.data.AccountRow
import com.saldovault.app.data.ManualAssets
import com.saldovault.app.data.VaultState
import com.saldovault.core.*
import com.saldovault.core.Currency
import com.saldovault.core.ManualAssets as Ledger
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.util.UUID

class GoldGroupsUiTest {
    @get:Rule val ui=createEmptyComposeRule()

    @Test fun collapsedGroupsExposeOnlyTheSelectedPiece() {
        fun id()=UUID.randomUUID().toString()
        val time=Instant.parse("2025-01-01T00:00:00Z")
        val pieces=listOf("6.4","6.40","6.4").mapIndexed { i,g ->
            GoldWeight.newHolding(id(),g,if(i==2) 21 else 24,Currency.EGP,10000L+i)
        }
        val accounts=pieces.map { Ledger.account(it) }+Ledger.equity(Currency.EGP)
        val changes=pieces.mapIndexed { i,h ->
            Ledger.prepare(h, emptyList(),ManualAssetRequest(id(),id(),"manual-asset:"+id(),0,time,time.plusSeconds(i.toLong()),
                ManualAssetAction.Create(requireNotNull(h.costBasisMinor))),accounts,emptyList())
        }
        val state=VaultState(accounts.map { AccountRow(it.id,it.name,it.currency.name,it.type.name) },
            changes.mapNotNull { it.journal },pieces.map { ManualAssets.headerRow(it,time) }+changes.map { ManualAssets.eventRow(it.event) })
        assertEquals(listOf(2,1),groupGold(state.goldPieces()).map { it.pieces.size })
        var opened=""
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val model=VaultModel(activity.application)
                activity.setContent {
                    CompositionLocalProvider(LocalArabic provides false) {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            GroupedAccountRows(state,Currency.EGP) { opened=it }
                            ManualHoldings(state,model)
                        }
                    }
                }
            }
            val selected=pieces[1]
            val account=Ledger.account(selected).id
            ui.onNodeWithTag("account-row-$account").assertDoesNotExist()
            ui.onNodeWithTag("gold-accounts-6.4 g · 24K").performScrollTo().performClick()
            ui.onNodeWithTag("account-row-$account").performScrollTo().performClick()
            ui.runOnIdle { assertEquals(account,opened) }
            // Collapse the account view so only the sale editor shows this purchase price.
            ui.onNodeWithTag("gold-accounts-6.4 g · 24K").performScrollTo().performClick()
            ui.onNodeWithTag("account-row-$account").assertDoesNotExist()
            ui.onNodeWithTag("holding-sell-${selected.id}").assertDoesNotExist()
            ui.onNodeWithTag("gold-holdings-6.4 g · 24K").performScrollTo().performClick()
            ui.onNodeWithTag("holding-sell-${pieces[2].id}").assertDoesNotExist()
            ui.onNodeWithTag("holding-sell-${selected.id}").performScrollTo().performClick()
            ui.onNodeWithText("Selling one piece · 6.4 g · 24K").assertExists()
            ui.onNodeWithText("Paid "+money(10001,Currency.EGP)).assertExists()
        }
    }
}
