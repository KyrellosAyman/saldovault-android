package com.saldovault.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.isActive
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.platform.testTag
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
    // Read the loaded snapshot in the dialog owner so its content refreshes.
    val evidence=produceState<Map<String,JSONObject>>(emptyMap(),sourceIds) { value=withContext(Dispatchers.IO){sourceIds.mapNotNull { sourceId->model.repo.dao.document(sourceId)?.let { sourceId to JSONObject(it.payload) } }.toMap()} }.value
    var unlinkId by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var unlinkError by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var details by rememberSaveable(id) { mutableStateOf(false) }
    var reversing by rememberSaveable(id) { mutableStateOf(false) }
    var reason by rememberSaveable(id) { mutableStateOf("") }
    var reverseError by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val arabic by rememberUpdatedState(LocalArabic.current)
    val reversed=s.entries.any { it.reversesId==id }
    val reimbursement=remember(s,id) { ReimbursementLinks.active(s).any { it.source==id } }
    val accounts=s.userAccounts().map { it.id }.toSet()
    val category=s.categoryRows().firstOrNull { c->entry.postings.any { it.accountId=="${c.id}:${it.currency}" } }
    VaultDialog(onDismissRequest={if(unlinkId!=null)unlinkId=null else if(reversing)reversing=false else close()},title={DialogHeading(tr("Transaction details","تفاصيل المعاملة"))},text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
        entry.postings.filter { it.accountId in accounts }.forEach { p->
            Text(money(p.signedMinor,p.currency,signed=true),color=if(p.signedMinor<0)expenseColor(s)else incomeColor(s),style=MaterialTheme.typography.headlineSmall,modifier=Modifier.testTag("detail-amount-${p.accountId}"))
            Text(accountDisplayName(s,p.accountId,arabic),style=MaterialTheme.typography.titleSmall)
        }
        if(category!=null)Text(categoryName(category,arabic))else if(entry.kind==EntryKind.INCOME)Text(entryCategoryLabel(s,entry,arabic))
        Caption(displayDateTime(entry.occurredAt,s.homeZone(),arabic))
        if(reversed)Notice(tr("Reversed · original retained in history","معكوس · الأصل محفوظ في التاريخ"))
        if(reimbursement)Caption(tr("Linked reimbursement. Manage its link under More.","هذه المعاملة مرتبطة بمبلغ مستحق. أدر الربط من قائمة المزيد."))
        if(!reversed&&!reimbursement&&entry.kind in setOf(EntryKind.EXPENSE,EntryKind.INCOME,EntryKind.REFUND))OutlinedButton(enabled=unlinkId==null&&!reversing&&!LocalBusy.current,colors=readableOutlinedButtonColors(),onClick=correct){Text(tr("Correct transaction","تصحيح المعاملة"))}
        if(!reversed&&!reimbursement&&entry.kind!=EntryKind.REVERSAL&&!entry.idempotencyKey.startsWith("manual-asset:")&&!Reimbursements.ownsJournal(entry.idempotencyKey))TextButton(colors=readableTextButtonColors(),enabled=unlinkId==null&&!LocalBusy.current,onClick={reason="";reverseError=null;reversing=!reversing}){Text(if(reversing)tr("Cancel reversal","إلغاء عكس القيد")else tr("Reverse record","عكس القيد"))}
        if(reversing) {
            Text(tr("Reverse this record?","عكس هذا القيد؟"),style=MaterialTheme.typography.titleSmall,modifier=Modifier.semantics { heading() })
            Text(tr("An opposite record restores the balance. The original and its evidence stay in history.","يعيد قيد عكسي الرصيد. يظل الأصل ودليله في التاريخ."))
            Field(tr("Correction reason","سبب التصحيح"),reason,{reason=it;reverseError=null},error=reverseError)
        }
        TextButton(onClick={details=!details}){Text(if(details)tr("Fewer details","تفاصيل أقل")else tr("More details","تفاصيل إضافية"))}
        if(details) {
            val displayNote=entryDisplayNote(entry,arabic)
            Text(displayNote)
            if(displayNote!=entry.note)Caption(tr("Original note: ","الملاحظة الأصلية: ")+entry.note)
            entry.postings.forEach { p->Text(accountDisplayName(s,p.accountId,arabic)+" · "+money(p.signedMinor,p.currency,signed=true)) }
            entry.fxSnapshotId?.let { rate->s.fxSnapshots().firstOrNull { it.id==rate }?.let { Caption(tr("Saved rate: ","السعر المحفوظ: ")+it.provider+" · "+it.effectiveAt) } }
            Field(tr("Tags · comma separated","وسوم · مفصولة بفاصلة"),tags,{tags=it})
            OutlinedButton(colors=readableOutlinedButtonColors(),enabled=!LocalBusy.current,onClick={model.execute { model.repo.setEntryTags(id,tags.split(',', '،').map(String::trim).filter(String::isNotBlank)) }}){Text(tr("Save tags","حفظ الوسوم"))}
        }
        s.docs("correction").map { JSONObject(it.payload) }.filter { it.optString("original")==id||it.optString("corrected")==id }.forEach { Caption(tr("Correction: ","التصحيح: ")+it.getString("reason")) }
        sourceIds.forEach { sourceId->evidence[sourceId]?.let { source->
            Text(if(sourceId==entry.evidenceId)tr("Original evidence","الدليل الأصلي")else tr("Linked evidence","دليل مرتبط"))
            val excerpt=if(source.optString("sourceId").startsWith("voice:")) {
                if(sourceId==entry.evidenceId)entry.note else links.map { JSONObject(it.payload) }
                    .firstOrNull { it.optString("evidence")==sourceId }?.optional("excerpt")
            } else null
            PagedEvidence(excerpt?.takeIf { it.isNotBlank() } ?: source.optString("text"),"evidence:$id:$sourceId")
            links.filter { JSONObject(it.payload).getString("evidence")==sourceId }.forEach { link->
                if(JSONObject(link.payload).optBoolean("voided"))Caption(tr("Link undone · original retained","أُلغي الربط · الأصل محفوظ"))
                else key(link.id) {
                    val confirmation=remember { BringIntoViewRequester() }
                    LaunchedEffect(unlinkId==link.id,unlinkError) { if(unlinkId==link.id){withFrameNanos { };confirmation.bringIntoView()} }
                    Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        if(unlinkId==link.id) {
                            Text(tr("Undo evidence link?","إلغاء ربط الدليل؟"),style=MaterialTheme.typography.titleSmall,modifier=Modifier.semantics { heading() })
                            Text(tr("The evidence returns to Review. Your balances and original records stay unchanged.","يعود الدليل إلى المراجعة. تظل الأرصدة والمعاملات الأصلية دون تغيير."))
                            unlinkError?.let { Text(it,color=MaterialTheme.colorScheme.error) }
                        }
                        TextButton(modifier=Modifier.testTag(if(unlinkId==link.id)"confirm-unlink"else"unlink-${link.id}").bringIntoViewRequester(confirmation),colors=if(unlinkId==link.id)readableButtonColors()else readableTextButtonColors(),enabled=!reversing&&!LocalBusy.current&&(unlinkId==null||unlinkId==link.id),onClick={
                            unlinkError=null
                            if(unlinkId==link.id)model.execute(reportFailure={!editorScope.isActive||unlinkId!=link.id},onSuccess={unlinkId=null},onFailure={unlinkError=if(arabic)"تعذر إلغاء الربط. حاول مجدداً."else"Could not undo the link. Try again."},failureMessage={_,currentArabic->if(currentArabic)"تعذر إلغاء الربط. حاول مجدداً."else"Could not undo the link. Try again."}){CaptureService(model.repo).unlink(link.id)}
                            else unlinkId=link.id
                        }){Text(if(unlinkId==link.id)tr("Confirm unlink","تأكيد إلغاء الربط")else tr("Undo link","إلغاء الربط"))}
                    }
                }
            }
        } }
    }},confirmButton={if(reversing)Button(colors=readableButtonColors(),enabled=!LocalBusy.current,onClick={reverseError=null;model.execute(reportFailure={!editorScope.isActive||!reversing},onSuccess={reversing=false},onFailure={reverseError=operationFailureMessage(it.message,arabic)}) {
        require(reason.isNotBlank()&&reason.length<=500){"Enter a correction reason, up to 500 characters."};model.repo.reverse(id,reason)
    }}){Text(tr("Confirm reversal","تأكيد عكس القيد"))}else TextButton(onClick=close){Text(tr("Done","تم"))}},dismissButton={if(unlinkId!=null||reversing)TextButton(onClick={unlinkId=null;reversing=false}){Text(tr("Cancel","إلغاء"))}})
}

@Composable internal fun ColumnScope.CategoriesPage(s:VaultState,model:VaultModel,edit:(String?)->Unit) {
    var archived by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val categories=remember(s.documents){s.categoryRows()}
    val tree=remember(categories){categoryTree(categories)}
    val names=categories.associateBy { it.id }
    val normalized=CategoryResolver.normalize(query)
    val shown=tree.filter { (c,_)->(archived||c.archivedAt==null)&&(normalized.isBlank()||CategoryResolver.normalize((listOf(c.english,c.arabic)+c.aliases).joinToString(" ")).contains(normalized)) }
    LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("category-list")) {
        item {
            Button(modifier=Modifier.fillMaxWidth().padding(bottom=12.dp),onClick={edit(null)}){Text(tr("New category","فئة جديدة"))}
        }
        item {
            Box(Modifier.padding(bottom=12.dp).testTag("category-search")){Field(tr("Search categories","ابحث في الفئات"),query,{query=it})}
        }
        item {
            Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(archived,role=Role.Checkbox,onValueChange={archived=it}),verticalAlignment=Alignment.CenterVertically) {
                Checkbox(checked=archived,onCheckedChange=null);Text(tr("Show archived categories","عرض الفئات المؤرشفة"),modifier=Modifier.weight(1f))
            }
        }
        if(shown.isEmpty())item { EmptyPanel(R.drawable.lc_shopping_cart,tr("No matching categories","لا توجد فئات مطابقة")) }
        items(shown,key={it.first.id}) { (c,depth)->
            val name=categoryName(c,LocalArabic.current)
            val level=tr("Level ","المستوى ")+(depth+1)
            val editLabel=tr("Edit category: ","تعديل الفئة: ")+name
            SurfaceCard(Modifier.padding(start=(minOf(depth,4)*12).dp,top=8.dp).testTag("category-row-${c.id}")) {
                Row(horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
                    Surface(shape=vaultShapes.small,color=MaterialTheme.colorScheme.surfaceContainerLow){ CategoryIcon(c,s,modifier=Modifier.padding(6.dp)) }
                    Column(Modifier.weight(1f)) {
                        Text(name,style=MaterialTheme.typography.titleSmall,modifier=Modifier.semantics { stateDescription=level })
                        c.parentId?.let { names[it] }?.let { Caption(tr("Within: ","ضمن: ")+categoryName(it,LocalArabic.current)) }
                        if(c.archivedAt!=null)Caption(tr("Archived · history retained","مؤرشفة · التاريخ محفوظ"))
                    }
                }
                FlowRow {
                    TextButton(modifier=Modifier.semantics { contentDescription=editLabel },onClick={edit(c.id)}){Text(tr("Edit","تعديل"))}
                    val action=if(c.archivedAt==null)tr("Archive","أرشفة")else tr("Restore category","استعادة الفئة")
                    TextButton(modifier=Modifier.semantics { contentDescription=action+": "+name },onClick={model.execute { model.repo.archiveCategory(c.id,c.archivedAt==null) }}){Text(action)}
                }
            }
        }
    }
}
