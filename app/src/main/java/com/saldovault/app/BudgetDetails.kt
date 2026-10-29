package com.saldovault.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.unit.dp
import com.saldovault.app.data.*
import com.saldovault.app.integration.BudgetPlans
import com.saldovault.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.*

@Composable internal fun BudgetDetails(s:VaultState,id:String,close:()->Unit) {
    val row=s.docs("budgets").firstOrNull { it.id==id }?:return
    val j=remember(row.payload){JSONObject(row.payload)};val currency=Currency.valueOf(j.getString("currency"))
    val zone=s.homeZone();val today=LocalDate.now(zone);val start=BudgetPlans.start(row);val now=YearMonth.from(today)
    var selected by rememberSaveable(id){mutableStateOf(maxOf(start,now).toString())}
    val month=YearMonth.parse(selected);val months=generateSequence(start){it.plusMonths(1)}.takeWhile { it<=maxOf(start,now) }.toList()
    val rates=remember(s.documents){s.fxSnapshots()}
    val data by produceState<Pair<List<BudgetPeriod>,List<Pair<LocalDate,ReportTotal>>>?>(null,row,s.entries,s.accounts,rates,selected,zone) {
        value=null
        value=withContext(Dispatchers.Default) {
            val history=BudgetPlans.periods(s,row,maxOf(start,now));val through=minOf(today,month.atEndOfMonth())
            val accounts=s.accounts.map { it.domain() }
            val daily=generateSequence(month.atDay(1)){it.plusDays(1)}.takeWhile { it<=through }.map { day->day to FinancialReports.total(accounts,s.entries,rates,AccountType.EXPENSE,currency,ReportScope(month.atDay(1),day,j.optional("account"),j.optional("category")),zone) }.toList()
            history to daily
        }
    }
    // Observe completion in the dialog owner so its content receives the new result.
    val result=data
    AlertDialog(modifier=Modifier.semantics { paneTitle="" },onDismissRequest=close,title={DialogHeading(j.getString("name"))},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Choice(tr("Month","الشهر"),selected,months.asReversed().map { it.toString() to it.toString() }){selected=it}
        if(result==null)LinearProgressIndicator(Modifier.fillMaxWidth())else {
            val (history,daily)=result;val period=history.first { it.month==month }
            Text(tr("Monthly target: ","الهدف الشهري: ")+money(period.target,currency));Text(tr("Unused funds carried: ","المتبقي المرحل: ")+money(period.carried,currency));Text(tr("Budget allowance: ","المتاح للميزانية: ")+money(period.available,currency))
            val spent=daily.lastOrNull()?.second
            if(spent!=null)Text(tr("Net spending: ","صافي الإنفاق: ")+money(spent.amount.minor,currency))
            if(spent?.complete==true&&period.complete&&spent.amount.minor>period.available)Text(tr("Over budget by ","تجاوز الميزانية بـ ")+money(Math.subtractExact(spent.amount.minor,period.available),currency),color=MaterialTheme.colorScheme.error)
            if(!period.complete||daily.any { !it.second.complete })Notice(tr("Incomplete historical conversion. Gaps and partial totals must not be treated as a complete allowance or spending history.","تحويل تاريخي غير مكتمل. لا تعتبر الفجوات والإجماليات الجزئية تاريخاً كاملاً للمتاح أو الإنفاق."))
            if(daily.isEmpty())Caption(tr("This budget starts in ","تبدأ هذه الميزانية في ")+start)else {
                val complete=daily.filter { it.second.complete };val values=complete.map { it.second.amount.minor.toDouble() }+if(period.complete)listOf(period.available.toDouble())else emptyList()
                val low=minOf(0.0,values.minOrNull()?:0.0);val high=maxOf(0.0,values.maxOrNull()?:0.0);val span=(high-low).takeIf { it>0 }?:1.0
                val spending=MaterialTheme.colorScheme.error;val allowance=MaterialTheme.colorScheme.primary;val axis=MaterialTheme.colorScheme.onSurfaceVariant
                Text(tr("Cumulative spending","الإنفاق التراكمي"),color=spending);Caption(tr("Solid: actual net spending · dashed: budget allowance","متصل: صافي الإنفاق الفعلي · متقطع: المتاح للميزانية"))
                Canvas(Modifier.fillMaxWidth().height(180.dp)) {
                    fun y(n:Double)=(size.height-14-(n-low)/span*(size.height-28)).toFloat()
                    fun point(index:Int,n:Long)=Offset(10+(size.width-20)*index/maxOf(1,daily.lastIndex),y(n.toDouble()))
                    drawLine(axis,Offset(10f,y(0.0)),Offset(size.width-10,y(0.0)),1f)
                    if(period.complete)drawLine(allowance,Offset(10f,y(period.available.toDouble())),Offset(size.width-10,y(period.available.toDouble())),3f,pathEffect=PathEffect.dashPathEffect(floatArrayOf(10f,8f)))
                    daily.zipWithNext().forEachIndexed { index,(a,b)->if(a.second.complete&&b.second.complete)drawLine(spending,point(index,a.second.amount.minor),point(index+1,b.second.amount.minor),4f) }
                    if(daily.size==1&&daily[0].second.complete)drawCircle(spending,5f,point(0,daily[0].second.amount.minor))
                }
                Caption(daily.first().first.toString()+" — "+daily.last().first)
                Caption(tr("Only posted spending through today is shown; refunds can reduce the curve. Missing rates produce gaps.","تظهر المصروفات المسجلة حتى اليوم فقط؛ قد تقلل الاستردادات المنحنى. الأسعار المفقودة تُظهر فجوات."))
                HelpDetails(tr("Daily cumulative spending values","قيم الإنفاق التراكمي اليومية")) {
                    daily.forEach { (date,total)->
                        Text(date.toString()+" · "+money(total.amount.minor,currency))
                        if(!total.complete)Caption(tr("Partial total · historical rate missing","إجمالي جزئي · سعر تاريخي مفقود"))
                    }
                }
            }
            Text(tr("Monthly history","التاريخ الشهري"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
            history.asReversed().take(24).forEach { p->HorizontalDivider();Text(p.month.toString());Text(tr("Spent / allowance: ","الإنفاق / المتاح: ")+money(p.spent,currency)+" / "+money(p.available,currency));if(!p.complete)Caption(tr("Incomplete","غير مكتمل")) }
        }
    }},confirmButton={TextButton(onClick=close){Text(tr("Done","تم"))}})
}
