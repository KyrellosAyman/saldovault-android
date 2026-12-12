package com.saldovault.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics

import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.ui.platform.LocalDensity
import com.saldovault.core.LedgerPeriods
import java.time.LocalDate
import com.saldovault.app.data.VaultState
import com.saldovault.app.data.monthStart
import com.saldovault.core.Currency
import org.json.JSONObject
import java.time.Instant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class MonthlyCashFlow(val income:Pair<Long,Boolean>,val expense:Pair<Long,Boolean>)

/** Presentation only. Uses the existing valuation/report/ledger paths and never writes records. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeDashboard(
    state: VaultState,
    onVoice: () -> Unit,
    onAdd: () -> Unit,
    onReview: () -> Unit,
    onRecords: () -> Unit,
    onAccounts: () -> Unit,
    onAccount: (String) -> Unit,
    onEntry: (String) -> Unit,
    canPay: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val hideAmounts = LocalAmountsHidden.current
    val main = Currency.valueOf(state.setting("currency", "EGP"))
    val valuation = remember(state, main) { state.currentValuation(main) }
    val accounts = remember(state) { state.userAccounts().filter { !it.archived } }
    val gold = remember(state, accounts) { state.goldPieces(accounts) }
    val goldIds = remember(gold) { gold.mapTo(hashSetOf()) { it.accountId } }
    val goldGroups = remember(gold) { groupGold(gold) }
    val pending = state.docs("candidate").size
    val activeVoice = state.docs("voice").any { row ->
        runCatching { JSONObject(row.payload).optString("status") in setOf("recording", "processing") }.getOrDefault(false)
    }

    Column(Modifier.fillMaxWidth().testTag("home-dashboard"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BalancePanel(
            modifier = Modifier.fillMaxWidth().testTag("home-balance-card")) {
                val totalLabel = if (valuation.complete) tr("Tracked net worth", "صافي حساباتك المسجلة") else tr("Partial account total", "إجمالي حسابات جزئي")
                val totalAmount = displayMoney(valuation.total.minor, main)
                Text(totalLabel, style = MaterialTheme.typography.titleSmall, color = Color(0xFFEAD39F))
                Text(totalAmount, style = if(totalAmount.length > 19) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.displayLarge, color = Color.White,
                    modifier = Modifier.fillMaxWidth().testTag("home-total")
                        .semantics { contentDescription = "$totalLabel, $totalAmount" })
                if (!valuation.complete) Text(
                    tr("Missing exchange rates: ", "أسعار صرف غير متاحة: ") + "\u2066" + valuation.missingCurrencies.joinToString(" · ") + "\u2069",
                    style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .86f),
                    modifier = Modifier.testTag("home-partial-total"))
                if (state.userAccounts().any { it.currency != main.name }) state.latestFx()?.let { rates ->
                    Text(tr("Rate date: ", "تاريخ السعر: ") + displayDateTime(rates.effectiveAt, state.homeZone(), LocalArabic.current),
                        style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .86f))
                    if (rates.staleAt(Instant.now())) Text(tr("Exchange rates are out of date", "أسعار الصرف قديمة"),
                        style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .86f))
                }
                if(goldGroups.isNotEmpty()) {
                    val quote=state.goldQuote()
                    Text(if(quote==null)tr("Gold: saved estimate; live price unavailable","الذهب: تقدير محفوظ؛ السعر غير متاح") else tr("iSagha Egypt · dealer buy · ","آي صاغة مصر · شراء التاجر · ")+displayDateTime(quote.quotedAt,state.homeZone(),LocalArabic.current)+(if(quote.staleAt(Instant.now()))tr(" · stale"," · قديم")else ""),style=MaterialTheme.typography.bodySmall,color=Color.White.copy(alpha = .86f))
                }
        }
        val entryLabel=if(canPay)tr("Add entry","إضافة معاملة")else tr("Add payment account","إضافة حساب دفع")
        FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalArrangement=Arrangement.spacedBy(8.dp),maxItemsInEachRow=if(LocalDensity.current.fontScale>1.3f)1 else 2) {
            Button(onClick=onVoice, enabled=!LocalBusy.current,shape=RoundedCornerShape(14.dp),
                contentPadding=PaddingValues(10.dp),colors=readableButtonColors(),
                modifier=Modifier.weight(1f).heightIn(min=56.dp).testTag("home-voice")) {
                Icon(painterResource(R.drawable.ic_voice_entry),null,modifier=Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(if(activeVoice)tr("Open recording","فتح التسجيل")else tr("Voice note","تسجيل صوتي"))
            }
            FilledTonalButton(onClick=onAdd,enabled=!LocalBusy.current,shape=RoundedCornerShape(14.dp),
                contentPadding=PaddingValues(10.dp),
                modifier=Modifier.weight(1f).heightIn(min=56.dp).testTag("home-manual-entry").semantics { contentDescription=entryLabel }) {
                Icon(Icons.Default.Add,null,Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(if(canPay)tr("Add manually", "إضافة يدوية")else entryLabel)
            }
        }

        if (pending > 0) Surface(onClick=onReview,shape=RoundedCornerShape(14.dp),
            color=colors.tertiaryContainer,modifier=Modifier.fillMaxWidth().testTag("home-review")) {
            Row(Modifier.padding(horizontal=16.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.lc_receipt),null,modifier=Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Text(tr("Review drafts", "مراجعة المسودات"),style=MaterialTheme.typography.titleSmall,modifier=Modifier.weight(1f))
                Text(pending.toString(),style=MaterialTheme.typography.titleMedium)
            }
        }

        if (!hideAmounts) {
            val zone = state.homeZone()
            val month = LedgerPeriods.monthFor(LocalDate.now(zone), state.monthStart())
            val bounds = LedgerPeriods.bounds(month, state.monthStart())
            val request=remember(state,month,main) { Any() }
            val flow by produceState<Pair<Any,Result<MonthlyCashFlow>>?>(null,request) {
                value=request to withContext(Dispatchers.Default) {
                    runCatching {
                        val entries=state.entries.filter { it.occurredAt.atZone(zone).toLocalDate() in bounds.start..bounds.endInclusive }
                        MonthlyCashFlow(report(state,entries,"INCOME",main),report(state,entries,"EXPENSE",main))
                    }
                }
            }
            val calculated=flow?.takeIf { it.first===request }?.second
            val totals=calculated?.getOrNull()
            if(totals!=null && (totals.income.first!=0L || totals.expense.first!=0L || !totals.income.second || !totals.expense.second))
                HomeCashFlowChart(totals.income,totals.expense,main,state,"${bounds.start} – ${bounds.endInclusive}")
            else if(calculated?.isFailure==true)Notice(tr("This month's cash flow could not be calculated.","تعذّر حساب التدفق النقدي لهذا الشهر."))
        }




        val featured = accounts.filterNot { it.id in goldIds }.take(2)
        if (featured.isNotEmpty() || goldGroups.isNotEmpty()) SurfaceCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Balances","الأرصدة"), style=MaterialTheme.typography.titleLarge,
                    modifier=Modifier.weight(1f).semantics { heading() })
                TextButton(onClick=onAccounts) { Text(tr("All accounts","كل الحسابات")) }
            }
            featured.forEach { account ->
                Row(Modifier.fillMaxWidth().heightIn(min=52.dp).clickable(role=Role.Button) { onAccount(account.id) },
                    horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
                    VaultGlyph(if(account.type=="LIABILITY") R.drawable.lc_credit_card else R.drawable.lc_wallet)
                    Column(Modifier.weight(1f)) {
                        ValueLine(accountDisplayName(state,account.id,LocalArabic.current),
                            displayMoney(state.wealthBalance(account.id),Currency.valueOf(account.currency)))
                        if(account.type=="LIABILITY") Caption(tr("Liability","التزام"))
                    }
                }
            }
            GoldAccountGroups(state,goldGroups,main,"home",onAccount)
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("Recent activity", "آخر المعاملات"), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() })
            val recent = remember(state.entries) { state.entries.sortedByDescending { it.occurredAt }.take(5) }
            if (recent.isEmpty()) EmptyPanel(R.drawable.lc_receipt,tr("Your first transaction will appear here.", "هنا هتظهر أول معاملة تسجلها."))
            recent.forEach { entry -> EntryCard(state, entry) { onEntry(entry.id) } }
            OutlinedButton(onClick = onRecords, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("home-all-records")) {
                Text(tr("All transactions", "كل المعاملات"))
            }

        }
    }
}
