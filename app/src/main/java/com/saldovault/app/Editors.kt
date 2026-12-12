package com.saldovault.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.cancel
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.BigInteger
import java.time.*
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

@Composable fun AccountEditor(s:VaultState,model:VaultModel,close:()->Unit) {
    val editorScope=rememberCoroutineScope()
    val closeEditor={editorScope.cancel();close()}
    var name by rememberSaveable { mutableStateOf("") };var currency by rememberSaveable { mutableStateOf(s.setting("currency","EGP")) };var kind by rememberSaveable { mutableStateOf("DEBIT") };var opening by rememberSaveable { mutableStateOf("0") };var suffix by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf("") }
    val organization=remember(s.documents,s.accounts){AccountOrganizationStore.read(s)}
    var saveError by rememberSaveable { mutableStateOf<String?>(null) };val arabic by rememberUpdatedState(LocalArabic.current)
    val accountKey=rememberSaveable { UUID.randomUUID().toString() }
    val liability=kind in listOf("CREDIT","LIABILITY")
    Editor(tr("New account","حساب جديد"),closeEditor,{saveError=null;model.clearMessage();model.execute(reportFailure={!editorScope.isActive},onSuccess=closeEditor,onFailure={saveError=operationFailureMessage(it.message,arabic)}) {
        val money=Money.parse(opening,Currency.valueOf(currency));val type=if(liability)AccountType.LIABILITY else AccountType.ASSET
        require(!liability||money.minor>=0)
        val method=PaymentMethod.entries.firstOrNull { it.name==kind }
        model.repo.db.withTransaction {
            model.repo.createAccount(name,money.currency,type,if(liability)Math.negateExact(money.minor)else money.minor,method,suffix.ifBlank { null }.takeIf { method==PaymentMethod.CREDIT||method==PaymentMethod.DEBIT },accountKey)
            val assigned=group.ifBlank { if(kind=="LIABILITY")"loan"else if(kind=="ASSET")"other"else"" }
            if(assigned.isNotBlank())AccountOrganizationStore.update(model.repo){it.assign(accountKey,assigned)}
        }
    }}) {
        saveError?.let { Text(it,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall) }
        Field(tr("Account name","اسم الحساب"),name,{name=it;saveError=null})
        Choice(tr("Currency","العملة"),currency,Currency.entries.map { it.name to it.name }){currency=it;saveError=null}
        Choice(tr("Account type","نوع الحساب"),kind,listOf("DEBIT" to tr("Bank / debit","بنك / خصم مباشر"),"CASH" to tr("Cash","نقدي"),"CREDIT" to tr("Credit card / liability","بطاقة ائتمان / التزام"),"ASSET" to tr("Other asset / savings","أصل آخر / ادخار"),"LIABILITY" to tr("Loan / other liability","قرض / التزام آخر"))){kind=it;saveError=null}
        Choice(tr("Account group","مجموعة الحساب"),group,listOf("" to tr("Automatic","تلقائي"))+organization.groups.filterNot { it.archived }.map { it.id to groupLabel(it) }){group=it;saveError=null}
        Field(if(liability)tr("Opening amount owed","الدين الافتتاحي")else tr("Opening balance","الرصيد الافتتاحي"),opening,{opening=it;saveError=null},numeric=true)
        if(kind in listOf("DEBIT","CREDIT"))Field(tr("Card last 4 digits · optional","آخر ٤ أرقام للبطاقة · اختياري"),suffix,{suffix=it;saveError=null},numeric=true)
    }
}
@Composable fun EntryEditor(s:VaultState,model:VaultModel,original:JournalEntry?=null,close:()->Unit) {
    val editorScope=rememberCoroutineScope()
    val closeEditor={editorScope.cancel();close()}
    val originalAccount=original?.postings?.firstOrNull { p->s.userAccounts().any { it.id==p.accountId } }
    val originalCategory=original?.let { entry->s.categoryRows().firstOrNull { c->entry.postings.any { it.accountId=="${c.id}:${it.currency}" } }?.id }
    var account by rememberSaveable { mutableStateOf(originalAccount?.accountId?:accountOptions(s).firstOrNull()?.first?:"") }
    var category by rememberSaveable { mutableStateOf(originalCategory?:"food") }
    var incomeCategory by rememberSaveable { mutableStateOf(original?.postings?.firstOrNull { p->s.accounts.any { it.id==p.accountId&&it.type=="INCOME" } }?.let { it.accountId.removeSuffix(":${it.currency}") }?:"income") }
    var kind by rememberSaveable { mutableStateOf(original?.kind?.name?:"EXPENSE") }
    var amount by rememberSaveable { mutableStateOf(originalAccount?.signedMinor?.let { BigDecimal.valueOf(kotlin.math.abs(it),2).toPlainString() }?:"") }
    var showCalculator by rememberSaveable { mutableStateOf(false) }
    val entryCurrency=s.accounts.firstOrNull { it.id==account }?.currency?.let(Currency::valueOf)
    var note by rememberSaveable { mutableStateOf(original?.note?:"") }
    var tags by rememberSaveable { mutableStateOf(original?.let { s.tags(it.id).joinToString(", ") }?:"") }
    var reason by rememberSaveable { mutableStateOf("") }
    var details by rememberSaveable { mutableStateOf(original!=null||!s.enabled("quickAdd",true)||s.setting("entryTime","automatic")=="manual") }
    var saveError by rememberSaveable { mutableStateOf<String?>(null) };val arabic by rememberUpdatedState(LocalArabic.current)
    val zone=s.homeZone()
    var date by rememberSaveable { mutableStateOf(original?.occurredAt?.atZone(zone)?.toLocalDate()?.toString()?:LocalDate.now(zone).toString()) }
    val manualTime=s.setting("entryTime","automatic")=="manual"
    var time by rememberSaveable { mutableStateOf((original?.occurredAt?.atZone(zone)?.toLocalTime()?:LocalTime.now(zone)).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))) }
    val entryKey=rememberSaveable { UUID.randomUUID().toString() }
    LaunchedEffect(s.entries.size,entryKey){if(s.entries.any { it.idempotencyKey==if(original==null)entryKey else"correction:$entryKey" })close()}
    Editor(if(original==null)tr("Add transaction","إضافة معاملة")else tr("Correct transaction","تصحيح المعاملة"),closeEditor,{saveError=null;model.clearMessage();model.execute(reportFailure={!editorScope.isActive},onSuccess=closeEditor,onFailure={saveError=operationFailureMessage(it.message,arabic)}) {
        val a=s.accounts.first { it.id==account };val value=Money.parse(amount,Currency.valueOf(a.currency));require(value.minor>0)
        val day=LocalDate.parse(Digits.normalize(date));require(day<=LocalDate.now(zone))
        val at=if(manualTime)day.atTime(LocalTime.parse(Digits.normalize(time).trim(),java.time.format.DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(java.time.format.ResolverStyle.STRICT))).atZone(zone).toInstant() else if(original!=null&&day==original.occurredAt.atZone(zone).toLocalDate())original.occurredAt else if(day==LocalDate.now(zone))Instant.now()else day.atTime(12,0).atZone(zone).toInstant()
        require(at<=Instant.now()) { "Transaction time cannot be in the future" }
        val selectedCategory=if(kind=="INCOME")incomeCategory else category
        val parsedTags=EntryTags.validate(tags.split(',', '،').map { it.trim() }.filter(String::isNotBlank))
        val text=note.ifBlank { if(kind=="INCOME")IncomeCategories.read(s).firstOrNull { it.id==incomeCategory }?.name?:"Income"else s.categoryRows().first { it.id==category }.english }
        if(original==null)model.repo.postPayment(account,selectedCategory,value.minor,EntryKind.valueOf(kind),text,at,key=entryKey,tags=parsedTags)
        else model.repo.correctPayment(original.id,account,selectedCategory,value.minor,EntryKind.valueOf(kind),text,at,reason,entryKey,parsedTags)
    }},error=saveError,scrollTitle=androidx.compose.ui.platform.LocalConfiguration.current.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
        Field(tr("Amount","المبلغ")+" · "+(entryCurrency?.name?:""),amount,{amount=it;saveError=null},numeric=true,prominent=true,trailing={
            IconButton(onClick={showCalculator=true},enabled=entryCurrency!=null){
                Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_calculator),tr("Calculator","الآلة الحاسبة"))
            }
        })
        Choice(tr("Account","الحساب"),account,accountOptions(s)){account=it;saveError=null}
        Choice(tr("Type","النوع"),kind,listOf("EXPENSE" to tr("Expense","مصروف"),"INCOME" to tr("Income","دخل"),"REFUND" to tr("Refund","استرداد"))){kind=it;saveError=null}
        if(kind=="INCOME")Choice(tr("Income category","فئة الدخل"),incomeCategory,listOf("income" to tr("Uncategorized income","دخل غير مصنف"))+IncomeCategories.read(s).filter { !it.archived||it.id==incomeCategory }.map { it.id to it.name }){incomeCategory=it;saveError=null}
        else {
            val categories=s.categoryRows().filter { (original!=null||kind=="REFUND"||it.archivedAt==null)&&(s.enabled("subcategories",true)||it.parentId==null||it.id==category) }
            Choice(tr("Category","الفئة"),category,categories.map { it.id to categoryName(it,LocalArabic.current) }){category=it;saveError=null}
        }
        if(original!=null){Field(tr("Correction reason","سبب التصحيح"),reason,{reason=it;saveError=null});Caption(tr("The original stays in history. The reversal and corrected record save together.","يظل الأصل في التاريخ. يُحفظ العكس والقيد الصحيح معاً."))}
        if(!manualTime)TextButton(onClick={details=!details}){Text(if(details)tr("Fewer details","تفاصيل أقل")else tr("More details","تفاصيل إضافية"))}
        if(details||manualTime) {
            Field(tr("Merchant or note","التاجر أو ملاحظة"),note,{note=it;saveError=null})
            if(s.enabled("autocomplete",true)&&note.trim().length>=2) {
                val suggestions=remember(s.entries,note) { s.entries.asSequence().filter { it.kind in setOf(EntryKind.EXPENSE,EntryKind.INCOME,EntryKind.REFUND) }.map { it.note.trim() }.filter { it.length<=120&&it.startsWith(note.trim(),ignoreCase=true)&&!it.equals(note.trim(),ignoreCase=true) }.distinct().take(4).toList() }
                if(suggestions.isNotEmpty())FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) { suggestions.forEach { suggestion->AssistChip(onClick={note=suggestion},label={Text(suggestion,maxLines=1)}) } }
            }
            DateField(tr("Date · YYYY-MM-DD","التاريخ · سنة-شهر-يوم"),date,{date=it;saveError=null})
            if(manualTime)Field(tr("Time · HH:mm (24-hour)","الوقت · ساعة:دقيقة"),time,{time=it;saveError=null},leftToRight=true)
            Field(tr("Tags · optional · comma separated","وسوم · اختياري · مفصولة بفاصلة"),tags,{tags=it;saveError=null})
        }
    }
    if(showCalculator&&entryCurrency!=null)EntryCalculator(amount,entryCurrency,{amount=it;showCalculator=false;saveError=null}){showCalculator=false}
}
@Composable fun TransferEditor(s:VaultState,model:VaultModel,close:()->Unit) {
    var source by rememberSaveable { mutableStateOf(accountOptions(s).firstOrNull()?.first?:"") };var destination by rememberSaveable { mutableStateOf(accountOptions(s).getOrNull(1)?.first?:"") };var debit by rememberSaveable { mutableStateOf("") };var credit by rememberSaveable { mutableStateOf("") };var fees by rememberSaveable { mutableStateOf("0") }
    val transferKey=rememberSaveable { UUID.randomUUID().toString() }
    val a=s.accounts.firstOrNull { it.id==source };val b=s.accounts.firstOrNull { it.id==destination }
    Editor(tr("Transfer / card repayment","تحويل / سداد بطاقة"),close,{model.execute(onSuccess=close) { require(a!=null&&b!=null);val from=a.domain();val to=b.domain();val total=Money.parse(debit,from.currency);val fee=Money.parse(fees,from.currency);val amounts=TransferAmounts.fromTotal(total,fee,to.currency,if(from.currency==to.currency)null else Money.parse(credit,to.currency));val out=amounts.principal;val into=amounts.received;val feeAccount=s.accounts.first { it.id=="interest:${a.currency}" }.domain();val at=Instant.now();val quote=s.fxAt(at);model.repo.post(Ledger.transfer(UUID.randomUUID().toString(),transferKey,from,to,out,into,at,"Transfer · ${a.name} → ${b.name}",fee,feeAccount,quote?.id)) }}) {
        Choice(tr("From","من"),source,accountOptions(s)){source=it};Choice(tr("To","إلى"),destination,accountOptions(s)){destination=it};Field(tr("Total debited","إجمالي الخصم")+" · "+a?.currency,debit,{debit=it},numeric=true);if(a?.currency!=b?.currency)Field(tr("Received","المبلغ المستلم")+" · "+b?.currency,credit,{credit=it},numeric=true);Field(tr("Fee","الرسوم")+" · "+a?.currency,fees,{fees=it},numeric=true);Caption(tr("Fee is included in the total.","الرسوم ضمن إجمالي الخصم."))
    }
}
@Composable fun CaptureEditor(model:VaultModel,onSaved:()->Unit,close:()->Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val captureKey=rememberSaveable { UUID.randomUUID().toString() }
    val captureFocus=remember { FocusRequester() }
    Editor(tr("Tell your day","احكِ يومك"),close,{model.execute(onSuccess=onSaved) { require(text.isNotBlank());CaptureService(model.repo).ingest(text,"manual-text:"+captureKey) }}) { Box(Modifier.focusRequester(captureFocus)){Field(tr("Arabic + English","عربي + English"),text,{text=it},lines=3)};LaunchedEffect(Unit){captureFocus.requestFocus()};Caption(tr("Review details before posting.","راجع التفاصيل قبل الحفظ.")) }
}
@Composable fun ReviewPage(s:VaultState,model:VaultModel,selectedEvidence:String?=null,scroll:androidx.compose.foundation.ScrollState?=null) {
    val rows=remember(s.documents,selectedEvidence) {
        s.docs("candidate").groupBy { JSONObject(it.payload).optString("evidence") }.entries
            .filter { selectedEvidence == null || it.key == selectedEvidence }
            .sortedByDescending { group -> group.value.maxOf { it.updatedAt } }
            .flatMap { group -> group.value.sortedBy { it.id.substringAfterLast(':').toIntOrNull() ?: Int.MAX_VALUE } }
    }
    if(rows.isEmpty()) {
        EmptyPanel(R.drawable.lc_receipt,if (selectedEvidence != null) tr("Recording reviewed", "تمت المراجعة لهذا التسجيل")
                else tr("All caught up. No entries waiting for review.","تمت المراجعة. لا توجد معاملات معلقة."))
        return
    }
    var chosen by rememberSaveable(selectedEvidence) { mutableStateOf(rows.first().id) }
    var position by rememberSaveable(selectedEvidence) { mutableIntStateOf(0) }
    val index=rows.indexOfFirst { it.id==chosen }.takeIf { it>=0 } ?: position.coerceIn(rows.indices)
    val row=rows[index]
    val drafts=androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    LaunchedEffect(row.id) {
        if(chosen!=row.id && rows.none { it.id==chosen }) drafts.removeState(chosen)
        chosen=row.id
        position=index
        scroll?.scrollTo(0)
    }
    if(rows.size>1) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
            IconButton(enabled=index>0,onClick={chosen=rows[index-1].id}) {
                Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowLeft,tr("Previous entry","المعاملة السابقة"))
            }
            Text(tr("Entry ${index+1} of ${rows.size}","المعاملة ${index+1} من ${rows.size}"),
                style=MaterialTheme.typography.titleSmall,textAlign=androidx.compose.ui.text.style.TextAlign.Center,
                modifier=Modifier.weight(1f).semantics { heading() })
            IconButton(enabled=index<rows.lastIndex,onClick={chosen=rows[index+1].id}) {
                Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowRight,tr("Next entry","المعاملة التالية"))
            }
        }
    }
    drafts.SaveableStateProvider(row.id) { key(row.id,row.payload) {
        val j=JSONObject(row.payload)
        var retry by remember { mutableIntStateOf(0) }
        val original by produceState<Result<JSONObject?>?>(null,j.getString("evidence"),retry) { value=null;value=withContext(Dispatchers.IO){runCatching { model.repo.dao.document(j.getString("evidence"))?.let { JSONObject(it.payload) } }} }
        val source=original?.getOrNull()
        val editorScope=rememberCoroutineScope()
        val arabic by rememberUpdatedState(LocalArabic.current)
        var saveError by rememberSaveable { mutableStateOf<String?>(null) }
        val decision=remember { BringIntoViewRequester() }
        LaunchedEffect(saveError) { if(saveError!=null){withFrameNanos { };decision.bringIntoView()} }
        var approve by rememberSaveable { mutableStateOf(false) }
        var account by rememberSaveable { mutableStateOf(j.optional("account")?:"") }
        var category by rememberSaveable { mutableStateOf(j.optional("category")?.takeIf { it!="income" }.orEmpty()) }
        var kind by rememberSaveable { mutableStateOf(j.optional("kind")?:"") }
        var amount by rememberSaveable { mutableStateOf(if(j.isNull("minor"))(j.optional("rawAmount")?:"")else BigDecimal.valueOf(j.getLong("minor"),2).toPlainString()) }
        val originalCurrency=j.optional("currency").orEmpty()
        var selectedCurrency by rememberSaveable { mutableStateOf(originalCurrency.ifBlank { s.accounts.firstOrNull { it.id==account }?.currency.orEmpty() }) }
        val unsupportedCurrency=j.optional("unsupportedCurrency")
        val needsCurrencyReview=unsupportedCurrency!=null||originalCurrency.isNotBlank()&&selectedCurrency!=originalCurrency
        var currencyReviewed by rememberSaveable(selectedCurrency) { mutableStateOf(false) }
        var toAccount by rememberSaveable { mutableStateOf(j.optional("destinationAccount").orEmpty()) }
        var receivedText by rememberSaveable { mutableStateOf(if(j.isNull("receivedMinor"))""else BigDecimal.valueOf(j.getLong("receivedMinor"),2).toPlainString()) }
        var creation by rememberSaveable { mutableStateOf<String?>(null) }
        val canCreate=source!=null&&!j.optBoolean("provisional",false)&&!LocalBusy.current
        val activeAccountOptions=accountOptions(s)
        val eligibleAccounts=activeAccountOptions.filter { (id,_)->selectedCurrency.isBlank()||s.accounts.any { it.id==id&&it.currency==selectedCurrency } }
        val categoryReady=kind in setOf("INCOME","TRANSFER")||s.categoryRows().any { it.id==category&&it.archivedAt==null }
        val zone=s.homeZone()
        val sourceAt=Instant.ofEpochMilli(j.optLong("occurredAt",System.currentTimeMillis()))
        val originalDate=sourceAt.atZone(zone).toLocalDate()
        val issues=j.getJSONArray("issues")
        val needsDate=(0 until issues.length()).any { issues.getString(it) in setOf(
            "future_payment_date","multiple_payment_dates_require_review","invalid_payment_date","relative_payment_date_requires_review"
        ) }
        var date by rememberSaveable { mutableStateOf(if(needsDate)""else originalDate.toString()) }
        val at=runCatching {
            val now=Instant.now()
            val day=LocalDate.parse(Digits.normalize(date))
            require(day<=now.atZone(zone).toLocalDate())
            if(day==originalDate&&!needsDate)minOf(sourceAt,now)else CaptureDates.at(day,now,zone)
        }.getOrNull()
        val fromRow=s.accounts.firstOrNull { it.id==account&&Ledger.isFundingAccount(it.domain()) }
        val toRow=s.accounts.firstOrNull { it.id==toAccount&&Ledger.isFundingAccount(it.domain()) }
        val reviewedCurrency=runCatching { Currency.valueOf(selectedCurrency) }.getOrNull()
        val value=DiaryCapture.draftMoney(amount,reviewedCurrency,fromRow?.currency?.let(Currency::valueOf))
        val type=runCatching { EntryKind.valueOf(kind) }.getOrNull()
        val matches=if(value!=null&&type in setOf(EntryKind.EXPENSE,EntryKind.INCOME,EntryKind.REFUND)&&at!=null)RecordMatcher.possible(s.entries,account,value,type!!,at)else emptyList()
        val crossCurrency=toRow!=null&&fromRow!=null&&toRow.currency!=fromRow.currency
        val receivedMoney=if(crossCurrency)runCatching { Money.parse(Digits.normalize(receivedText),Currency.valueOf(toRow!!.currency)) }.getOrNull()?.takeIf { it.minor>0 }else null
        val transferDuplicates=if(type==EntryKind.TRANSFER&&value!=null&&at!=null&&fromRow!=null&&toRow!=null&&fromRow.id!=toRow.id)CaptureTransfer.possibleDuplicates(s.entries,fromRow.domain(),toRow.domain(),value,at)else emptyList()
        val transferReady=fromRow!=null&&toRow!=null&&fromRow.id!=toRow.id&&(!crossCurrency||receivedMoney!=null)
        var existing by rememberSaveable(account,amount,kind,date) { mutableStateOf("") }
        var separate by rememberSaveable(account,amount,kind,date,toAccount) { mutableStateOf(false) }
        var details by rememberSaveable { mutableStateOf(false) }
        SurfaceCard {
            if(source!=null) {
                val bank=source.optional("sender")
                val voice=source.optString("sourceId").startsWith("voice:")
                val excerpt=if(bank!=null)source.getString("text") else j.getString("text")
                Surface(color=MaterialTheme.colorScheme.primaryContainer,
                    shape=androidx.compose.foundation.shape.RoundedCornerShape(12.dp),modifier=Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        Text(if(bank!=null)tr("SMS · ","رسالة نصية · ")+bank else if(voice)
                            tr("Voice diary","اليومية الصوتية") else tr("Written diary","اليومية المكتوبة"),
                            style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier=Modifier.semantics { heading() })
                        PagedEvidence(if(voice)VoiceText.clean(excerpt) else excerpt,"candidate:${row.id}")
                    }
                }
            }else if(original==null)Caption(tr("Loading original…","جارٍ تحميل الأصل…"))
            else {
                Text(tr("Original unavailable. Retry before confirming.","الأصل غير متاح. أعد المحاولة قبل التأكيد."),color=MaterialTheme.colorScheme.error)
                TextButton(onClick={retry++}){Text(tr("Retry","إعادة المحاولة"))}
            }
            if(j.isNull("minor")&&j.optional("rawAmount")!=null)Caption(tr("Amount heard: ","المبلغ المسموع: ")+j.optional("rawAmount")+tr(" · currency was not stated. Pre-filled, not confirmed. Choose the account and check the amount."," · لم تُذكر العملة. معبأ مسبقاً وغير مؤكد. اختر الحساب وراجع المبلغ."))
            if(j.optBoolean("provisional",false))Caption(tr("Live draft · stop recording to confirm the full diary","مسودة مباشرة · أوقف التسجيل لتأكيد اليومية كاملة"))
            val warnings=(0 until issues.length()).map { issues.getString(it) }
            if(warnings.any { it in setOf("possible_self_correction","number_phrase_needs_review","multiple_amounts_require_review","repeated_amount_in_recording") })
                Caption(tr("Check the spoken amount before saving.","تأكد من المبلغ المسموع قبل الحفظ."))
            if(warnings.any { it in setOf("negation_or_future_intent","not_a_confirmed_payment","deposit_direction_review") })
                Caption(tr("Confirm only if the transaction took place.","أكّد المعاملة فقط إذا تمت بالفعل."))
            if(matches.isNotEmpty())TextButton(onClick={details=!details}){Text(if(details)tr("Fewer details","تفاصيل أقل")else tr("Review details","مراجعة التفاصيل"))}
            if(matches.isEmpty()||details||!categoryReady||needsCurrencyReview) {
                Choice(tr("Type","نوع المعاملة"),kind,listOf("EXPENSE" to tr("Expense","مصروف"),"INCOME" to tr("Income","دخل"),"REFUND" to tr("Refund","مبلغ مسترد"),"TRANSFER" to tr("Transfer between my accounts","تحويل بين حساباتي"))){kind=it;saveError=null}
                if(kind=="TRANSFER")Caption(tr("Direction is never guessed. Choose which account the money left and which it went to.","لا يُخمَّن الاتجاه. اختر الحساب الذي خرج منه المال والحساب الذي دخل إليه."))
                Choice(tr("Transaction currency","عملة المعاملة"),selectedCurrency,Currency.entries.map { it.name to it.name }) {
                    selectedCurrency=it
                    if(fromRow?.currency!=it)account=""
                    saveError=null
                }
                if(needsCurrencyReview) {
                    val heard=unsupportedCurrency?:originalCurrency
                    Caption(tr("Spoken currency: ","العملة المذكورة: ")+heard+". "+tr("Verify the actual currency and amount.","تحقق من العملة والمبلغ الفعليين."))
                    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(value=currencyReviewed,role=Role.Checkbox,onValueChange={currencyReviewed=it}),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(checked=currencyReviewed,onCheckedChange=null)
                        Text(tr("I checked the actual currency","راجعت العملة الفعلية"),modifier=Modifier.weight(1f))
                    }
                }
                Choice(if(kind=="TRANSFER")tr("From account","من حساب")else tr("Account","الحساب"),account,eligibleAccounts) { id->
                    account=id
                    if(selectedCurrency.isBlank())selectedCurrency=s.accounts.firstOrNull { it.id==id }?.currency.orEmpty()
                    saveError=null
                }
                if(fromRow==null)j.optional("suggestedAccount")?.let { suggestion->
                    Caption(tr("Suggested account: ","الحساب المقترح: ")+suggestion)
                }
                TextButton(enabled=canCreate,onClick={creation="account"},modifier=Modifier.testTag("draft-create-account")){
                    Text(tr("Create account","إنشاء حساب"))
                }
                if(kind=="TRANSFER") {
                    Choice(tr("To account","الحساب المستلِم"),toAccount,activeAccountOptions.filter { it.first!=account }) {
                        if(it!=toAccount)receivedText=""
                        toAccount=it;saveError=null
                    }
                    if(toRow==null)j.optional("suggestedDestination")?.let { suggestion->
                        Caption(tr("Suggested receiving account: ","الحساب المستلم المقترح: ")+suggestion)
                    }
                    TextButton(enabled=canCreate,onClick={creation="destination"},modifier=Modifier.testTag("draft-create-destination")){
                        Text(tr("Create receiving account","إنشاء حساب مستلم"))
                    }
                }
                if(kind=="TRANSFER"&&account.isNotBlank()&&account==toAccount)Caption(tr("Choose two different accounts.","اختر حسابين مختلفين."))
                Field((if(kind=="TRANSFER")tr("Amount sent","المبلغ المحوّل")else tr("Actual amount","المبلغ الفعلي"))+
                    selectedCurrency.takeIf { it.isNotBlank() }?.let { " · "+it }.orEmpty(),amount,{amount=it;saveError=null},numeric=true)
                DateField(tr("Payment date · YYYY-MM-DD","تاريخ المعاملة · سنة-شهر-يوم"),date,{date=it;saveError=null})
                if(needsDate&&at==null)Caption(tr("Choose the actual payment date before confirming.","اختر تاريخ المعاملة الفعلي قبل التأكيد."))
                if(kind=="TRANSFER"&&crossCurrency)Field(tr("Amount received · destination currency","المبلغ المستلم · بعملة الحساب الوجهة"),receivedText,{receivedText=it;saveError=null},numeric=true)
                if(kind=="TRANSFER"&&transferDuplicates.isNotEmpty())Caption(tr("A similar transfer already exists (same accounts and amount within 24 hours). This is a suggestion, not proof. Tick the box below only if this is a separate transfer.","يوجد تحويل مشابه (نفس الحسابين والمبلغ خلال ٢٤ ساعة). هذا اقتراح وليس دليلاً. حدد المربع أدناه فقط إذا كان تحويلاً مستقلاً."))
                if(kind=="TRANSFER"&&transferDuplicates.isNotEmpty())Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(value=separate,role=Role.Checkbox,onValueChange={separate=it}),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) { Checkbox(checked=separate,onCheckedChange=null);Text(tr("This was a separate transfer","هذا تحويل آخر مستقل"),modifier=Modifier.weight(1f)) }
                if(kind!="INCOME"&&kind!="TRANSFER"){
                    Choice(tr("Category","الفئة"),category,categoryOptions(s)){category=it;saveError=null}
                    if(!categoryReady)j.optional("suggestedCategory")?.let { suggestion->
                        Caption(tr("Suggested category: ","الفئة المقترحة: ")+suggestion)
                    }
                    TextButton(enabled=canCreate,onClick={creation="category"},modifier=Modifier.testTag("draft-create-category")){
                        Text(tr("Create category","إنشاء فئة"))
                    }
                }
            }
            if(matches.isNotEmpty()) {
                Text(tr("Possible match","مطابقة محتملة"),style=MaterialTheme.typography.titleSmall,modifier=Modifier.semantics { heading() })
                Caption(tr("Same account, currency and amount, within 24 hours. This is a suggestion, not proof.","نفس الحساب والعملة والمبلغ خلال ٢٤ ساعة. هذا اقتراح وليس دليلاً مؤكداً."))
                Choice(tr("Link an existing record","ربط بمعاملة موجودة"),existing,listOf("" to tr("Choose a record","اختر معاملة"))+matches.map { it.id to (it.occurredAt.atZone(s.homeZone()).toLocalDate().toString()+" · "+entryDisplayNote(it,arabic)) }){existing=it;separate=false}
                matches.firstOrNull { it.id==existing }?.let { entry->
                    Text(tr("Existing record","المعاملة الموجودة"),style=MaterialTheme.typography.titleSmall,modifier=Modifier.semantics { heading() })
                    Text(entryDisplayNote(entry,arabic))
                    Text(money(requireNotNull(value).minor,value.currency)+" · "+s.accounts.first { it.id==account }.name)
                    Caption(displayDateTime(entry.occurredAt,s.homeZone(),arabic))
                    Caption(tr("Only the source is linked. No money is added; you can undo the link in transaction details.","يُربط المصدر فقط دون إضافة مبلغ. يمكنك إلغاء الربط من تفاصيل المعاملة."))
                }
                Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(value=separate,role=Role.Checkbox,onValueChange={separate=it;if(it)existing=""}),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) { Checkbox(checked=separate,onCheckedChange=null);Text(tr("This was a separate payment","هذه معاملة أخرى مستقلة"),modifier=Modifier.weight(1f)) }
            }
            if(kind!="TRANSFER"&&source?.optional("sender")!=null)Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(value=approve,role=Role.Checkbox,onValueChange={approve=it}),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){Checkbox(checked=approve,onCheckedChange=null);Text(tr("Automatically recognize this exact bank template next time","التعرف التلقائي على نفس صيغة رسالة البنك لاحقاً"),modifier=Modifier.weight(1f))}
            Column(Modifier.bringIntoViewRequester(decision),verticalArrangement=Arrangement.spacedBy(6.dp)) {
              FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Button(colors=readableButtonColors(),enabled=!LocalBusy.current&&source!=null&&!j.optBoolean("provisional",false)&&value!=null&&type!=null&&at!=null&&categoryReady&&(!needsCurrencyReview||currencyReviewed)&&(type!=EntryKind.TRANSFER||(transferReady&&(transferDuplicates.isEmpty()||separate)))&&(type==EntryKind.TRANSFER||matches.isEmpty()||existing.isNotBlank()||separate),onClick={saveError=null;model.execute(reportFailure={!editorScope.isActive},onFailure={saveError=operationFailureMessage(it.message,arabic)}) {
                    require(LocalDate.parse(Digits.normalize(date))<=LocalDate.now(s.homeZone()))
                    if(type==EntryKind.TRANSFER) {
                        // false = candidate gone or already posted (maybe by an earlier attempt): never claim "not posted".
                        val posted=CaptureService(model.repo).confirmTransfer(row.id,account,toAccount,requireNotNull(value),receivedMoney,requireNotNull(at),separate,needsCurrencyReview&&currencyReviewed,row.payload)
                        if(!posted)saveError=if(arabic)"تمت معالجة هذه المعاملة بالفعل. تعرض القائمة الحالة الحالية."else "This entry was already handled. The list now shows the current state."
                    }else CaptureService(model.repo).confirm(row.id,account,category,requireNotNull(value),requireNotNull(type),requireNotNull(at),existing.ifBlank { null },separate,approve,needsCurrencyReview&&currencyReviewed,row.payload)
                }}){Text(if(type==EntryKind.TRANSFER)tr("Confirm transfer","تأكيد التحويل")else if(existing.isNotBlank())tr("Link without adding money","ربط دون تكرار المبلغ")else tr("Confirm actual entry","تأكيد المعاملة الفعلية"))}
                TextButton(colors=readableTextButtonColors(),enabled=!LocalBusy.current&&!j.optBoolean("provisional"),onClick={model.execute { CaptureService(model.repo).ignore(row.id,row.payload) }}){Text(tr("Ignore","تجاهل"))}
              }
              saveError?.let { Text(it,color=MaterialTheme.colorScheme.error) }
            }
        }
        when(creation) {
            "account"->DraftAccountDialog(model,row.id,row.payload,j.optional("suggestedAccount").orEmpty(),selectedCurrency,j.optional("method").orEmpty(),
                onCreated={id,cur->account=id;selectedCurrency=cur;saveError=null},close={creation=null})
            "destination"->DraftAccountDialog(model,row.id,row.payload,j.optional("suggestedDestination").orEmpty(),j.optional("receivedCurrency")?:selectedCurrency,"",
                onCreated={id,_->toAccount=id;receivedText="";saveError=null},close={creation=null})
            "category"->DraftCategoryDialog(model,row.id,row.payload,j.optional("suggestedCategory").orEmpty(),
                onCreated={id->category=id;saveError=null},close={creation=null})
        }
    } }
}
@Composable fun BillsPage(s:VaultState,model:VaultModel,onAdd:()->Unit,onSettle:(String)->Unit,onEdit:(String)->Unit={}) {
    LaunchedEffect(Unit){model.execute { PlanningService(model.repo).sync(Instant.now()) }}
    val now=Instant.now();val arabic=LocalArabic.current
    val zone=s.homeZone()
    val today=now.atZone(zone).toLocalDate()
    val suggestions by produceState(emptyList<RecurringSuggestion>(),s.entries,s.accounts,s.documents,today) {
        value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val schedules=s.docs("recurring").map { row->
                val plan=JSONObject(row.payload)
                Triple(CategoryResolver.normalize(plan.getString("name")),plan.getString("account"),plan.getString("category"))
            }.toSet()
            RecurringSuggestions.find(s.accounts.map { it.domain() },s.categoryRows(),s.entries,zone,today)
                .filter { Triple(CategoryResolver.normalize(it.merchant),it.accountId,it.categoryId) !in schedules }
        }
    }
    var proposedBy by rememberSaveable { mutableStateOf<String?>(null) }
    val funding=runCatching { PlanCodec.funding(s,now).associateBy { it.row.id } }
    val rows=s.docs("occurrence").sortedWith(compareBy<DocumentRow> { JSONObject(it.payload).getLong("dueAt") }.thenBy { it.id })
    val unpaid=rows.filter { PlanCodec.installment(it.id,JSONObject(it.payload)).remaining()>0 }
    var unpaidLimit by rememberSaveable { mutableStateOf(30) };var historyLimit by rememberSaveable { mutableStateOf(12) }
    val hasPaymentAccount=accountOptions(s).isNotEmpty()
    Button(modifier=Modifier.fillMaxWidth(),enabled=hasPaymentAccount,onClick=onAdd){Text(tr("New recurring expense","مصروف متكرر جديد"))}
    if(!hasPaymentAccount)Notice(tr("Add an account from Accounts before creating a recurring expense.","أضف حساباً من الحسابات قبل إنشاء مصروف متكرر."))
    if(funding.isFailure)Text(operationFailureMessage(funding.exceptionOrNull()?.message,arabic),color=MaterialTheme.colorScheme.error)
    if(suggestions.isNotEmpty()) {
        SectionLabel(tr("Suggested schedules","جداول مقترحة"))
        suggestions.take(5).forEach { suggestion->SurfaceCard {
            Text(suggestion.merchant,style=MaterialTheme.typography.titleMedium)
            Caption(money(suggestion.amount.minor,suggestion.amount.currency)+" · "+suggestion.next)
            if(suggestion.amountChanged)Caption(tr("The latest amount changed.","تغيّر المبلغ الأخير."))
            Caption(suggestion.evidence.joinToString(" · ") { it.occurredAt.atZone(zone).toLocalDate().toString() })
            TextButton(onClick={proposedBy=suggestion.evidence.last().id}) { Text(tr("Review schedule","مراجعة الجدول")) }
        } }
    }
    suggestions.firstOrNull { it.evidence.last().id==proposedBy }?.let { proposal->
        RecurringEditor(s,model,suggestion=proposal){proposedBy=null}
    }
    SectionLabel(tr("Unpaid obligations","التزامات غير مسددة"))
    if(unpaid.isEmpty())Notice(if(s.docs("recurring").isEmpty())tr("No recurring expenses yet. Create a schedule to see upcoming obligations.","لا توجد مصروفات متكررة بعد. أنشئ جدولاً لعرض الالتزامات القادمة.")else tr("No unpaid obligations. Your schedules and actual payment history are below.","لا توجد التزامات غير مسددة. الجداول وتاريخ السداد الفعلي بالأسفل."))
    unpaid.take(unpaidLimit).forEach { row ->val j=JSONObject(row.payload);val o=PlanCodec.installment(row.id,j);val account=j.getString("account");val currency=Currency.valueOf(j.getString("currency"));val short=funding.getOrNull()?.get(row.id)?.shortfallMinor
        val rule=s.docs("recurring").firstOrNull { it.id==j.getString("rule") }?.let { JSONObject(it.payload) }
        val zone=rule?.getString("zone")?.let(ZoneId::of)?:s.homeZone()
        val overdue=now>o.dueAt;val partial=o.allocations.isNotEmpty();val today=LocalDate.parse(j.getString("localDate"))==LocalDate.now(zone)
        SurfaceCard {
            Text(j.getString("name"),fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
            Text(tr("Remaining: ","المتبقي: ")+money(o.remaining(),currency),color=if(overdue||partial)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            Caption(j.getString("localDate")+" · "+(s.accounts.firstOrNull { it.id==account }?.name?:account))
            Text(when {partial&&overdue->tr("Partially paid · overdue","سداد جزئي · متأخر");partial->tr("Partially paid","سداد جزئي");overdue->tr("Overdue · unpaid","متأخر · غير مسدد");today->tr("Due today · unpaid","مستحق اليوم · غير مسدد");else->tr("Upcoming · unpaid","قادم · غير مسدد")},color=if(overdue||partial)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            if(j.getJSONArray("allocations").length()==0)Caption(if(j.has("preparedAt"))tr("Prepared expected record · unconfirmed","قيد متوقع مُجهز · غير مؤكد")else tr("Expected obligation · no confirmed payment","التزام متوقع · لا يوجد سداد مؤكد"))
            if(short!=null&&short>0)Caption(tr("Funding shortfall after earlier commitments: ","العجز بعد الالتزامات السابقة: ")+money(short,currency))
            Button(onClick={onSettle(row.id)}){Text(tr("Record actual payment","تسجيل السداد الفعلي"))}
        }
    }
    if(unpaid.size>unpaidLimit)TextButton(onClick={unpaidLimit+=30}){Text(tr("Show more unpaid obligations","عرض المزيد من الالتزامات غير المسددة"))}
    SectionLabel(tr("Schedules","الجداول"))
    Notice(tr("Schedules show expected obligations. Optional automatic preparation keeps records unconfirmed. Confirm actual payments or match bank evidence. This app does not transfer money.","تعرض الجداول الالتزامات المتوقعة. التجهيز التلقائي اختياري وتبقى قيوده غير مؤكدة. أكّد السداد الفعلي أو طابق دليل البنك. التطبيق لا يحوّل أموالاً."))
    s.docs("recurring").forEach { row->val j=JSONObject(row.payload);SurfaceCard {
        Text(j.getString("name"))
        SettingToggle(tr("Prepare future occurrences","تجهيز الاستحقاقات القادمة"),tr("Pausing stops new occurrences. Existing dues and payment history remain.","الإيقاف المؤقت يمنع الاستحقاقات الجديدة. تبقى الاستحقاقات الحالية وتاريخ السداد."),j.optBoolean("active",true)){active->model.execute {
            model.repo.db.withTransaction {
                val current=requireNotNull(model.repo.dao.document(row.id));require(current.kind=="recurring")
                model.repo.dao.document(current.copy(payload=JSONObject(current.payload).put("active",active).toString(),updatedAt=System.currentTimeMillis()))
            }
            model.repo.recheckFunding()
        }}
        TextButton(onClick={onEdit(row.id)}){Text(tr("Edit schedule","تعديل الجدول"))}
    } }
    var correction by remember { mutableStateOf<Pair<String,String>?>(null) }
    correction?.let { (occurrence,payment)->key(occurrence,payment) {
        val scope=rememberCoroutineScope();val currentArabic by rememberUpdatedState(arabic)
        var reason by rememberSaveable { mutableStateOf("") };var error by rememberSaveable { mutableStateOf<String?>(null) }
        val dismiss={scope.cancel();correction=null}
        Editor(tr("Correct actual payment","تصحيح السداد الفعلي"),dismiss,{error=null;model.clearMessage();model.execute(reportFailure={!scope.isActive},onSuccess=dismiss,onFailure={error=operationFailureMessage(it.message,currentArabic)}) {
            require(reason.isNotBlank()&&reason.length<=500){"Enter a correction reason, up to 500 characters."}
            PlanningService(model.repo).voidPayment(occurrence,payment,reason)
        }},error=error,scrollTitle=androidx.compose.ui.platform.LocalConfiguration.current.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
            Field(tr("Correction reason","سبب التصحيح"),reason,{reason=it;error=null})
            Caption(tr("The allocation is reversed and the installment reopens. A matched bank payment stays in the ledger. Original details remain visible.","يُعكس التخصيص ويُفتح القسط مجدداً. تظل المعاملة البنكية المطابقة في السجل وتظل التفاصيل الأصلية ظاهرة."))
        }
    } }
    val history=rows.flatMap { row->JSONObject(row.payload).getJSONArray("allocations").objects().map { row to it } }.sortedByDescending { runCatching { it.second.getLong("paidAt") }.getOrNull() }
    if(history.isNotEmpty())SectionLabel(tr("Actual payment history","تاريخ السداد الفعلي"))
    history.take(historyLimit).forEach { (row,p)->val j=JSONObject(row.payload);val currency=Currency.valueOf(j.getString("currency"));SurfaceCard {
        Text(j.getString("name")+" · "+tr("Payment history","تاريخ السداد"))
        Caption(runCatching { p.getLong("paidAt") }.getOrNull()?.let { displayDateTime(Instant.ofEpochMilli(it),s.homeZone(),arabic) }?:tr("Payment date unavailable","تاريخ السداد غير متاح"))
        Caption(tr("Principal ","الأصل ")+money(p.getLong("principal"),currency)+" · "+tr("Interest ","الفائدة ")+money(p.getLong("interest"),currency)+" · "+tr("Fees ","الرسوم ")+money(p.getLong("fees"),currency))
        val total=runCatching { Math.addExact(Math.addExact(p.getLong("principal"),p.getLong("interest")),p.getLong("fees")) }
        Caption(total.getOrNull()?.let { tr("Total cash paid: ","إجمالي النقد المسدد: ")+money(it,currency) }?:operationFailureMessage(total.exceptionOrNull()?.message,arabic))
        if(!p.optBoolean("voided",false))TextButton(onClick={correction=row.id to p.getString("id")}){Text(tr("Correct this payment","تصحيح هذا السداد"))}
        else {Caption(tr("Reversed · audit retained","معكوس · محفوظ للمراجعة"));Caption(p.optString("voidReason"))}
    } }
    if(history.size>historyLimit)TextButton(onClick={historyLimit+=12}){Text(tr("Show more payment history","عرض المزيد من تاريخ السداد"))}
}
internal fun recurringPreview(r:Recurrence,today:LocalDate):List<Occurrence> {
    val start=maxOf(r.anchor,today);val count=3L*r.every+1
    val end=when(r.unit){RepeatUnit.DAYS->start.plusDays(count);RepeatUnit.WEEKS,RepeatUnit.SELECTED_WEEKDAYS->start.plusWeeks(count);RepeatUnit.YEARS->start.plusYears(count);else->start.plusMonths(count)}
    return r.between(start,end).take(3)
}
@Composable fun RecurringEditor(s:VaultState,model:VaultModel,id:String?=null,suggestion:RecurringSuggestion?=null,close:()->Unit) {
    val editorScope=rememberCoroutineScope()
    val closeEditor={editorScope.cancel();close()}
    val original=remember(id){s.docs("recurring").firstOrNull { it.id==id }?.let { JSONObject(it.payload) }}
    val saved=remember(id){original?.let { PlanCodec.recurrence(requireNotNull(id),it) }}
    val zone=saved?.zone?:s.homeZone()
    var saveError by rememberSaveable { mutableStateOf<String?>(null) };val arabic by rememberUpdatedState(LocalArabic.current)
    val weekdayLocale=if(LocalArabic.current)Locale("ar")else Locale.ENGLISH
    var name by rememberSaveable { mutableStateOf(original?.getString("name")?:suggestion?.merchant.orEmpty()) }
    var account by rememberSaveable { mutableStateOf(original?.getString("account")?:suggestion?.accountId?:accountOptions(s).firstOrNull()?.first.orEmpty()) }
    var category by rememberSaveable { mutableStateOf(original?.getString("category")?:suggestion?.categoryId?:"housing") }
    var amount by rememberSaveable { mutableStateOf(original?.getLong("minor")?.let { BigDecimal.valueOf(it,2).toPlainString() }?:suggestion?.amount?.decimal()?.toPlainString().orEmpty()) }
    var every by rememberSaveable { mutableStateOf(saved?.every?.toString()?:"1") };var unit by rememberSaveable { mutableStateOf(saved?.unit?.name?:suggestion?.unit?.name?:"MONTHS") };var date by rememberSaveable { mutableStateOf(saved?.anchor?.toString()?:suggestion?.next?.toString()?:LocalDate.now(zone).toString()) };var time by rememberSaveable { mutableStateOf(saved?.time?.toString()?:"09:00") };var lead by rememberSaveable { mutableStateOf(original?.getInt("lead")?.toString()?:"7") };var nth by rememberSaveable { mutableStateOf(saved?.nth?.toString()?:"-1") };var weekday by rememberSaveable { mutableStateOf(saved?.weekday?.value?.toString()?:"5") };var loan by rememberSaveable { mutableStateOf(original?.optional("loanAccount")?:"") }
    var end by rememberSaveable { mutableStateOf(saved?.end?.toString()?:"") };var maxCount by rememberSaveable { mutableStateOf(saved?.maxCount?.toString()?:"") };var weekdays by rememberSaveable { mutableStateOf(saved?.weekdays?.map { it.value }?.sorted()?:listOf(5)) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    val ruleKey=rememberSaveable { id?:UUID.randomUUID().toString() }
    var automatic by rememberSaveable { mutableStateOf(original?.let { it.optBoolean("auto",false)&&it.opt("autoConsent")==true }?:false) }
    fun recurrence():Recurrence {
        val interval=Digits.normalize(every).toIntOrNull();require(interval!=null&&interval in 1..365) { "Enter a repeat interval from 1 to 365." }
        val firstDate=try { LocalDate.parse(Digits.normalize(date)) }catch(_:java.time.format.DateTimeParseException){throw IllegalArgumentException("Enter a valid date in YYYY-MM-DD format.")}
        val at=try { LocalTime.parse(Digits.normalize(time)) }catch(_:java.time.format.DateTimeParseException){throw IllegalArgumentException("Enter a valid time in HH:mm format.")}
        val last=if(end.isBlank())null else try { LocalDate.parse(Digits.normalize(end)) }catch(_:java.time.format.DateTimeParseException){throw IllegalArgumentException("Enter a valid date in YYYY-MM-DD format.")}
        require(last==null||last>=firstDate){"End date must be on or after the first date."}
        val count=if(maxCount.isBlank())null else Digits.normalize(maxCount).toIntOrNull().also { require(it!=null&&it>0){"Enter a whole occurrence count greater than zero."} }
        require(unit!="SELECTED_WEEKDAYS"||weekdays.isNotEmpty()){"Choose at least one weekday."}
        return Recurrence(ruleKey,firstDate,at,zone,interval,RepeatUnit.valueOf(unit),DayOfWeek.of(weekday.toInt()),nth.toInt(),last,count,weekdays.map { DayOfWeek.of(it) }.toSet())
    }
    val preview=runCatching { recurringPreview(recurrence(),LocalDate.now(zone)) }
    val currency=s.accounts.firstOrNull { it.id==account }?.currency
    Editor(if(id==null)tr("Recurring expense","مصروف متكرر")else tr("Edit recurring expense","تعديل المصروف المتكرر"),closeEditor,{saveError=null;model.clearMessage();model.execute(reportFailure={!editorScope.isActive},onSuccess=closeEditor,onFailure={saveError=operationFailureMessage(it.message,arabic)}) {
        require(name.isNotBlank()) { "Enter a recurring expense name." }
        val a=s.accounts.firstOrNull { it.id==account&&!it.archived };require(a!=null){"Choose an account"}
        val money=Money.parse(amount,Currency.valueOf(a.currency));require(money.minor>0) { "Enter an amount greater than zero." }
        val r=recurrence()
        val reminder=Digits.normalize(lead).toIntOrNull();require(reminder!=null&&reminder in 0..90) { "Enter reminder days from 0 to 90." }
        PlanningService(model.repo).create(name,account,category,money.minor,r,reminder,auto=automatic,loanAccount=loan.ifBlank { null })
    }},error=saveError,scrollTitle=androidx.compose.ui.platform.LocalConfiguration.current.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
        if(id!=null)Caption(tr("Changes apply to future unpaid occurrences. Past, partial, prepared and paid records remain. Paused schedules stay paused.","تطبق التغييرات على الاستحقاقات القادمة غير المسددة. تبقى القيود السابقة والجزئية والمجهزة والمسددة. يظل الجدول المتوقف مؤقتاً متوقفاً."))
        Field(tr("Name","الاسم"),name,{name=it;saveError=null})
        Choice(tr("Source account","حساب الخصم"),account,accountOptions(s)){selected->
            account=selected
            val debt=s.accounts.firstOrNull { it.id==loan }
            if(debt==null||debt.archived||debt.type!="LIABILITY"||debt.id==selected||debt.currency!=s.accounts.firstOrNull { it.id==selected }?.currency)loan=""
            saveError=null
        }
        Choice(tr("Category","الفئة"),category,categoryOptions(s)){category=it;saveError=null}
        Field(tr("Amount · ","المبلغ · ")+(currency?:tr("Choose an account","اختر حساباً")),amount,{amount=it;saveError=null},numeric=true)
        Caption(if(loan.isNotBlank())tr("Principal reduces debt: ","الأصل يقلل الدين: ")+(s.accounts.firstOrNull { it.id==loan }?.name?:loan)else tr("Principal recorded as expense: ","تسجيل الأصل كمصروف: ")+(s.categoryRows().firstOrNull { it.id==category }?.let { categoryName(it,LocalArabic.current) }?:category))
        Choice(tr("Period","الفترة"),unit,listOf("DAYS" to tr("Days","أيام"),"WEEKS" to tr("Weeks","أسابيع"),"MONTHS" to tr("Months","أشهر"),"YEARS" to tr("Years","سنوات"),"MONTH_WEEKDAY" to tr("Weekday each month","يوم محدد كل شهر"),"SELECTED_WEEKDAYS" to tr("Selected weekdays","أيام أسبوع محددة"),"MONTH_LAST_DAY" to tr("Last day of month","آخر يوم في الشهر"))){unit=it;saveError=null}
        DateField(tr("First date · YYYY-MM-DD","أول تاريخ · سنة-شهر-يوم"),date,{date=it;saveError=null})
        SectionLabel(tr("Next dates","التواريخ القادمة"))
        Caption(time+" · "+timeZoneLabel(zone,LocalArabic.current))
        if(preview.isSuccess) {
            if(preview.getOrThrow().isEmpty())Caption(tr("No dates remain within these limits.","لا توجد تواريخ متبقية ضمن هذه الحدود."))
            preview.getOrThrow().forEach { Caption(it.date.toString()) }
        }else Caption(operationFailureMessage(preview.exceptionOrNull()?.message,LocalArabic.current))
        val expandedState=if(advanced)tr("Expanded","موسع")else tr("Collapsed","مطوي")
        TextButton(modifier=Modifier.heightIn(min=48.dp).semantics { stateDescription=expandedState },onClick={advanced=!advanced}){Text(tr("Advanced schedule","خيارات الجدول المتقدمة"))}
        if(advanced) {
            Field(tr("Every","كل"),every,{every=it;saveError=null},numeric=true)
            Field(tr("Time · HH:mm · ","الوقت · ساعة:دقيقة · ")+timeZoneLabel(zone,LocalArabic.current),time,{time=it;saveError=null})
            Field(tr("Warn before · days","التنبيه قبل · أيام"),lead,{lead=it;saveError=null},numeric=true)
            DateField(tr("End date · optional","تاريخ الانتهاء · اختياري"),end,{end=it;saveError=null})
            Field(tr("Maximum occurrences · optional","أقصى عدد للاستحقاقات · اختياري"),maxCount,{maxCount=it;saveError=null},numeric=true)
            Choice(tr("Principal reduces debt · optional","الأصل يقلل ديناً · اختياري"),loan,listOf("" to tr("Record as expense","تسجيل كمصروف"))+s.userAccounts().filter { !it.archived&&it.type=="LIABILITY"&&it.id!=account&&it.currency==currency }.map { it.id to it.name }){loan=it;saveError=null}
        }
        if(unit=="MONTH_WEEKDAY") {
            Choice(tr("Occurrence","ترتيب اليوم"),nth,listOf("1" to "1","2" to "2","3" to "3","4" to "4","-1" to tr("Last","الأخير"))){nth=it;saveError=null}
            Choice(tr("Weekday","اليوم"),weekday,(1..7).map { it.toString() to DayOfWeek.of(it).getDisplayName(TextStyle.FULL,weekdayLocale) }){weekday=it;saveError=null}
        }
        if(unit=="SELECTED_WEEKDAYS")DayOfWeek.entries.forEach { day->
            SettingToggle(day.getDisplayName(TextStyle.FULL,weekdayLocale),checked=day.value in weekdays){checked->weekdays=if(checked)(weekdays+day.value).sorted()else weekdays-day.value;saveError=null}
        }
        SettingToggle(tr("Automatically prepare expected records","تجهيز القيود المتوقعة تلقائياً"),tr("At the due time, prepare an unconfirmed record only when this account covers this and earlier unpaid obligations. Confirm actual payment or match bank evidence. No money is transferred.","عند الاستحقاق يُجهز قيد غير مؤكد فقط إذا كفى هذا الحساب لهذا الالتزام وما سبقه من التزامات غير مسددة. أكّد السداد الفعلي أو طابق دليل البنك. لا تُحوّل أموال."),automatic){automatic=it;saveError=null}
    }
}
@Composable fun SettleEditor(s:VaultState,model:VaultModel,id:String,close:()->Unit) {
    val editorScope=rememberCoroutineScope();val closeEditor={editorScope.cancel();close()}
    var saveError by rememberSaveable { mutableStateOf<String?>(null) };val arabic by rememberUpdatedState(LocalArabic.current)
    val row=s.documents.firstOrNull { it.id==id }?:return;val j=JSONObject(row.payload);val o=PlanCodec.installment(id,j);val currency=Currency.valueOf(j.getString("currency"));val paymentId=rememberSaveable { UUID.randomUUID().toString() }
    var principal by rememberSaveable { mutableStateOf(BigDecimal.valueOf(o.remaining(),2).toPlainString()) };var interest by rememberSaveable { mutableStateOf("0") };var fees by rememberSaveable { mutableStateOf("0") };var date by rememberSaveable { mutableStateOf(LocalDate.now(s.homeZone()).toString()) }
    val total=runCatching { Allocation(paymentId,Money.parse(principal,currency).minor,Money.parse(interest,currency).minor,Money.parse(fees,currency).minor).total() }.getOrNull()
    val at=runCatching { LocalDate.parse(Digits.normalize(date)).atTime(12,0).atZone(s.homeZone()).toInstant().let { minOf(it,Instant.now()) } }.getOrNull()
    val matches=if(total!=null&&at!=null)RecordMatcher.possible(s.entries,j.getString("account"),Money(total,currency),EntryKind.EXPENSE,at)else emptyList()
    var existing by rememberSaveable(principal,interest,fees,date) { mutableStateOf("") };var separate by rememberSaveable(principal,interest,fees,date) { mutableStateOf(false) }
    Editor(tr("Actual payment","السداد الفعلي"),closeEditor,{saveError=null;model.clearMessage();model.execute(reportFailure={!editorScope.isActive},onSuccess=closeEditor,onFailure={saveError=operationFailureMessage(it.message,arabic)}) {
        val day=try { LocalDate.parse(Digits.normalize(date)) }catch(_:java.time.format.DateTimeParseException){throw IllegalArgumentException("Enter a valid date in YYYY-MM-DD format.")}
        require(day<=LocalDate.now(s.homeZone())){"Choose today or an earlier date."}
        val p=Money.parse(principal,currency).minor;val i=Money.parse(interest,currency).minor;val f=Money.parse(fees,currency).minor
        require(p>=0&&i>=0&&f>=0){"Use non-negative principal, interest and fees."}
        require(Math.addExact(Math.addExact(p,i),f)>0){"Enter a total payment greater than zero."}
        require(p<=o.remaining()){"Principal cannot exceed the remaining installment."}
        PlanningService(model.repo).settle(id,paymentId,p,i,f,requireNotNull(at),existing.ifBlank { null },separate)
    }},error=saveError,scrollTitle=androidx.compose.ui.platform.LocalConfiguration.current.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
        Text(j.getString("name"));Caption(tr("Principal remaining: ","أصل القسط المتبقي: ")+money(o.remaining(),currency))
        Caption(j.optional("loanAccount")?.let { loan->tr("Principal reduces debt: ","الأصل يقلل الدين: ")+(s.accounts.firstOrNull { it.id==loan }?.name?:loan) }?: (tr("Principal recorded as expense: ","تسجيل الأصل كمصروف: ")+(s.categoryRows().firstOrNull { it.id==j.getString("category") }?.let { categoryName(it,LocalArabic.current) }?:j.getString("category"))))
        Field(tr("Actual installment paid","المبلغ المسدد من القسط")+" · $currency",principal,{principal=it;saveError=null},numeric=true);Field(tr("Actual interest","الفائدة الفعلية")+" · $currency",interest,{interest=it;saveError=null},numeric=true);Field(tr("Actual fees","الرسوم الفعلية")+" · $currency",fees,{fees=it;saveError=null},numeric=true);DateField(tr("Payment date","تاريخ السداد"),date,{date=it;saveError=null})
        if(total!=null)Text(tr("Total cash paid: ","إجمالي النقد المسدد: ")+money(total,currency))
        if(matches.isNotEmpty()) {
            Notice(tr("A payment with this total already exists. Matching preserves the bank debit and assigns principal and fees correctly.","توجد معاملة بنفس الإجمالي. المطابقة تحافظ على خصم البنك وتوزع الأصل والرسوم بشكل صحيح."))
            Choice(tr("Match a bank expense","مطابقة مصروف بنكي"),existing,listOf("" to tr("Choose a record","اختر معاملة"))+matches.filter { it.kind==EntryKind.EXPENSE }.map { it.id to (it.occurredAt.atZone(s.homeZone()).toLocalDate().toString()+" · "+entryDisplayNote(it,LocalArabic.current)) }){existing=it;separate=false;saveError=null}
            SettingToggle(tr("This was a separate payment","هذه معاملة أخرى مستقلة"),checked=separate){separate=it;if(it)existing="";saveError=null}
        }
        Caption(tr("Interest and fees do not reduce the remaining installment. Partial payment stays open.","الفوائد والرسوم لا تقلل المتبقي من القسط. السداد الجزئي يظل مفتوحاً."))
    }
}
@Composable fun PlansPage(s:VaultState,model:VaultModel,kind:String,onAdd:()->Unit,onEdit:(String)->Unit,onEntry:(String)->Unit) {
    Button(modifier=Modifier.fillMaxWidth(),onClick=onAdd){Text(if(kind=="budgets")tr("New budget","ميزانية جديدة")else tr("New savings goal","هدف ادخار جديد"))}
    val month=YearMonth.now(s.homeZone())
    var details by rememberSaveable { mutableStateOf<String?>(null) }
    details?.let { BudgetDetails(s,it,onEntry){details=null} }
    var showArchived by rememberSaveable(kind) { mutableStateOf(false) }
    val plans=s.docs(kind)
    if(plans.isEmpty()) EmptyPanel(if(kind=="budgets")R.drawable.lc_wallet else R.drawable.lc_piggy_bank,
        if(kind=="budgets")tr("Set a monthly limit for a category or account.","حدّد سقفاً شهرياً لفئة أو حساب.")
        else tr("Set a target and allocate money you’ve saved.","حدّد هدفاً وخصّص له من مدخراتك."))
    if(plans.any { JSONObject(it.payload).optBoolean("archived",false) }) {
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(value=showArchived,role=Role.Checkbox,onValueChange={showArchived=it}),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) { Checkbox(showArchived,onCheckedChange=null);Text(tr("Show archived plans","عرض الخطط المؤرشفة"),modifier=Modifier.weight(1f)) }
    }
    plans.filter { showArchived||!JSONObject(it.payload).optBoolean("archived",false) }.forEach { row->
        val j=JSONObject(row.payload);val currency=Currency.valueOf(j.getString("currency"));val account=j.optional("account");val category=j.optional("category")
        val calculation=if(kind=="budgets")runCatching { BudgetPlans.periods(s,row,month).lastOrNull() }else null
        val period=calculation?.getOrNull()
        val allowance=period?.available?:j.getLong("target")
        val current=if(kind=="goals")j.optLong("allocated")else period?.spent?:0L
        val reviewFunding=if(kind=="goals"&&account!=null) {
            val reserved=s.docs("goals").map { JSONObject(it.payload) }.filter { it.optional("account")==account&&!it.optBoolean("archived",false) }.sumOf { BigInteger.valueOf(it.optLong("allocated",0)) }
            BigInteger.valueOf(s.balance(account))<reserved
        }else false
        val historyLabel=tr("Budget history & graph","تاريخ الميزانية والرسم")+": "+j.getString("name")
        val editLabel=tr("Edit plan","تعديل الخطة")+": "+j.getString("name")
        val archiveAction=if(j.optBoolean("archived",false))tr("Restore plan","استعادة الخطة")else tr("Archive plan","أرشفة الخطة")
        SurfaceCard {
            Text(j.getString("name"),style=MaterialTheme.typography.titleMedium);if(j.optBoolean("archived",false))Caption(tr("Archived · history retained","مؤرشفة · التاريخ محفوظ"))
            if(kind=="budgets")Caption(tr("Period: ","الفترة: ")+"\u2066$month\u2069")
            if(calculation?.isFailure==true)Notice(tr("Budget history is unavailable. Open history to retry.","تاريخ الميزانية غير متاح. افتح التاريخ لإعادة المحاولة."))else {
                if(kind=="goals") {
                    Text(tr("Target: ","الهدف: ")+money(allowance,currency))
                    Text(tr("Allocated existing savings: ","مدخرات مخصصة: ")+money(current,currency))
                    Text(tr("Remaining to allocate: ","المتبقي للتخصيص: ")+money(Math.subtractExact(allowance,current),currency))
                    if(!j.optBoolean("archived",false))Caption(when {
                        account==null||reviewFunding->tr("Review funding","راجع التمويل")
                        current<allowance->tr("Partial","جزئي")
                        else->tr("Completed","مكتمل")
                    })
                }else Text(tr("Spent: ","الإنفاق: ")+money(current,currency))
            if(kind=="budgets"&&period?.complete==true) {
                val remaining=allowance.toBigInteger()-current.toBigInteger()
                Text(if(remaining.signum()<0)tr("Over budget by ","تجاوز الميزانية بـ ")+money(remaining.negate(),currency)else tr("Remaining: ","المتبقي: ")+money(remaining,currency),color=if(remaining.signum()<0)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            }
            if(kind=="goals"||period?.complete==true) LinearProgressIndicator(
                progress={ (if(allowance>0)current.toDouble()/allowance else 0.0).coerceIn(0.0,1.0).toFloat() },
                color=if(kind=="budgets"&&current>allowance)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier=Modifier.fillMaxWidth().height(7.dp))
            }
            account?.let { id->Caption(s.accounts.firstOrNull { it.id==id }?.name?:tr("Account unavailable","الحساب غير متاح")) }
            if(kind=="goals") {
                Caption(tr("Allocation labels existing savings; it does not create money.","التخصيص يصف مدخرات موجودة ولا يخلق أموالاً."))
                if(reviewFunding)Text(tr("Savings have fallen below your allocations. Review funding.","انخفضت المدخرات عن المخصصات. راجع التمويل."),color=MaterialTheme.colorScheme.error)
            }else {
                Caption(tr("Monthly target: ","الهدف الشهري: ")+money(period?.target?:j.getLong("target"),currency)+" · "+tr("Carried: ","المرحل: ")+money(period?.carried?:0,currency))
                Caption(month.toString()+" · "+(category?.let { id->s.categoryRows().firstOrNull { it.id==id }?.let { categoryName(it,LocalArabic.current) } }?:tr("All categories","كل الفئات")))
                if(period?.complete==false)Notice(tr("Incomplete: a historical conversion is missing.","غير مكتمل: تحويل تاريخي غير متاح."))
            }
            if(kind=="budgets")TextButton(onClick={details=row.id},modifier=Modifier.testTag("budget-details:${row.id}").semantics { contentDescription=historyLabel }){Text(tr("Budget history & graph","تاريخ الميزانية والرسم"))}
            FlowRow { TextButton(modifier=if(kind=="budgets")Modifier.semantics { contentDescription=editLabel }else Modifier,onClick={onEdit(row.id)}){Text(tr("Edit plan","تعديل الخطة"))};TextButton(modifier=if(kind=="budgets")Modifier.semantics { contentDescription=archiveAction+": "+j.getString("name") }else Modifier,onClick={model.execute { SavingsPlans(model.repo).archive(row.id,!j.optBoolean("archived",false)) }}){Text(archiveAction)} }
        }
    }
}
@Composable fun PlanEditor(s:VaultState,model:VaultModel,kind:String,id:String?,close:()->Unit) {
    val editorScope=rememberCoroutineScope()
    val closeEditor={editorScope.cancel();close()}
    var saveError by rememberSaveable { mutableStateOf<String?>(null) };val arabic by rememberUpdatedState(LocalArabic.current)
    val original=s.documents.firstOrNull { it.id==id&&it.kind==kind }?.let { JSONObject(it.payload) }
    var name by rememberSaveable { mutableStateOf(original?.getString("name")?:"") };var target by rememberSaveable { mutableStateOf(original?.getLong("target")?.let { BigDecimal.valueOf(it,2).toPlainString() }?:"") };var allocated by rememberSaveable { mutableStateOf(BigDecimal.valueOf(original?.optLong("allocated",0)?:0,2).toPlainString()) }
    val savingsAccounts=remember(s.accounts) { s.accounts.filter { it.type=="ASSET"&&Ledger.isFundingAccount(it.domain()) } }
    var account by rememberSaveable { mutableStateOf(original?.optional("account")?:if(kind=="goals")savingsAccounts.firstOrNull()?.id?:""else"") }
    var category by rememberSaveable { mutableStateOf(original?.optional("category")?:"") };var cur by rememberSaveable { mutableStateOf(original?.getString("currency")?:s.setting("currency","EGP")) }
    val currency=if(kind=="goals")s.accounts.firstOrNull { it.id==account }?.let { Currency.valueOf(it.currency) }?:Currency.valueOf(cur)else Currency.valueOf(cur)
    var rollover by rememberSaveable { mutableStateOf(original?.optJSONArray("rules")?.let { a->if(a.length()>0)a.getJSONObject(a.length()-1).getString("rollover")else "RESET" }?:"RESET") }
    var effective by rememberSaveable { mutableStateOf(YearMonth.now(s.homeZone()).toString()) }
    val planKey=rememberSaveable { id?:UUID.randomUUID().toString() }
    Editor(if(kind=="budgets")tr("Monthly budget","ميزانية شهرية")else tr("Savings goal","هدف ادخار"),closeEditor,{saveError=null;model.clearMessage();model.execute(reportFailure={!editorScope.isActive},onSuccess=closeEditor,onFailure={saveError=operationFailureMessage(it.message,arabic)}) {
        val money=Money.parse(target,currency)
        if(kind=="budgets")SavingsPlans(model.repo).budget(planKey,name,money,account.ifBlank { null },category.ifBlank { null },BudgetRollover.valueOf(rollover),YearMonth.parse(effective))else SavingsPlans(model.repo).goal(planKey,name,money,Money.parse(allocated,currency).minor,account)
    }},error=saveError) {
        Field(tr("Name","الاسم"),name,{name=it;saveError=null})
        if(kind=="budgets") { if(original==null){Choice(tr("Currency","العملة"),cur,Currency.entries.map { it.name to it.name }){cur=it;saveError=null};Choice(tr("Account scope","نطاق الحساب"),account,listOf("" to tr("All accounts","كل الحسابات"))+accountOptions(s)){account=it;saveError=null};Choice(tr("Category scope","نطاق الفئة"),category,listOf("" to tr("All categories","كل الفئات"))+categoryOptions(s)){category=it;saveError=null};}else{Caption(tr("Fixed currency and scope: ","العملة والنطاق الثابتان: ")+cur+" · "+(s.accounts.firstOrNull { it.id==account }?.name?:tr("All accounts","كل الحسابات"))+" · "+(s.categoryRows().firstOrNull { it.id==category }?.let { categoryName(it,LocalArabic.current) }?:tr("All categories","كل الفئات")))};Choice(tr("Rollover","الترحيل"),rollover,listOf("RESET" to tr("Reset monthly","تجديد شهري"),"UNUSED" to tr("Carry unused funds","ترحيل المتبقي فقط"))){rollover=it;saveError=null};Choice(tr("Apply target from","تطبيق الهدف من"),effective,(0L..1L).map { YearMonth.now(s.homeZone()).plusMonths(it).toString().let { m->m to m } }){effective=it;saveError=null};Caption(tr("Unused funds may carry forward; overspending does not become next month’s debt. Currency and scope stay fixed. Earlier months keep their dated targets.","يمكن ترحيل المتبقي؛ التجاوز لا يصبح ديناً للشهر التالي. العملة والنطاق ثابتان. تحتفظ الأشهر السابقة بأهدافها المؤرخة.")) }
        else Choice(tr("Savings account","حساب الادخار"),account,savingsAccounts.map { it.id to (it.name+" · "+it.currency) }){account=it;saveError=null}
        Field(tr("Target","الهدف")+" · $currency",target,{target=it;saveError=null},numeric=true)
        if(kind=="goals")Field(tr("Allocated savings","مدخرات مخصصة")+" · $currency",allocated,{allocated=it;saveError=null},numeric=true)
    }
}

@Composable fun ReconcileEditor(s:VaultState,model:VaultModel,close:()->Unit) {
    val editorScope=rememberCoroutineScope()
    val closeEditor={editorScope.cancel();close()}
    var account by rememberSaveable { mutableStateOf(accountOptions(s).firstOrNull()?.first?:"") };var actual by rememberSaveable { mutableStateOf("") };var reason by rememberSaveable { mutableStateOf("") }
    var saveError by rememberSaveable { mutableStateOf<String?>(null) };val arabic by rememberUpdatedState(LocalArabic.current)
    Editor(tr("Reconcile a statement","مطابقة كشف حساب"),closeEditor,{saveError=null;model.clearMessage();model.execute(reportFailure={!editorScope.isActive},onSuccess=closeEditor,onFailure={saveError=operationFailureMessage(it.message,arabic)}) { val a=s.accounts.first { it.id==account };model.repo.reconcile(account,Money.parse(actual,Currency.valueOf(a.currency)).minor,reason) }}) {
        saveError?.let { Text(it,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall) }
        Choice(tr("Account","الحساب"),account,accountOptions(s)){account=it;saveError=null};Caption(tr("Recorded balance: ","الرصيد المسجل: ")+money(s.balance(account),Currency.valueOf(s.accounts.firstOrNull { it.id==account }?.currency?:"EGP")));Field(tr("Actual signed balance · negative if owed","الرصيد الفعلي · سالب للدين"),actual,{actual=it;saveError=null},numeric=true,leftToRight=true);Field(tr("Statement reference / reason","مرجع الكشف / السبب"),reason,{reason=it;saveError=null});Caption(tr("A visible adjustment balances the difference. It does not create income or spending.","يُسجل فرق ظاهر للمطابقة ولا ينشئ دخلاً أو مصروفاً."))
    }
}
@Composable fun AuditPage(s:VaultState,model:VaultModel) {
    var selected by remember { mutableStateOf<JournalEntry?>(null) };var reason by rememberSaveable { mutableStateOf("") }
    Notice(tr("Edit transactions from their details. This history keeps originals and reversals.","عدّل المعاملة من تفاصيلها. يحتفظ السجل بالقيود الأصلية والعكسية."))
    var limit by rememberSaveable { mutableIntStateOf(40) }
    val reversed=remember(s.entries) { s.entries.mapNotNullTo(hashSetOf()) { it.reversesId } }
    val history=remember(s.entries) { s.entries.sortedByDescending { it.occurredAt } }
    if(history.isEmpty())EmptyPanel(R.drawable.lc_book_open,tr("No transactions yet.","لا توجد معاملات بعد."))
    history.take(limit).forEach { e->SurfaceCard { Text(auditPostingSummary(s,e,LocalArabic.current),style=MaterialTheme.typography.titleSmall);Text(entryDisplayNote(e,LocalArabic.current));Caption(displayDateTime(e.occurredAt,s.homeZone(),LocalArabic.current));if(e.kind!=EntryKind.REVERSAL&&e.id !in reversed)TextButton(onClick={reason="";selected=e}){Text(tr("Reverse record","عكس القيد"))}else Caption(tr("Audit history retained","تم الاحتفاظ بتاريخ المراجعة")) } }
    if(limit<history.size)OutlinedButton(onClick={limit+=40}){Text(tr("Show more","عرض المزيد"))}
    selected?.let { e->Editor(tr("Reverse this record?","عكس هذا القيد؟"),{selected=null},{model.execute(onSuccess={selected=null}) { model.repo.reverse(e.id,reason) }}){Text(auditPostingSummary(s,e,LocalArabic.current),style=MaterialTheme.typography.titleSmall);Text(entryDisplayNote(e,LocalArabic.current));Caption(displayDateTime(e.occurredAt,s.homeZone(),LocalArabic.current));Field(tr("Correction reason","سبب التصحيح"),reason,{reason=it})} }
}
