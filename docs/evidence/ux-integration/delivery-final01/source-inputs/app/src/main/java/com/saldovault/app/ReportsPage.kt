package com.saldovault.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.saldovault.app.data.*
import com.saldovault.core.*
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun reportMonthName(month:YearMonth,arabic:Boolean)=month.format(DateTimeFormatter.ofPattern("LLLL uuuu",Locale.forLanguageTag(if(arabic)"ar"else"en")))

@Composable internal fun ReportsPage(s:VaultState,activity:MainActivity,onEntry:(String)->Unit = {}) {
    var reportKind by rememberSaveable { mutableStateOf("spending") }
    Choice(tr("Report","التقرير"),reportKind,listOf("spending" to tr("Income & spending","الدخل والإنفاق"),"balances" to tr("Balance history","تاريخ الأرصدة"))){reportKind=it}
    val today=LocalDate.now(s.homeZone());val ar=LocalArabic.current
    var from by rememberSaveable { mutableStateOf(today.withDayOfMonth(1).toString()) };var through by rememberSaveable { mutableStateOf(today.toString()) }
    var account by rememberSaveable { mutableStateOf("") };var category by rememberSaveable { mutableStateOf("") };var count by rememberSaveable(from,through,account,category) { mutableIntStateOf(50) }
    val currency=Currency.valueOf(s.setting("currency","EGP"))
    var tag by rememberSaveable { mutableStateOf("") };val tags=s.entries.flatMap { s.tags(it.id) }.distinctBy(EntryTags::key).sorted()
    var filtersExpanded by rememberSaveable { mutableStateOf(false) }
    val scope=runCatching { ReportScope(LocalDate.parse(Digits.normalize(from)),LocalDate.parse(Digits.normalize(through)),account.ifBlank { null },category.ifBlank { null }).also { require(java.time.temporal.ChronoUnit.DAYS.between(it.from,it.through)<=3660) } }.getOrNull()
    val showFilters=filtersExpanded||scope==null||reportKind=="balances"
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        if(scope!=null)Text("${scope.from} · ${scope.through}",style=MaterialTheme.typography.bodySmall.copy(textDirection=TextDirection.Ltr),color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.weight(1f).testTag("report-period"))
        if(reportKind=="spending")TextButton(colors=readableTextButtonColors(),enabled=scope!=null,onClick={filtersExpanded=!filtersExpanded},modifier=Modifier.testTag("report-filters").semantics { stateDescription=if(showFilters){if(ar)"موسعة"else"Expanded"}else{if(ar)"مطوية"else"Collapsed"} }) { Text(if(showFilters)tr("Hide filters","إخفاء الفلاتر")else tr("Filters","الفلاتر")) }
    }
    if(reportKind=="spending") {
        val activeFilters=listOfNotNull(s.userAccounts().firstOrNull { it.id==account }?.let { it.name+" · "+it.currency },s.categoryRows().firstOrNull { it.id==category }?.let { categoryName(it,ar) },tag.takeIf { it.isNotBlank() })
        if(activeFilters.isNotEmpty())Text(activeFilters.joinToString(" · "),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.testTag("report-active-filters"))
    }
    if(showFilters) {
        DateField(tr("From · YYYY-MM-DD","من · سنة-شهر-يوم"),from,{from=it});DateField(tr("Through · YYYY-MM-DD","حتى · سنة-شهر-يوم"),through,{through=it})
        Choice(tr("Account","الحساب"),account,listOf("" to tr("All accounts","كل الحسابات"))+s.userAccounts().map { it.id to (it.name+" · "+it.currency) }){account=it}
        if(reportKind=="spending")Choice(tr("Category","الفئة"),category,listOf("" to tr("All categories","كل الفئات"))+categoryOptions(s,true)){category=it}
        if(reportKind=="spending"&&tags.isNotEmpty())Choice(tr("Tag","الوسم"),tag,listOf("" to tr("All tags","كل الوسوم"))+tags.map { it to it }){tag=it}
    }
    if(scope==null){Notice(tr("Enter a valid date range of up to ten years.","أدخل فترة تاريخ صحيحة لا تتجاوز عشر سنوات."));return}
    if(reportKind=="balances"){BalanceHistorySection(s,scope.from,scope.through,account);return}
    val reportEntries=EntryTags.select(s.entries,s::tags,tag)
    val accounts=s.accounts.map { it.domain() };val snapshots=s.fxSnapshots()
    val selected=reportEntries.filter { e->val day=e.occurredAt.atZone(s.homeZone()).toLocalDate();day in scope.from..scope.through&&(scope.accountId==null||e.postings.any { it.accountId==scope.accountId })&&(scope.categoryId==null||e.postings.any { it.categoryId==scope.categoryId||it.accountId=="${scope.categoryId}:${it.currency}" }) }
    val income=FinancialReports.total(accounts,reportEntries,snapshots,AccountType.INCOME,currency,scope,s.homeZone())
    val expense=FinancialReports.total(accounts,reportEntries,snapshots,AccountType.EXPENSE,currency,scope,s.homeZone())
    val complete=income.complete&&expense.complete
    SurfaceCard {
        listOf(Triple(tr("Income","الدخل"),income.amount.minor,MaterialTheme.colorScheme.secondary),Triple(tr("Expenses after refunds","المصروفات بعد الاستردادات"),expense.amount.minor,MaterialTheme.colorScheme.error),Triple(tr("Income less expenses","الدخل ناقص المصروفات"),Math.subtractExact(income.amount.minor,expense.amount.minor),MaterialTheme.colorScheme.onSurface)).forEachIndexed { i,(label,value,color)->
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants=true){},verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Text(label,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.weight(1f))
                Text(money(value,currency),style=MaterialTheme.typography.titleLarge,color=color,textAlign=TextAlign.End,modifier=Modifier.weight(1f).testTag("report-amount-$i"))
            }
        }
        Caption(tr("Transaction-date rates · transfers and opening balances excluded.","أسعار تاريخ المعاملة · التحويلات والأرصدة الافتتاحية مستبعدة."))
        if(!complete)Notice(tr("Incomplete · some historical rates are missing. Do not treat this as a complete total.","غير مكتمل · بعض الأسعار التاريخية مفقودة. لا تعتبره إجمالياً كاملاً."))
    }
    val data=s.categoryRows().filter { category.isBlank()||it.id==category }.map { c->c to FinancialReports.total(accounts,reportEntries,snapshots,AccountType.EXPENSE,currency,scope.copy(categoryId=c.id),s.homeZone()) }.filter { it.second.amount.minor!=0L }.sortedByDescending { it.second.amount.minor }
    val sum=data.filter { it.second.amount.minor>0 }.sumOf { it.second.amount.minor }
    Title(tr("Spending by category","المصروفات حسب الفئة"))
    val chartSurface=MaterialTheme.colorScheme.background.toArgb()
    if(sum>0)Canvas(Modifier.fillMaxWidth().height(180.dp).testTag("category-chart-reports")) {
        val stroke=minOf(32f,size.width,size.height)
        var start=-90f;val diameter=minOf(size.width,size.height)-stroke;val offset=androidx.compose.ui.geometry.Offset((size.width-diameter)/2,(size.height-diameter)/2)
        data.filter { it.second.amount.minor>0 }.forEach { (c,total)->val sweep=(total.amount.minor.toDouble()/sum*360).toFloat();drawArc(Color(ChartColors.visible(android.graphics.Color.parseColor(c.accent),chartSurface)),start,sweep,false,topLeft=offset,size=androidx.compose.ui.geometry.Size(diameter,diameter),style=androidx.compose.ui.graphics.drawscope.Stroke(stroke));start+=sweep }
    }
    if(data.isEmpty())Caption(tr("No expenses in this scope.","لا توجد مصروفات في هذا النطاق."))
    data.forEach { (c,total)->SurfaceCard {
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(value=category==c.id,role=Role.Checkbox,onValueChange={category=if(it)c.id else ""}),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
            CategoryIcon(c,s);Column(Modifier.weight(1f)){Text(categoryName(c,ar));Text(money(total.amount.minor,currency))};Checkbox(checked=category==c.id,onCheckedChange=null)
        }
        if(total.amount.minor>0&&sum>0)Caption("${BigDecimal.valueOf(total.amount.minor).multiply(BigDecimal(100)).divide(BigDecimal.valueOf(sum),1,RoundingMode.HALF_EVEN)}%")
        if(!total.complete)Caption(tr("Historical rate missing","سعر تاريخي مفقود"))
    } }
    Title(tr("Monthly income & spending","الدخل والإنفاق الشهري"))
    val months=generateSequence(YearMonth.from(scope.from)){it.plusMonths(1)}.takeWhile { it<=YearMonth.from(scope.through) }.toList()
    val trend=months.map { month->
        val range=scope.copy(from=maxOf(scope.from,month.atDay(1)),through=minOf(scope.through,month.atEndOfMonth()))
        Triple(month,FinancialReports.total(accounts,reportEntries,snapshots,AccountType.INCOME,currency,range,s.homeZone()),FinancialReports.total(accounts,reportEntries,snapshots,AccountType.EXPENSE,currency,range,s.homeZone()))
    }
    val values=trend.flatMap { listOf(it.second.amount.minor.toDouble(),it.third.amount.minor.toDouble()) }
    val minimum=minOf(0.0,values.minOrNull()?:0.0);val maximum=maxOf(0.0,values.maxOrNull()?:0.0)
    Caption(tr("Bars start at zero. Refunds can make net spending negative. Exact amounts are shown beside each series.","تبدأ الأعمدة من الصفر. قد تجعل الاستردادات صافي الإنفاق سالباً. تظهر القيم الدقيقة مع كل سلسلة."))
    trend.forEach { (month,inc,spent)->SurfaceCard {
        Text(reportMonthName(month,ar))
        CashflowBar(tr("Income","الدخل"),inc,currency,minimum,maximum,MaterialTheme.colorScheme.secondary)
        CashflowBar(tr("Net spending","صافي الإنفاق"),spent,currency,minimum,maximum,MaterialTheme.colorScheme.error)
    } }
    val reportScopeLabels=listOf(
        tr("Account: ","الحساب: ")+(if(account.isBlank())tr("All accounts","كل الحسابات")else s.userAccounts().firstOrNull { it.id==account }?.name?:account),
        tr("Category: ","الفئة: ")+(if(category.isBlank())tr("All categories","كل الفئات")else s.categoryRows().firstOrNull { it.id==category }?.let { categoryName(it,ar) }?:category),
        tr("Tag: ","الوسم: ")+(tag.ifBlank { if(ar)"كل الوسوم"else"All tags" }),
        tr("Records: ","السجلات: ")+selected.size
    )
    reportScopeLabels.forEach { Caption(it) }
    val title=if(ar)"تقرير SaldoVault"else"SaldoVault report"
    Button(onClick={
        val lines=mutableListOf(title,"\u2066${scope.from}\u2069 — \u2066${scope.through}\u2069",if(ar)"العملة: $currency"else"Currency: $currency",if(complete)""else if(ar)"تحذير: التقرير غير مكتمل"else"Warning: incomplete historical conversion")
        lines+=reportScopeLabels
        lines+=if(ar)"الدخل: ${money(income.amount.minor,currency)}"else"Income: ${money(income.amount.minor,currency)}"
        lines+=if(ar)"المصروفات: ${money(expense.amount.minor,currency)}"else"Expenses: ${money(expense.amount.minor,currency)}"
        lines+=data.map { (c,total)->categoryName(c,ar)+": "+money(total.amount.minor,currency) }
        lines+=trend.map { (month,inc,spent)->reportMonthName(month,ar)+" · "+(if(ar)"الدخل: "else"Income: ")+money(inc.amount.minor,currency)+" · "+(if(ar)"الإنفاق: "else"Spending: ")+money(spent.amount.minor,currency) }
        lines+=if(ar)"تفاصيل المعاملات"else"Transaction details"
        selected.forEach { e->lines+="\u2066${e.occurredAt.atZone(s.homeZone()).toLocalDate()}\u2069 · "+entryDisplayNote(e,ar);e.postings.filter { p->s.userAccounts().any { it.id==p.accountId } }.forEach { p->lines+=(s.accounts.first { it.id==p.accountId }.name+": "+money(p.signedMinor,p.currency)) } }
        activity.printReport(title,lines,ar)
    }){Text(tr("Print / save report as PDF","طباعة / حفظ التقرير PDF"))}
    Title(tr("Transactions in this report","المعاملات في هذا التقرير"))
    selected.take(count).forEach { e->EntryCard(s,e){onEntry(e.id)} }
    if(selected.size>count)OutlinedButton(onClick={count+=50}){Text(tr("Show 50 more","عرض ٥٠ أخرى"))}
}

@Composable private fun CashflowBar(label:String,total:ReportTotal,currency:Currency,minimum:Double,maximum:Double,color:Color) {
    Text(label+" · "+money(total.amount.minor,currency))
    if(!total.complete)Caption(tr("Incomplete historical conversion","تحويل تاريخي غير مكتمل"))
    val axis=MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.fillMaxWidth().height(16.dp)) {
        val range=(maximum-minimum).takeIf { it>0 }?:1.0
        val zero=((-minimum)/range*size.width).toFloat();val point=((total.amount.minor.toDouble()-minimum)/range*size.width).toFloat()
        drawLine(axis,androidx.compose.ui.geometry.Offset(zero,0f),androidx.compose.ui.geometry.Offset(zero,size.height),2f)
        drawRect(color,androidx.compose.ui.geometry.Offset(minOf(zero,point),2f),androidx.compose.ui.geometry.Size(kotlin.math.abs(point-zero),size.height-4f))
    }
}
