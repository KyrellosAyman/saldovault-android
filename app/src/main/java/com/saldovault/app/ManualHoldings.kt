package com.saldovault.app

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.AlertDialog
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
import com.saldovault.core.GoldWeight
import com.saldovault.core.GoldPurchase
import com.saldovault.core.Money
import com.saldovault.app.integration.refreshGold
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

private enum class HoldingAction { CREATE, ESTIMATE, DISPOSE, UNDO }

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ManualHoldings(s:VaultState,model:VaultModel) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var action by rememberSaveable { mutableStateOf<HoldingAction?>(null) }
    var removal by remember { mutableStateOf<Pair<String,Int>?>(null) }
    var purity by remember { mutableStateOf<String?>(null) }
    val headers=remember(s.documents) { s.docs("manualAsset").map(ManualAssets::header).sortedBy { it.name } }
    val history=remember(s.documents) { s.docs("manualAssetEvent").map(ManualAssets::event).groupBy { it.assetId } }
    Button(onClick={ selected=null;action=HoldingAction.CREATE },modifier=Modifier.fillMaxWidth().testTag("holding-add")) {
        Text(tr("Add holding","إضافة أصل"))
    }
    if(headers.any { it.kind==ManualAssetKind.GOLD }) {
        TextButton(enabled=!LocalBusy.current,onClick={model.execute { refreshGold(model.repo,force=true) }},modifier=Modifier.testTag("holding-refresh-gold")){Text(tr("Refresh gold prices","تحديث أسعار الذهب"))}
    }
    if(headers.isEmpty())EmptyPanel(R.drawable.lc_gem,tr("Track dated estimates for gold, property and other holdings.","سجّل تقديرات مؤرخة للذهب والعقارات والأصول الأخرى."))
    val pieces=remember(s){s.goldPieces()}
    val grouped=remember(pieces){groupGold(pieces)}
    val accounted=remember(pieces){pieces.mapTo(hashSetOf()) { it.header.id }}
    val main=Currency.valueOf(s.setting("currency","EGP"))
    @Composable fun Piece(header:ManualAssetHeader, index:Int?=null) {
        val current=history[header.id]?.let { AssetLedger.replay(header,it) }?:return
        SurfaceCard {
            Text((if(index==null) "" else tr("Piece $index · ","قطعة $index · "))+s.goldName(header),style=MaterialTheme.typography.titleMedium)
            if(index==null)Caption(holdingKind(header.kind))
            if(GoldWeight.grams(header)==null)header.units?.let { Caption("$it ${header.unitLabel}") }
            val ar=LocalArabic.current
            Caption(displayDateTime(current.effectiveAt,s.homeZone(),ar))
            if(!current.disposed) {
                if(header.kind==ManualAssetKind.GOLD)Caption(if(s.goldValue(header)!=null)tr("Estimated resale value","قيمة إعادة البيع التقديرية")else tr("Last recorded value","آخر قيمة مسجلة"))
                Text(money(s.wealthBalance(AssetLedger.account(header).id),header.currency),style=MaterialTheme.typography.titleLarge,modifier=Modifier.testTag("holding-value-${header.id}"))
                if(header.kind==ManualAssetKind.GOLD) {
                    Caption(tr("Total amount paid: ","إجمالي المبلغ المدفوع: ")+(header.costBasisMinor?.let { money(it,header.currency) }?:tr("Unknown","غير معروف")))
                    val quote=s.goldQuote()
                    val karat=s.goldKarat(header)
                    if(quote!=null && karat!=null && s.goldValue(header)!=null) {
                        val rate=quote.buyEgpPerGram[karat]
                        val label=if(rate!=null)tr("iSagha Egypt · dealer buy","آي صاغة مصر · شراء التاجر")
                            else tr("Estimate from iSagha Egypt 24K","تقدير من عيار 24 في آي صاغة مصر")
                        Caption(label+" · "+money(quote.valueMinor(java.math.BigDecimal.ONE,karat,Currency.EGP),Currency.EGP)+tr("/g","/جرام"))
                        Caption(displayDateTime(quote.quotedAt,s.homeZone(),ar)+(if(quote.staleAt(Instant.now()))tr(" · stale"," · قديم")else ""))
                    } else Caption(tr("Egypt price, weight or exchange rate unavailable","سعر الذهب في مصر أو الوزن أو سعر الصرف غير متاح"))
                    if(GoldWeight.karat(header)==null&&s.setting("goldKarat:${header.id}","").isBlank())Caption(tr("Existing weight assumed 24K. Choose actual purity below.","يفترض عيار ٢٤ للوزن السابق. اختر العيار الحقيقي أدناه."))
                    if(GoldWeight.grams(header)!=null)TextButton(onClick={purity=header.id}){Text(tr("Gold purity","عيار الذهب"))}
                }
            }
            current.disposal?.let { sale->
                Text(tr("Sold","تم البيع"))
                Caption(tr("Proceeds ","المتحصلات ")+money(sale.proceedsMinor,header.currency))
                Caption((if(header.kind==ManualAssetKind.GOLD)tr("Total amount paid: ","إجمالي المبلغ المدفوع: ")else tr("Cost basis ","التكلفة الأصلية "))+(sale.costBasisMinor?.let { money(it,header.currency) }?:tr("Unknown","غير معروفة")))
                sale.gainMinor?.let { Caption(tr("Gain or loss ","الربح أو الخسارة ")+money(it,header.currency,signed=true)) }
            }
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                if(!current.disposed) {
                    if(header.kind!=ManualAssetKind.GOLD)TextButton(onClick={selected=header.id;action=HoldingAction.ESTIMATE}){Text(tr("Update estimate","تحديث التقدير"))}
                    OutlinedButton(modifier=Modifier.testTag("holding-sell-${header.id}"),onClick={selected=header.id;action=HoldingAction.DISPOSE}){Text(tr("Record sale","تسجيل بيع"))}
                }
                if(current.undoRevision!=null)TextButton(onClick={selected=header.id;action=HoldingAction.UNDO}) {
                    Text(tr("Reverse last change","عكس آخر تغيير"))
                }
            }
            HelpDetails(tr("Transaction history","سجل المعاملات")) {
                history[header.id].orEmpty().sortedByDescending { it.revision }.forEach { event->
                    val entry=event.request.action
                    val reversed=history[header.id].orEmpty().any { (it.request.action as? ManualAssetAction.Void)?.targetRevision==event.revision }
                    Caption(displayDateTime(event.request.effectiveAt,s.homeZone(),ar))
                    Text(when(entry) {
                        is ManualAssetAction.Create->if(header.kind==ManualAssetKind.GOLD) {
                            tr("Purchase · ","شراء · ")+(header.costBasisMinor?.let { money(it,header.currency) }?:tr("Amount unknown","المبلغ غير معروف"))
                        }else tr("Added holding","إضافة الأصل")+" · "+money(entry.valueMinor,header.currency)
                        is ManualAssetAction.Estimate->tr("Estimate","تقدير")+" · "+money(entry.valueMinor,header.currency)
                        is ManualAssetAction.Dispose->tr("Sale","بيع")+" · "+money(entry.proceedsMinor,header.currency)
                        is ManualAssetAction.Void->tr("Reversal","عكس المعاملة")
                    }+(if(reversed)tr(" · Reversed"," · معكوسة")else ""))
                    if(entry !is ManualAssetAction.Void)TextButton(enabled=!LocalBusy.current,onClick={removal=header.id to event.revision},modifier=Modifier.testTag("holding-delete-${event.revision}")) {
                        Text(if(entry is ManualAssetAction.Create)tr("Delete holding","حذف الأصل")else tr("Delete transaction","حذف المعاملة"),color=MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
    if(grouped.isNotEmpty()) SurfaceCard {
        PanelHeading(R.drawable.lc_gem,tr("Gold","ذهب"),gold=true)
        val held=grouped.flatMap { it.pieces }
        val value=remember(s,main){com.saldovault.core.Valuator.total(held.map { it.value },main,s.latestFx())}
        val grams=held.fold(java.math.BigDecimal.ZERO){sum,piece->sum+piece.grams}.stripTrailingZeros().toPlainString()
        ValueLine("\u2066$grams g\u2069 · "+tr("${held.size} pieces","${held.size} قطعة"),
            displayMoney(value.total.minor,main),emphasized=true)
        if(!value.complete) Caption(tr("Partial · missing rates","جزئي · أسعار غير متاحة"))
        val quote=s.goldQuote()
        Caption(if(quote==null)tr("Saved values · live price unavailable","قيم محفوظة · السعر الحالي غير متاح")
            else tr("iSagha Egypt · dealer buy · ","آي صاغة مصر · شراء التاجر · ")+displayDateTime(quote.quotedAt,s.homeZone(),LocalArabic.current)+
                if(quote.staleAt(Instant.now()))tr(" · stale"," · قديم")else "")
        if(quote!=null&&held.any { s.goldValue(it.header)==null })Caption(tr("Includes saved values","يشمل قيماً محفوظة"))

        grouped.forEach { group -> androidx.compose.runtime.key(group.name) {
            GoldGroupRow(s,group,main,"holdings") { piece, index -> Piece(piece.header,index) }
        } }
    }
    headers.filterNot { it.id in accounted }.forEach { h -> androidx.compose.runtime.key(h.id) { Piece(h) } }
    val sold=pieces.filter { it.sold }
    if(sold.isNotEmpty()) HelpDetails(tr("Sold gold","الذهب المباع")+" · "+sold.size) {
        sold.forEach { p -> androidx.compose.runtime.key(p.header.id) { Piece(p.header) } }
    }
    removal?.let { (id,revision)->
        val latest=history[id].orEmpty().size
        AlertDialog(onDismissRequest={removal=null},title={Text(if(revision==1)tr("Delete this holding?","حذف هذا الأصل؟")else tr("Delete this transaction?","حذف هذه المعاملة؟"))},
            text={Text(if(revision==1)tr("This removes the holding and all its transactions, including recorded sale proceeds. Balances will be recalculated.","سيحذف الأصل وكل معاملاته بما فيها متحصلات البيع المسجلة، ويعاد حساب الأرصدة.")else tr("The selected transaction will be removed and affected balances recalculated. Other transactions remain.","ستحذف المعاملة المحددة ويعاد حساب الأرصدة المتأثرة مع بقاء المعاملات الأخرى."))},
            confirmButton={TextButton(onClick={removal=null;model.execute { model.repo.deleteHoldingEvent(id,revision,latest) }}){Text(tr("Delete","حذف"),color=MaterialTheme.colorScheme.error)}},
            dismissButton={TextButton(onClick={removal=null}){Text(tr("Cancel","إلغاء"))}})
    }
    purity?.let { id->val h=headers.firstOrNull { it.id==id }; if(h!=null) {
        var karat by remember(id) { mutableStateOf((s.goldKarat(h)?:24).toString()) }
        Editor(tr("Gold purity","عيار الذهب"),{purity=null},onSave={model.execute(onSuccess={purity=null}) { model.repo.setting("goldKarat:$id",karat) }}) {
            Choice(tr("Karat","العيار"),karat,listOf(24,22,21,18,14,9).map { it.toString() to "$it K" }){karat=it}
        }
    } }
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
    var karat by rememberSaveable { mutableStateOf("24") }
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
            val item=header ?: run {
                val paid=cost.takeIf(String::isNotBlank)?.let { Money.parse(it,currency).minor }
                if(kind==ManualAssetKind.GOLD) GoldWeight.newHolding(assetId,units,karat.toInt(),currency,paid)
                else ManualAssetHeader(assetId,title,kind,currency,paid,units.takeIf(String::isNotBlank),label.takeIf(String::isNotBlank))
            }
            val effective=if(operation==HoldingAction.UNDO)requireNotNull(current).effectiveAt else {
                val chosen=LocalDate.parse(Digits.normalize(date))
                val at=CaptureDates.at(chosen,now,zone)
                require(at<=now) { "Choose today or an earlier date." }
                val prior=current?.effectiveAt
                if(prior!=null&&chosen==prior.atZone(zone).toLocalDate())maxOf(prior,at)else at
            }
            val amount=when {
                operation==HoldingAction.UNDO->0L
                operation==HoldingAction.CREATE&&item.kind==ManualAssetKind.GOLD->{
                    require(GoldWeight.grams(item)!=null) { "Enter gold weight in grams." }
                    try { refreshGold(model.repo,force=true) }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){}
                    val latest=model.repo.metadata(listOf("setting","fx"))
                    GoldPurchase.initialRecognitionMinor(item,latest.goldValue(item))
                }
                else->Money.parse(value,item.currency).minor
            }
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
            Choice(tr("Type","النوع"),kind.name,ManualAssetKind.entries.map { it.name to holdingKind(it) }){kind=ManualAssetKind.valueOf(it);error=null}
            Choice(tr("Currency","العملة"),currency.name,Currency.entries.map { it.name to it.name }){currency=Currency.valueOf(it);error=null}
            if(kind==ManualAssetKind.GOLD) {
                Field(tr("Weight · grams","الوزن · جرام"),units,{units=it;error=null},numeric=true)
                Choice(tr("Purity · karat","العيار"),karat,listOf(24,22,21,18,14,9).map { it.toString() to "$it K" }){karat=it}
                val preview=remember(units,karat) {
                    runCatching { GoldWeight.newHolding(assetId,units,karat.toInt(),currency,null).name }.getOrNull()
                }
                if(preview!=null)Text(preview,style=MaterialTheme.typography.titleMedium)
                Field(tr("Total amount paid","إجمالي المبلغ المدفوع")+" · "+currency.name,cost,{cost=it;error=null},numeric=true)
                Caption(tr("Full purchase price, including fees; not the price per gram. Leave blank only if unknown.","إجمالي سعر الشراء شاملاً المصنعية والرسوم، وليس سعر الجرام. اتركه فارغاً فقط إذا لم تعرف المبلغ."))
                Caption(tr("Resale value uses iSagha Egypt dealer buy prices. Enter actual proceeds when you sell.","قيمة إعادة البيع حسب سعر شراء التاجر في آي صاغة مصر. أدخل المبلغ الفعلي عند البيع."))
            }else {
                Field(tr("Holding name","اسم الأصل"),title,{title=it;error=null})
                Field(tr("Cost basis · optional","التكلفة الأصلية · اختياري"),cost,{cost=it;error=null},numeric=true)
                Field(tr("Quantity · optional","الكمية · اختياري"),units,{units=it;error=null},numeric=true)
                Field(tr("Unit · optional","الوحدة · اختياري"),label,{label=it;error=null})
            }
        }
        if(operation!=HoldingAction.UNDO) {
            DateField(tr("Date · YYYY-MM-DD","التاريخ · سنة-شهر-يوم"),date,{date=it;changeSaleField()})
            if(operation!=HoldingAction.CREATE||kind!=ManualAssetKind.GOLD)Field((if(operation==HoldingAction.DISPOSE)tr("Sale proceeds","متحصلات البيع")else tr("Estimated value","القيمة التقديرية"))+" · "+currency.name,
                value,{value=it;changeSaleField()},numeric=true)
        }
        if(operation==HoldingAction.DISPOSE) {
            if(header!=null && header.kind==ManualAssetKind.GOLD) {
                Text(tr("Selling one piece · ","بيع قطعة واحدة · ")+s.goldName(header))
                header.costBasisMinor?.let { Caption(tr("Paid ","المدفوع ")+money(it,header.currency)) }
                events.minByOrNull { it.revision }?.let { Caption(displayDateTime(it.request.effectiveAt,zone,arabic)) }
            }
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
