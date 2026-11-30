package com.saldovault.app

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.saldovault.app.data.ManualAssets
import com.saldovault.app.data.VaultState
import com.saldovault.core.CaptureDates
import com.saldovault.core.Currency
import com.saldovault.core.Digits
import com.saldovault.core.EntryKind
import com.saldovault.core.JournalEntry
import com.saldovault.core.Ledger
import com.saldovault.core.ManualAssetAction
import com.saldovault.core.ManualAssetHeader
import com.saldovault.core.ManualAssetKind
import com.saldovault.core.ManualAssetRequest
import com.saldovault.core.ManualAssets as AssetLedger
import com.saldovault.core.ManualReceiptConsent
import com.saldovault.core.Money
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

private enum class HoldingAction { CREATE, ESTIMATE, DISPOSE, UNDO }

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ManualHoldings(s:VaultState,model:VaultModel) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var action by rememberSaveable { mutableStateOf<HoldingAction?>(null) }
    val headers=remember(s.documents) { s.docs("manualAsset").map(ManualAssets::header).sortedBy { it.name } }
    val history=remember(s.documents) { s.docs("manualAssetEvent").map(ManualAssets::event).groupBy { it.assetId } }
    Button(onClick={ selected=null;action=HoldingAction.CREATE },modifier=Modifier.testTag("holding-add")) {
        Text(tr("Add holding","إضافة أصل"))
    }
    if(headers.isEmpty())Caption(tr("Track dated estimates for gold, property and other holdings.","سجّل تقديرات مؤرخة للذهب والعقارات والأصول الأخرى."))
    for(header in headers) {
        val current=history[header.id]?.let { AssetLedger.replay(header,it) }?:continue
        SurfaceCard {
            Text(header.name,style=MaterialTheme.typography.titleMedium)
            Text(holdingKind(header.kind))
            header.units?.let { Caption("$it ${header.unitLabel}") }
            val ar=LocalArabic.current
            Caption(displayDateTime(current.effectiveAt,s.homeZone(),ar))
            if(!current.disposed)Text(money(current.valueMinor,header.currency),modifier=Modifier.testTag("holding-value-${header.id}"))
            current.disposal?.let { sale->
                Text(tr("Sold","تم البيع"))
                Caption(tr("Proceeds ","المتحصلات ")+money(sale.proceedsMinor,header.currency))
                Caption(tr("Cost basis ","التكلفة الأصلية ")+(sale.costBasisMinor?.let { money(it,header.currency) }?:tr("Unknown","غير معروفة")))
                sale.gainMinor?.let { Caption(tr("Gain or loss ","الربح أو الخسارة ")+money(it,header.currency,signed=true)) }
            }
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                if(!current.disposed) {
                    TextButton(onClick={selected=header.id;action=HoldingAction.ESTIMATE}){Text(tr("Update estimate","تحديث التقدير"))}
                    TextButton(onClick={selected=header.id;action=HoldingAction.DISPOSE}){Text(tr("Record sale","تسجيل بيع"))}
                }
                if(current.undoRevision!=null)TextButton(onClick={selected=header.id;action=HoldingAction.UNDO}) {
                    Text(tr("Reverse last change","عكس آخر تغيير"))
                }
            }
        }
    }
    action?.let { choice->
        val header=headers.firstOrNull { it.id==selected }
        if(choice==HoldingAction.CREATE||header!=null)HoldingEditor(s,model,choice,header,history[header?.id].orEmpty()) { action=null }
    }
}

@Composable private fun holdingKind(kind:ManualAssetKind):String=when(kind) {
    ManualAssetKind.PROPERTY->tr("Property","عقار")
    ManualAssetKind.INVESTMENT->tr("Investment","استثمار")
    ManualAssetKind.DEPOSIT->tr("Deposit","وديعة")
    ManualAssetKind.GOLD->tr("Gold","ذهب")
    ManualAssetKind.OTHER->tr("Other","أصل آخر")
}

@Composable private fun HoldingEditor(
    s:VaultState,
    model:VaultModel,
    operation:HoldingAction,
    header:ManualAssetHeader?,
    events:List<com.saldovault.core.ManualAssetEvent>,
    close:()->Unit
) {
    val arabic=LocalArabic.current
    val zone=s.homeZone()
    val current=header?.let { AssetLedger.replay(it,events) }
    val expectedRevision=rememberSaveable { current?.revision?:0 }
    var title by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(ManualAssetKind.GOLD) }
    var currency by rememberSaveable { mutableStateOf(header?.currency?:Currency.valueOf(s.setting("currency","EGP"))) }
    var value by rememberSaveable { mutableStateOf("") }
    var cost by rememberSaveable { mutableStateOf("") }
    var units by rememberSaveable { mutableStateOf("") }
    var label by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(LocalDate.now(zone).toString()) }
    var destination by rememberSaveable { mutableStateOf("") }
    var reason by rememberSaveable { mutableStateOf("") }
    var reviewed by remember { mutableStateOf<List<JournalEntry>>(emptyList()) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val assetId=rememberSaveable { UUID.randomUUID().toString() }
    val eventId=rememberSaveable { UUID.randomUUID().toString() }
    val journalId=rememberSaveable { UUID.randomUUID().toString() }
    val key=rememberSaveable { "manual-asset:${UUID.randomUUID()}" }
    val recordedAt=rememberSaveable { mutableStateOf<Long?>(null) }
    val heading=when(operation) {
        HoldingAction.CREATE->tr("Add holding","إضافة أصل")
        HoldingAction.ESTIMATE->tr("Update estimate","تحديث التقدير")
        HoldingAction.DISPOSE->tr("Record sale","تسجيل بيع")
        HoldingAction.UNDO->tr("Reverse last change","عكس آخر تغيير")
    }
    fun changeSaleField() { reviewed=emptyList();reason="";recordedAt.value=null;error=null }
    Editor(heading,close,onSave={
        val reviewedSale=reviewed
        val now=Instant.ofEpochMilli(recordedAt.value?:System.currentTimeMillis().also { recordedAt.value=it })
        var needed:List<JournalEntry> = emptyList()
        model.execute(reportFailure={false},onFailure={
            recordedAt.value=null
            error=operationFailureMessage(it.message,arabic)
        },onSuccess={
            if(needed.isEmpty())close()
            else { reviewed=needed;reason="" }
        }) {
            val item=header?:ManualAssetHeader(assetId,title,kind,currency,cost.takeIf(String::isNotBlank)?.let { Money.parse(it,currency).minor },
                units.takeIf(String::isNotBlank),label.takeIf(String::isNotBlank))
            val effective=if(operation==HoldingAction.UNDO)requireNotNull(current).effectiveAt else {
                val chosen=LocalDate.parse(Digits.normalize(date))
                val at=CaptureDates.at(chosen,now,zone)
                require(at<=now) { "Choose today's date or an earlier date." }
                val prior=current?.effectiveAt
                if(prior!=null&&chosen==prior.atZone(zone).toLocalDate())maxOf(prior,at)else at
            }
            val amount=if(operation==HoldingAction.UNDO)0L else Money.parse(value,item.currency).minor
            val requested=when(operation) {
                HoldingAction.CREATE->ManualAssetAction.Create(amount)
                HoldingAction.ESTIMATE->ManualAssetAction.Estimate(amount)
                HoldingAction.DISPOSE->{
                    require(destination.isNotBlank()) { "Choose a receiving account." }
                    if(amount>0) {
                        val matches=model.repo.possiblePayments(destination,Money(amount,item.currency),EntryKind.INCOME,effective)
                        if(matches!=reviewedSale) {
                            if(matches.isNotEmpty()) { needed=matches;return@execute }
                            require(reviewedSale.isEmpty()) { "The possible receipts changed. Reopen this sale and review it again." }
                        }
                    }
                    ManualAssetAction.Dispose(amount,destination,reviewedSale.takeIf { it.isNotEmpty() }?.let { ManualReceiptConsent(it,reason) })
                }
                HoldingAction.UNDO->ManualAssetAction.Void(requireNotNull(current?.undoRevision),reason)
            }
            model.repo.applyManualAsset(item,ManualAssetRequest(eventId,journalId,key,expectedRevision,effective,now,requested))
        }
    },error=error) {
        if(operation==HoldingAction.CREATE) {
            Field(tr("Holding name","اسم الأصل"),title,{title=it;error=null})
            Choice(tr("Type","النوع"),kind.name,ManualAssetKind.entries.map { it.name to holdingKind(it) }){kind=ManualAssetKind.valueOf(it);error=null}
            Choice(tr("Currency","العملة"),currency.name,Currency.entries.map { it.name to it.name }){currency=Currency.valueOf(it);error=null}
            Field(tr("Cost basis · optional","التكلفة الأصلية · اختياري"),cost,{cost=it;error=null},numeric=true)
            Field(tr("Quantity · optional","الكمية · اختياري"),units,{units=it;error=null},numeric=true)
            Field(tr("Unit · optional","الوحدة · اختياري"),label,{label=it;error=null})
        }
        if(operation!=HoldingAction.UNDO) {
            DateField(tr("Date · YYYY-MM-DD","التاريخ · سنة-شهر-يوم"),date,{date=it;changeSaleField()})
            Field((if(operation==HoldingAction.DISPOSE)tr("Sale proceeds","متحصلات البيع")else tr("Estimated value","القيمة التقديرية"))+" · "+currency.name,
                value,{value=it;changeSaleField()},numeric=true)
        }
        if(operation==HoldingAction.DISPOSE) {
            val accounts=s.accounts.filter { Ledger.isFundingAccount(it.domain())&&it.type=="ASSET"&&it.currency==currency.name }
            Choice(tr("Receiving account","حساب الاستلام"),destination,accounts.map { it.id to it.name }){destination=it;changeSaleField()}
            if(reviewed.isNotEmpty()) {
                Notice(tr("Possible existing receipts. Save only if this sale is a separate receipt.","توجد متحصلات مسجلة محتملة. احفظ فقط إذا كانت عملية البيع متحصلات منفصلة."))
                reviewed.forEach { EntryCard(s,it) }
            }
        }
        if(operation==HoldingAction.UNDO||reviewed.isNotEmpty())Field(tr("Reason","السبب"),reason,{reason=it;error=null})
    }
}
