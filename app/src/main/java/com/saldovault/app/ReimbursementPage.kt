package com.saldovault.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.unit.dp
import com.saldovault.app.data.ReimbursementLink
import com.saldovault.app.data.ReimbursementLinks
import com.saldovault.app.data.VaultState
import com.saldovault.app.data.linkReimbursement
import com.saldovault.app.data.unlinkReimbursement
import com.saldovault.core.Money
import com.saldovault.core.Reimbursements
import java.util.UUID

@Composable internal fun ReimbursementPage(state: VaultState, model: VaultModel, details: (String) -> Unit) {
    var action by rememberSaveable { mutableStateOf<String?>(null) }
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    val links = remember(state) { ReimbursementLinks.active(state).groupBy { it.outlay } }
    val entries = remember(state.entries) { state.entries.associateBy { it.id } }
    val accounts = remember(state.accounts) { state.accounts.associate { it.id to it.domain() } }
    val arabic = LocalArabic.current
    val busy = LocalBusy.current
    fun open(type: String, id: String? = null) { action = type; target = id }

    Button(modifier=Modifier.fillMaxWidth(),colors = readableButtonColors(), enabled = !busy, onClick = { open("claim") }) {
        Text(tr("Link a shared expense", "ربط مصروف مشترك"))
    }
    if (links.isEmpty()) EmptyPanel(R.drawable.lc_handshake,tr("No linked reimbursements", "لا توجد مبالغ مستحقة مرتبطة"))
    for ((outlay, group) in links) {
        val claim = group.singleOrNull { it.isOutlay } ?: continue
        val entry = entries[outlay] ?: continue
        val payment = Reimbursements.source(entry, accounts, outlay = true) ?: continue
        val paid = group.filterNot { it.isOutlay }
        val outstanding = Reimbursements.remaining(claim.minor, paid.map { it.minor })
        val currency = payment.cash.currency
        SurfaceCard {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Title(entryDisplayNote(entry, arabic).ifBlank { tr("Shared expense", "مصروف مشترك") })
                Caption(displayDateTime(entry.occurredAt, state.homeZone(), arabic))
                Text(tr("Gross paid", "إجمالي المدفوع") + " · " + money(payment.amount, currency))
                Text(tr("Your share", "نصيبك") + " · " + money(payment.amount - claim.minor, currency))
                Text(tr("Outstanding", "المتبقي للتحصيل") + " · " + money(outstanding, currency),style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.primary)
                OutlinedButton(enabled = !busy, colors = readableOutlinedButtonColors(), onClick = { details(outlay) }) {
                    Text(tr("Original expense", "المصروف الأصلي"))
                }
                if (outstanding > 0) Button(enabled = !busy, colors = readableButtonColors(), onClick = { open("receipt", outlay) }) {
                    Text(tr("Link a repayment", "ربط مبلغ محصّل"))
                }
                for (receipt in paid) {
                    val record = entries[receipt.source] ?: continue
                    Caption(displayDateTime(record.occurredAt, state.homeZone(), arabic) + " · " + money(receipt.minor, currency))
                    OutlinedButton(enabled = !busy, colors = readableOutlinedButtonColors(), onClick = { details(receipt.source) }) {
                        Text(tr("Repayment details", "تفاصيل المبلغ المحصّل"))
                    }
                    OutlinedButton(enabled = !busy, colors = readableOutlinedButtonColors(), onClick = { open("undo", receipt.operation) }) {
                        Text(tr("Undo repayment link", "إلغاء ربط المبلغ المحصّل"))
                    }
                }
                if (paid.isEmpty()) OutlinedButton(enabled = !busy, colors = readableOutlinedButtonColors(), onClick = { open("undo", claim.operation) }) {
                    Text(tr("Undo expense link", "إلغاء ربط المصروف"))
                }
            }
        }
    }
    val close = { action = null; target = null }
    when (action) {
        "claim" -> ReimbursementEditor(state, model, null, emptyList(), close)
        "receipt" -> target?.let { id -> ReimbursementEditor(state, model, id, links[id].orEmpty(), close) }
        "undo" -> target?.let { id ->
            var reason by rememberSaveable(id) { mutableStateOf("") }
            var error by rememberSaveable(id) { mutableStateOf<String?>(null) }
            Editor(tr("Undo reimbursement link", "إلغاء ربط المبلغ المستحق"), close, {
                model.execute(onSuccess = close, onFailure = { error = operationFailureMessage(it.message, arabic) }) {
                    model.repo.unlinkReimbursement(id, reason.trim())
                }
            }, error) {
                Caption(tr("The original transaction stays in your records. Its original category will be used again.",
                    "تظل المعاملة الأصلية في سجلاتك، ويُعاد استخدام تصنيفها الأصلي."))
                Field(tr("Correction reason", "سبب التصحيح"), reason, { reason = it; error = null })
            }
        }
    }
}

@Composable private fun ReimbursementEditor(state: VaultState, model: VaultModel, outlay: String?,
    links: List<ReimbursementLink>, close: () -> Unit) {
    var selected by rememberSaveable(outlay) { mutableStateOf("") }
    var query by rememberSaveable(outlay) { mutableStateOf("") }
    var share by rememberSaveable(outlay) { mutableStateOf("") }
    var error by rememberSaveable(outlay) { mutableStateOf<String?>(null) }
    val operation = rememberSaveable(outlay) { UUID.randomUUID().toString() }
    val arabic = LocalArabic.current
    val accounts = remember(state.accounts) { state.accounts.associate { it.id to it.domain() } }
    val active = remember(state) { ReimbursementLinks.active(state).map { it.source }.toSet() }
    val original = outlay?.let { id -> state.entries.firstOrNull { it.id == id } }
    val currency = original?.let { Reimbursements.source(it, accounts, outlay = true)?.cash?.currency }
    val open = links.singleOrNull { it.isOutlay }?.let { claim ->
        Reimbursements.remaining(claim.minor, links.filterNot { it.isOutlay }.map { it.minor })
    }
    val reversed = remember(state.entries) { state.entries.mapNotNull { it.reversesId }.toSet() }
    val choices = remember(state.entries, accounts, active, outlay, open) {
        state.entries.mapNotNull { entry ->
            if (entry.id in active || entry.id in reversed) return@mapNotNull null
            val source = Reimbursements.source(entry, accounts, outlay = outlay == null) ?: return@mapNotNull null
            if (accounts.getValue(source.cash.accountId).archived || accounts.getValue(source.category.accountId).archived ||
                outlay != null && (original == null || currency != source.cash.currency ||
                    entry.occurredAt < original.occurredAt || source.amount > (open ?: 0))) return@mapNotNull null
            entry to source
        }
    }
    val source = choices.firstOrNull { it.first.id == selected }?.second
    val missing = tr("Choose an eligible transaction.", "اختر معاملة مؤهلة.")
    val invalid = tr("Enter a share up to the original payment.", "أدخل حصة لا تتجاوز المبلغ الأصلي.")
    Editor(if (outlay == null) tr("Link shared expense", "ربط مصروف مشترك") else tr("Link repayment", "ربط مبلغ محصّل"), close, {
        val item = source
        if (item == null) error = missing
        else {
            val amount = if (outlay == null) runCatching { Money.parse(share, item.cash.currency).minor }.getOrNull() else item.amount
            if (amount == null || amount !in 1..item.amount) error = invalid
            else model.execute(onSuccess = close, onFailure = { error = operationFailureMessage(it.message, arabic) }) {
                model.repo.linkReimbursement(outlay ?: selected, selected, amount, operation)
            }
        }
    }, error) {
        if (outlay != null && currency != null && open != null) {
            Text(tr("Outstanding", "المتبقي للتحصيل") + " · " + money(open, currency))
            Caption(tr("Select an existing incoming transaction. Its cash amount will be applied to this claim.",
                "اختر معاملة واردة مسجلة. يُخصم مبلغها من هذا المستحق."))
        }
        Field(tr("Search by note or account", "البحث بالملاحظة أو الحساب"), query, { query = it })
        val filtered = choices.asSequence().filter { (entry, source) -> query.isBlank() || entry.id == selected ||
            entryDisplayNote(entry, arabic).contains(query, ignoreCase = true) ||
            accounts.getValue(source.cash.accountId).name.contains(query, ignoreCase = true) }.take(31).toList()
        if (filtered.isEmpty()) Caption(tr("No eligible transactions", "لا توجد معاملات مؤهلة"))
        else {
            val top = filtered.take(30)
            val rows = if (source != null && top.none { it.first.id == selected }) choices.filter { it.first.id == selected } + top else top
            Choice(tr("Transaction", "المعاملة"), selected, rows.map { (entry, source) ->
                val note = entryDisplayNote(entry, arabic).ifBlank { accounts.getValue(source.cash.accountId).name }
                entry.id to listOf(note, money(source.amount, source.cash.currency),
                    displayDateTime(entry.occurredAt, state.homeZone(), arabic)).joinToString(" · ")
            }) { selected = it; error = null }
            if (filtered.size > 30) Caption(tr("Search to find older transactions", "ابحث للعثور على المعاملات الأقدم"))
        }
        if (outlay == null) Field(tr("Amount owed to you", "المبلغ المستحق لك"), share,
            { share = it; error = null }, numeric = true, leftToRight = true)
    }
}
