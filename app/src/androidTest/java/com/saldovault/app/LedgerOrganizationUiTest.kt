package com.saldovault.app

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import com.saldovault.app.data.*
import com.saldovault.core.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import java.time.Instant

class LedgerOrganizationUiTest {
    @get:Rule val ui=createEmptyComposeRule()
    private var scenario:ActivityScenario<ComponentActivity>?=null
    @After fun cleanup(){scenario?.close()}
    @Test fun groupedAccountRowsKeepNativeCurrencyAndOpenCorrectAccount() {
        val cash=AccountRow("fixture-cash","Fixture cash","EGP","ASSET")
        val card=AccountRow("fixture-card","Fixture card","EGP","LIABILITY")
        val equity=AccountRow("equity:EGP","Equity","EGP","EQUITY")
        val opening=JournalEntry("fixture-opening","fixture-opening",EntryKind.OPENING,Instant.now(),"Fixture",listOf(Posting(cash.id,10000,Currency.EGP),Posting(card.id,-2000,Currency.EGP),Posting(equity.id,-8000,Currency.EGP)))
        val docs=listOf(DocumentRow("instrument:cash","instrument",JSONObject().put("account",cash.id).put("method","CASH").toString()),DocumentRow("instrument:card","instrument",JSONObject().put("account",card.id).put("method","CREDIT").toString()))
        val state=VaultState(listOf(cash,card,equity),listOf(opening),docs)
        val selected=java.util.concurrent.atomic.AtomicReference<String?>(null)
        for(arabic in listOf(false,true)) {
            scenario=ActivityScenario.launch(ComponentActivity::class.java)
            scenario!!.onActivity { activity->activity.setContent {
                CompositionLocalProvider(LocalArabic provides arabic,LocalLayoutDirection provides if(arabic)LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    MaterialTheme(colorScheme=vaultColorScheme(arabic),typography=compactTypography(arabic)) {
                        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp)) { AccountsPage(state,{},{},{},{selected.set(it)}) }
                    }
                }
            } }
            ui.onNodeWithTag("accounts-assets",useUnmergedTree=true).assertTextEquals(money(10000,Currency.EGP))
            ui.onNodeWithTag("accounts-liabilities",useUnmergedTree=true).assertTextEquals(money(2000,Currency.EGP))
            ui.onNodeWithTag("accounts-total",useUnmergedTree=true).assertTextEquals(money(8000,Currency.EGP))
            ui.onNodeWithTag("account-row-${card.id}").performScrollTo().performClick()
            assertEquals(card.id,selected.get())
            scenario?.close();scenario=null
        }
    }
}
