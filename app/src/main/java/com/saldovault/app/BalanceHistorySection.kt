package com.saldovault.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.saldovault.app.data.*
import com.saldovault.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable internal fun BalanceHistorySection(s:VaultState,from:LocalDate,through:LocalDate,account:String) {
    var currency by rememberSaveable(account) { mutableStateOf(s.accounts.firstOrNull { it.id==account }?.currency?:s.setting("currency","EGP")) }
    Title(tr("Daily closing balances","أرصدة الإقفال اليومية"))
    Choice(tr("History currency","عملة التاريخ"),currency,Currency.entries.map { it.name to it.name }){currency=it}
    val quotes=remember(s.documents){s.fxSnapshots()}
    val zone=s.homeZone()
    val points by produceState<List<BalancePoint>?>(null,s.entries,s.accounts,quotes,from,through,account,currency,zone) {
        value=withContext(Dispatchers.Default){BalanceHistory.daily(s.accounts.map { it.domain() },s.entries,quotes,Currency.valueOf(currency),from,through,account.ifBlank { null },zone)}
    }
    Caption(tr("Daily closing posted balances. Native balances include opening entries and liabilities. Historical foreign totals have gaps where saved rates are unavailable.","أرصدة إقفال يومية من القيود الفعلية، تشمل الافتتاحيات والالتزامات. تظهر فجوات في الإجماليات الأجنبية عند غياب أسعار محفوظة لتلك الأيام."))
    val values=points
    if(values==null){LinearProgressIndicator(Modifier.fillMaxWidth());return}
    val complete=values.filter { it.complete }
    if(complete.isNotEmpty()) {
        val low=complete.minOf { it.total.minor }.toDouble();val high=complete.maxOf { it.total.minor }.toDouble()
        val line=MaterialTheme.colorScheme.primary;val grid=MaterialTheme.colorScheme.outlineVariant
        Canvas(Modifier.fillMaxWidth().height(190.dp)) {
            fun point(index:Int,p:BalancePoint)=Offset(12+(size.width-24)*(index.toFloat()/maxOf(1,values.lastIndex)),if(high==low)size.height/2 else (size.height-16-(p.total.minor-low)/(high-low)*(size.height-32)).toFloat())
            drawLine(grid,Offset(12f,size.height-16),Offset(size.width-12,size.height-16),1f)
            values.zipWithNext().forEachIndexed { i,(a,b)->if(a.complete&&b.complete)drawLine(line,point(i,a),point(i+1,b),2.dp.toPx()) }
            values.forEachIndexed { i, day ->
                if(day.complete && (values.getOrNull(i-1)?.complete!=true || values.getOrNull(i+1)?.complete!=true))
                    drawCircle(line,3.dp.toPx(),point(i,day))
            }
        }
        SurfaceCard {
            ValueLine(tr("First known","أول رصيد معلوم"),money(complete.first().total.minor,complete.first().total.currency))
            ValueLine(tr("Last known","آخر رصيد معلوم"),money(complete.last().total.minor,complete.last().total.currency))
        }
    }
    if(values.any { !it.complete })Notice(tr("Some days have no complete historical conversion. Gaps are not zero balances.","بعض الأيام ليس لها تحويل تاريخي كامل. الفجوات لا تعني رصيداً صفراً."))
    var shown by rememberSaveable(from.toString(),through.toString(),account,currency) { mutableIntStateOf(14) }
    if(values.isNotEmpty())SurfaceCard {
        values.asReversed().take(shown).forEachIndexed { i,p ->
            if(i>0)HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.35f))
            ValueLine(p.day.toString(),if(p.complete)money(p.total.minor,p.total.currency)else tr("Rates missing","أسعار مفقودة"))
        }
    }
    if(values.size>shown)OutlinedButton(onClick={shown+=30}){Text(tr("Show 30 more days","عرض ٣٠ يوماً أخرى"))}
}
