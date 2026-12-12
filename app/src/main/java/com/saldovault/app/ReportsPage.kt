package com.saldovault.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.math.BigInteger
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
    val accountingMonth=LedgerPeriods.monthFor(today,s.monthStart());val initialBounds=LedgerPeriods.bounds(accountingMonth,s.monthStart())
    var from by rememberSaveable { mutableStateOf(initialBounds.start.toString()) };var through by rememberSaveable { mutableStateOf(today.toString()) }
    var reportMonth by rememberSaveable { mutableStateOf(accountingMonth.toString()) }
    var rangeMode by rememberSaveable { mutableStateOf("monthly") }
    var breakdown by rememberSaveable { mutableStateOf("expense") }
    var account by rememberSaveable { mutableStateOf("") };var category by rememberSaveable { mutableStateOf("") };var count by rememberSaveable(from,through,account,category) { mutableIntStateOf(50) }
    val currency=Currency.valueOf(s.setting("currency","EGP"))
    var tag by rememberSaveable { mutableStateOf("") }
    val tags by produceState(emptyList<String>(),s.entries,s.documents) {
        value=withContext(Dispatchers.Default) { s.entries.flatMap { s.tags(it.id) }.distinctBy(EntryTags::key).sorted() }
    }
    var filtersExpanded by rememberSaveable { mutableStateOf(false) }
    val scope=runCatching { ReportScope(LocalDate.parse(Digits.normalize(from)),LocalDate.parse(Digits.normalize(through)),account.ifBlank { null },category.ifBlank { null }).also { require(java.time.temporal.ChronoUnit.DAYS.between(it.from,it.through)<=3660) } }.getOrNull()
    val showFilters=filtersExpanded||scope==null||reportKind=="balances"
    fun selectMonth(month:YearMonth,mode:String) {
        reportMonth=month.toString();val bounds=LedgerPeriods.bounds(month,s.monthStart())
        val start=if(mode=="yearly")LedgerPeriods.bounds(YearMonth.of(month.year,1),s.monthStart()).start else bounds.start
        val end=if(mode=="yearly")LedgerPeriods.bounds(YearMonth.of(month.year,12),s.monthStart()).endInclusive else bounds.endInclusive
        from=start.toString();through=end.toString()
    }
    if(reportKind=="spending") {
        Choice(tr("Period","الفترة"),rangeMode,listOf("monthly" to tr("Monthly","شهري"),"yearly" to tr("Yearly","سنوي"),"custom" to tr("Custom dates","تواريخ مخصصة"))){ mode->rangeMode=mode;if(mode=="custom")filtersExpanded=true else selectMonth(YearMonth.parse(reportMonth),mode) }
        if(rangeMode!="custom")Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            val month=YearMonth.parse(reportMonth)
            IconButton(onClick={selectMonth(if(rangeMode=="yearly")month.minusYears(1)else month.minusMonths(1),rangeMode)}){Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft,tr("Previous period","الفترة السابقة"))}
            Text(if(rangeMode=="yearly")month.year.toString()else reportMonthName(month,ar),style=MaterialTheme.typography.titleLarge,textAlign=TextAlign.Center,modifier=Modifier.weight(1f).testTag("report-month"))
            IconButton(onClick={selectMonth(if(rangeMode=="yearly")month.plusYears(1)else month.plusMonths(1),rangeMode)}){Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,tr("Next period","الفترة التالية"))}
        }
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        if(scope!=null)Text("${scope.from} · ${scope.through}",style=MaterialTheme.typography.bodySmall.copy(textDirection=TextDirection.Ltr),color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.weight(1f).testTag("report-period"))
        if(reportKind=="spending")TextButton(colors=readableTextButtonColors(),enabled=scope!=null,onClick={filtersExpanded=!filtersExpanded},modifier=Modifier.testTag("report-filters").semantics { stateDescription=if(showFilters){if(ar)"موسعة"else"Expanded"}else{if(ar)"مطوية"else"Collapsed"} }) { Text(if(showFilters)tr("Hide filters","إخفاء الفلاتر")else tr("Filters","الفلاتر")) }
    }
    if(reportKind=="spending") {
        val activeFilters=listOfNotNull(s.userAccounts().firstOrNull { it.id==account }?.let { it.name+" · "+it.currency },categoryLabel(s,category,ar).takeIf { category.isNotBlank() },tag.takeIf { it.isNotBlank() })
        if(activeFilters.isNotEmpty())Text(activeFilters.joinToString(" · "),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.testTag("report-active-filters"))
    }
    if(account.isNotBlank() || category.isNotBlank() || tag.isNotBlank() || rangeMode=="custom") {
        TextButton(modifier=Modifier.testTag("report-reset"),onClick={
            account="";category="";tag="";rangeMode="monthly";filtersExpanded=false
            reportMonth=accountingMonth.toString();from=initialBounds.start.toString();through=today.toString()
        }){Text(tr("Reset to this month","العودة للشهر الحالي"))}
    }
    if(showFilters) {
        DateField(tr("From · YYYY-MM-DD","من · سنة-شهر-يوم"),from,{from=it;rangeMode="custom"});DateField(tr("Through · YYYY-MM-DD","حتى · سنة-شهر-يوم"),through,{through=it;rangeMode="custom"})
        Choice(tr("Account","الحساب"),account,listOf("" to tr("All accounts","كل الحسابات"))+s.userAccounts().map { it.id to (it.name+" · "+it.currency) }){account=it}
        if(reportKind=="spending")Choice(tr("Category","الفئة"),category,listOf("" to tr("All categories","كل الفئات"),"income" to tr("Uncategorized income","دخل غير مصنف"))+categoryOptions(s,true)+IncomeCategories.read(s).map { it.id to it.name }){category=it}
        if(reportKind=="spending"&&tags.isNotEmpty())Choice(tr("Tag","الوسم"),tag,listOf("" to tr("All tags","كل الوسوم"))+tags.map { it to it }){tag=it}
    }
    if(scope==null){Notice(tr("Enter a valid date range of up to ten years.","أدخل فترة تاريخ صحيحة لا تتجاوز عشر سنوات."));return}
    if(reportKind=="balances"){BalanceHistorySection(s,scope.from,scope.through,account);return}
    val zone=s.homeZone()
    val input=remember(s.entries,s.documents,s.accounts,scope,tag,currency) { Any() }
    val loadingResult by produceState<Pair<Any,Result<SpendingReport>>?>(null,input) {
        value=input to withContext(Dispatchers.Default) {
            runCatching {
                val reportEntries=EntryTags.select(s.entries,s::tags,tag)
                val selected=reportEntries.filter { entry->
                    entry.occurredAt.atZone(zone).toLocalDate() in scope.from..scope.through&&
                        (scope.accountId==null||entry.postings.any { it.accountId==scope.accountId })&&
                        (scope.categoryId==null||entry.postings.any { it.categoryId==scope.categoryId||it.accountId=="${scope.categoryId}:${it.currency}" })
                }
                val summary=FinancialReports.spendingSummary(s.accounts.map { it.domain() },reportEntries,s.fxSnapshots(),currency,scope,zone,s.monthStart())
                SpendingReport(selected,summary)
            }
        }
    }
    val result=loadingResult?.takeIf { it.first===input }?.second
    if(result==null) {
        Caption(tr("Calculating report…","جارٍ حساب التقرير…"))
        return
    }
    val report=result.getOrElse {
        Notice(tr("This range could not be calculated. Choose a shorter date range.","تعذر حساب هذه الفترة. اختر فترة أقصر."))
        return
    }
    val selected=report.entries
    val summary=report.summary
    val income=summary.totals.income
    val expense=summary.totals.expense
    val complete=income.complete&&expense.complete
    SurfaceCard {
        listOf(Triple(tr("Income","الدخل"),BigInteger.valueOf(income.amount.minor),incomeColor(s)),Triple(tr("Expenses after refunds","المصروفات بعد الاستردادات"),BigInteger.valueOf(expense.amount.minor),expenseColor(s)),Triple(tr("Income less expenses","الدخل ناقص المصروفات"),BigInteger.valueOf(income.amount.minor)-BigInteger.valueOf(expense.amount.minor),MaterialTheme.colorScheme.onSurface)).forEachIndexed { i,(label,value,color)->
            if(i==2)HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.45f))
            ValueLine(label,money(value,currency),color=color,valueModifier=Modifier.testTag("report-amount-$i"),emphasized=i==2)
        }
        Caption(tr("Transaction-date rates · transfers and opening balances excluded.","أسعار تاريخ المعاملة · التحويلات والأرصدة الافتتاحية مستبعدة."))
        if(!complete)Notice(tr("Incomplete · some historical rates are missing. Do not treat this as a complete total.","غير مكتمل · بعض الأسعار التاريخية مفقودة. لا تعتبره إجمالياً كاملاً."))
    }
    val selectedKind=breakdown=="income"
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        FilterChip(selected=selectedKind,onClick={breakdown="income";category=""},label={Text(tr("Income","الدخل"))},modifier=Modifier.weight(1f).testTag("report-income-tab"))
        FilterChip(selected=!selectedKind,onClick={breakdown="expense";category=""},label={Text(tr("Expenses","المصروفات"))},modifier=Modifier.weight(1f).testTag("report-expense-tab"))
    }
    val categoryRows=s.categoryRows().associateBy { it.id }
    val incomeNames=IncomeCategories.read(s).associate { it.id to it.name }
    val breakdownMap=if(selectedKind)summary.byIncomeCategory else summary.byCategory
    val data=breakdownMap.entries.filter { it.value.amount.minor!=0L||!it.value.complete }.sortedByDescending { it.value.amount.minor }
    val sum=data.sumOf { (_,total)->BigInteger.valueOf(total.amount.minor.coerceAtLeast(0)) }
    Title(if(selectedKind)tr("Income by category","الدخل حسب الفئة")else tr("Spending by category","المصروفات حسب الفئة"))
    val chartSurface=MaterialTheme.colorScheme.background.toArgb()
    val palette=listOf(0xFF208578,0xFF607EBB,0xFFE0A552,0xFFB56D9C,0xFF7F9F58,0xFFB77C54,0xFF7786B1)
    val categoryColors=data.mapIndexed { i,(id,_)->id to Color(ChartColors.visible(categoryRows[id]?.let { android.graphics.Color.parseColor(it.accent) }?:palette[i%palette.size].toInt(),chartSurface)) }.toMap()
    val displayedTotal=if(selectedKind)income else expense
    if(sum.signum()>0)Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.fillMaxWidth().height(164.dp).testTag("category-chart-reports")) {
            val stroke=minOf(22.dp.toPx(),size.width/5,size.height/5)
            var start=-90f;val diameter=minOf(size.width,size.height)-stroke;val offset=androidx.compose.ui.geometry.Offset((size.width-diameter)/2,(size.height-diameter)/2)
            data.filter { it.value.amount.minor>0 }.forEach { (id,total)->val sweep=(total.amount.minor.toDouble()/sum.toDouble()*360).toFloat();drawArc(categoryColors.getValue(id),start,sweep,false,topLeft=offset,size=androidx.compose.ui.geometry.Size(diameter,diameter),style=androidx.compose.ui.graphics.drawscope.Stroke(stroke));start+=sweep }
        }
        Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.fillMaxWidth()) {
            Caption(if(selectedKind)tr("Income","الدخل")else tr("Net spending","صافي الإنفاق"))
            Text(money(displayedTotal.amount.minor,currency),style=MaterialTheme.typography.titleSmall,textAlign=TextAlign.Center)
        }
    }
    if(data.isEmpty())EmptyPanel(R.drawable.lc_chart_no_axes_combined,if(selectedKind)tr("No income in this scope.","لا يوجد دخل في هذا النطاق.")else tr("No expenses in this scope.","لا توجد مصروفات في هذا النطاق."))
    data.forEach { (id,total)->
        val label=categoryRows[id]?.let { categoryName(it,ar) } ?: incomeNames[id] ?: categoryLabel(s,id,ar)
        val share=if(total.amount.minor>0&&sum.signum()>0)"${BigDecimal.valueOf(total.amount.minor).multiply(BigDecimal(100)).divide(BigDecimal(sum),1,RoundingMode.HALF_EVEN)}%"else null
        SurfaceCard {
            Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(value=category==id,role=Role.Checkbox,onValueChange={category=if(it)id else ""}),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
                Surface(shape=androidx.compose.foundation.shape.RoundedCornerShape(6.dp),color=categoryColors.getValue(id)) { Box(Modifier.size(12.dp)) }
                categoryRows[id]?.let { CategoryIcon(it,s) }
                Column(Modifier.weight(1f)) {Text(label,style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.SemiBold);if(share!=null)Caption(share)}
                Text(money(total.amount.minor,currency),style=MaterialTheme.typography.titleSmall,textAlign=TextAlign.End,modifier=Modifier.weight(1f))
                Checkbox(checked=category==id,onCheckedChange=null)
            }
            if(!total.complete)Caption(tr("Historical rate missing","سعر تاريخي مفقود"))
        }
    }
    if(data.any { it.value.amount.minor<0 })Caption(tr("Percentages use positive category totals; negative corrections and refunds remain listed separately.","تستخدم النسب إجماليات الفئات الموجبة؛ تبقى التصحيحات والاستردادات السالبة معروضة بشكل منفصل."))
    Title(tr("Monthly income & spending","الدخل والإنفاق الشهري"))
    val months=generateSequence(LedgerPeriods.monthFor(scope.from,s.monthStart())){it.plusMonths(1)}.takeWhile { it<=LedgerPeriods.monthFor(scope.through,s.monthStart()) }.toList()
    val zero=ReportTotal(Money(0,currency),true)
    val trend=months.map { month->
        val totals=summary.byMonth[month]
        Triple(month,totals?.income?:zero,totals?.expense?:zero)
    }
    val values=trend.flatMap { listOf(it.second.amount.minor.toDouble(),it.third.amount.minor.toDouble()) }
    val minimum=minOf(0.0,values.minOrNull()?:0.0);val maximum=maxOf(0.0,values.maxOrNull()?:0.0)
    Caption(tr("Bars start at zero. Refunds can make net spending negative. Exact amounts are shown beside each series.","تبدأ الأعمدة من الصفر. قد تجعل الاستردادات صافي الإنفاق سالباً. تظهر القيم الدقيقة مع كل سلسلة."))
    trend.forEach { (month,inc,spent)->SurfaceCard {
        Text(reportMonthName(month,ar))
        CashflowBar(tr("Income","الدخل"),inc,currency,minimum,maximum,incomeColor(s))
        CashflowBar(tr("Net spending","صافي الإنفاق"),spent,currency,minimum,maximum,expenseColor(s))
    } }
    val reportScopeLabels=listOf(
        tr("Account: ","الحساب: ")+(if(account.isBlank())tr("All accounts","كل الحسابات")else s.userAccounts().firstOrNull { it.id==account }?.name?:account),
        tr("Category: ","الفئة: ")+(if(category.isBlank())tr("All categories","كل الفئات")else categoryLabel(s,category,ar)),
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
        lines+=summary.byCategory.entries.map { (id,total)->categoryLabel(s,id,ar)+": "+money(total.amount.minor,currency) };lines+=summary.byIncomeCategory.entries.map { (id,total)->categoryLabel(s,id,ar)+": "+money(total.amount.minor,currency) }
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

private data class SpendingReport(val entries:List<JournalEntry>,val summary:SpendingSummary)

private fun categoryLabel(s:VaultState,id:String,arabic:Boolean):String = s.categoryRows().firstOrNull { it.id==id }?.let { categoryName(it,arabic) } ?: IncomeCategories.read(s).firstOrNull { it.id==id }?.name ?: if(id=="income")trDeviceMessage(arabic,"Uncategorized income","دخل غير مصنف")else id
