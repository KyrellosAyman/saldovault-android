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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
    var rename by rememberSaveable(id) { mutableStateOf(false) }
    var name by rememberSaveable(id) { mutableStateOf(a.name) }
    var nameError by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val renameScope=rememberCoroutineScope();val arabic=LocalArabic.current
    var statementDay by rememberSaveable(id) { mutableStateOf(card?.getInt("statementDay")?.toString()?:"25") };var dueDay by rememberSaveable(id) { mutableStateOf(card?.getInt("dueDay")?.toString()?:"15") }
    var limit by rememberSaveable(id) { mutableStateOf(card?.takeUnless { it.isNull("limit") }?.getLong("limit")?.let { java.math.BigDecimal.valueOf(it,2).toPlainString() }?:"") }
    var statementEditor by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedPayment by rememberSaveable { mutableStateOf("") };var selectedStatement by rememberSaveable { mutableStateOf("") }
    var instrumentEditor by rememberSaveable { mutableStateOf<String?>(null) }
    val renameFocus=remember(id) { FocusRequester() }
    var returnRenameFocus by remember(id) { mutableStateOf(false) }
    val busy=LocalBusy.current
    val closeRename={rename=false;nameError=null;returnRenameFocus=true}
    AlertDialog(modifier=Modifier.safeDrawingPadding().widthIn(max=LocalConfiguration.current.screenWidthDp.dp-48.dp),properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false),onDismissRequest={if(rename)closeRename()else close()},title={Text(a.name)},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        val windowFocused=LocalWindowInfo.current.isWindowFocused
        LaunchedEffect(rename,returnRenameFocus,busy,windowFocused) {
            if(!rename&&returnRenameFocus&&!busy&&windowFocused) {
                renameFocus.requestFocus();returnRenameFocus=false
            }
        }
        if(!rename) {
        Text(money(s.balance(id),currency),style=MaterialTheme.typography.headlineSmall)
        Caption(if(a.type=="LIABILITY")tr("Liability · native balance","التزام · الرصيد بعملة الحساب")else tr("Asset · native balance","أصل · الرصيد بعملة الحساب"))
        if(a.archived)Caption(tr("Archived account","حساب مؤرشف"))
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
        if(a.type=="LIABILITY") {
            val debt=java.math.BigInteger.valueOf(s.balance(id)).negate().max(java.math.BigInteger.ZERO)
            Text(tr("Current debt: ","الدين الحالي: ")+money(debt,currency))
            Field(tr("Credit limit · optional","حد الائتمان · اختياري"),limit,{limit=it},numeric=true)
            Field(tr("Statement day of month","يوم كشف الحساب من الشهر"),statementDay,{statementDay=it},numeric=true);Field(tr("Payment due day of month","يوم استحقاق السداد من الشهر"),dueDay,{dueDay=it},numeric=true)
            OutlinedButton(onClick={model.execute { CardStatements(model.repo).configure(id,CardCycle(Digits.normalize(statementDay).toInt(),Digits.normalize(dueDay).toInt(),limit.takeIf(String::isNotBlank)?.let { Money.parse(it,currency).minor })) }}){Text(tr("Save card dates and limit","حفظ مواعيد البطاقة والحد"))}
            card?.let { j->val cycle=CardCycle(j.getInt("statementDay"),j.getInt("dueDay"),if(j.isNull("limit"))null else j.getLong("limit"));val next=cycle.nextStatement(LocalDate.now(s.homeZone()));Caption(tr("Next expected statement: ","كشف الحساب المتوقع التالي: ")+next+" · "+tr("due ","الاستحقاق ")+cycle.dueFor(next));cycle.creditLimit?.let { n->Text(tr("Utilization: ","استخدام الحد: ")+java.math.BigDecimal(debt).multiply(java.math.BigDecimal(100)).divide(java.math.BigDecimal.valueOf(n),1,java.math.RoundingMode.HALF_EVEN)+"%");LinearProgressIndicator(progress={(debt.toDouble()/n).coerceIn(0.0,1.0).toFloat()},modifier=Modifier.fillMaxWidth()) } }
            Caption(tr("Current debt, statement balance and minimum payment are separate. Enter bank-reported statements; no minimum is inferred and no payment is initiated.","الدين الحالي ورصيد الكشف والحد الأدنى مبالغ منفصلة. أدخل بيانات البنك؛ لا يُستنتج حد أدنى ولا يُنفذ دفع."))
            if(s.docs("statement").none { JSONObject(it.payload).getString("account")==id })Caption(tr("Statement not provided","لم يُدخل كشف الحساب"))
            OutlinedButton(onClick={statementEditor="new"}){Text(tr("Add bank statement","إضافة كشف البنك"))}
            s.docs("statement").filter { JSONObject(it.payload).getString("account")==id }.sortedByDescending { JSONObject(it.payload).getString("date") }.forEach { row->
                val j=JSONObject(row.payload);val paid=CardStatements.paid(s,j);val remaining=Math.subtractExact(j.getLong("total"),paid)
                HorizontalDivider();Text(j.getString("date")+" · "+tr("due ","الاستحقاق ")+j.getString("due"))
                Text(tr("Statement balance: ","رصيد الكشف: ")+money(j.getLong("total"),currency));Text(tr("Confirmed payments: ","المدفوعات المؤكدة: ")+money(paid,currency));Text(tr("Remaining: ","المتبقي: ")+money(remaining,currency),color=if(remaining>0)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary)
                Caption(if(j.isNull("minimum"))tr("Minimum payment not provided","لم يُدخل الحد الأدنى")else tr("Bank minimum: ","الحد الأدنى من البنك: ")+money(j.getLong("minimum"),currency))
                if(remaining>0&&LocalDate.now(s.homeZone())>LocalDate.parse(j.getString("due")))Text(tr("Due date passed · review bank statement","مرّ الاستحقاق · راجع كشف البنك"),color=MaterialTheme.colorScheme.error)
                TextButton(onClick={statementEditor=row.id}){Text(tr("Edit statement","تعديل الكشف"))}
                val payments=s.entries.filter { CardStatements.paymentCredit(s,id,it.id)>0 }.map { it.id to (it.occurredAt.atZone(s.homeZone()).toLocalDate().toString()+" · "+it.note+" · "+money(CardStatements.paymentCredit(s,id,it.id),currency)) }
                if(remaining>0&&payments.isNotEmpty()) {
                    Choice(tr("Match an already recorded repayment","مطابقة سداد مسجل بالفعل"),if(selectedStatement==row.id)selectedPayment else"",listOf("" to tr("Choose repayment","اختر السداد"))+payments){selectedStatement=row.id;selectedPayment=it}
                    OutlinedButton(colors=readableOutlinedButtonColors(),enabled=selectedStatement==row.id&&selectedPayment.isNotBlank()&&!LocalBusy.current,onClick={model.execute { CardStatements(model.repo).link(row.id,selectedPayment) }}){Text(tr("Allocate recorded payment","تخصيص السداد المسجل"))}
                }
                j.getJSONArray("allocations").objects().forEach { allocation->
                    val voided=allocation.optBoolean("voided");val live=CardStatements.paymentCredit(s,id,allocation.getString("entry"))>0
                    val label=when { voided->tr("Allocation undone: ","تخصيص مُلغى: ");!live->tr("Payment reversed: ","سداد معكوس: ");else->tr("Allocated: ","المخصص: ") }
                    Caption(label+money(allocation.getLong("minor"),currency))
                    if(!voided&&live)TextButton(onClick={model.execute { CardStatements(model.repo).unlink(row.id,allocation.getString("id")) }}){Text(tr("Undo allocation · keep actual payment","إلغاء التخصيص · إبقاء السداد الفعلي"))}
                }
            }
        }
        TextButton(onClick={model.execute(onSuccess=close) { model.repo.archiveAccount(id,!a.archived) }}){Text(if(a.archived)tr("Restore account","استعادة الحساب")else tr("Archive account","أرشفة الحساب"))}
        Caption(tr("Archived accounts retain their history and remain in combined totals.","تحتفظ الحسابات المؤرشفة بتاريخها وتظل ضمن الإجماليات."))
        }
    }},confirmButton={if(rename)Button(colors=readableButtonColors(),enabled=!busy,onClick={
        val draft=name;nameError=null;model.clearMessage()
        model.execute(reportFailure={!rename||!renameScope.isActive},onSuccess=closeRename,onFailure={if(rename&&renameScope.isActive)nameError=operationFailureMessage(it.message,arabic)}) { model.repo.renameAccount(id,draft) }
    }){Text(tr("Save","حفظ"))}else TextButton(onClick=close){Text(tr("Done","تم"))}},dismissButton={if(rename)TextButton(onClick=closeRename){Text(tr("Cancel","إلغاء"))}})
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
    var error by rememberSaveable { mutableStateOf<String?>(null) };val arabic=LocalArabic.current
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
    val a=s.accounts.first { it.id==account };val currency=Currency.valueOf(a.currency)
    val old=s.docs("statement").firstOrNull { it.id==id }?.let { JSONObject(it.payload) };val today=LocalDate.now(s.homeZone())
    var date by rememberSaveable { mutableStateOf(old?.getString("date")?:today.toString()) };var due by rememberSaveable { mutableStateOf(old?.getString("due")?:"") }
    var balance by rememberSaveable { mutableStateOf(old?.getLong("total")?.let { java.math.BigDecimal.valueOf(it,2).toPlainString() }?:"") };var minimum by rememberSaveable { mutableStateOf(old?.takeUnless { it.isNull("minimum") }?.getLong("minimum")?.let { java.math.BigDecimal.valueOf(it,2).toPlainString() }?:"") }
    val key=rememberSaveable { id?:UUID.randomUUID().toString() }
    Editor(tr("Bank-reported statement","كشف حسب بيانات البنك"),close,{model.execute(onSuccess=close) { CardStatements(model.repo).save(key,account,LocalDate.parse(Digits.normalize(date)),LocalDate.parse(Digits.normalize(due)),Money.parse(balance,currency).minor,minimum.takeIf(String::isNotBlank)?.let { Money.parse(it,currency).minor }) }}) {
        Field(tr("Statement date · YYYY-MM-DD","تاريخ الكشف · سنة-شهر-يوم"),date,{date=it});Field(tr("Actual payment due date · YYYY-MM-DD","تاريخ الاستحقاق الفعلي · سنة-شهر-يوم"),due,{due=it});Field(tr("Statement balance","رصيد الكشف")+" · $currency",balance,{balance=it},numeric=true);Field(tr("Minimum payment · only if shown","الحد الأدنى · إذا ذكره البنك فقط"),minimum,{minimum=it},numeric=true)
        Caption(tr("This records statement information without changing your account balance. Match an actual recorded repayment separately.","يحفظ معلومات الكشف دون تغيير رصيد الحساب. طابق السداد الفعلي المسجل بشكل منفصل."))
    }
}
