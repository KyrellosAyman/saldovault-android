package com.saldovault.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.isActive
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.platform.testTag
import com.saldovault.app.data.VaultState
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.saldovault.app.integration.CsvImport
import com.saldovault.core.*

@Composable internal fun ImportControls(s:VaultState,model:VaultModel,activity:MainActivity) {
    val editorScope=rememberCoroutineScope()
    val arabic by rememberUpdatedState(LocalArabic.current)
    var csv by remember { mutableStateOf<String?>(null) };var preview by remember { mutableStateOf<ImportPreview?>(null) };var separate by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var committing by remember { mutableStateOf(false) }
    val accountLabels=remember(s.accounts) { s.accounts.associate { it.id to it.name } }
    val categories=remember(s.documents) { s.categoryRows().associateBy { it.id } }
    var formatExpanded by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick={activity.exportFile(TransactionCsv.template().toByteArray(),"SaldoVault-import-template.csv")}){Text(tr("Download transaction CSV template","تنزيل قالب CSV للمعاملات"))}
    OutlinedButton(colors=readableOutlinedButtonColors(),enabled=!LocalBusy.current,onClick={activity.importCsv { text->model.execute(failureMessage={error,currentArabic->csvImportFeedback(error.message,currentArabic)}) {
        val parsed=CsvImport(model.repo).preview(text)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){csv=text;preview=parsed;separate=false;failure=null}
    } }}){Text(tr("Import transaction CSV · preview first","استيراد CSV للمعاملات · معاينة أولاً"))}
    TextButton(colors=readableTextButtonColors(),onClick={formatExpanded=!formatExpanded},modifier=Modifier.heightIn(min=48.dp).testTag("csv-format").semantics { stateDescription=if(formatExpanded){if(arabic)"موسعة"else"Expanded"}else{if(arabic)"مطوية"else"Collapsed"} }) {
        Text(if(formatExpanded)tr("Hide CSV format","إخفاء تنسيق CSV")else tr("CSV format","تنسيق CSV"))
    }
    if(formatExpanded)Caption(tr("UTF-8 · date, type, amount, currency, account, category, note. Use account/category names or IDs. Positive native-currency amounts. Types: EXPENSE, INCOME, REFUND. Posting-ledger exports are a separate audit format.","UTF-8 · date, type, amount, currency, account, category, note. استخدم أسماء أو معرفات الحساب والفئة. المبالغ موجبة بعملة الحساب. الأنواع EXPENSE وINCOME وREFUND. تصدير قيود السجل صيغة مراجعة مستقلة."))
    val dismiss:()->Unit={ if(!committing) { preview=null;csv=null;failure=null } }
    preview?.let { p->VaultDialog(onDismissRequest=dismiss,title={DialogHeading(tr("Review CSV import","مراجعة استيراد CSV"))},text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text("${p.transactions.size} "+tr("valid rows","صفوف صالحة")+" · ${p.issues.size} "+tr("errors","أخطاء"))
        LazyColumn(Modifier.heightIn(max=300.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            items(p.issues.size){i->val issue=p.issues[i];Text(tr("Row ","الصف ")+issue.row+": "+csvImportFeedback(issue.message,arabic),color=MaterialTheme.colorScheme.error)}
            items(p.transactions.size){i->val row=p.transactions[i];val kind=when(row.kind){EntryKind.EXPENSE->tr("Expense","مصروف");EntryKind.INCOME->tr("Income","دخل");else->tr("Refund","استرداد")};Column {
                Text("${row.date} · $kind\n${money(row.amount.minor,row.amount.currency)} · ${row.note}")
                Text(tr("Account: ","الحساب: ")+(accountLabels[row.accountId]?:row.accountId))
                Text(tr("Category: ","الفئة: ")+(row.categoryId?.let { id->categories[id]?.let { categoryName(it,arabic) }?:id }?:tr("None","بدون فئة")))
            }}
        }
        Text(tr("Reopening the same file skips previously imported rows. Similar existing payments block the whole import unless you explicitly confirm they are separate payments.","إعادة استيراد نفس الملف تتخطى الصفوف المحفوظة سابقاً. المعاملات المشابهة تمنع الاستيراد كله حتى تؤكد أنها مدفوعات مستقلة."))
        failure?.let { Text(it,color=MaterialTheme.colorScheme.error,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite }) }
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(value=separate,enabled=!committing,role=Role.Checkbox,onValueChange={separate=it;failure=null}),verticalAlignment=Alignment.CenterVertically) {
            Checkbox(checked=separate,onCheckedChange=null,enabled=!committing)
            Text(tr("I reviewed the rows; similar records are separate payments","راجعت الصفوف؛ القيود المشابهة مدفوعات مستقلة"),modifier=Modifier.weight(1f))
        }
    }},confirmButton={Button(colors=readableButtonColors(),enabled=!committing&&!LocalBusy.current&&p.issues.isEmpty()&&p.transactions.isNotEmpty(),onClick={
        val text=csv?:return@Button
        val consent=separate
        failure=null;committing=true
        model.execute(reportFailure={!editorScope.isActive||preview!==p},
            onSuccess={committing=false;dismiss()},
            onFailure={committing=false;if(preview===p)failure=csvImportFeedback(it.message,arabic)},
            failureMessage={error,currentArabic->csvImportFeedback(error.message,currentArabic)}) {
            val count=CsvImport(model.repo).commit(text,consent,p)
            model.report(csvImportSuccess(count,false),csvImportSuccess(count,true))
        }
    }){Text(if(committing)tr("Importing…","جارٍ الاستيراد…")else tr("Import reviewed rows","استيراد الصفوف المراجعة"))}},dismissButton={TextButton(onClick=dismiss,enabled=!committing){Text(tr("Cancel","إلغاء"))}}) }
}
