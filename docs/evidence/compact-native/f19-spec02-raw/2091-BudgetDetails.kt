package com.saldovault.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.saldovault.app.data.*
import com.saldovault.app.integration.BudgetPlans
import com.saldovault.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.*
import kotlin.math.roundToInt

@Composable private fun BudgetSourceButton(label:String,tag:String,modifier:Modifier=Modifier,open:()->Unit) {
    val color=MaterialTheme.colorScheme.primary.toArgb();val ripple=MaterialTheme.colorScheme.primary.copy(alpha=0.12f).toArgb()
    val style=MaterialTheme.typography.labelLarge;val font=if(LocalArabic.current)R.font.noto_arabic_600 else R.font.manrope_600
    val direction=if(LocalLayoutDirection.current==LayoutDirection.Rtl)android.view.View.LAYOUT_DIRECTION_RTL else android.view.View.LAYOUT_DIRECTION_LTR
    // Native views expose the public accessibility-focus action needed when this source dialog returns.
    AndroidView(modifier=modifier.heightIn(min=48.dp).testTag(tag),factory={context->
        android.widget.Button(context,null,android.R.attr.borderlessButtonStyle).apply {
            isAllCaps=false;setSingleLine(false);maxLines=Int.MAX_VALUE;includeFontPadding=false;letterSpacing=0f
            minimumWidth=(48*resources.displayMetrics.density).roundToInt();minimumHeight=minimumWidth
            val horizontal=(12*resources.displayMetrics.density).roundToInt();val vertical=(8*resources.displayMetrics.density).roundToInt()
            setPadding(horizontal,vertical,horizontal,vertical);stateListAnimator=null
        }
    },update={button->
        button.tag=tag;if(button.text.toString()!=label)button.text=label
        button.setTextColor(color);button.typeface=button.resources.getFont(font)
        button.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,style.fontSize.value)
        button.setLineHeight(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,style.lineHeight.value,button.resources.displayMetrics).roundToInt())
        button.layoutDirection=direction
        button.background=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(ripple),null,android.graphics.drawable.ColorDrawable(android.graphics.Color.WHITE))
        button.setOnClickListener {button.requestFocus();open()}
    })
}

@Composable private fun BudgetEntryButton(s:VaultState,entry:JournalEntry,open:()->Unit) {
    val tag="budget-entry:${entry.id}";val accounts=s.userAccounts().associateBy {it.id}
    val category=s.categoryRows().firstOrNull {c->entry.postings.any {it.accountId.startsWith("${c.id}:")}}
    val label=(entry.postings.filter {it.accountId in accounts}.flatMap {listOf(money(it.signedMinor,it.currency,true),accountDisplayName(s,it.accountId,LocalArabic.current))}+listOfNotNull(category?.let {categoryName(it,LocalArabic.current)},entry.occurredAt.atZone(s.homeZone()).toLocalDate().toString(),entryDisplayNote(entry,LocalArabic.current))).joinToString("\n")
    val ripple=MaterialTheme.colorScheme.primary.copy(alpha=0.12f).toArgb()
    Box(Modifier.fillMaxWidth().heightIn(min=48.dp).testTag(tag)) {
        Box(Modifier.clearAndSetSemantics { }) {EntryCard(s,entry)}
        // Keep the house card's paint; one native action owns its complete reader label and return focus.
        AndroidView(modifier=Modifier.matchParentSize(),factory={context->
            android.widget.Button(context,null,android.R.attr.borderlessButtonStyle).apply {stateListAnimator=null;setPadding(0,0,0,0)}
        },update={button->
            button.tag=tag;button.contentDescription=label
            button.background=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(ripple),null,android.graphics.drawable.ColorDrawable(android.graphics.Color.WHITE))
            button.setOnClickListener {button.requestFocus();open()}
        })
    }
}

@Composable internal fun BudgetDetails(s:VaultState,id:String,onEntry:(String)->Unit,close:()->Unit) {
    val row=s.docs("budgets").firstOrNull { it.id==id }?:return
    val j=remember(row.payload){JSONObject(row.payload)};val currency=Currency.valueOf(j.getString("currency"))
    val zone=s.homeZone();val today=LocalDate.now(zone);val start=BudgetPlans.start(row);val now=YearMonth.from(today)
    var selected by rememberSaveable(id){mutableStateOf(maxOf(start,now).toString())}
    val month=YearMonth.parse(selected);val months=generateSequence(start){it.plusMonths(1)}.takeWhile { it<=maxOf(start,now) }.toList()
    var matchingThrough by rememberSaveable(id,selected){mutableStateOf<String?>(null)}
    var returnSource by rememberSaveable(id,selected){mutableStateOf<String?>(null)}
    var returnScroll by rememberSaveable(id,selected){mutableIntStateOf(0)}
    var returnEntry by rememberSaveable(id,selected,matchingThrough){mutableStateOf<String?>(null)}
    var returnEntryScroll by rememberSaveable(id,selected,matchingThrough){mutableIntStateOf(0)}
    var dailyExpanded by rememberSaveable(id,selected){mutableStateOf(false)}
    var count by rememberSaveable(id,selected,matchingThrough){mutableIntStateOf(50)}
    var retry by remember { mutableIntStateOf(0) }
    val overviewScroll=rememberScrollState();val entriesScroll=key(selected,matchingThrough){rememberScrollState()}
    val rates=remember(s.documents){s.fxSnapshots()};val accounts=remember(s.accounts){s.accounts.map { it.domain() }}
    // Observe completion in the dialog owner; a new scope must start with its own loading state.
    val result=key(row,s.entries,s.accounts,rates,selected,zone,today,retry) {
        produceState<Result<Pair<List<BudgetPeriod>,List<Pair<LocalDate,ReportTotal>>>>?>(null) {
            try {
                value=Result.success(withContext(Dispatchers.Default) {
                    val history=BudgetPlans.periods(s,row,maxOf(start,now));val through=minOf(today,month.atEndOfMonth())
                    val daily=generateSequence(month.atDay(1)){it.plusDays(1)}.takeWhile { it<=through }.map { day->day to FinancialReports.total(accounts,s.entries,rates,AccountType.EXPENSE,currency,ReportScope(month.atDay(1),day,j.optional("account"),j.optional("category")),zone) }.toList()
                    history to daily
                })
            }catch(cancel:CancellationException){throw cancel}catch(failure:Exception){value=Result.failure(failure)}
        }
    }.value
    VaultDialog(onDismissRequest=close,scroll=overviewScroll,
        title={DialogHeading(j.getString("name"))},
        confirmButton={TextButton(onClick=close){Text(tr("Done","تم"))}},text={
        val windowFocused=LocalWindowInfo.current.isWindowFocused;val overviewView=LocalView.current
        LaunchedEffect(matchingThrough,windowFocused,result) {
            val tag=returnSource
            if(matchingThrough==null&&windowFocused&&result?.isSuccess==true&&tag!=null) {
                // Loading can replace the source and clamp its scroll; await layout and restored placement.
                withFrameNanos { };overviewScroll.scrollTo(returnScroll);withFrameNanos { }
                val view=overviewView.findViewWithTag<android.view.View>(tag)
                if(returnSource==tag&&view?.isAttachedToWindow==true&&view.isShown&&view.hasWindowFocus()) {
                    view.requestFocus()
                    if(view.context.getSystemService(android.view.accessibility.AccessibilityManager::class.java).isTouchExplorationEnabled)view.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,null)
                }
                returnSource=null
            }
        }
        Caption(tr("Period: ","الفترة: ")+"\u2066$selected\u2069")
        val loaded=result?.getOrNull()
        if(result==null) {
            Text(tr("Loading budget history…","جارٍ تحميل تاريخ الميزانية…"));LinearProgressIndicator(Modifier.fillMaxWidth())
        }else if(loaded==null) {
            Notice(tr("Budget history is unavailable. Review the target and saved records, then retry.","تاريخ الميزانية غير متاح. راجع الهدف والسجلات المحفوظة ثم أعد المحاولة."))
            TextButton(onClick={retry++}){Text(tr("Retry","إعادة المحاولة"))}
        }else {
            val (history,daily)=loaded;val period=history.first { it.month==month }
            val spent=daily.lastOrNull()?.second?:ReportTotal(Money(0,currency),true)
            Text(tr("Net spending: ","صافي الإنفاق: ")+money(spent.amount.minor,currency),style=MaterialTheme.typography.titleLarge)
            if(spent.complete&&period.complete) {
                val remaining=period.available.toBigInteger()-spent.amount.minor.toBigInteger()
                Text(if(remaining.signum()<0)tr("Over budget by ","تجاوز الميزانية بـ ")+money(remaining.negate(),currency)else tr("Remaining: ","المتبقي: ")+money(remaining,currency),color=if(remaining.signum()<0)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            }
            if(!period.complete||daily.any { !it.second.complete })Notice(tr("Incomplete historical conversion. Gaps and partial totals must not be treated as a complete allowance or spending history.","تحويل تاريخي غير مكتمل. لا تعتبر الفجوات والإجماليات الجزئية تاريخاً كاملاً للمتاح أو الإنفاق."))
            BudgetSourceButton(tr("Matching entries","المعاملات المطابقة"),"budget-matching"){returnSource="budget-matching";returnScroll=overviewScroll.value;matchingThrough=minOf(today,month.atEndOfMonth()).toString()}
            Choice(tr("Month","الشهر"),selected,months.asReversed().map { it.toString() to it.toString() }){selected=it}
            if(daily.isEmpty())Caption(tr("This budget starts in ","تبدأ هذه الميزانية في ")+start)else {
                val complete=daily.filter { it.second.complete };val values=complete.map { it.second.amount.minor }+if(period.complete)listOf(period.available)else emptyList()
                val low=minOf(0L,values.minOrNull()?:0L);val high=maxOf(0L,values.maxOrNull()?:0L);val span=(high.toDouble()-low.toDouble()).takeIf { it>0 }?:1.0
                val surface=MaterialTheme.colorScheme.surfaceContainerHigh.toArgb()
                val category=s.categoryRows().firstOrNull { it.id==j.optional("category") }
                val spending=Color(ChartColors.visible(category?.let { android.graphics.Color.parseColor(it.accent) }?:MaterialTheme.colorScheme.error.toArgb(),surface))
                val allowance=Color(ChartColors.visible(MaterialTheme.colorScheme.primary.toArgb(),surface));val axis=Color(ChartColors.visible(MaterialTheme.colorScheme.onSurfaceVariant.toArgb(),surface))
                Text(tr("Cumulative spending","الإنفاق التراكمي"),modifier=Modifier.semantics { heading() })
                category?.let { Text(categoryName(it,LocalArabic.current)) }
                Caption(tr("Solid: actual net spending · dashed: budget allowance","متصل: صافي الإنفاق الفعلي · متقطع: المتاح للميزانية"))
                if(period.complete)Caption(tr("Budget allowance: ","المتاح للميزانية: ")+money(period.available,currency))
                Canvas(Modifier.fillMaxWidth().height(180.dp).testTag("budget-chart")) {
                    fun y(n:Double)=(size.height-14-(n-low)/span*(size.height-28)).toFloat()
                    fun point(index:Int,n:Long)=Offset(10+(size.width-20)*index/maxOf(1,daily.lastIndex),y(n.toDouble()))
                    drawLine(axis,Offset(10f,y(0.0)),Offset(size.width-10,y(0.0)),1f)
                    if(period.complete)drawLine(allowance,Offset(10f,y(period.available.toDouble())),Offset(size.width-10,y(period.available.toDouble())),3f,pathEffect=PathEffect.dashPathEffect(floatArrayOf(10f,8f)))
                    daily.zipWithNext().forEachIndexed { index,(a,b)->if(a.second.complete&&b.second.complete)drawLine(spending,point(index,a.second.amount.minor),point(index+1,b.second.amount.minor),4f) }
                    if(daily.size==1&&daily[0].second.complete)drawCircle(spending,5f,point(0,daily[0].second.amount.minor))
                }
                Caption(tr("Zero baseline: ","خط الصفر: ")+money(0,currency))
                Caption(tr("Range: ","النطاق: ")+money(low,currency)+" / "+money(high,currency))
                Caption("\u2066${daily.first().first}\u2069 · "+tr("through ","حتى ")+"\u2066${daily.last().first}\u2069")
                Caption(tr("Only posted spending through today is shown; refunds can reduce the curve. Missing rates produce gaps.","تظهر المصروفات المسجلة حتى اليوم فقط؛ قد تقلل الاستردادات المنحنى. الأسعار المفقودة تُظهر فجوات."))
                TextButton(onClick={dailyExpanded=!dailyExpanded},contentPadding=PaddingValues(horizontal=4.dp)) { Text(if(dailyExpanded)tr("Hide details","إخفاء التفاصيل")else tr("Daily cumulative spending values","قيم الإنفاق التراكمي اليومية")) }
                if(dailyExpanded)Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    daily.forEach { (date,total)->
                        val label="\u2066$date\u2069 · "+money(total.amount.minor,currency)+if(!total.complete)"\n"+tr("Partial total · historical rate missing","إجمالي جزئي · سعر تاريخي مفقود")else ""
                        BudgetSourceButton(label,"budget-day:$date",Modifier.fillMaxWidth()){returnSource="budget-day:$date";returnScroll=overviewScroll.value;matchingThrough=date.toString()}
                    }
                }
            }
            HelpDetails(tr("Target and scope","الهدف والنطاق")) {
                Text(tr("Monthly target: ","الهدف الشهري: ")+money(period.target,currency));Text(tr("Unused funds carried: ","المتبقي المرحل: ")+money(period.carried,currency));Text(tr("Budget allowance: ","المتاح للميزانية: ")+money(period.available,currency))
                Caption(j.optional("account")?.let { id->s.accounts.firstOrNull { it.id==id }?.name }?:tr("All accounts","كل الحسابات"))
            }
            Text(tr("Monthly history","التاريخ الشهري"),style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
            history.asReversed().take(24).forEach { p->
                HorizontalDivider();TextButton(onClick={selected=p.month.toString()}) { Text("\u2066${p.month}\u2069") }
                Text(tr("Spent / allowance: ","الإنفاق / المتاح: ")+money(p.spent,currency)+" / "+money(p.available,currency));if(!p.complete)Caption(tr("Incomplete","غير مكتمل"))
            }
        }
    })
    if(matchingThrough!=null) {
        VaultDialog(onDismissRequest={matchingThrough=null},scroll=entriesScroll,
            title={DialogHeading(tr("Matching entries","المعاملات المطابقة"))},
            confirmButton={TextButton(onClick={matchingThrough=null}){Text(tr("Back","رجوع"))}},text={
                val windowFocused=LocalWindowInfo.current.isWindowFocused;val matchingView=LocalView.current
                LaunchedEffect(windowFocused,result) {
                    val tag=returnEntry
                    if(windowFocused&&result?.isSuccess==true&&tag!=null) {
                        withFrameNanos { };entriesScroll.scrollTo(returnEntryScroll);withFrameNanos { }
                        val view=matchingView.findViewWithTag<android.view.View>(tag)
                        if(returnEntry==tag&&view?.isAttachedToWindow==true&&view.isShown&&view.hasWindowFocus()) {
                            view.requestFocus()
                            if(view.context.getSystemService(android.view.accessibility.AccessibilityManager::class.java).isTouchExplorationEnabled)view.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,null)
                        }
                        returnEntry=null
                    }
                }
                Caption(tr("Period: ","الفترة: ")+"\u2066$selected\u2069")
                val daily=result?.getOrNull()?.second
                if(result==null)Text(tr("Loading budget history…","جارٍ تحميل تاريخ الميزانية…"))
                else if(daily==null) {
                    Notice(tr("Budget history is unavailable. Review the target and saved records, then retry.","تاريخ الميزانية غير متاح. راجع الهدف والسجلات المحفوظة ثم أعد المحاولة."))
                    TextButton(onClick={retry++}){Text(tr("Retry","إعادة المحاولة"))}
                }else {
                    val through=LocalDate.parse(matchingThrough)
                    val scope=if(through>=month.atDay(1))ReportScope(month.atDay(1),through,j.optional("account"),j.optional("category"))else null
                    val total=daily.firstOrNull { it.first==through }?.second?:ReportTotal(Money(0,currency),true)
                    Caption(j.getString("name"));Caption(tr("Through: ","حتى: ")+"\u2066$through\u2069")
                    Text(tr("Net spending: ","صافي الإنفاق: ")+money(total.amount.minor,currency))
                    Caption(tr("The total uses saved rates and scoped expense amounts. Cards show original account amounts.","يستخدم الإجمالي الأسعار المحفوظة ومبالغ المصروفات ضمن النطاق. تعرض البطاقات مبالغ الحساب الأصلية."))
                    if(!total.complete)Notice(tr("Partial total · historical rate missing","إجمالي جزئي · سعر تاريخي مفقود"))
                    val entries=remember(s.entries,s.accounts,scope,zone) { if(scope==null)emptyList()else FinancialReports.matchingEntries(accounts,s.entries,AccountType.EXPENSE,scope,zone).sortedByDescending { it.occurredAt } }
                    if(entries.isEmpty())Text(tr("No spending entries in this period.","لا توجد معاملات إنفاق في هذه الفترة."))
                    entries.take(count).forEach { entry->BudgetEntryButton(s,entry){returnEntry="budget-entry:${entry.id}";returnEntryScroll=entriesScroll.value;onEntry(entry.id)} }
                    if(entries.size>count)TextButton(onClick={count+=50}){Text(tr("Show more entries","عرض معاملات أخرى"))}
                }
            })
    }
}
