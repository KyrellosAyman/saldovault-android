package com.saldovault.app

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.saldovault.app.data.SplitTemplates
import com.saldovault.app.data.VaultState
import com.saldovault.core.Currency
import com.saldovault.core.Money
import com.saldovault.core.SplitMode
import com.saldovault.core.SplitTemplate
import com.saldovault.core.SplitTemplatePart
import java.util.UUID

@Composable internal fun SaveSplitTemplate(
    state:VaultState,model:VaultModel,account:String,currency:Currency,sourceParts:List<Pair<String,String>>,
    previous:SplitTemplate?,close:()->Unit
) {
    var name by rememberSaveable { mutableStateOf(previous?.name.orEmpty()) }
    var merchant by rememberSaveable { mutableStateOf(previous?.merchant.orEmpty()) }
    var mode by rememberSaveable { mutableStateOf(previous?.mode?:SplitMode.FIXED) }
    var remove by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val id=rememberSaveable { previous?.id?:UUID.randomUUID().toString() }
    val ar=LocalArabic.current
    val categories=state.categoryRows().associateBy { it.id }
    val rows=sourceParts.mapIndexed { index,(category,value)->
        var fixed by rememberSaveable(index,category) { mutableStateOf(if(previous?.mode==SplitMode.PERCENTAGE)""else value) }
        var percentage by rememberSaveable(index,category) { mutableStateOf(if(previous?.mode==SplitMode.PERCENTAGE)value else "") }
        Triple(category,if(mode==SplitMode.FIXED)fixed else percentage,{ input:String->
            if(mode==SplitMode.FIXED)fixed=input else percentage=input
            error=null
        })
    }
    Editor(if(previous==null)tr("Save split template","حفظ نموذج تقسيم")else tr("Edit split template","تعديل نموذج تقسيم"),close,{
        error=null
        model.execute(reportFailure={false},onSuccess=close,onFailure={error=operationFailureMessage(it.message,ar)}) {
            if(remove)SplitTemplates.remove(model.repo,id)
            else {
                require(name.isNotBlank()) { "Enter a template name." }
                val parts=rows.map { (category,value,_)->SplitTemplatePart(category,Money.parse(value,currency).minor) }
                SplitTemplates.save(model.repo,SplitTemplate(id,name.trim(),account,currency,
                    merchant.trim().takeIf(String::isNotBlank),mode,parts))
            }
        }
    },error=error) {
        if(remove)Notice(tr("Save to delete this template. Your saved transactions will remain in the ledger.",
            "احفظ لحذف النموذج. ستبقى المعاملات المحفوظة في السجل."))
        else {
            Field(tr("Template name","اسم النموذج"),name,{name=it;error=null})
            Field(tr("Merchant · optional","التاجر · اختياري"),merchant,{merchant=it;error=null})
            Choice(tr("Split by","التقسيم حسب"),mode.name,listOf(
                "FIXED" to tr("Fixed amounts","مبالغ ثابتة"),"PERCENTAGE" to tr("Percentages","نسب مئوية")
            )){mode=SplitMode.valueOf(it);error=null}
            rows.forEach { (category,value,change)->
                val label=categories[category]?.let { categoryName(it,ar) }?:tr("Category","الفئة")
                val unit=if(mode==SplitMode.FIXED)currency.name else "%"
                Field("$label · $unit",value,change,numeric=true)
            }
            if(previous!=null)TextButton(onClick={remove=true;error=null}){Text(tr("Delete template","حذف النموذج"))}
        }
    }
}

@Composable internal fun ApplySplitTemplate(
    templates:List<SplitTemplate>,onApply:(SplitTemplate,List<Pair<String,Long>>)->Unit,onEdit:(SplitTemplate)->Unit,close:()->Unit
) {
    var selected by rememberSaveable { mutableStateOf(templates.firstOrNull()?.id.orEmpty()) }
    var total by rememberSaveable(selected) { mutableStateOf("") }
    var showError by rememberSaveable { mutableStateOf(false) }
    val ar=LocalArabic.current
    val template=templates.firstOrNull { it.id==selected }
    val preview=runCatching {
        val chosen=requireNotNull(template)
        chosen.allocate(chosen.fixedTotal()?:Money.parse(total,chosen.currency))
    }
    Editor(tr("Use split template","استخدام نموذج تقسيم"),close,{
        val chosen=template
        if(chosen!=null)preview.onSuccess { onApply(chosen,it) }.onFailure { showError=true }
    },error=if(showError)operationFailureMessage(preview.exceptionOrNull()?.message,ar)else null) {
        Choice(tr("Template","النموذج"),selected,templates.map { it.id to it.name }){selected=it;showError=false}
        if(template!=null) {
            if(template.fixedTotal()==null)Field(tr("Purchase total","إجمالي المصروف")+" · "+template.currency.name,
                total,{total=it;showError=false},numeric=true)
            else Text(money(requireNotNull(template.fixedTotal()).minor,template.currency))
            TextButton(onClick={onEdit(template)}){Text(tr("Edit template","تعديل النموذج"))}
            Caption(tr("Review the category amounts in this draft before saving the transaction.",
                "راجع مبالغ الفئات في المسودة قبل حفظ المعاملة."))
        }
    }
}
