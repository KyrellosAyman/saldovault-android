package com.saldovault.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.saldovault.app.integration.CaptureService
import com.saldovault.core.*
import java.util.UUID

@Composable
internal fun DraftAccountDialog(
    model: VaultModel, candidateId: String, candidatePayload: String, suggestedName: String,
    suggestedCurrency: String, suggestedMethod: String, onCreated: (String, String) -> Unit, close: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf(suggestedName) }
    var currency by rememberSaveable { mutableStateOf(suggestedCurrency) }
    var method by rememberSaveable { mutableStateOf(suggestedMethod) }
    var opening by rememberSaveable { mutableStateOf("0") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val arabic by rememberUpdatedState(LocalArabic.current)
    val id=rememberSaveable { UUID.randomUUID().toString() }
    val closeIfIdle={ if(!model.busy.value)close() }
    Editor(tr("Create payment account", "إنشاء حساب للمعاملة"),closeIfIdle,{
        error=null
        val selectedCurrency=currency
        var savedId=""
        model.execute(reportFailure={false},onFailure={error=operationFailureMessage(it.message,arabic)},
            onSuccess={onCreated(savedId,selectedCurrency);close()}) {
            require(method in PaymentMethod.entries.map { it.name }) { "Choose an account type." }
            require(selectedCurrency in Currency.entries.map { it.name }) { "Choose the actual currency." }
            val selectedMethod=PaymentMethod.valueOf(method)
            val value=Money.parse(opening,Currency.valueOf(selectedCurrency))
            if(selectedMethod==PaymentMethod.CREDIT)require(value.minor>=0)
            val signedOpening=if(selectedMethod==PaymentMethod.CREDIT)Math.negateExact(value.minor)else value.minor
            savedId=CaptureService(model.repo).createDraftAccount(candidateId,id,name,value.currency,selectedMethod,signedOpening,candidatePayload)
        }
    },error=error) {
        Caption(tr("Create the account, then review and confirm the transaction.","أنشئ الحساب ثم راجع المعاملة وأكدها."))
        Field(tr("Account name","اسم الحساب"),name,{name=it;error=null})
        Choice(tr("Currency","العملة"),currency,Currency.entries.map { it.name to it.name }){currency=it;error=null}
        Choice(tr("Account type","نوع الحساب"),method,listOf(
            "DEBIT" to tr("Bank / debit","بنك / خصم مباشر"),
            "CASH" to tr("Cash","نقدي"),
            "CREDIT" to tr("Credit card / liability","بطاقة ائتمان / التزام")
        )){method=it;error=null}
        Field(if(method=="CREDIT")tr("Opening amount owed","الدين الافتتاحي")else tr("Opening balance","الرصيد الافتتاحي"),opening,{opening=it;error=null},numeric=true)
        Caption(tr("Use zero if there was no opening balance. Enter the balance immediately before this transaction.","استخدم الصفر إذا لم يوجد رصيد افتتاحي. أدخل الرصيد قبل هذه المعاملة مباشرة."))
    }
}

@Composable
internal fun DraftCategoryDialog(
    model: VaultModel, candidateId: String, candidatePayload: String, suggestion: String,
    onCreated: (String) -> Unit, close: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf(suggestion) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val arabic by rememberUpdatedState(LocalArabic.current)
    val id=rememberSaveable { UUID.randomUUID().toString() }
    val closeIfIdle={ if(!model.busy.value)close() }
    Editor(tr("Create expense category","إنشاء فئة للمصروف"),closeIfIdle,{
        error=null
        var savedId=""
        model.execute(reportFailure={false},onFailure={error=operationFailureMessage(it.message,arabic)},
            onSuccess={onCreated(savedId);close()}) {
            savedId=CaptureService(model.repo).createDraftCategory(candidateId,id,name,candidatePayload)
        }
    },error=error){
        Field(tr("Category name","اسم الفئة"),name,{name=it;error=null})
        Caption(tr("The new category will be selected in this draft and recognized in future entries using this name.","سيتم اختيار الفئة الجديدة في هذه المسودة والتعرف عليها لاحقاً باستخدام هذا الاسم."))
    }
}
