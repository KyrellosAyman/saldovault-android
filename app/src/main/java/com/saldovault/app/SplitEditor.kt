package com.saldovault.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.cancel
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.room.withTransaction
import com.saldovault.app.data.*
import com.saldovault.core.*
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.time.*
import java.time.format.DateTimeParseException
import java.util.UUID

@Composable fun SplitEditor(s:VaultState,model:VaultModel,original:JournalEntry?=null,close:()->Unit) {
    val editorScope=rememberCoroutineScope()
    val closeEditor={editorScope.cancel();close()}
    val zone=s.homeZone()
    var account by rememberSaveable { mutableStateOf(original?.postings?.firstOrNull { p->s.userAccounts().any { it.id==p.accountId } }?.accountId?:accountOptions(s).firstOrNull()?.first?:"") }
    var note by rememberSaveable { mutableStateOf(original?.note?:"") }
    var date by rememberSaveable { mutableStateOf(original?.occurredAt?.atZone(zone)?.toLocalDate()?.toString()?:LocalDate.now(zone).toString()) }
    var tags by rememberSaveable { mutableStateOf(original?.let { s.tags(it.id).joinToString(", ") }?:"") };var reason by rememberSaveable { mutableStateOf("") }
    var saveError by rememberSaveable { mutableStateOf<String?>(null) };val arabic by rememberUpdatedState(LocalArabic.current)
    var encoded by rememberSaveable { mutableStateOf(JSONArray((original?.postings?.filter { p->s.accounts.any { it.id==p.accountId&&it.type=="EXPENSE" } }?.map { p->(s.categoryRows().first { "${it.id}:${p.currency}"==p.accountId }.id) to BigDecimal.valueOf(p.signedMinor,2).toPlainString() }?:listOf("food" to "","transport" to "")).map { (category,amount)->JSONObject().put("id",UUID.randomUUID().toString()).put("category",category).put("amount",amount) }).toString()) }
    val parts=JSONArray(encoded).objects();val operationKey=rememberSaveable { UUID.randomUUID().toString() }
    val currency=Currency.valueOf(s.accounts.firstOrNull { it.id==account }?.currency?:"EGP")
    val templates=remember(s.documents,account) {
        s.docs("splitTemplate").map(SplitTemplates::read).filter { it.accountId==account&&it.currency==currency }.sortedBy { it.name }
    }
    var templateAction by rememberSaveable { mutableStateOf<String?>(null) }
    var editingTemplate by rememberSaveable { mutableStateOf<String?>(null) }
    fun change(index:Int,field:String,value:String){val rows=JSONArray(encoded);rows.getJSONObject(index).put(field,value);encoded=rows.toString();saveError=null}
    Editor(if(original==null)tr("Split purchase","تقسيم مصروف")else tr("Correct split purchase","تصحيح مصروف مقسم"),closeEditor,{saveError=null;model.clearMessage();model.execute(reportFailure={!editorScope.isActive},onSuccess=closeEditor,onFailure={saveError=operationFailureMessage(it.message,arabic)}) {
        val amounts=parts.map { it.getString("category") to Money.parse(it.getString("amount"),currency).minor };require(note.isNotBlank()){"Enter a merchant or note."}
        val day=try { LocalDate.parse(Digits.normalize(date)) }catch(_:DateTimeParseException){throw IllegalArgumentException("Enter a valid date in YYYY-MM-DD format.")}
        require(day<=LocalDate.now(zone)){"Choose today or an earlier date."};val at=if(original!=null&&day==original.occurredAt.atZone(zone).toLocalDate())original.occurredAt else if(day==LocalDate.now(zone))Instant.now()else day.atTime(12,0).atZone(zone).toInstant()
        val validTags=EntryTags.validate(tags.split(',', '،').map(String::trim).filter(String::isNotBlank))
        if(original!=null)model.repo.correctSplit(original.id,account,amounts,note,at,reason,operationKey,validTags)
        else model.repo.db.withTransaction { model.repo.split(account,amounts,note,at,operationKey);model.repo.setEntryTags(requireNotNull(model.repo.dao.entryByKey(operationKey)).id,validTags) }
    }},error=saveError) {
        Choice(tr("Paid from","تم الدفع من"),account,accountOptions(s)){account=it;saveError=null}
        if(templates.isNotEmpty())TextButton(onClick={templateAction="apply"}){Text(tr("Use split template","استخدام نموذج تقسيم"))}
        parts.forEachIndexed { index,part->key(part.getString("id")) {
            Text(tr("Part ","الجزء ")+(index+1))
            Choice(tr("Category","الفئة"),part.getString("category"),categoryOptions(s,original!=null)){change(index,"category",it)}
            Field(tr("Amount","المبلغ")+" · $currency",part.getString("amount"),{change(index,"amount",it)},numeric=true)
            if(parts.size>1)TextButton(onClick={val rows=JSONArray(encoded);rows.remove(index);encoded=rows.toString();saveError=null}){Text(tr("Remove part","حذف الجزء"))}
        } }
        OutlinedButton(colors=readableOutlinedButtonColors(),enabled=parts.size<100,onClick={val rows=JSONArray(encoded);rows.put(JSONObject().put("id",UUID.randomUUID().toString()).put("category",s.categoryRows().firstOrNull { it.archivedAt==null }?.id?:"food").put("amount",""));encoded=rows.toString();saveError=null}){Text(tr("Add category part","إضافة جزء لفئة"))}
        if(account.isNotBlank()&&parts.size>=2&&parts.map { it.getString("category") }.distinct().size==parts.size)
            TextButton(onClick={editingTemplate=null;templateAction="save"}){Text(tr("Save as template","حفظ كنموذج"))}
        runCatching { parts.fold(0L){n,p->Math.addExact(n,Money.parse(p.getString("amount"),currency).minor)} }.getOrNull()?.let { Text(tr("One total debit: ","إجمالي خصم واحد: ")+money(it,currency)) }
        Field(tr("Merchant or note","التاجر أو ملاحظة"),note,{note=it;saveError=null});DateField(tr("Date · YYYY-MM-DD","التاريخ · سنة-شهر-يوم"),date,{date=it;saveError=null});Field(tr("Tags · optional · comma separated","وسوم · اختياري · مفصولة بفاصلة"),tags,{tags=it;saveError=null})
        if(original!=null)Field(tr("Correction reason","سبب التصحيح"),reason,{reason=it;saveError=null})
        Caption(tr("All category parts and the account debit save together. Correcting retains the original and its evidence.","تُحفظ كل الأجزاء وخصم الحساب معاً. يحتفظ التصحيح بالأصل ودليله."))
    }
    if(templateAction=="apply")ApplySplitTemplate(templates,{ template,amounts->
        val active=s.categoryRows().filter { it.archivedAt==null }.map { it.id }.toSet()
        if(amounts.any { it.first !in active })saveError=trDeviceMessage(arabic,"This template contains an archived category.","يحتوي النموذج على فئة مؤرشفة.")
        else {
            encoded=JSONArray(amounts.map { (category,amount)->
                JSONObject().put("id",UUID.randomUUID().toString()).put("category",category)
                    .put("amount",BigDecimal.valueOf(amount,2).toPlainString())
            }).toString()
            if(note.isBlank())note=template.merchant.orEmpty()
            saveError=null
        }
        templateAction=null
    },{ editingTemplate=it.id;templateAction="save" }){templateAction=null}
    if(templateAction=="save") {
        val previous=templates.firstOrNull { it.id==editingTemplate }
        val rows=previous?.parts?.map { it.category to BigDecimal.valueOf(it.value,2).toPlainString() }
            ?:parts.map { it.getString("category") to it.getString("amount") }
        SaveSplitTemplate(s,model,account,currency,rows,previous){templateAction=null}
    }
}
