package com.saldovault.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.saldovault.app.data.AccountRow
import com.saldovault.app.data.ManualAssets
import com.saldovault.app.data.VaultState
import com.saldovault.core.Currency
import com.saldovault.core.GoldWeight
import com.saldovault.core.ManualAssetHeader
import com.saldovault.core.ManualAssetKind
import com.saldovault.core.ManualAssets as Ledger
import com.saldovault.core.Money
import com.saldovault.core.Valuator
import java.math.BigDecimal
import java.time.Instant

internal data class GoldPiece(val header: ManualAssetHeader, val grams: BigDecimal, val karat: Int,
    val purchased: Instant, val sold: Boolean, val value: Money) {
    val accountId = Ledger.account(header).id
}

internal data class GoldGroup(val pieces: List<GoldPiece>) {
    val first = pieces.first()
    val name = GoldWeight.name(first.grams, first.karat)
    val weight = first.grams.multiply(pieces.size.toBigDecimal()).stripTrailingZeros().toPlainString()
}

internal fun groupGold(pieces: List<GoldPiece>) = pieces.filterNot { it.sold }
    .groupBy { it.grams.stripTrailingZeros() to it.karat }
    .values.map { GoldGroup(it.sortedWith(compareBy<GoldPiece> { p -> p.purchased }.thenBy { p -> p.header.id })) }
    .sortedWith(compareBy<GoldGroup> { it.first.grams }.thenByDescending { it.first.karat })

// A view over the original ledger. Never replace a piece ID or multiply a representative value.
internal fun VaultState.goldPieces(accounts: List<AccountRow>? = null): List<GoldPiece> {
    val ids = accounts?.mapTo(hashSetOf()) { it.id }
    val events = docs("manualAssetEvent").map(ManualAssets::event).groupBy { it.assetId }
    return docs("manualAsset").map(ManualAssets::header).mapNotNull { h ->
        if (h.kind != ManualAssetKind.GOLD) return@mapNotNull null
        val account = Ledger.account(h).id
        if (ids != null && account !in ids) return@mapNotNull null
        val history = events[h.id] ?: return@mapNotNull null
        val grams = GoldWeight.grams(h) ?: return@mapNotNull null
        val karat = goldKarat(h) ?: return@mapNotNull null
        GoldPiece(h, grams, karat, history.minBy { it.revision }.request.effectiveAt,
            Ledger.replay(h, history).disposed, Money(wealthBalance(account), h.currency))
    }
}

@Composable internal fun GoldGroupRow(s: VaultState, group: GoldGroup, main: Currency,
    surface: String, content: @Composable (GoldPiece, Int) -> Unit) {
    val label = group.name
    val hidden = LocalAmountsHidden.current
    var expanded by rememberSaveable(label) { mutableStateOf(false) }
    val total = remember(group, main, s) { Valuator.total(group.pieces.map { it.value }, main, s.latestFx()) }
    val stateLabel=if(expanded)tr("Expanded","موسعة")else tr("Collapsed","مطوية")
    HorizontalDivider(color = LocalContentColor.current.copy(alpha = .12f))
    Row(Modifier.fillMaxWidth().testTag("gold-$surface-$label")
        .semantics { if(!hidden)stateDescription=stateLabel }.clickable(enabled=!hidden,role = Role.Button, onClickLabel = if (expanded) tr("Collapse", "طي") else tr("Show pieces", "عرض القطع")) { expanded = !expanded }
        .heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(if (hidden) tr("Gold","ذهب") else "\u2066$label × ${group.pieces.size}\u2069",
                style = MaterialTheme.typography.titleSmall)
            if (!hidden) Text("\u2066${group.weight} g\u2069 " + tr("total", "إجمالي"), style = MaterialTheme.typography.bodySmall)
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(displayMoney(total.total.minor, main), style = MaterialTheme.typography.titleSmall,
                color = if (surface == "home") LocalContentColor.current else incomeColor(s), textAlign = TextAlign.End)
            if (!total.complete) Text(tr("Partial · missing rates","جزئي · أسعار غير متاحة"), style = MaterialTheme.typography.bodySmall)
        }
        if(!hidden)Icon(if(expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,null,tint=MaterialTheme.colorScheme.primary)
    }
    if (expanded && !hidden) group.pieces.forEachIndexed { i, piece -> key(piece.header.id) { content(piece, i + 1) } }
}

@Composable internal fun GoldAccountGroups(s: VaultState, groups: List<GoldGroup>, main: Currency,
    surface: String, onAccount: (String) -> Unit) {
    for (group in groups) key(group.name) {
        GoldGroupRow(s, group, main, surface) { piece, index ->
            Column(Modifier.fillMaxWidth().testTag("account-row-${piece.accountId}")
                .clickable(role = Role.Button) { onAccount(piece.accountId) }.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text(tr("Piece $index", "قطعة $index") + " · " + displayDateTime(piece.purchased, s.homeZone(), LocalArabic.current),
                    style = MaterialTheme.typography.bodyMedium)
                Text(displayMoney(piece.value.minor, piece.value.currency), style = MaterialTheme.typography.titleSmall)
                piece.header.costBasisMinor?.let { Text(tr("Paid ", "المدفوع ") + displayMoney(it, piece.header.currency), style = MaterialTheme.typography.bodySmall) }
                if (s.accounts.any { it.id == piece.accountId && it.archived }) Caption(tr("Archived", "مؤرشف"))
            }
        }
    }
}
