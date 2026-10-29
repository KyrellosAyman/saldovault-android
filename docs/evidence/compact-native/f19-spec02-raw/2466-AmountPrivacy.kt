package com.saldovault.app

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.saldovault.core.Currency

internal val LocalAmountsHidden=staticCompositionLocalOf { false }

@Composable internal fun displayMoney(minor:Long,c:Currency,signed:Boolean=false)=
    if(LocalAmountsHidden.current)tr("Hidden","مخفي")+" · "+c.name else money(minor,c,signed)

@Composable internal fun displayMoney(minor:java.math.BigInteger,c:Currency)=
    if(LocalAmountsHidden.current)tr("Hidden","مخفي")+" · "+c.name else money(minor,c)

@Composable internal fun AmountPrivacyNotice(show:()->Unit,back:(()->Unit)?=null) {
    SurfaceCard {
        Text(tr("Show amounts to open or edit financial details.","أظهر المبالغ لفتح التفاصيل أو تعديلها."))
        TextButton(onClick=show){Text(tr("Show amounts","إظهار المبالغ"))}
        back?.let { TextButton(onClick=it){Text(tr("Back","رجوع"))} }
    }
}

@Composable internal fun AmountPrivacyDialog(show:()->Unit,back:()->Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest=back){AmountPrivacyNotice(show,back)}
}
