package com.saldovault.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.saldovault.app.integration.CsvImport
import com.saldovault.core.*

@Composable internal fun ImportControls(model:VaultModel,activity:MainActivity) {
    var csv by remember { mutableStateOf<String?>(null) };var preview by remember { mutableStateOf<ImportPreview?>(null) };var separate by remember { mutableStateOf(false) }
    OutlinedButton(onClick={activity.exportFile(TransactionCsv.template().toByteArray(),"SaldoVault-import-template.csv")}){Text(tr("Download transaction CSV template","تنزيل قالب CSV للمعاملات"))}
    OutlinedButton(colors=readableOutlinedButtonColors(),enabled=!LocalBusy.current,onClick={activity.importCsv { text->model.execute {
        val parsed=CsvImport(model.repo).preview(text)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){csv=text;preview=parsed;separate=false}
    } }}){Text(tr("Import transaction CSV · preview first","استيراد CSV للمعاملات · معاينة أولاً"))}
    Caption(tr("UTF-8 · date, type, amount, currency, account, category, note. Use account/category names or IDs. Positive native-currency amounts. Types: EXPENSE, INCOME, REFUND. Posting-ledger exports are a separate audit format.","UTF-8 · date, type, amount, currency, account, category, note. استخدم أسماء أو معرفات الحساب والفئة. المبالغ موجبة بعملة الحساب. الأنواع EXPENSE وINCOME وREFUND. تصدير قيود السجل صيغة مراجعة مستقلة."))
    preview?.let { p->AlertDialog(onDismissRequest={preview=null;csv=null},title={Text(tr("Review CSV import","مراجعة استيراد CSV"))},text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text("${p.transactions.size} "+tr("valid rows","صفوف صالحة")+" · ${p.issues.size} "+tr("errors","أخطاء"))
        LazyColumn(Modifier.heightIn(max=300.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            items(p.issues.size){i->val issue=p.issues[i];Text(tr("Row ","الصف ")+issue.row+": "+issue.message,color=MaterialTheme.colorScheme.error)}
            items(p.transactions.size){i->val row=p.transactions[i];Text("${row.date} · ${row.kind}\n${money(row.amount.minor,row.amount.currency)} · ${row.note}")}
        }
        Text(tr("Reopening the same file skips previously imported rows. Similar existing payments block the whole import unless you explicitly confirm they are separate payments.","إعادة استيراد نفس الملف تتخطى الصفوف المحفوظة سابقاً. المعاملات المشابهة تمنع الاستيراد كله حتى تؤكد أنها مدفوعات مستقلة."))
        Row { Checkbox(checked=separate,onCheckedChange={separate=it});Text(tr("I reviewed the rows; similar records are separate payments","راجعت الصفوف؛ القيود المشابهة مدفوعات مستقلة"),modifier=Modifier.weight(1f)) }
    }},confirmButton={Button(colors=readableButtonColors(),enabled=!LocalBusy.current&&p.issues.isEmpty()&&p.transactions.isNotEmpty(),onClick={val text=csv?:return@Button;model.execute(onSuccess={preview=null;csv=null}) { val n=CsvImport(model.repo).commit(text,separate);model.report("$n "+"transactions imported. Previously imported rows were skipped.") }}){Text(tr("Import reviewed rows","استيراد الصفوف المراجعة"))}},dismissButton={TextButton(onClick={preview=null;csv=null}){Text(tr("Cancel","إلغاء"))}}) }
}
