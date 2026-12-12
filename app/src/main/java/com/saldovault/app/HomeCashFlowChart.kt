package com.saldovault.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.saldovault.core.Currency
import com.saldovault.app.data.VaultState

/** Two totals on one zero-based scale, not a budget gauge or forecast. */
@Composable
internal fun HomeCashFlowChart(income: Pair<Long, Boolean>, expense: Pair<Long, Boolean>, currency: Currency, state: VaultState, period: String) {
    SurfaceCard {
        ValueLine(tr("This month", "الشهر ده"), "\u2066$period\u2069")
        val complete = income.second && expense.second
        val scale = maxOf(income.first, expense.first)
        val drawable = complete && income.first >= 0 && expense.first >= 0 && scale > 0
        HomeFlowRow(tr("Income", "الدخل"), income.first, currency, incomeColor(state), scale, drawable)
        HomeFlowRow(tr("Expenses, net of refunds", "المصروفات بعد الاسترداد"), expense.first, currency, expenseColor(state), scale, drawable)
        when {
            !complete -> Caption(tr("Partial totals. Some historical exchange rates are missing; the chart is withheld.",
                "الإجماليات جزئية. بعض أسعار الصرف التاريخية غير متاحة، لذلك الرسم غير معروض."))
            income.first < 0 || expense.first < 0 -> Caption(tr("This period includes net refunds or reversals. Check the full report.",
                "الفترة فيها صافي استرداد أو عكس معاملات. راجع التقرير الكامل."))
            scale == 0L -> Caption(tr("Your chart starts after the first recorded income or expense.", "الرسم هيظهر بعد أول دخل أو مصروف مسجل."))
            else -> Unit
        }
    }
}

@Composable
private fun HomeFlowRow(label: String, minor: Long, currency: Currency, color: Color, scale: Long, draw: Boolean) {
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val amount = money(minor, currency)
        ValueLine(label, amount)
        if (draw) {
            val fraction = (minor.toDouble() / scale.toDouble()).toFloat().coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(7.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(5.dp))
                .testTag(if (label == tr("Income", "الدخل")) "home-income-bar" else "home-expense-bar")) {
                if (fraction > 0f) Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(color, RoundedCornerShape(5.dp)))
            }
        }
    }
}
