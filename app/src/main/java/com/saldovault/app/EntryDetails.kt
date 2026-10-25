package com.saldovault.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.isActive
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.saldovault.app.data.*
import com.saldovault.app.integration.CaptureService
import com.saldovault.core.*
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable internal fun EntryDetails(s:VaultState,model:VaultModel,id:String,close:()->Unit,correct:()->Unit) {
    val editorScope=rememberCoroutineScope()
    val entry=s.entries.firstOrNull { it.id==id }?:return
    var tags by rememberSaveable(id) { mutableStateOf(s.tags(id).joinToString(", ")) }
    val links=s.docs("captureLink").filter { JSONObject(it.payload).getString("entry")==id }
    val sourceIds=(listOfNotNull(entry.evidenceId)+links.map { JSONObject(it.payload).getString("evidence") }).distinct()
    val evidence by produceState<Map<String,JSONObject>>(emptyMap(),sourceIds) { value=withContext(Dispatchers.IO){sourceIds.mapNotNull { sourceId->model.repo.dao.document(sourceId)?.let { sourceId to JSONObject(it.payload) } }.toMap()} }
    var unlinkId by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var unlinkError by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val arabic=LocalArabic.current
    val reversed=s.entries.any { it.reversesId==id }
    AlertDialog(modifier=Modifier.safeDrawingPadding(),properties=androidx.compose.ui.window.DialogProperties(decorFitsSystemWindows=false),onDismissRequest=close,title={Text(tr("Transaction details","تفاصيل المعاملة"))},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text(entry.note);Caption(displayDateTime(entry.occurredAt,s.homeZone(),arabic))
        if(reversed)Notice(tr("Reversed · original retained in history","معكوس · الأصل محفوظ في التاريخ"))
        entry.postings.forEach { p->Text((s.accounts.firstOrNull { it.id==p.accountId }?.name?:p.accountId)+" · "+money(p.signedMinor,p.currency)) }
        entry.fxSnapshotId?.let { rate->s.fxSnapshots().firstOrNull { it.id==rate }?.let { Caption(tr("Saved rate: ","السعر المحفوظ: ")+it.provider+" · "+it.effectiveAt) } }
        Field(tr("Tags · comma separated","وسوم · مفصولة بفاصلة"),tags,{tags=it})
        OutlinedButton(colors=readableOutlinedButtonColors(),enabled=!LocalBusy.current,onClick={model.execute { model.repo.setEntryTags(id,tags.split(',', '،').map(String::trim).filter(String::isNotBlank)) }}){Text(tr("Save tags","حفظ الوسوم"))}
        if(!reversed&&entry.kind in setOf(EntryKind.EXPENSE,EntryKind.INCOME,EntryKind.REFUND))OutlinedButton(onClick=correct){Text(tr("Correct transaction","تصحيح المعاملة"))}
        s.docs("correction").map { JSONObject(it.payload) }.filter { it.optString("original")==id||it.optString("corrected")==id }.forEach { Caption(tr("Correction: ","التصحيح: ")+it.getString("reason")) }
        sourceIds.forEach { sourceId->evidence[sourceId]?.let { source->
            Text(if(sourceId==entry.evidenceId)tr("Original evidence","الدليل الأصلي")else tr("Linked evidence","دليل مرتبط"))
            PagedEvidence(source.optString("text"),"evidence:$id:$sourceId")
            links.filter { JSONObject(it.payload).getString("evidence")==sourceId }.forEach { link->
                if(JSONObject(link.payload).optBoolean("voided"))Caption(tr("Link undone · original retained","أُلغي الربط · الأصل محفوظ"))
                else TextButton(enabled=!LocalBusy.current,onClick={unlinkError=null;unlinkId=link.id}){Text(tr("Undo link","إلغاء الربط"))}
            }
        } }
    }},confirmButton={TextButton(onClick=close){Text(tr("Done","تم"))}})
    unlinkId?.let { selected->AlertDialog(onDismissRequest={unlinkId=null},title={Text(tr("Undo evidence link?","إلغاء ربط الدليل؟"))},text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text(tr("The evidence returns to Review. Your balances and original records stay unchanged.","يعود الدليل إلى المراجعة. تظل الأرصدة والمعاملات الأصلية دون تغيير."))
        links.firstOrNull { it.id==selected }?.let { evidence[JSONObject(it.payload).getString("evidence")]?.let { source->Text(source.optString("text"),maxLines=4,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis) } }
        unlinkError?.let { Text(it,color=MaterialTheme.colorScheme.error) }
    }},confirmButton={Button(colors=readableButtonColors(),enabled=!LocalBusy.current,onClick={model.execute(reportFailure={!editorScope.isActive||unlinkId!=selected},onSuccess={unlinkId=null},onFailure={unlinkError=if(arabic)"تعذر إلغاء الربط. حاول مجدداً."else"Could not undo the link. Try again."},failureMessage={if(arabic)"تعذر إلغاء الربط. حاول مجدداً."else"Could not undo the link. Try again."}){CaptureService(model.repo).unlink(selected)}}){Text(tr("Undo link","إلغاء الربط"))}},dismissButton={TextButton(onClick={unlinkId=null}){Text(tr("Cancel","إلغاء"))}}) }
}

@Composable internal fun CategoriesPage(s:VaultState,model:VaultModel,edit:(String?)->Unit) {
    var archived by rememberSaveable { mutableStateOf(false) }
    Button(onClick={edit(null)}){Text(tr("New category","فئة جديدة"))}
    Row { Checkbox(checked=archived,onCheckedChange={archived=it});Text(tr("Show archived categories","عرض الفئات المؤرشفة"),modifier=Modifier.weight(1f)) }
    s.categoryRows().filter { archived||it.archivedAt==null }.forEach { c->SurfaceCard {
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) { CategoryIcon(c,s);Column(Modifier.weight(1f)){Text(categoryName(c,LocalArabic.current));if(c.archivedAt!=null)Caption(tr("Archived · history retained","مؤرشفة · التاريخ محفوظ"));Caption(c.aliases.joinToString(" · "))} }
        FlowRow { TextButton(onClick={edit(c.id)}){Text(tr("Edit","تعديل"))};TextButton(onClick={model.execute { model.repo.archiveCategory(c.id,c.archivedAt==null) }}){Text(if(c.archivedAt==null)tr("Archive","أرشفة")else tr("Restore category","استعادة الفئة"))} }
    } }
}
