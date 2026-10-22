package com.saldovault.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.saldovault.app.data.*
import com.saldovault.core.*
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable internal fun EntryDetails(s:VaultState,model:VaultModel,id:String,close:()->Unit,correct:()->Unit) {
    val entry=s.entries.firstOrNull { it.id==id }?:return
    var tags by rememberSaveable(id) { mutableStateOf(s.tags(id).joinToString(", ")) }
    val evidence by produceState<JSONObject?>(null,entry.evidenceId) { value=withContext(Dispatchers.IO){entry.evidenceId?.let { model.repo.dao.document(it) }?.let { JSONObject(it.payload) }} }
    val reversed=s.entries.any { it.reversesId==id }
    AlertDialog(modifier=Modifier.safeDrawingPadding(),properties=androidx.compose.ui.window.DialogProperties(decorFitsSystemWindows=false),onDismissRequest=close,title={Text(tr("Transaction details","تفاصيل المعاملة"))},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text(entry.note);Caption(entry.occurredAt.atZone(java.time.ZoneId.of("Africa/Cairo")).toString())
        if(reversed)Notice(tr("Reversed · original retained in history","معكوس · الأصل محفوظ في التاريخ"))
        entry.postings.forEach { p->Text((s.accounts.firstOrNull { it.id==p.accountId }?.name?:p.accountId)+" · "+money(p.signedMinor,p.currency)) }
        entry.fxSnapshotId?.let { rate->s.fxSnapshots().firstOrNull { it.id==rate }?.let { Caption(tr("Saved rate: ","السعر المحفوظ: ")+it.provider+" · "+it.effectiveAt) } }
        Field(tr("Tags · comma separated","وسوم · مفصولة بفاصلة"),tags,{tags=it})
        OutlinedButton(colors=readableOutlinedButtonColors(),enabled=!LocalBusy.current,onClick={model.execute { model.repo.setEntryTags(id,tags.split(',', '،').map(String::trim).filter(String::isNotBlank)) }}){Text(tr("Save tags","حفظ الوسوم"))}
        if(!reversed&&entry.kind in setOf(EntryKind.EXPENSE,EntryKind.INCOME,EntryKind.REFUND))OutlinedButton(onClick=correct){Text(tr("Correct transaction","تصحيح المعاملة"))}
        s.docs("correction").map { JSONObject(it.payload) }.filter { it.optString("original")==id||it.optString("corrected")==id }.forEach { Caption(tr("Correction: ","التصحيح: ")+it.getString("reason")) }
        evidence?.let { source->Text(tr("Original evidence","الدليل الأصلي"));PagedEvidence(source.optString("text"),"evidence:$id") }
    }},confirmButton={TextButton(onClick=close){Text(tr("Done","تم"))}})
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
