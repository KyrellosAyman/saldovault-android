package com.saldovault.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.isActive
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.saldovault.app.integration.CsvImport
import com.saldovault.core.*

@Composable internal fun ImportControls(model:VaultModel,activity:MainActivity) {
    val editorScope=rememberCoroutineScope()
    val arabic by rememberUpdatedState(LocalArabic.current)
    var csv by remember { mutableStateOf<String?>(null) };var preview by remember { mutableStateOf<ImportPreview?>(null) };var separate by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    OutlinedButton(onClick={activity.exportFile(TransactionCsv.template().toByteArray(),"SaldoVault-import-template.csv")}){Text(tr("Download transaction CSV template","تنزيل قالب CSV للمعاملات"))}
    OutlinedButton(colors=readableOutlinedButtonColors(),enabled=!LocalBusy.current,onClick={activity.importCsv { text->model.execute(failureMessage={error,currentArabic->csvImportFeedback(error.message,currentArabic)}) {
        val parsed=CsvImport(model.repo).preview(text)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){csv=text;preview=parsed;separate=false;failure=null}
    } }}){Text(tr("Import transaction CSV · preview first","استيراد CSV للمعاملات · معاينة أولاً"))}
    Caption(tr("UTF-8 · date, type, amount, currency, account, category, note. Use account/category names or IDs. Positive native-currency amounts. Types: EXPENSE, INCOME, REFUND. Posting-ledger exports are a separate audit format.","UTF-8 · date, type, amount, currency, account, category, note. استخدم أسماء أو معرفات الحساب والفئة. المبالغ موجبة بعملة الحساب. الأنواع EXPENSE وINCOME وREFUND. تصدير قيود السجل صيغة مراجعة مستقلة."))
    preview?.let { p->AlertDialog(onDismissRequest={preview=null;csv=null;failure=null},title={Text(tr("Review CSV import","مراجعة استيراد CSV"),modifier=Modifier.semantics { heading() })},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text("${p.transactions.size} "+tr("valid rows","صفوف صالحة")+" · ${p.issues.size} "+tr("errors","أخطاء"))
        LazyColumn(Modifier.heightIn(max=300.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            items(p.issues.size){i->val issue=p.issues[i];Text(tr("Row ","الصف ")+issue.row+": "+csvImportFeedback(issue.message,arabic),color=MaterialTheme.colorScheme.error)}
            items(p.transactions.size){i->val row=p.transactions[i];val kind=when(row.kind){EntryKind.EXPENSE->tr("Expense","مصروف");EntryKind.INCOME->tr("Income","دخل");else->tr("Refund","استرداد")};Text("${row.date} · $kind\n${money(row.amount.minor,row.amount.currency)} · ${row.note}")}
        }
        Text(tr("Reopening the same file skips previously imported rows. Similar existing payments block the whole import unless you explicitly confirm they are separate payments.","إعادة استيراد نفس الملف تتخطى الصفوف المحفوظة سابقاً. المعاملات المشابهة تمنع الاستيراد كله حتى تؤكد أنها مدفوعات مستقلة."))
        failure?.let { Text(it,color=MaterialTheme.colorScheme.error) }
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(value=separate,role=Role.Checkbox,onValueChange={separate=it;failure=null}),verticalAlignment=Alignment.CenterVertically) { Checkbox(checked=separate,onCheckedChange=null);Text(tr("I reviewed the rows; similar records are separate payments","راجعت الصفوف؛ القيود المشابهة مدفوعات مستقلة"),modifier=Modifier.weight(1f)) }
    }},confirmButton={Button(colors=readableButtonColors(),enabled=!LocalBusy.current&&p.issues.isEmpty()&&p.transactions.isNotEmpty(),onClick={val text=csv?:return@Button;failure=null;model.execute(reportFailure={!editorScope.isActive||preview!==p},onSuccess={preview=null;csv=null;failure=null},onFailure={if(preview===p)failure=csvImportFeedback(it.message,arabic)},failureMessage={error,currentArabic->csvImportFeedback(error.message,currentArabic)}) { val n=CsvImport(model.repo).commit(text,separate);model.report(csvImportSuccess(n,false),csvImportSuccess(n,true)) }}){Text(tr("Import reviewed rows","استيراد الصفوف المراجعة"))}},dismissButton={TextButton(onClick={preview=null;csv=null;failure=null}){Text(tr("Cancel","إلغاء"))}}) }
}
