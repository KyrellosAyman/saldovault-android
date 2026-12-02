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

/** Two totals on one zero-based scale, not a budget gauge or forecast. */
@Composable
internal fun HomeCashFlowChart(income: Pair<Long, Boolean>, expense: Pair<Long, Boolean>, currency: Currency) {
    val colors = MaterialTheme.colorScheme
    SurfaceCard {
        Text(tr("This month", "الشهر ده"), style = MaterialTheme.typography.titleMedium)
        val complete = income.second && expense.second
        val scale = maxOf(income.first, expense.first)
        val drawable = complete && income.first >= 0 && expense.first >= 0 && scale > 0
        HomeFlowRow(tr("Income", "الدخل"), income.first, currency, colors.secondary, scale, drawable)
        HomeFlowRow(tr("Expenses, net of refunds", "المصروفات بعد الاسترداد"), expense.first, currency, colors.error, scale, drawable)
        when {
            !complete -> Caption(tr("Partial totals. Some historical exchange rates are missing; the chart is withheld.",
                "الإجماليات جزئية. بعض أسعار الصرف التاريخية غير متاحة، لذلك الرسم غير معروض."))
            income.first < 0 || expense.first < 0 -> Caption(tr("This period includes net refunds or reversals. Check the full report.",
                "الفترة فيها صافي استرداد أو عكس معاملات. راجع التقرير الكامل."))
            scale == 0L -> Caption(tr("Your chart starts after the first recorded income or expense.", "الرسم هيظهر بعد أول دخل أو مصروف مسجل."))
            else -> Caption(tr("Both bars use the same scale. This is not a budget limit.", "العمودان على نفس المقياس. ده مش حد للميزانية."))
        }
    }
}

@Composable
private fun HomeFlowRow(label: String, minor: Long, currency: Currency, color: Color, scale: Long, draw: Boolean) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val amount = money(minor, currency)
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(amount, style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { contentDescription = "$label, $amount" })
        if (draw) {
            val fraction = (minor.toDouble() / scale.toDouble()).toFloat().coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(10.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(5.dp))
                .testTag(if (label == tr("Income", "الدخل")) "home-income-bar" else "home-expense-bar")) {
                if (fraction > 0f) Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(color, RoundedCornerShape(5.dp)))
            }
        }
    }
}
