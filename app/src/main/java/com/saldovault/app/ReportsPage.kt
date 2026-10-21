package com.saldovault.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.saldovault.app.data.*
import com.saldovault.core.*
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.*

@Composable internal fun ReportsPage(s:VaultState,activity:MainActivity) {
    val today=LocalDate.now(ZoneId.of("Africa/Cairo"));val ar=LocalArabic.current
    var from by rememberSaveable { mutableStateOf(today.withDayOfMonth(1).toString()) };var through by rememberSaveable { mutableStateOf(today.toString()) }
    var account by rememberSaveable { mutableStateOf("") };var category by rememberSaveable { mutableStateOf("") };var count by rememberSaveable(from,through,account,category) { mutableIntStateOf(50) }
    val currency=Currency.valueOf(s.setting("currency","EGP"))
    Field(tr("From · YYYY-MM-DD","من · سنة-شهر-يوم"),from,{from=it});Field(tr("Through · YYYY-MM-DD","حتى · سنة-شهر-يوم"),through,{through=it})
    Choice(tr("Account","الحساب"),account,listOf("" to tr("All accounts","كل الحسابات"))+s.userAccounts().map { it.id to (it.name+" · "+it.currency) }){account=it}
    Choice(tr("Category · tap again to clear","الفئة · يمكن إلغاء التحديد"),category,listOf("" to tr("All categories","كل الفئات"))+categoryOptions(s)){category=it}
    val scope=runCatching { ReportScope(LocalDate.parse(Digits.normalize(from)),LocalDate.parse(Digits.normalize(through)),account.ifBlank { null },category.ifBlank { null }).also { require(java.time.temporal.ChronoUnit.DAYS.between(it.from,it.through)<=3660) } }.getOrNull()
    if(scope==null){Notice(tr("Enter a valid date range of up to ten years.","أدخل فترة تاريخ صحيحة لا تتجاوز عشر سنوات."));return}
    val accounts=s.accounts.map { it.domain() };val snapshots=s.fxSnapshots()
    val selected=s.entries.filter { e->val day=e.occurredAt.atZone(ZoneId.of("Africa/Cairo")).toLocalDate();day in scope.from..scope.through&&(scope.accountId==null||e.postings.any { it.accountId==scope.accountId })&&(scope.categoryId==null||e.postings.any { it.categoryId==scope.categoryId||it.accountId=="${scope.categoryId}:${it.currency}" }) }
    val income=FinancialReports.total(accounts,s.entries,snapshots,AccountType.INCOME,currency,scope)
    val expense=FinancialReports.total(accounts,s.entries,snapshots,AccountType.EXPENSE,currency,scope)
    val complete=income.complete&&expense.complete
    SurfaceCard {
        Text(tr("Income","الدخل")+" · "+money(income.amount.minor,currency),color=MaterialTheme.colorScheme.secondary)
        Text(tr("Expenses after refunds","المصروفات بعد الاستردادات")+" · "+money(expense.amount.minor,currency),color=MaterialTheme.colorScheme.error)
        Text(tr("Income less expenses","الدخل ناقص المصروفات")+" · "+money(Math.subtractExact(income.amount.minor,expense.amount.minor),currency))
        Caption(tr("Uses saved transaction rates. Transfers and opening balances do not count as income or spending.","يستخدم أسعار المعاملات المحفوظة. التحويلات والأرصدة الافتتاحية لا تُحسب دخلاً أو مصروفاً."))
        if(!complete)Notice(tr("Incomplete · some historical rates are missing. Do not treat this as a complete total.","غير مكتمل · بعض الأسعار التاريخية مفقودة. لا تعتبره إجمالياً كاملاً."))
    }
    val data=s.categoryRows().filter { category.isBlank()||it.id==category }.map { c->c to FinancialReports.total(accounts,s.entries,snapshots,AccountType.EXPENSE,currency,scope.copy(categoryId=c.id)) }.filter { it.second.amount.minor!=0L }.sortedByDescending { it.second.amount.minor }
    val sum=data.filter { it.second.amount.minor>0 }.sumOf { it.second.amount.minor }
    Title(tr("Spending by category","المصروفات حسب الفئة"))
    val chartSurface=MaterialTheme.colorScheme.surface.toArgb()
    if(sum>0)Canvas(Modifier.fillMaxWidth().height(180.dp)) {
        var start=-90f;val diameter=minOf(size.width,size.height);val offset=androidx.compose.ui.geometry.Offset((size.width-diameter)/2,0f)
        data.filter { it.second.amount.minor>0 }.forEach { (c,total)->val sweep=(total.amount.minor.toDouble()/sum*360).toFloat();drawArc(Color(ChartColors.visible(android.graphics.Color.parseColor(c.accent),chartSurface)),start,sweep,false,topLeft=offset,size=androidx.compose.ui.geometry.Size(diameter,diameter),style=androidx.compose.ui.graphics.drawscope.Stroke(32f));start+=sweep }
    }
    if(data.isEmpty())Caption(tr("No expenses in this scope.","لا توجد مصروفات في هذا النطاق."))
    data.forEach { (c,total)->SurfaceCard {
        Row(Modifier.fillMaxWidth().clickable { category=if(category==c.id)""else c.id },horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            CategoryIcon(c,s);Text(categoryName(c,ar),modifier=Modifier.weight(1f));Text(money(total.amount.minor,currency))
        }
        if(total.amount.minor>0&&sum>0)Caption("${BigDecimal.valueOf(total.amount.minor).multiply(BigDecimal(100)).divide(BigDecimal.valueOf(sum),1,RoundingMode.HALF_EVEN)}%")
        if(!total.complete)Caption(tr("Historical rate missing","سعر تاريخي مفقود"))
    } }
    Title(tr("Monthly trend","الاتجاه الشهري"))
    val months=generateSequence(YearMonth.from(scope.from)){it.plusMonths(1)}.takeWhile { it<=YearMonth.from(scope.through) }.toList()
    val trend=months.map { month->month to FinancialReports.total(accounts,s.entries,snapshots,AccountType.EXPENSE,currency,scope.copy(from=maxOf(scope.from,month.atDay(1)),through=minOf(scope.through,month.atEndOfMonth()))) }
    val largest=trend.maxOfOrNull { kotlin.math.abs(it.second.amount.minor.toDouble()) }?:0.0
    trend.forEach { (month,total)->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Text(month.toString());Column(Modifier.weight(1f)) { Text(money(total.amount.minor,currency));LinearProgressIndicator(progress={if(largest>0)(kotlin.math.abs(total.amount.minor.toDouble())/largest).toFloat()else 0f},modifier=Modifier.fillMaxWidth()) }
    } }
    val title=if(ar)"تقرير SaldoVault"else"SaldoVault report"
    Button(onClick={
        val lines=mutableListOf(title,"$from — $through",if(ar)"العملة: $currency"else"Currency: $currency",if(complete)""else if(ar)"تحذير: التقرير غير مكتمل"else"Warning: incomplete historical conversion")
        lines+=if(ar)"الدخل: ${money(income.amount.minor,currency)}"else"Income: ${money(income.amount.minor,currency)}"
        lines+=if(ar)"المصروفات: ${money(expense.amount.minor,currency)}"else"Expenses: ${money(expense.amount.minor,currency)}"
        lines+=data.map { (c,total)->categoryName(c,ar)+": "+money(total.amount.minor,currency) }
        lines+=trend.map { (month,total)->month.toString()+": "+money(total.amount.minor,currency) }
        lines+=if(ar)"تفاصيل المعاملات"else"Transaction details"
        selected.forEach { e->lines+=e.occurredAt.atZone(ZoneId.of("Africa/Cairo")).toLocalDate().toString()+" · "+e.note;e.postings.filter { p->s.userAccounts().any { it.id==p.accountId } }.forEach { p->lines+=(s.accounts.first { it.id==p.accountId }.name+": "+money(p.signedMinor,p.currency)) } }
        activity.printReport(title,lines,ar)
    }){Text(tr("Print / save report as PDF","طباعة / حفظ التقرير PDF"))}
    Title(tr("Transactions in this report","المعاملات في هذا التقرير"))
    selected.take(count).forEach { EntryCard(s,it) }
    if(selected.size>count)OutlinedButton(onClick={count+=50}){Text(tr("Show 50 more","عرض ٥٠ أخرى"))}
}
