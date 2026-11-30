package com.saldovault.app

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.saldovault.core.AmountOperation
import com.saldovault.core.Currency

@Composable internal fun EntryCalculator(initial:String,currency:Currency,onResult:(String)->Unit,close:()->Unit) {
    var first by rememberSaveable { mutableStateOf(initial) }
    var second by rememberSaveable { mutableStateOf("") }
    var operation by rememberSaveable { mutableStateOf(AmountOperation.ADD) }
    var showError by rememberSaveable { mutableStateOf(false) }
    val ar=LocalArabic.current
    val result=runCatching { operation.calculate(first,second,currency) }
    Editor(tr("Amount calculator","حاسبة المبلغ"),close,{
        result.onSuccess { onResult(it.decimal().toPlainString()) }.onFailure { showError=true }
    },error=if(showError)operationFailureMessage(result.exceptionOrNull()?.message,ar)else null) {
        Field(tr("Amount","المبلغ")+" · "+currency.name,first,{first=it;showError=false},numeric=true)
        Choice(tr("Operation","العملية"),operation.name,listOf(
            "ADD" to tr("Add +","جمع +"),"SUBTRACT" to tr("Subtract −","طرح −"),
            "MULTIPLY" to tr("Multiply ×","ضرب ×"),"DIVIDE" to tr("Divide ÷","قسمة ÷")
        )){operation=AmountOperation.valueOf(it);showError=false}
        Field(tr("Second number","الرقم الثاني"),second,{second=it;showError=false},numeric=true)
        result.getOrNull()?.let { Text(tr("Result ","النتيجة ")+money(it.minor,currency)) }
    }
}
