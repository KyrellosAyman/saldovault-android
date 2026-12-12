package com.saldovault.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.cancel
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.core.*
import org.json.JSONObject
import java.time.*
import java.util.UUID

@Composable internal fun AccountDetails(s:VaultState,model:VaultModel,id:String,close:()->Unit) {
    val a=s.accounts.firstOrNull { it.id==id }?:return
    val currency=Currency.valueOf(a.currency);val card=s.documents.firstOrNull { it.id=="card:$id" }?.let { JSONObject(it.payload) }
    val balance=s.wealthBalance(id);val debt=java.math.BigInteger.valueOf(balance).negate().max(java.math.BigInteger.ZERO)
    var rename by rememberSaveable(id) { mutableStateOf(false) }
    var name by rememberSaveable(id) { mutableStateOf(a.name) }
    var nameError by rememberSaveable(id) { mutableStateOf<String?>(null) };val renameScope=rememberCoroutineScope()
    var statementDay by rememberSaveable(id) { mutableStateOf(card?.getInt("statementDay")?.toString()?:"25") };var dueDay by rememberSaveable(id) { mutableStateOf(card?.getInt("dueDay")?.toString()?:"15") }
    var limit by rememberSaveable(id) { mutableStateOf(card?.takeUnless { it.isNull("limit") }?.getLong("limit")?.let { java.math.BigDecimal.valueOf(it,2).toPlainString() }?:"") }
    var statementEditor by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedPayment by rememberSaveable { mutableStateOf("") };var selectedStatement by rememberSaveable { mutableStateOf("") }
    var reviewing by rememberSaveable { mutableStateOf(false) };var previewAmount by rememberSaveable { mutableLongStateOf(0L) }
    var allocationError by rememberSaveable { mutableStateOf<String?>(null) };val arabic by rememberUpdatedState(LocalArabic.current);val busy=LocalBusy.current
    var showCardSettings by rememberSaveable { mutableStateOf(false) };var cardError by rememberSaveable { mutableStateOf<String?>(null) }
    val previewStatement=s.docs("statement").firstOrNull { it.id==selectedStatement }?.let { JSONObject(it.payload) }
    val previewValid=previewStatement!=null&&previewAmount>0&&CardStatements.allocationAmount(s,previewStatement,selectedPayment)==previewAmount
    var instrumentEditor by rememberSaveable { mutableStateOf<String?>(null) }
    val renameFocus=remember(id) { FocusRequester() };var returnRenameFocus by remember(id) { mutableStateOf(false) }
    val closeRename={rename=false;nameError=null;returnRenameFocus=true}
    val cancelReview={reviewing=false;allocationError=null}
    VaultDialog(onDismissRequest={if(reviewing){if(!busy)cancelReview()}else if(rename)closeRename()else close()},title={DialogHeading(if(reviewing)tr("Review payment allocation","مراجعة تخصيص السداد")else a.name,windowTitle=tr("Account details","تفاصيل الحساب"))},text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
        val windowFocused=LocalWindowInfo.current.isWindowFocused
        LaunchedEffect(rename,reviewing,returnRenameFocus,busy,windowFocused) {
            if(!rename&&!reviewing&&returnRenameFocus&&!busy&&windowFocused) {renameFocus.requestFocus();returnRenameFocus=false}
        }
        if(reviewing) {
            Text(a.name)
            s.entries.firstOrNull { it.id==selectedPayment }?.let { Text(tr("Recorded repayment: ","السداد المسجل: ")+entryDisplayNote(it,arabic)) }
            Text(tr("Amount to allocate: ","المبلغ المراد تخصيصه: ")+money(previewAmount,currency),style=MaterialTheme.typography.titleMedium)
            previewStatement?.let { j->
                Text(tr("Statement date: ","تاريخ الكشف: ")+"\u2066${j.getString("date")}\u2069")
                Text(tr("Statement remaining after allocation: ","المتبقي في الكشف بعد التخصيص: ")+money((j.getLong("total")-CardStatements.paid(s,j)-previewAmount).coerceAtLeast(0),currency))
            }
            Text(tr("Current debt unchanged: ","الدين الحالي دون تغيير: ")+money(debt,currency))
            Text(tr("This assigns an already recorded repayment. No new payment is made and your account balance stays the same.","يخصص سداداً مسجلاً بالفعل. لا يُنشئ دفعة جديدة ولا يغير رصيد حسابك."))
            if(!previewValid)Text(tr("Repayment details changed. Cancel and review the allocation again.","تغيرت بيانات السداد. ألغِ العملية وراجع التخصيص مجدداً."),modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite },color=MaterialTheme.colorScheme.error)
            allocationError?.let { Text(it,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite },color=MaterialTheme.colorScheme.error) }
        }else {
        if(!rename) {
            Text(if(a.type=="LIABILITY")tr("Current debt: ","الدين الحالي: ")+money(debt,currency)else money(balance,currency),style=MaterialTheme.typography.headlineSmall)
            Caption(if(a.type=="LIABILITY")tr("Liability · native balance","التزام · الرصيد بعملة الحساب")else tr("Asset · native balance","أصل · الرصيد بعملة الحساب"))
            if(a.type=="LIABILITY")Caption(money(balance,currency))
            if(a.archived)Caption(tr("Archived account","حساب مؤرشف"))
            AccountGroupPicker(s,model,a)
        }
        TextButton(modifier=Modifier.focusRequester(renameFocus).focusProperties { canFocus=!busy },colors=readableTextButtonColors(),enabled=!busy,onClick={if(rename)closeRename()else {name=a.name;nameError=null;rename=true}}){Text(if(rename)tr("Cancel rename","إلغاء تغيير الاسم")else tr("Rename account","تغيير اسم الحساب"))}
        if(rename)Field(tr("Account name","اسم الحساب"),name,{name=it;nameError=null},error=nameError)else {
        HorizontalDivider()
        Text(tr("Payment methods","طرق الدفع"),style=MaterialTheme.typography.titleSmall,modifier=Modifier.semantics { heading() })
        val instruments=s.docs("instrument").filter { JSONObject(it.payload).getString("account")==id }
        if(instruments.isEmpty())Caption(tr("No payment methods yet.","لم تُضف طرق دفع بعد."))
        instruments.forEach { row->
            val j=JSONObject(row.payload);val method=PaymentMethod.valueOf(j.getString("method"));val suffix=j.optional("suffix")
            val nickname=j.optJSONArray("aliases")?.optString(0)?.takeIf { it.isNotBlank() }
            TextButton(colors=readableTextButtonColors(),enabled=!a.archived&&!LocalBusy.current,onClick={instrumentEditor=row.id}) {
                Text(listOfNotNull(paymentMethodName(method),suffix?.takeIf { it.isNotBlank() }?.let { "\u2066$it\u2069" },nickname).joinToString(" · "))
            }
        }
        TextButton(colors=readableTextButtonColors(),enabled=!a.archived&&!LocalBusy.current,onClick={instrumentEditor="new"}){Text(tr("Add payment method","إضافة طريقة دفع"))}
        HorizontalDivider()
        if(a.type=="LIABILITY" && (AccountOrganizationStore.read(s).assignments[id] !in listOf("loan","overdraft")||card!=null||instruments.any { JSONObject(it.payload).optString("method")=="CREDIT" }||s.docs("statement").any { JSONObject(it.payload).optString("account")==id })) {
            card?.let { j->val cycle=CardCycle(j.getInt("statementDay"),j.getInt("dueDay"),if(j.isNull("limit"))null else j.getLong("limit"));val next=cycle.nextStatement(LocalDate.now(s.homeZone()));Caption(tr("Next expected statement: ","كشف الحساب المتوقع التالي: ")+"\u2066$next\u2069 · "+tr("due ","الاستحقاق ")+"\u2066${cycle.dueFor(next)}\u2069");cycle.creditLimit?.let { n->Text(tr("Utilization: ","استخدام الحد: ")+java.math.BigDecimal(debt).multiply(java.math.BigDecimal(100)).divide(java.math.BigDecimal.valueOf(n),1,java.math.RoundingMode.HALF_EVEN)+"%");LinearProgressIndicator(progress={(debt.toDouble()/n).coerceIn(0.0,1.0).toFloat()},modifier=Modifier.fillMaxWidth()) } }
            Caption(tr("Current debt, statement balance and minimum payment are separate. Enter bank-reported statements; no minimum is inferred and no payment is initiated.","الدين الحالي ورصيد الكشف والحد الأدنى مبالغ منفصلة. أدخل بيانات البنك؛ لا يُستنتج حد أدنى ولا يُنفذ دفع."))
            if(s.docs("statement").none { JSONObject(it.payload).getString("account")==id })Caption(tr("Statement not provided","لم يُدخل كشف الحساب"))
            OutlinedButton(onClick={statementEditor="new"}){Text(tr("Add bank statement","إضافة كشف البنك"))}
            s.docs("statement").filter { JSONObject(it.payload).getString("account")==id }.sortedByDescending { JSONObject(it.payload).getString("date") }.forEach { row->
                val j=JSONObject(row.payload);val paid=CardStatements.paid(s,j);val remaining=Math.subtractExact(j.getLong("total"),paid)
                HorizontalDivider();Text("\u2066${j.getString("date")}\u2069 · "+tr("due ","الاستحقاق ")+"\u2066${j.getString("due")}\u2069",modifier=Modifier.semantics { heading() })
                Text(tr("Statement balance: ","رصيد الكشف: ")+money(j.getLong("total"),currency));Text(tr("Confirmed payments: ","المدفوعات المؤكدة: ")+money(paid,currency));Text(tr("Remaining: ","المتبقي: ")+money(remaining,currency),color=if(remaining>0)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary)
                Caption(if(j.isNull("minimum"))tr("Minimum payment not provided","لم يُدخل الحد الأدنى")else tr("Bank minimum: ","الحد الأدنى من البنك: ")+money(j.getLong("minimum"),currency))
                if(remaining>0&&LocalDate.now(s.homeZone())>LocalDate.parse(j.getString("due")))Text(tr("Due date passed · review bank statement","مرّ الاستحقاق · راجع كشف البنك"),color=MaterialTheme.colorScheme.error)
                TextButton(onClick={statementEditor=row.id}){Text(tr("Edit statement","تعديل الكشف"))}
                val payments=s.entries.filter { CardStatements.allocationAmount(s,j,it.id)>0 }.map { it.id to ("\u2066${it.occurredAt.atZone(s.homeZone()).toLocalDate()}\u2069 · "+entryDisplayNote(it,arabic)+" · "+money(CardStatements.paymentCredit(s,id,it.id),currency)) }
                if(remaining>0&&payments.isNotEmpty()) {
                    Choice(tr("Match an already recorded repayment","مطابقة سداد مسجل بالفعل"),if(selectedStatement==row.id)selectedPayment else"",listOf("" to tr("Choose repayment","اختر السداد"))+payments){selectedStatement=row.id;selectedPayment=it}
                    OutlinedButton(colors=readableOutlinedButtonColors(),enabled=selectedStatement==row.id&&payments.any { it.first==selectedPayment }&&!LocalBusy.current,onClick={previewAmount=CardStatements.allocationAmount(s,j,selectedPayment);allocationError=null;returnRenameFocus=false;reviewing=true}){Text(tr("Allocate recorded payment","تخصيص السداد المسجل"))}
                }
                if(remaining>0&&payments.isEmpty())Caption(tr("No unallocated recorded repayments. Record a repayment before matching it here.","لا توجد مبالغ سداد مسجلة متاحة للتخصيص. سجّل السداد أولاً ثم طابقه هنا."))
                j.getJSONArray("allocations").objects().forEach { allocation->
                    val voided=allocation.optBoolean("voided");val live=CardStatements.paymentCredit(s,id,allocation.getString("entry"))>0
                    val label=when { voided->tr("Allocation undone: ","تخصيص مُلغى: ");!live->tr("Payment reversed: ","سداد معكوس: ");else->tr("Allocated: ","المخصص: ") }
                    Caption(label+money(allocation.getLong("minor"),currency))
                    if(!voided&&live)TextButton(onClick={model.execute { CardStatements(model.repo).unlink(row.id,allocation.getString("id")) }}){Text(tr("Undo allocation · keep actual payment","إلغاء التخصيص · إبقاء السداد الفعلي"))}
                }
            }
            TextButton(colors=readableTextButtonColors(),onClick={showCardSettings=!showCardSettings},modifier=Modifier.semantics { stateDescription=if(showCardSettings)if(arabic)"موسّع"else"Expanded"else if(arabic)"مطوي"else"Collapsed" }){Text(tr("Card dates and limit","مواعيد البطاقة وحد الائتمان"))}
            if(showCardSettings) {
                cardError?.let { Text(it,color=MaterialTheme.colorScheme.error,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite }) }
                Caption(tr("Limit optional · days of month 1–31","الحد اختياري · أيام الشهر ١–٣١"))
                Field(tr("Credit limit","حد الائتمان"),limit,{limit=it;cardError=null},numeric=true)
                Field(tr("Statement day","يوم الكشف"),statementDay,{statementDay=it;cardError=null},numeric=true);Field(tr("Payment due day","يوم الاستحقاق"),dueDay,{dueDay=it;cardError=null},numeric=true)
                OutlinedButton(enabled=!busy,colors=readableOutlinedButtonColors(),onClick={cardError=null;model.execute(reportFailure={false},onFailure={cardError=operationFailureMessage(it.message,arabic)}) { CardStatements(model.repo).configure(id,CardCycle(Digits.normalize(statementDay).toInt(),Digits.normalize(dueDay).toInt(),limit.takeIf(String::isNotBlank)?.let { Money.parse(it,currency).minor })) }}){Text(tr("Save card dates and limit","حفظ مواعيد البطاقة والحد"))}
            }
        }
        TextButton(onClick={model.execute(onSuccess=close) { model.repo.archiveAccount(id,!a.archived) }}){Text(if(a.archived)tr("Restore account","استعادة الحساب")else tr("Archive account","أرشفة الحساب"))}
        Caption(tr("Archived accounts retain their history and remain in combined totals.","تحتفظ الحسابات المؤرشفة بتاريخها وتظل ضمن الإجماليات."))
        }
        }
    }},confirmButton={if(reviewing)Button(colors=readableButtonColors(),enabled=previewValid&&!busy,onClick={
        val statement=selectedStatement;val payment=selectedPayment;val amount=previewAmount
        allocationError=null;model.execute(reportFailure={false},onFailure={allocationError=operationFailureMessage(it.message,arabic)},onSuccess={reviewing=false;selectedPayment=""}) { CardStatements(model.repo).link(statement,payment,amount) }
    }){Text(tr("Confirm allocation","تأكيد التخصيص"))}else if(rename)Button(colors=readableButtonColors(),enabled=!busy,onClick={
        val draft=name;nameError=null;model.clearMessage()
        model.execute(reportFailure={!rename||!renameScope.isActive},onSuccess=closeRename,onFailure={if(rename&&renameScope.isActive)nameError=operationFailureMessage(it.message,arabic)}) { model.repo.renameAccount(id,draft) }
    }){Text(tr("Save","حفظ"))}else TextButton(onClick=close){Text(tr("Done","تم"))}},dismissButton={if(reviewing)TextButton(colors=readableTextButtonColors(),enabled=!busy,onClick=cancelReview){Text(tr("Cancel","إلغاء"))}else if(rename)TextButton(onClick=closeRename){Text(tr("Cancel","إلغاء"))}})
    statementEditor?.let { selected->CardStatementEditor(s,model,id,selected.takeUnless { it=="new" }){statementEditor=null} }
    instrumentEditor?.let { selected->InstrumentEditor(s,model,id,selected.takeUnless { it=="new" }){instrumentEditor=null} }
}

@Composable private fun paymentMethodName(method:PaymentMethod)=when(method) {
    PaymentMethod.CASH->tr("Cash","نقدي");PaymentMethod.DEBIT->tr("Debit card","بطاقة خصم");PaymentMethod.CREDIT->tr("Credit card","بطاقة ائتمان")
}
@Composable private fun InstrumentEditor(s:VaultState,model:VaultModel,accountId:String,id:String?,close:()->Unit) {
    val editorScope=rememberCoroutineScope()
    val closeEditor={editorScope.cancel();close()}
    val account=s.accounts.first { it.id==accountId };val old=s.docs("instrument").firstOrNull { it.id==id }?.let { JSONObject(it.payload) }
    val key=rememberSaveable { id?:"instrument:${UUID.randomUUID()}" }
    var method by rememberSaveable { mutableStateOf(old?.getString("method")?:if(account.type=="LIABILITY")"CREDIT"else"DEBIT") }
    var suffix by rememberSaveable { mutableStateOf(old?.optional("suffix").orEmpty()) }
    var aliases by rememberSaveable { mutableStateOf(old?.optJSONArray("aliases")?.let { a->(0 until a.length()).joinToString(", "){a.getString(it)} }.orEmpty()) }
    var error by rememberSaveable { mutableStateOf<String?>(null) };val arabic by rememberUpdatedState(LocalArabic.current)
    Editor(tr("Payment method","طريقة الدفع"),closeEditor,{error=null;model.clearMessage();model.execute(reportFailure={!editorScope.isActive},onSuccess=closeEditor,onFailure={error=operationFailureMessage(it.message,arabic)}) {
        model.repo.saveInstrument(key,Instrument(accountId,PaymentMethod.valueOf(method),if(method=="CASH")null else suffix,aliases.split(',', '،')))
    }}) {
        error?.let { Text(it,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall) }
        Text(account.name)
        val allowed=if(account.type=="LIABILITY")listOf(PaymentMethod.CREDIT)else listOf(PaymentMethod.DEBIT,PaymentMethod.CASH)
        Choice(tr("Type","النوع"),method,allowed.map { it.name to paymentMethodName(it) }){method=it;error=null}
        if(method!="CASH")Field(tr("Last 4 digits · optional","آخر ٤ أرقام · اختياري"),suffix,{suffix=it;error=null},numeric=true)
        Field(tr("Nicknames · comma separated","أسماء مختصرة · مفصولة بفاصلة"),aliases,{aliases=it;error=null},lines=2)
    }
}

@Composable private fun CardStatementEditor(s:VaultState,model:VaultModel,account:String,id:String?,close:()->Unit) {
    val editorScope=rememberCoroutineScope();val closeEditor={editorScope.cancel();close()}
    var error by rememberSaveable { mutableStateOf<String?>(null) };val arabic by rememberUpdatedState(LocalArabic.current)
    val a=s.accounts.first { it.id==account };val currency=Currency.valueOf(a.currency)
    val old=s.docs("statement").firstOrNull { it.id==id }?.let { JSONObject(it.payload) };val today=LocalDate.now(s.homeZone())
    var date by rememberSaveable { mutableStateOf(old?.getString("date")?:today.toString()) };var due by rememberSaveable { mutableStateOf(old?.getString("due")?:"") }
    var balance by rememberSaveable { mutableStateOf(old?.getLong("total")?.let { java.math.BigDecimal.valueOf(it,2).toPlainString() }?:"") };var minimum by rememberSaveable { mutableStateOf(old?.takeUnless { it.isNull("minimum") }?.getLong("minimum")?.let { java.math.BigDecimal.valueOf(it,2).toPlainString() }?:"") }
    val key=rememberSaveable { id?:UUID.randomUUID().toString() }
    Editor(tr("Bank-reported statement","كشف حسب بيانات البنك"),closeEditor,{
        error=null;model.clearMessage();model.execute(reportFailure={!editorScope.isActive},onSuccess=closeEditor,onFailure={error=operationFailureMessage(if(it is java.time.format.DateTimeParseException)"Enter a valid date in YYYY-MM-DD format."else it.message,arabic)}) {
            CardStatements(model.repo).save(key,account,LocalDate.parse(Digits.normalize(date)),LocalDate.parse(Digits.normalize(due)),Money.parse(balance,currency).minor,minimum.takeIf(String::isNotBlank)?.let { Money.parse(it,currency).minor })
        }
    },error=error,scrollTitle=androidx.compose.ui.platform.LocalConfiguration.current.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
        Caption(tr("Dates · YYYY-MM-DD","التواريخ · سنة-شهر-يوم"))
        DateField(tr("Statement date","تاريخ الكشف"),date,{date=it;error=null});DateField(tr("Payment due date","تاريخ الاستحقاق"),due,{due=it;error=null});Field(tr("Statement balance","رصيد الكشف")+" · $currency",balance,{balance=it;error=null},numeric=true);Field(tr("Bank minimum","الحد الأدنى من البنك"),minimum,{minimum=it;error=null},numeric=true)
        Caption(tr("Leave the minimum blank unless the bank provides it.","اترك الحد الأدنى فارغاً إذا لم يذكره البنك."))
        Caption(tr("This records statement information without changing your account balance. Match an actual recorded repayment separately.","يحفظ معلومات الكشف دون تغيير رصيد الحساب. طابق السداد الفعلي المسجل بشكل منفصل."))
    }
}
